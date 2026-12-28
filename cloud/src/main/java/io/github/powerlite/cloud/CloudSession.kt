package io.github.powerlite.cloud

import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

/** Provider boundary. A production implementation needs registered endpoints and a field contract. */
interface PowerApi {
    suspend fun devices(token: String): List<Device>
    suspend fun read(token: String, id: String): Snapshot
    suspend fun setAc(token: String, id: String, on: Boolean, requestId: String): Receipt
}

internal interface PowerAccess {
    fun active(): Boolean
    suspend fun devices(): List<Device>
    suspend fun read(id: String): Snapshot
    suspend fun setAc(id: String, on: Boolean, requestId: String, valid: () -> Boolean): Receipt?
}

data class Receipt(val deviceId: String, val requestId: String, val accepted: Boolean)
enum class Outcome { CONFIRMED, REFUSED, UNKNOWN, STALE, BUSY }

/** Render this exact request for the user, including device and load, before confirming once. */
class AcProposal internal constructor(val shown: Snapshot, val turnOn: Boolean)

class CloudSession private constructor(
    private val access: PowerAccess,
    private val bound: BoundDevices,
    private val clock: () -> Long
) {
    companion object {
        suspend fun connect(login: BrowserLogin, api: PowerApi): CloudSession =
            open(login.authorizedProvider(api), System::currentTimeMillis)

        internal suspend fun open(access: PowerAccess, clock: () -> Long) =
            CloudSession(access, BoundDevices(access.devices()), clock)
    }

    private val writes = Mutex()
    private var pending: AcProposal? = null
    fun devices() = if (access.active()) bound.list() else emptyList()
    fun latest(id: String) = if (access.active()) bound.latest(id) else null

    suspend fun refresh(id: String): Snapshot? {
        require(devices().any { it.id == id })
        val report = access.read(id)
        if (!access.active() || report.deviceId != id || report.observedAtMs > clock()) return null
        bound.accept(report)
        return latest(id)
    }

    private fun current(s: Snapshot) =
        s.online && s.acEnabled != null && clock() - s.observedAtMs in 0L..15_000L

    @Synchronized fun propose(id: String, turnOn: Boolean): AcProposal? {
        pending = null
        if (writes.isLocked || devices().none { it.id == id && it.allowsAc }) return null
        val shown = latest(id) ?: return null
        if (!current(shown) || shown.acEnabled == turnOn) return null
        return AcProposal(shown, turnOn).also { pending = it }
    }

    @Synchronized fun cancel() { pending = null }

    @Synchronized private fun consume(proposal: AcProposal): Boolean {
        if (proposal !== pending) return false
        pending = null
        return true
    }

    suspend fun confirm(proposal: AcProposal): Outcome {
        if (!writes.tryLock()) return Outcome.BUSY
        try {
            val old = proposal.shown
            val id = old.deviceId
            if (!consume(proposal) || latest(id) !== old || !current(old)) return Outcome.STALE
            val key = UUID.randomUUID().toString()
            return withTimeoutOrNull(8_000L) {
                currentCoroutineContext().ensureActive()
                val receipt = access.setAc(id, proposal.turnOn, key) {
                    latest(id) === old && current(old)
                } ?: return@withTimeoutOrNull Outcome.STALE
                if (receipt.deviceId != id || receipt.requestId != key) return@withTimeoutOrNull Outcome.UNKNOWN
                if (!receipt.accepted) return@withTimeoutOrNull Outcome.REFUSED

                // Poll only reads. Never repeat a write, including after a timeout.
                repeat(8) {
                    val report = refresh(id)
                    if (report != null && current(report) && report.sequence > old.sequence &&
                        report.observedAtMs > old.observedAtMs && report.acEnabled == proposal.turnOn) {
                        return@withTimeoutOrNull Outcome.CONFIRMED
                    }
                    delay(750)
                }
                Outcome.UNKNOWN
            } ?: Outcome.UNKNOWN
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: IOException) {
            return Outcome.UNKNOWN
        } catch (_: IllegalStateException) {
            return Outcome.UNKNOWN
        } catch (_: IllegalArgumentException) {
            return Outcome.UNKNOWN
        } finally {
            writes.unlock()
        }
    }
}
