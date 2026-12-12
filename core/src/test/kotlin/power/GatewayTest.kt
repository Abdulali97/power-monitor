package power

import java.io.File
import java.net.InetAddress
import java.security.KeyStore
import javax.net.ssl.*
import org.junit.Test
import org.junit.Assert.*

class GatewayTest {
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
                fun request(host:String=g.host,extra:String=""): Int {
                    val socket=client.socketFactory.createSocket("127.0.0.1",g.host.substringAfter(':').toInt()) as SSLSocket
                    return socket.use {
                        it.soTimeout=4000
                        it.startHandshake()
                        assertEquals(sha,fingerprint(it.session.peerCertificates.single()))
                        it.outputStream.write("GET /api/v1/status HTTP/1.1\r\nHost: $host\r\nAuthorization: Bearer $token\r\n$extra\r\n".toByteArray())
                        it.inputStream.bufferedReader().readLine().split(" ")[1].toInt()
                    }
                }
                assertEquals(200,request(extra="Origin: ${g.url}\r\n"))
                assertEquals(403,request("example.org"))
                assertEquals(403,request(extra="Origin: https://example.org\r\n"))
                assertEquals(400,request(extra="Host: ${g.host}\r\n"))
                assertEquals(400,request(extra="Content-Length: 9999\r\n"))
                assertEquals(400,request(extra="Transfer-Encoding: chunked\r\n"))
                access.revoke()
                assertEquals(401,request())
            }
        }
    }
}
