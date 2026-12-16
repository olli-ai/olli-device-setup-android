# Olli Device Setup SDK for Android

**English** | [Tiếng Việt](README.vi.md) | [简体中文](README.zh-CN.md)

Set up Olli devices from your app over **Bluetooth Low Energy** or the device **Wifi access point**:
find the device, connect, let the user pick a Wifi network, and register the device with your server.

- Artifact: `ai.olli:olli-device-setup:1.4.0`
- minSdk 21, compileSdk 37 (Android 17), Kotlin 1.9.20+ (or Java)
- Kotlin coroutines API + Java callback API
- Since 1.0.9 the Bluetooth authentication needs up-to-date device firmware: with older firmware
  `connect` fails with `AUTH_FAILED`.
- API guide: [api.html](https://olli-ai.github.io/olli-device-setup-android/api.html), Dokka reference: [website](https://olli-ai.github.io/olli-device-setup-android/).
- Firmware guide (for device makers): [olli-device-firmware-guide](https://olli-ai.github.io/olli-device-firmware-guide/).

## 1. Add the dependency

The SDK is published to a public Maven repository.

1. Add the repository in `settings.gradle.kts`:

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

2. Add the dependency:

```kotlin
dependencies {
    implementation("ai.olli:olli-device-setup:1.4.0")
}
```

No ProGuard/R8 rules are needed: they ship inside the AAR.

## 2. Initialize

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        OlliDeviceSetup.init(this, OlliConfig.Builder().debug(BuildConfig.DEBUG).build())
    }
}
```

Call `init` in `Application.onCreate`: the SDK follows your activities to notice the Android system
Wifi dialog (see [Staying on the device Wifi](#staying-on-the-device-wifi-mobile-data-other-wifi-networks)).

`OlliConfig.Builder` options:

| Option | Default | Purpose |
|---|---|---|
| `debug(Boolean)` | `false` | Print SDK logs to Logcat (tag `OlliDeviceSetup`) |
| `logListener(OlliLogListener?)` | `null` | Receive the step-by-step log in your app (also in release) |
| `okHttpClient(OkHttpClient?)` | `null` | Send WIFI-flow requests through your client (Chucker, OkHttp Profiler...) |
| `deviceReconnectTimeout(Long)` | `10000` | WIFI step 4: how long to wait (ms) for the device access point to come back when the device restarts it while joining the Wifi; `0` = fail at once (1.3.1+) |

## 3. Permissions

The SDK declares its permissions in its manifest (merged into your app) but **does not request
runtime permissions**. Request them before calling the SDK; otherwise calls fail with
`PERMISSION_DENIED` (the message lists the missing permissions).

```kotlin
val launcher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { /* ... */ }
launcher.launch(OlliDeviceSetup.requiredPermissions(OlliConnectionType.BLUETOOTH))
```

| Type | Android version | Runtime permissions |
|---|---|---|
| BLUETOOTH | 12+ | `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` |
| BLUETOOTH | ≤ 11 | `ACCESS_FINE_LOCATION` (+ Location turned on) |
| WIFI | all | `ACCESS_FINE_LOCATION` (+ Location turned on for scanning) |
| WIFI | 13+ | + `NEARBY_WIFI_DEVICES` |
| WIFI | 17+ and app `targetSdk` ≥ 37 | + `ACCESS_LOCAL_NETWORK` |

Bluetooth, Wifi and Location must be turned on by the user: the SDK returns `BLUETOOTH_DISABLED`,
`WIFI_DISABLED` or `LOCATION_DISABLED` so you can show the right settings screen.

### Android 17 (API 37) – local network access

Apps targeting API 37 cannot reach devices on the local network without the runtime permission
`ACCESS_LOCAL_NETWORK` (NEARBY_DEVICES group). The WIFI flow talks to the device at
`http://<device gateway>:8080`, so:

- If your app targets 37+, request it (it is included in `requiredPermissions(WIFI)` automatically).
- If your app targets 36 or lower, nothing to do.
- The BLUETOOTH flow does not use the local network.

### Cleartext HTTP

