package power

import kotlinx.coroutines.runBlocking
import java.io.*
import java.net.InetAddress
import java.security.MessageDigest
import java.security.cert.Certificate
import java.util.concurrent.*
import javax.net.ssl.*
import kotlin.concurrent.thread

fun fingerprint(cert: Certificate) = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
    .joinToString(":") { "%02X".format(it) }

/**
 * TLS only. One origin-form request per connection, no proxying, upgrades,
 * chunked requests, compression, multipart parsing, cookies or keep-alive.
 */
class Gateway(
    private val api: Api, tls: SSLContext, address: InetAddress, port: Int,
    private val asset: (String) -> ByteArray?
) : Closeable {
    private val socket = (tls.serverSocketFactory.createServerSocket(port,12,address) as SSLServerSocket).apply {
        enabledProtocols = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
    }
    val host = "${address.hostAddress}:${socket.localPort}"
    val url = "https://$host"
    private val pool = ThreadPoolExecutor(0,12,10,TimeUnit.SECONDS,SynchronousQueue())
    private val timers = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
    private val streams = Semaphore(5)
    private val clients = ConcurrentHashMap.newKeySet<SSLSocket>()
    private val limit = Limits()
    val running get() = !socket.isClosed

    fun start() {
        thread(name="gateway-accept",isDaemon=true) {
            try {
                while (running) {
                    val s = socket.accept() as SSLSocket
                    val remote = s.inetAddress
                    if ((!remote.isLoopbackAddress && !remote.isSiteLocalAddress) || !limit.permit(remote.hostAddress!!,260)) {
                        s.close()
                        continue
                    }
                    clients.add(s)
                    try {
                        pool.execute {
                            try { s.use { serve(it) } } catch (_: Exception) { /* Client closed or TLS failed */ }
                            finally { clients.remove(s) }
                        }
                    } catch (_: RejectedExecutionException) {
                        clients.remove(s); s.close()
                    }
                }
            } catch (_: IOException) { if(running) close() }
        }
    }

    private fun readRequest(s: SSLSocket): Request {
        val input = s.inputStream.buffered()
        var total = 0
        fun line(): String {
            val out = StringBuilder()
            while (++total <= 8192 && out.length <= 2048) {
                val ch = input.read()
                if (ch==13) {
                    require(++total <= 8192 && input.read()==10)
                    return out.toString()
                }
                require(ch in 32..126)
                out.append(ch.toChar())
            }
            throw IllegalArgumentException()
        }
        val first = line().split(' ')
        require(first.size == 3 && first[2]=="HTTP/1.1" && first[1].matches(Regex("/[A-Za-z0-9._/?=&-]*")))
        val headers = mutableMapOf<String,String>()
        while(true) {
            val row = line()
            if(row.isEmpty()) break
            val name = row.substringBefore(':').lowercase()
            require(':' in row && name.matches(Regex("[a-z0-9-]+")) && name !in headers && headers.size<60)
            headers[name] = row.substringAfter(':').trim()
        }
        require("transfer-encoding" !in headers && "content-encoding" !in headers && "expect" !in headers)
        val size = headers["content-length"]?.let {
            require(it.isNotEmpty() && it.all { digit -> digit in '0'..'9' })
            it.toInt()
        } ?: 0
        require(size in 0..4096 && (first[0]=="POST" || size==0))
        val bytes = ByteArray(size)
        DataInputStream(input).readFully(bytes)
        return Request(first[0],first[1],headers,String(bytes,Charsets.UTF_8),s.inetAddress.hostAddress!!)
    }

    private fun trustedRequest(r: Request): Boolean {
        if (r.headers["host"] != host || r.headers["origin"]?.let { it != url } == true) return false
        return when (r.headers["sec-fetch-site"]) {
            null, "same-origin", "none" -> true
            // Opening a link from another app can be a cross-site navigation.
            // Only the public pairing page can be opened this way.
            "same-site", "cross-site" -> r.method == "GET" && (r.route == "/" || r.route == "/index.html") &&
                r.headers["sec-fetch-mode"] == "navigate" && r.headers["sec-fetch-dest"] == "document"
            else -> false
        }
    }

    private fun route(r: Request): Reply {
        if (!trustedRequest(r)) return api.failure(403,"Invalid origin or host")
        if(r.route.startsWith("/api/")) return runBlocking { api.handle(r) }
        if(r.method!="GET") return api.failure(405,"Read only")
        val name = if(r.route=="/") "index.html" else r.route.drop(1)
        if (name !in setOf("index.html","icon.svg","openapi.json","notices.txt") &&
            !name.matches(Regex("""assets/[A-Za-z0-9_-]+\.(css|js|woff2|svg)"""))) return api.failure(404,"Missing asset")
        val type = when(name.substringAfterLast('.')) {
            "js" -> "text/javascript"
            "css" -> "text/css"
            "svg" -> "image/svg+xml"
            "woff2" -> "font/woff2"
            "json" -> "application/json"
            "txt" -> "text/plain; charset=utf-8"
            else -> "text/html; charset=utf-8"
        }
        return asset(name)?.let { Reply(200,it,type) } ?: api.failure(404,"Missing asset")
    }

    private fun serve(s: SSLSocket) {
        fun deadline(seconds: Long) = timers.schedule({ runCatching { s.close() }; Unit },seconds,TimeUnit.SECONDS)
        var guard = deadline(9)
        var stream = false
        try {
            s.soTimeout = 5000
            s.startHandshake()
            val r = try { readRequest(s) } catch (_: IllegalArgumentException) { null }
            guard.cancel(false)
            guard = deadline(26)
            var res = if(r!=null) route(r) else api.failure(400,"Invalid request")
            if(res.stream) {
                stream = streams.tryAcquire()
                if (!stream) res = api.failure(503,"Stream capacity reached")
            }
            val out = s.outputStream.buffered()
            val headers = listOf("HTTP/1.1 ${res.code} ${if(res.code==200) "OK" else "Error"}",
                "Connection: close","Content-Type: ${res.type}","Cache-Control: no-store",
                "X-Content-Type-Options: nosniff","Referrer-Policy: no-referrer",
                "X-Frame-Options: DENY","Cross-Origin-Resource-Policy: same-origin",
                "Content-Security-Policy: default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")
            val length = if(stream) "" else "Content-Length: ${res.bytes.size}\r\n"
            out.write((headers.joinToString("\r\n")+"\r\n"+length+"\r\n").toByteArray())
            if (stream) {
                repeat(120) {
                    if (!api.access.allowed(r!!.token) || !running) return
                    guard.cancel(false); guard = deadline(8)
                    out.write(api.event().toByteArray()); out.flush()
                    Thread.sleep(2000)
                }
            } else { out.write(res.bytes); out.flush() }
        } finally {
            guard.cancel(false)
            if(stream) streams.release()
        }
    }

    override fun close() {
        runCatching { socket.close() }
        pool.shutdownNow()
        clients.forEach { runCatching { it.close() } }
        timers.shutdownNow()
    }
}
