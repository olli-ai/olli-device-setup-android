package ai.olli.devicesetup.sample.net

import ai.olli.devicesetup.sample.BuildConfig
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Debug builds, Android 13+: asks for the notification permission once, so Chucker can show its
 * "Recording HTTP activity" notification (it declares POST_NOTIFICATIONS but never asks for it).
 */
object DebugNotifications {
    private const val REQUEST_CODE = 4242

    fun requestIfNeeded(activity: Activity) {
        if (!BuildConfig.DEBUG || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED) return
        ActivityCompat.requestPermissions(activity, arrayOf(permission), REQUEST_CODE)
    }
}
