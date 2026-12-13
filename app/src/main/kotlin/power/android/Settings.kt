package power.android

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings as AndroidSettings
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.os.Build
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.*
import power.*

@Composable private fun SecureScreen() {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
@Composable private fun togglePreference(app: PowerApp,name: String,label: String,initial: Boolean=false,
    change: (Boolean)->Unit={}): Boolean {
    var selected by remember(name) { mutableStateOf(app.prefs.getBoolean(name,initial)) }
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(selected,role=Role.Switch) {
        selected=it
        app.prefs.edit { putBoolean(name,it) }
        change(it)
    },verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f))
        Switch(selected,null)
    }
    return selected
}

@Composable private fun NotificationPrompt(app: PowerApp,permission: ()->Unit) {
    val notifications=app.getSystemService(NotificationManager::class.java)
    val activity=LocalActivity.current
    var blocked by remember { mutableStateOf(false) }
    var needsPermission by remember { mutableStateOf(false) }
    var requested by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(app) {
        needsPermission=Build.VERSION.SDK_INT>=33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
        blocked=!notifications.areNotificationsEnabled() ||
            notifications.getNotificationChannel("alerts")?.importance==NotificationManager.IMPORTANCE_NONE
        onPauseOrDispose {}
    }
    if(needsPermission || blocked) {
        Note("Android is blocking alerts. Allow notifications to hear about outages and warnings.")
        if(needsPermission && !requested) {
            TextButton({ requested=true; permission() }) { Text("Allow Android notifications") }
        } else {
            TextButton({
                runCatching {
                    activity?.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE,app.packageName))
                }.onFailure { app.problem.value="Open Android Settings → Apps → Voltstead → Notifications." }
            }) { Text("Open notification settings") }
        }
    }
}

