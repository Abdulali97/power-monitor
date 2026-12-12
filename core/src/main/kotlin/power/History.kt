package power

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class Point(
    val ts: Long, val source: String,
    val inputV: Double?, val outputV: Double?, val outputA: Double?,
    val loadPct: Double?, val bankV: Double?, val temperatureC: Double?,
    val apparentVA: Double?, val battery: Boolean?, val quality: String,
    val raw: String, val originalTs: Double? = null
) {
    companion object {
        fun from(r: Reading, source: String): Point {
            require(r.command == Command.QGS || r.command == Command.Q1)
            val fallback = r.command == Command.Q1
            return Point(r.ts,source,r.n("inputV"),r.n("outputV"),r.n("outputA"),r.n("loadPct"),
                r.n("bankV"),r.n("temperatureC"),r.n("apparentVA"),r.s("bits")!![if (fallback) 0 else 2]=='1',
                when {
                    fallback -> "Q1 fallback · bank estimated"
                    r.n("loadPct") == 0.0 || r.n("outputA") == 0.0 -> "questionable zero"
                    else -> "reported"
                },r.raw)
        }
        fun legacy(seconds: Double, payload: String): Point {
            require(seconds.isFinite() && seconds in 0.0..32503680000.0 && payload.length <= 65536)
            val obj = wire.parseToJsonElement(payload).jsonObject
            fun number(name: String) = obj[name]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() && it in 0.0..1000.0 }
            val raw = obj["raw_q1"]?.jsonPrimitive?.content.orEmpty()
            val ts = (seconds*1000).toLong()
            if (raw.isNotEmpty()) return from(parse(Command.Q1,raw,ts),"Termux").copy(
                originalTs=seconds, quality="legacy Q1 · bank estimated",
                bankV=number("battery_bank_voltage_est_v"))
            val input = requireNotNull(number("input_voltage_v"))
            return Point(ts,"Termux",input,number("output_voltage_v"),null,number("current_percent"),
                number("battery_bank_voltage_est_v"),number("temperature_c"),null,
                obj["flags"]?.jsonObject?.get("utility_fail")?.jsonPrimitive?.booleanOrNull,
                "legacy · bank estimated","",seconds)
        }
    }
}
@Serializable data class Event(val ts: Long, val source: String, val type: String, val message: String, val durationMs: Long? = null)
@Serializable data class Stats(val count: Long = 0, val minimum: Double? = null, val maximum: Double? = null, val average: Double? = null)
val metrics = listOf("inputV","outputV","outputA","apparentVA","bankV","loadPct","temperatureC")
interface History {
    fun record(point: Point)
    fun event(e: Event)
    fun page(source: String, since: Long, before: Long, limit: Int): List<Point>
    fun events(source: String, since: Long, before: Long, limit: Int, outages: Boolean): List<Event>
    fun stats(source: String, since: Long, metric: String): Stats
    fun series(source: String,since: Long,limit: Int): List<Point>
    fun prune(before: Long)
}
val csvHeader = "ts,source,inputV,outputV,outputA,loadPct,bankV,temperatureC,apparentVA,battery,quality,originalTs,raw"
fun Point.csv() = listOf(ts,source,inputV,outputV,outputA,loadPct,bankV,temperatureC,apparentVA,battery,quality,originalTs,raw)
    .joinToString(",") { it?.toString().orEmpty() }
