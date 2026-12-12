package power

import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.*

/** Check the actual listener with a pinned, credential-free HTTPS request. */
fun probeDashboard(address: InetAddress, port: Int, expected: String) {
    val pin = object : X509TrustManager {
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) =
            throw CertificateException("Client certificates unsupported")
        override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) {
            if (chain.isEmpty() || fingerprint(chain.first()) != expected)
                throw CertificateException("Unexpected dashboard identity")
        }
    }
    val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(pin), null) }
    (tls.socketFactory.createSocket() as SSLSocket).use { client ->
        client.soTimeout = 5000
        client.connect(InetSocketAddress(address,port),2500)
        client.startHandshake()
        val request = "GET / HTTP/1.1\r\nHost: ${address.hostAddress}:$port\r\nConnection: close\r\n\r\n"
        client.outputStream.write(request.toByteArray())
        val status = client.inputStream.bufferedReader().readLine()
        check(status?.startsWith("HTTP/1.1 200 ") == true) { "Dashboard page unavailable" }
    }
}
