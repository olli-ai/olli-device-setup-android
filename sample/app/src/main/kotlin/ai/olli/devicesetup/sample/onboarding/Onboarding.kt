package ai.olli.devicesetup.sample.onboarding

import com.google.gson.annotations.SerializedName

/** Body of POST .../device-onboarding. A null [personaCode] is not sent (Gson skips nulls). */
data class OnboardingRequest(
    @SerializedName("end_user_id") val endUserId: String,
    @SerializedName("device_id") val deviceId: String,
    @SerializedName("persona_code") val personaCode: String?,
)

/** `data` of the device-onboarding response: what the device needs in step 4. */
data class OnboardingData(
    @SerializedName("device_serial_number") val deviceSerialNumber: String?,
    @SerializedName("access_token") val accessToken: String?,
    @SerializedName("refresh_token") val refreshToken: String?,
    @SerializedName("token_type") val tokenType: String?,
    @SerializedName("expires_in") val expiresIn: Long?,
    @SerializedName("expires_at") val expiresAt: String?,
    @SerializedName("application_id") val applicationId: String?,
    @SerializedName("end_user_id") val endUserId: String?,
    @SerializedName("device_id") val deviceId: String?,
    @SerializedName("persona_code") val personaCode: String?,
    @SerializedName("mqtt") val mqtt: Mqtt?,
    @SerializedName("voice_url") val voiceUrl: String?,
) {
    data class Mqtt(
        @SerializedName("url") val url: String?,
        @SerializedName("token") val token: String?,
        @SerializedName("environment") val environment: String?,
    )

    val isComplete: Boolean get() = !accessToken.isNullOrBlank()
}

/** Body of POST v1/device-tokens/refresh. */
data class TokenRefreshRequest(
    @SerializedName("application_id") val applicationId: String,
    @SerializedName("refresh_token") val refreshToken: String,
)

/** `data` of the token refresh response: the new device tokens. */
data class TokenRefreshData(
    @SerializedName("device_serial_number") val deviceSerialNumber: String?,
    @SerializedName("access_token") val accessToken: String?,
    @SerializedName("refresh_token") val refreshToken: String?,
    @SerializedName("token_type") val tokenType: String?,
    @SerializedName("expires_in") val expiresIn: Long?,
    @SerializedName("expires_at") val expiresAt: String?,
)
