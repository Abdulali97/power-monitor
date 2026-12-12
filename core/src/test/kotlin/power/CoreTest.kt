package power

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class CoreTest {
    @Test fun capturedDiscovery() {
        val profile=Profile.capabilities
        assertEquals(50,profile.size)
        assertEquals(24,profile.values.count { it.validated })
        assertEquals(setOf("QBUSN"),profile.filterValues { it.discovery=="usb_timeout" }.keys)
        assertEquals(Command.entries.map { it.name }.toSet(),profile.filterValues { it.validated }.keys)
        for(cmd in Command.entries) {
            val bytes=cmd.frame()
            assertEquals(8,bytes.size)
            assertEquals(13,bytes[cmd.name.length].toInt())
            assertTrue(bytes.drop(cmd.name.length+1).all { it==0.toByte() })
            assertThrows(IllegalArgumentException::class.java) { parse(cmd,"(NAK") }
            for(mains in listOf(true,false)) {
                val raw=Profile.recorded(cmd,mains)
                val frame=Framer()
                val assembled=(raw+"\r").toByteArray().toList().chunked(8).map { frame.accept(it.toByteArray().copyOf(8)) }
                assertEquals(raw,assembled.last())
                assertEquals(1,assembled.count { it!=null })
                assertEquals(raw,parse(cmd,raw).raw)
            }
        }
        val other=wire.parseToJsonElement(resource("extra.json")).jsonObject
        assertEquals(887.0,parse(Command.QBV,other.getValue("QBV").jsonPrimitive.content).n("runtimeMin")!!,0.0)
        parse(Command.QWS,other.getValue("QWS").jsonPrimitive.content)
    }
    @Test fun neverInferWattsOrMissingFields() {
        val q=parse(Command.QGS,Profile.recorded(Command.QGS,false))
        assertEquals(160.93,q.n("apparentVA")!!,0.001)
        assertNull(q.n("extra"))
        assertEquals("unavailable",q.quality["extra"])
        assertNull(q.n("watts"))
        assertTrue(Point.from(q,"USB").battery==true)
        assertFalse(Point.from(parse(Command.Q1,Profile.recorded(Command.Q1)),"USB").battery!!)
        assertEquals(920.0,parse(Command.F,Profile.recorded(Command.F)).n("legacyVA")!!,0.0)
        assertEquals(1000.0,parse(Command.QMD,Profile.recorded(Command.QMD)).n("ratedVA")!!,0.0)
        val zero=parse(Command.QGS,q.raw.replace(" 018 "," 000 "))
        assertEquals("questionable",zero.quality["loadPct"])
        assertNull(parse(Command.QGS,q.raw.replace("000.7","---.-")).n("apparentVA"))
        assertNull(parse(Command.QTPR,Profile.recorded(Command.QTPR)).n("sensor4C"))
    }
    @Test fun malformedFramesAndCrossCommandRepliesRejected() {
        for(wrong in listOf(Command.Q1,Command.QMOD,Command.QGS,Command.QTPR))
            assertTrue(runCatching { parse(Command.QBV,Profile.recorded(wrong)) }.isFailure)
        for(raw in listOf("(NAK","#ACK","(000.0","(1 -1 2 3 4","(NaN 2 3 4 5","(1 2 3 400 5"))
            assertTrue(runCatching { parse(Command.QBV,raw) }.isFailure)
        assertTrue(runCatching { Framer().accept("(A\r(B\r".toByteArray()) }.isFailure)
        assertTrue(runCatching { Framer().accept(byteArrayOf(1)) }.isFailure)
        assertTrue(runCatching { val f=Framer();repeat(32){f.accept(ByteArray(8){40})} }.isFailure)
        for(name in listOf("QFS","QBUSN","QMF","QGS\r","shutdown","S01","qgs","QGS Q1",""))
            assertNull(Command.lookup(name))
    }
    @Test fun scenarios() {
        var clock=0L
        val sim=Simulator(false){clock}
        Scenario.entries.forEach { scene ->
            sim.scenario=scene
            clock+=6000
            if(scene in setOf(Scenario.MALFORMED,Scenario.TIMEOUT,Scenario.DISCONNECTED)) {
                assertTrue(runCatching { parse(Command.QGS,sim.exchange(Command.QGS)) }.isFailure)
            } else for(cmd in Command.entries) parse(cmd,sim.exchange(cmd))
        }
        sim.scenario=Scenario.RESTORATION
        assertEquals("(B",sim.exchange(Command.QMOD));clock+=15000;assertEquals("(L",sim.exchange(Command.QMOD))
        val replay=Simulator(true){clock}
        assertEquals(Profile.recorded(Command.QGS,false),replay.exchange(Command.QGS))
        clock+=32000
        assertEquals(Profile.recorded(Command.QGS),replay.exchange(Command.QGS))
    }
    @Test fun pairingScopeTimeAndRevocation() {
        var time=1L
        val a=Access { time }
        assertFalse(a.developer()); assertNull(a.pair(""))
        val code=a.pairCode()
        val viewer=a.pair(code)!!
        assertNull(a.pair(code)); assertTrue(a.allowed(viewer.token)); assertFalse(a.allowed(viewer.token,true))
        a.enableDeveloper()
        val dev=a.pair(a.devCode())!!
        assertTrue(a.allowed(dev.token,true))
        time+=900001
        assertFalse(a.allowed(dev.token));assertTrue(a.allowed(viewer.token))
        a.revoke(); assertFalse(a.allowed(viewer.token))
    }
    @Test fun sqliteReopenAndLegacy() {
        val file=File.createTempFile("history",".sqlite")
        val point=Point.legacy(123.25,"""{"raw_q1":"${Profile.recorded(Command.Q1)}","battery_bank_voltage_est_v":27.24}""")
        assertEquals(123250L,point.ts); assertNull(point.apparentVA)
        DesktopHistory(file.path).use { it.record(point);it.record(point) }
        DesktopHistory(file.path).use {
            assertEquals(point,it.page("Termux",0,999999,10).single())
            assertEquals(1L,it.stats("Termux",0,"bankV").count)
            assertTrue(it.page("Termux",0,point.ts,1).isEmpty())
            assertTrue(runCatching { it.stats("USB",0,"unexpected") }.isFailure)
        }
        file.delete()
    }

    @Test fun serializedRecoveryAndOutageTracking() = runBlocking {
        val store=DesktopHistory()
        val sim=Simulator()
        val callers=AtomicInteger()
        val concurrency=AtomicInteger()
        val driver=object: Transport by sim {
            override fun exchange(command: Command): String {
                concurrency.accumulateAndGet(callers.incrementAndGet(),::maxOf)
                try { Thread.sleep(4);return sim.exchange(command) } finally { callers.decrementAndGet() }
            }
        }
        val m=Monitor(driver,store)
        val job=launch { m.run() }
        suspend fun until(predicate:()->Boolean) = withTimeout(10000) { while(!predicate()) delay(25) }
        try {
            until { m.snapshot().readings.size==24 }
            val requests=List(5) { async { m.query(Command.QGS) { true } } }
            requests.awaitAll()
            assertEquals(1,concurrency.get())
            sim.scenario=Scenario.OUTAGE; m.refresh()
            until { m.snapshot().mode=="On battery" }
            sim.scenario=Scenario.MAINS; m.refresh()
            until { store.events("Simulation",0,Long.MAX_VALUE,5,true).size==2 }
            assertEquals("restored",store.events("Simulation",0,Long.MAX_VALUE,5,true).first().type)
            sim.scenario=Scenario.MALFORMED; m.refresh()
            until { m.snapshot().stale }
            sim.scenario=Scenario.MAINS; m.reconnect()
            until { !m.snapshot().stale }
        } finally { job.cancelAndJoin(); store.close() }
    }

    @Test fun apiCacheAndPermissions() = runBlocking {
        DesktopHistory().use { history ->
            val m=Monitor(Simulator(),history)
            val access=Access()
            val api=Api(m,access,Console(m){"test"})
            val viewer=access.pair(access.pairCode())!!.token
            access.enableDeveloper()
            val dev=access.pair(access.devCode())!!.token
            suspend fun call(path:String,token:String="",body:String?=null) =
                api.handle(Request(if(body==null)"GET" else "POST","/api/v1/$path",
                    mapOf("authorization" to "Bearer $token","content-type" to "application/json"),body.orEmpty()))
            assertEquals(401,call("all").code)
            assertEquals(403,call("logs",viewer).code)
            assertEquals(403,call("developer/query",viewer,"""{"command":"QGS"}""").code)
            for (path in listOf("all","status","power","events","history","statistics","outages","alarms","battery","configuration",
                "device","temperatures","capabilities","health")) assertEquals(path,200,call(path,viewer).code)
            assertEquals(0L,m.snapshot().health.successes)
            assertEquals(400,call("developer/query",dev,"""{"command":"QFS"}""").code)
            assertEquals(400,call("developer/query",dev,"""{"command":"QGS","repeat":4}""").code)
            assertEquals(413,call("developer/query",dev,"x".repeat(4097)).code)
            assertEquals(400,call("history?limit=-1",viewer).code)
            assertEquals(200,call("developer/execute",dev,"""{"commands":["fixture QGS","usb.stats"]}""").code)
            assertEquals(200,call("diagnostics",dev).code)
            assertEquals(200,call("logout",dev,"{}").code)
            assertEquals(401,call("health",dev).code)
        }
    }
}
