package power

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

/** The only owner of the transport. Due polls run before a queued diagnostic. */
class Monitor(
    val transport: Transport, val history: History,
    @Volatile var intervals: Intervals = Intervals(),
    @Volatile var retentionDays: Int = 30,
    private val notify: (Event) -> Unit = {}
) {
    private val source = transport.source
    private val flow = MutableStateFlow(Snapshot(source))
    val state = flow.asStateFlow()
    private data class Work(val cmd: Command, val result: CompletableDeferred<Reading>, val allowed: () -> Boolean)
    private val queue = Channel<Work>(8)
    private val reconnect = AtomicBoolean()
    private val refresh = AtomicBoolean()
    private val reread = AtomicBoolean()
    private var batterySince: Long? = null
    private var battery: Boolean? = null
    private var lastAlarm = emptyList<String>()
    private var lastPrune = 0L

    fun reconnect() = reconnect.set(true)
    fun refresh(all: Boolean = false) { refresh.set(true); if (all) reread.set(true) }

    suspend fun query(cmd: Command, allowed: () -> Boolean): Reading = withTimeout(7000) {
        val result = CompletableDeferred<Reading>()
        check(queue.trySend(Work(cmd,result,allowed)).isSuccess) { "Busy or stopped" }
        try { result.await() } finally { result.cancel() }
    }

    private fun safeWrite(block: () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
            flow.update { it.copy(health=it.health.copy(storageError=true)) }
        }
    }
    fun log(type: String, message: String, duration: Long? = null) {
        val e = Event(now(),source,type,message,duration)
        safeWrite { history.event(e) }
        runCatching { notify(e) }
    }

    fun snapshot(): Snapshot {
        val s = state.value
        val time = now()
        val late = s.readings.filter { (key,r) ->
            key in Intervals.defaults && (time-r.ts !in 0..maxOf(8000L,3*intervals.period(key,s.health.latencyMs)))
        }.keys.toList()
        val stale = s.stale || !s.health.connected || s.power == null ||
            time-s.power.ts !in 0..maxOf(8000L,3*intervals.period(Command.QGS,s.health.latencyMs))
        return s.copy(stale=stale,staleCommands=if(!s.health.connected) s.readings.keys.toList() else late)
    }

    private fun publish(r: Reading, elapsed: Long, fallback: Boolean = false) {
        val old = state.value
        val updatePoint = r.command == Command.QGS || fallback
        val point = if(updatePoint) Point.from(r,source) else old.power
        val readings = old.readings + (r.command to r)
        val health = old.health.copy(descriptor=transport.description, successes=old.health.successes+1,
            latencyMs=(old.health.latencyMs*3 + elapsed)/4)
        val (mode,alarms) = if (point == null) "Waiting" to emptyList() else
            analyze(point,readings,snapshot().staleCommands - r.command)
        flow.value = old.copy(timestamp=r.ts,health=health,stale=old.stale && !updatePoint,power=point,mode=mode,readings=readings,alarms=alarms)
        if (point != null && updatePoint) {
            safeWrite {
                history.record(point)
                if (r.ts-lastPrune > 3600000) {
                    history.prune(r.ts-retentionDays.coerceIn(1,365)*86400000L)
                    lastPrune = r.ts
                }
                if (state.value.health.storageError) flow.update { it.copy(health=it.health.copy(storageError=false)) }
            }
            if (point.battery != battery) {
                if (point.battery == true) {
                    batterySince = point.ts
                    log("outage","Running on battery")
                } else if (battery == true) {
                    log("restored","Mains restored",batterySince?.let { (point.ts-it).coerceAtLeast(0) })
                    batterySince = null
                }
                battery = point.battery
            }
        }
        if (alarms != lastAlarm) {
            log(if(alarms.isEmpty()) "clear" else "warning",alarms.joinToString().ifEmpty { "Warnings cleared" })
            lastAlarm = alarms
        }
        if (r.command == Command.Q1 && !fallback && point != null && r.ts-point.ts < 5000 &&
            kotlin.math.abs((r.n("outputV") ?: 0.0) - (point.outputV ?: 0.0)) > 5) {
            log("validation","Q1 and QGS output differ by more than 5 V")
        }
    }

    private fun read(c: Command, fallback: Boolean = false): Reading {
        val start = ticks()
        val raw = transport.exchange(c)
        val reading = try { parse(c,raw) }
        catch (_: Exception) { throw IllegalArgumentException("Invalid ${c.name} reply") }
        publish(reading,ticks()-start,fallback)
        return reading
    }

    private fun offline(message: String) {
        val old = flow.value
        flow.value = old.copy(stale=true,health=old.health.copy(connected=false, message=message,
            lastError=message, failures=old.health.failures+1, descriptor=transport.description))
        if (old.health.message != message) log("disconnect",message)
        runCatching { transport.close() }
    }

    suspend fun run() = withContext(Dispatchers.IO) {
        val due = linkedMapOf<Command,Long>()
        val startup = ArrayDeque<Command>()
        var backoff = 1
        var fallbackNext = false
        fun schedule() {
            val start = ticks()
            due.clear()
            Intervals.defaults.keys.forEach { due[it] = start }
            startup.clear()
            startup.addAll(Command.entries.filter { it !in due && it != Command.QPI && it != Command.QMD })
        }
        try {
            safeWrite {
                val previous = history.events(source,0,Long.MAX_VALUE,1,true).firstOrNull()
                if (previous?.type == "outage") { battery = true; batterySince = previous.ts }
            }
            while (isActive) {
                var work: Work? = null
                var command: Command? = null
                try {
                    if (reconnect.getAndSet(false)) {
                        transport.close()
                        flow.update { it.copy(stale=true,health=it.health.copy(connected=false,message="Reconnecting")) }
                    }
                    if (!flow.value.health.connected) {
                        read(Command.QPI)
                        read(Command.QMD)
                        flow.update { it.copy(health=it.health.copy(connected=true,message="Connected")) }
                        log("connected","PI01 profile verified")
                        schedule()
                        if (fallbackNext) {
                            fallbackNext = false
                            read(Command.Q1,true)
                            due[Command.QGS] = ticks()+4000
                        }
                    }
                    if (reread.getAndSet(false)) schedule()
                    if (refresh.getAndSet(false)) due[Command.QGS] = ticks()
                    val time = ticks()
                    val next = due.minBy { it.value }
                    command = when {
                        next.value <= time -> next.key
                        startup.isNotEmpty() -> startup.removeFirst()
                        else -> {
                            work = queue.tryReceive().getOrNull()
                            if (work == null) { delay(minOf(120,next.value-time)); continue }
                            if (!work.result.isActive || !work.allowed()) {
                                work.result.completeExceptionally(SecurityException("Developer access expired"))
                                continue
                            }
                            work.cmd
                        }
                    }
                    val r = read(command)
                    if (command == Command.QGS) backoff = 1
                    if (command in due && work == null)
                        due[command] = ticks()+intervals.period(command,flow.value.health.latencyMs)
                    work?.result?.complete(r)
                    delay(35)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    val message = when(e) {
                        is SecurityException -> "USB permission required"
                        is java.io.IOException -> e.message ?: "USB unavailable"
                        is IllegalArgumentException -> "Invalid ${command?.name ?: "identity"} reply"
                        else -> "Communication failed"
                    }
                    work?.result?.completeExceptionally(IllegalStateException(message))
                    fallbackNext = command == Command.QGS
                    offline(message)
                    repeat(backoff*10) { if (!reconnect.get()) delay(100) }
                    backoff = minOf(backoff*2,15)
                }
            }
        } finally {
            queue.close()
            while (true) (queue.tryReceive().getOrNull() ?: break).result.cancel()
            runCatching { transport.close() }
            flow.update { it.copy(health=it.health.copy(connected=false,message="Stopped")) }
        }
    }
}
