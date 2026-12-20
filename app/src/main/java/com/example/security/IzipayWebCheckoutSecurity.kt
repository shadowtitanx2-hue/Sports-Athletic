package com.example.security

import java.net.URI
import java.util.Locale

/**
 * Pure-JVM security utilities for Izipay/MiCuentaWeb URL allowlisting,
 * HTML attribute escaping, WebView navigation restriction, and JS bridge input checks.
 */
object IzipayWebCheckoutSecurity {
    private val ALLOWED_API_HOSTS = setOf("api.micuentaweb.pe")
    private val ALLOWED_CHECKOUT_HOSTS = setOf("static.micuentaweb.pe", "api.micuentaweb.pe")
    private const val MAX_KR_ANSWER_LENGTH = 64_000
    private const val MAX_KR_HASH_LENGTH = 256

    fun isAllowedApiEndpoint(rawUrl: String): Boolean =
        isAllowedHttpsHost(rawUrl, ALLOWED_API_HOSTS)

    fun isAllowedCheckoutUrl(rawUrl: String): Boolean =
        isAllowedHttpsHost(rawUrl, ALLOWED_CHECKOUT_HOSTS)

    fun isAllowedNavigationUrl(rawUrl: String): Boolean =
        isAllowedHttpsHost(rawUrl, ALLOWED_CHECKOUT_HOSTS)

    private fun isAllowedHttpsHost(rawUrl: String, exactHosts: Set<String>): Boolean {
        val clean = rawUrl.trim()
        if (clean.length < 16 || clean.length > 512) return false
        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https") return false
        if (!uri.userInfo.isNullOrBlank()) return false
        return host in exactHosts || host.endsWith(".micuentaweb.pe")
    }

    fun escapeHtmlAttribute(raw: String): String =
        buildString(raw.length) {
            raw.forEach { ch ->
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }

    fun isValidBridgePayload(krAnswer: String?, krHash: String?): Boolean {
        val answer = krAnswer?.trim().orEmpty()
        val hash = krHash?.trim().orEmpty()
        if (answer.isEmpty() || answer.length > MAX_KR_ANSWER_LENGTH) return false
        if (hash.length < 16 || hash.length > MAX_KR_HASH_LENGTH) return false
        return answer.startsWith("{") && answer.endsWith("}") &&
            hash.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }
}
