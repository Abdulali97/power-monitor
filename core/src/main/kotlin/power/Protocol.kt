package power

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

val wire = Json { encodeDefaults = true; ignoreUnknownKeys = true }
fun now() = System.currentTimeMillis()
fun ticks() = System.nanoTime() / 1_000_000
fun resource(name: String) = checkNotNull(Command::class.java.getResourceAsStream("/$name"))
    .bufferedReader().use { it.readText() }

// Only these exact byte sequences can reach a transport. Never derive this enum from JSON.
enum class Command {
    QPI, QMD, QGS, QMOD, QWS, QBV, QTPR, Q1, QFLAG, I, F, QRI, QVFW, Q5,
    QID, QLDL, QBYV, QBYF, QHE, QFRE, QV, QBCO, QVB, QVC;
    fun frame() = "$name\r".toByteArray(Charsets.US_ASCII).copyOf(8)
    companion object {
        fun lookup(name: String) = entries.singleOrNull { it.name == name }
    }
}

class Framer {
    private val text = StringBuilder()
    private var complete = false
    fun accept(packet: ByteArray): String? {
        require(packet.size in 1..8 && !complete)
        for (byte in packet) {
            when {
                byte.toInt() == 0 -> continue
                complete -> error("Extra data after terminator")
                byte.toInt() == 13 -> {
                    require(text.firstOrNull() in listOf('(', '#'))
                    complete = true
                }
                byte.toInt() in 32..126 && text.length < 255 -> text.append(byte.toInt().toChar())
                else -> error("Invalid or oversized packet")
            }
        }
        return if (complete) text.toString() else null
    }
}

@Serializable
data class Reading(
    val command: Command, val raw: String, val ts: Long,
    val fields: JsonObject, val quality: Map<String, String>
) {
    fun n(key: String) = fields[key]?.jsonPrimitive?.doubleOrNull
    fun s(key: String) = fields[key]?.jsonPrimitive?.contentOrNull
}

