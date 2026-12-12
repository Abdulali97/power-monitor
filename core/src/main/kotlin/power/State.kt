package power

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable data class Health(
    val connected: Boolean = false, val message: String = "Starting", val descriptor: String = "",
    val successes: Long = 0, val failures: Long = 0, val latencyMs: Long = 0,
    val storageError: Boolean = false, val lastError: String? = null
)

@Serializable data class Snapshot(
    val source: String,
    val timestamp: Long = now(),
    val health: Health = Health(),
    val power: Point? = null,
    val mode: String = "Waiting",
    val readings: Map<Command,Reading> = emptyMap(),
    val alarms: List<String> = emptyList(),
    val stale: Boolean = true,
    val staleCommands: List<Command> = emptyList(),
    val device: JsonObject = Profile.device,
    val capabilities: Map<String,Capability> = Profile.capabilities
) {
    fun configuration() = readings.filterKeys { it !in live }
    companion object {
        val live = setOf(Command.Q1,Command.QGS,Command.QWS,Command.QMOD,Command.QBV,Command.QTPR)
    }
}

class Intervals(val seconds: Map<Command,Int> = defaults) {
    companion object {
        val defaults = linkedMapOf(Command.QGS to 2,Command.QMOD to 5,Command.QWS to 5,
            Command.QBV to 10,Command.QTPR to 15,Command.Q1 to 60,Command.QFLAG to 300)
    }
    fun period(c: Command, latency: Long): Long {
        val base = defaults[c] ?: return Long.MAX_VALUE
        return maxOf((seconds[c] ?: base).coerceIn(base,base*10)*1000L,latency.coerceAtMost(5000)*4)
    }
}

fun analyze(point: Point, readings: Map<Command,Reading>, stale: List<Command>): Pair<String,List<String>> {
    val mode = readings[Command.QMOD]?.takeUnless { Command.QMOD in stale || it.ts < point.ts-15000 }?.s("mode")
    val bits = readings[if(point.raw.count { it==' ' } >= 10) Command.QGS else Command.Q1]?.s("bits")
    val isQgs = bits?.length == 12
    val warnings = mutableListOf<String>()
    if (bits?.getOrNull(if(isQgs) 3 else 1)=='1') warnings += "Low battery"
    if (bits?.getOrNull(if(isQgs) 5 else 3)=='1' || mode=="F") warnings += "UPS fault"
    if (point.loadPct != null && point.loadPct > 100) warnings += "Overload"
    if (point.temperatureC != null && point.temperatureC >= 60) warnings += "High temperature"
    if (point.inputV != null && point.battery == false && point.inputV !in 207.0..253.0) warnings += "Input outside 230 V ±10%"
    if (point.outputV != null && point.outputV !in 207.0..253.0) warnings += "Output outside 230 V ±10%"
    if (point.quality.contains("zero")) warnings += "Zero load may be unreliable"
    if (Command.QWS !in stale && readings[Command.QWS]?.s("bits")?.contains('1') == true) warnings += "UPS warning bitmap active"
    val name = when {
        point.battery == true -> "On battery"
        mode == "F" -> "Fault"
        mode == "Y" -> "Bypass"
        mode == "E" -> "ECO"
        mode == "S" -> "Standby"
        mode == "T" -> "Battery test"
        mode == "P" -> "Starting"
        mode == "C" -> "Converter"
        mode == "D" -> "Shutdown"
        else -> "On mains"
    }
    return name to warnings
}
