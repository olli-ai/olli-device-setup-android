# Changelog

## 1.4.0 - 2026-12-16

- New `OlliErrorCode.SCAN_THROTTLED` (2002), WIFI step 1 (`scanDevices`): Android 9+ lets an app
  scan Wifi 4 times per 2 minutes. When Android refuses the scan and the networks it still remembers
  from an earlier scan contain no device with the prefix, `scanDevices` now fails with
  `SCAN_THROTTLED` instead of returning an empty list, so the app can tell "no device around" from
  "could not scan". The device may still be there: the limit does not apply to connecting, so call
  `connect` with the device name (`<PREFIX>-<serial>`), or scan again in about 2 minutes. Not retried
  by `retryCount` (another scan would be refused too). When the older results contain the device,
  `scanDevices` still succeeds.
- **Code with an exhaustive `when` on error codes**: `OlliErrorCode` values are `Int` constants, so
  existing code compiles; add a branch for `SCAN_THROTTLED` to handle it.

## 1.3.2 - 2026-12-16

- WIFI flow, step 4: while waiting for the device access point to come back
  (`OlliConfig.deviceReconnectTimeout`), the phone may join another saved Wifi (one with Internet).
  The SDK now asks Android to join the device access point again every 3 s until it is back or the
  wait ends (1.3.1 asked once, after 3 s). It does not ask while the app is covered (system Wifi
  dialog shown) or while Android is already joining the access point.
- The step-by-step log shows the phone Wifi at each check (for example `phone Wifi "Home", COMPLETED`)
  and how many new requests were needed. No API change.

## 1.3.1 - 2026-12-16

- WIFI flow, step 4 (`setupDevice` / `changeWifi`): while the device joins the Wifi network it may
  turn its access point off and on again for a few seconds, so its answer was lost and the step
  failed with `DEVICE_DISCONNECTED`. The SDK now keeps the connection, waits for the phone to be back
  on the access point (without asking the user; at most 2 times per step) and asks the device again.
  `DEVICE_DISCONNECTED` (and `OlliConnectionListener.onConnectionLost`) now means the access point did
  not come back in time. The step-by-step log shows the wait and the reconnection.
- New `OlliConfig.Builder.deviceReconnectTimeout(ms)` (and `OlliConfig.deviceReconnectTimeout`): how
  long to wait for the access point, default 10000 ms; `0` restores the previous behaviour. The
  per-attempt `timeout` of step 4 still applies and includes this wait.

## 1.3.0 - 2026-12-16

- No change for partner apps.

## 1.2.1 - 2026-12-11

- New optional `OlliSetupInput.userProfileId` (`String?`, default `null`): user profile id, sent to the
  device in step 4 (`setupDevice` / `changeWifi`) as `userprofile_id`. When `null` it is not sent.
  Java: `OlliSetupInput` keeps its `@JvmOverloads` constructors; `userProfileId` is the last parameter.
- `OlliSetupInput.mqttUrl` and `OlliSetupInput.mqttToken` are now optional (`String?`, default `null`):
  `mqtt_url` / `mqtt_token` are sent to the device only when set. Their position in the constructor is
  unchanged, so existing calls still compile. Kotlin code that reads `input.mqttUrl` /
  `input.mqttToken` now gets a `String?`.

## 1.2.0 - 2026-12-10

- **Breaking**: `OlliBleConfig` has two new required properties, `aesKey` and `aesIv`: the AES key / IV
  of the BLE authentication handshake are now given by the app instead of being built into the SDK.
  `aesKey` is text whose UTF-8 bytes are the key (32 bytes, AES-256), `aesIv` is the 16-byte IV written
  as 32 hex digits. Both must be the firmware values. A malformed value fails with `INVALID_ARGUMENT`;
  another key / IV than the firmware one fails with `AUTH_FAILED`. They are hidden in `toString()` and
  never logged. Java: `new OlliBleConfig(authPass, serviceUuid, authUuid, scanWifiUuid, aesKey, aesIv)`.
  Get them for the organization from BuddyOS, `GET /api/organizations/{code}/device-setup` → `aes_key`,
  `aes_iv`, like `auth_pass` and the UUIDs.

## 1.1.1 - 2026-12-09

- `OlliSetupInput.streamUrl`: `stream_url` is now sent to the device only when `streamUrl` is set.
  `null` (default) = not sent; before, `mqttUrl` was sent in its place. No API change.

