package ai.olli.devicesetup.sample

import ai.olli.devicesetup.sample.auth.SessionStore
import ai.olli.devicesetup.sample.onboarding.OnboardingStore
import ai.olli.devicesetup.sample.org.OrganizationStore
import android.app.Activity
import android.content.Context
import android.content.Intent

/**
 * Which screen the app shows: Login (no session) → Organization (no validated organization code)
 * → Onboarding (device not onboarded) → Main. Every screen sends the user here when its precondition is missing.
 */
object AppRoute {
    fun screenFor(context: Context): Class<out Activity> = when {
        SessionStore(context).load() == null -> LoginActivity::class.java
        OrganizationStore(context).load() == null -> OrganizationActivity::class.java
        OnboardingStore(context).load() == null -> OnboardingActivity::class.java
        else -> MainActivity::class.java
    }

    /** Opens the screen for the current state as the only screen of the task, and closes [from]. */
    fun go(from: Activity) {
        from.startActivity(
            Intent(from, screenFor(from)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        from.finish()
    }
}
