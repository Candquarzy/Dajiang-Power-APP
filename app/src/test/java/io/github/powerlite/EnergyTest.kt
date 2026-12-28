package io.github.powerlite

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class EnergyTest {
    private val zone = ZoneOffset.ofHours(8)
    private val now = OffsetDateTime.parse("2026-12-28T00:30:00+08:00").toEpochSecond()
    private fun samples(vararg times: Long) = times.map { Sample(it, 220.0, 200.0) }

    @Test fun fiveHours() {
        val bins = aggregate(samples(0, 18000), listOf(Bucket(0, 18000)), 18000)
        assertEquals(1000.0, bins.single().outputWh, 0.001)
        assertEquals(1100.0, bins.single().inputWh, 0.001)
    }

    @Test fun midnightAndMonday() {
        for (p in listOf(Period.DAY, Period.WEEK)) {
            val bins = intervals(p, 0, now, zone)
            val data = listOf(Sample(now - 3600, 0.0, 100.0), Sample(now, 0.0, 100.0))
            assertEquals(50.0, aggregate(data, bins, 3600).single().outputWh, .001)
        }
    }

    @Test fun ignoresGapsDuplicatesAndStaleValues() {
        val result = aggregate(samples(0, 60, 60, 40, 600, 660), listOf(Bucket(0, 660)), 90)
        assertEquals(120L, result.single().seconds)
    }

    @Test fun splitRampAtBoundary() {
        val bins = aggregate(listOf(Sample(0,0.0,0.0), Sample(3600,0.0,200.0)),
            listOf(Bucket(0,1800), Bucket(1800,3600)), 3600)
        assertEquals(25.0, bins[0].outputWh, .001)
        assertEquals(75.0, bins[1].outputWh, .001)
        assertEquals(1800L, bins[0].seconds)
    }

    @Test fun monthBoundary() {
        val end = OffsetDateTime.parse("2027-01-01T01:00:00+08:00").toEpochSecond()
        val bins = intervals(Period.ALL, end - 7200, end, zone)
        assertEquals(2, bins.size)
        assertEquals(end - 3600, bins.last().start)
    }
}
