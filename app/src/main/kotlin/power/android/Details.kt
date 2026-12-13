package power.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import power.*
import java.text.SimpleDateFormat
import java.util.*

@Composable fun Battery(app: PowerApp,s: Snapshot?,source: String) {
    val b = s?.readings?.get(Command.QBV)
    if(s==null) Note("Monitoring is stopped. Your saved $source readings are still shown below.")
    Panel {
        Tag("Firmware estimates · unreliable",warning)
        Note("Charge and runtime fluctuate on this model. Do not use them to plan a shutdown.")
        if (s!=null && Command.QBV in s.staleCommands) Text("Last battery report is stale",color=warning)
        Detail("Reported charge",fmt(b?.n("chargePct"),"%",0))
        Detail("Reported runtime",fmt(b?.n("runtimeMin")," min",0))
        Detail("Last QBV report",stamp(b?.ts))
    }
    PairValues("Bank voltage",fmt(s?.power?.bankV," V"),"Nominal energy","432 Wh")
    Plot(app,source,s?.power?.ts,"bankV",3600000L)
    Panel("Reference battery bank") {
        Note("2 × ASWAR 12 V 18 Ah in series · 24 V nominal. Check your battery labels if your pack differs.")
        Detail("Reported groups",fmt(b?.n("groups"),"",0))
        Note("The group count is unverified. It does not describe the physical pack. Health and charging current are unavailable.")
        Detail("Protection · QBCO",s?.readings?.get(Command.QBCO)?.raw ?: "—")
        Note("Raw thresholds · units unverified")
    }
}
private val labels = linkedMapOf("inputV" to "Grid · V","outputV" to "Output · V","bankV" to "Bank · V",
    "loadPct" to "Load · %","outputA" to "Current · A","apparentVA" to "Power · VA","temperatureC" to "UPS · °C")
fun Point.metric(key: String) = when(key) {
    "inputV" -> inputV; "outputV" -> outputV; "bankV" -> bankV; "loadPct" -> loadPct
    "outputA" -> outputA; "apparentVA" -> apparentVA; else -> temperatureC
}
@Composable fun Timeline(app: PowerApp,active: String,last: Long?) {
    var source by rememberSaveable(active) { mutableStateOf(active) }
    var metric by rememberSaveable { mutableStateOf("inputV") }
    val ranges = linkedMapOf("15 min" to 900000L,"1 hour" to 3600000L,"24 hours" to 86400000L,"7 days" to 604800000L,"All" to 0L)
    var range by rememberSaveable { mutableStateOf("1 hour") }
    Note("Swipe to choose a source, time range and reading. These filters leave monitoring unchanged.")
    Choices(listOf("USB","Simulation","Replay","Termux"),source) { source=it }
    Choices(ranges.keys.toList(),range) { range=it }
    Choices(labels.values.toList(),labels.getValue(metric)) { choice -> metric=labels.entries.first { it.value==choice }.key }
    Plot(app,source,last,metric,ranges.getValue(range))
    var events by remember(source,range) { mutableStateOf<List<Event>?>(null) }
    var failed by remember(source,range) { mutableStateOf(false) }
    LaunchedEffect(source,last,range) {
        events = withContext(Dispatchers.IO) {
            val since = ranges.getValue(range).let { if(it==0L) 0L else now()-it }
            runCatching { app.history.events(source,since,Long.MAX_VALUE,60,false)
                .filter { it.type!="audit" && it.type!="connected" }.take(20) }.getOrNull()
        }
        failed=events==null
    }
    Panel("Outages & events") {
        when {
            failed -> Text("Could not read saved events. Check phone storage.",color=colors.error)
            events==null -> Note("Loading events…")
            source=="Termux" -> Note("Termux imports include readings only.")
            events.isNullOrEmpty() -> Note("No events to show for $source in this range.")
        }
        events.orEmpty().forEach { e ->
            Note(SimpleDateFormat("MMM d · HH:mm:ss",Locale.getDefault()).format(Date(e.ts)))
            Text(e.message + (e.durationMs?.let { " · ${it/1000} s" } ?: ""))
        }
    }
    Export(app,source)
}

