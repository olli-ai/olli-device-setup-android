package ai.olli.devicesetup.sample.org

import ai.olli.devicesetup.sample.auth.ApiResponse
import ai.olli.devicesetup.sample.auth.AuthInterceptor
import ai.olli.devicesetup.sample.auth.SessionStore
import ai.olli.devicesetup.sample.net.PlatformRetrofit
import android.content.Context
import retrofit2.HttpException
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.IOException

/**
 * GET {baseUrl}/api/organizations/{code}/device-setup  (Authorization: Bearer <accessToken>)
 * → {"code": 1000, "data": {auth_pass, service_uuid, scan_wifi_uuid, auth_uuid, connect_wifi_uuid}}
 */
class OrganizationApi(context: Context) {

    private val service = PlatformRetrofit.create(
        context,
        interceptors = arrayOf(AuthInterceptor(SessionStore(context)))
    )
        .create(Service::class.java)

    /** The organization when [code] is valid. Throws [OrganizationException]. */
    suspend fun fetchDeviceSetup(code: String): Organization {
        if (code == "HMT") {
            return Organization(
                code, config = DeviceSetupConfig(
                    authPass = "olli-ai2023",
                    serviceUuid = "276fb4e4-8b71-11ef-183d-b25737277ce0",
                    authUuid = "276fb4e4-8b71-11ef-183d-b25737277ce2",
                    scanWifiUuid = "276fb4e4-8b71-11ef-183d-b25737277ce1",
                    connectWifiUuid = "276fb4e4-8b71-11ef-183d-b25737277ce3"
                )
            )
        } else {
            val res = try {
                service.deviceSetup(code)
            } catch (e: HttpException) {
                throw OrganizationException(
                    OrganizationException.Reason.INVALID_CODE,
                    "HTTP ${e.code()}",
                    e
                )
            } catch (e: IOException) {
                throw OrganizationException(
                    OrganizationException.Reason.NETWORK,
                    e.message ?: e.javaClass.simpleName,
                    e
                )
            } catch (e: RuntimeException) {
                throw OrganizationException(
                    OrganizationException.Reason.INVALID_CODE,
                    "Unexpected server response",
                    e
                )
            }
            val config = res.data
            if (res.code != CODE_SUCCESS || config == null || !config.isComplete) {
                throw OrganizationException(
                    OrganizationException.Reason.INVALID_CODE,
                    "${res.message} (code ${res.code})"
                )
            }
            return Organization(code, config)
        }
    }

    private interface Service {
        @GET("api/organizations/{code}/device-setup")
        suspend fun deviceSetup(@Path("code") code: String): ApiResponse<DeviceSetupConfig>
    }

    private companion object {
        const val CODE_SUCCESS = 1000
    }
}

class OrganizationException(val reason: Reason, detail: String, cause: Throwable? = null) :
    Exception(detail, cause) {
    enum class Reason { INVALID_CODE, NETWORK }
}
