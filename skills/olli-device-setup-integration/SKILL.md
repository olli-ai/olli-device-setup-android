---
name: olli-device-setup-integration
description: Gắn Olli Device Setup SDK (ai.olli:olli-device-setup) vào một dự án Android mới để cài đặt thiết bị Olli qua Bluetooth LE hoặc Wifi AP — khai báo Maven repo + dependency, init trong Application, xin quyền runtime, lấy BLE config (auth_pass, UUID, aes_key, aes_iv) từ OLLI BuddyOS, dựng luồng 4 bước (scan → connect → Wifi list → setupDevice/changeWifi), connection listener, hiển thị lỗi, R8 và kiểm thử trên máy thật. Dùng khi user nói "gắn SDK setup", "tích hợp olli-device-setup", "thêm màn cài đặt thiết bị", "setup loa/thiết bị qua BLE/Wifi cho dự án X", "nâng SDK device setup lên bản mới".
---

# Gắn Olli Device Setup SDK vào dự án Android

Nguồn chuẩn là repo `olli-ai/olli-device-setup-android` (skill này nằm trong `skills/` của repo đó).
**Đọc `README.md` (hoặc `README.vi.md`) và `CHANGELOG.md` của repo đó trước khi làm**: phiên bản mới nhất, tham số bắt
buộc, quyền, mã lỗi, timeout mặc định có thể đã đổi so với lúc viết skill. README và skill khác nhau thì README đúng.
API đầy đủ: `api/olli-device-setup.api` (chữ ký public), `docs/api.vi.html`. App mẫu chạy thật: `sample/`
(đặc biệt `SampleApp.kt`, `MainActivity.kt`, `org/`, `onboarding/`).

Tìm bản local: `readlink -f ~/.claude/skills/olli-device-setup-integration` → `<repo>/skills/...`, hoặc thư mục
`olli-device-setup-android` cạnh dự án. Không có thì đọc qua `gh`, vd.
`gh api repos/olli-ai/olli-device-setup-android/contents/README.vi.md -H "Accept: application/vnd.github.raw"`.
Bản local có thể cũ: `git -C <repo> pull` trước khi đọc.

Đoạn code mẫu để chép/sửa theo dự án: [references/snippets.md](references/snippets.md).

## Nguyên tắc

- Hỏi user trước khi: sửa `settings.gradle(.kts)` / `build.gradle(.kts)` / `buildSrc` / version catalog, thêm thư viện,
  đổi `minSdk` / `targetSdk`, sửa `AndroidManifest.xml`, commit, push, tạo nhánh.
- **Không bao giờ** hardcode hay commit giá trị BLE (`auth_pass`, `aes_key`, `aes_iv`, UUID), token, mật khẩu Wifi.
  Giá trị BLE lấy từ API BuddyOS lúc chạy (`GET /api/organizations/{code}/device-setup`); nếu cần giá trị cố định để
  test thì đọc từ `local.properties` (đã git-ignore) sang `BuildConfig`, như `sample/app/build.gradle.kts`.
  Không in các giá trị này ra log (SDK cũng không in).
- Không trộn với thay đổi dở của user: `git status` trước; có thay đổi không phải của mình thì báo, không động vào.
- Theo kiến trúc sẵn có của dự án (DI, điều hướng, MVP/MVVM, Retrofit/Gson hay Moshi…). Không kéo nguyên `sample/`
  vào: sample là app demo (một Activity to, nhiều trường nhập tay), chỉ lấy cách gọi SDK.
- SDK chỉ cho phép **một thao tác một lúc** (`BUSY`), là singleton (`OlliDeviceSetup`): giữ toàn bộ luồng setup trong
  một nơi (presenter/viewmodel/use case) để không gọi chồng.

## Quy trình

### Bước 1. Khảo sát (chỉ đọc) rồi báo bảng hiện trạng

