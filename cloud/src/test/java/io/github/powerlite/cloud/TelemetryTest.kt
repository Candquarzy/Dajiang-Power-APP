package io.github.powerlite.cloud

import org.junit.Assert.*
import org.junit.Test

class TelemetryTest {
    @Test fun decodeKnownUnits() {
        val sample = Telemetry.decode("""{"host":{"battery":{"charge_pct":6350,"temp":-325,"remain_time":87},"power_info":{"input":0,"output":107.5}}}""")
        assertEquals(Telemetry(63.5, -3.25, 87, 0.0, 107.5), sample)
    }

    @Test fun partialUpdateIsNotZero() {
        val sample = Telemetry.decode("""{"host":{"battery":{"charge_pct":12000},"power_info":{"input":-1,"output":0}}}""")
        assertEquals(Telemetry(null, null, null, null, 0.0), sample)
        assertNull(Telemetry.decode("""{"host":{"power_info":{"output":"unknown"}}}"""))
        assertNull(Telemetry.decode("{}"))
        assertNull(Telemetry.decode("bad"))
    }

    @Test fun isolateDevicesAndIgnoreOutOfOrderReports() {
        val meter = Device("test-a", "DJI Power 1000 V2", false)
        val list = BoundDevices(listOf(meter, Device("test-b","Other",true)))
        assertEquals(listOf(meter), list.list())
        val first = Snapshot("test-a", 10, 100L, true, null, false)
        assertTrue(list.accept(first))
        assertFalse(list.accept(first.copy(deviceId = "test-b")))
        assertFalse(list.accept(first.copy(sequence = 9, observedAtMs = 110)))
        assertFalse(list.accept(first.copy(sequence = 11, observedAtMs = 99)))
        assertFalse(list.accept(first))
        assertEquals(first, list.latest("test-a"))
        assertThrows(IllegalArgumentException::class.java) { BoundDevices(listOf(meter, meter)) }
    }
}
