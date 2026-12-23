package com.example.network

import com.example.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

object BackendApiClient {
    @Volatile
    private var overrideBaseUrl: String? = null

    @Volatile
    private var overrideTokenProvider: IdTokenProvider? = null

    @Volatile
    private var overrideAppCheckTokenProvider: AppCheckTokenProvider? = null

    @Volatile
    private var cachedBaseUrl: String? = null

    @Volatile
    private var cachedService: BackendApiService? = null

    fun setTestConfiguration(
        baseUrl: String?,
        tokenProvider: IdTokenProvider? = null,
        appCheckTokenProvider: AppCheckTokenProvider? = null
    ) {
        synchronized(this) {
            overrideBaseUrl = baseUrl?.trim()?.let { if (it.endsWith("/")) it else "$it/" }
            overrideTokenProvider = tokenProvider
            overrideAppCheckTokenProvider = appCheckTokenProvider
            cachedService = null
            cachedBaseUrl = null
        }
    }

    internal fun normalizeRetrofitBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val withSlash = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        val parsed = withSlash.toHttpUrlOrNull() ?: return withSlash
        return if (parsed.encodedPath.equals("/api/v1/", ignoreCase = true)) {
            parsed.newBuilder().encodedPath("/").build().toString()
        } else {
            withSlash
        }
    }

    fun resolveBaseUrl(): String {
        val raw = overrideBaseUrl ?: BuildConfig.BACKEND_API_BASE_URL
        return normalizeRetrofitBaseUrl(raw)
    }

    fun createService(
        baseUrl: String = resolveBaseUrl(),
        tokenProvider: IdTokenProvider = overrideTokenProvider ?: FirebaseIdTokenProvider(),
        appCheckTokenProvider: AppCheckTokenProvider = overrideAppCheckTokenProvider ?: FirebaseAppCheckTokenProvider(),
        allowLoopback: Boolean = BuildConfig.DEBUG
    ): BackendApiService {
        val normalized = normalizeRetrofitBaseUrl(baseUrl)
        val parsedUrl = normalized.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("BACKEND_API_BASE_URL inválida: $normalized")
        if (!isSecureTransport(parsedUrl, allowLoopback)) {
            throw IllegalArgumentException(
                if (allowLoopback) {
                    "BACKEND_API_BASE_URL debe usar HTTPS (solo loopback o destino LAN configurado en depuración)."
                } else {
                    "BACKEND_API_BASE_URL debe usar HTTPS estrictamente en compilaciones de producción."
                }
            )
        }

        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
            redactHeader("Authorization")
            redactHeader("Cookie")
            redactHeader(FirebaseAuthInterceptor.APP_CHECK_HEADER)
        }
        val okHttp = OkHttpClient.Builder()
            .addInterceptor(FirebaseAuthInterceptor(tokenProvider, appCheckTokenProvider, allowLoopback))
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(65, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .callTimeout(75, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(MoshiProvider.moshi))
            .build()
            .create(BackendApiService::class.java)
    }

    fun service(): BackendApiService {
        val target = resolveBaseUrl()
        val existing = cachedService
        if (existing != null && cachedBaseUrl == target && overrideTokenProvider == null && overrideAppCheckTokenProvider == null) {
            return existing
        }
        return synchronized(this) {
            val recheck = cachedService
            if (recheck != null && cachedBaseUrl == target && overrideTokenProvider == null && overrideAppCheckTokenProvider == null) {
                recheck
            } else {
                createService(target).also {
                    cachedBaseUrl = target
                    cachedService = it
                }
            }
        }
    }
}
