package io.github.powerlite

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class Sample(val second: Long, val input: Double, val output: Double)
data class Bucket(val start: Long, val end: Long, var seconds: Long = 0,
                  var inputWh: Double = 0.0, var outputWh: Double = 0.0)

enum class Period(val title: String) {
    LIVE("实时"), DAY("日"), WEEK("周"), MONTH("月"), ALL("累计")
}

// Timestamps are epoch seconds. Day and week boundaries follow the device, not the phone.
fun intervals(period: Period, first: Long, now: Long, zone: ZoneId): List<Bucket> {
    val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
    val from = when (period) {
        Period.LIVE -> now - 3600
        Period.DAY -> today.atStartOfDay(zone).toEpochSecond()
        Period.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toEpochSecond()
        Period.MONTH -> today.withDayOfMonth(1).atStartOfDay(zone).toEpochSecond()
        Period.ALL -> first
    }
    val result = mutableListOf<Bucket>()
    var cursor = from
    while (cursor < now) {
        val date = Instant.ofEpochSecond(cursor).atZone(zone).toLocalDate()
        val next = when (period) {
            Period.LIVE -> cursor + 60
            Period.DAY -> cursor + 3600
            Period.WEEK, Period.MONTH -> date.plusDays(1).atStartOfDay(zone).toEpochSecond()
            Period.ALL -> date.withDayOfMonth(1).plusMonths(1).atStartOfDay(zone).toEpochSecond()
        }
        result.add(Bucket(cursor, minOf(next, now)))
        cursor = next
    }
    return result
}

// Linear interpolation at bucket boundaries. Ignore gaps, stale updates and duplicate timestamps.
fun aggregate(samples: List<Sample>, ranges: List<Bucket>, maxGap: Long): List<Bucket> {
    val result = ranges.map { Bucket(it.start, it.end) }
    if (result.isEmpty() || samples.isEmpty()) return result
    var i = 0
    var previous = samples.first()
    for (j in 1 until samples.size) {
        val a = previous
        val b = samples[j]
        val duration = b.second - a.second
        if (duration <= 0) continue
        previous = b
        if (duration > maxGap || b.second <= result.first().start) continue
        while (i < result.size && result[i].end <= a.second) i++
        var k = i
        while (k < result.size && result[k].start < b.second) {
            val bin = result[k++]
            val left = maxOf(a.second, bin.start)
            val right = minOf(b.second, bin.end)
            val weight = ((left - a.second) + (right - a.second)) / (2.0 * duration)
            val hours = (right - left) / 3600.0
            bin.seconds += right - left
            bin.inputWh += (a.input + (b.input - a.input) * weight) * hours
            bin.outputWh += (a.output + (b.output - a.output) * weight) * hours
        }
    }
    return result
}
