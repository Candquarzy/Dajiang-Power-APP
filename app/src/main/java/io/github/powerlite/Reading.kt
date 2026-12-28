package io.github.powerlite

import java.time.Instant

data class Reading(
    val second: Long,
    val output: Boolean,
    val watts: Int,
    val battery: Int?,
    val temperature: String?,
    val remaining: String?,
    val ac: Int?,
    val usb: List<Int?>,
    val sdc: List<Int?>
)

private val power = Regex("""(\d{1,4}) W""")
private val temperature = Regex("""-?\d{1,3}(?:\.\d)?°[CF]""")
private val duration = Regex("""\d{1,3} h \d{1,2} min""")

fun parseReading(fields: List<String>, second: Long = Instant.now().epochSecond): Reading? {
    if (fields.size > 60 || fields.count { it == "DJI Power 1000 V2" } != 1 || "已连接" !in fields) return null
    if (fields.count { it == "总输入" || it == "总输出" } != 1) return null
    val output = "总输出" in fields
    fun watts(index: Int) = fields.getOrNull(index)?.let { power.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }
    fun after(label: String): Int? = fields.indexOf(label).takeIf { it >= 0 }?.let { watts(it + 1) }
    val total = after(if (output) "总输出" else "总输入") ?: return null
    val battery = fields.firstOrNull { it.endsWith("%") }?.dropLast(1)?.toIntOrNull()?.takeIf { it in 0..100 }
    val timeIndex = fields.indexOfFirst { it == "剩余可用时间" || it == "预计充满时间" }
    val time = if (timeIndex < 0) null else fields.getOrNull(timeIndex + 1)?.takeIf(duration::matches)
        ?.let { fields[timeIndex] + "  " + it }
    val usb = fields.indexOf("USB")
    val sdc = fields.indexOf("SDC")
    // This version of DJI Home places the pair of SDC values before the two SDC labels.
    val pair = sdc >= 2 && fields.getOrNull(sdc + 1) == "SDC" &&
        (usb == -1 || sdc == usb + 7) &&
        (sdc-2 until sdc).all { fields[it] == "-- W" || watts(it) != null }
    return Reading(second, output, total, battery, fields.firstOrNull(temperature::matches), time,
        after("AC"), List(4) { if (output && usb >= 0) watts(usb + 1 + it) else null },
        List(2) { if (pair) watts(sdc - 2 + it) else null })
}
