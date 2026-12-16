# Olli Device Setup SDK（Android）

[English](README.md) | [Tiếng Việt](README.vi.md) | **简体中文**

在您的应用中通过**低功耗蓝牙（BLE）**或设备发出的 **Wi-Fi 热点（AP）**配置 Olli 设备：查找设备、连接设备、
让用户选择 Wi-Fi 网络，并将设备注册到服务器。

- Artifact：`ai.olli:olli-device-setup:1.4.0`
- minSdk 21，compileSdk 37（Android 17）
- Kotlin 协程 API + Java 回调 API
- 自 1.0.9 起，蓝牙认证需要较新的设备固件：使用旧固件时 `connect` 会以 `AUTH_FAILED` 失败。
- API 文档：[api.zh-CN.html](https://olli-ai.github.io/olli-device-setup-android/api.zh-CN.html)，Dokka 参考：[网站](https://olli-ai.github.io/olli-device-setup-android/)。
- 固件指南（面向设备厂商）：[olli-device-firmware-guide](https://olli-ai.github.io/olli-device-firmware-guide/zh-CN.html)。

## 1. 添加依赖

SDK 发布在公开的 Maven 仓库。

1. 在 `settings.gradle.kts` 中添加仓库：

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://olli-ai.github.io/olli-device-setup-android/maven")
            content { includeGroup("ai.olli") }
        }
    }
}
```

2. 添加依赖：

```kotlin
dependencies {
    implementation("ai.olli:olli-device-setup:1.4.0")
}
```

无需添加 ProGuard/R8 规则：规则已包含在 AAR 中。

## 2. 初始化

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OlliDeviceSetup.init(this, OlliConfig.Builder().debug(BuildConfig.DEBUG).build())
    }
}
```

