import java.util.Properties

plugins {
    id("com.android.application")
}

// Values provided by Olli and your own test data, read from the git-ignored sample/local.properties.
// Never commit them. Every key is optional: the defaults are FAKE placeholders.
//
//   sample.devicePrefix=...           device name prefix, "<PREFIX>-<serial>"
//   sample.ble.authPass=...           BLE firmware values (BLUETOOTH flow)
//   sample.ble.serviceUuid=...
//   sample.ble.authUuid=...
//   sample.ble.scanWifiUuid=...
//   sample.ble.connectWifiUuid=...
//   sample.mqttUrl=...                step 4 defaults
//   sample.accessToken=...
//   sample.mqttToken=...
//   sample.refreshToken=...           optional (empty = not sent)
//   sample.expiresIn=...              optional, seconds
//   sample.tokenType=...              optional, e.g. Bearer
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localString(key: String, default: String = ""): String =
    "\"" + localProps.getProperty(key, default).replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "ai.olli.devicesetup.sample"
    compileSdk = 37

    defaultConfig {
        applicationId = "ai.olli.devicesetup.sample"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "DEFAULT_DEVICE_PREFIX", localString("sample.devicePrefix", "OLLI"))
        buildConfigField("String", "BLE_AUTH_PASS", localString("sample.ble.authPass", "YOUR_AUTH_PASS"))
        buildConfigField("String", "BLE_SERVICE_UUID", localString("sample.ble.serviceUuid", "00000000-0000-0000-0000-000000000001"))
        buildConfigField("String", "BLE_AUTH_UUID", localString("sample.ble.authUuid", "00000000-0000-0000-0000-000000000002"))
        buildConfigField("String", "BLE_SCAN_WIFI_UUID", localString("sample.ble.scanWifiUuid", "00000000-0000-0000-0000-000000000003"))
        buildConfigField("String", "BLE_CONNECT_WIFI_UUID", localString("sample.ble.connectWifiUuid", "00000000-0000-0000-0000-000000000004"))
        buildConfigField("String", "DEFAULT_MQTT_URL", localString("sample.mqttUrl", "mqtts://mqtt.example.com:8883"))
        buildConfigField("String", "DEFAULT_ACCESS_TOKEN", localString("sample.accessToken"))
        buildConfigField("String", "DEFAULT_MQTT_TOKEN", localString("sample.mqttToken"))
        buildConfigField("String", "DEFAULT_REFRESH_TOKEN", localString("sample.refreshToken"))
        buildConfigField("String", "DEFAULT_EXPIRES_IN", localString("sample.expiresIn"))
        buildConfigField("String", "DEFAULT_TOKEN_TYPE", localString("sample.tokenType"))
    }

    buildTypes {
        release {
            isMinifyEnabled = true // No extra R8 rules needed for the SDK.
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("ai.olli:olli-device-setup:1.0.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Debug: inspect the WIFI-flow device requests (OlliConfig.Builder.okHttpClient).
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.localebro:okhttpprofiler:1.0.8")
    debugImplementation("com.github.chuckerteam.chucker:library:4.3.1")
    releaseImplementation("com.github.chuckerteam.chucker:library-no-op:4.3.1")
}
