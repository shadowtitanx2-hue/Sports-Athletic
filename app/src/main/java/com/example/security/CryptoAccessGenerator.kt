package com.example.security

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Cryptographically secure access-code generator using java.security.SecureRandom.
 * Never uses AI/LLMs, predictable patterns, or personal identifiers.
 */
object CryptoAccessGenerator {
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#\$%&*+-_=?"
    private const val ALL_CHARS = UPPER + LOWER + DIGITS + SYMBOLS
    private val secureRandom = SecureRandom()

    fun generateSecureCode(length: Int = 22): String {
        val targetLength = length.coerceAtLeast(20)
        val chars = MutableList(targetLength) { ' ' }
        // Guarantee diversity across all 4 character classes
        chars[0] = UPPER[secureRandom.nextInt(UPPER.length)]
        chars[1] = LOWER[secureRandom.nextInt(LOWER.length)]
        chars[2] = DIGITS[secureRandom.nextInt(DIGITS.length)]
        chars[3] = SYMBOLS[secureRandom.nextInt(SYMBOLS.length)]
        for (i in 4 until targetLength) {
            chars[i] = ALL_CHARS[secureRandom.nextInt(ALL_CHARS.length)]
        }
        // Fisher-Yates shuffle with SecureRandom
        for (i in targetLength - 1 downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return chars.joinToString("")
    }

    fun sha256Hex(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
