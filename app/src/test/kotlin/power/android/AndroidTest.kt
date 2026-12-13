package power.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.compose.ui.semantics.*
import androidx.core.view.descendants
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import power.*
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w412dp-h892dp-xxhdpi")
class AndroidTest {
    private val app get() = ApplicationProvider.getApplicationContext<PowerApp>()
    @After fun closeHistory() = app.history.db.close()

    @Test fun migrationImportAndReopen() {
        val name="upgrade.db"
        val data=JSONObject(javaClass.getResourceAsStream("/power.android.PowerDatabase/1.json")!!.bufferedReader().readText())
            .getJSONObject("database").getJSONArray("entities")
        app.openOrCreateDatabase(name,0,null).use { db ->
            repeat(data.length()) { i ->
                val entity=data.getJSONObject(i)
                fun execute(obj: JSONObject) = db.execSQL(obj.getString("createSql").replace("\${TABLE_NAME}",entity.getString("tableName")))
                execute(entity)
                val indices=entity.getJSONArray("indices")
                repeat(indices.length()) { execute(indices.getJSONObject(it)) }
            }
            db.execSQL("INSERT INTO events(ts,source,type,message) VALUES(100,'USB','outage','Battery')")
            db.version=1
        }
        fun open() = RoomHistory(Room.databaseBuilder(app,PowerDatabase::class.java,name)
            .addMigrations(MIGRATE_1_2).allowMainThreadQueries().build())
        val h=open()
        assertEquals("Battery",h.events("USB",0,200,4,true).single().message)
        val file=File(app.cacheDir,"termux.db")
        SQLiteDatabase.openOrCreateDatabase(file,null).use { db ->
            db.execSQL("CREATE TABLE samples (ts REAL PRIMARY KEY, payload TEXT NOT NULL)")
            db.execSQL("INSERT INTO samples VALUES(128.123456,?)",arrayOf("""{"input_voltage_v":217.1,"current_percent":0}"""))
            db.execSQL("INSERT INTO samples VALUES(130,'broken')")
        }
        val original=file.readBytes()
        assertTrue(h.importCopy(file).startsWith("1 imported"))
        assertTrue(h.importCopy(file).startsWith("0 imported"))
        assertArrayEquals(original,file.readBytes())
        val p=Point.from(parse(Command.QGS,Profile.recorded(Command.QGS)),"USB")
        h.record(p); h.record(p)
        assertEquals(1L,h.stats("USB",0,"outputV").count)
        assertEquals(p,h.series("USB",0,50).single())
        h.db.close()
        val next=open()
        assertEquals(p,next.page("USB",0,Long.MAX_VALUE,5).single())
        assertEquals(128.123456,next.page("Termux",0,Long.MAX_VALUE,5).single().originalTs!!,0.0)
        next.prune(now()+2000)
        assertTrue(next.page("USB",0,Long.MAX_VALUE,5).isEmpty())
        assertEquals(1,next.page("Termux",0,Long.MAX_VALUE,5).size)
        next.db.close()
    }

    @Test fun serviceStartsAndStopsWithoutHardware() {
        app.prefs.edit().putString("source","Simulation").putBoolean("running",true).commit()
        val service=Robolectric.buildService(MonitorService::class.java).create()
        try {
            val result=service.get().onStartCommand(android.content.Intent(START),0,1)
            assertEquals(android.app.Service.START_STICKY,result)
            runBlocking { withTimeout(10000) { while(app.monitor.value?.snapshot()?.stale!=false) delay(50) } }
            assertEquals("Simulation",app.monitor.value!!.transport.source)
            assertFalse(app.access.developer())
            assertEquals("Off",app.network.value.status)
        } finally { service.destroy() }
        runBlocking { withTimeout(5000) { while(app.monitor.value!=null) delay(50) } }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun simulationRenders() {
        app.prefs.edit().putBoolean("running",false).putString("theme","Dark").commit()
        val sim = Simulator()
        val monitor = Monitor(sim,app.history)
        val scope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
        // Generate two minutes of history without a two-minute wait or a physical UPS.
        runBlocking(Dispatchers.IO) {
            var elapsed = 0L
            val generator = Simulator { elapsed }
            generator.scenario = Scenario.CHARGING
            val start = now() - 120000
            repeat(60) {
                val raw = generator.exchange(Command.QGS)
                app.history.record(Point.from(parse(Command.QGS,raw,start+elapsed),"Simulation"))
                elapsed += 2000
            }
            app.history.event(Event(start-60000,"Simulation","outage","Running on battery"))
            app.history.event(Event(start-20000,"Simulation","restored","Mains restored",40000))
        }
        val job = scope.launch { monitor.run() }
        try {
            runBlocking { withTimeout(15000) { while (monitor.snapshot().readings.size<24) delay(100) } }
            assertFalse(monitor.snapshot().stale)
            app.monitor.value = monitor
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            val view = controller.get().window.decorView as android.view.ViewGroup
            val looper = Shadows.shadowOf(Looper.getMainLooper())
            fun settle() = looper.idleFor(Duration.ofMillis(500))
            settle()
            val compose = view.descendants.filterIsInstance<androidx.compose.ui.platform.ViewRootForTest>().first()
            fun nodes() = compose.semanticsOwner.getAllSemanticsNodes(mergingEnabled=true)
            fun tap(label: String) {
                val target = nodes().first { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true &&
                        node.config.contains(SemanticsActions.OnClick)
                }
                assertTrue(target.config[SemanticsActions.OnClick].action!!.invoke())
                settle()
            }
            fun capture(name: String) {
                val bmp = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bmp))
                val out = File("build/reports/screens/android-$name.png")
                out.parentFile?.mkdirs()
                out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
                bmp.recycle()
                assertTrue(out.length()>10000)
            }
            capture("overview")
            for (tab in listOf("Battery","History","Device","Settings")) {
                tap(tab)
                capture(tab.lowercase())
            }
            app.access.enableDeveloper()
            tap("Developer access")
            tap("help")
            assertTrue(nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Run" } == true
            })
            capture("developer")
            app.access.revoke()
            tap("Settings")
            fun scrollBy(delta: Float) {
                val scroller = nodes().first { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
                assertTrue(scroller.config[SemanticsActions.ScrollBy].action!!.invoke(0f,delta))
                looper.idleFor(Duration.ofSeconds(2))
            }
            // Only the reserved example address appears in this capture. No live network is used.
            val example = "https://192.0.2.1:9443"
            tap("Enable HTTPS gateway")
            app.network.value = NetworkState("Online on phone",example,"Example certificate")
            settle()
            scrollBy(view.height * 0.43f)
            capture("sharing")
            tap("Copy HTTPS address")
            val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
            assertEquals(example,clipboard.primaryClip!!.getItemAt(0).text.toString())
            tap("Open dashboard")
            assertEquals(example,Shadows.shadowOf(controller.get()).nextStartedActivity.dataString)
            tap("Enable HTTPS gateway")
            app.network.value = NetworkState()
            settle()
            scrollBy(view.height * 3f)
            capture("preferences")
            tap("Light")
            tap("Overview")
            sim.scenario = Scenario.LOW_BATTERY
            monitor.reconnect()
            runBlocking { withTimeout(5000) { while ("Low battery" !in monitor.snapshot().alarms) delay(100) } }
            // Invalidate the cached UI snapshot without depending on the host wall clock.
            app.monitor.value = null
            settle()
            app.monitor.value = monitor
            settle()
            assertTrue(nodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "On battery" } == true
            })
            capture("outage")
            controller.pause().stop().destroy()
        } finally { runBlocking { job.cancelAndJoin() }; scope.cancel() }
    }
}
