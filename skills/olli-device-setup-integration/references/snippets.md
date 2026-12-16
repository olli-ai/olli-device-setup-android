# Đoạn code mẫu (Kotlin)

Chép rồi sửa theo kiến trúc dự án (đặt vào presenter/viewmodel/use case, DI, strings.xml…). Đối chiếu lại với README
của SDK: tên tham số có thể đổi theo phiên bản.

## Gradle

```kotlin
// settings.gradle.kts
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

```groovy
// settings.gradle / build.gradle gốc (Groovy)
maven {
    url "https://olli-ai.github.io/olli-device-setup-android/maven"
    content { includeGroup "ai.olli" }
}
```

```toml
# gradle/libs.versions.toml
[versions]
olliDeviceSetup = "1.4.0"
[libraries]
olli-device-setup = { module = "ai.olli:olli-device-setup", version.ref = "olliDeviceSetup" }
```

Giá trị test cố định (không commit) từ `local.properties` → `BuildConfig`: xem `sample/app/build.gradle.kts`
(`localString(...)` + `buildConfigField`).

## Application

```kotlin
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        OlliDeviceSetup.init(
            this,
            OlliConfig.Builder()
                .debug(BuildConfig.DEBUG)
                .logListener { entry -> Timber.tag("OlliSetup").i(entry.toString()) } // main thread, không chứa bí mật
                .build(),
        )
    }
}
```

## Model API BuddyOS

```kotlin
/** data của GET {baseUrl}/api/organizations/{code}/device-setup (Bearer token của user). code = tiền tố thiết bị. */
data class DeviceSetupConfig(
    @SerializedName("auth_pass") val authPass: String?,
    @SerializedName("service_uuid") val serviceUuid: String?,
    @SerializedName("auth_uuid") val authUuid: String?,
    @SerializedName("scan_wifi_uuid") val scanWifiUuid: String?,
    @SerializedName("connect_wifi_uuid") val connectWifiUuid: String?,
    @SerializedName("aes_key") val aesKey: String?,
    @SerializedName("aes_iv") val aesIv: String?,
) {
    val isComplete get() = listOf(authPass, serviceUuid, authUuid, scanWifiUuid, connectWifiUuid, aesKey, aesIv)
        .none { it.isNullOrBlank() }

    fun toBleConfig() = OlliBleConfig(
        authPass = authPass!!, serviceUuid = serviceUuid!!, authUuid = authUuid!!,
        scanWifiUuid = scanWifiUuid!!, aesKey = aesKey!!, aesIv = aesIv!!,
    )
}
```

Bước 4 lấy từ `POST {baseUrl}/api/organizations/{orgCode}/applications/{applicationId}/device-onboarding`
(`end_user_id`, `device_id`, `persona_code`?) → `access_token`, `refresh_token`, `expires_at`, `device_serial_number`,
`application_id`, `voice_url`, `mqtt { url, token, environment }`. Model và cách làm mới token
(`POST v1/device-tokens/refresh`): `sample/.../onboarding/`.

```kotlin
fun OnboardingData.toSetupInput(ssid: String, wifiPassword: String) = OlliSetupInput(
    ssid = ssid, password = wifiPassword,                     // "" cho Wifi mở
    mqttUrl = mqtt!!.url!!, mqttToken = mqtt.token!!, environment = mqtt.environment!!,
    accessToken = accessToken!!, refreshToken = refreshToken, expiresAt = expiresAt,
    streamUrl = null /* hoặc URL stream nếu dự án có */, voiceUrl = voiceUrl,
    serialNumber = deviceSerialNumber, applicationId = applicationId,
    timezone = TimeZone.getDefault().id, language = "vi-VN",
    dateTime = SimpleDateFormat("yyyy.MM.dd-HH:mm:ss", Locale.US).format(Date()),
)
```

## Quyền và Settings

```kotlin
private var afterPermission: (() -> Unit)? = null
private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
    if (r.values.all { it }) afterPermission?.invoke() else showPermissionRationale()
    afterPermission = null
}

fun withPermissions(type: OlliConnectionType, action: () -> Unit) {
    val needed = OlliDeviceSetup.requiredPermissions(type)
    if (needed.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) action()
    else { afterPermission = action; permissionLauncher.launch(needed) }
}

