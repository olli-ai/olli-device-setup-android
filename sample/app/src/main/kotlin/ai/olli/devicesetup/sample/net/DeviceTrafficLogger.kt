package ai.olli.devicesetup.sample.net

import okhttp3.Interceptor
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * WIFI (AP) mode: every HTTP exchange between the SDK and the device (GET/POST /wifi-manager...),
 * with method, URL, body and status, sent to [sink] (the Log box). Secrets in JSON bodies are
 * hidden ([Redact.json]). Also in release builds, so a field report shows what was exchanged.
 */
class DeviceTrafficLogger(private val sink: (String) -> Unit) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val body = request.body?.let { b ->
            runCatching { Buffer().also(b::writeTo).readString(StandardCharsets.UTF_8) }.getOrNull()
        }
        sink(buildString {
            append("→ HTTP ${request.method} ${request.url}")
            if (!body.isNullOrEmpty()) append("\n   body: ").append(Redact.json(body.take(MAX_BODY)))
        })
        val started = System.nanoTime()
        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            sink("← HTTP ${request.method} ${request.url} failed: ${e.javaClass.simpleName}: ${e.message}")
            throw e
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        val responseBody = runCatching { response.peekBody(MAX_BODY.toLong()).string() }.getOrNull()
        sink(buildString {
            append("← HTTP ${response.code} ${response.message} (${ms} ms) ${request.url.encodedPath}")
            if (!responseBody.isNullOrEmpty()) append("\n   body: ").append(Redact.json(responseBody))
        })
        return response
    }

    private companion object {
        const val MAX_BODY = 8_000
    }
}
