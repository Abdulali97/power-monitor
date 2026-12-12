package power.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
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
        val m=Monitor(Simulator(),app.history)
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        val job=scope.launch { m.run() }
        try {
            runBlocking { withTimeout(15000) { while (m.snapshot().readings.size<8) delay(100) } }
            assertFalse(m.snapshot().stale)
            app.monitor.value=m
            val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
            val view=controller.get().window.decorView
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val bmp=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            val out=File("build/reports/simulation.png")
            out.parentFile?.mkdirs()
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
            assertTrue(out.length()>10000)
            controller.pause().stop().destroy()
        } finally { runBlocking { job.cancelAndJoin() }; scope.cancel() }
    }
}
