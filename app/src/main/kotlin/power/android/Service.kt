package power.android

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbManager
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.room.Room
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import power.*
import java.util.concurrent.atomic.AtomicBoolean

const val START = "power.START"
const val STOP = "power.STOP"
const val USB_ACCESS = BuildConfig.APPLICATION_ID + ".USB_PERMISSION"

data class NetworkState(val status: String="Off",val url: String="",val fingerprint: String="")

class PowerApp : Application() {
    val prefs by lazy { getSharedPreferences("power",MODE_PRIVATE) }
    val history by lazy {
        RoomHistory(Room.databaseBuilder(this,PowerDatabase::class.java,"power.sqlite")
            .addMigrations(MIGRATE_1_2).build())
    }
    val access = Access(SystemClock::elapsedRealtime)
    val monitor = MutableStateFlow<Monitor?>(null)
    val network = MutableStateFlow(NetworkState())
    val problem = MutableStateFlow("")
    val exclusive = Mutex()
    val usb: UsbManager get() = getSystemService(UsbManager::class.java)
    fun intervals() = Intervals(Intervals.defaults.mapValues { (c,s) -> prefs.getInt(c.name,s) })
    fun console(m: Monitor) = Console(m) { network.value.status }
    fun start(source: String) {
        if (source !in listOf("USB","Simulation","Replay")) return
        problem.value=""
        prefs.edit { putString("source",source); putBoolean("running",true) }
        try {
            ContextCompat.startForegroundService(this,Intent(this,MonitorService::class.java).setAction(START))
        } catch (_: Exception) { problem.value="Open the app and start monitoring again" }
    }
    fun stopMonitoring() {
        prefs.edit { putBoolean("running",false) }
        val monitoringIntent = Intent(this,MonitorService::class.java)
        stopService(monitoringIntent)
    }
}