The device web server is plain `http://`. The SDK uses its own socket bound to the device network,
so **you do not need** to change your `network_security_config` or allow cleartext traffic.
The SDK also does not change your app's default network (no `bindProcessToNetwork`).

### Staying on the device Wifi (mobile data, other Wifi networks)

You do **not** need to turn mobile data off. Requests to the device always go through the device
network, even while mobile data (or another network) stays the phone's default for the rest of your app.

- **Android 10+**: the SDK requests the device AP with `WifiNetworkSpecifier`. Android keeps that
  connection for your app until `disconnect()` / the end of step 4 and does not switch away because
  the AP has no internet.
- **Android 9 and lower**: the device AP becomes the phone's primary Wifi. Because it has no internet,
  Android may ask *"This network has no internet access. Stay connected?"* and some ROMs (MIUI, ...)
  may switch back to a saved Wifi automatically. Tell the user to choose **Stay connected / Keep**.
- **Android 10+ system dialog**: `connect` (WIFI) shows Android's dialog to join the device AP. The
  time the user spends in it is **not** counted in the step 2 `timeout` (the SDK never cancels a
  request the user is still answering; an unanswered dialog is given up after 3 minutes). If the user
  dismisses the dialog or closes its error message, `connect` fails within a few seconds with
  `CONNECT_REJECTED` (not retried automatically). Keep the timeout at 10000 ms (the default on
  Android 11+) or more: it still covers joining the AP once approved.
- If the phone leaves the device AP during step 3 or 4 (device turned its AP off or rebooted, Wifi
  turned off, Android switched network), the step fails right away with `DEVICE_DISCONNECTED`
  instead of waiting for the timeout. Call `connect` again.

### Step-by-step log

To see where a setup stops (in debug or from the field), add a log listener. Every stage of every
step is reported: scan, BLE GATT connection / MTU / authentication, Wifi network request and gateway,
each device request (HTTP code, duration), retries, the status reported by the device, and the
failure with its error code. Entries never contain passwords, tokens, the BLE `authPass`, `aesKey` / `aesIv` or payloads.

```kotlin
val config = OlliConfig.Builder()
    .logListener { entry -> myLog.add(entry.toString()) } // main thread
    .build()
```

Example (BLUETOOTH, step 3 failing):

```
INFO [GET_WIFI_LIST] Start (type=BLUETOOTH, timeout=default, retryCount=1)
DEBUG [GET_WIFI_LIST] Preparing the BLE channel (MTU + authentication)
DEBUG [GET_WIFI_LIST] MTU = 517
DEBUG [GET_WIFI_LIST] Authentication request sent, waiting for the device
WARN [GET_WIFI_LIST] Authentication answer not valid (read 3/3)
ERROR [GET_WIFI_LIST] Failed after 4210 ms: error 4000: Device authentication failed
```

`debug(true)` also prints the same lines to Logcat (tag `OlliDeviceSetup`).

### Debugging Wifi requests (Chucker, OkHttp Profiler)

Pass your own `OkHttpClient` (debug builds) so its interceptors see the requests to the device:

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

OkHttp enforces your network security config, so the debug build must allow cleartext traffic
(`cleartextTrafficPermitted="true"`); otherwise requests fail with `CLEARTEXT communication ... not permitted`.
Without `okHttpClient(...)` the SDK uses its own client and needs neither OkHttp nor cleartext.

### Manifest merge conflicts

If your app already declares `BLUETOOTH_SCAN` with different flags, keep yours with
`tools:replace="android:usesPermissionFlags"` (or remove the attribute with `tools:remove`).
The SDK declares `BLUETOOTH_SCAN` with `neverForLocation`.

## 4. The 4 steps (Kotlin)

```kotlin
// BLE firmware values provided by OLLI BuddyOS (BLUETOOTH only, to authenticate the device). mtuSize (517) and packageLength (200) are optional.
val bleConfig = OlliBleConfig(
    authPass = "<from OLLI BuddyOS>",
    serviceUuid = "<from OLLI BuddyOS>",
    authUuid = "<from OLLI BuddyOS>",
    scanWifiUuid = "<from OLLI BuddyOS>",
    aesKey = "<from OLLI BuddyOS: aes_key>",  // 1.2.0+: AES-256 key, 32 characters
    aesIv = "<from OLLI BuddyOS: aes_iv>",    // 1.2.0+: AES IV, 32 hex digits
)
```

