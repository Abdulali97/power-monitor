package power

import kotlinx.coroutines.*
import kotlinx.serialization.json.*

data class Request(val method: String, val path: String, val headers: Map<String,String> = emptyMap(),
                   val body: String = "", val peer: String = "local") {
    val route get() = path.substringBefore('?')
    val token get() = headers["authorization"]?.takeIf { it.startsWith("Bearer ") }?.drop(7).orEmpty()
}
data class Reply(val code: Int, val bytes: ByteArray, val type: String = "application/json; charset=utf-8",
                 val stream: Boolean = false)

class Api(val monitor: Monitor, val access: Access, val console: Console) {
    private val limit = Limits()
    private fun reply(code: Int, value: JsonElement): Reply {
        val obj = buildJsonObject {
            put("source",monitor.transport.source); put("timestamp",now())
            put(if(code<400) "data" else "error",value)
        }
        return Reply(code,obj.toString().toByteArray())
    }
    fun failure(code: Int, message: String) = reply(code,JsonPrimitive(message))
    private inline fun <reified T> data(value: T) = reply(200,wire.encodeToJsonElement(value))
    fun event() = "data: " + wire.encodeToString(monitor.snapshot().redacted()) + "\n\n"

    suspend fun handle(r: Request): Reply {
        try {
            if (!limit.permit("ip:"+r.peer,180)) return failure(429,"Slow down")
            if (!r.route.startsWith("/api/v1/")) return failure(404,"Unknown resource")
            if (r.method !in setOf("GET","POST")) return failure(405,"Unsupported method")
            if (r.body.length>4096) return failure(413,"Too large")
            val path = r.route.removePrefix("/api/v1/")
            if (r.method == "POST" && r.headers["content-type"]?.substringBefore(';') != "application/json")
                return failure(415,"Use application/json")
            if (path == "pair" && r.method == "POST") {
                if (!limit.permit("pair:"+r.peer,8) || !limit.permit("pair",32)) return failure(429,"Try again in one minute")
                val code = wire.parseToJsonElement(r.body).jsonObject["code"]?.jsonPrimitive?.content.orEmpty()
                val session = access.pair(code)
                monitor.log("audit",when {
                    session == null -> "Pairing denied"
                    session.developer -> "Developer paired"
                    else -> "Viewer paired"
                })
                return when {
                    session != null -> data(session)
                    access.sessionLimitReached() -> failure(429,"Session limit reached. Sign out on another device or revoke all sessions on the phone.")
                    else -> failure(401,"Invalid or expired code")
                }
            }
            if (!access.allowed(r.token)) return failure(401,"Pair with the phone")
            if (path == "logout" && r.method=="POST") { access.logout(r.token); return data(true) }
            if (path.startsWith("developer/") || path in setOf("logs","diagnostics")) {
                if (!access.allowed(r.token,true)) return failure(403,"Enable and pair developer access on phone")
            }
            if (r.method == "POST") {
                if (!path.startsWith("developer/")) return failure(405,"Read-only")
                if (!limit.permit("dev",24)) return failure(429,"Diagnostic limit reached")
                val obj = wire.parseToJsonElement(r.body).jsonObject
                require(when(path) {
                    "developer/query" -> obj.keys.all { it=="command" || it=="repeat" }
                    "developer/execute" -> (("commands" in obj) xor ("command" in obj)) &&
                        obj.keys.all { it in setOf("commands","command","repeat") }
                    "developer/snapshot" -> obj.isEmpty()
                    else -> true
                })
                val count = obj["repeat"]?.jsonPrimitive?.int ?: 1
                val lines = when(path) {
                    "developer/query" -> listOf("ups.query "+obj.getValue("command").jsonPrimitive.content)
                    "developer/snapshot" -> listOf("ups.snapshot")
                    "developer/execute" -> obj["commands"]?.jsonArray?.map { it.jsonPrimitive.content }
                        ?: listOf(obj.getValue("command").jsonPrimitive.content)
                    else -> return failure(404,"Unknown operation")
                }
                if (lines.size !in 1..4 || count !in 1..3 || lines.size*count > 4 ||
                    lines.any { it !in Console.commands } || count>1 && lines.any { !it.startsWith("ups.query ") }) {
                    monitor.log("audit","Rejected developer operation")
                    return failure(400,"Command or batch not allowed")
                }
                val results = withTimeout(15000) {
                    List(count) { lines.map { line -> console.execute(line) { access.allowed(r.token,true) } } }.flatten()
                }
                if (!access.allowed(r.token,true)) return failure(403,"Developer access expired")
                return data(results)
            }
            val s = monitor.snapshot().redacted()
            val args = r.path.substringAfter('?',"").split('&').filter { it.isNotBlank() }.associate {
                it.substringBefore('=') to it.substringAfter('=')
            }
            val source = args["source"] ?: s.source
            require(source in setOf("Simulation","Replay","USB","Termux"))
            val since = args["since"]?.toLong() ?: 0L
            val before = args["before"]?.toLong() ?: Long.MAX_VALUE
            val size = args["limit"]?.toInt() ?: 300
            require(size in 1..2000 && since >= 0 && before > since)
            return when (path) {
                "all" -> data(s)
                "status" -> data(buildJsonObject {
                    put("mode",s.mode); put("connected",s.health.connected); put("stale",s.stale)
                    put("updated",s.timestamp); put("developer",access.allowed(r.token,true))
                })
                "power" -> data(s.power)
                "battery" -> data(buildJsonObject {
                    put("bankV",s.power?.bankV); put("nominalWh",432); put("quality","Firmware estimates unreliable")
                    put("reported",wire.encodeToJsonElement(s.readings[Command.QBV]))
                })
                "device" -> data(s.device)
                "temperatures" -> data(s.readings[Command.QTPR])
                "configuration" -> data(s.configuration())
                "capabilities" -> data(s.capabilities)
                "health" -> data(s.health)
                "alarms" -> data(s.alarms)
                "history" -> {
                    val page = if(args["series"]=="1") monitor.history.series(source,since,size) else monitor.history.page(source,since,before,size)
                    if (args["format"]=="csv") Reply(200,(csvHeader+"\n"+page.joinToString("\n") { it.csv() }).toByteArray(),"text/csv")
                    else data(page)
                }
                "statistics" -> {
                    val key = args["metric"] ?: "inputV"
                    require(key in metrics)
                    data(monitor.history.stats(source,since,key))
                }
                "outages","logs" -> data(monitor.history.events(source,since,before,size,path=="outages"))
                "events" -> Reply(200,byteArrayOf(),"text/event-stream",true)
                "diagnostics" -> data(console.execute("diagnostics.export") { access.allowed(r.token,true) })
                else -> failure(404,"Unknown resource")
            }
        } catch (_: TimeoutCancellationException) { return failure(504,"Operation timed out") }
        catch (e: CancellationException) { throw e }
        catch (_: IllegalArgumentException) { return failure(400,"Invalid request") }
        catch (_: IllegalStateException) { return failure(400,"Invalid data shape") }
        catch (_: NoSuchElementException) { return failure(400,"Missing argument") }
        catch (_: Exception) { return failure(503,"Temporarily unavailable") }
    }
}
