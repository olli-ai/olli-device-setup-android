import java.util.Properties

plugins {
    id("com.android.application")
}

// Optional settings, read from the git-ignored sample/local.properties. Never commit them.
// The device values (prefix, BLE credentials, tokens, MQTT) come from the platform API at run time:
// login → organization code → device onboarding.
//
//   sample.api.baseUrl=...            OLLI BuddyOS platform API, staging by default
//   sample.google.webClientId=...     OAuth Web client ID for "Continue with Google" (login screen)
//   sample.localOrg.code=...          optional: for this organization code, use the BLE values below
//   sample.localOrg.authPass=...      instead of the platform API (all eight must be set)
//   sample.localOrg.serviceUuid=...
//   sample.localOrg.authUuid=...
//   sample.localOrg.scanWifiUuid=...
//   sample.localOrg.connectWifiUuid=...
//   sample.localOrg.aesKey=...        AES key / IV (SDK 1.2.0+)
//   sample.localOrg.aesIv=...
//   sample.localOrg.mqttToken=...     optional: MQTT token sent in step 4 for that organization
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

        buildConfigField("String", "API_BASE_URL", localString("sample.api.baseUrl", "https://staging.api.platform.buddyos.ai"))
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", localString("sample.google.webClientId"))
        buildConfigField("String", "LOCAL_ORG_CODE", localString("sample.localOrg.code"))
        buildConfigField("String", "LOCAL_BLE_AUTH_PASS", localString("sample.localOrg.authPass"))
        buildConfigField("String", "LOCAL_BLE_SERVICE_UUID", localString("sample.localOrg.serviceUuid"))
        buildConfigField("String", "LOCAL_BLE_AUTH_UUID", localString("sample.localOrg.authUuid"))
        buildConfigField("String", "LOCAL_BLE_SCAN_WIFI_UUID", localString("sample.localOrg.scanWifiUuid"))
        buildConfigField("String", "LOCAL_BLE_CONNECT_WIFI_UUID", localString("sample.localOrg.connectWifiUuid"))
        buildConfigField("String", "LOCAL_BLE_AES_KEY", localString("sample.localOrg.aesKey"))
        buildConfigField("String", "LOCAL_BLE_AES_IV", localString("sample.localOrg.aesIv"))
        buildConfigField("String", "LOCAL_MQTT_TOKEN", localString("sample.localOrg.mqttToken"))
    }

    buildTypes {
        release {
            isMinifyEnabled = true // No extra R8 rules needed for the SDK; proguard-rules.pro keeps the sample API models.
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    implementation("ai.olli:olli-device-setup:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Login screen: "Continue with Google" through Credential Manager.
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // play-services-auth pulls an old Fragment that breaks the ActivityResult APIs (lint InvalidFragmentVersionForActivityResult).
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    // Platform API (login...).
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")

    // Debug: inspect the WIFI-flow device requests (OlliConfig.Builder.okHttpClient) and the platform API.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.localebro:okhttpprofiler:1.0.8")
    debugImplementation("com.github.chuckerteam.chucker:library:4.3.1")
    releaseImplementation("com.github.chuckerteam.chucker:library-no-op:4.3.1")
}
