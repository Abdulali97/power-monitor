package power.android

import android.Manifest
import android.app.PendingIntent
import android.content.*
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import power.*
import java.text.DateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    private val app get() = application as PowerApp
    private val grant = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action!=USB_ACCESS) return
            if (app.usb.target()?.let(app.usb::hasPermission)==true) app.start("USB")
            else app.problem.value="USB permission denied. Tap Connect USB to retry."
        }
    }
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private fun connect() {
        val device = app.usb.target()
        when {
            device==null -> app.problem.value="Connect one FARBER 0665:5161 UPS via OTG, then retry."
            app.usb.hasPermission(device) -> app.start("USB")
            else -> {
                app.problem.value="Waiting for USB permission…"
                app.usb.requestPermission(device, PendingIntent.getBroadcast(this,3,Intent(USB_ACCESS).setPackage(packageName),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ContextCompat.registerReceiver(this,grant,IntentFilter(USB_ACCESS),ContextCompat.RECEIVER_NOT_EXPORTED)
        if (savedInstanceState==null && app.monitor.value==null) {
            if(intent.action==UsbManager.ACTION_USB_DEVICE_ATTACHED) connect()
            else if(app.prefs.getBoolean("running",true)) {
                val selected = app.prefs.getString("source","Simulation")!!
                if(selected=="USB") connect() else app.start(selected)
            }
        }
        setContent { PowerUi(app,::connect) { if(Build.VERSION.SDK_INT>=33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if(intent.action==UsbManager.ACTION_USB_DEVICE_ATTACHED) connect()
    }
    override fun onDestroy() { unregisterReceiver(grant); super.onDestroy() }
}

val green = Color(0xff67E6A4)
val amber = Color(0xffffba62)
val slate = Color(0xff9DADC1)
val ink = Color(0xff101514)
private val darkPalette = darkColorScheme(primary=green,onPrimary=ink,secondary=slate,
    background=Color(0xff0D1115),onBackground=Color(0xffF2F6F8),surface=Color(0xff171D23),
    onSurface=Color(0xffF2F6F8),surfaceVariant=Color(0xff222B33),onSurfaceVariant=Color(0xffA8B6C4),
    secondaryContainer=Color(0xff1A3A31),onSecondaryContainer=green,outline=Color(0xff62727F),error=Color(0xffFF9396))
private val lightPalette = lightColorScheme(primary=Color(0xff006C43),onPrimary=Color.White,secondary=Color(0xff506079),
    background=Color(0xffF1F5F6),surface=Color.White,onSurface=ink,onBackground=ink,surfaceVariant=Color(0xffE5ECEF),
    onSurfaceVariant=Color(0xff495B63),secondaryContainer=Color(0xffD4F8E4),onSecondaryContainer=Color(0xff00613E))
val colors @Composable get() = MaterialTheme.colorScheme
val muted @Composable get() = colors.onSurfaceVariant
val warning @Composable get() = if(colors.primary==green) amber else Color(0xff915300)
fun fmt(v: Double?, unit: String="", digits: Int=1) = v?.let { String.format(Locale.US,"%.${digits}f",it)+unit } ?: "—"
fun stamp(ts: Long?) = ts?.let { DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(it)) } ?: "No samples"

@Composable fun PowerUi(app: PowerApp, connect: ()->Unit, permission: ()->Unit) {
    var theme by remember { mutableStateOf(app.prefs.getString("theme","System")!!) }
    val dark = theme=="Dark" || theme=="System" && isSystemInDarkTheme()
    MaterialTheme(colorScheme=if(dark) darkPalette else lightPalette) {
        var page by rememberSaveable { mutableIntStateOf(0) }
        val monitor by app.monitor.collectAsStateWithLifecycle()
        val problem by app.problem.collectAsStateWithLifecycle()
        val network by app.network.collectAsStateWithLifecycle()
        val tick by produceState(now()) { while(true) { value=now(); delay(1000) } }
        val s = remember(monitor,tick) { monitor?.snapshot() }
        val source = s?.source ?: app.prefs.getString("source","Simulation")!!
        val tabs = listOf("Overview","Battery","History","Device","Settings")
        val icons = listOf(Icons.Default.Home,Icons.Default.Favorite,Icons.Default.DateRange,Icons.Default.Info,Icons.Default.Settings)
        BackHandler(page!=0) { page=if(page==5) 3 else 0 }
        Scaffold(bottomBar={
            NavigationBar(containerColor=colors.surface) {
                tabs.forEachIndexed { i,label ->
                    NavigationBarItem(page==i || (page==5 && i==3),{page=i},
                        icon={ Icon(icons[i],null) },label={Text(label,fontSize=11.sp,maxLines=1)})
                }
            }
        }) { insets ->
            Column(Modifier.padding(insets).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.icon),null,Modifier.size(32.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Power Monitor",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=19.sp)
                    Tag(if(monitor==null) "Stopped" else source,if(source=="USB" && monitor!=null) colors.primary else warning)
                }
                key(page) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=18.dp)
                        .padding(top=6.dp,bottom=22.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        if(page!=0) Text(tabs.getOrNull(page) ?: "Developer",fontSize=30.sp,fontWeight=FontWeight.Bold)
                        if(problem.isNotEmpty()) Text(problem,color=colors.error)
                        if(s?.health?.storageError==true) Text("History write failed. Check phone storage.",color=colors.error)
                        if(s?.stale==true && page!=0) Text("Stale data · ${s.health.message}",color=warning)
                        when(page) {
                            0 -> {
                                Overview(s,network) { page=4 }
                                if(s==null || source!="USB" || s.stale) {
                                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Button(connect) { Text("Connect USB") }
                                        if (s==null) OutlinedButton({app.start(source)}) { Text("Start $source") }
                                    }
                                }
                            }
                            1 -> Battery(app,s,source)
                            2 -> Timeline(app,source,s?.power?.ts)
                            3 -> Device(s) { page=5 }
                            4 -> Settings(app,monitor,source,network,tick,theme,
                                { theme=it; app.prefs.edit { putString("theme",it) } },connect,permission) { page=5 }
                            5 -> Developer(app,monitor,tick)
                        }
                    }
                }
            }
        }
    }
}

@Composable fun Panel(title: String="",content: @Composable ColumnScope.()->Unit) {
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),color=colors.surface) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(title.isNotEmpty()) Text(title,fontWeight=FontWeight.SemiBold,fontSize=18.sp)
            content()
        }
    }
}
@Composable fun Tag(label: String,color: Color) {
    Text(label,Modifier.clip(RoundedCornerShape(100.dp)).background(color.copy(alpha=.12f)).padding(horizontal=12.dp,vertical=6.dp),
        color=color,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
}
@Composable fun Note(value: String) { Text(value,color=muted,fontSize=14.sp,lineHeight=21.sp) }
@Composable fun Detail(name: String,value: String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(name,Modifier.weight(1f),color=muted,fontSize=14.sp)
        Text(value,fontWeight=FontWeight.Medium,fontSize=14.sp,modifier=Modifier.widthIn(max=182.dp))
    }
}
@Composable fun PairValues(a: String,v: String,b: String,w: String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf(a to v,b to w).forEach { (name,value) ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(colors.surface).padding(15.dp)) {
                Note(name)
                Text(value,fontSize=23.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=6.dp))
            }
        }
    }
}
@Composable fun Choices(values: List<String>,chosen: String,select: (String)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        values.forEach { value -> FilterChip(value==chosen,{ select(value) },{ Text(value) }) }
    }
}

