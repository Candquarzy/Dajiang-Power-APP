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
fun Trends() {
    var period by rememberSaveable { mutableStateOf(Period.LIVE) }
    val now = rememberSaveable { Instant.now().epochSecond }
    val history by produceState<List<Sample>>(emptyList(), now) {
        value = withContext(Dispatchers.Default) { demoHistory(now) }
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
        if (history.isEmpty()) return@Column
        val bins = remember(history, period) {
            aggregate(history, intervals(period, history.first().second, now, zone), 360)
        }
        val seconds = bins.sumOf { it.seconds }
        if (seconds == 0L) {
            Text("暂无记录")
            return@Column
        }
        val teal = palette.primary
        val blue = if (isSystemInDarkTheme()) Color(0xFF9FB8FF) else Color(0xFF4965D5)
        val grid = palette.onSurface.copy(alpha = .09f)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("● 输入", color = teal, fontSize = 12.sp)
            Text("● 输出", color = blue, fontSize = 12.sp)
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
                series(teal) { it.inputWh }
                series(blue) { it.outputWh }
            }
        }
        val fmt = DateTimeFormatter.ofPattern(if (period == Period.LIVE) "HH:mm" else "MM/dd HH:mm").withZone(zone)
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmt.format(Instant.ofEpochSecond(bins.first().start)), fontSize = 11.sp)
            Text(when(period) {
                Period.LIVE -> "近 1 小时"
                Period.DAY -> "今天"
                Period.WEEK -> "本周"
                Period.MONTH -> "本月"
                Period.ALL -> "自记录起"
            }, fontSize = 12.sp)
            Text(fmt.format(Instant.ofEpochSecond(now)), fontSize = 11.sp)
        }
        fun format(wh: Double) = String.format(Locale.ROOT, "%.3f 度", wh / 1000)
        Metric("用电量 · 总输出", format(bins.sumOf { it.outputWh }))
        Metric("输入电量", format(bins.sumOf { it.inputWh }))
        Text("模拟历史 · 估算覆盖 ${100 * seconds / (now - bins.first().start)}% · UTC+8",
            fontSize = 12.sp, color = palette.onSurfaceVariant)
    }
}
