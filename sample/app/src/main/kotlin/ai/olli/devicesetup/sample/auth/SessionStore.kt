package ai.olli.devicesetup.sample.auth

import android.content.Context
import androidx.core.content.edit

/**
 * Keeps the logged-in session between launches, so the app opens without logging in again.
 * Use [load] (or [authorizationHeader] / [AuthInterceptor]) to call the next APIs.
 *
 * Storage (plain SharedPreferences: this is a sample app;
 * a production app should encrypt the tokens, e.g. with a Keystore key).
 */
class SessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("auth_session", Context.MODE_PRIVATE)

    fun load(): AuthSession? {
        val accessToken = prefs.getString(K_ACCESS, null) ?: return null
        return AuthSession(
            id = prefs.getString(K_ID, null),
            username = prefs.getString(K_USERNAME, null),
            email = prefs.getString(K_EMAIL, "").orEmpty(),
            method = runCatching { AuthSession.Method.valueOf(prefs.getString(K_METHOD, "").orEmpty()) }
                .getOrDefault(AuthSession.Method.EMAIL),
            accessToken = accessToken,
            refreshToken = prefs.getString(K_REFRESH, null),
            expiresIn = if (prefs.contains(K_EXPIRES)) prefs.getLong(K_EXPIRES, 0) else null,
            tokenType = prefs.getString(K_TYPE, null),
            mqttToken = prefs.getString(K_MQTT, null),
            mqttUrl = prefs.getString(K_MQTT_URL, null),
        )
    }

    fun save(s: AuthSession) = prefs.edit {
        clear()
        s.id?.let { putString(K_ID, it) }
        s.username?.let { putString(K_USERNAME, it) }
        putString(K_EMAIL, s.email)
        putString(K_METHOD, s.method.name)
        putString(K_ACCESS, s.accessToken)
        s.refreshToken?.let { putString(K_REFRESH, it) }
        s.expiresIn?.let { putLong(K_EXPIRES, it) }
        s.tokenType?.let { putString(K_TYPE, it) }
        s.mqttToken?.let { putString(K_MQTT, it) }
        s.mqttUrl?.let { putString(K_MQTT_URL, it) }
    }

    fun clear() = prefs.edit { clear() }

    val isLoggedIn: Boolean get() = prefs.contains(K_ACCESS)

    /** Access token of the saved session, or null when logged out. */
    fun accessToken(): String? = prefs.getString(K_ACCESS, null)

    /** `Authorization` header value ("Bearer <accessToken>"), or null when logged out. */
    fun authorizationHeader(): String? = load()?.authorizationHeader

    private companion object {
        const val K_ID = "id"
        const val K_USERNAME = "username"
        const val K_EMAIL = "email"
        const val K_METHOD = "method"
        const val K_ACCESS = "access_token"
        const val K_REFRESH = "refresh_token"
        const val K_EXPIRES = "expires_in"
        const val K_TYPE = "token_type"
        const val K_MQTT = "mqtt_token"
        const val K_MQTT_URL = "mqtt_url"
    }
}