请在 `Application.onCreate` 中调用 `init`：SDK 会跟踪您的 Activity，以识别 Android 系统的 Wi-Fi 对话框
（参见[保持连接设备 Wi-Fi](#保持连接设备-wi-fi移动数据其他-wi-fi-网络)）。

`OlliConfig.Builder` 选项：

| 选项 | 默认值 | 用途 |
|---|---|---|
| `debug(Boolean)` | `false` | 将 SDK 日志输出到 Logcat（tag `OlliDeviceSetup`） |
| `logListener(OlliLogListener?)` | `null` | 在应用中接收分步日志（release 版本同样可用） |
| `okHttpClient(OkHttpClient?)` | `null` | 通过您的客户端发送 WIFI 流程的请求（Chucker、OkHttp Profiler 等） |
| `deviceReconnectTimeout(Long)` | `10000` | WIFI 流程第 4 步：设备连接 Wi-Fi 时会重启其热点，等待热点恢复的时间（毫秒）；`0` = 立即报错（1.3.1 起） |

## 3. 权限

SDK 在其 manifest 中声明所需权限（会合并到您的应用中），但**不会主动申请运行时权限**。请在调用 SDK 之前
申请权限；否则调用会返回 `PERMISSION_DENIED`（message 中会列出缺少的权限）。

```kotlin
val launcher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* ... */ }
launcher.launch(OlliDeviceSetup.requiredPermissions(OlliConnectionType.BLUETOOTH))
```

| 类型 | Android 版本 | 运行时权限 |
|---|---|---|
| BLUETOOTH | 12+ | `BLUETOOTH_SCAN`、`BLUETOOTH_CONNECT` |
| BLUETOOTH | ≤ 11 | `ACCESS_FINE_LOCATION`（+ 开启定位） |
| WIFI | 全部 | `ACCESS_FINE_LOCATION`（+ 扫描时需开启定位） |
| WIFI | 13+ | + `NEARBY_WIFI_DEVICES` |
| WIFI | 17+ 且应用 `targetSdk` ≥ 37 | + `ACCESS_LOCAL_NETWORK` |

蓝牙、Wi-Fi 和定位必须由用户开启：SDK 会返回 `BLUETOOTH_DISABLED`、`WIFI_DISABLED` 或
`LOCATION_DISABLED`，方便您打开对应的设置页面。

### Android 17（API 37）– 本地网络访问

targetSdk 为 37 的应用，如果没有运行时权限 `ACCESS_LOCAL_NETWORK`（NEARBY_DEVICES 权限组），将无法访问本地
网络中的设备。WIFI 流程通过 `http://<设备网关>:8080` 与设备通信，因此：

- 如果应用 target 37+，请申请该权限（已自动包含在 `requiredPermissions(WIFI)` 中）。
- 如果应用 target 36 或更低，无需处理。
- BLUETOOTH 流程不使用本地网络。

### 明文 HTTP（cleartext）

设备的 Web 服务器使用 `http://`。SDK 使用绑定到设备网络的独立 socket，因此您**无需**修改
`network_security_config`，也无需允许明文流量。SDK 也不会更改应用的默认网络（不使用 `bindProcessToNetwork`）。

### 保持连接设备 Wi-Fi（移动数据、其他 Wi-Fi 网络）

您**无需**关闭移动数据。发往设备的请求始终通过设备网络发送，即使移动数据（或其他网络）仍是应用其余部分的
默认网络。

- **Android 10+**：SDK 通过 `WifiNetworkSpecifier` 请求设备 AP。Android 会为您的应用保持该连接，直到调用
  `disconnect()` 或第 4 步结束，并且不会因为 AP 无法上网而切换网络。
- **Android 9 及以下**：设备 AP 会成为手机的主 Wi-Fi。由于它无法上网，Android 可能询问
  *“此网络无法访问互联网，是否保持连接？”*，部分 ROM（MIUI 等）还可能自动切回已保存的 Wi-Fi。请引导用户
  选择**保持连接**。
- **Android 10+ 系统对话框**：`connect`（WIFI）会弹出 Android 对话框以连接设备 AP。用户在对话框中停留的时间
  **不计入**第 2 步的 `timeout`（SDK 绝不会取消用户仍在处理的请求；无人响应的对话框会在 3 分钟后放弃）。
  如果用户关闭对话框或关闭其错误提示，`connect` 会在几秒内返回 `CONNECT_REJECTED`（不会自动重试）。
  建议 timeout 不低于 10000 ms（Android 11+ 的默认值）：用户同意后，连接 AP 的过程仍受 timeout 限制。
- 如果在第 3 或第 4 步中手机离开设备 AP（设备关闭 AP 或重启、Wi-Fi 被关闭、Android 切换网络），该步骤会立即
  返回 `DEVICE_DISCONNECTED`，而不是等到超时。请重新调用 `connect`。

### 分步日志

要了解配置流程在哪一步中断（调试时或现场使用时），请添加日志监听器。每个步骤的每个阶段都会被记录：扫描、
BLE GATT 连接 / MTU / 认证、Wi-Fi 网络请求与网关、每个发往设备的请求（HTTP 状态码、耗时）、重试、设备上报的
状态，以及带错误码的失败信息。日志绝不包含密码、token、BLE `authPass`、`aesKey` / `aesIv` 或数据内容。

```kotlin
val config = OlliConfig.Builder()
    .logListener { entry -> myLog.add(entry.toString()) } // 主线程
    .build()
```

示例（BLUETOOTH，第 3 步失败）：

```
INFO [GET_WIFI_LIST] Start (type=BLUETOOTH, timeout=default, retryCount=1)
DEBUG [GET_WIFI_LIST] Preparing the BLE channel (MTU + authentication)
DEBUG [GET_WIFI_LIST] MTU = 517
DEBUG [GET_WIFI_LIST] Authentication request sent, waiting for the device
WARN [GET_WIFI_LIST] Authentication answer not valid (read 3/3)
ERROR [GET_WIFI_LIST] Failed after 4210 ms: error 4000: Device authentication failed
```

`debug(true)` 也会将同样的内容输出到 Logcat（tag `OlliDeviceSetup`）。日志内容为英文。

### 调试 Wi-Fi 请求（Chucker、OkHttp Profiler）

传入您自己的 `OkHttpClient`（debug 版本），让其拦截器能看到发往设备的请求：

```kotlin
val config = OlliConfig.Builder().debug(BuildConfig.DEBUG)
if (BuildConfig.DEBUG) {
    config.okHttpClient(
        OkHttpClient.Builder()
            .addInterceptor(ChuckerInterceptor(context))
            .addInterceptor(OkHttpProfilerInterceptor())
            .build()
    )
}
OlliDeviceSetup.init(context, config.build())
```

OkHttp 会遵循应用的网络安全配置，因此 debug 版本必须允许明文流量（`cleartextTrafficPermitted="true"`）；
否则请求会报错 `CLEARTEXT communication ... not permitted`。
不调用 `okHttpClient(...)` 时，SDK 使用自带的客户端，既不需要 OkHttp，也不需要允许明文流量。

### Manifest 合并冲突

如果您的应用已用不同的 flag 声明了 `BLUETOOTH_SCAN`，可通过
`tools:replace="android:usesPermissionFlags"` 保留您的声明（或用 `tools:remove` 移除该属性）。
SDK 声明的 `BLUETOOTH_SCAN` 带有 `neverForLocation`。

## 4. 四个步骤（Kotlin）

```kotlin
// 由 OLLI BuddyOS 提供的 BLE 固件参数（仅 BLUETOOTH，用于认证设备）。mtuSize（517）和 packageLength（200）可选。
val bleConfig = OlliBleConfig(
    authPass = "<from OLLI BuddyOS>",
    serviceUuid = "<from OLLI BuddyOS>",
    authUuid = "<from OLLI BuddyOS>",
    scanWifiUuid = "<from OLLI BuddyOS>",
    aesKey = "<from OLLI BuddyOS: aes_key>",  // 1.2.0 起：AES-256 密钥，32 个字符
    aesIv = "<from OLLI BuddyOS: aes_iv>",    // 1.2.0 起：AES IV，32 位十六进制
)
```

> **1.2.0**：`aesKey` 和 `aesIv` 为新增的必填参数。与其他 BLE 参数一起从
> `GET /api/organizations/{code}/device-setup`（`aes_key`、`aes_iv`）获取，必须与设备固件一致。
> 格式错误返回 `INVALID_ARGUMENT`，与固件不一致返回 `AUTH_FAILED`。

```kotlin
lifecycleScope.launch {
    // 1. 查找名称为 "<PREFIX>-<serial>" 的设备。如果用户手动输入设备名，可跳过此步。
    // PREFIX：即您在 OLLI BuddyOS 系统上注册的组织代码（organization code）。
    val devices = when (val r = OlliDeviceSetup.scanDevices(prefix = "HMT")) {
        is OlliResult.Success -> r.data            // 空列表 = 未找到（不是错误）
        is OlliResult.Failure -> return@launch showError(r)
    }

    // 2. 连接（SDK 会为第 3、4 步保持连接）。
    val connected = OlliDeviceSetup.connect(devices.first().name, retryCount = 2)
    if (connected is OlliResult.Failure) return@launch showError(connected)

    // 3. 获取设备能看到的 Wi-Fi 网络。BLE 需要 OLLI BuddyOS 提供的固件参数。
    val wifi = when (val r = OlliDeviceSetup.getWifiList(bleConfig = bleConfig, retryCount = 2)) {
        is OlliResult.Success -> r.data           // 显示列表，让用户选择网络
        is OlliResult.Failure -> return@launch showError(r)
    }

    // 4. 发送 Wi-Fi 凭据和服务器信息。成功后 SDK 会自动断开连接。
    // 可选（null = 不发送给设备）：mqttUrl、mqttToken、refreshToken、serialNumber、applicationId、
    // expiresAt、voiceUrl、userProfileId。
    // streamUrl 也是可选的：null = 不发送。
    val input = OlliSetupInput(
        mqttUrl = mqttUrl, ssid = wifi.first().ssid, password = wifiPassword,
        accessToken = accessToken, refreshToken = refreshToken, expiresAt = expiresAt,
        streamUrl = streamUrl, voiceUrl = voiceUrl, serialNumber = serialNumber, applicationId = applicationId,
        userProfileId = userProfileId,
        timezone = "Asia/Ho_Chi_Minh", language = "vi-VN", mqttToken = mqttToken,
        environment = "production", dateTime = "2026.12.08-10:30:00",
    )
    when (val r = OlliDeviceSetup.setupDevice(input, connectWifiUuid = CONNECT_WIFI_UUID)) {
        is OlliResult.Success -> showDone(r.data.deviceId, r.data.serialNumber)
        is OlliResult.Failure -> showError(r)   // 连接仍保持：可以再次调用 setupDevice
    }
}

// 用户离开配置页面时：
override fun onDestroy() {
    OlliDeviceSetup.disconnect()
    super.onDestroy()
}
```

对于 **WIFI** 流程，请在每一步传入 `type = OlliConnectionType.WIFI`（如果设备 AP 密码不是默认的
`"password"`，还需向 `connect` 传入 `password`）；不需要 `bleConfig` / `connectWifiUuid`。

`changeWifi(...)` 用于将已注册的设备切换到其他 Wi-Fi 网络（参数与 `setupDevice` 相同，设备连上网络即视为成功）。

规则：

- 同一时间只能执行一个操作：在运行期间再次调用会返回 `BUSY`。
- `timeout`（毫秒）作用于每次尝试；`retryCount` = 失败后的额外重试次数（默认 0）。
  对于 `scanDevices`，未找到任何设备的扫描也会重试。
- 取消您的协程会取消该操作并释放资源。
- `disconnect()` 会取消正在运行的操作（返回 `CANCELLED`）并关闭连接。
- `isConnected()` 表示应用是否仍连接着设备（BLE 连接仍在，或手机仍连接设备 AP）；`connectedDeviceName()`
  返回设备名称。可在第 3、4 步之前检查，设备断开时引导用户回到第 2 步。`setupDevice` 成功后为 `false`（SDK 会自动断开）。
- 连接 / 断开事件：见[连接监听器](#连接监听器)。

默认超时（毫秒）：

| 步骤 | BLUETOOTH | WIFI |
|---|---|---|
| 1. `scanDevices` | 5000 | 15000 |
| 2. `connect` | 10000 | 10000（Android 11+），50000（Android 10 及以下） |
| 3. `getWifiList` | 10000 | 10000 |
| 4. `setupDevice` / `changeWifi` | 60000 | 60000 |

### 设备收到的内容（第 4 步）

`setupDevice` / `changeWifi` 会把以下 `OlliSetupInput` 值发送给设备（通过 BLE 或设备 Wi-Fi，由 SDK 加密）。
可选值为 `null` 时不会发送，因此旧固件仍可正常工作。

| 值 | 类型 | 必填 | 设备用途 |
|---|---|---|---|
| `ssid`、`password` | `String` | 是 | 连接该 Wi-Fi 网络（无密码网络为 `""`）。 |
| `mqttUrl` | `String?` | 否（1.2.1 起；之前为必填） | 设备连接的 MQTT 服务器。 |
| `accessToken` | `String` | 是 | 以该用户身份向服务器注册设备。 |
| `refreshToken` | `String?` | 否（1.0.6 起） | `accessToken` 过期时获取新的 access token。 |
| `expiresAt` | `String?` | 否（1.0.8 起） | `accessToken` 的过期时间。 |
| `streamUrl` | `String?` | 否（1.0.8 起） | stream 服务器 URL；为 `null` 时不发送（1.0.8–1.1.0 会发送 `mqttUrl`）。 |
| `voiceUrl` | `String?` | 否（1.0.8 起） | voice 服务器 URL。 |
| `serialNumber` | `String?` | 否（1.0.8 起） | 设备序列号。 |
| `applicationId` | `String?` | 否（1.0.8 起） | 应用 ID。 |
| `userProfileId` | `String?` | 否（1.2.1 起） | 用户档案 ID（以 `userprofile_id` 发送）。 |
| `mqttToken` | `String?` | 否（1.2.1 起；之前为必填） | 向 MQTT 服务器认证。 |
| `environment` | `String` | 是 | 服务器环境名称。 |
| `timezone`、`language` | `String` | 是 | 设备设置，例如 `Asia/Ho_Chi_Minh`、`vi-VN`。 |
| `dateTime` | `String` | 是 | 设置设备时钟，格式 `yyyy.MM.dd-HH:mm:ss`。 |

### 连接监听器

`OlliConnectionListener` 在与设备建立连接和连接断开时通知应用，使应用能立即引导用户回到第 2 步
（例如用户正在选择 Wi-Fi 网络时），而不是等到第 4 步才失败。

| 回调 | 何时调用 |
|---|---|
| `onConnected(deviceName, type)` | `connect` 成功。 |
| `onConnectionLost(deviceName, type, reason)` | 在**配置完成之前**，设备或网络导致连接断开：设备超出范围、重启或关机，手机关闭蓝牙 / Wi-Fi，手机离开设备 AP。包括两个步骤之间、没有操作运行时。 |

应用主动断开连接（`disconnect()`、新的 `connect`）或 `setupDevice` / `changeWifi` 成功后 SDK
自动关闭连接时，**不会**回调 `onConnectionLost`。每个连接最多回调一次。

- 两个方法都有空的默认实现：只需重写需要的方法（Kotlin 和 Java 均可）。
- 在主线程回调。
- 回调 `onConnectionLost` 时 SDK 已关闭连接：`isConnected()` 为 `false`，请重新调用 `connect`。
  `reason` 是用于日志的英文说明，不要直接展示给用户。
- 如果有步骤正在运行，该步骤也会以 `DEVICE_DISCONNECTED` 失败。两者顺序不固定：断开只需处理一次。
- 第 4 步中设备可能因切换到新的 Wi-Fi 网络而断开连接：在告诉用户配置失败之前，请先在服务器上检查设备是否已注册。
- `disconnect()` 会移除**所有**监听器：每次 `connect` 之前都要添加监听器（重复添加同一个监听器不会生效）。
  页面销毁时用 `removeConnectionListener` 移除。

```kotlin
class SetupActivity : AppCompatActivity() {
    private var lostShown = false // the loss of the current connection was already shown

    private val connectionListener = object : OlliConnectionListener {
        override fun onConnected(deviceName: String, type: OlliConnectionType) {
            Log.d(TAG, "Connected to $deviceName ($type)")
        }

        override fun onConnectionLost(deviceName: String, type: OlliConnectionType, reason: String) {
            Log.w(TAG, "Connection to $deviceName lost: $reason")
            showConnectionLost()
        }
    }

    private fun connect(name: String) = lifecycleScope.launch {
        OlliDeviceSetup.addConnectionListener(connectionListener) // before EVERY connect()
        lostShown = false
        when (val r = OlliDeviceSetup.connect(name)) {
            is OlliResult.Success -> loadWifiList()
            is OlliResult.Failure -> showError(r)
        }
    }

    // Steps 3 and 4: a failure with DEVICE_DISCONNECTED is the same loss.
    private fun onStepFailed(r: OlliResult.Failure) {
        if (r.errorCode == OlliErrorCode.DEVICE_DISCONNECTED) showConnectionLost() else showError(r)
    }

    private fun showConnectionLost() {
        if (lostShown) return // reported by the listener AND by the running step
        lostShown = true
        // tell the user, then go back to step 2 (the Wifi list of this connection is no longer valid)
    }

    override fun onDestroy() {
        OlliDeviceSetup.removeConnectionListener(connectionListener)
        if (isFinishing) OlliDeviceSetup.disconnect() // also removes all listeners
        super.onDestroy()
    }
}
```

Java：

```java
private final OlliConnectionListener connectionListener = new OlliConnectionListener() {
    @Override
    public void onConnectionLost(String deviceName, OlliConnectionType type, String reason) {
        showConnectionLost();
    }
};

OlliDeviceSetup.addConnectionListener(connectionListener);    // before each connect
OlliDeviceSetup.removeConnectionListener(connectionListener); // when the screen goes away
```

[示例应用](#6-示例应用)会显示连接断开对话框并引导用户回到第 2 步。

### Java

```java
OlliCancellable task = OlliDeviceSetup.scanDevices("HMT", OlliConnectionType.BLUETOOTH, null,
    new OlliCallback<List<OlliDevice>>() {
        @Override public void onSuccess(List<OlliDevice> devices) { /* 主线程 */ }
        @Override public void onFailure(int errorCode, @NonNull String message) { /* 主线程 */ }
    });
// task.cancel();  // 调用 cancel() 后不会再回调
```

重写 `onFailure(int errorCode, String message, Integer deviceCode)` 可获取固件原始错误码。

## 5. 错误码

`OlliResult.Failure(errorCode, message, deviceCode, step)` — `errorCode` 为 `OlliErrorCode` 中的值；
当错误由设备上报时，`deviceCode` 为固件原始错误码；`step` 为失败的步骤。`message`（英文，用于日志和问题反馈）
说明错误发生的位置和原因：步骤、错误名称、详情（固件错误码、尝试次数）、根本原因、最后阶段和耗时：

```
[GET_WIFI_LIST] AUTH_FAILED (4000): Device authentication failed: the device answer does not match OlliBleConfig.authPass (read 3/3) | last stage: Authentication answer not valid (read 3/3) | after 4210 ms
[SETUP_DEVICE] DEVICE_WIFI_CONNECT_FAILED (5002): The device could not connect to the Wifi network: Wrong Wifi password (device code 10002) | last stage: Device reported error code 10002 | after 8120 ms
[GET_WIFI_LIST] WIFI_LIST_FAILED (4002): Could not get the Wifi list from the device: Connection refused (failed 2 attempts) | last stage: Wifi list request: IOException Connection refused after 3 ms | after 2105 ms
```

| 代码 | 名称 | 含义 |
|---|---|---|
| 1000 | `NOT_INITIALIZED` | 未调用 `init()` |
| 1001 | `BUSY` | 已有其他操作在运行 |
| 1002 | `INVALID_ARGUMENT` | 参数缺失或无效（例如 BLUETOOTH 未提供 `bleConfig`） |
| 1003 | `NOT_CONNECTED` | 未连接就调用第 3/4 步（请先调用 `connect`） |
| 1004 | `CANCELLED` | 被 `disconnect()` 取消 |
| 1100 | `PERMISSION_DENIED` | 缺少运行时权限（message 中列出） |
| 1101 | `BLUETOOTH_DISABLED` | 蓝牙已关闭 |
| 1102 | `WIFI_DISABLED` | Wi-Fi 已关闭 |
| 1103 | `LOCATION_DISABLED` | 定位已关闭 |
| 1104 | `BLUETOOTH_NOT_SUPPORTED` | 手机不支持 BLE |
| 2000 | `SCAN_FAILED` | 第 1 步失败 |
| 2001 | `SCAN_TIMEOUT` | 第 1 步超时（扫描 API 报错） |
| 2002 | `SCAN_THROTTLED` | WIFI 第 1 步：Android 拒绝了 Wi-Fi 扫描（应用限制：每 2 分钟 4 次），且旧的扫描结果中没有设备。设备可能仍在：直接用设备名调用 `connect`，或约 2 分钟后再扫描（1.4.0 起） |
| 3000 | `CONNECT_FAILED` | 第 2 步失败 |
| 3001 | `CONNECT_TIMEOUT` | 第 2 步超时 |
| 3002 | `DEVICE_NOT_FOUND` | 找不到该名称的设备 |
| 3003 | `GATEWAY_NOT_FOUND` | 已连接设备 AP，但获取不到网关地址 |
| 3004 | `DEVICE_DISCONNECTED` | 第 3/4 步完成前连接中断（BLE 连接断开，或手机离开设备 AP）。SDK 会关闭连接：请重新调用 `connect` |
| 3005 | `CONNECT_REJECTED` | WIFI，Android 10+：用户拒绝/关闭了系统 Wi-Fi 对话框，或关闭了其“无法连接”错误提示。不会自动重试 |
| 4000 | `AUTH_FAILED` | BLE 认证失败（`authPass`、`aesKey` 或 `aesIv` 错误） |
| 4001 | `MTU_FAILED` | MTU 请求失败 |
| 4002 | `WIFI_LIST_FAILED` | 第 3 步失败 |
| 4003 | `WIFI_LIST_TIMEOUT` | 第 3 步超时 |
| 5000 | `SETUP_FAILED` | 第 4 步失败 |
| 5001 | `SETUP_TIMEOUT` | 第 4 步超时 |
| 5002 | `DEVICE_WIFI_CONNECT_FAILED` | 设备无法连接 Wi-Fi（密码错误、找不到 SSID、无法上网） |
| 5003 | `DEVICE_SERVER_REGISTER_FAILED` | 设备无法在服务器注册 |
| 9000 | `UNKNOWN` | 未知错误 |

`deviceCode` 中的固件错误码，常量定义在 `OlliDeviceErrorCode` 中（`OlliDeviceErrorCode.message(code)` 返回英文说明）：

| 代码 | `OlliDeviceErrorCode` | 含义 | `errorCode` |
|---|---|---|---|
| 10001 | `WIFI_MISSED_SSID` | 缺少 Wi-Fi SSID | `DEVICE_WIFI_CONNECT_FAILED` |
| 10002 | `WIFI_WRONG_PASSWORD` | Wi-Fi 密码错误 | `DEVICE_WIFI_CONNECT_FAILED` |
| 10003 | `SERVER_MISSED_ACCESS_TOKEN` | 缺少 access token | `DEVICE_SERVER_REGISTER_FAILED` |
| 10004 | `WIFI_NOT_FOUND` | 找不到 Wi-Fi 网络（SSID） | `DEVICE_WIFI_CONNECT_FAILED` |
| 10005 | `SERVER_REGISTER_DEVICE_FAILED` | 服务器拒绝注册 | `DEVICE_SERVER_REGISTER_FAILED` |
| 10006 | `WIFI_CONNECT_INTERNET_FAILED` | Wi-Fi 无法上网 | `DEVICE_WIFI_CONNECT_FAILED` |
| 10007 | `ERROR_DEFAULT` | 设备通用错误 | `SETUP_FAILED` |
| 10008 | `SERVER_UNREACHABLE` | 设备无法连接服务器 | `DEVICE_SERVER_REGISTER_FAILED` |
| 10009 | `SERVER_REGISTER_DEVICE_TIMEOUT` | 服务器注册超时 | `DEVICE_SERVER_REGISTER_FAILED` |

## 6. 示例应用

[`sample/`](https://github.com/olli-ai/olli-device-setup-android/tree/main/sample) 是一个通过 Maven 引入 SDK 来配置设备的应用，使用 OLLI BuddyOS 平台账号：

1. **登录**：邮箱 + 密码，或 Google。
2. **Organization code**：同时也是设备名称前缀。应用获取该组织的蓝牙认证参数（`auth_pass`、各 UUID、`aes_key`、`aes_iv`），
   显示在第 2 步，并可通过 “Copy all” 复制。
3. **Device onboarding**：Application ID、End User ID、Device ID 和 Persona Code（可选）。应用获取设备的
   token 和 MQTT 参数，并自动填入第 4 步。
4. **4 个步骤**：选择蓝牙或 Wi-Fi（AP），为每个步骤设置超时和重试次数。第 4 步由 onboarding 自动填写：
   MQTT URL / token / environment、access token 和 refresh token、expires at、voice URL、serial number
   和 application ID。Timezone、language 和 date-time 可选（留空 = 手机时区、`en-us`、当前时间）。
   每个输入框都有 Copy 和 Clear 按钮。

每个页面只需完成一次：之后再打开应用将直接进入 4 个步骤，直到 “Log out”。

- **设备 token**：在 `expires_at` 前一分钟，应用会自动刷新设备 token 并更新第 4 步。若 refresh token
  被拒绝，应用会要求重新 onboard 设备。
- **日志**：记录每一步及发送的值（敏感值会被缩短，例如 `eyJh…X9kQ (412 chars)`）。在 Wi-Fi（AP）模式下，
  也会记录与设备的每个 HTTP 请求（release 版本同样记录）。“Share” 可将日志以 `.txt` 文件分享（邮件、
  聊天、Drive…）。Debug 版本：可通过 Chucker（“HTTP inspector”）查看请求。
- **本地组织**（见下方 `sample.localOrg.*`）：对该组织代码，BLE 参数取自 `local.properties` 而不调用
  平台 API，第 4 步只发送必填值（stream URL = MQTT URL；若设置了 `sample.localOrg.mqttToken`，则使用它
  作为 MQTT token）。

### 构建

1. 可选配置，写在 `sample/local.properties` 中：

```properties
sdk.dir=/path/to/Android/sdk
# 平台 API，默认 https://staging.api.platform.buddyos.ai
sample.api.baseUrl=<平台 API 地址>
# “Continue with Google”：平台 Google Cloud 项目的 OAuth Web client ID
sample.google.webClientId=<web client id>.apps.googleusercontent.com
# 可选：对此组织代码使用以下 BLE 值，而不调用平台 API（8 项均需填写）
sample.localOrg.code=<organization code>
sample.localOrg.authPass=<auth pass>
sample.localOrg.serviceUuid=<service UUID>
sample.localOrg.authUuid=<auth UUID>
sample.localOrg.scanWifiUuid=<scan Wifi UUID>
sample.localOrg.connectWifiUuid=<connect Wifi UUID>
sample.localOrg.aesKey=<aes_key>
sample.localOrg.aesIv=<aes_iv>
# 可选：第 4 步为该组织发送的 MQTT token
sample.localOrg.mqttToken=<MQTT token>
```

   Google 登录还需要在同一个 Google Cloud 项目中，为包名 `ai.olli.devicesetup.sample` 和您签名密钥的
   SHA-1 创建 Android OAuth client。

2. 编译并安装：

```bash
cd sample && ./gradlew :app:installDebug
```

## 7. 设备固件

开发设备固件？[固件指南](https://olli-ai.github.io/olli-device-firmware-guide/zh-CN.html)说明了固件为配合本 SDK 需要实现的内容，包括两种方式（蓝牙，优先；
以及 Wi-Fi 热点），每种 4 个步骤：设备名称、GATT 服务和特征、AES 认证（附测试向量）、Wi-Fi 列表、设备收到的
配置数据、设备的应答、设备错误码和超时时间。另有 [English](https://olli-ai.github.io/olli-device-firmware-guide/) 和 [Tiếng Việt](https://olli-ai.github.io/olli-device-firmware-guide/vi.html) 版本。

## 许可

专有软件。参见 [LICENSE](https://github.com/olli-ai/olli-device-setup-android/blob/main/LICENSE)。禁止对 SDK 进行逆向工程、反编译或再分发。
