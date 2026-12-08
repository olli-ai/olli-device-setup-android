package ai.olli.devicesetup.sample.onboarding

import ai.olli.devicesetup.sample.auth.ApiResponse
import ai.olli.devicesetup.sample.auth.AuthInterceptor
import ai.olli.devicesetup.sample.auth.SessionStore
import ai.olli.devicesetup.sample.net.PlatformRetrofit
import android.content.Context
import com.google.gson.Gson
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path
import java.io.IOException

/**
 * POST {baseUrl}/api/organizations/{orgCode}/applications/{applicationId}/device-onboarding
 * (Authorization: Bearer <accessToken of the user>)
 * {"end_user_id", "device_id", "persona_code"?} → [OnboardingData]
 */
class OnboardingApi(context: Context) {

    private val service = PlatformRetrofit.create(context, interceptors = arrayOf(AuthInterceptor(SessionStore(context))))
        .create(Service::class.java)

    /** No user Authorization header: the refresh token is the credential. */
    private val tokenService = PlatformRetrofit.create(context).create(TokenService::class.java)

    /**
     * POST {baseUrl}/v1/device-tokens/refresh  {"application_id", "refresh_token"} → new device tokens.
     * Throws [OnboardingException]; [OnboardingException.rejected] when the server refuses the refresh
     * token (the user must onboard again), false for network / server errors (retry later).
     */
    suspend fun refreshTokens(applicationId: String, refreshToken: String): TokenRefreshData {
        val res = try {
            tokenService.refresh(TokenRefreshRequest(applicationId, refreshToken))
        } catch (e: HttpException) {
            val body = runCatching { gson.fromJson(e.response()?.errorBody()?.string(), ApiResponse::class.java) }.getOrNull()
            val message = body?.message ?: "HTTP ${e.code()}"
            throw OnboardingException("Token refresh failed: $message", e, rejected = e.code() in 400..499)
        } catch (e: IOException) {
            throw OnboardingException("Cannot reach the server: ${e.message ?: e.javaClass.simpleName}", e)
        } catch (e: RuntimeException) {
            throw OnboardingException("Unexpected server response", e)
        }
        // The response has no "code": success = HTTP 2xx with a new access token.
        val data = res.data
        if (res.code != null && res.code != CODE_SUCCESS) {
            throw OnboardingException("Token refresh failed: ${res.message} (code ${res.code})", rejected = true)
        }
        if (data == null || data.accessToken.isNullOrBlank()) throw OnboardingException("Token refresh failed: no access token")
        return data
    }

    /** Throws [OnboardingException] with a message for the user. */
    suspend fun onboard(orgCode: String, applicationId: String, request: OnboardingRequest): OnboardingData {
        val res = try {
            service.onboard(orgCode, applicationId, request)
        } catch (e: HttpException) {
            // e.g. 400 (invalid id, or no persona) / 404: the body may still carry {code, message}.
            val body = runCatching { gson.fromJson(e.response()?.errorBody()?.string(), ApiResponse::class.java) }.getOrNull()
            throw OnboardingException(body?.message?.let { "$it (code ${body.code})" } ?: "Server error (HTTP ${e.code()})", e)
        } catch (e: IOException) {
            throw OnboardingException("Cannot reach the server: ${e.message ?: e.javaClass.simpleName}", e)
        } catch (e: RuntimeException) {
            throw OnboardingException("Unexpected server response", e)
        }
        val data = res.data
        if (res.code != CODE_SUCCESS) throw OnboardingException("${res.message ?: "Request failed"} (code ${res.code})")
        if (data == null || !data.isComplete) throw OnboardingException("Incomplete response: no access token")
        return data
    }

    private interface Service {
        @POST("api/organizations/{orgCode}/applications/{applicationId}/device-onboarding")
        suspend fun onboard(
            @Path("orgCode") orgCode: String,
            @Path("applicationId") applicationId: String,
            @Body body: OnboardingRequest,
        ): ApiResponse<OnboardingData>
    }

    private interface TokenService {
        @POST("v1/device-tokens/refresh")
        suspend fun refresh(@Body body: TokenRefreshRequest): ApiResponse<TokenRefreshData>
    }

    private companion object {
        const val CODE_SUCCESS = 1000
        val gson = Gson()
    }
}

/** [rejected]: the server refused the request itself (not a network / server failure). */
class OnboardingException(message: String, cause: Throwable? = null, val rejected: Boolean = false) : Exception(message, cause)
