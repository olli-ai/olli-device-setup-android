package ai.olli.devicesetup.sample.net

import ai.olli.devicesetup.sample.BuildConfig
import ai.olli.devicesetup.sample.net.HttpClients.addDebugInterceptors
import android.content.Context
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** Retrofit for the OLLI BuddyOS platform API (sample.api.baseUrl), with the debug inspectors. */
object PlatformRetrofit {
    fun create(
        context: Context,
        baseUrl: String = BuildConfig.API_BASE_URL,
        vararg interceptors: Interceptor,
    ): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl.trimEnd('/') + "/")
        .client(
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .apply { interceptors.forEach(::addInterceptor) }
                .addDebugInterceptors(context) // last: Chucker shows the final request (with Authorization)
                .build()
        )
        .addConverterFactory(GsonConverterFactory.create())
        .build()
}
