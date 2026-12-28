package io.github.powerlite

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.collectLatest

private val stamp = DateTimeFormatter.ofPattern("MM/dd HH:mm:ss").withZone(ZoneId.systemDefault())
fun Reading.observed(): String = stamp.format(Instant.ofEpochSecond(second))
fun Int?.powerText() = this?.let { "$it W" } ?: "—"

@Composable
fun PowerHome() {
    val context = LocalContext.current
    val store = remember { MeterStore.get(context) }
    var history by remember { mutableStateOf<List<Reading>?>(null) }
    var demo by rememberSaveable { mutableStateOf(false) }
    var sources by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    LaunchedEffect(store) {
        store.changes.collectLatest { history = store.history() }
    }
    val rows = history ?: return
    Dashboard(if (demo) emptyList() else rows) { sources = true }
    if (sources) AlertDialog(
        onDismissRequest = { sources = false },
        title = { Text("数据来源") },
        text = {
            Column {
                Text("DJI Home 只读采样", fontWeight = FontWeight.Bold)
                Text("调试采样器运行时，仅记录前台电源面板中可见的数值。切回此页查看最近读数。输入与输出分别采集，离开面板后不补值。")
                Spacer(Modifier.height(12.dp))
                Text("本机共载入 ${rows.size} 条记录。只适用于一台设备，更换设备前请清空。")
                if (rows.isNotEmpty()) {
                    TextButton({ clearing = true; sources = false }) { Text("清空采样记录") }
                }
                TextButton({
                    context.packageManager.getLaunchIntentForPackage("com.dji.home")?.let(context::startActivity)
                    sources = false
                }, enabled = context.packageManager.getLaunchIntentForPackage("com.dji.home") != null) {
                    Text("打开 DJI Home")
                }
            }
        },
        confirmButton = { TextButton({ sources = false }) { Text("完成") } },
        dismissButton = {
            if (rows.isNotEmpty()) TextButton({ demo = !demo; sources = false }) {
                Text(if (demo) "查看实测" else "切换演示")
            }
        }
    )
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false },
        title = { Text("清空本机全部采样记录？") },
        confirmButton = { TextButton({ store.clear(); demo = false; clearing = false }) { Text("清空") } },
        dismissButton = { TextButton({ clearing = false }) { Text("取消") } }
    )
}

@Composable
fun ObservedSummary(last: Reading, input: Reading?, output: Reading?) {
    Surface(shape = RoundedCornerShape(26.dp), color = Color(0xFF113C42), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Text("DJI Home  ·  只读采样", color = Color(0xFF90F5C6), fontSize = 14.sp)
            Text("最近读取  ${last.observed()}", fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(last.battery?.let { "$it%" } ?: "—", fontSize = 50.sp, fontWeight = FontWeight.Bold)
                Text(last.temperature ?: "—", fontSize = 20.sp)
            }
            last.remaining?.let { Text(it, fontSize = 14.sp) }
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Color.White.copy(alpha = .2f))
            Row {
                listOf("↓ 总输入" to input, "↑ 总输出" to output).forEach { (label, record) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, color = Color(0xFFC0DFDD), fontSize = 13.sp)
                        Text(record?.watts.powerText(), fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        Text(record?.observed() ?: "未采集", fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("离开 DJI Home 面板后暂停更新", color = Color(0xFFC0DFDD), fontSize = 12.sp)
        }
    }
}