@Composable fun Settings(app: PowerApp,m: Monitor?,source: String,net: NetworkState,tick: Long,theme: String,
    setTheme: (String)->Unit,connect: ()->Unit,permission: ()->Unit,developer: ()->Unit) {
    SecureScreen()
    Panel("Monitoring") {
        Choices(listOf("Simulation","Replay","USB"),if(m==null) "" else source) {
            if(it=="USB") connect() else if(m==null || it!=source) app.start(it)
        }
        if(source=="Simulation" && m?.transport is Simulator) {
            val sim=m.transport as Simulator
            var scene by remember(sim) { mutableStateOf(sim.scenario.name) }
            Note("Swipe through sample scenarios. Try Restoration to see a short outage and the return of mains power.")
            val scenes = remember { Scenario.entries.associateBy { it.name.lowercase().replace('_',' ').replaceFirstChar(Char::uppercaseChar) } }
            Choices(scenes.keys.toList(),scenes.entries.first { it.value.name==scene }.key) {
                val next=scenes.getValue(it)
                scene=next.name
                sim.scenario=next
                m.reconnect()
            }
        }
        if(source=="Replay") Note("Recorded battery and mains snapshots alternate every 30 seconds.")
        if(m!=null) OutlinedButton({app.stopMonitoring()}) { Text("Stop monitoring") }
        else Button({ if(source=="USB") connect() else app.start(source) }) { Text("Start $source") }
    }
    DashboardSettings(app,m,net,tick,developer)
    Panel("Alerts & power") {
        if(togglePreference(app,"alerts","Outage and warning alerts",true)) NotificationPrompt(app,permission)
        togglePreference(app,"awake","Keep CPU awake for USB")
        Note("Uses short, renewable wake locks. Disabled when the phone reports low battery.")
        var expanded by rememberSaveable { mutableStateOf(false) }
        TextButton({expanded=!expanded}) { Text("Polling intervals") }
        if(expanded) Intervals.defaults.forEach { (cmd,seconds) ->
            var current by remember { mutableIntStateOf(app.prefs.getInt(cmd.name,seconds)) }
            Detail(cmd.name,"$current s")
            Slider(current.toFloat(),{ current=it.toInt() },valueRange=seconds.toFloat()..seconds*10f,
                modifier=Modifier.semantics { contentDescription="${cmd.name} polling interval in seconds" },
                onValueChangeFinished={ app.prefs.edit { putInt(cmd.name,current) }; m?.intervals=app.intervals(); m?.refresh(true) })
        }
    }
    Panel("Preferences") {
        Note("Theme")
        Choices(listOf("System","Light","Dark"),theme,setTheme)
        var days by remember { mutableIntStateOf(app.prefs.getInt("retention",30)) }
        Note("Live history retention · days")
        Choices(listOf("1","7","30","90","365"),days.toString()) {
            days=it.toInt(); app.prefs.edit { putInt("retention",days) }; m?.retentionDays=days
        }
        Note("Imported samples are kept separately. Shorter retention removes older live data during cleanup.")
        Detail(stringResource(R.string.app_name),"v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    }
    Export(app,source)
}
@Composable fun Export(app: PowerApp,source: String) {
    val scope=rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var json by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(source) }
    fun perform(block: ()->String) {
        status="Working…"
        scope.launch {
            status=withContext(Dispatchers.IO) { runCatching(block).getOrDefault("Could not process the file. Check format and storage.") }
        }
    }
    val save=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        if(uri!=null) perform {
            var count=0
            requireNotNull(app.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { out ->
                if(json) out.write("[") else out.write(csvHeader+"\n")
                var before=Long.MAX_VALUE
                while(true) {
                    val rows=app.history.page(selected,0,before,500)
                    if(rows.isEmpty()) break
                    for(r in rows) {
                        if(json) {
                            if(count>0) out.write(",")
                            out.write(wire.encodeToString(r))
                        } else out.write(r.csv()+"\n")
                        count++
                    }
                    before=rows.last().ts
                }
                if(json) out.write("]")
            }
            "$count samples saved"
        }
    }
    val load=rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if(uri!=null) perform { app.history.importTermux(app,uri) }
    }
    Panel("Transfer history") {
        Note("Save all $source readings, including dates outside the chart. Keep exported files private.")
        val busy=status=="Working…"
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf("CSV","JSON").forEach { type ->
                TextButton({
                    json=type=="JSON"
                    selected=source
                    save.launch("voltstead-$source.${type.lowercase()}")
                },enabled=!busy) { Text("Save $type") }
            }
        }
        Note("Use a copy of the Termux SQLite database up to 256 MiB. View imported samples under History → Termux → All.")
        OutlinedButton({ load.launch(arrayOf("*/*")) },enabled=!busy) { Text("Import Termux copy") }
        if(status.isNotBlank()) Note(status)
    }
}

