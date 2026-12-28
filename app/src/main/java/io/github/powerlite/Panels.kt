package io.github.powerlite

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val Context.preferences by preferencesDataStore("power_lite")
private val orderKey = stringPreferencesKey("demo.order")
private val hiddenKey = stringSetPreferencesKey("demo.hidden")

private fun List<Panel>.move(item: Panel, destination: Panel) = toMutableList().apply {
    val index = indexOf(destination)
    remove(item)
    add(index, item)
}

@Composable
fun Panels(scroll: ScrollState, content: @Composable (Panel) -> Unit) {
    val prefs = LocalContext.current.preferences
    val saved by prefs.data.collectAsState(emptyPreferences())
    val scope = rememberCoroutineScope()
    val order = remember(saved) {
        val keys = saved[orderKey].orEmpty().split(",")
        (keys.mapNotNull { key -> Panel.entries.find { it.name == key } } + Panel.entries).distinct()
    }
    val hidden = saved[hiddenKey].orEmpty()
    fun reorder(items: List<Panel>) {
        scope.launch { prefs.edit { it[orderKey] = items.joinToString(",") { item -> item.name } } }
    }
    fun toggle(item: Panel) {
        scope.launch {
            prefs.edit {
                val current = it[hiddenKey].orEmpty()
                it[hiddenKey] = if (item.name in current) current - item.name else current + item.name
            }
        }
    }
    var manage by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf<Panel?>(null) }
    var pointer by remember { mutableFloatStateOf(0f) }
    var initial by remember { mutableFloatStateOf(0f) }
    val centers = remember { mutableMapOf<Panel,Float>() }
    val visible = order.filterNot { it.name in hidden }
    val drag = pointer + scroll.value - initial
    val target = active?.let { item ->
        val cursor = (centers[item] ?: 0f) + drag
        if (drag > 0) visible.lastOrNull { (centers[it] ?: Float.MAX_VALUE) <= cursor }
        else visible.firstOrNull { (centers[it] ?: Float.MIN_VALUE) >= cursor }
    }
    val latestTarget by rememberUpdatedState(target)
    val haptic = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    LaunchedEffect(active) {
        while (active != null) {
            val amount = when {
                pointer < edge -> -edge / 8
                pointer > scroll.viewportSize - edge -> edge / 8
                else -> 0f
            }
            if (amount != 0f) scroll.scrollBy(amount)
            delay(16)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (active == null) "长按标题排序" else "松开移至 ${target?.label.orEmpty()} 的位置",
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        TextButton({ manage = true }) { Text("管理卡片") }
    }
    visible.forEach { item ->
        key(item) {
            val moving = active == item
            var top by remember { mutableFloatStateOf(0f) }
            Surface(
                modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                    top = it.positionInParent().y
                    centers[item] = top + it.size.height / 2f
                }.zIndex(if (moving) 1f else 0f).graphicsLayer {
                    translationY = if (moving) drag else 0f
                    alpha = if (moving) .82f else 1f
                },
                shape = RoundedCornerShape(22.dp),
                tonalElevation = if (item == target) 16.dp else 0.dp,
                shadowElevation = if (moving) 6.dp else 0.dp
            ) {
                Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("☰   ${item.label}", Modifier.weight(1f).pointerInput(item, order, hidden) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    pointer = top + it.y - scroll.value
                                    initial = pointer + scroll.value
                                    active = item
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDragCancel = { active = null },
                                onDragEnd = {
                                    latestTarget?.let { dest -> if (dest != item) reorder(order.move(item, dest)) }
                                    active = null
                                }
                            ) { change, delta -> change.consume(); pointer += delta.y }
                        }.padding(vertical = 16.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        TextButton({ toggle(item) }) { Text("隐藏") }
                    }
                    content(item)
                }
            }
        }
    }
    if (manage) AlertDialog(
        onDismissRequest = { manage = false },
        title = { Text("管理卡片") },
        text = {
            Column {
                Text("隐藏不会影响供电或统计")
                order.forEachIndexed { i, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item.name !in hidden, { toggle(item) })
                        Text(item.label, Modifier.weight(1f))
                        TextButton({ reorder(order.move(item, order[i-1])) }, enabled = i > 0) { Text("上移") }
                        TextButton({ reorder(order.move(item, order[i+1])) }, enabled = i < order.lastIndex) { Text("下移") }
                    }
                }
            }
        },
        confirmButton = { TextButton({ manage = false }) { Text("完成") } },
        dismissButton = { TextButton({
            scope.launch { prefs.edit { it.remove(orderKey); it.remove(hiddenKey) } }
        }) { Text("恢复默认布局") } }
    )
}
