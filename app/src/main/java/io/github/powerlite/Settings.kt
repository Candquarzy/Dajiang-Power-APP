package io.github.powerlite

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val lower = intPreferencesKey("demo.low")
private val upper = intPreferencesKey("demo.high")
val fahrenheit = booleanPreferencesKey("app.fahrenheit")
private val standby = listOf("30 分钟", "1 小时", "3 小时", "5 小时", "12 小时", "永不关闭")
private enum class Timer(val title: String, val options: List<String>, val default: Int) {
    DISPLAY("设备熄屏时间", listOf("10 秒", "30 秒", "1 分钟", "5 分钟", "30 分钟", "永不关闭"), 5),
    POWER("设备待机时间", standby, 1),
    AC("交流电待机时间", standby, 4);
    val key = intPreferencesKey("demo.timer.$name")
}

@Composable
fun Settings(close: () -> Unit) {
    val store = LocalContext.current.preferences
    val prefs by store.data.collectAsState(emptyPreferences())
    var editing by rememberSaveable { mutableStateOf(false) }
    var timer by rememberSaveable { mutableStateOf<Timer?>(null) }
    val scope = rememberCoroutineScope()
    val low = prefs[lower] ?: 15
    val high = prefs[upper] ?: 80
    val useF = prefs[fahrenheit] ?: false
    if (editing) {
        var start by rememberSaveable { mutableIntStateOf(low) }
        var end by rememberSaveable { mutableIntStateOf(high) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("充放电管理") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Metric("放电下限", "$start%")
                    Metric("充电上限", "$end%")
                    RangeSlider(
                        value = start.toFloat()..end.toFloat(),
                        valueRange = 0f..100f,
                        onValueChange = {
                            val l = it.start.roundToInt()
                            val h = it.endInclusive.roundToInt()
                            if (l < h) { start = l; end = h }
                        }
                    )
                    Text("仅保存到演示设备。实际可调范围以设备为准。")
                    Spacer(Modifier.height(12.dp))
                    Text("DJI Home 提示，每完成 5 次充放电循环，电池会自动充至 100% 进行保养。")
                }
            },
            confirmButton = {
                TextButton({
                    scope.launch {
                        store.edit { it[lower] = start; it[upper] = end }
                        editing = false
                    }
                }) { Text("保存到演示") }
            },
            dismissButton = { TextButton({ editing = false }) { Text("取消") } }
        )
        return
    }
    timer?.let { option ->
        AlertDialog(
            onDismissRequest = { timer = null },
            title = { Text(option.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    option.options.forEachIndexed { index, label ->
                        Row(Modifier.fillMaxWidth().clickable {
                            scope.launch { store.edit { it[option.key] = index }; timer = null }
                        }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton((prefs[option.key] ?: option.default) == index, null)
                            Spacer(Modifier.width(12.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ timer = null }) { Text("返回") } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("设置") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("演示模式 · 不改变实际供电", color = MaterialTheme.colorScheme.primary)
                Setting("充放电管理", "$low% – $high%") { editing = true }
                HorizontalDivider()
                Timer.entries.forEach { option ->
                    Setting(option.title, option.options[prefs[option.key] ?: option.default]) { timer = option }
                }
                HorizontalDivider()
                Setting("温度单位", if (useF) "°F" else "°C") {
                    scope.launch { store.edit { it[fahrenheit] = !useF } }
                }
            }
        },
        confirmButton = { TextButton(close) { Text("完成") } }
    )
}

@Composable
private fun Setting(label: String, current: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Text("$current  ›", color = MaterialTheme.colorScheme.primary)
    }
}
