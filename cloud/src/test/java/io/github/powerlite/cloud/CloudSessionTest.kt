package io.github.powerlite.cloud

import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CloudSessionTest {
    private class Fixture : PowerAccess {
        var now = 50000L
        var report = Snapshot("A", 10, 49500L, true, null, true)
        var active = true
        var writable = true
        var writes = 0
        var accepted = true
        var receiptId = "A"
        var delayed = false
        var onWrite: suspend () -> Unit = {}
        override fun active() = active
        override suspend fun devices() = listOf(Device("A","DJI Power 1000 V2",writable))
        override suspend fun read(id: String) = report
        override suspend fun setAc(id: String, on: Boolean, requestId: String, valid: () -> Boolean): Receipt? {
            if (delayed) now += 30000
            if (!valid()) return null
            writes++
            onWrite()
            return Receipt(receiptId, requestId, accepted)
        }
        suspend fun session() = CloudSession.open(this) { now }.also { it.refresh("A") }
    }

    @Test fun cancelledOrLoggedOutNeverWrites() = runTest {
        val f = Fixture()
        val s = f.session()
        val cancelled = s.propose("A",false)!!
        s.cancel()
        assertEquals(Outcome.STALE, s.confirm(cancelled))
        val p = s.propose("A",false)!!
        f.active = false
        assertNull(s.latest("A"))
        assertTrue(s.devices().isEmpty())
        assertEquals(Outcome.STALE, s.confirm(p))
        assertEquals(0,f.writes)
    }

    @Test fun denyOfflineReadOnlyOrUnknownDevice() = runTest {
        val f = Fixture()
        f.writable = false
        assertNull(f.session().propose("A",false))
        f.writable = true
        f.report = f.report.copy(online = false)
        assertNull(f.session().propose("A",false))
        assertNull(f.session().propose("B",false))
        assertEquals(0,f.writes)
    }

    @Test fun rejectStaleConfirmationAndExpiredAuthorizationWindow() = runTest {
        val f = Fixture()
        val s = f.session()
        val p = s.propose("A", false)!!
        f.report = f.report.copy(sequence=11, observedAtMs=49999L)
        s.refresh("A")
        assertEquals(Outcome.STALE, s.confirm(p))
        f.delayed = true
        assertEquals(Outcome.STALE, s.confirm(s.propose("A",false)!!))
        assertEquals(0,f.writes)
    }

    @Test fun receiptDoesNotMeanExecution() = runTest {
        val f = Fixture()
        val s = f.session()
        val p = s.propose("A",false)!!
        assertEquals(Outcome.UNKNOWN, s.confirm(p))
        assertEquals(Outcome.STALE, s.confirm(p))
        assertEquals(1,f.writes)
    }

    @Test fun timeoutOrWrongDeviceDoesNotRetry() = runTest {
        val f = Fixture()
        val s = f.session()
        f.receiptId = "B"
        assertEquals(Outcome.UNKNOWN, s.confirm(s.propose("A",false)!!))
        f.onWrite = { delay(9000) }
        assertEquals(Outcome.UNKNOWN, s.confirm(s.propose("A",false)!!))
        assertEquals(2,f.writes)
    }

    @Test fun readbackMustBeNewAndForSelectedDevice() = runTest {
        val f = Fixture()
        val s = f.session()
        f.onWrite = {
            f.report = Snapshot("B",11,50000L,true,null,false)
        }
        assertEquals(Outcome.UNKNOWN, s.confirm(s.propose("A",false)!!))
        f.onWrite = { f.report = f.report.copy(deviceId="A") }
        assertEquals(Outcome.CONFIRMED, s.confirm(s.propose("A",false)!!))
        assertNull(s.propose("A",false))
    }

    @Test fun concurrentTapIsIgnored() = runTest {
        val f = Fixture()
        val s = f.session()
        f.accepted = false
        f.onWrite = { delay(100) }
        val p = s.propose("A",false)!!
        val first = async(start = CoroutineStart.UNDISPATCHED) { s.confirm(p) }
        assertEquals(Outcome.BUSY, s.confirm(p))
        assertEquals(Outcome.REFUSED,first.await())
        assertEquals(1,f.writes)
    }
}
