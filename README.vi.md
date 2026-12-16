# Olli Device Setup SDK cho Android

[English](README.md) | **Tiếng Việt** | [简体中文](README.zh-CN.md)

Cài đặt thiết bị Olli từ ứng dụng của bạn qua **Bluetooth Low Energy** hoặc **Wifi do thiết bị phát ra
(access point)**: tìm thiết bị, kết nối, cho người dùng chọn mạng Wifi và đăng ký thiết bị với server.

- Artifact: `ai.olli:olli-device-setup:1.4.0`
- minSdk 21, compileSdk 37 (Android 17), Kotlin 1.9.20+ (or Java)
- API Kotlin coroutines + API callback cho Java
- Từ bản 1.0.9, xác thực Bluetooth cần firmware thiết bị mới: với firmware cũ, `connect` thất bại với
  `AUTH_FAILED`.
- Tài liệu API: [api.vi.html](https://olli-ai.github.io/olli-device-setup-android/api.vi.html), Tham chiếu Dokka: [website](https://olli-ai.github.io/olli-device-setup-android/).
- Hướng dẫn firmware (cho bên làm thiết bị): [olli-device-firmware-guide](https://olli-ai.github.io/olli-device-firmware-guide/vi.html).

## 1. Thêm dependency

SDK được phát hành trên Maven repository public.

1. Thêm repository trong `settings.gradle.kts`:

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

2. Thêm dependency:

```kotlin
dependencies {
    implementation("ai.olli:olli-device-setup:1.4.0")
}
```

Không cần thêm rule ProGuard/R8: các rule đã nằm sẵn trong AAR.

## 2. Khởi tạo

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OlliDeviceSetup.init(this, OlliConfig.Builder().debug(BuildConfig.DEBUG).build())
    }
}
```

Gọi `init` trong `Application.onCreate`: SDK theo dõi các activity của bạn để nhận biết hộp thoại Wifi
của hệ thống Android (xem [Giữ kết nối với Wifi của thiết bị](#giữ-kết-nối-với-wifi-của-thiết-bị-mobile-data-mạng-wifi-khác)).

Các tuỳ chọn của `OlliConfig.Builder`:

| Tuỳ chọn | Mặc định | Mục đích |
|---|---|---|
| `debug(Boolean)` | `false` | In log của SDK ra Logcat (tag `OlliDeviceSetup`) |
| `logListener(OlliLogListener?)` | `null` | Nhận log từng bước trong app (cả bản release) |
| `okHttpClient(OkHttpClient?)` | `null` | Gửi request của luồng WIFI qua client của bạn (Chucker, OkHttp Profiler...) |
| `deviceReconnectTimeout(Long)` | `10000` | Bước 4 luồng WIFI: thời gian chờ (ms) access point của thiết bị bật lại khi thiết bị khởi động lại nó lúc vào Wifi; `0` = báo lỗi ngay (từ 1.3.1) |

## 3. Quyền (permission)

SDK khai báo các quyền trong manifest của nó (được gộp vào app của bạn) nhưng **không tự xin quyền
runtime**. Hãy xin quyền trước khi gọi SDK; nếu không, các hàm trả về `PERMISSION_DENIED` (message liệt
kê các quyền còn thiếu).

```kotlin
val launcher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* ... */ }
launcher.launch(OlliDeviceSetup.requiredPermissions(OlliConnectionType.BLUETOOTH))
```

| Loại | Phiên bản Android | Quyền runtime |
|---|---|---|
| BLUETOOTH | 12+ | `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` |
| BLUETOOTH | ≤ 11 | `ACCESS_FINE_LOCATION` (+ bật Vị trí) |
| WIFI | tất cả | `ACCESS_FINE_LOCATION` (+ bật Vị trí để quét) |
| WIFI | 13+ | + `NEARBY_WIFI_DEVICES` |
| WIFI | 17+ và `targetSdk` của app ≥ 37 | + `ACCESS_LOCAL_NETWORK` |

Bluetooth, Wifi và Vị trí phải do người dùng bật: SDK trả về `BLUETOOTH_DISABLED`, `WIFI_DISABLED` hoặc
`LOCATION_DISABLED` để bạn mở đúng màn hình cài đặt.

### Android 17 (API 37) – truy cập mạng cục bộ

App có targetSdk 37 không thể kết nối tới thiết bị trong mạng cục bộ nếu thiếu quyền runtime
`ACCESS_LOCAL_NETWORK` (nhóm NEARBY_DEVICES). Luồng WIFI giao tiếp với thiết bị tại
`http://<gateway của thiết bị>:8080`, vì vậy:

