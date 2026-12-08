package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliConfig
import ai.olli.devicesetup.OlliDeviceSetup
import ai.olli.devicesetup.OlliLogEntry
import ai.olli.devicesetup.sample.net.HttpClients.addDebugInterceptors
import android.app.Application
import okhttp3.OkHttpClient

class SampleApp : Application() {
    /** Receives the SDK log entries (main thread); MainActivity shows them in the Log box. */
    var sdkLogSink: ((OlliLogEntry) -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        val config = OlliConfig.Builder()
            .debug(BuildConfig.DEBUG)
            // Every stage of every step (also in release builds): shows where a setup stops.
            .logListener { entry -> sdkLogSink?.invoke(entry) }
        if (BuildConfig.DEBUG) {
            // Wifi-mode requests to the device (GET/POST /wifi-manager...) go through this client:
            // open Chucker (notification or "HTTP inspector") or the OkHttp Profiler plugin to see them.
            config.okHttpClient(OkHttpClient.Builder().addDebugInterceptors(this).build())
        }
        OlliDeviceSetup.init(this, config.build())
    }
}