> **1.2.0**: `aesKey` and `aesIv` are new and required. Get them with the other BLE values from
> `GET /api/organizations/{code}/device-setup` (`aes_key`, `aes_iv`); they must match the device
> firmware. A malformed value fails with `INVALID_ARGUMENT`, a value different from the firmware's with
> `AUTH_FAILED`.

```kotlin
lifecycleScope.launch {
    // 1. Find devices named "<PREFIX>-<serial>". Skip this step if the user types the device name.
    // PREFIX: the organization code you registered on OLLI BuddyOS.
    val devices = when (val r = OlliDeviceSetup.scanDevices(prefix = "HMT")) {
        is OlliResult.Success -> r.data            // empty list = nothing found (not an error)
        is OlliResult.Failure -> return@launch showError(r)
    }

    // 2. Connect (the SDK keeps the connection for steps 3 and 4).
    val connected = OlliDeviceSetup.connect(devices.first().name, retryCount = 2)
    if (connected is OlliResult.Failure) return@launch showError(connected)

    // 3. Wifi networks seen by the device. BLE needs the firmware parameters provided by OLLI BuddyOS.
    val wifi = when (val r = OlliDeviceSetup.getWifiList(bleConfig = bleConfig, retryCount = 2)) {
        is OlliResult.Success -> r.data           // show it, let the user pick a network
        is OlliResult.Failure -> return@launch showError(r)
    }

    // 4. Send Wifi credentials + server info. On success the SDK disconnects by itself.
    // Optional (null = not sent to the device): mqttUrl, mqttToken, refreshToken, serialNumber, applicationId,
    // expiresAt, voiceUrl, userProfileId.
    // streamUrl is optional too: null = not sent.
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
        is OlliResult.Failure -> showError(r)   // connection kept: you can call setupDevice again
    }
}

// When the user leaves the setup screen:
override fun onDestroy() {
    OlliDeviceSetup.disconnect()
    super.onDestroy()
}
```

For the **WIFI** flow pass `type = OlliConnectionType.WIFI` to every step (and `password` to `connect`
if the device access point password is not the default `"password"`); `bleConfig` / `connectWifiUuid`
are not needed.

`changeWifi(...)` moves an already registered device to another Wifi network (same parameters as
`setupDevice`, succeeds when the device joins the network).

Rules:

- One operation at a time: a second call returns `BUSY`.
- `timeout` (ms) applies to each attempt; `retryCount` = extra attempts after a failure (default 0).
  For `scanDevices`, a scan that finds no device is also tried again.

Default timeouts:

| Step | BLUETOOTH | WIFI |
|---|---|---|
| 1. `scanDevices` | 5000 | 15000 |
| 2. `connect` | 10000 | 10000 (Android 11+), 50000 (Android 10 and lower) |
| 3. `getWifiList` | 10000 | 10000 |
| 4. `setupDevice` / `changeWifi` | 60000 | 60000 |

- Cancelling your coroutine cancels the operation and releases its resources.
- `disconnect()` cancels the running operation (it returns `CANCELLED`) and closes the connection.
- `isConnected()` tells whether the app is still connected to the device (BLE link up, or phone still on
  the device access point); `connectedDeviceName()` returns its name. Check it before steps 3 and 4 to
  send the user back to step 2 when the device was lost. It is `false` after a successful `setupDevice`
  (the SDK disconnects by itself).