| Mục | Cách kiểm tra | Cần cho |
|---|---|---|
| Đã có SDK chưa | `grep -rn "olli-device-setup\|ai.olli.devicesetup" --include=*.kts --include=*.gradle --include=*.toml --include=*.kt --include=*.java .` | nâng cấp hay gắn mới |
| Khai báo repo | `settings.gradle(.kts)` có `dependencyResolutionManagement`? `repositoriesMode`? hay repo nằm trong `build.gradle` gốc (`allprojects`) | Bước 3.1 |
| Quản lý dependency | `gradle/libs.versions.toml`, `buildSrc/.../Dependencies.kt` hay hardcode | Bước 3.1 |
| Module app | thư mục có `com.android.application`; module feature nào sẽ chứa màn setup | nơi đặt code |
| minSdk / compileSdk / targetSdk | `app/build.gradle(.kts)` | SDK cần minSdk ≥ 21; targetSdk ≥ 37 thì cần `ACCESS_LOCAL_NETWORK` (WIFI) |
| Kotlin / coroutines | phiên bản Kotlin (≥ 1.9.20), có `kotlinx-coroutines-android`, `lifecycle-runtime-ktx`? Dự án Java thuần? | API coroutine hay callback |
| Application class | `android:name` trong manifest | Bước 3.2 |
| Quyền BLE/Location đã khai báo | `grep -n "BLUETOOTH\|LOCATION\|NEARBY_WIFI\|LOCAL_NETWORK" app/src/main/AndroidManifest.xml` | xung đột manifest merge |
| Thư viện xin quyền sẵn có | `grep -rn "registerForActivityResult\|RxPermissions\|Dexter\|PermissionX\|EasyPermissions" --include=*.kt .` | Bước 3.3 |
| Network / API BuddyOS | client Retrofit/OkHttp hiện có, base URL, interceptor gắn token user; dự án đã gọi `device-setup` / `device-onboarding` chưa | Bước 3.4 |
| Kiến trúc | DI (Koin/Hilt/Dagger), điều hướng (Conductor/Navigation/Activity), MVP/MVVM, UseCase | nơi đặt code |
| R8 | `isMinifyEnabled`, `proguard-rules.pro`; model JSON dùng reflection có `-keep` chưa | Bước 3.7 |
| Chucker / OkHttp Profiler | có trong debug không | tuỳ chọn `okHttpClient` |
| Cleartext | `network_security_config` | chỉ cần nếu truyền `okHttpClient` |

### Bước 2. Thống nhất với user

Hỏi gộp một lần (AskUserQuestion) những gì chưa suy ra được:
- **Kiểu kết nối**: Bluetooth (khuyến nghị), Wifi AP, hay cả hai (cho user chọn).
- **Nguồn giá trị BLE và bước 4**: gọi API BuddyOS từ app (`device-setup` cho BLE, `device-onboarding` cho token/MQTT),
  hay backend riêng của dự án trả về? Base URL môi trường nào (staging/production)?
- **Mã tổ chức (organization code)** = tiền tố tên thiết bị (`<PREFIX>-<serial>`): cố định theo flavor, hay user nhập?
- **Phạm vi**: chỉ cài mới (`setupDevice`) hay cả đổi Wifi (`changeWifi`) cho thiết bị đã đăng ký.
- **UI**: màn mới theo design có sẵn (Figma?) hay màn tối giản; nhập tên thiết bị tay có cần không.
- `timezone`, `language`, `environment` gửi xuống thiết bị lấy từ đâu.

### Bước 3. Sửa code

1. **Dependency** (theo cách dự án quản lý): thêm Maven repo
   `https://olli-ai.github.io/olli-device-setup-android/maven` với `content { includeGroup("ai.olli") }`
   vào đúng chỗ khai báo repo (nếu `repositoriesMode = FAIL_ON_PROJECT_REPOS` thì bắt buộc ở `settings.gradle`),
   và `implementation("ai.olli:olli-device-setup:<bản mới nhất trong README>")`. Cần thêm
   `kotlinx-coroutines-android` + `lifecycle-runtime-ktx` nếu chưa có và dùng API coroutine.
   Chạy `./gradlew :app:dependencies --configuration releaseRuntimeClasspath | grep ai.olli` để chắc đã resolve.
2. **Init** trong `Application.onCreate` (bắt buộc ở đây: SDK theo dõi Activity để nhận biết hộp thoại Wifi hệ thống):
   `OlliDeviceSetup.init(this, OlliConfig.Builder().debug(BuildConfig.DEBUG).logListener { … }.build())`.
   Nên nối `logListener` vào logger/Crashlytics của dự án (log không chứa bí mật) để điều tra lỗi ngoài hiện trường.
3. **Quyền runtime**: SDK khai báo quyền trong manifest của nó nhưng **không tự xin**. Trước bước 1 và 2 xin
   `OlliDeviceSetup.requiredPermissions(type)` (đừng tự liệt kê: danh sách đổi theo phiên bản Android và targetSdk).
   Xử lý `BLUETOOTH_DISABLED` / `WIFI_DISABLED` / `LOCATION_DISABLED` bằng cách mở màn Settings tương ứng.
   Nếu manifest dự án đã khai báo `BLUETOOTH_SCAN` với flag khác → `tools:replace="android:usesPermissionFlags"`.
4. **Giá trị BLE và bước 4**: model `DeviceSetupConfig` (`auth_pass`, `service_uuid`, `auth_uuid`, `scan_wifi_uuid`,
   `connect_wifi_uuid`, `aes_key`, `aes_iv`) → `OlliBleConfig(...)` + `connectWifiUuid`; model onboarding →
   `OlliSetupInput(...)`. Kiểm tra đủ trường trước khi gọi SDK (thiếu → báo lỗi cấu hình, đừng gọi). Xem snippets.
