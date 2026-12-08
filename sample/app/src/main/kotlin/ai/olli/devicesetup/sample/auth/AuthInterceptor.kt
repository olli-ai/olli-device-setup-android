package ai.olli.devicesetup.sample.auth

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds `Authorization: Bearer <accessToken>` of the saved session to every request of the
 * client it is added to (the next platform APIs). No session: the request is sent unchanged.
 */
class AuthInterceptor(private val sessionStore: SessionStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val header = sessionStore.authorizationHeader() ?: return chain.proceed(chain.request())
        return chain.proceed(chain.request().newBuilder().header("Authorization", header).build())
    }
}
