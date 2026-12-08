package ai.olli.devicesetup.sample.auth

import ai.olli.devicesetup.sample.BuildConfig
import android.content.Context

/**
 * Login API of the sample app. Results feed step 4 (OlliSetupInput.accessToken, mqttToken...).
 *
 * The sample uses [FakeAuthApi] until the real endpoints are wired in: replace [AuthApi.create]
 * with an implementation that calls the backend.
 */
interface AuthApi {
    /** Logs in with email and password. Throws [AuthException] when the login is refused. */
    suspend fun loginWithEmail(email: String, password: String): AuthSession

    /** Logs in with the Google ID token from Credential Manager. Throws [AuthException] when refused. */
    suspend fun loginWithGoogle(idToken: String): AuthSession

    companion object {
        /** The real OLLI BuddyOS API (sample.api.baseUrl, staging by default). */
        fun create(context: Context): AuthApi = OlliAuthApi(context.applicationContext, BuildConfig.API_BASE_URL)
    }
}

/**
 * A logged-in user (the `data` of the login response) and the tokens handed to the device in
 * step 4. Optional values may be absent.
 */
data class AuthSession(
    val id: String? = null,
    val username: String? = null,
    val email: String,
    val method: Method,
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresIn: Long? = null,
    val tokenType: String? = null,
    val mqttToken: String? = null,
    val mqttUrl: String? = null,
) {
    /** Value of the `Authorization` header for the platform APIs. */
    val authorizationHeader: String get() = "${tokenType ?: "Bearer"} $accessToken"

    enum class Method { EMAIL, GOOGLE }
}

/** A login refused by the server, or that could not reach it. [message] is shown to the user. */
class AuthException(message: String, cause: Throwable? = null) : Exception(message, cause)
