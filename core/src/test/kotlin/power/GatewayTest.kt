package power

import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetAddress
import java.security.KeyStore
import javax.net.ssl.*
import org.junit.Test
import org.junit.Assert.*

class GatewayTest {
    @Test fun fullSessionListDoesNotConsumeAnUnusedCode() = runBlocking {
        DesktopHistory().use { db ->
            val monitor = Monitor(Simulator(), db)
            var clock = 0L
            val access = Access { clock }
            val api = Api(monitor, access, Console(monitor) { "test" })
            val viewers = List(24) { access.pair(access.pairCode())!!.token }
            val code = access.pairCode()
            val request = Request("POST", "/api/v1/pair", mapOf("content-type" to "application/json"), """{"code":"$code"}""")
            assertEquals(429, api.handle(request).code)
            access.logout(viewers.first())
            assertEquals(200, api.handle(request).code)
            clock += 8 * 60 * 60 * 1000L
            assertFalse(access.allowed(viewers.last()))
            assertFalse(access.sessionLimitReached())
            assertEquals(401, api.handle(request).code)
        }
    }

    @Test fun tlsOriginHostAndSizeLimits() {
        val file=File("build/local-test.p12")
        val (tls,sha)=desktopTls(file)
        val trust=KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it,"local-simulation".toCharArray()) } }
        val tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trust) }
        val client=SSLContext.getInstance("TLS").apply { init(null,tm.trustManagers,null) }
        DesktopHistory().use { db ->
            val m=Monitor(Simulator(),db)
            val access=Access()
            val api=Api(m,access,Console(m){"test"})
            val token=access.pair(access.pairCode())!!.token
            Gateway(api,tls,InetAddress.getByName("127.0.0.1"),0) { if(it=="index.html") "ok".toByteArray() else null }.use { g ->
                g.start()
                val ip = InetAddress.getByName("127.0.0.1")
                val port = g.host.substringAfter(':').toInt()
                probeDashboard(ip,port,sha)
                assertThrows(SSLException::class.java) { probeDashboard(ip,port,"wrong") }
                fun request(host:String=g.host,extra:String="",target:String="GET /api/v1/status",auth:Boolean=true): Int {
                    val socket=client.socketFactory.createSocket("127.0.0.1",g.host.substringAfter(':').toInt()) as SSLSocket
                    return socket.use {
                        it.soTimeout=4000
                        it.startHandshake()
                        assertEquals(sha,fingerprint(it.session.peerCertificates.single()))
                        val credentials = if (auth) "Authorization: Bearer $token\r\n" else ""
                        it.outputStream.write("$target HTTP/1.1\r\nHost: $host\r\n$credentials$extra\r\n".toByteArray())
                        it.inputStream.bufferedReader().readLine().split(" ")[1].toInt()
                    }
                }
                assertEquals(200,request(extra="Origin: ${g.url}\r\n"))
                assertEquals(403,request("example.org"))
                assertEquals(403,request(extra="Origin: https://example.org\r\n"))
                val link = "Sec-Fetch-Site: cross-site\r\nSec-Fetch-Mode: navigate\r\nSec-Fetch-Dest: document\r\n"
                assertEquals(200,request(extra=link,target="GET /",auth=false))
                assertEquals(200,request(extra=link.replace("cross-site","same-site"),target="GET /index.html",auth=false))
                assertEquals(403,request("example.org",link,"GET /"))
                assertEquals(403,request(extra=link+"Origin: https://example.org\r\n",target="GET /"))
                assertEquals(403,request(extra=link.replace("document","iframe"),target="GET /"))
                assertEquals(403,request(extra=link.replace("navigate","cors"),target="GET /"))
                assertEquals(403,request(extra=link,target="GET /openapi.json"))
                assertEquals(403,request(extra=link,target="POST /"))
                assertEquals(403,request(extra=link,target="POST /api/v1/pair"))
                assertEquals(403,request(extra=link))
                assertEquals(400,request(extra="Host: ${g.host}\r\n"))
                assertEquals(400,request(extra="Content-Length: +0\r\n"))
                assertEquals(400,request(extra="Content-Length: 9999\r\n"))
                assertEquals(400,request(extra="Transfer-Encoding: chunked\r\n"))
                val prefix = "GET / HTTP/1.1\r\nHost: ${g.host}\r\n"
                val fields = (1..3).joinToString("") { "X-$it: " + "a".repeat(2040) + "\r\n" }
                val padding = "a".repeat(8192 - prefix.length - fields.length - "X-4: \r\n\r\n".length)
                assertEquals(200,request(extra=fields+"X-4: $padding\r\n",target="GET /",auth=false))
                assertEquals(400,request(extra=fields+"X-4: b$padding\r\n",target="GET /",auth=false))
                access.revoke()
                assertEquals(401,request())
            }
        }
    }
}
