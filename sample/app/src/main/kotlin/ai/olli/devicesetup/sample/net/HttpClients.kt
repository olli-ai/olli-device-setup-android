package ai.olli.devicesetup.sample.net

import ai.olli.devicesetup.sample.BuildConfig
import android.content.Context
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.ChuckerInterceptor
import com.chuckerteam.chucker.api.RetentionManager
import com.localebro.okhttpprofiler.OkHttpProfilerInterceptor
import okhttp3.OkHttpClient

/** OkHttp clients of the sample app. */
object HttpClients {

    /**
     * Debug builds only: Chucker (notification / "HTTP inspector") and the OkHttp Profiler plugin
     * show every request of this client. Release builds add nothing.
     */
    fun OkHttpClient.Builder.addDebugInterceptors(context: Context): OkHttpClient.Builder = apply {
        if (!BuildConfig.DEBUG) return@apply
        val app = context.applicationContext
        addInterceptor(
            ChuckerInterceptor.Builder(app)
                .collector(ChuckerCollector(app, showNotification = true, retentionPeriod = RetentionManager.Period.ONE_DAY))
                .alwaysReadResponseBody(true)
                .build()
        )
        addInterceptor(OkHttpProfilerInterceptor())
    }
}
