package ai.olli.devicesetup.sample.org

import android.content.Context
import androidx.core.content.edit
import com.google.gson.Gson

/** The validated organization (code + BLE values), kept until logout. */
class OrganizationStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("organization", Context.MODE_PRIVATE)

    fun load(): Organization? {
        val code = prefs.getString(K_CODE, null) ?: return null
        val config = runCatching { gson.fromJson(prefs.getString(K_CONFIG, null), DeviceSetupConfig::class.java) }
            .getOrNull()?.takeIf { it.isComplete } ?: return null
        return Organization(code, config)
    }

    fun save(org: Organization) = prefs.edit {
        putString(K_CODE, org.code)
        putString(K_CONFIG, gson.toJson(org.config))
    }

    fun clear() = prefs.edit { clear() }

    private companion object {
        const val K_CODE = "code"
        const val K_CONFIG = "device_setup"
        val gson = Gson()
    }
}