- Nếu app target 37+, hãy xin quyền này (đã có sẵn trong `requiredPermissions(WIFI)`).
- Nếu app target 36 trở xuống, không cần làm gì.
- Luồng BLUETOOTH không dùng mạng cục bộ.

### HTTP không mã hoá (cleartext)

Web server của thiết bị dùng `http://`. SDK dùng socket riêng gắn vào mạng của thiết bị, nên bạn
**không cần** sửa `network_security_config` hay cho phép cleartext. SDK cũng không đổi mạng mặc định
của app (không dùng `bindProcessToNetwork`).

### Giữ kết nối với Wifi của thiết bị (mobile data, mạng Wifi khác)

Bạn **không** cần tắt mobile data. Request tới thiết bị luôn đi qua mạng của thiết bị, kể cả khi mobile
data (hoặc mạng khác) vẫn là mạng mặc định cho phần còn lại của app.

- **Android 10+**: SDK xin mạng của thiết bị bằng `WifiNetworkSpecifier`. Android giữ kết nối này cho
  app tới khi gọi `disconnect()` / kết thúc bước 4 và không tự chuyển mạng dù AP không có internet.
- **Android 9 trở xuống**: AP của thiết bị trở thành Wifi chính của điện thoại. Vì không có internet,
  Android có thể hỏi *"Mạng này không có Internet. Vẫn giữ kết nối?"* và một số ROM (MIUI, ...) có thể
  tự chuyển về Wifi đã lưu. Hãy hướng dẫn người dùng chọn **Giữ kết nối**.
- **Hộp thoại hệ thống trên Android 10+**: `connect` (WIFI) hiện hộp thoại của Android để kết nối vào AP
  của thiết bị. Thời gian người dùng ở trong hộp thoại **không** tính vào `timeout` của bước 2 (SDK không
  bao giờ huỷ yêu cầu khi người dùng còn đang trả lời; hộp thoại không được trả lời sẽ bị bỏ sau 3 phút).
  Nếu người dùng đóng hộp thoại hoặc đóng thông báo lỗi của nó, `connect` báo lỗi `CONNECT_REJECTED`
  trong vài giây (không tự thử lại). Nên để timeout từ 10000 ms (mặc định trên Android 11+) trở lên:
  timeout vẫn dùng cho việc kết nối vào AP sau khi người dùng đồng ý.
- Nếu điện thoại rời AP của thiết bị trong bước 3 hoặc 4 (thiết bị tắt AP hoặc khởi động lại, tắt
  Wifi, Android đổi mạng), bước đó báo lỗi `DEVICE_DISCONNECTED` ngay thay vì chờ hết timeout. Hãy gọi
  lại `connect`.

### Log từng bước

Để biết quá trình cài đặt dừng ở đâu (khi debug hoặc ngoài thực tế), hãy thêm log listener. Mọi giai
đoạn của mọi bước đều được ghi lại: quét, kết nối BLE GATT / MTU / xác thực, xin mạng Wifi và gateway,
từng request tới thiết bị (mã HTTP, thời gian), các lần thử lại, trạng thái thiết bị báo về, và lỗi kèm
mã lỗi. Log không bao giờ chứa mật khẩu, token, `authPass`, `aesKey` / `aesIv` của BLE hay nội dung dữ liệu gửi đi.

