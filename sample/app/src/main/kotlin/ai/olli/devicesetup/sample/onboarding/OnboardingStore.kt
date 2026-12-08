package ai.olli.devicesetup.sample.onboarding

import android.content.Context
import androidx.core.content.edit
import com.google.gson.Gson
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * The device onboarding result (whole `data`), kept until logout. When its access token expires the
 * app refreshes it ([updateTokens]); only a refused refresh removes it ([expire]). Feeds step 4.
 */
class OnboardingStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("onboarding", Context.MODE_PRIVATE)

    /** The saved onboarding (even with an expired access token: Main refreshes it), or null. */
    fun load(): OnboardingData? =
        runCatching { gson.fromJson(prefs.getString(K_DATA, null), OnboardingData::class.java) }
            .getOrNull()?.takeIf { it.isComplete }

    /** Saves the new tokens of a refresh; the other onboarding values are kept. Returns the result. */
    fun updateTokens(t: TokenRefreshData): OnboardingData? {
        val old = load() ?: return null
        val updated = old.copy(
            accessToken = t.accessToken ?: old.accessToken,
            refreshToken = t.refreshToken ?: old.refreshToken,
            tokenType = t.tokenType ?: old.tokenType,
            expiresIn = t.expiresIn ?: old.expiresIn,
            expiresAt = t.expiresAt ?: old.expiresAt,
            deviceSerialNumber = t.deviceSerialNumber ?: old.deviceSerialNumber,
        )
        save(updated)
        return updated
    }

    /**
     * When the access token expires (epoch ms): `expires_at`, else save time + `expires_in`;
     * null when the response gave neither.
     */
    fun expiryMillis(): Long? {
        val data = runCatching { gson.fromJson(prefs.getString(K_DATA, null), OnboardingData::class.java) }.getOrNull()
            ?: return null
        data.expiresAt?.let(::parseIso8601)?.let { return it }
        val savedAt = prefs.getLong(K_SAVED_AT, 0L).takeIf { it > 0 } ?: return null
        return data.expiresIn?.let { savedAt + it * 1000 }
    }

    fun save(data: OnboardingData) = prefs.edit {
        putString(K_DATA, gson.toJson(data))
        putLong(K_SAVED_AT, System.currentTimeMillis())
    }

    fun clear() = prefs.edit { clear() }

    /** Removes an onboarding whose tokens cannot be refreshed, and remembers why, for the onboarding screen. */
    fun expire() = prefs.edit {
        clear()
        putBoolean(K_EXPIRED, true)
    }

    /** True once after [expire]: the onboarding screen tells the user the tokens expired. */
    fun consumeExpiredNotice(): Boolean {
        val expired = prefs.getBoolean(K_EXPIRED, false)
        if (expired) prefs.edit { remove(K_EXPIRED) }
        return expired
    }

    private companion object {
        const val K_DATA = "data"
        const val K_SAVED_AT = "saved_at"
        const val K_EXPIRED = "expired"
        val gson = Gson()

        /** "2026-12-09T13:00:00Z", with or without fractional seconds / a "+07:00" offset (API 24: no java.time). */
        val ISO_PATTERNS = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
        )

        fun parseIso8601(value: String): Long? {
            // Keep 3 fraction digits at most (SimpleDateFormat reads "SSS" as milliseconds).
            val text = value.trim().replace(Regex("""(\.\d{3})\d+"""), "$1")
            for (pattern in ISO_PATTERNS) {
                val format = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC") // no offset in the text: UTC
                    isLenient = false
                }
                try {
                    return format.parse(text)?.time
                } catch (_: ParseException) {
                }
            }
            return null
        }
    }
}
