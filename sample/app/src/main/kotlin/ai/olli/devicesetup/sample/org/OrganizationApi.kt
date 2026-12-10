package ai.olli.devicesetup.sample.org

import ai.olli.devicesetup.sample.BuildConfig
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
 * → {"code": 1000, "data": {auth_pass, service_uuid, scan_wifi_uuid, auth_uuid, connect_wifi_uuid, aes_key, aes_iv}}
 */
class OrganizationApi(context: Context) {

    /**
     * BLE values from the git-ignored local.properties (`sample.localOrg.*`, see app/build.gradle.kts),
     * used instead of the API for that one organization code. Null when not configured.
     */
    private fun localDeviceSetup(code: String): DeviceSetupConfig? {
        val values = listOf(
            BuildConfig.LOCAL_ORG_CODE, BuildConfig.LOCAL_BLE_AUTH_PASS, BuildConfig.LOCAL_BLE_SERVICE_UUID,
            BuildConfig.LOCAL_BLE_AUTH_UUID, BuildConfig.LOCAL_BLE_SCAN_WIFI_UUID, BuildConfig.LOCAL_BLE_CONNECT_WIFI_UUID,
        )
        if (values.any { it.isBlank() } || !code.equals(BuildConfig.LOCAL_ORG_CODE, ignoreCase = true)) return null
        return DeviceSetupConfig(
            authPass = BuildConfig.LOCAL_BLE_AUTH_PASS,
            serviceUuid = BuildConfig.LOCAL_BLE_SERVICE_UUID,
            authUuid = BuildConfig.LOCAL_BLE_AUTH_UUID,
            scanWifiUuid = BuildConfig.LOCAL_BLE_SCAN_WIFI_UUID,
            connectWifiUuid = BuildConfig.LOCAL_BLE_CONNECT_WIFI_UUID,
            aesKey = BuildConfig.LOCAL_BLE_AES_KEY,
            aesIv = BuildConfig.LOCAL_BLE_AES_IV,
        ).takeIf { it.isComplete }
    }

    private val service = PlatformRetrofit.create(
        context,
        interceptors = arrayOf(AuthInterceptor(SessionStore(context)))
    )
        .create(Service::class.java)

    /** The organization when [code] is valid. Throws [OrganizationException]. */
    suspend fun fetchDeviceSetup(code: String): Organization {
        localDeviceSetup(code)?.let { return Organization(code, config = it) }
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
