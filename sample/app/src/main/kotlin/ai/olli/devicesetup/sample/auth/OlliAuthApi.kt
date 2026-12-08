package ai.olli.devicesetup.sample.auth

import ai.olli.devicesetup.sample.net.PlatformRetrofit
import android.content.Context
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.POST
import java.io.IOException

/**
 * OLLI BuddyOS platform login, with Retrofit.
 *
 * POST {baseUrl}/api/user/login  {"email": ..., "password": ...}
 * → {"code": 1000, "message": "success", "data": {"id", "username", "email", "accessToken"}}
 *
 * POST {baseUrl}/api/user/login/google  {"credential": <Google ID token>} → same response
 *
 * Debug builds show the requests in Chucker and the OkHttp Profiler plugin.
 */
class OlliAuthApi(context: Context, baseUrl: String) : AuthApi {

    private val service: OlliPlatformService =
        PlatformRetrofit.create(context, baseUrl).create(OlliPlatformService::class.java)

    override suspend fun loginWithEmail(email: String, password: String): AuthSession =
        call { service.login(LoginRequest(email, password)) }.toSession(AuthSession.Method.EMAIL, fallbackEmail = email)

    override suspend fun loginWithGoogle(idToken: String): AuthSession =
        call { service.loginWithGoogle(GoogleLoginRequest(idToken)) }.toSession(AuthSession.Method.GOOGLE)

    /** Same user data for both login methods. */
    private fun LoginData.toSession(method: AuthSession.Method, fallbackEmail: String = ""): AuthSession {
        val token = accessToken
        if (token.isNullOrBlank()) throw AuthException("Login failed: no access token in the response")
        return AuthSession(
            id = id,
            username = username,
            email = email?.ifBlank { null } ?: fallbackEmail,
            method = method,
            accessToken = token,
        )
    }

    /** Runs a call and returns `data` when `code` is [CODE_SUCCESS]; otherwise throws [AuthException]. */
    private suspend fun <T> call(block: suspend () -> ApiResponse<T>): T {
        val res = try {
            block()
        } catch (e: HttpException) {
            // Error status: the body may still carry {code, message}.
            val body = runCatching { gson.fromJson(e.response()?.errorBody()?.string(), ApiResponse::class.java) }.getOrNull()
            throw AuthException(body?.message?.let { "$it (code ${body.code})" } ?: "Server error (HTTP ${e.code()})", e)
        } catch (e: IOException) {
            throw AuthException("Cannot reach the server: ${e.message ?: e.javaClass.simpleName}", e)
        } catch (e: RuntimeException) {
            throw AuthException("Unexpected server response", e) // e.g. malformed JSON
        }
        if (res.code != CODE_SUCCESS) throw AuthException("${res.message ?: "Request failed"} (code ${res.code})")
        return res.data ?: throw AuthException("Empty response from the server")
    }

    private companion object {
        const val CODE_SUCCESS = 1000
        val gson = Gson()
    }
}

/** Platform endpoints (relative to sample.api.baseUrl). */
interface OlliPlatformService {
    @POST("api/user/login")
    suspend fun login(@Body body: LoginRequest): ApiResponse<LoginData>

    @POST("api/user/login/google")
    suspend fun loginWithGoogle(@Body body: GoogleLoginRequest): ApiResponse<LoginData>
}

/** Envelope of every platform response. */
data class ApiResponse<T>(
    @SerializedName("code") val code: Int?,
    @SerializedName("message") val message: String?,
    @SerializedName("data") val data: T?,
)

data class LoginRequest(
    @SerializedName("email") val email: String,
    @SerializedName("password") val password: String,
)

/** [credential]: the Google ID token from Credential Manager. */
data class GoogleLoginRequest(
    @SerializedName("credential") val credential: String,
)

data class LoginData(
    @SerializedName("id") val id: String?,
    @SerializedName("username") val username: String?,
    @SerializedName("email") val email: String?,
    @SerializedName("accessToken") val accessToken: String?,
)
