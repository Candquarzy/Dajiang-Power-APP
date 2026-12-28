package io.github.powerlite

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h880dp")
class LocalUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun standbyOptionsAreNestedInSettings() {
        ui.onNodeWithText("设置").performClick()
        ui.onNodeWithText("充放电管理").assertExists()
        ui.onNodeWithText("设备待机时间").performClick()
        ui.onNodeWithText("12 小时").assertExists()
    }

    @Test fun noPowerChangeWhenCanceling() {
        ui.onNode(isToggleable()).performScrollTo().performClick()
        ui.onNodeWithText("取消").performClick()
        ui.onNode(isToggleable()).assertIsOn()
    }
}