class MonitorService : Service() {
    private val app get() = application as PowerApp
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var worker: Job? = null
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val lowPhone = AtomicBoolean()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when(intent.action) {
                Intent.ACTION_BATTERY_LOW -> lowPhone.set(true)
                Intent.ACTION_BATTERY_OKAY -> lowPhone.set(false)
                else -> app.monitor.value?.takeIf { it.transport is Usb }?.reconnect()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel("monitor","Monitoring",NotificationManager.IMPORTANCE_LOW))
        notifications.createNotificationChannel(NotificationChannel("alerts","Outages and warnings",NotificationManager.IMPORTANCE_HIGH))
        ContextCompat.registerReceiver(this,receiver,IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(Intent.ACTION_BATTERY_LOW); addAction(Intent.ACTION_BATTERY_OKAY)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onBind(intent: Intent?) = null
    private fun notification(title: String,body: String,alert: Boolean=false): Notification {
        val launch = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this,if(alert) "alerts" else "monitor")
            .setSmallIcon(R.drawable.bolt).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setContentIntent(launch)
            .setOngoing(!alert).setOnlyAlertOnce(!alert).setAutoCancel(alert)
        if (!alert) builder.addAction(R.drawable.bolt,"Stop",
            PendingIntent.getService(this,1,Intent(this,MonitorService::class.java).setAction(STOP),PendingIntent.FLAG_IMMUTABLE))
        return builder.build()
    }
    private fun post(id: Int,n: Notification) {
        if (Build.VERSION.SDK_INT<33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            notifications.notify(id,n)
    }
    private fun alert(e: Event) {
        if (e.type in listOf("outage","restored","warning","disconnect") && app.prefs.getBoolean("alerts",true))
            post(20+e.type.hashCode()%1000,notification("${getString(R.string.app_name)} · ${e.source}",e.message,true))
    }

    override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int {
        if(intent?.action==STOP || !app.prefs.getBoolean("running",false)) {
            app.prefs.edit { putBoolean("running",false) }
            stopSelf()
            return START_NOT_STICKY
        }
        val source = app.prefs.getString("source","Simulation")!!
        if (source=="USB" && app.usb.target()?.let(app.usb::hasPermission)!=true) {
            app.problem.value="Reconnect the UPS and grant USB access"
            stopSelf()
            return START_NOT_STICKY
        }
        val kind = when {
            source=="USB" -> ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            Build.VERSION.SDK_INT>=34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            else -> 0
        }
        try {
            ServiceCompat.startForeground(this,1,notification("${getString(R.string.app_name)} · $source","Starting…"),kind)
        } catch (_: Exception) {
            app.problem.value="Android blocked the service. Start again with the app open."
            stopSelf()
            return START_NOT_STICKY
        }
        worker?.cancel()
        app.access.revoke()
        worker = scope.launch {
            try { app.exclusive.withLock { session(source) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                app.problem.value="Monitoring stopped. Check storage and USB permissions."
                stopSelf(startId)
            }
        }
        return START_STICKY
    }

    private suspend fun session(source: String) = coroutineScope {
        val driver = if(source=="USB") Usb(app.usb) else Simulator(source=="Replay")
        val m = Monitor(driver,app.history,app.intervals(),app.prefs.getInt("retention",30),::alert)
        app.monitor.value=m
        launch { serve(m) }
        launch {
            val wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Voltstead:Usb")
                .apply { setReferenceCounted(false) }
            var last = ""
            try {
                while (isActive) {
                    val s = m.snapshot()
                    if (source=="USB" && !lowPhone.get() && s.health.connected &&
                        app.prefs.getBoolean("awake",false)) wake.acquire(30000)
                    else if (wake.isHeld) wake.release()
                    val title = "$source · ${if(s.stale) s.health.message else s.mode}"
                    val body = listOfNotNull(if(s.stale) "Waiting for fresh data" else s.power?.bankV?.let { "$it V bank" },
                        if(s.stale) null else s.power?.loadPct?.let { "${it.toInt()}% load" },
                        if(lowPhone.get()) "Phone battery low" else null,
                        if(s.health.storageError) "History unavailable" else null, s.alarms.firstOrNull()).joinToString(" · ")
                    if (last!=title+body) { post(1,notification(title,body)); last=title+body }
                    delay(4000)
                }
            } finally { if(wake.isHeld) wake.release() }
        }
        try { m.run() } finally {
            app.monitor.compareAndSet(m,null)
            app.access.revoke()
        }
    }

    private suspend fun serve(m: Monitor) {
        var server: Gateway? = null
        val api = Api(m,app.access,app.console(m))
        try {
            while(currentCoroutineContext().isActive) {
                val enabled = app.prefs.getBoolean("server",false)
                val address = when {
                    !enabled -> null
                    app.prefs.getBoolean("loopback",false) -> java.net.InetAddress.getByName("127.0.0.1")
                    else -> wifiAddress()
                }
                val port = app.prefs.getInt("port",9443)
                if(server!=null && (address==null || server.host!="${address.hostAddress}:$port" || !server.running)) {
                    server.close(); server=null; app.access.revoke()
                }
                if (address==null) app.network.value=NetworkState(if(enabled) "Waiting for private Wi-Fi" else "Off")
                else if(server==null) {
                    try {
                        val ec = app.prefs.getBoolean("ecTls",false)
                        val (tls,sha) = Tls.identity(ec)
                        val g = Gateway(api,tls,address,port) { name ->
                            runCatching { assets.open(name).use { it.readBytes() } }.getOrNull()
                        }
                        server=g
                        g.start()
                        app.network.value=NetworkState("Checking HTTPS…")
                        try {
                            probeDashboard(address,port,sha)
                        } catch (failure: javax.net.ssl.SSLException) {
                            if(!ec) app.prefs.edit { putBoolean("ecTls",true) }
                            throw failure
                        }
                        app.network.value=NetworkState(if(address.isLoopbackAddress) "ADB only" else "Online on phone",g.url,sha)
                    } catch (_: java.net.BindException) { app.network.value=NetworkState("Port in use. Choose another port.") }
                    catch (e: Exception) {
                        server?.close()
                        server=null
                        val reason = when(e) {
                            is javax.net.ssl.SSLException -> "TLS handshake failed"
                            is java.net.SocketTimeoutException -> "Phone connection timed out"
                            is java.io.IOException -> "Cannot reach local listener"
                            is IllegalStateException -> "Dashboard page unavailable"
                            else -> "Check Wi-Fi and Keystore"
                        }
                        app.network.value=NetworkState(reason)
                    }
                }
                delay(2500)
            }
        } finally { server?.close(); app.network.value=NetworkState() }
    }

    override fun onDestroy() {
        unregisterReceiver(receiver)
        scope.cancel()
        app.access.revoke()
        super.onDestroy()
    }
}