```kotlin
val config = OlliConfig.Builder()
    .logListener { entry -> myLog.add(entry.toString()) } // main thread
    .build()
```

Ví dụ (BLUETOOTH, bước 3 lỗi):

```
INFO [GET_WIFI_LIST] Start (type=BLUETOOTH, timeout=default, retryCount=1)
DEBUG [GET_WIFI_LIST] Preparing the BLE channel (MTU + authentication)
DEBUG [GET_WIFI_LIST] MTU = 517
DEBUG [GET_WIFI_LIST] Authentication request sent, waiting for the device
WARN [GET_WIFI_LIST] Authentication answer not valid (read 3/3)
ERROR [GET_WIFI_LIST] Failed after 4210 ms: error 4000: Device authentication failed
```

`debug(true)` cũng in các dòng này ra Logcat (tag `OlliDeviceSetup`). Nội dung log bằng tiếng Anh.

### Debug request Wifi (Chucker, OkHttp Profiler)

Truyền `OkHttpClient` của bạn (bản debug) để các interceptor thấy được request gửi tới thiết bị:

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

OkHttp tuân theo network security config của app, nên bản debug phải cho phép cleartext
(`cleartextTrafficPermitted="true"`); nếu không, request báo lỗi `CLEARTEXT communication ... not permitted`.
Không truyền `okHttpClient(...)` thì SDK dùng client riêng, không cần OkHttp cũng không cần cleartext.

### Xung đột khi gộp manifest

Nếu app đã khai báo `BLUETOOTH_SCAN` với flag khác, giữ khai báo của bạn bằng
`tools:replace="android:usesPermissionFlags"` (hoặc bỏ thuộc tính bằng `tools:remove`).
SDK khai báo `BLUETOOTH_SCAN` với `neverForLocation`.

## 4. Bốn bước cài đặt (Kotlin)

```kotlin
// Thông số BLE của firmware do OLLI BuddyOS cung cấp (chỉ cho BLUETOOTH để xác thực thiết bị). mtuSize (517) và packageLength (200) không bắt buộc.
val bleConfig = OlliBleConfig(
    authPass = "<from OLLI BuddyOS>",
    serviceUuid = "<from OLLI BuddyOS>",
    authUuid = "<from OLLI BuddyOS>",
    scanWifiUuid = "<from OLLI BuddyOS>",
    aesKey = "<from OLLI BuddyOS: aes_key>",  // từ 1.2.0: key AES-256, 32 ký tự
    aesIv = "<from OLLI BuddyOS: aes_iv>",    // từ 1.2.0: IV của AES, 32 chữ số hex
)
```

> **1.2.0**: `aesKey` và `aesIv` là tham số mới, bắt buộc. Lấy cùng các giá trị BLE khác từ
> `GET /api/organizations/{code}/device-setup` (`aes_key`, `aes_iv`); phải trùng với firmware của thiết
> bị. Giá trị sai định dạng trả về `INVALID_ARGUMENT`, khác với firmware trả về `AUTH_FAILED`.