private val numeric = Regex("""\d{1,4}(\.\d{1,2})?""")
fun parse(command: Command, raw: String, ts: Long = now()): Reading {
    require(raw.length in 2..255 && raw.all { it.code in 32..126 })
    require(raw.first() == if (command == Command.I || command == Command.F) '#' else '(')
    val body = raw.drop(1).trimEnd()
    require(body !in setOf("NAK", "ACK"))
    val parts = body.trim().split(Regex("""\s+"""))
    val quality = mutableMapOf<String, String>()
    val data = buildJsonObject {
        fun field(name: String, index: Int, max: Double, kind: String = "reported", optional: Boolean = false): Double? {
            val value = parts[index]
            if (optional && value == "---.-") {
                put(name, JsonNull)
                quality[name] = "unavailable"
                return null
            }
            require(numeric.matches(value))
            val n = value.toDouble()
            require(n <= max)
            put(name, n)
            quality[name] = kind
            return n
        }
        fun expect(pattern: String) = require(Regex(pattern).matches(body))
        when (command) {
            Command.QPI -> { require(body == "PI01"); put("protocol", body) }
            Command.QMD -> {
                expect("""#+WPHVT1K0L #+1000 80 1/1 230 230 02 12\.0""")
                put("model", parts[0].trimStart('#'))
                put("ratedVA", parts[1].trimStart('#').toInt())
                put("ratedPF", 0.8)
                put("ratedW", 800)
                quality["ratedW"] = "derived rating"
                put("phases", parts[3])
                field("inputV",4,300.0); field("outputV",5,300.0)
                field("units",6,10.0); field("unitV",7,24.0)
            }
            Command.QGS -> {
                require(parts.size == 12 && parts.last().matches(Regex("[01]{12}")))
                field("inputV",0,400.0); field("inputHz",1,100.0)
                val v = field("outputV",2,400.0, optional = true)
                field("outputHz",3,100.0, optional = true)
                val a = field("outputA",4,40.0, optional = true)
                val load = field("loadPct",5,300.0, optional = true)
                if (v != null && a != null) {
                    put("apparentVA", kotlin.math.round(v*a*100)/100)
                    quality["apparentVA"] = "derived"
                }
                if (load == 0.0) quality["loadPct"] = "questionable"
                if (a == 0.0) quality["outputA"] = "questionable"
                field("bus1",6,999.9,"unverified",true); field("bus2",7,999.9,"unverified",true)
                field("bankV",8,60.0, optional = true); field("extra",9,999.9,"unverified",true)
                field("temperatureC",10,150.0, optional = true)
                put("bits",parts.last())
            }
            Command.Q1 -> {
                require(parts.size == 8 && parts.last().matches(Regex("[01]{8}")))
                field("inputV",0,400.0); field("faultV",1,400.0); field("outputV",2,400.0)
                if (field("loadPct",3,300.0) == 0.0) quality["loadPct"] = "questionable"
                field("inputHz",4,100.0)
                val cell = field("batteryRaw",5,60.0,"unverified")!!
                if (parts[7][4] == '0' && cell in 1.0..3.0) {
                    put("bankV",kotlin.math.round(cell*1200)/100)
                    quality["bankV"] = "estimated from 12 cells"
                }
                field("temperatureC",6,150.0, optional = true); put("bits",parts.last())
            }
            Command.QBV -> {
                require(parts.size == 5)
                field("bankV",0,60.0); field("units",1,99.0); field("groups",2,99.0,"unverified")
                field("chargePct",3,100.0,"unreliable estimate",true)
                field("runtimeMin",4,9999.0,"unreliable estimate",true)
            }
            Command.QMOD -> { expect("[PSYLBTFECD]"); put("mode",body) }
            Command.QWS -> { expect("[01]{58}|[01]{64}"); put("bits",body) }
            Command.QTPR -> {
                require(parts.size == 4)
                repeat(4) { field("sensor${it + 1}C", it,150.0, optional = true) }
            }
            Command.QFLAG -> {
                expect("E[a-z]*D[a-z]*")
                put("enabled",body.substringAfter('E').substringBefore('D'))
                put("disabled",body.substringAfter('D'))
            }
            Command.I -> {
                expect("""\s*WPHVT1K0L\s+\d{5}\.\d{2}""")
                put("model",parts[0]); put("firmware",parts[1])
            }
            Command.F, Command.QRI -> {
                expect("""\d{3}\.\d \d{3} \d{3}\.\d \d{2}\.\d""")
                val v = field("voltageV",0,400.0)!!
                val a = field("currentA",1,40.0)!!
                field("nominalBankV",2,60.0); field("frequencyHz",3,100.0)
                put("legacyVA",v*a); quality["legacyVA"] = "derived legacy"
            }
            Command.QVFW -> { expect("""VERFW:\d{5}\.\d{2}"""); put("firmware",body.drop(6)) }
            Command.Q5 -> { expect("[0-9]{8}"); put("date",LocalDate.parse(body,DateTimeFormatter.BASIC_ISO_DATE).toString()) }
            Command.QID -> { expect("[0-9]{19}"); put("serial",if(body.all { it=='0' }) JsonNull else JsonPrimitive("redacted")) }
            Command.QLDL -> { expect("""\d{3} \d{3}"""); field("minPct",0,300.0,"unverified"); field("maxPct",1,300.0,"unverified") }
            Command.QBYV,Command.QHE -> { expect("""\d{3} \d{3}"""); field("upperV",0,400.0); field("lowerV",1,400.0) }
            Command.QBYF,Command.QFRE -> { expect("""\d{2}\.\d \d{2}\.\d"""); field("upperHz",0,100.0); field("lowerHz",1,100.0) }
            Command.QV -> { expect("""\d{3}"""); field("voltageV",0,400.0) }
            Command.QBCO -> { expect("""\d\.\d\d \d\d\.\d\d \d\d\.\d\d"""); repeat(3) { field("raw$it",it,60.0,"unverified") } }
            Command.QVB,Command.QVC -> {
                expect(if(command == Command.QVB) "VBS[+-][0-9]{2}" else "V[+-][0-9]{2}")
                put("calibration",body); quality["calibration"] = "unverified"
            }
        }
    }
    return Reading(command,raw,ts,data,quality)
}

@Serializable
data class Capability(val description: String, val discovery: String, val validated: Boolean)

object Profile {
    private val scan = wire.parseToJsonElement(resource("discovery.json")).jsonObject
    private val entries = scan.getValue("commands").jsonObject
    private val final = scan.getValue("final_snapshot").jsonObject
    fun recorded(c: Command, mains: Boolean = true): String {
        val row = (if (mains) final[c.name] else null) ?: entries.getValue(c.name)
        return row.jsonObject.getValue("raw").jsonPrimitive.content
    }
    val capabilities = entries.mapValues { (key, value) ->
        val row = value.jsonObject
        val cmd = Command.lookup(key)
        Capability(row["description"]?.jsonPrimitive?.content ?: "Fault query",
            row.getValue("status").jsonPrimitive.content, cmd != null && runCatching {
                parse(cmd, recorded(cmd,false)); parse(cmd, recorded(cmd))
            }.isSuccess)
    }
    val device = buildJsonObject {
        put("profile","FARBER PI01"); put("model","WPHVT1K0L"); put("usb","0665:5161")
        put("firmware","00678.14"); put("firmwareDate","2019-11-28")
        put("ratedVA",1000); put("ratedWDerived",800); put("ratedPF",0.8)
        put("nominalV",230); put("nominalHz",50); put("legacyA",4); put("legacyVADerived",920)
        put("physicalBank","2 × ASWAR 12 V 18 Ah in series"); put("nominalBankV",24); put("nominalWh",432)
        put("source","reference profile and user configuration")
        put("unavailable",JsonArray(listOf("live watts","live power factor","charging current","battery health").map(::JsonPrimitive)))
    }
}
