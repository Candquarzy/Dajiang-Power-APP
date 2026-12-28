package io.github.powerlite

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val zone = ZoneOffset.ofHours(8)

// One coherent fixture for every time range. No device or network access.
private fun demoHistory(end: Long): List<Sample> = buildList {
    var time = end - 90L * 86400
    while (time <= end) {
        val m = time / 60.0
        val output = 155 + 22*sin(m/1150) + 24*cos(m/220) + 34*sin(m/5) + 16*cos(m*3)
        add(Sample(time, output + 32 + 13*cos(m*.7), output))
        time += if (time < end - 3600) 300 else 60
    }
}

@Composable
fun Trends(records: List<Reading> = emptyList()) {
    var period by rememberSaveable { mutableStateOf(Period.LIVE) }
    val demo = records.isEmpty()
    var output by rememberSaveable(demo) { mutableStateOf(records.lastOrNull()?.output ?: true) }
    val demoEnd = rememberSaveable { Instant.now().epochSecond }
    val now = records.lastOrNull()?.second ?: demoEnd
    val history by produceState<List<Sample>>(emptyList(), records, output) {
        value = emptyList()
        value = withContext(Dispatchers.Default) {
            if (demo) demoHistory(now) else records.filter { it.output == output }.map {
                val w = it.watts.toDouble()
                if (output) Sample(it.second, 0.0, w) else Sample(it.second, w, 0.0)
            }
        }
    }
    Column {
        val palette = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(12.dp)
        Row(Modifier.fillMaxWidth().background(palette.background, shape).padding(3.dp)) {
            for (p in Period.entries) {
                val selected = p == period
                Box(Modifier.weight(1f).clip(shape)
                    .background(if (selected) palette.surface else Color.Transparent)
                    .clickable { period = p }.height(42.dp), contentAlignment = Alignment.Center) {
                    Text(p.title, color = if (selected) palette.primary else palette.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        }
        if (!demo) Row {
            TextButton({ output = false }, enabled = output) { Text(if (output) "输入" else "● 输入") }
            TextButton({ output = true }, enabled = !output) { Text(if (!output) "输出" else "● 输出") }
        }
        if (history.isEmpty()) {
            if (!demo) Text("该方向暂无采样")
            return@Column
        }
        val bins = remember(history, period, now, demo) {
            val ranges = if (!demo && period == Period.LIVE) {
                (now-120 until now step 2).map { Bucket(it, it+2) }
            } else intervals(period, history.first().second, now, zone)
            aggregate(history, ranges, if (demo) 360 else 5)
        }
        val seconds = bins.sumOf { it.seconds }
        if (seconds == 0L) {
            Text("此时段没有连续采样，无法估算电量")
            return@Column
        }
        val teal = palette.primary
        val blue = if (isSystemInDarkTheme()) Color(0xFF9FB8FF) else Color(0xFF4965D5)
        val grid = palette.onSurface.copy(alpha = .09f)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (demo || !output) Text("● 输入", color = teal, fontSize = 12.sp)
            if (demo || output) Text("● 输出", color = blue, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text("平均功率 / W", fontSize = 12.sp, color = palette.onSurfaceVariant)
        }
        val peak = bins.maxOf { max(it.inputWh, it.outputWh) * 3600 / it.seconds.coerceAtLeast(1) }
        val ceiling = max(100, ceil(peak / 100).toInt() * 100)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(122.dp)) {
            Column(Modifier.fillMaxHeight().width(36.dp), verticalArrangement = Arrangement.SpaceBetween) {
                for (tick in listOf(ceiling, ceiling/2, 0)) Text("$tick", fontSize = 11.sp, color = palette.onSurfaceVariant)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight().padding(vertical = 12.dp, horizontal = 4.dp)) {
                for (tick in 0..4) {
                    val y = tick * size.height / 4
                    drawLine(grid, Offset(0f,y), Offset(size.width,y), 1.dp.toPx())
                }
                fun series(color: Color, wh: (Bucket) -> Double) {
                    var previous: Offset? = null
                    bins.forEachIndexed { index, bin ->
                        if (bin.seconds == 0L) { previous = null; return@forEachIndexed }
                        val x = if (bins.size == 1) size.width/2 else index * size.width/(bins.size-1)
                        val y = size.height * (1 - wh(bin)*3600/bin.seconds/ceiling).toFloat()
                        val point = Offset(x,y)
                        previous?.let { drawLine(color,it,point,2.dp.toPx(),StrokeCap.Round) }
                        if (previous == null || index == bins.lastIndex) drawCircle(color,3.dp.toPx(),point)
                        previous = point
                    }
                }
                if (demo || !output) series(teal) { it.inputWh }
                if (demo || output) series(blue) { it.outputWh }
            }
        }
        val fmt = DateTimeFormatter.ofPattern(when {
            period != Period.LIVE -> "MM/dd HH:mm"
            demo -> "HH:mm"
            else -> "HH:mm:ss"
        }).withZone(zone)
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmt.format(Instant.ofEpochSecond(bins.first().start)), fontSize = 11.sp)
            Text(when(period) {
                Period.LIVE -> if (demo) "近 1 小时" else "最后 2 分钟"
                Period.DAY -> if (demo) "今天" else "采样日"
                Period.WEEK -> if (demo) "本周" else "采样周"
                Period.MONTH -> if (demo) "本月" else "采样月"
                Period.ALL -> "自记录起"
            }, fontSize = 12.sp)
            Text(fmt.format(Instant.ofEpochSecond(now)), fontSize = 11.sp)
        }
        fun format(wh: Double) = if (!demo && wh < 100) {
            String.format(Locale.ROOT, "%.3f Wh", wh)
        } else String.format(Locale.ROOT, "%.3f 度", wh / 1000)
        if (demo || output) Metric("用电量 · 总输出", format(bins.sumOf { it.outputWh }))
        if (demo || !output) Metric("输入电量", format(bins.sumOf { it.inputWh }))
        Text(if (demo) "模拟历史 · UTC+8" else "仅估算已记录时段 · 共 ${seconds} 秒 · UTC+8",
            fontSize = 12.sp, color = palette.onSurfaceVariant)
    }
}