```kotlin
lifecycleScope.launch {
    // 1. Tìm thiết bị tên "<PREFIX>-<serial>". Bỏ qua bước này nếu người dùng tự nhập tên thiết bị.
    // PREFIX: chính là organization code mà bạn đăng ký trên hệ thống OLLI BuddyOS
    val devices = when (val r = OlliDeviceSetup.scanDevices(prefix = "HMT")) {
        is OlliResult.Success -> r.data            // danh sách rỗng = không tìm thấy (không phải lỗi)
        is OlliResult.Failure -> return@launch showError(r)
    }

    // 2. Kết nối (SDK giữ kết nối cho bước 3 và 4).
    val connected = OlliDeviceSetup.connect(devices.first().name, retryCount = 2)
    if (connected is OlliResult.Failure) return@launch showError(connected)

    // 3. Các mạng Wifi thiết bị nhìn thấy. BLE cần tham số firmware do OLLI BuddyOS cung cấp.
    val wifi = when (val r = OlliDeviceSetup.getWifiList(bleConfig = bleConfig, retryCount = 2)) {
        is OlliResult.Success -> r.data           // hiển thị, cho người dùng chọn mạng
        is OlliResult.Failure -> return@launch showError(r)
    }

    // 4. Gửi thông tin Wifi + server. Khi thành công, SDK tự ngắt kết nối.
    // Không bắt buộc (null = không gửi cho thiết bị): mqttUrl, mqttToken, refreshToken, serialNumber,
    // applicationId, expiresAt, voiceUrl, userProfileId.
    // streamUrl cũng không bắt buộc: null = không gửi.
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
        is OlliResult.Failure -> showError(r)   // vẫn giữ kết nối: có thể gọi lại setupDevice
    }
}

// Khi người dùng rời màn hình cài đặt:
override fun onDestroy() {
    OlliDeviceSetup.disconnect()
    super.onDestroy()
}
```

Với luồng **WIFI**, truyền `type = OlliConnectionType.WIFI` cho mọi bước (và `password` cho `connect` nếu
mật khẩu AP của thiết bị không phải mặc định `"password"`); không cần `bleConfig` / `connectWifiUuid`.

`changeWifi(...)` chuyển thiết bị đã đăng ký sang mạng Wifi khác (tham số giống `setupDevice`, thành công
khi thiết bị kết nối được vào mạng).

Quy tắc:

- Mỗi lúc chỉ chạy một thao tác: gọi thêm khi đang chạy sẽ trả về `BUSY`.
- `timeout` (ms) áp dụng cho từng lần thử; `retryCount` = số lần thử lại sau khi lỗi (mặc định 0).
  Với `scanDevices`, lần quét không tìm thấy thiết bị nào cũng được thử lại.
- Huỷ coroutine của bạn sẽ huỷ thao tác và giải phóng tài nguyên.
- `disconnect()` huỷ thao tác đang chạy (trả về `CANCELLED`) và đóng kết nối.
- `isConnected()` cho biết app còn kết nối với thiết bị không (liên kết BLE còn mở, hoặc điện thoại vẫn ở
  trên AP của thiết bị); `connectedDeviceName()` trả về tên thiết bị. Kiểm tra trước bước 3 và 4 để đưa
  người dùng về bước 2 khi mất thiết bị. Sau khi `setupDevice` thành công giá trị là `false` (SDK tự ngắt kết nối).
