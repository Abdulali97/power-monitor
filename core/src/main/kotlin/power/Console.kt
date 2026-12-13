package power

import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.util.UUID

@Serializable data class Result(
    val command: String, val requestId: String, val timestamp: Long, val durationMs: Long,
    val source: String, val connected: Boolean, val quality: String, val warnings: List<String>,
    val raw: String? = null, val parsed: JsonElement? = null, val error: String? = null
)

class Console(private val monitor: Monitor, private val server: () -> String) {
    companion object {
        val commands = listOf("help","device.info","device.capabilities","usb.info","usb.stats","usb.reconnect",
            "ups.snapshot","ups.refresh-capabilities","monitor.status","monitor.refresh","server.status",
            "logs.tail","logs.export","diagnostics.export") +
            Command.entries.flatMap { listOf("ups.query $it","fixture $it") }
    }
    suspend fun execute(line: String, allowed: () -> Boolean): Result {
        val stamp = now()
        val start = ticks()
        val id = UUID.randomUUID().toString()
        var reading: Reading? = null
        var error: String? = null
        val valid = line in commands
        val safeName = if(valid) line else "rejected"
        val before = monitor.snapshot()
        val parsed = try {
            if (!allowed()) throw SecurityException()
            require(valid)
            fun events(limit: Int) = monitor.history.events(before.source,0,Long.MAX_VALUE,limit,false)
            when (line) {
                "help" -> wire.encodeToJsonElement(commands)
                "device.info" -> before.device
                "device.capabilities" -> wire.encodeToJsonElement(before.capabilities)
                "usb.info","usb.stats" -> wire.encodeToJsonElement(before.health)
                "usb.reconnect" -> { monitor.reconnect(); JsonPrimitive("Reconnect queued") }
                "ups.snapshot","monitor.status" -> wire.encodeToJsonElement(before.redacted())
                "ups.refresh-capabilities","monitor.refresh" -> {
                    monitor.refresh(line.startsWith("ups"))
                    JsonPrimitive("Poll queued")
                }
                "server.status" -> JsonPrimitive(server())
                "logs.tail","logs.export" -> wire.encodeToJsonElement(events(if (line=="logs.tail") 20 else 250))
                "diagnostics.export" -> buildJsonObject {
                    put("state",wire.encodeToJsonElement(before.redacted()))
                    put("events",wire.encodeToJsonElement(events(100)))
                }
                else -> {
                    val c = requireNotNull(Command.lookup(line.substringAfter(' ')))
                    val r = if (line.startsWith("fixture ")) parse(c,Profile.recorded(c)) else monitor.query(c,allowed)
                    reading = r
                    wire.encodeToJsonElement(r.redacted())
                }
            }
        } catch (_: TimeoutCancellationException) { error = "Request timed out"; null }
        catch (e: CancellationException) { throw e }
        catch (_: SecurityException) { error = "Developer access expired"; null }
        catch (_: Exception) { error = if(valid) "Operation unavailable" else "Command not allowed"; null }
        monitor.log("audit","$id $safeName ${error ?: "ok"}")
        val after = monitor.snapshot()
        val fixture = line.startsWith("fixture ")
        return Result(safeName,id,stamp,ticks()-start,if(fixture) "Fixture" else before.source,
            after.health.connected,when {
                error != null -> "error"
                fixture -> "recorded"
                after.stale -> "stale"
                else -> "validated"
            },after.alarms,reading?.redacted()?.raw,parsed,error)
    }
}
fun Reading.redacted() = if(command == Command.QID) copy(raw="redacted") else this
fun Snapshot.redacted() = copy(readings=readings.mapValues { it.value.redacted() })
