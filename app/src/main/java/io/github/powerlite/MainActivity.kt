package io.github.powerlite

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.emptyPreferences
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val scheme = if (isSystemInDarkTheme()) darkColorScheme(
                primary = Color(0xFF77E5BF), background = Color(0xFF0D151B), surface = Color(0xFF17232A)
            ) else lightColorScheme(
                primary = Color(0xFF006C60), background = Color(0xFFF0F4F6), surface = Color.White,
                onSurface = Color(0xFF142930), onSurfaceVariant = Color(0xFF506573)
            )
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize(), color = scheme.background) { PowerHome() }
            }
        }
    }
}

enum class Panel(val label: String) {
    TREND("功率趋势"), AC("交流电"), USB("USB 输出"), SDC("SDC 接口")
}

@Composable
fun Dashboard(records: List<Reading>, onSource: () -> Unit) {
    val last = records.lastOrNull()
    val input = records.lastOrNull { !it.output }
    val output = records.lastOrNull { it.output }
    var enabled by rememberSaveable { mutableStateOf(true) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    if (last == null && settings) Settings { settings = false }
    val scroll = rememberScrollState()
    Column(
        Modifier.safeDrawingPadding().verticalScroll(scroll).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("POWER LITE", fontSize = 12.sp, letterSpacing = 2.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text("DJI Power 1000 V2", fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }
            TextButton(onSource) { Text("数据源") }
            if (last == null) FilledTonalButton({ settings = true }) { Text("设置") }
        }
        if (last == null) Summary(enabled) else ObservedSummary(last, input, output)
        Panels(scroll) { panel ->
            when (panel) {
                Panel.TREND -> Trends(records)
                Panel.AC -> if (last != null) {
                    Metric("输入 · " + (input?.observed() ?: "未采集"), input?.ac.powerText())
                    Metric("输出 · " + (output?.observed() ?: "未采集"), output?.ac.powerText())
                } else {
                    Metric("AC 输入合计", if (enabled) "228 W" else "31 W")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Metric("AC 输出合计", if (enabled) "197 W" else "0 W") }
                        Spacer(Modifier.width(14.dp))
                        Switch(enabled, onCheckedChange = { confirm = true })
                    }
                }
                Panel.USB -> {
                    if (last != null) Text(output?.observed() ?: "未采集输出页", fontSize = 12.sp)
                    Ports(output?.usb, "A1", "A2", "C1", "C2")
                }
                Panel.SDC -> {
                    if (last != null) Text(if (last.output) "输出页" else "输入页", fontSize = 12.sp)
                    Ports(last?.sdc, "SDC 1", "SDC 2")
                }
            }
        }
    }
    if (last == null && confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(if (enabled) "模拟关闭 AC 输出？" else "模拟开启 AC 输出？") },
        text = { Text("只改变本机演示负载，不会操作真实电源。") },
        confirmButton = { TextButton({ enabled = !enabled; confirm = false }) { Text("确认模拟") } },
        dismissButton = { TextButton({ confirm = false }) { Text("取消") } }
    )
}

@Composable
fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Ports(values: List<Int?>?, vararg names: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
        names.forEachIndexed { i, name ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(name, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(values?.getOrNull(i).powerText(), fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Summary(enabled: Boolean) {
    val mint = Color(0xFF90F5C6)
    val muted = Color(0xFFC0DFDD)
    val prefs by LocalContext.current.preferences.data.collectAsState(emptyPreferences())
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(
        Brush.linearGradient(listOf(Color(0xFF0F2937), Color(0xFF11544F))), RoundedCornerShape(26.dp)
    )) {
        Canvas(Modifier.matchParentSize()) {
            for (i in 0..7) drawCircle(mint.copy(alpha = .075f), 50.dp.toPx() + i * 10.dp.toPx(),
                Offset(size.width * .88f, 0f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        Column(Modifier.padding(20.dp)) {
            Text("演示数据  ·  未连接设备", color = muted, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("77%", color = mint, fontSize = 55.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp)
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (prefs[fahrenheit] == true) "82.6 °F" else "28.1 °C", color = Color.White, fontWeight = FontWeight.Medium)
                    Text(if (enabled) "AC 已开启" else "AC 已关闭", color = muted, fontSize = 13.sp)
                }
            }
            Text(if (enabled) "剩余可用时间   99 小时" else "暂无输出负载", color = muted, fontSize = 14.sp)
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Color.White.copy(alpha = .19f))
            Row {
                listOf("↓  总输入" to if (enabled) 228 else 31, "↑  总输出" to if (enabled) 197 else 0).forEach { (label, watts) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, color = muted, fontSize = 13.sp)
                        Text("$watts W", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
