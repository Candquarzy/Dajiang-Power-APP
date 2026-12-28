package io.github.powerlite

import android.view.accessibility.AccessibilityNodeInfo
import io.github.powerlite.meter.PanelFields
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PanelFieldsTest {
    private fun node(value: String) = AccessibilityNodeInfo().apply {
        packageName = HOME_PACKAGE
        isVisibleToUser = true
        text = value
    }

    @Test fun readsOnlyVisibleDashboardFields() {
        val root = node("DJI Power 1000 V2")
        val children = listOf(
            node("已连接"), node("总输出\n42 W"), node("59%"),
            node("非电源文本"), node("10 W").apply { isPassword = true },
            node("12 W").apply { isEditable = true },
            node("99 W").apply { isVisibleToUser = false },
            node("20 W").apply { packageName = "other.app" }
        )
        children.forEach { shadowOf(root).addChild(it) }
        val fields = PanelFields.read(root)
        assertEquals(listOf("DJI Power 1000 V2", "已连接", "总输出", "42 W", "59%"), fields)
        assertEquals(42, parseReading(fields)?.watts)
    }

    @Test fun ignoresOtherAppsAndDisconnectedOrAmbiguousPanels() {
        val panel = "DJI Power 1000 V2\n已连接\n总输入\n120 W"
        assertTrue(PanelFields.read(node(panel).apply { packageName = "other.app" }).isEmpty())
        assertTrue(PanelFields.read(node(panel.replace("已连接", "未连接"))).isEmpty())
        assertTrue(PanelFields.read(node(panel + "\n总输出\n10 W")).isEmpty())
    }
}
