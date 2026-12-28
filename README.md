# Power Lite

面向 DJI Power 1000 V2 的非官方 Android 客户端原型。Kotlin、Jetpack Compose、Material 3。

**当前仅演示。** 未取得 DJI Home 云端设备授权接口。数据由本地生成，操作不会改变真实设备，不收集 DJI 密码。请继续使用 DJI Home 管理实际供电。

### 构建

使用 JDK 21 和 Android SDK 36，在项目根目录执行 `./gradlew testDebugUnitTest assembleDebug`。Windows 使用 `.\gradlew.bat testDebugUnitTest assembleDebug`。APK 位于 `app/build/outputs/apk/debug/`。

### 设计

浏览器可打开 [首页交互草图](docs/dashboard-preview.html)。其中所有数值均为示例。
