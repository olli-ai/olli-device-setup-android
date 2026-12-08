package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliConfig
import ai.olli.devicesetup.OlliDeviceSetup
import ai.olli.devicesetup.OlliLogEntry
import ai.olli.devicesetup.sample.net.DeviceTrafficLogger
import ai.olli.devicesetup.sample.net.HttpClients.addDebugInterceptors
import android.app.Application
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient

class SampleApp : Application() {
    /** Receives the SDK log entries (main thread); MainActivity shows them in the Log box. */
    var sdkLogSink: ((OlliLogEntry) -> Unit)? = null

    /** Receives the device HTTP exchanges of the WIFI flow (main thread); MainActivity shows them. */
    var deviceTrafficSink: ((String) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        val config = OlliConfig.Builder()
            .debug(BuildConfig.DEBUG)
            // Every stage of every step (also in release builds): shows where a setup stops.
            .logListener { entry -> sdkLogSink?.invoke(entry) }
        // Wifi-mode requests to the device (GET/POST /wifi-manager...) go through this client: the Log
        // box shows each request / response (also in release); debug builds add Chucker ("HTTP
        // inspector") and the OkHttp Profiler plugin.
        config.okHttpClient(
            OkHttpClient.Builder()
                .addInterceptor(DeviceTrafficLogger { line -> main.post { deviceTrafficSink?.invoke(line) } })
                .addDebugInterceptors(this)
                .build()
        )
        OlliDeviceSetup.init(this, config.build())
    }
}