- Sự kiện kết nối / mất kết nối: xem [Lắng nghe kết nối](#lắng-nghe-kết-nối).

Timeout mặc định (ms):

| Bước | BLUETOOTH | WIFI |
|---|---|---|
| 1. `scanDevices` | 5000 | 15000 |
| 2. `connect` | 10000 | 10000 (Android 11+), 50000 (Android 10 trở xuống) |
| 3. `getWifiList` | 10000 | 10000 |
| 4. `setupDevice` / `changeWifi` | 60000 | 60000 |

### Thiết bị nhận được gì (bước 4)

`setupDevice` / `changeWifi` gửi các giá trị sau của `OlliSetupInput` cho thiết bị (qua BLE hoặc Wifi
của thiết bị, được SDK mã hoá). Giá trị không bắt buộc mà là `null` thì không được gửi
(không có giá trị thay thế), nên firmware cũ vẫn chạy bình thường.

| Giá trị | Kiểu | Bắt buộc | Thiết bị dùng để |
|---|---|---|---|
| `ssid`, `password` | `String` | có | Kết nối vào mạng Wifi này (`""` nếu mạng không mật khẩu). |
| `mqttUrl` | `String?` | không (từ 1.2.1; trước đó bắt buộc) | Server MQTT mà thiết bị kết nối tới. |
| `accessToken` | `String` | có | Đăng ký thiết bị với server cho người dùng này. |
| `refreshToken` | `String?` | không (từ 1.0.6) | Lấy access token mới khi `accessToken` hết hạn. |
| `expiresAt` | `String?` | không (từ 1.0.8) | Thời điểm hết hạn của `accessToken`. |
| `streamUrl` | `String?` | không (từ 1.0.8) | URL server stream; không gửi khi là `null` (1.0.8–1.1.0: gửi `mqttUrl`). |
| `voiceUrl` | `String?` | không (từ 1.0.8) | URL server voice. |
| `serialNumber` | `String?` | không (từ 1.0.8) | Số serial của thiết bị. |
| `applicationId` | `String?` | không (từ 1.0.8) | Application id. |
| `userProfileId` | `String?` | không (từ 1.2.1) | User profile id (gửi dưới key `userprofile_id`). |
| `mqttToken` | `String?` | không (từ 1.2.1; trước đó bắt buộc) | Xác thực với server MQTT. |
| `environment` | `String` | có | Tên môi trường server. |
| `timezone`, `language` | `String` | có | Cài đặt thiết bị, ví dụ `Asia/Ho_Chi_Minh`, `vi-VN`. |
| `dateTime` | `String` | có | Đặt đồng hồ, định dạng `yyyy.MM.dd-HH:mm:ss`. |

### Lắng nghe kết nối

`OlliConnectionListener` báo cho app khi kết nối với thiết bị bắt đầu và khi bị mất, để app đưa người
dùng về bước 2 ngay (ví dụ lúc người dùng đang chọn mạng Wifi) thay vì đến bước 4 mới báo lỗi.

| Callback | Khi nào |
|---|---|
| `onConnected(deviceName, type)` | `connect` thành công. |
| `onConnectionLost(deviceName, type, reason)` | Thiết bị hoặc mạng làm mất kết nối **trước khi cài đặt xong**: thiết bị ra ngoài tầm, khởi động lại hoặc tắt, điện thoại tắt Bluetooth / Wifi, điện thoại rời AP của thiết bị. Kể cả lúc giữa hai bước, khi không có thao tác nào đang chạy. |

`onConnectionLost` **không** được gọi khi app chủ động ngắt kết nối (`disconnect()`, gọi `connect`
mới) hoặc khi SDK tự đóng kết nối sau khi `setupDevice` / `changeWifi` thành công. Mỗi kết nối chỉ
báo tối đa một lần.

- Cả hai hàm đều có cài đặt mặc định rỗng: chỉ override hàm cần dùng (Kotlin và Java).
- Gọi trên main thread.
- Khi `onConnectionLost` được gọi, SDK đã đóng kết nối: `isConnected()` là `false`; gọi lại `connect`.
  `reason` là mô tả bằng tiếng Anh dùng cho log, không hiển thị cho người dùng.
- Nếu một bước đang chạy, bước đó cũng thất bại với `DEVICE_DISCONNECTED`. Thứ tự hai sự kiện không cố
  định: chỉ xử lý việc mất kết nối một lần.
- Ở bước 4 thiết bị có thể ngắt kết nối vì đang chuyển sang mạng Wifi mới: kiểm tra trên server xem
  thiết bị đã đăng ký chưa trước khi báo người dùng là cài đặt thất bại.
- `disconnect()` gỡ **toàn bộ** listener: đăng ký listener trước mỗi lần `connect` (đăng ký trùng
  listener không có tác dụng). Gỡ bằng `removeConnectionListener` khi màn hình bị huỷ.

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

Java:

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

App [sample](#6-sample) hiển thị hộp thoại mất kết nối và đưa người dùng về bước 2.

### Java

```java
OlliCancellable task = OlliDeviceSetup.scanDevices("HMT", OlliConnectionType.BLUETOOTH, null,
    new OlliCallback<List<OlliDevice>>() {
        @Override public void onSuccess(List<OlliDevice> devices) { /* main thread */ }
        @Override public void onFailure(int errorCode, @NonNull String message) { /* main thread */ }
    });
// task.cancel();  // callback không được gọi sau cancel()
```

Override `onFailure(int errorCode, String message, Integer deviceCode)` để nhận mã lỗi gốc của firmware.

## 5. Mã lỗi

`OlliResult.Failure(errorCode, message, deviceCode, step)` — `errorCode` là một giá trị trong `OlliErrorCode`;
`deviceCode` là mã lỗi gốc của firmware khi lỗi do thiết bị báo về; `step` là bước bị lỗi. `message` (tiếng
Anh, để ghi log và báo lỗi) cho biết lỗi ở đâu và vì sao: bước, tên mã lỗi, chi tiết (mã firmware, số lần
thử), nguyên nhân gốc, giai đoạn cuối cùng và thời gian:

```
[GET_WIFI_LIST] AUTH_FAILED (4000): Device authentication failed: the device answer does not match OlliBleConfig.authPass (read 3/3) | last stage: Authentication answer not valid (read 3/3) | after 4210 ms
[SETUP_DEVICE] DEVICE_WIFI_CONNECT_FAILED (5002): The device could not connect to the Wifi network: Wrong Wifi password (device code 10002) | last stage: Device reported error code 10002 | after 8120 ms
[GET_WIFI_LIST] WIFI_LIST_FAILED (4002): Could not get the Wifi list from the device: Connection refused (failed 2 attempts) | last stage: Wifi list request: IOException Connection refused after 3 ms | after 2105 ms
```

| Mã | Tên | Ý nghĩa |
|---|---|---|
| 1000 | `NOT_INITIALIZED` | Chưa gọi `init()` |
| 1001 | `BUSY` | Đang có thao tác khác chạy |
| 1002 | `INVALID_ARGUMENT` | Thiếu/sai tham số (vd. không có `bleConfig` cho BLUETOOTH) |
| 1003 | `NOT_CONNECTED` | Gọi bước 3/4 khi chưa kết nối (gọi `connect` trước) |
| 1004 | `CANCELLED` | Bị huỷ bởi `disconnect()` |
| 1100 | `PERMISSION_DENIED` | Thiếu quyền runtime (liệt kê trong message) |
| 1101 | `BLUETOOTH_DISABLED` | Bluetooth đang tắt |
| 1102 | `WIFI_DISABLED` | Wifi đang tắt |
| 1103 | `LOCATION_DISABLED` | Vị trí đang tắt |
| 1104 | `BLUETOOTH_NOT_SUPPORTED` | Điện thoại không hỗ trợ BLE |
| 2000 | `SCAN_FAILED` | Bước 1 lỗi |
| 2001 | `SCAN_TIMEOUT` | Bước 1 hết thời gian (API quét báo lỗi) |
| 2002 | `SCAN_THROTTLED` | Bước 1 WIFI: Android từ chối quét Wifi (giới hạn của app: 4 lần / 2 phút) và kết quả cũ không có thiết bị. Thiết bị có thể vẫn ở đó: gọi `connect` với tên thiết bị, hoặc quét lại sau ~2 phút (từ 1.4.0) |
| 3000 | `CONNECT_FAILED` | Bước 2 lỗi |
| 3001 | `CONNECT_TIMEOUT` | Bước 2 hết thời gian |
| 3002 | `DEVICE_NOT_FOUND` | Không có thiết bị với tên này |
| 3003 | `GATEWAY_NOT_FOUND` | Đã vào AP của thiết bị nhưng không có địa chỉ gateway |
| 3004 | `DEVICE_DISCONNECTED` | Mất kết nối trong bước 3/4 trước khi cài đặt xong (mất liên kết BLE, hoặc điện thoại rời AP của thiết bị). SDK đóng kết nối: hãy gọi lại `connect` |
| 3005 | `CONNECT_REJECTED` | WIFI, Android 10+: người dùng từ chối/đóng hộp thoại Wifi của hệ thống hoặc đóng thông báo lỗi "không kết nối được". Không tự thử lại |
| 4000 | `AUTH_FAILED` | Xác thực BLE thất bại (sai `authPass`, `aesKey` hoặc `aesIv`) |
| 4001 | `MTU_FAILED` | Yêu cầu MTU thất bại |
| 4002 | `WIFI_LIST_FAILED` | Bước 3 lỗi |
| 4003 | `WIFI_LIST_TIMEOUT` | Bước 3 hết thời gian |
| 5000 | `SETUP_FAILED` | Bước 4 lỗi |
| 5001 | `SETUP_TIMEOUT` | Bước 4 hết thời gian |
| 5002 | `DEVICE_WIFI_CONNECT_FAILED` | Thiết bị không vào được Wifi (sai mật khẩu, không tìm thấy SSID, không có internet) |
| 5003 | `DEVICE_SERVER_REGISTER_FAILED` | Thiết bị không đăng ký được với server |
| 9000 | `UNKNOWN` | Lỗi không xác định |

Mã firmware trong `deviceCode`, hằng số trong `OlliDeviceErrorCode` (`OlliDeviceErrorCode.message(code)` trả về mô tả tiếng Anh):

| Mã | `OlliDeviceErrorCode` | Ý nghĩa | `errorCode` |
|---|---|---|---|
| 10001 | `WIFI_MISSED_SSID` | Thiếu SSID Wifi | `DEVICE_WIFI_CONNECT_FAILED` |
| 10002 | `WIFI_WRONG_PASSWORD` | Sai mật khẩu Wifi | `DEVICE_WIFI_CONNECT_FAILED` |
| 10003 | `SERVER_MISSED_ACCESS_TOKEN` | Thiếu access token | `DEVICE_SERVER_REGISTER_FAILED` |
| 10004 | `WIFI_NOT_FOUND` | Không tìm thấy mạng Wifi (SSID) | `DEVICE_WIFI_CONNECT_FAILED` |
| 10005 | `SERVER_REGISTER_DEVICE_FAILED` | Server từ chối đăng ký | `DEVICE_SERVER_REGISTER_FAILED` |
| 10006 | `WIFI_CONNECT_INTERNET_FAILED` | Wifi không có internet | `DEVICE_WIFI_CONNECT_FAILED` |
| 10007 | `ERROR_DEFAULT` | Lỗi chung của thiết bị | `SETUP_FAILED` |
| 10008 | `SERVER_UNREACHABLE` | Thiết bị không kết nối được server | `DEVICE_SERVER_REGISTER_FAILED` |
| 10009 | `SERVER_REGISTER_DEVICE_TIMEOUT` | Đăng ký với server quá thời gian | `DEVICE_SERVER_REGISTER_FAILED` |

## 6. Sample

[`sample/`](https://github.com/olli-ai/olli-device-setup-android/tree/main/sample) là app setup thiết bị bằng SDK từ Maven, dùng tài khoản
OLLI BuddyOS platform:

1. **Đăng nhập**: email + mật khẩu, hoặc Google.
2. **Organization code**: cũng là tiền tố tên thiết bị. App lấy thông tin xác thực Bluetooth của
   organization (`auth_pass`, các UUID, `aes_key`, `aes_iv`), hiển thị ở bước 2 kèm nút "Copy all".
3. **Device onboarding**: Application ID, End User ID, Device ID và Persona Code (không bắt buộc). App
   lấy token của thiết bị và thông tin MQTT, điền sẵn ở bước 4.
4. **4 bước setup**: chọn Bluetooth hoặc Wifi (AP), đặt timeout và số lần thử lại cho từng bước.
   Bước 4 được điền sẵn từ onboarding: MQTT URL / token / environment, access token và refresh token,
   expires at, voice URL, serial number và application ID. Timezone, language và date-time không bắt
   buộc (để trống = múi giờ của điện thoại, `en-us`, giờ hiện tại). Mỗi ô có nút Copy và Clear.

Mỗi màn chỉ làm một lần: các lần mở app sau vào thẳng 4 bước setup, cho tới khi "Log out".

- **Token của thiết bị**: một phút trước `expires_at`, app tự lấy token mới cho thiết bị và cập nhật
  bước 4. Nếu refresh token bị từ chối, app yêu cầu onboard lại thiết bị.
- **Log**: ghi từng bước, kèm các giá trị đã gửi (giá trị bí mật được rút gọn, ví dụ
  `eyJh…X9kQ (412 chars)`). Ở chế độ Wifi (AP), log ghi cả từng request HTTP với thiết bị, kể cả bản
  release. Nút "Share" gửi log thành file `.txt` (mail, chat, Drive…). Bản debug: xem request bằng
  Chucker ("HTTP inspector").
- **Organization cục bộ** (`sample.localOrg.*` bên dưới): với mã organization đó, các giá trị BLE lấy
  từ `local.properties` thay vì platform API, và bước 4 chỉ gửi các giá trị bắt buộc (stream URL =
  MQTT URL, MQTT token lấy từ `sample.localOrg.mqttToken` nếu có).

### Build

1. Cấu hình không bắt buộc, trong `sample/local.properties`:

```properties
sdk.dir=/path/to/Android/sdk
# Platform API, mặc định https://staging.api.platform.buddyos.ai
sample.api.baseUrl=<url của platform API>
# "Continue with Google": OAuth Web client ID của Google Cloud project của platform
sample.google.webClientId=<web client id>.apps.googleusercontent.com
# Không bắt buộc: với mã organization này, dùng các giá trị BLE sau thay vì gọi platform API (cần đủ cả 8)
sample.localOrg.code=<organization code>
sample.localOrg.authPass=<auth pass>
sample.localOrg.serviceUuid=<service UUID>
sample.localOrg.authUuid=<auth UUID>
sample.localOrg.scanWifiUuid=<scan Wifi UUID>
sample.localOrg.connectWifiUuid=<connect Wifi UUID>
sample.localOrg.aesKey=<aes_key>
sample.localOrg.aesIv=<aes_iv>
# Không bắt buộc: MQTT token gửi ở bước 4 cho organization đó
sample.localOrg.mqttToken=<MQTT token>
```

   Đăng nhập Google cần thêm, trong cùng Google Cloud project, một Android OAuth client với package
   `ai.olli.devicesetup.sample` và SHA-1 của key ký app.

2. Build và cài đặt:

```bash
cd sample && ./gradlew :app:installDebug
```

## 7. Firmware thiết bị

Bạn làm firmware cho thiết bị? [Hướng dẫn firmware](https://olli-ai.github.io/olli-device-firmware-guide/vi.html) mô tả những gì firmware phải làm
để dùng được với SDK này, theo cả hai cách (Bluetooth, ưu tiên, và Wifi access point), mỗi cách 4 bước:
tên thiết bị, service và characteristic GATT, xác thực AES (kèm dữ liệu mẫu để kiểm tra), danh sách Wifi,
thông tin setup thiết bị nhận được, các câu trả lời của thiết bị, mã lỗi và thời gian chờ.
Có bản [English](https://olli-ai.github.io/olli-device-firmware-guide/) và [简体中文](https://olli-ai.github.io/olli-device-firmware-guide/zh-CN.html).

## Giấy phép

Độc quyền. Xem [LICENSE](https://github.com/olli-ai/olli-device-setup-android/blob/main/LICENSE). Nghiêm cấm dịch ngược, decompile hoặc phân phối lại SDK.
