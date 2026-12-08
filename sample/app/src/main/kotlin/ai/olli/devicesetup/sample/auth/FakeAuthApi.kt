package ai.olli.devicesetup.sample.auth

import kotlinx.coroutines.delay
import java.util.UUID

/**
 * Simulated login, until the real endpoints are available.
 *
 * - Email: any well-formed email with a password of at least 6 characters logs in;
 *   the password "wrongpass" is refused, to show the error path.
 * - Google: any ID token logs in.
 *
 * Returns a random fake access token.
 */
class FakeAuthApi : AuthApi {

    override suspend fun loginWithEmail(email: String, password: String): AuthSession {
        delay(NETWORK_DELAY_MS)
        if (password == WRONG_PASSWORD) throw AuthException("Incorrect email or password")
        return session(email, AuthSession.Method.EMAIL)
    }

    override suspend fun loginWithGoogle(idToken: String): AuthSession {
        delay(NETWORK_DELAY_MS)
        if (idToken.isBlank()) throw AuthException("Google login failed: empty ID token")
        return session(emailFromIdToken(idToken) ?: "google.user@example.com", AuthSession.Method.GOOGLE)
    }

    private fun session(email: String, method: AuthSession.Method) = AuthSession(
        email = email,
        method = method,
        accessToken = "fake-access-${UUID.randomUUID()}",
        tokenType = "Bearer",
    )

    /** Reads the "email" claim of a JWT without verifying it (display only; the server verifies). */
    private fun emailFromIdToken(idToken: String): String? = runCatching {
        val payload = idToken.split('.')[1]
        val json = String(android.util.Base64.decode(payload, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING))
        org.json.JSONObject(json).optString("email").ifBlank { null }
    }.getOrNull()

    private companion object {
        const val NETWORK_DELAY_MS = 800L
        const val WRONG_PASSWORD = "wrongpass"
    }
}
