package ai.olli.devicesetup.sample.org

import com.google.gson.annotations.SerializedName

/**
 * BLE values of an organization, for the BLUETOOTH setup (`data` of
 * GET /api/organizations/{code}/device-setup). The organization code is also the device prefix.
 * [aesKey] / [aesIv] (SDK 1.2.0+) are the AES key / IV of the BLE authentication.
 */
data class DeviceSetupConfig(
    @SerializedName("auth_pass") val authPass: String?,
    @SerializedName("service_uuid") val serviceUuid: String?,
    @SerializedName("scan_wifi_uuid") val scanWifiUuid: String?,
    @SerializedName("auth_uuid") val authUuid: String?,
    @SerializedName("connect_wifi_uuid") val connectWifiUuid: String?,
    @SerializedName("aes_key") val aesKey: String?,
    @SerializedName("aes_iv") val aesIv: String?,
) {
    val isComplete: Boolean
        get() = listOf(authPass, serviceUuid, scanWifiUuid, authUuid, connectWifiUuid, aesKey, aesIv)
            .none { it.isNullOrBlank() }
}

/** A validated organization: its code and its BLE values. */
data class Organization(val code: String, val config: DeviceSetupConfig)
