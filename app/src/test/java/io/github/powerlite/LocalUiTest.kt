package io.github.powerlite

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Rule
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h880dp")
class LocalUiTest {
    // Queue recompositions on the test clock when a background flow publishes data.
    @OptIn(ExperimentalTestApi::class)
    @get:Rule val ui = createAndroidComposeRule<MainActivity>(effectContext = StandardTestDispatcher())

    @Before fun awaitDatabase() {
        ui.waitUntil(10000) { ui.onAllNodesWithText("数据源").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun standbyOptionsAreNestedInSettings() {
        ui.onNodeWithText("设置").performClick()
        ui.onNodeWithText("充放电管理").assertExists()
        ui.onNodeWithText("设备待机时间").performClick()
        ui.onNodeWithText("12 小时").assertExists()
    }

    @Test fun readingRequiresExplicitSystemOptIn() {
        ui.onNodeWithText("数据源").performClick()
        ui.onNodeWithText("手机采集未连接").assertExists()
        ui.onNodeWithText("去开启「Power Lite 电源只读采集」").assertExists()
        ui.onNodeWithText("完成").performClick()
        ui.onNodeWithText("数据来源").assertDoesNotExist()
    }

    @Test fun noPowerChangeWhenCanceling() {
        ui.onNode(isToggleable()).performScrollTo().performClick()
        ui.onNodeWithText("取消").performClick()
        ui.onNode(isToggleable()).assertIsOn()
    }
}
