# Power Lite

面向 DJI Power 1000 V2 的非官方 Android 客户端原型。Kotlin、Jetpack Compose、Material 3。

**0.3.0 · 手机只读采集预览。** 安装后可在手机上读取 DJI Home 正在显示的电源数值，无需连接电脑。未取得 DJI 云端设备授权接口。无需在 Power Lite 登录，无网络权限，不下发电源指令。请继续使用 DJI Home 管理实际供电。

另有独立的 [云端接入验证模块](cloud/README.md)，仅用于离线开发和测试。尚未接通 DJI Home 的个人账号、设备列表或写入接口，不包含在手机预览版中。

### 手机独立采集

1. 在 DJI Home 中登录并绑定电源，确认简体中文的「DJI Power 1000 V2」面板显示「已连接」。
2. 在 Power Lite 点击「数据源」→「去开启」，在系统无障碍设置的已下载应用中手动开启「Power Lite 电源只读采集」。系统授予读取窗口内容的能力，请确认信任安装来源。可在同一位置随时关闭，关闭不会删除已有读数。
3. 回到「数据源」确认显示「手机采集已开启」。点击「打开 DJI Home」，进入电源面板，在输出和输入页分别停留至少 6 秒。
4. 切回 Power Lite，确认「最近读取」和输入、输出时间有更新。首次采集前展示演示页。如曾手动切换演示，可在「数据源」点击「查看实测」。若时间没有更新，请检查服务状态、面板名称、连接状态和屏幕是否解锁。

服务只订阅 DJI Home 的窗口事件，按应用包名、可见性、型号、连接状态和字段格式筛选，只把电源读数写入本地数据库。不会点击、截图或传输数据。启用期间每次进入可识别的面板会自动采集，约 2 秒一次，锁屏或离开面板暂停。手机与电源的通信仍由 DJI Home 负责。官方应用更改布局或限制无障碍读取时，可能无法采集。

### 开发调试用 ADB 采集（可选）

在已获授权调试的 Android 手机上安装同一开发机签名的两个 APK。使用 JDK 21、Android SDK 36 和 ADB，Windows PowerShell 命令如下。

```powershell
.\gradlew.bat :app:assemblePreview :reader:assembleDebug
adb install -r app/build/outputs/apk/preview/app-preview.apk
adb install -r reader/build/outputs/apk/debug/reader-debug.apk
```

1. 启动一次 Power Lite。首次没有记录时展示演示页。打开已绑定电源的 DJI Home，进入简体中文的「DJI Power 1000 V2」首页，选择输入或输出。
2. 运行 `.\tools\Measure-Power.ps1 -Count 10`。连接多台设备时追加 `-Serial <设备编号>`。脚本每约两秒读取一次，最多 120 次，结束后回到 Power Lite。其他平台可以直接运行 `adb shell am instrument -w -e count 10 io.github.powerlite.reader/.Meter`，随后手动打开 Power Lite。
3. 在另一个选项卡重复采样以补齐另一方向。实测首页显示每个方向最后一次观察时间，图表中选择输入或输出。「数据源」可清空本机记录或切换演示。

采样器通过 Android Instrumentation 查看当前窗口的可见文本，只接受指定应用、型号、已连接状态和预定义的电源字段。没有自动点击，不截图，不读取登录信息。离开面板或遇到无法识别的布局会停止。数据通过显式广播发往同签名的 preview/debug App。发布版不声明调试接收器。

- 采样时间是读取界面的时刻，无法证明设备原始上报时间。输入与输出页、总值与分项可能异步，不能用差额推算电池功率或逐个插座用电。USB 顺序按页面从左到右。未接入端口保留空值。
- 仅支持一个默认名称的设备。使用另一台电源前先清空数据。记录写入本机 SQLite，写入时删除早于 30 天的数据，界面最多载入最近 43,200 条。请勿将测试命令输出公开。
- 实测曲线以最后采样时刻为终点，实时页显示末尾两分钟，其他视图按 UTC+8 对齐。只积分同方向间隔不超过 5 秒的相邻样本，单次采样不产生电量。累计仅代表已载入且有覆盖的时段。退出 DJI Home 后不会后台补采。

### 演示模式

- 仪表盘显示电量、温度、输入输出和 AC 合计。USB、SDC 没有数据时显示短横线。AC 开关需要二次确认，只切换本地模拟负载。
- 长按卡片标题上下移动，或通过「管理卡片」上移、下移、隐藏和恢复。DataStore 记住选择，隐藏卡片不会关断负载。
- 「设置 → 充放电管理」提供上下限预览。熄屏、整机待机、交流待机和温度单位分别设置。
- 趋势图使用一份固定的 90 天模拟历史。实时页展示启动时最近一小时的示例，日、周、月和累计分别按 UTC+8 自然周期和记录起点计算。模拟开关不改写历史。
- 用电量按总输出功率积分，输入电量另列。按实际秒数计算梯形面积，跨周期在边界插值，跳过长时间缺测与重复样本。1 度等于 1 kWh。

后续独立云控需要设备方提供授权方式、历史或累计电量接口，以及控制回执。当前没有验证独立 AC 插座读数。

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