@Composable private fun Overview(s: Snapshot?,net: NetworkState,settings: ()->Unit) {
    val p = s?.power
    val fresh = s!=null && !s.stale
    val accent by animateColorAsState(when {
        !fresh -> muted
        s!!.alarms.isNotEmpty() -> colors.error
        p?.battery==true -> warning
        else -> colors.primary
    },label="Operating status")
    Panel {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(accent,RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(9.dp))
            Text(when {
                s==null -> "Monitoring stopped"
                !fresh && p!=null -> "Stale readings"
                !fresh -> "Waiting for data"
                else -> s.mode
            },fontSize=26.sp,fontWeight=FontWeight.Bold)
        }
        Note(if(fresh) "WPHVT1K0L  ·  Updated ${stamp(p?.ts)}" else s?.health?.message ?: "Start monitoring in Settings")
        if (p!=null) {
            val path = if(fresh) accent else muted
            Canvas(Modifier.fillMaxWidth().height(54.dp)) {
                val y = size.height*.5f
                val r = 19.dp.toPx()
                val centers = listOf(size.width*.15f,size.width*.50f,size.width*.85f)
                for(i in 0..1) {
                    val start=centers[i]+r
                    val end=centers[i+1]-r
                    drawLine(path,Offset(start,y),Offset(end,y),2.dp.toPx())
                    val mid = (start+end)/2
                    for (d in listOf(-1,1)) drawLine(path,Offset(mid-4.dp.toPx(),y+d*5.dp.toPx()),Offset(mid+2.dp.toPx(),y),2.dp.toPx())
                }
                centers.forEachIndexed { i,x ->
                    drawCircle(path.copy(alpha=.14f),r,Offset(x,y))
                    val u = 1.dp.toPx()
                    if(i==0) {
                        for(j in -8..7) drawLine(path,Offset(x+j*u,y+u*5*kotlin.math.sin(j*.4f)),Offset(x+(j+1)*u,y+u*5*kotlin.math.sin((j+1)*.4f)),2*u)
                    } else {
                        drawRect(path,Offset(x-8*u,y-7*u),androidx.compose.ui.geometry.Size(16*u,14*u),
                            style=androidx.compose.ui.graphics.drawscope.Stroke(1.8f*u))
                        if(i==1) drawCircle(path,2*u,Offset(x,y))
                        else drawLine(path,Offset(x-5*u,y+10*u),Offset(x+5*u,y+10*u),2*u)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                listOf((if(p.battery==true) "Battery" else "Grid") to fmt(if(p.battery==true) p.bankV else p.inputV," V"),
                    "UPS" to fmt(p.outputV," V"),"Load" to fmt(p.loadPct,"%",0)).forEach { (label,value) ->
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                        Note(label); Text(value,fontWeight=FontWeight.SemiBold,fontSize=16.sp)
                    }
                }
            }
            LinearProgressIndicator(progress={ ((p.loadPct ?: 0.0)/100).toFloat().coerceIn(0f,1f) },
                color=accent,trackColor=colors.surfaceVariant,modifier=Modifier.fillMaxWidth().height(6.dp))
        }
    }
    if (p!=null) {
        PairValues("Grid input",fmt(p.inputV," V"),"UPS output",fmt(p.outputV," V"))
        PairValues("Battery bank",fmt(p.bankV," V"),"Output current",fmt(p.outputA," A"))
        Panel("Electrical") {
            val live = if(p.quality.startsWith("Q1")) s.readings[Command.Q1] else s.readings[Command.QGS]
            Detail("Apparent power · derived",fmt(p.apparentVA," VA"))
            Detail("Input / output Hz","${fmt(live?.n("inputHz"))} / ${fmt(live?.n("outputHz"))}")
            Detail("UPS temperature",fmt(p.temperatureC," °C"))
            Detail("Warnings",when {
                s.stale || Command.QWS in s.staleCommands || Command.QWS !in s.readings -> "Unconfirmed"
                s.alarms.isEmpty() -> "None reported"
                else -> "${s.alarms.size} active"
            })
            s.alarms.forEach { Text(it,color=warning) }
            if(p.quality!="reported") Note(p.quality)
        }
    }
    Panel("Gateway") {
        Detail("Connection",s?.health?.message ?: "Stopped")
        Detail("HTTPS",net.url.ifEmpty { net.status })
        OutlinedButton(settings) { Text("Manage monitoring") }
    }
}
