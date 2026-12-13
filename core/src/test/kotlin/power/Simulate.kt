package power

import kotlinx.coroutines.*
import java.io.File
import java.net.InetAddress
import java.security.KeyStore
import java.sql.DriverManager
import javax.net.ssl.*

class DesktopHistory(path: String = ":memory:") : History, AutoCloseable {
    private val db = DriverManager.getConnection("jdbc:sqlite:$path")
    init {
        db.createStatement().use { st ->
            st.execute("CREATE TABLE IF NOT EXISTS samples(ts INTEGER, source TEXT, payload TEXT, PRIMARY KEY(source, ts))")
            st.execute("CREATE TABLE IF NOT EXISTS events(ts INTEGER, source TEXT, type TEXT, payload TEXT)")
        }
    }
    @Synchronized private fun execute(sql: String,vararg args: Any) = db.prepareStatement(sql).use { p ->
        args.forEachIndexed { i,v -> p.setObject(i+1,v) }
        p.executeUpdate()
    }
    @Synchronized private fun select(sql: String,vararg args: Any): List<String> = db.prepareStatement(sql).use { p ->
        args.forEachIndexed { i,v -> p.setObject(i+1,v) }
        p.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
    }
    override fun record(point: Point) { execute("INSERT OR IGNORE INTO samples VALUES(?,?,?)",point.ts,point.source,wire.encodeToString(point)) }
    override fun event(e: Event) { execute("INSERT INTO events VALUES(?,?,?,?)",e.ts,e.source,e.type,wire.encodeToString(e)) }
    override fun page(source: String,since: Long,before: Long,limit: Int) =
        select("SELECT payload FROM samples WHERE source=? AND ts>=? AND ts<? ORDER BY ts DESC LIMIT ?",source,since,before,limit)
            .map { wire.decodeFromString<Point>(it) }
    override fun events(source: String,since: Long,before: Long,limit: Int,outages: Boolean) =
        select("SELECT payload FROM events WHERE source=? AND ts>=? AND ts<? "+
            (if(outages) "AND type IN ('outage','restored')" else "")+" ORDER BY ts DESC LIMIT ?",source,since,before,limit)
            .map { wire.decodeFromString<Event>(it) }
    @Synchronized override fun stats(source: String,since: Long,metric: String): Stats {
        require(metric in metrics)
        return db.prepareStatement("SELECT COUNT(v),MIN(v),MAX(v),AVG(v) FROM (SELECT json_extract(payload,'$.$metric') v FROM samples WHERE source=? AND ts>=?)").use {
            it.setString(1,source); it.setLong(2,since)
            it.executeQuery().use { r ->
                if(!r.next() || r.getLong(1)==0L) Stats() else Stats(r.getLong(1),r.getDouble(2),r.getDouble(3),r.getDouble(4))
            }
        }
    }
    override fun series(source:String,since:Long,limit:Int):List<Point> {
        val start=select("SELECT ts FROM samples WHERE source=? AND ts>=? ORDER BY ts LIMIT 1",source,since).firstOrNull()?.toLong() ?: return emptyList()
        val width=(now()-start).coerceAtLeast(0)/limit+1
        return select("SELECT payload FROM samples WHERE source=? AND ts>=? GROUP BY ((ts-?)/?) HAVING MAX(ts) IS NOT NULL ORDER BY ts LIMIT ?",source,start,start,width,limit)
            .map { wire.decodeFromString<Point>(it) }
    }
    override fun prune(before: Long) {
        execute("DELETE FROM samples WHERE ts<?",before)
        execute("DELETE FROM events WHERE ts<?",before)
    }
    override fun close() = db.close()
}

fun desktopTls(file: File): Pair<SSLContext,String> {
    file.parentFile.mkdirs()
    val pass = "local-simulation"
    if(!file.exists()) check(ProcessBuilder("keytool","-genkeypair","-alias","simulation","-keyalg","RSA","-keysize","2048",
        "-dname","CN=Voltstead Simulator","-ext","SAN=ip:127.0.0.1","-validity","365","-storetype","PKCS12",
        "-keystore",file.absolutePath,"-storepass",pass).inheritIO().start().waitFor()==0)
    val ks = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it,pass.toCharArray()) } }
    val km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks,pass.toCharArray()) }
    return SSLContext.getInstance("TLS").apply { init(km.keyManagers,null,null) } to fingerprint(ks.getCertificate("simulation"))
}

// The screenshot tour always starts with its own in-memory timeline.
private fun tourHistory(): DesktopHistory {
    val history = DesktopHistory()
    var offset = 0L
    val simulator = Simulator { offset }
    val start = now() - 24 * 60000L
    repeat(720) {
        val ts = start + offset
        when (it) {
            30 -> {
                simulator.scenario = Scenario.OUTAGE
                history.event(Event(ts,"Simulation","outage","Running on battery"))
            }
            70 -> {
                simulator.scenario = Scenario.CHARGING
                history.event(Event(ts,"Simulation","restored","Mains restored",80000))
            }
            180 -> simulator.scenario = Scenario.MAINS
        }
        val raw = simulator.exchange(Command.QGS)
        history.record(Point.from(parse(Command.QGS,raw,ts),"Simulation"))
        offset += 2000
    }
    return history
}

fun main() = runBlocking {
    val (tls,sha) = desktopTls(File("build/simulation.p12"))
    val history = if (System.getenv("PM_TOUR")=="1") tourHistory() else DesktopHistory("build/desktop.sqlite")
    val simulator = Simulator(System.getenv("REPLAY") == "1")
    simulator.scenario = Scenario.valueOf(System.getenv("SCENARIO") ?: "MAINS")
    val monitor = Monitor(simulator,history)
    val access = Access()
    if(System.getenv("PM_DEV")=="1") access.enableDeveloper()
    val console = Console(monitor) { "Local simulation" }
    val gateway = Gateway(Api(monitor,access,console),tls,InetAddress.getByName("127.0.0.1"),9443) {
        File("web/dist",it).takeIf(File::isFile)?.readBytes()
    }
    gateway.start()
    println("${gateway.url}  SHA-256 $sha")
    launch(Dispatchers.IO) {
        var last = ""
        while(isActive) {
            val pair = "Viewer ${access.pairCode()}  Developer ${access.devCode().ifBlank { "disabled" }}"
            if(last!=pair) { println(pair); last = pair }
            delay(500)
        }
    }
    try { monitor.run() } finally { gateway.close(); history.close() }
}
