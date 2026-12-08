package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliDeviceSetup
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shares the Log box with another app (mail, chat, Drive...): a .txt file through FileProvider,
 * with a header (app / SDK / device), plus the text itself when it is short enough for chat apps.
 */
object LogShare {
    private const val MAX_INLINE_CHARS = 50_000

    fun share(activity: Activity, log: CharSequence) {
        if (log.isBlank()) {
            Toast.makeText(activity, R.string.log_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val now = Date()
        val header = buildString {
            appendLine("${activity.getString(R.string.app_name)} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("SDK ${OlliDeviceSetup.version}")
            appendLine("Device ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Exported ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(now)}")
            appendLine("----")
        }
        val content = header + log

        // One file at a time: older exports are removed.
        val dir = File(activity.cacheDir, "logs").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "buddyos-setup-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now)}.txt")
        file.writeText(content)
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)

        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            if (content.length <= MAX_INLINE_CHARS) putExtra(Intent.EXTRA_TEXT, content)
            clipData = ClipData.newRawUri(file.name, uri) // grants the read permission to the chosen app
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(Intent.createChooser(send, activity.getString(R.string.share_log_title)))
    }
}
