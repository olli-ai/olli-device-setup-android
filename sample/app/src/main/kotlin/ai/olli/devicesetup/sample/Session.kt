package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliDeviceSetup
import ai.olli.devicesetup.sample.auth.AuthSession
import ai.olli.devicesetup.sample.auth.GoogleSignIn
import ai.olli.devicesetup.sample.auth.SessionStore
import ai.olli.devicesetup.sample.onboarding.OnboardingStore
import ai.olli.devicesetup.sample.org.OrganizationStore
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Logout and the account label, shared by the screens after login. */
object Session {
    /** "Logged in as username (email)", or null when logged out. */
    fun accountLabel(context: Context): String? = SessionStore(context).load()?.let {
        context.getString(R.string.logged_in_as, it.username?.let { u -> "$u (${it.email})" } ?: it.email)
    }

    /** Closes the device connection, forgets the session and the organization, opens the login screen. */
    fun logout(activity: ComponentActivity) {
        val sessions = SessionStore(activity)
        val wasGoogle = sessions.load()?.method == AuthSession.Method.GOOGLE
        OlliDeviceSetup.disconnect()
        sessions.clear()
        OrganizationStore(activity).clear()
        OnboardingStore(activity).clear()
        activity.lifecycleScope.launch {
            // Clears the Google account choice so the next login shows the picker again.
            if (wasGoogle && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) {
                GoogleSignIn(activity, BuildConfig.GOOGLE_WEB_CLIENT_ID).signOut()
            }
            AppRoute.go(activity)
        }
    }
}
