package power

import java.io.Closeable
import java.io.IOException
import java.util.Locale
import kotlin.math.sin

/** Blocking, bounded, only called by the monitor worker. */
interface Transport : Closeable {
    val source: String
    val description: String
    fun exchange(command: Command): String
}

enum class Scenario {
    MAINS, OUTAGE, RESTORATION, DISCHARGE, CHARGING, HEAVY, ZERO_LOAD, LOW_BATTERY,
    OVERLOAD, HOT, MALFORMED, TIMEOUT, DISCONNECTED, RECOVERY
}

class Simulator(private val replay: Boolean = false, private val clock: () -> Long = ::ticks) : Transport {
    override val source = if (replay) "Replay" else "Simulation"
    @Volatile private var start = clock()
    @Volatile var scenario = Scenario.MAINS
        set(value) { start = clock(); field = value }
    override val description get() = if (replay) "Captured PI01 replies" else scenario.name
    override fun close() = Unit
    override fun exchange(command: Command): String {
        val t = (clock() - start) / 1000.0
        if (replay) return Profile.recorded(command, t.toInt() % 60 >= 30)
        val scene = scenario
        if (scene == Scenario.DISCONNECTED || scene == Scenario.RECOVERY && t < 5) throw IOException("USB disconnected")
        if (scene == Scenario.TIMEOUT) throw IOException("USB request timed out")
        if (scene == Scenario.MALFORMED && command == Command.QGS) return "(?.! 0"
        val low = scene == Scenario.LOW_BATTERY
        val battery = low || scene == Scenario.OUTAGE || scene == Scenario.DISCHARGE ||
            scene == Scenario.RESTORATION && t < 10
        val load = when (scene) {
            Scenario.HEAVY -> 83
            Scenario.OVERLOAD -> 113
            Scenario.ZERO_LOAD -> if (t.toInt() % 8 < 4) 0 else 18
            else -> (20 + 4*sin(t/9) + 2*sin(t/3)).toInt()
        }
        val input = if (battery) 0.0 else 222 + 2.8*sin(t/7) + 1.4*sin(t/2)
        val hz = if (battery) 0.0 else 50.1+0.2*sin(t/8)
        val out = 229.8+0.4*sin(t/5)
        val temp = if (scene == Scenario.HOT) 72.5 else 22.0 + load/12.0 + sin(t/30)
        val bank = when {
            low -> 21.8
            battery -> (25.3-t/90).coerceAtLeast(22.0)
            scene == Scenario.CHARGING || scene == Scenario.RESTORATION -> (25.0+t/75).coerceAtMost(27.5)
            else -> 27.4
        }
        val pct = when {
            low -> 7
            battery -> (81-t/5).toInt().coerceAtLeast(10)
            scene == Scenario.CHARGING || scene == Scenario.RESTORATION -> (32+t/5).toInt().coerceAtMost(100)
            else -> 73
        }
        val flags = (if (battery) "1" else "0") + (if (low) "1" else "0")
        fun fmt(template: String, vararg args: Any) = String.format(Locale.US, template, *args)
        return when(command) {
            Command.QGS -> fmt("(%05.1f %04.1f %05.1f 50.0 %05.1f %03d 378.3 382.0 %05.1f ---.- %05.1f 10${flags}00000001",
                input,hz,out,load*0.041,load,bank,temp)
            Command.Q1 -> fmt("(%05.1f 222.0 %05.1f %03d %04.1f %.2f %04.1f ${flags}000001",input,out,load,hz,bank/12,temp)
            Command.QMOD -> if (battery) "(B" else "(L"
            Command.QTPR -> fmt("(%05.1f %05.1f %05.1f ---.-",temp,temp+3,temp-1)
            Command.QBV -> fmt("(%05.1f 02 05 %03d %03d",bank,pct,pct*11)
            Command.QWS -> "(" + (if (low || temp>60 || load>100) "1" else "0") + "0".repeat(63)
            else -> Profile.recorded(command)
        }
    }
}
