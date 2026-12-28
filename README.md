# Power Lite

面向 DJI Power 1000 V2 的非官方 Android 客户端原型。Kotlin、Jetpack Compose、Material 3。

**当前仅演示。** 未取得 DJI Home 云端设备授权接口。数据由本地生成，操作不会改变真实设备，不收集 DJI 密码。请继续使用 DJI Home 管理实际供电。

### 预览版功能

- 仪表盘显示电量、温度、输入输出和 AC 合计。USB、SDC 没有数据时显示短横线。AC 开关需要二次确认，只切换本地模拟负载。
- 长按卡片标题上下移动，或通过「管理卡片」上移、下移、隐藏和恢复。DataStore 记住选择，隐藏卡片不会关断负载。
- 「设置 → 充放电管理」提供上下限预览。熄屏、整机待机、交流待机和温度单位分别设置。
- 趋势图使用一份固定的 90 天模拟历史。实时页展示启动时最近一小时的示例，日、周、月和累计分别按 UTC+8 自然周期和记录起点计算。模拟开关不改写历史。
- 用电量按总输出功率积分，输入电量另列。按实际秒数计算梯形面积，跨周期在边界插值，跳过长时间缺测与重复样本。1 度等于 1 kWh。

后续接入真实数据需要设备方提供授权方式、历史或累计电量接口，以及控制回执。当前没有验证独立 AC 插座读数。

### 构建

使用 JDK 21 和 Android SDK 36。在项目根目录执行以下命令，Windows 将 `./gradlew` 替换为 `.\gradlew.bat`。

| 命令 | 用途 |
| --- | --- |
| `./gradlew assemblePreview` | 压缩预览版，使用本机调试签名，输出到 `app/build/outputs/apk/preview/app-preview.apk` |
| `./gradlew assembleDebug` | 可调试版本，与预览版共用包名 `io.github.powerlite.debug` |
| `./gradlew testDebugUnitTest` | 用电量计算及 Robolectric 界面测试 |
| `./gradlew connectedDebugAndroidTest` | 在已连接的测试设备上执行 Compose 测试，测试前将演示卡片恢复为默认布局 |
| `./gradlew assembleRelease` | 未签名的压缩版本 |

预览版仅供本机测试。构建过程不需要 DJI 账号或签名密钥。仓库未包含真机截图、账户、设备标识和本地签名文件。

### 设计

浏览器可打开 [首页交互草图](docs/dashboard-preview.html)。其中所有数值均为示例。
