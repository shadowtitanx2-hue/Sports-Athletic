package com.example.network

import com.example.BuildConfig
import com.example.security.AuthAuditTracer
import com.google.android.gms.tasks.Tasks
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

fun interface IdTokenProvider {
    fun getIdToken(forceRefresh: Boolean): String?
}

fun interface AppCheckTokenProvider {
    fun getAppCheckToken(forceRefresh: Boolean): String?
}

class FirebaseIdTokenProvider(
    private val authProvider: () -> FirebaseAuth? = { runCatching { FirebaseAuth.getInstance() }.getOrNull() }
) : IdTokenProvider {
    override fun getIdToken(forceRefresh: Boolean): String? {
        val user = runCatching { authProvider()?.currentUser }.getOrNull() ?: return null
        return runCatching {
            Tasks.await(user.getIdToken(forceRefresh), 8, TimeUnit.SECONDS)?.token
        }.getOrNull()
    }
}

class FirebaseAppCheckTokenProvider(
    private val appCheckProvider: () -> FirebaseAppCheck? = { runCatching { FirebaseAppCheck.getInstance() }.getOrNull() }
) : AppCheckTokenProvider {
    override fun getAppCheckToken(forceRefresh: Boolean): String? {
        val appCheck = runCatching { appCheckProvider() }.getOrNull() ?: return null
        return runCatching {
            Tasks.await(appCheck.getAppCheckToken(forceRefresh), 5, TimeUnit.SECONDS)?.token
        }.getOrNull()
    }
}

private fun isConfiguredDebugHttpTarget(url: HttpUrl): Boolean {
    if (!BuildConfig.DEBUG) return false
    val configured = BuildConfig.BACKEND_API_BASE_URL.trim().toHttpUrlOrNull() ?: return false
    if (configured.scheme != "http" || url.scheme != "http") return false
    return url.host.equals(configured.host, ignoreCase = true) && url.port == configured.port
}

/**
 * Allows HTTPS unconditionally, or HTTP strictly on loopback hosts / configured debug LAN target
 * ONLY when [allowLoopback] and [allowDebugLanTarget] are enabled (debug/local test builds).
 * Release builds strictly require HTTPS.
 */
fun isSecureTransport(
    url: HttpUrl,
    allowLoopback: Boolean = BuildConfig.DEBUG,
    allowDebugLanTarget: Boolean = allowLoopback && BuildConfig.DEBUG
): Boolean {
    if (url.isHttps) return true
    if (url.scheme != "http") return false
    val host = url.host.lowercase()
    if (allowLoopback && (host == "127.0.0.1" || host == "localhost" || host == "::1" || host == "[::1]")) {
        return true
    }
    return allowDebugLanTarget && isConfiguredDebugHttpTarget(url)
}

internal fun isPublicApiPath(encodedPath: String): Boolean {
    if (encodedPath.contains("..") || encodedPath.contains("%2e", ignoreCase = true)) return false
    val normalized = if (encodedPath.length > 1) encodedPath.trimEnd('/') else encodedPath
    return normalized == "/api/v1/health" || normalized.startsWith("/api/v1/public/")
}

/**
 * OkHttp Interceptor that injects the Firebase Auth ID token and Firebase App Check token
 * into every private API request over secure transport, adds correlation IDs, and
 * transparently retries once after a forced ID token refresh on 401.
 */
class FirebaseAuthInterceptor(
    private val tokenProvider: IdTokenProvider = FirebaseIdTokenProvider(),
    private val appCheckTokenProvider: AppCheckTokenProvider = FirebaseAppCheckTokenProvider(),
    private val allowLoopback: Boolean = BuildConfig.DEBUG
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath
        val isPublicEndpoint = isPublicApiPath(path)

        if (!isSecureTransport(original.url, allowLoopback)) {
            throw IOException("Insecure cleartext transport blocked for ${original.url.host}")
        }

        val corrId = original.header("X-Correlation-Id")?.takeIf { it.isNotBlank() }
            ?: "corr_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        val builder = original.newBuilder()
            .header("X-Correlation-Id", corrId)
            .header("Accept", "application/json")

        val token = if (!isPublicEndpoint) tokenProvider.getIdToken(false) else null
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }

        val appCheckToken = if (!isPublicEndpoint) appCheckTokenProvider.getAppCheckToken(false) else null
        if (!appCheckToken.isNullOrBlank()) {
            builder.header(APP_CHECK_HEADER, appCheckToken)
        }

        val response = chain.proceed(builder.build())
        if (response.code == 401 && !isPublicEndpoint) {
            val refreshed = tokenProvider.getIdToken(true)
            if (!refreshed.isNullOrBlank() && refreshed != token) {
                response.close()
                val retryBuilder = original.newBuilder()
                    .header("X-Correlation-Id", corrId)
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer $refreshed")
                val refreshedAppCheck = appCheckTokenProvider.getAppCheckToken(false)
                if (!refreshedAppCheck.isNullOrBlank()) {
                    retryBuilder.header(APP_CHECK_HEADER, refreshedAppCheck)
                }
                return chain.proceed(retryBuilder.build())
            }
            AuthAuditTracer.sanitizeText("HTTP_401_${path}", 120)
        }
        return response
    }

    companion object {
        const val APP_CHECK_HEADER = "X-Firebase-AppCheck"
    }
}
