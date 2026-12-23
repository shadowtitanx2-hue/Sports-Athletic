package com.example.network

import com.example.security.AuthAuditTracer
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import okhttp3.Interceptor
import okhttp3.Response
import java.util.UUID
import java.util.concurrent.TimeUnit

fun interface IdTokenProvider {
    fun getIdToken(forceRefresh: Boolean): String?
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

/**
 * OkHttp Interceptor that injects the Firebase Auth ID token into every private API request,
 * adds correlation IDs, and transparently retries once after a forced token refresh on 401.
 */
class FirebaseAuthInterceptor(
    private val tokenProvider: IdTokenProvider = FirebaseIdTokenProvider()
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath
        val isPublicEndpoint = path.contains("/api/v1/public/") || path.endsWith("/api/v1/health")

        val corrId = original.header("X-Correlation-Id")?.takeIf { it.isNotBlank() }
            ?: "corr_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        val builder = original.newBuilder()
            .header("X-Correlation-Id", corrId)
            .header("Accept", "application/json")

        val token = if (!isPublicEndpoint) tokenProvider.getIdToken(false) else null
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }

        val response = chain.proceed(builder.build())
        if (response.code == 401 && !isPublicEndpoint) {
            val refreshed = tokenProvider.getIdToken(true)
            if (!refreshed.isNullOrBlank() && refreshed != token) {
                response.close()
                val retryReq = original.newBuilder()
                    .header("X-Correlation-Id", corrId)
                    .header("Accept", "application/json")
                    .header("Authorization", "Bearer $refreshed")
                    .build()
                return chain.proceed(retryReq)
            }
            AuthAuditTracer.sanitizeText("HTTP_401_${path}", 120)
        }
        return response
    }
}