@Composable fun Plot(app: PowerApp,source: String,last: Long?,metric: String,range: Long) {
    var data by remember(source,range,metric) { mutableStateOf<Pair<Stats,List<Point>>?>(null) }
    var error by remember(source,range,metric) { mutableStateOf(false) }
    LaunchedEffect(last,range,source,metric) {
        data = withContext(Dispatchers.IO) {
            runCatching {
                val since = if(range==0L) 0L else now()-range
                app.history.stats(source,since,metric) to app.history.series(source,since,250)
            }.getOrNull()
        }
        error=data==null
    }
    Panel(labels.getValue(metric)) {
        val (stats,rows) = data ?: (Stats() to emptyList())
        when {
            error -> Text("History unavailable",color=colors.error)
            data==null -> Note("Loading samples…")
            stats.count==0L || rows.isEmpty() -> Note(if(range==0L) "No saved $source samples for this reading."
                else "No $source samples for this reading. Try a longer range.")
            else -> {
                val color = colors.primary
                val grid = colors.surfaceVariant
                val low = stats.minimum!!
                val high = stats.maximum!!
                val first = rows.first().ts
                val length = (rows.last().ts-first).coerceAtLeast(1)
                Canvas(Modifier.fillMaxWidth().height(140.dp)) {
                    repeat(5) { val y = size.height*it/4; drawLine(grid,Offset(0f,y),Offset(size.width,y)) }
                    var previous: Offset? = null
                    var time = 0L
                    rows.forEach { p ->
                        val n=p.metric(metric)
                        if(n==null) previous=null else {
                            val pt=Offset((p.ts-first).toFloat()/length*size.width,
                                (if(high==low) .5f else 0.93f-0.86f*((n-low)/(high-low)).toFloat())*size.height)
                            if(previous!=null && p.ts-time < maxOf(35000L,length/60))
                                drawLine(color,previous!!,pt,2.dp.toPx())
                            else drawCircle(color,2.dp.toPx(),pt)
                            previous=pt
                            time=p.ts
                        }
                    }
                }
                Detail(if(stats.count==1L) "1 reading" else "${stats.count} readings",source)
                Detail("Min / avg / max",listOf(low,stats.average,high).joinToString(" / ") { fmt(it) })
                val format=SimpleDateFormat("MMM d · HH:mm:ss",Locale.getDefault())
                Note("${format.format(Date(rows.first().ts))}  –  ${format.format(Date(rows.last().ts))}")
            }
        }
    }
}
@Composable fun Device(s: Snapshot?,developer: ()->Unit) {
    Panel("FARBER · reference profile") {
        Detail("Model","WPHVT1K0L")
        Detail("PI01 firmware","00678.14 · 2019-11-28")
        Detail("Rating","1000 VA · 800 W¹")
        Detail("Rated PF","0.8")
        Detail("Nominal","230 V · 50 Hz")
        Detail("Legacy F","4 A · ≈920 VA")
        Note("¹ Derived rating. Live watts and power factor are unavailable.")
        Button(developer) { Text("Developer console") }
    }
    Panel("Temperature probes") {
        val r=s?.readings?.get(Command.QTPR)
        repeat(4) { i -> Detail("Sensor ${i+1}",fmt(r?.n("sensor${i+1}C")," °C")) }
        Note("QTPR · ${stamp(r?.ts)}")
        if(s!=null && Command.QTPR in s.staleCommands) Text("Last temperature report is stale",color=warning)
    }
    Panel("Configuration · raw") {
        if(s==null) Note("Start monitoring to read configuration.")
        s?.configuration()?.forEach { (cmd,r) -> Detail(cmd.name,r.redacted().raw) }
    }
    Panel("Discovery · 50 queries") {
        var all by rememberSaveable { mutableStateOf(false) }
        Note("24 formats verified against captures. Only these information requests are compiled into the driver.")
        TextButton({all=!all}) { Text(if(all) "Collapse" else "View capabilities") }
        if(all) Profile.capabilities.forEach { (name,c) ->
            Detail(name,if(c.validated) "Validated" else c.discovery)
            Note(c.description)
        }
    }
}
@Composable fun Raw(text: String) {
    SelectionContainer { Text(text,fontSize=12.sp,lineHeight=17.sp,fontFamily=FontFamily.Monospace) }
}