fun settingsIntentFor(code: Int): Intent? = when (code) {
    OlliErrorCode.BLUETOOTH_DISABLED -> Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE) // cần BLUETOOTH_CONNECT trên 12+
    OlliErrorCode.WIFI_DISABLED -> Intent(Settings.Panel.ACTION_WIFI)                  // API 29+, dưới thì Settings.ACTION_WIFI_SETTINGS
    OlliErrorCode.LOCATION_DISABLED -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
    else -> null
}
```

Với Conductor/Fragment không có `registerForActivityResult` sẵn: dùng cơ chế xin quyền dự án đang dùng, miễn danh
sách quyền là `OlliDeviceSetup.requiredPermissions(type)`.

## Luồng 4 bước (presenter / viewmodel)

```kotlin
class DeviceSetupFlow(private val type: OlliConnectionType, private val prefix: String) {
    private var lostHandled = false
    var onLost: (() -> Unit)? = null

    private val listener = object : OlliConnectionListener {
        override fun onConnectionLost(deviceName: String, type: OlliConnectionType, reason: String) = handleLost()
    }

    suspend fun scan() = OlliDeviceSetup.scanDevices(prefix = prefix, type = type, retryCount = 1)

    suspend fun connect(name: String): OlliResult<*> {
        OlliDeviceSetup.addConnectionListener(listener) // trước MỖI connect
        lostHandled = false
        return OlliDeviceSetup.connect(name, type = type, retryCount = 2)
    }

    suspend fun wifiList(ble: OlliBleConfig?) =
        OlliDeviceSetup.getWifiList(type = type, bleConfig = ble.takeIf { type == OlliConnectionType.BLUETOOTH }, retryCount = 2)

    suspend fun setup(input: OlliSetupInput, connectWifiUuid: String?) =
        OlliDeviceSetup.setupDevice(input, type = type,
            connectWifiUuid = connectWifiUuid.takeIf { type == OlliConnectionType.BLUETOOTH })

    /** Gọi khi một bước trả Failure: DEVICE_DISCONNECTED = cùng sự kiện với onConnectionLost. */
    fun isLost(f: OlliResult.Failure) = (f.errorCode == OlliErrorCode.DEVICE_DISCONNECTED).also { if (it) handleLost() }

    private fun handleLost() { if (!lostHandled) { lostHandled = true; onLost?.invoke() } } // về bước 2

    fun release(finishing: Boolean) {
        OlliDeviceSetup.removeConnectionListener(listener)
        if (finishing) OlliDeviceSetup.disconnect()
    }
}
```

Kiểm tra tên tham số với `api/olli-device-setup.api` (vd. `scanDevices(prefix, type, timeout, retryCount)`).

## Thông báo lỗi

```kotlin
@StringRes fun OlliResult.Failure.userMessage(): Int = when (errorCode) {
    OlliErrorCode.PERMISSION_DENIED -> R.string.setup_err_permission
    OlliErrorCode.BLUETOOTH_DISABLED -> R.string.setup_err_bluetooth_off
    OlliErrorCode.WIFI_DISABLED -> R.string.setup_err_wifi_off
    OlliErrorCode.LOCATION_DISABLED -> R.string.setup_err_location_off
    OlliErrorCode.BLUETOOTH_NOT_SUPPORTED -> R.string.setup_err_no_ble
    OlliErrorCode.DEVICE_NOT_FOUND -> R.string.setup_err_device_not_found
    // WIFI bước 1: nên gọi thẳng connect(name) thay vì hiện lỗi (xem SKILL.md)
    OlliErrorCode.SCAN_THROTTLED -> R.string.setup_err_scan_limit
    OlliErrorCode.CONNECT_REJECTED -> R.string.setup_err_wifi_dialog_closed
    OlliErrorCode.DEVICE_DISCONNECTED -> R.string.setup_err_device_lost
    OlliErrorCode.AUTH_FAILED -> R.string.setup_err_auth // sai auth_pass/aes_key/aes_iv hoặc firmware cũ
    OlliErrorCode.CONNECT_TIMEOUT, OlliErrorCode.WIFI_LIST_TIMEOUT, OlliErrorCode.SETUP_TIMEOUT -> R.string.setup_err_timeout
    OlliErrorCode.DEVICE_WIFI_CONNECT_FAILED -> when (deviceCode) {
        OlliDeviceErrorCode.WIFI_WRONG_PASSWORD -> R.string.setup_err_wifi_password
        OlliDeviceErrorCode.WIFI_NOT_FOUND -> R.string.setup_err_wifi_not_found
        OlliDeviceErrorCode.WIFI_CONNECT_INTERNET_FAILED -> R.string.setup_err_wifi_no_internet
        else -> R.string.setup_err_wifi_generic
    }
    OlliErrorCode.DEVICE_SERVER_REGISTER_FAILED -> R.string.setup_err_server_register
    OlliErrorCode.CANCELLED -> R.string.setup_err_cancelled
    else -> R.string.setup_err_generic
}
// Luôn ghi f.message (tiếng Anh, có step/stage/thời gian) vào log để điều tra.
```
