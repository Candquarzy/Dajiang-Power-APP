package io.github.powerlite

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Before
import org.junit.Test

class DashboardTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tap(text: String) = ui.onNodeWithText(text).performClick()
    @Before fun useDemoControls() {
        ui.waitUntil(10000) { ui.onAllNodesWithText("数据源").fetchSemanticsNodes().isNotEmpty() }
        if (ui.onAllNodesWithText("设置").fetchSemanticsNodes().isEmpty()) {
            tap("数据源")
            tap("切换演示")
        }
    }

    @Test fun timersAndChargeLimitsAreNested() {
        ui.onNodeWithText("充放电管理").assertDoesNotExist()
        tap("设置")
        tap("充放电管理")
        ui.onNodeWithText("放电下限").assertIsDisplayed()
        tap("取消")
        for (title in listOf("设备熄屏时间", "交流电待机时间", "设备待机时间")) {
            tap(title)
            ui.onNodeWithText("永不关闭").assertExists()
            tap("返回")
        }
        tap("完成")
    }

    @Test fun chartPeriodsAndACConfirmation() {
        ui.waitUntil(5000) {
            ui.onAllNodesWithText("实时").fetchSemanticsNodes().isNotEmpty()
        }
        for ((tab, label) in listOf("日" to "今天", "周" to "本周", "月" to "本月",
            "累计" to "自记录起", "实时" to "近 1 小时")) {
            ui.onNodeWithText(tab).performScrollTo().performClick()
            ui.onNodeWithText(label).assertExists()
        }
        ui.onNode(isToggleable()).performScrollTo().performClick()
        tap("取消")
        ui.onNode(isToggleable()).assertIsOn()
    }
}