- Connection events (connected / lost): see [Connection listener](#connection-listener).

### What the device receives (step 4)

`setupDevice` / `changeWifi` send these `OlliSetupInput` values to the device (over BLE or the device
Wifi, encrypted by the SDK). Optional values that are `null` are not sent at all
(nothing replaces them), so older firmware keeps working.

| Value | Type | Required | What the device does with it |
|---|---|---|---|
| `ssid`, `password` | `String` | yes | Joins this Wifi network (`""` password for an open network). |
| `mqttUrl` | `String?` | no (1.2.1+; required before) | MQTT server it connects to. |
| `accessToken` | `String` | yes | Registers itself with the server for this user. |
| `refreshToken` | `String?` | no (1.0.6+) | Gets a new access token when `accessToken` expires. |
| `expiresAt` | `String?` | no (1.0.8+) | Expiry time of `accessToken`. |
| `streamUrl` | `String?` | no (1.0.8+) | Stream server URL; not sent when `null` (1.0.8–1.1.0: `mqttUrl` was sent). |
| `voiceUrl` | `String?` | no (1.0.8+) | Voice server URL. |
| `serialNumber` | `String?` | no (1.0.8+) | Device serial number. |
| `applicationId` | `String?` | no (1.0.8+) | Application id. |
| `userProfileId` | `String?` | no (1.2.1+) | User profile id (sent as `userprofile_id`). |
| `mqttToken` | `String?` | no (1.2.1+; required before) | Authenticates to the MQTT server. |
| `environment` | `String` | yes | Server environment name. |
| `timezone`, `language` | `String` | yes | Device settings, for example `Asia/Ho_Chi_Minh`, `vi-VN`. |
| `dateTime` | `String` | yes | Sets its clock, format `yyyy.MM.dd-HH:mm:ss`. |

### Connection listener

`OlliConnectionListener` tells the app when the connection with the device starts and when it is
lost, so the app can send the user back to step 2 right away (for example while the user is choosing
a Wifi network) instead of failing later at step 4.

| Callback | When |
|---|---|
| `onConnected(deviceName, type)` | `connect` succeeded. |
| `onConnectionLost(deviceName, type, reason)` | The device or the network ended the connection **before the setup completed**: device out of range, restarted or turned off, Bluetooth / Wifi turned off on the phone, phone left the device access point. Also between two steps, while no operation runs. |

`onConnectionLost` is **not** called when the app ends the connection (`disconnect()`, a new
`connect`) or when the SDK closes it after a successful `setupDevice` / `changeWifi`. It is called at
most once per connection.

- Both methods have an empty default implementation: override only what you need (Kotlin and Java).
- Called on the main thread.
- When `onConnectionLost` is called, the SDK has already closed the connection: `isConnected()` is
  `false`; call `connect` again. `reason` is an English description for logs, not for users.
- If a step is running, it also fails with `DEVICE_DISCONNECTED`. The order of the two is not fixed:
  handle the loss only once.
- During step 4 the device may drop the connection because it is switching to the new Wifi network:
  check the registration on your server before telling the user the setup failed.
- `disconnect()` removes **all** listeners: add yours before every `connect` (adding the same listener
  again has no effect). Remove it with `removeConnectionListener` when your screen is destroyed.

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

The [sample](#6-sample) app shows the connection lost dialog and brings the user back to step 2.

### Java

```java
OlliCancellable task = OlliDeviceSetup.scanDevices("HMT", OlliConnectionType.BLUETOOTH, null,
    new OlliCallback<List<OlliDevice>>() {
        @Override public void onSuccess(List<OlliDevice> devices) { /* main thread */ }
        @Override public void onFailure(int errorCode, @NonNull String message) { /* main thread */ }
    });
// task.cancel();  // the callback is not called after cancel()
```

Override `onFailure(int errorCode, String message, Integer deviceCode)` to get the raw firmware code.

## 5. Error codes

`OlliResult.Failure(errorCode, message, deviceCode, step)` — `errorCode` is one of `OlliErrorCode`;
`deviceCode` is the raw firmware code when the device reported the error; `step` is the operation that
failed. `message` (English, for logs and bug reports) says where and why it failed:

```
[GET_WIFI_LIST] AUTH_FAILED (4000): Device authentication failed: the device answer does not match OlliBleConfig.authPass (read 3/3) | last stage: Authentication answer not valid (read 3/3) | after 4210 ms
[SETUP_DEVICE] DEVICE_WIFI_CONNECT_FAILED (5002): The device could not connect to the Wifi network: Wrong Wifi password (device code 10002) | last stage: Device reported error code 10002 | after 8120 ms
[GET_WIFI_LIST] WIFI_LIST_FAILED (4002): Could not get the Wifi list from the device: Connection refused (failed 2 attempts) | last stage: Wifi list request: IOException Connection refused after 3 ms | after 2105 ms
```

| Code | Name | Meaning |
|---|---|---|
| 1000 | `NOT_INITIALIZED` | `init()` not called |
| 1001 | `BUSY` | Another operation is running |
| 1002 | `INVALID_ARGUMENT` | Missing/invalid parameter (e.g. no `bleConfig` for BLUETOOTH) |
| 1003 | `NOT_CONNECTED` | Step 3/4 without a connection (call `connect` first) |
| 1004 | `CANCELLED` | Cancelled by `disconnect()` |
| 1100 | `PERMISSION_DENIED` | Missing runtime permission (listed in the message) |
| 1101 | `BLUETOOTH_DISABLED` | Bluetooth is off |
| 1102 | `WIFI_DISABLED` | Wifi is off |
| 1103 | `LOCATION_DISABLED` | Location is off |
| 1104 | `BLUETOOTH_NOT_SUPPORTED` | No BLE on this phone |
| 2000 | `SCAN_FAILED` | Step 1 failed |
| 2001 | `SCAN_TIMEOUT` | Step 1 timed out (scan API error) |
| 2002 | `SCAN_THROTTLED` | WIFI step 1: Android refused the Wifi scan (app limit: 4 scans per 2 min) and no device in its older results. The device may still be there: call `connect` with its name, or scan again in ~2 min (1.4.0+) |
| 3000 | `CONNECT_FAILED` | Step 2 failed |
| 3001 | `CONNECT_TIMEOUT` | Step 2 timed out |
| 3002 | `DEVICE_NOT_FOUND` | No device with that name |
| 3003 | `GATEWAY_NOT_FOUND` | Joined the device AP but no gateway address |
| 3004 | `DEVICE_DISCONNECTED` | Connection lost during step 3/4 before the setup finished (BLE link dropped, or the phone left the device AP). The SDK closes the connection: call `connect` again |
| 3005 | `CONNECT_REJECTED` | WIFI, Android 10+: the user rejected/dismissed the system Wifi dialog or closed its "could not connect" error. Not retried automatically |
| 4000 | `AUTH_FAILED` | BLE authentication failed (wrong `authPass`, `aesKey` or `aesIv`) |
| 4001 | `MTU_FAILED` | MTU request failed |
| 4002 | `WIFI_LIST_FAILED` | Step 3 failed |
| 4003 | `WIFI_LIST_TIMEOUT` | Step 3 timed out |
| 5000 | `SETUP_FAILED` | Step 4 failed |
| 5001 | `SETUP_TIMEOUT` | Step 4 timed out |
| 5002 | `DEVICE_WIFI_CONNECT_FAILED` | Device could not join the Wifi (wrong password, SSID not found, no internet) |
| 5003 | `DEVICE_SERVER_REGISTER_FAILED` | Device could not register with the server |
| 9000 | `UNKNOWN` | Unexpected error |

Firmware codes in `deviceCode`, constants in `OlliDeviceErrorCode` (`OlliDeviceErrorCode.message(code)` gives an English text):

| Code | `OlliDeviceErrorCode` | Meaning | `errorCode` |
|---|---|---|---|
| 10001 | `WIFI_MISSED_SSID` | Missing Wifi SSID | `DEVICE_WIFI_CONNECT_FAILED` |
| 10002 | `WIFI_WRONG_PASSWORD` | Wrong Wifi password | `DEVICE_WIFI_CONNECT_FAILED` |
| 10003 | `SERVER_MISSED_ACCESS_TOKEN` | Missing access token | `DEVICE_SERVER_REGISTER_FAILED` |
| 10004 | `WIFI_NOT_FOUND` | Wifi network (SSID) not found | `DEVICE_WIFI_CONNECT_FAILED` |
| 10005 | `SERVER_REGISTER_DEVICE_FAILED` | Server rejected the registration | `DEVICE_SERVER_REGISTER_FAILED` |
| 10006 | `WIFI_CONNECT_INTERNET_FAILED` | Wifi network without internet | `DEVICE_WIFI_CONNECT_FAILED` |
| 10007 | `ERROR_DEFAULT` | Generic device error | `SETUP_FAILED` |
| 10008 | `SERVER_UNREACHABLE` | Device cannot reach the server | `DEVICE_SERVER_REGISTER_FAILED` |
| 10009 | `SERVER_REGISTER_DEVICE_TIMEOUT` | Server registration timed out | `DEVICE_SERVER_REGISTER_FAILED` |

## 6. Sample

[`sample/`](https://github.com/olli-ai/olli-device-setup-android/tree/main/sample) is an app that sets up a device with the SDK from Maven, using
an OLLI BuddyOS platform account:

1. **Login**: email + password, or Google.
2. **Organization code**: also the device name prefix. The app gets the organization's Bluetooth
   credentials (`auth_pass`, service / characteristic UUIDs, `aes_key`, `aes_iv`), shown in step 2 with
   "Copy all".
3. **Device onboarding**: Application ID, End User ID, Device ID and Persona Code (optional). The app
   gets the device tokens and the MQTT values, filled in step 4.
4. **The 4 steps**: choose Bluetooth or Wifi (AP) and set the timeout and retries of each step.
   Step 4 is filled from the onboarding: MQTT URL / token / environment, access and refresh tokens,
   expires at, voice URL, serial number and application ID. Timezone, language and date-time are
   optional (empty = phone timezone, `en-us`, current time). Every field has Copy and Clear buttons.

Each screen is done once: the next launches open the 4 steps directly, until "Log out".

- **Device tokens**: one minute before `expires_at` the app refreshes the device tokens and updates
  step 4. If the refresh token is refused, it asks to onboard the device again.
- **Log**: every step, with the values sent (secrets shortened, for example `eyJh…X9kQ (412 chars)`).
  In Wifi (AP) mode it also shows each HTTP exchange with the device, in release builds too. "Share"
  sends it as a `.txt` file (mail, chat, Drive…). Debug builds: requests in Chucker ("HTTP inspector").
- **Local organization** (`sample.localOrg.*` below): for that organization code the BLE values come
  from `local.properties` instead of the platform API, and step 4 sends only the required values
  (stream URL = MQTT URL, MQTT token from `sample.localOrg.mqttToken` when set).

### Build

1. Optional settings, in `sample/local.properties`:

```properties
sdk.dir=/path/to/Android/sdk
# Platform API, default https://staging.api.platform.buddyos.ai
sample.api.baseUrl=<platform API url>
# "Continue with Google": OAuth Web client ID of the platform's Google Cloud project
sample.google.webClientId=<web client id>.apps.googleusercontent.com
# Optional: for this organization code, use these BLE values instead of the platform API (all eight needed)
sample.localOrg.code=<organization code>
sample.localOrg.authPass=<auth pass>
sample.localOrg.serviceUuid=<service UUID>
sample.localOrg.authUuid=<auth UUID>
sample.localOrg.scanWifiUuid=<scan Wifi UUID>
sample.localOrg.connectWifiUuid=<connect Wifi UUID>
sample.localOrg.aesKey=<aes_key>
sample.localOrg.aesIv=<aes_iv>
# Optional: MQTT token sent in step 4 for that organization
sample.localOrg.mqttToken=<MQTT token>
```

   Google login also needs, in the same Google Cloud project, an Android OAuth client for the package
   `ai.olli.devicesetup.sample` and the SHA-1 of your signing key.

2. Build and install:

```bash
cd sample && ./gradlew :app:installDebug
```

## 7. Device firmware

Making the device itself? The [firmware guide](https://olli-ai.github.io/olli-device-firmware-guide/) describes what the firmware must do
for this SDK, with both methods (Bluetooth, preferred, and Wifi access point), 4 steps each: device
name, GATT service and characteristics, the AES authentication (with a test vector), the Wifi list,
the setup data the device receives, its answers, the device error codes and the timeouts.
Also in [Tiếng Việt](https://olli-ai.github.io/olli-device-firmware-guide/vi.html) and [简体中文](https://olli-ai.github.io/olli-device-firmware-guide/zh-CN.html).

## License

Proprietary. See [LICENSE](https://github.com/olli-ai/olli-device-setup-android/blob/main/LICENSE). Reverse engineering, decompiling or redistributing the SDK is prohibited.