## 1.1.0 - 2026-12-09

- Detailed setup log (step 4, `setupDevice` / `changeWifi`, Bluetooth and Wifi) in the step-by-step
  log (`logListener`):
  - `Setup data sent: ...`: every `OlliSetupInput` value sent to the device, by property name.
    The Wifi password and the tokens are replaced by their length; optional values that are not
    sent (`null`) are listed.
  - `Device answer: ...` (Wifi: `Device answer #n (HTTP code): ...`): every message of the device,
    as received, for example `{"status":"connected"}`, `{"id":123,"device_id":"SN"}` or
    `{"status":"failed","code":10002}`. Values of secret-looking keys are replaced by their length.
  - Bluetooth: the device echo of the setup data is logged by its length only.

  No API change.

## 1.0.10 - 2026-12-09

- Detailed Bluetooth authentication diagnostics in the step-by-step log (`logListener`) and in
  `OlliResult.Failure.message`: each part is logged (`Auth 1/4` enable notifications, `2/4` write the
  request, `3/4` wait for the device, `4/4` read and check the answer), and an `AUTH_FAILED` says why:
  the answer cannot be decrypted (device firmware not up to date for SDK 1.0.9+), the device
  `authPass` differs from `OlliBleConfig.authPass` (lengths only), wrong answer number, or bad
  format. A GATT failure says which part failed. Secrets are never logged. No API change.

## 1.0.9 - 2026-12-09

- **Device firmware compatibility:** the Bluetooth authentication with the device (`connect`, BLE)
  uses new protocol credentials. It needs device firmware that supports them: with older firmware
  `connect` fails with `AUTH_FAILED`. No API change.

## 1.0.8 - 2026-12-08

- New optional `OlliSetupInput` values (all `String?`, default `null`), sent to the device in step 4
  (`setupDevice` / `changeWifi`):
  - `streamUrl`: stream server URL. When `null`, `mqttUrl` is sent in its place, as before.
  - `serialNumber`: device serial number.
  - `applicationId`: application id.
  - `expiresAt`: expiry time of `accessToken`.
  - `voiceUrl`: voice server URL.

  Except `streamUrl`, each one is not sent at all when `null`.
- **Breaking:** `OlliSetupInput.expiresIn` and `OlliSetupInput.tokenType` (added in 1.0.7) are
  removed and no longer sent to the device. Remove them from your code (use `expiresAt` for the
  access token expiry). The 9- and 10-argument constructors (up to `refreshToken`) are unchanged;
  `copy(...)` changed, so binaries calling it must be rebuilt.

## 1.0.7 - 2026-12-08

- `OlliSetupInput.expiresIn` (`Long?`, lifetime of `accessToken` in seconds) and
  `OlliSetupInput.tokenType` (`String?`, for example `Bearer`), both optional with default `null`:
  sent to the device in step 4 (`setupDevice` / `changeWifi`) next to `accessToken` and
  `refreshToken`. Each one is not sent at all when `null`. The 1.0.x constructors are kept;
  `copy(...)` gained the two parameters (Kotlin sources still compile; binaries calling `copy` must
  be rebuilt).

## 1.0.6 - 2026-12-04

- `OlliSetupInput.refreshToken` (optional, default `null`): sent to the device in step 4
  (`setupDevice` / `changeWifi`) next to `accessToken`, so the device can get a new access token when
  it expires. Not sent at all when `null`. Hidden in logs and `toString()`. The 1.0.x constructor is
  kept; `copy(...)` gained the `refreshToken` parameter (Kotlin sources still compile; binaries
  calling `copy` must be rebuilt).

## 1.0.5 - 2026-12-03

- `OlliBleConfig.mtuSize` and `packageLength` are optional: they default to `517` and `200`
  (`OlliBleConfig.DEFAULT_MTU_SIZE`, `DEFAULT_PACKAGE_LENGTH`). Java: `new OlliBleConfig(authPass,
  serviceUuid, authUuid, scanWifiUuid)`. The 1.0.x constructor with every value is kept.

## 1.0.4 - 2026-12-03

- `OlliConnectionListener` (`OlliDeviceSetup.addConnectionListener` / `removeConnectionListener`):
  `onConnected` after a successful `connect`, and `onConnectionLost` when the device or the network
  ends the connection before the setup completed, also between two steps (BLE link dropped, device
  access point lost). Not called when the app disconnects / connects again, nor after a successful
  `setupDevice` / `changeWifi`. Main thread. The SDK closes a lost connection: `isConnected()` is false.
  `OlliDeviceSetup.disconnect()` also removes all connection listeners: add yours again before a new `connect`.

