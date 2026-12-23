package com.example.network

import com.example.BuildConfig
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

object BackendApiClient {
    @Volatile
    private var overrideBaseUrl: String? = null

    @Volatile
    private var overrideTokenProvider: IdTokenProvider? = null

    @Volatile
    private var cachedBaseUrl: String? = null

    @Volatile
    private var cachedService: BackendApiService? = null

    fun setTestConfiguration(baseUrl: String?, tokenProvider: IdTokenProvider? = null) {
        synchronized(this) {
            overrideBaseUrl = baseUrl?.trim()?.let { if (it.endsWith("/")) it else "$it/" }
            overrideTokenProvider = tokenProvider
            cachedService = null
            cachedBaseUrl = null
        }
    }

    fun resolveBaseUrl(): String {
        val raw = overrideBaseUrl ?: BuildConfig.BACKEND_API_BASE_URL
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    class FallbackInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            try {
                return chain.proceed(request)
            } catch (e: UnknownHostException) {
                val originalUrl = request.url.toString()
                val baseUrl = resolveBaseUrl()
                if (originalUrl.startsWith(baseUrl)) {
                    val pathAndQuery = originalUrl.removePrefix(baseUrl)
                    val fallbackBase = "http://10.0.2.2:3000/"
                    val newUrl = fallbackBase + pathAndQuery
                    val newRequest = request.newBuilder()
                        .url(newUrl)
                        .build()
                    try {
                        return chain.proceed(newRequest)
                    } catch (_: Exception) {
                        throw e
                    }
                }
                throw e
            }
        }
    }

    fun createService(
        baseUrl: String = resolveBaseUrl(),
        tokenProvider: IdTokenProvider = overrideTokenProvider ?: FirebaseIdTokenProvider()
    ): BackendApiService {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
            redactHeader("Authorization")
            redactHeader("Cookie")
        }
        val okHttpBuilder = OkHttpClient.Builder()
            .addInterceptor(FirebaseAuthInterceptor(tokenProvider))
        if (BuildConfig.DEBUG) {
            okHttpBuilder.addInterceptor(FallbackInterceptor())
        }
        val okHttp = okHttpBuilder
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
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
        if (existing != null && cachedBaseUrl == target && overrideTokenProvider == null) {
            return existing
        }
        return synchronized(this) {
            val recheck = cachedService
            if (recheck != null && cachedBaseUrl == target && overrideTokenProvider == null) {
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