5. **Luồng 4 bước** trong presenter/viewmodel/use case: `scanDevices(prefix)` → `connect(name)` →
   `getWifiList(bleConfig)` → user chọn Wifi + nhập mật khẩu → `setupDevice(input, connectWifiUuid)`.
   - WIFI: truyền `type = OlliConnectionType.WIFI` cho **mọi** bước; không cần `bleConfig` / `connectWifiUuid`.
   - `addConnectionListener` **trước mỗi** `connect` (vì `disconnect()` xoá hết listener); gỡ khi màn bị huỷ.
   - WIFI, bước 1: `SCAN_THROTTLED` (từ 1.4.0) = Android từ chối quét (4 lần / 2 phút) và kết quả cũ không có
     thiết bị; thiết bị có thể vẫn ở đó → gọi thẳng `connect("<PREFIX>-<serial>")` thay vì báo "không tìm thấy".
     Chỉ quét ở lần kết nối đầu; các lần nối lại gọi thẳng `connect`.
   - `DEVICE_DISCONNECTED` (từ bước đang chạy) và `onConnectionLost` là cùng một sự kiện: chỉ xử lý một lần, đưa user
     về bước 2.
   - Thoát màn setup → `OlliDeviceSetup.disconnect()` (khi `isFinishing` / màn bị pop hẳn, không phải khi xoay màn).
   - Huỷ coroutine = huỷ thao tác: chạy trong scope gắn vòng đời màn/presenter.
   - Thành công bước 4: SDK tự ngắt kết nối; xác nhận thiết bị đã đăng ký trên server của dự án nếu có API.
   - Bước 4 thất bại vì thiết bị rớt kết nối khi chuyển Wifi: kiểm tra đăng ký trên server trước khi báo lỗi.
   - `dateTime` định dạng `yyyy.MM.dd-HH:mm:ss` (Locale.US), lấy lúc gửi.
6. **Thông báo lỗi**: ánh xạ `OlliErrorCode` (+ `deviceCode` / `OlliDeviceErrorCode`) sang chuỗi trong `strings.xml`
   của dự án (đừng hiện `message` tiếng Anh của SDK cho user; ghi nó vào log). Mẫu ánh xạ ở snippets.
7. **R8**: SDK đã kèm rule, không cần thêm. Chỉ cần `-keep` các model JSON của dự án nếu dùng Gson reflection.
8. **Tuỳ chọn debug**: `okHttpClient(...)` với Chucker cho luồng WIFI — khi đó bản debug phải cho phép cleartext.
   Không truyền thì không cần đụng `network_security_config`.

### Bước 4. Kiểm tra

- `./gradlew :app:assembleDebug` và `:app:assembleRelease` (hoặc `bundle…`) pass; nếu dự án có lint/test thì chạy luôn.
- Merged manifest (`app/build/intermediates/merged_manifests/...` hoặc tab Merged Manifest) có các quyền BLE/Wifi của SDK,
  không lỗi merge.
- Test trên **máy thật** với thiết bị thật (emulator không có BLE): ít nhất Android 12+ (quyền BLE mới) và một máy
  Android ≤ 11 nếu `minSdk` cho phép (cần Location bật); với WIFI thử Android 10+ (hộp thoại hệ thống) và
  ≤ 9 ("Stay connected"). Kịch bản: từ chối quyền, tắt Bluetooth/Location, sai mật khẩu Wifi
  (`DEVICE_WIFI_CONNECT_FAILED` / 10002), rút nguồn thiết bị giữa bước 3 và 4, thoát màn giữa chừng, xoay màn.
- `AUTH_FAILED` ngay bước 3 với BLE: sai `auth_pass` / `aes_key` / `aes_iv` so với firmware, hoặc firmware cũ (từ 1.0.9
  cần firmware mới). `INVALID_ARGUMENT`: `aes_key` phải 32 ký tự, `aes_iv` 32 chữ số hex.

### Bước 5. Báo lại

Tóm tắt: file đã sửa/thêm, phiên bản SDK, nguồn giá trị BLE/token, những gì đã build/test được và **chưa** test được
(thường là chạy với thiết bị thật — nêu rõ để user tự thử), việc còn lại (strings dịch, design, API backend).
Không commit/push nếu user chưa bảo.

## Nâng cấp SDK ở dự án đã gắn

Đọc `CHANGELOG.md` từ bản hiện tại tới bản mới; sửa theo từng mục "Breaking"/tham số mới (vd. 1.2.0 thêm `aesKey` /
`aesIv` bắt buộc trong `OlliBleConfig`, lấy từ `aes_key` / `aes_iv` của API `device-setup`). So
`api/olli-device-setup.api` giữa hai tag (`git -C <repo> diff <tag-cũ> <tag-mới> -- api/`) để thấy chữ ký đổi.