## 1.0.3 - 2026-12-03

- Explicit failure messages: `OlliResult.Failure.message` (and the `message` of `OlliCallback.onFailure`)
  now reads `[STEP] ERROR_NAME (code): details | cause: … | last stage: … | after N ms`: the failed
  operation, the error constant name, the reason (device code, number of attempts), the root cause
  (for example `IOException: Connection refused`), the last stage reached and the duration.
  Example: `[GET_WIFI_LIST] AUTH_FAILED (4000): Device authentication failed: the device answer does
  not match OlliBleConfig.authPass (read 3/3) | last stage: Authentication answer not valid (read 3/3) | after 4210 ms`.
- `OlliResult.Failure.step`: the `OlliStep` that failed. The 1.0.x constructors are kept; `copy(...)`
  gained the `step` parameter (Kotlin sources still compile; binaries calling `copy` must be rebuilt).
- `OlliDeviceSetup.isConnected()` / `connectedDeviceName()`: whether the app is still connected to a
  device after `connect` (BLE link up, or phone still on the device access point), and its name.

## 1.0.2 - 2026-12-03

- `OlliDeviceErrorCode`: public constants for every firmware error code returned in
  `OlliResult.Failure.deviceCode` (10001-10009), with `message(code)` and `toErrorCode(code)`.
  `10007` (generic device error) is now named explicitly.
- Fixed: apps compiling with Kotlin older than 2.3 could not use the SDK ("Module was compiled with an
  incompatible version of Kotlin. The binary version of its metadata is 2.4.0"). The SDK now emits
  Kotlin 2.0 metadata and depends on kotlin-stdlib 2.0.21 and kotlinx-coroutines-android 1.8.1
  (minimum versions; your app keeps its own newer versions). Works with Kotlin 1.9.20+ and Java apps.

## 1.0.1 - 2026-12-03

- Public Maven repository, no account or token needed:
  `https://olli-ai.github.io/olli-device-setup-android/maven` (binary AAR only, obfuscated; no sources).
- Fixed: with `OlliConfig.Builder.debug(true)`, the DEBUG / INFO lines were missing from Logcat
  (only warnings and errors were printed). `logListener` was not affected.

## 1.0.0 - 2026-12-02

First release.

- 4-step device setup over Bluetooth Low Energy or the device Wifi access point:
  `scanDevices`, `connect`, `getWifiList`, `setupDevice`.
- `scanDevices(..., retryCount)`: scans again when a scan fails or finds no device.
- `changeWifi` to move an already registered device to another Wifi network.
- Coroutine (`suspend`) API and Java callback API (results on the main thread, cancellable).
- `requiredPermissions(type)` helper, including Android 17 `ACCESS_LOCAL_NETWORK`.
- Error codes in `OlliErrorCode`; raw firmware codes in `OlliResult.Failure.deviceCode`.
- `OlliConfig.Builder.okHttpClient(...)`: optional OkHttp client for the Wifi-flow requests, so app
  interceptors (Chucker, OkHttpProfiler...) can inspect them in debug builds. OkHttp stays optional.
- Connection loss during step 3/4 fails the running step right away with
  `OlliErrorCode.DEVICE_DISCONNECTED` (instead of waiting for the timeout) and closes the connection:
  BLE link dropped by the device, or the phone leaving the device access point (network lost, or
  Android 9 and lower switching to another Wifi; requests are never sent over another network).
- WIFI `connect` on Android 10+: dismissing the system Wifi dialog (or closing its "could not connect"
  error, which Android 10 does not report to apps) fails right away with
  `OlliErrorCode.CONNECT_REJECTED`, not retried, instead of waiting for the timeout. The time the user
  spends in that dialog is not counted in the `connect` timeout.
- `OlliConfig.Builder.logListener(...)`: step-by-step log (`OlliLogEntry` with level, `OlliStep` and
  message) for every stage of the BLE and Wifi flows: scan, GATT connection, MTU, authentication,
  device network request, gateway, each device request with HTTP code and duration, retries, device
  status, and failures with their error code. Works in release builds; never contains passwords,
  tokens, the BLE `authPass` or payloads.
- Partner documentation in English (default), Vietnamese and Simplified Chinese.
- minSdk 21, compileSdk 37.
