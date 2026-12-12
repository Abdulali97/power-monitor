package power.android

import android.hardware.usb.*
import android.os.SystemClock
import power.Command
import power.Framer
import power.Transport
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeoutException

fun UsbManager.target(): UsbDevice? = deviceList.values.singleOrNull { it.vendorId==0x0665 && it.productId==0x5161 }

class Usb(private val manager: UsbManager) : Transport {
    override val source = "USB"
    override var description = "Waiting for FARBER 0665:5161"
        private set
    private var connection: UsbDeviceConnection? = null
    private var port: UsbInterface? = null
    private var endpoint: UsbEndpoint? = null
    private var deviceId: Int? = null

    private fun open(device: UsbDevice): UsbDeviceConnection {
        val iface = (0 until device.interfaceCount).map(device::getInterface).singleOrNull {
            it.id==0 && it.alternateSetting==0
        } ?: throw IOException("Interface 0 unavailable")
        val input = (0 until iface.endpointCount).map(iface::getEndpoint).singleOrNull {
            it.address==0x81 && it.direction==UsbConstants.USB_DIR_IN &&
                it.type==UsbConstants.USB_ENDPOINT_XFER_INT && it.maxPacketSize>=8
        } ?: throw IOException("Expected interrupt IN 0x81")
        description = "0665:5161 · interface ${iface.id} · class ${iface.interfaceClass} · interrupt IN 0x81 · ${input.maxPacketSize} B · interval ${input.interval}"
        val conn = manager.openDevice(device) ?: throw IOException("Could not open USB")
        connection = conn
        if (!conn.claimInterface(iface,true)) throw IOException("Interface is busy")
        port = iface
        endpoint = input
        deviceId = device.deviceId
        drain(conn)
        return conn
    }

    // Discard queued reports after a timeout or reattach. Never accept a cancelled request as a reply.
    private fun drain(conn: UsbDeviceConnection) {
        withRequest { request ->
            check(request.initialize(conn,endpoint))
            val buffer = ByteBuffer.allocateDirect(8)
            repeat(32) {
                buffer.clear()
                check(request.queue(buffer))
                try { check(conn.requestWait(45) === request) }
                catch (_: TimeoutException) {
                    request.cancel()
                    try { check(conn.requestWait(350) === request) }
                    catch (_: TimeoutException) { throw IOException("USB resync timed out") }
                    return
                }
            }
        }
        throw IOException("USB input did not settle")
    }

    override fun exchange(command: Command): String {
        val device = manager.target() ?: throw IOException("Connect one FARBER UPS via OTG")
        if (!manager.hasPermission(device)) throw SecurityException()
        if (deviceId != device.deviceId) close()
        if (connection == null && command != Command.QPI) throw IOException("USB changed, rechecking identity")
        val conn = connection ?: open(device)
        val frame = command.frame()
        if (conn.controlTransfer(0x21,0x09,0x0200,0,frame,frame.size,3000)!=8)
            throw IOException("USB send failed or timed out")
        val deadline = SystemClock.elapsedRealtime()+3000L
        val framer = Framer()
        withRequest { request ->
            check(request.initialize(conn,endpoint))
            val buffer = ByteBuffer.allocateDirect(8)
            repeat(32) {
                val left = deadline-SystemClock.elapsedRealtime()
                if(left<=0) throw IOException("USB receive deadline exceeded")
                buffer.clear()
                check(request.queue(buffer))
                try {
                    if (conn.requestWait(minOf(left,2000L)) !== request) throw IOException("Unexpected USB request")
                } catch (_: TimeoutException) {
                    request.cancel()
                    runCatching { conn.requestWait(250) }
                    throw IOException("USB response timed out")
                }
                val bytes = ByteArray(buffer.position())
                buffer.flip()
                buffer.get(bytes)
                framer.accept(bytes)?.let { return it }
            }
        }
        throw IOException("Incomplete USB response")
    }

    override fun close() {
        val c = connection ?: return
        connection = null
        try { port?.let { c.releaseInterface(it) } } finally {
            c.close()
            port = null; endpoint = null; deviceId = null
        }
    }
}

private inline fun <T> withRequest(block: (UsbRequest) -> T): T {
    val request = UsbRequest()
    return try { block(request) } finally { request.close() }
}