@Composable fun Developer(app: PowerApp,m: Monitor?,tick: Long) {
    SecureScreen()
    val scope=rememberCoroutineScope()
    val network by app.network.collectAsStateWithLifecycle()
    val console=remember(m) { m?.let(app::console) }
    var enabled by remember(tick) { mutableStateOf(app.access.developer()) }
    var authMessage by remember { mutableStateOf("") }
    val unlock=rememberLauncherForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode==Activity.RESULT_OK && m!=null && app.monitor.value===m) {
            app.access.enableDeveloper()
            enabled=true
            authMessage=""
            scope.launch(Dispatchers.IO) { m.log("audit","Developer enabled locally") }
        } else {
            authMessage="Device confirmation cancelled"
            scope.launch(Dispatchers.IO) { m?.log("audit","Developer confirmation cancelled") }
        }
    }
    var line by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val results=remember(m) { mutableStateListOf<Result>() }
    var exportState by remember { mutableStateOf("") }
    val save=rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        val content=wire.encodeToString(results.toList())
        if(uri!=null) scope.launch {
            exportState=withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(app.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(content) }
                    "Saved"
                }.getOrDefault("Save failed")
            }
        }
    }
    if(m==null || console==null) { Note("Start monitoring to use the console."); return }
    Panel("Read-only diagnostics") {
        Note("Separate access for 15 minutes. Every operation is logged. No UPS controls or shell.")
        Button({
            if(enabled) {
                app.access.disableDeveloper()
                enabled=false
                scope.launch(Dispatchers.IO) { m.log("audit","Developer revoked locally") }
            } else {
                @Suppress("DEPRECATION")
                val confirm=app.getSystemService(KeyguardManager::class.java)
                    .createConfirmDeviceCredentialIntent(app.getString(R.string.app_name),"Allow read-only diagnostics for 15 minutes")
                if(confirm!=null) unlock.launch(confirm)
                else authMessage="Set an Android screen lock to authenticate developer access."
            }
        }) { Text(if(enabled) "Revoke developer access" else "Enable for 15 minutes") }
        if(authMessage.isNotEmpty()) Note(authMessage)
        if(enabled) {
            Detail("Time left","${app.access.remaining()/1000} s")
            if(network.url.isNotEmpty()) {
                Note("One-use developer code")
                Text(app.access.devCode(),fontFamily=FontFamily.Monospace,fontSize=21.sp,letterSpacing=2.sp)
            }
            Note(m.snapshot().health.descriptor)
        }
    }
    LaunchedEffect(enabled) { if(!enabled) results.clear() }
    if(!enabled) return
    Panel("Console") {
        OutlinedTextField(line,{ line=it.take(140) },label={Text("Command")},singleLine=true,modifier=Modifier.fillMaxWidth())
        val suggestions = (results.map { it.command }+Console.commands).distinct().filter { it.contains(line,true) }
        Choices(suggestions.take(14),line) { line=it }
        Note("Separate up to four commands with commas. Use fixture QGS to inspect a captured reply.")
        Button({
            busy=true
            val lines=line.split(',').map(String::trim)
            scope.launch {
                try {
                    for (c in lines.take(4)) {
                        if(!app.access.developer()) break
                        val result = withContext(Dispatchers.IO) { console.execute(c,app.access::developer) }
                        results.add(0,result)
                        if(results.size>30) results.removeAt(results.lastIndex)
                    }
                } finally { busy=false }
            }
        },enabled=!busy && line.isNotBlank() && line.count { it==',' }<=3) { Text(if(busy) "Running…" else "Run") }
    }
    if(results.isNotEmpty()) Panel("Output") {
        OutlinedTextField(search,{search=it},label={Text("Filter results")},singleLine=true)
        TextButton({save.launch("voltstead-diagnostics.json")}) { Text("Export JSON") }
        if(exportState.isNotEmpty()) Note(exportState)
        results.forEach { r ->
            val text=wire.encodeToString(r)
            if(text.contains(search,true)) {
                Detail(r.command,"${r.durationMs} ms")
                Raw(text.take(3000))
                TextButton({app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Result",text))}) { Text("Copy full result") }
                HorizontalDivider()
            }
        }
    }
}

@Composable fun DashboardSettings(app: PowerApp,m: Monitor?,net: NetworkState,tick: Long,developer: ()->Unit) {
    var local by remember { mutableStateOf(app.prefs.getBoolean("loopback",false)) }
    var port by remember { mutableIntStateOf(app.prefs.getInt("port",9443)) }
    Panel("Local dashboard") {
        Choices(listOf("Private Wi-Fi","ADB only"),if(local) "ADB only" else "Private Wi-Fi") {
            val next=it=="ADB only"
            if(next!=local) {
                local=next
                app.access.revoke()
                app.prefs.edit { putBoolean("loopback",local) }
            }
        }
        Note(if(local) "Only this phone and computers with an ADB tunnel can connect."
            else "Use a trusted Wi-Fi network. Connect your computer to the same network as this phone.")
        val enabled=togglePreference(app,"server","Enable HTTPS gateway") { if(!it) app.access.revoke() }
        // The listener rebinds asynchronously. Never offer the previous URL during a change.
        val ready=enabled && m!=null && net.url.startsWith("https://") &&
            net.url.endsWith(":$port") && local==net.url.startsWith("https://127.0.0.1:") &&
            net.fingerprint.isNotBlank()
        when {
            !enabled -> Note("Enable sharing to open the dashboard in a browser.")
            m==null -> Note("Start monitoring above to bring the dashboard online.")
            ready -> DashboardLink(app,net,tick,local,port)
            else -> Detail("Server",if(net.url.isNotEmpty() || net.status=="Off") "Starting…" else net.status)
        }
        var editing by rememberSaveable { mutableStateOf(false) }
        TextButton({ editing=!editing }) { Text(if(editing) "Cancel port change" else "Change HTTPS port · $port") }
        if(editing) {
            var value by rememberSaveable { mutableStateOf(port.toString()) }
            val next=value.toIntOrNull()
            val valid=next!=null && next in 1024..65535
            OutlinedTextField(value,{value=it.filter { c -> c in '0'..'9' }.take(5)},label={Text("HTTPS port")},
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true,isError=!valid,
                supportingText={Text(if(valid) "Changing the port disconnects paired devices." else "Choose a port from 1024 to 65535.")},
                modifier=Modifier.fillMaxWidth())
            Button({
                port=requireNotNull(next)
                app.access.revoke()
                app.prefs.edit { putInt("port",port) }
                editing=false
            },enabled=valid && next!=port) { Text("Apply port") }
        }
        OutlinedButton(developer) { Text("Developer access") }
    }
}

@Composable private fun DashboardLink(app: PowerApp,net: NetworkState,tick: Long,local: Boolean,port: Int) {
    val browser=LocalUriHandler.current
    var feedback by remember(net.url) { mutableStateOf("") }
    Detail("Server",net.status)
    Text("1. Open the full address",fontWeight=FontWeight.SemiBold)
    if(local) {
        Note("On a computer, run this first with ADB connected.")
        Raw("adb forward tcp:$port tcp:$port")
    } else {
        val image=remember(net.url) {
            val matrix=QRCodeWriter().encode(net.url,BarcodeFormat.QR_CODE,400,400)
            val pixels=IntArray(160000) { if(matrix[it%400,it/400]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
            Bitmap.createBitmap(pixels,400,400,Bitmap.Config.ARGB_8888).asImageBitmap()
        }
        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
            Image(image,"Scan to open the HTTPS address on another device",Modifier.size(160.dp))
        }
    }
    Raw(net.url)
    Note("Keep https:// and the port. A bare IP address can open an empty page.")
    Button({
        feedback=if(runCatching { browser.openUri(net.url) }.isSuccess) "" else "Copy the address and paste it into your browser."
    }) { Text("Open dashboard") }
    OutlinedButton({
        feedback=runCatching {
            app.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Dashboard URL",net.url))
            "HTTPS address copied"
        }.getOrDefault("Could not copy. Select the address above.")
    }) { Text("Copy HTTPS address") }
    if(feedback.isNotEmpty()) Note(feedback)
    Text("2. Verify the certificate",fontWeight=FontWeight.SemiBold)
    Note("Compare every digit of the browser’s SHA-256 fingerprint with this one. Only continue if they match.")
    Raw(net.fingerprint)
    Text("3. Enter the viewer code",fontWeight=FontWeight.SemiBold)
    Text(remember(tick) { app.access.pairCode() },fontFamily=FontFamily.Monospace,fontSize=20.sp,letterSpacing=1.sp)
    Note("The code changes after one use or five minutes. Reloading the page requires a fresh code.")
    TextButton({
        app.access.revoke()
        feedback="All sessions revoked"
    }) { Text("Revoke all sessions") }
    if(!local) Note("If only this phone connects, check for guest Wi-Fi, client isolation or a VPN.")
}
