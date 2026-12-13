package power

import java.security.SecureRandom
import java.security.MessageDigest
import java.util.Base64
import kotlinx.serialization.Serializable

@Serializable data class Session(val token: String, val developer: Boolean, val expires: Long)

/** Secrets exist only in memory. Revocation also stops pending diagnostics and streams. */
class Access(private val clock: () -> Long = ::ticks) {
    private val rng = SecureRandom()
    private val sessions = mutableMapOf<String, Pair<Boolean,Long>>()
    private var deadline = 0L
    private var monitorDeadline = 0L
    private var code = ""
    private var dev = ""
    private fun random(bytes: Int) = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also(rng::nextBytes))
    private fun pairingCode(): String {
        val alphabet="23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        return (1..12).map { alphabet[rng.nextInt(alphabet.length)] }.joinToString("")
    }
    @Synchronized fun pairCode(): String {
        if (clock() >= monitorDeadline || code.isEmpty()) {
            code = pairingCode()
            monitorDeadline = clock()+300000
        }
        return code
    }
    @Synchronized fun enableDeveloper() {
        disableDeveloper()
        deadline = clock()+15*60000
        dev = pairingCode()
    }
    @Synchronized fun remaining() = (deadline-clock()).coerceAtLeast(0L)
    @Synchronized fun developer() = remaining() > 0
    @Synchronized fun devCode() = if (developer()) dev else ""
    @Synchronized fun disableDeveloper() {
        deadline = 0L
        dev = ""
        sessions.entries.removeAll { it.value.first }
    }
    @Synchronized fun revoke() {
        disableDeveloper()
        sessions.clear()
        code = ""
    }
    private fun matches(a: String, b: String) = b.isNotEmpty() && MessageDigest.isEqual(a.toByteArray(),b.toByteArray())
    @Synchronized internal fun sessionLimitReached(): Boolean {
        val time = clock()
        sessions.entries.removeAll { it.value.second <= time }
        return sessions.size >= 24
    }
    @Synchronized fun pair(input: String): Session? {
        if (sessionLimitReached()) return null
        val time = clock()
        val developer = developer() && matches(input,dev)
        if (!developer && (time >= monitorDeadline || !matches(input,code))) return null
        if (developer) dev = pairingCode() else code = ""
        val end = if (developer) deadline else time+8*3600000L
        val token = random(32)
        sessions[token] = developer to end
        return Session(token,developer,now()+end-time)
    }
    @Synchronized fun allowed(token: String, developer: Boolean = false): Boolean {
        val (isDev,expires) = sessions[token] ?: return false
        return clock() < expires && (!developer || isDev && developer())
    }
    @Synchronized fun logout(token: String) { sessions.remove(token) }
}

class Limits {
    private val requests = mutableMapOf<String,Int>()
    private var window = ticks()
    @Synchronized fun permit(key: String, max: Int): Boolean {
        if (ticks()-window >= 60000) { requests.clear(); window = ticks() }
        if (requests.size >= 512 && key !in requests) return false
        val count = (requests[key] ?: 0)+1
        requests[key] = count
        return count <= max
    }
}
