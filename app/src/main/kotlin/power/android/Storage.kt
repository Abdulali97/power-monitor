package power.android

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.*
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import power.*
import java.io.File

@Entity(tableName="samples", indices=[Index("source","ts"), Index("ts")])
data class SampleRow(
    @PrimaryKey val key: String,
    val ts: Long, val source: String, val inputV: Double?, val outputV: Double?,
    val outputA: Double?, val loadPct: Double?, val bankV: Double?, val temperatureC: Double?,
    val apparentVA: Double?, val battery: Boolean?, val quality: String, val raw: String, val originalTs: Double?
) {
    fun point() = Point(ts,source,inputV,outputV,outputA,loadPct,bankV,temperatureC,apparentVA,battery,quality,raw,originalTs)
}
fun Point.row() = SampleRow("$source/${originalTs ?: ts}",ts,source,inputV,outputV,outputA,loadPct,
    bankV,temperatureC,apparentVA,battery,quality,raw,originalTs)

@Entity(tableName="events", indices=[Index("source","ts"), Index("ts"), Index("source","type","ts")])
data class EventRow(
    @PrimaryKey(autoGenerate=true) val id: Long = 0,
    val ts: Long, val source: String, val type: String, val message: String, val durationMs: Long?
)

@Dao interface Records {
    @Insert(onConflict=OnConflictStrategy.IGNORE) fun insert(row: SampleRow): Long
    @Insert fun insertEvent(row: EventRow)
    @Query("SELECT * FROM samples WHERE source=:source AND ts>=:since AND ts<:before ORDER BY ts DESC LIMIT :limit")
    fun samples(source: String,since: Long,before: Long,limit: Int): List<SampleRow>
    @Query("SELECT ts,source,type,message,durationMs FROM events WHERE source=:source AND ts>=:since AND ts<:before AND (:outages=0 OR type IN ('outage','restored')) ORDER BY ts DESC,id DESC LIMIT :limit")
    fun events(source: String,since: Long,before: Long,limit: Int,outages: Boolean): List<Event>
    @Query("SELECT MIN(ts) FROM samples WHERE source=:source AND ts>=:since")
    fun first(source:String,since:Long): Long?
    @Query("SELECT * FROM samples WHERE source=:source AND ts>=:since GROUP BY ((ts-:since)/:width) HAVING MAX(ts) IS NOT NULL ORDER BY ts ASC LIMIT :limit")
    fun series(source: String,since: Long,width: Long,limit: Int): List<SampleRow>
    @RawQuery fun stats(sql: SupportSQLiteQuery): Stats
    @Query("DELETE FROM samples WHERE ts<:before AND source!='Termux'") fun pruneSamples(before: Long)
    @Query("DELETE FROM events WHERE ts<:before") fun pruneEvents(before: Long)
}

@Database(entities=[SampleRow::class,EventRow::class],version=2,exportSchema=true)
abstract class PowerDatabase : RoomDatabase() {
    abstract fun records(): Records
}

class RoomHistory(val db: PowerDatabase) : History {
    private val dao = db.records()
    override fun record(point: Point) { dao.insert(point.row()) }
    override fun event(e: Event) = dao.insertEvent(EventRow(0,e.ts,e.source,e.type,e.message,e.durationMs))
    override fun page(source: String,since: Long,before: Long,limit: Int) = dao.samples(source,since,before,limit).map { it.point() }
    override fun events(source: String,since: Long,before: Long,limit: Int,outages: Boolean) =
        dao.events(source,since,before,limit,outages)
    override fun stats(source: String,since: Long,metric: String): Stats {
        require(metric in metrics)
        return dao.stats(SimpleSQLiteQuery(
            "SELECT COUNT($metric) AS count,MIN($metric) AS minimum,MAX($metric) AS maximum,AVG($metric) AS average FROM samples WHERE source=? AND ts>=?",
            arrayOf<Any>(source,since)))
    }
    override fun series(source:String,since:Long,limit:Int):List<Point> {
        val start=dao.first(source,since) ?: return emptyList()
        val width=(now()-start).coerceAtLeast(0)/limit+1
        return dao.series(source,start,width,limit).map { it.point() }
    }
    override fun prune(before: Long) { dao.pruneSamples(before); dao.pruneEvents(before) }

    fun importTermux(context: Context, uri: Uri): String {
        val file = File.createTempFile("legacy",".sqlite",context.cacheDir)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val size = input.read(buffer)
                        if (size<0) break
                        total+=size
                        require(total<=256L*1024*1024)
                        output.write(buffer,0,size)
                    }
                }
            }
            return importCopy(file)
        } finally { file.delete() }
    }

    fun importCopy(file: File): String {
        var inserted=0
        var skipped=0
        SQLiteDatabase.openDatabase(file.path,null,SQLiteDatabase.OPEN_READONLY).use { old ->
            old.rawQuery("SELECT sql FROM sqlite_master WHERE name='samples' AND type='table'",null).use {
                require(it.moveToFirst() && it.getString(0).uppercase().startsWith("CREATE TABLE"))
            }
            old.rawQuery("SELECT ts,payload FROM samples WHERE typeof(ts) IN ('real','integer') AND length(payload)<=65536",null).use { rows ->
                while(!rows.isAfterLast) {
                    db.runInTransaction {
                        for (i in 0 until 250) {
                            if(!rows.moveToNext()) break
                            val row = runCatching { Point.legacy(rows.getDouble(0),rows.getString(1)).row() }.getOrNull()
                            if(row!=null && dao.insert(row)!=-1L) inserted++ else skipped++
                        }
                    }
                }
            }
        }
        return "$inserted imported · $skipped skipped"
    }
}

val MIGRATE_1_2 = object : androidx.room.migration.Migration(1,2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_events_source_type_ts ON events(source,type,ts)")
    }
}
