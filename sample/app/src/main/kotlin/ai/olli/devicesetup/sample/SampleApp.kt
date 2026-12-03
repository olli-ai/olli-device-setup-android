package ai.olli.devicesetup.sample

import ai.olli.devicesetup.OlliConfig
import ai.olli.devicesetup.OlliDeviceSetup
import ai.olli.devicesetup.OlliLogEntry
import android.app.Application
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.ChuckerInterceptor
import com.chuckerteam.chucker.api.RetentionManager
import com.localebro.okhttpprofiler.OkHttpProfilerInterceptor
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
            config.okHttpClient(
                OkHttpClient.Builder()
                    .addInterceptor(
                        ChuckerInterceptor.Builder(this)
                            .collector(ChuckerCollector(this, showNotification = true, retentionPeriod = RetentionManager.Period.ONE_DAY))
                            .alwaysReadResponseBody(true)
                            .build()
                    )
                    .addInterceptor(OkHttpProfilerInterceptor())
                    .build()
            )
        }
        OlliDeviceSetup.init(this, config.build())
    }
}
