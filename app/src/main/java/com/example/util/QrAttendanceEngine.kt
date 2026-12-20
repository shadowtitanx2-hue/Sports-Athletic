package com.example.util

import com.example.model.AttendanceQrToken
import com.example.model.QrCheckInPayload
import java.security.SecureRandom

/**
 * Pure deterministic helper for Phase 12 temporary QR attendance tokens.
 * Payloads carry ZERO student PII (only version, sessionId, and opaque tokenId).
 */
object QrAttendanceEngine {
    const val PAYLOAD_PREFIX = "SALQR"
    const val PAYLOAD_VERSION = "v1"
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val TOKEN_REGEX = Regex("^[A-Za-z0-9_\\-]{6,64}$")
    private val random = SecureRandom()

    fun generateTokenId(length: Int = 10): String {
        val sb = StringBuilder(length)
        repeat(length.coerceIn(8, 24)) {
            sb.append(ALPHABET[random.nextInt(ALPHABET.length)])
        }
        return "QR$sb"
    }

    fun encodePayload(sessionId: String, tokenId: String): String =
        "$PAYLOAD_PREFIX|$PAYLOAD_VERSION|${sessionId.trim()}|${tokenId.trim()}"

    /**
     * Accepts either a full `SALQR|v1|sessionId|tokenId` payload or a raw short `tokenId`.
     */
    fun decodePayload(raw: String): QrCheckInPayload? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        if (clean.contains("|")) {
            val parts = clean.split("|")
            if (parts.size != 4) return null
            if (parts[0] != PAYLOAD_PREFIX || parts[1] != PAYLOAD_VERSION) return null
            val sessionId = parts[2].trim()
            val tokenId = parts[3].trim()
            if (sessionId.isBlank() || !TOKEN_REGEX.matches(tokenId)) return null
            return QrCheckInPayload(PAYLOAD_VERSION, sessionId, tokenId)
        }
        val normalized = clean.uppercase()
        if (!TOKEN_REGEX.matches(normalized)) return null
        return QrCheckInPayload(PAYLOAD_VERSION, sessionId = "", tokenId = normalized)
    }

    fun deterministicAttendanceId(sessionId: String, studentUid: String): String =
        "att_${sessionId.trim()}_${studentUid.trim()}"

    fun isTokenExpired(token: AttendanceQrToken, nowMillis: Long): Boolean {
        if (token.revoked) return true
        val exp = token.expiresAt?.toDate()?.time ?: return true
        return nowMillis > exp
    }

    fun remainingSeconds(token: AttendanceQrToken, nowMillis: Long): Long {
        if (token.revoked) return 0L
        val exp = token.expiresAt?.toDate()?.time ?: return 0L
        return ((exp - nowMillis) / 1000L).coerceAtLeast(0L)
    }

    fun formatRemainingSeconds(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        return "%02d:%02d".format(s / 60L, s % 60L)
    }
}
