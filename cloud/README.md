# 云端接入验证

此 Android 库独立于 `:app`。预览 APK 不依赖此库，现有手机用户不会看到登录入口。当前没有可调用的 DJI Power 官方服务配置，也没有实现 DJI 的网络传输适配器。

## 可重复验证

使用 JDK 21 和 Android SDK 36，在项目根目录运行以下命令。首次构建需要下载 Gradle 依赖，测试没有访问 DJI 服务。

```powershell
.\gradlew.bat :cloud:testDebugUnitTest :cloud:lintDebug :app:testDebugUnitTest :app:assemblePreview
```

- `BrowserLoginTest` 使用 Android Robolectric、合成回调和内存中的令牌响应。完整流程用例为 `browserResultToDeviceReadbackAndLogout`。没有启动真实账号登录或使用实际密钥。
- `TelemetryTest` 检查字段单位、缺失值、设备筛选、乱序和重复报告。字段假设参考[社区只读项目的初代 Power 1000 说明](https://github.com/trfr3ak/dji-power-home-assistant)。V2 仍需用经授权的样本核对结构、单位、设备标识与更新语义。
- `CloudSessionTest` 用本地设备替身验证取消、并发、超时、拒绝、错设备、状态过期、回读确认。此库不会发送未经实现的网络请求，也不会操作物理设备。

## Android 真机 HTTPS 联调

`LoopbackCheck` 使用独立测试包运行在 Android 手机上。`tools/verify_cloud.py` 在开发电脑的 127.0.0.1 上运行临时 TLS 服务，通过 ADB 反向端口转发和手机通信。测试包只连接转发到本机的地址，临时证书只用于测试连接，不修改系统信任设置。

服务代替浏览器授权页面返回测试回调。手机通过 AppAuth 完成授权码交换，服务校验 PKCE，随后手机筛选设备、读取状态、请求虚拟 AC 开关、核实回读并退出。此验证没有访问 DJI、验证浏览器 App Link 或操作物理负载。测试接口路径和数据均为本项目自定义。

准备 Python 3、OpenSSL 3、ADB 以及已授权调试的手机。若 OpenSSL 不在 PATH，可给脚本传入 `--openssl` 和可执行文件路径。

```powershell
$serial = Read-Host 'ADB serial'
.\gradlew.bat :cloud:assembleDebugAndroidTest
if ($LASTEXITCODE -ne 0) { throw 'Build failed' }
adb -s $serial install -t cloud/build/outputs/apk/androidTest/debug/cloud-debug-androidTest.apk
if ($LASTEXITCODE -ne 0) { throw 'Test APK installation failed' }
try {
    python tools/verify_cloud.py --serial $serial
    if ($LASTEXITCODE -ne 0) { throw 'Verification failed' }
} finally {
    adb -s $serial uninstall io.github.powerlite.cloud.test
}
```

每个用例单独授权，服务端检查只收到一次写入。读取次数包含写入前的一次状态查询。

| 测试服务行为 | 预期结果 | 状态读取次数 |
|---|---|---:|
| 立即执行 | CONFIRMED | 2 |
| 明确拒绝 | REFUSED | 1 |
| 受理后状态未改变 | UNKNOWN | 9 |
| 第三次回读才生效 | CONFIRMED | 4 |
| 返回其他设备的回执 | UNKNOWN | 1 |
| 接收写入后丢失应答 | UNKNOWN | 1 |

## 接入边界

[大疆上云 API 产品支持表](https://developer.dji.com/doc/cloud-api-tutorial/cn/overview/product-support.html) 中的移动电源条目依赖 DJI O4 地面站。[大疆 SDK 团队](https://github.com/dji-sdk/Mobile-SDK-Android-V5/issues/614) 表示 MSDK 不支持 Power 1000 V2。两者均未给出已绑定 DJI Home 个人账号的访问授权方式。

1. 取得提供方的中国区接入文档及测试环境。若支持原生应用 OAuth 授权码加 PKCE，可使用 [AppAuth Android](https://github.com/openid/AppAuth-Android) 实现的 `BrowserLogin`。这只是候选流程。若授权要求不同，应按提供方协议重新适配。
2. 确认注册客户端、可申请的读写范围及 HTTPS 回调。接入应用需在主清单显式声明与注册一致的 App Link 接收器并完成域名绑定。库移除了默认自定义 scheme 接收器。由前台应用保管授权对象，处理浏览器活动结果和生命周期。当前会话仅存在内存中，退出清理本地状态，未实现服务端撤销。
3. 用正式文档实现 `PowerApi`。它是本项目自己的 Kotlin 接口。设备列表和 AC 写权限应来自授权服务，不能从展示名称推断。传输层需要提供可信设备 ID、递增报告序号、设备状态时间和请求关联方式。当前只实现按需刷新，尚无长连接或后台同步。
4. 在测试环境验证读取后再开放写入。向用户展示目标设备和负载，确认后消费一次 `AcProposal`。本地暂定状态有效期 15 秒、写入与回读总超时 8 秒。仅接受请求回执匹配、同设备且更新的状态符合目标。结果未知时应主动刷新，不自动重发。正式超时和状态时间语义待文档核实。
5. 真机测试需记录账号退出、切换设备、失去权限、网络中断和过期回报的表现。只有设备在现场确认可断电且不带关键负载时才进行物理开关测试。
