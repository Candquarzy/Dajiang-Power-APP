package io.github.powerlite

import android.content.Intent
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    val connected by PanelReaderService.connected.collectAsState()
    LaunchedEffect(store) {
        store.changes.collectLatest { history = store.history() }
    }
    val rows = history ?: return
    Dashboard(if (demo) emptyList() else rows) { sources = true }
    if (sources) AlertDialog(
        onDismissRequest = { sources = false },
        title = { Text("数据来源") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (connected) "手机采集已开启" else "手机采集未连接",
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("无障碍服务仅在 DJI Home 电源面板可见时，约每 2 秒记录电量、温度、时长和功率。仅存本机，不截屏、不操作设备。锁屏或离开面板暂停。")
                TextButton({
                    context.startActivity(Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS))
                }) { Text(if (connected) "管理或关闭无障碍服务" else "去开启「Power Lite 电源只读采集」") }
                Text("进入简体中文的 DJI Power 1000 V2 面板，分别在输入和输出页停留几秒，再回这里查看。")
                val home = context.packageManager.getLaunchIntentForPackage(HOME_PACKAGE)
                if (home != null) {
                    FilledTonalButton({ demo = false; sources = false; context.startActivity(home) }) {
                        Text("打开 DJI Home")
                    }
                } else Text("请先安装 DJI Home")
                Spacer(Modifier.height(12.dp))
                rows.lastOrNull()?.let { Text("最近读取  ${it.observed()}") }
                Text("本机共载入 ${rows.size} 条记录。只适用于一台设备，更换设备前请清空。")
                if (rows.isNotEmpty()) {
                    TextButton({ clearing = true; sources = false }) { Text("清空采样记录") }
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
