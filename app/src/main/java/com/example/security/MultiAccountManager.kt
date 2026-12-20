package com.example.security

import androidx.annotation.Keep
import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import org.json.JSONArray
import org.json.JSONObject

const val MAX_SAVED_ACCOUNTS = 3
const val MAX_SUPER_ADMIN_SAVED_ACCOUNTS = 200
const val AUTHORIZED_SUPER_ADMIN_EMAIL = "eltails9000@gmail.com"

/**
 * Single authoritative authorization check for the SUPER_ADMIN remembered-account exception.
 * DataStore entries NEVER grant privileges; all five live institutional signals are required.
 */
fun isAuthorizedSuperAdminSession(
    isSignedIn: Boolean,
    email: String?,
    emailVerified: Boolean,
    status: AccountStatus?,
    role: UserRole?
): Boolean = isSignedIn &&
    emailVerified &&
    email?.trim()?.lowercase() == AUTHORIZED_SUPER_ADMIN_EMAIL &&
    status == AccountStatus.ACTIVE &&
    role == UserRole.SUPER_ADMIN

/**
 * Single authoritative UI representation of the user's authentication state.
 * Eliminates conflicting login/session flags across the public portal, auth gate, and role panels.
 */
sealed interface AuthSessionUiState {
    data object SignedOut : AuthSessionUiState
    data object Loading : AuthSessionUiState
    data class Authenticated(
        val activeAccount: UserAccount,
        val savedAccounts: List<SavedAccountRecord>
    ) : AuthSessionUiState

    val activeEmailOrNull: String?
        get() = (this as? Authenticated)?.activeAccount?.email?.takeIf { it.isNotBlank() }

    val isAuthenticated: Boolean
        get() = this is Authenticated
}

/**
 * Metadata-only saved account descriptor for quick account switching.
 * Security invariant: NEVER stores plaintext passwords, password hashes, ID tokens, or refresh tokens.
 * Authoritative roles and permissions are ALWAYS re-fetched from Firebase Auth + Firestore on switch.
 */
@Keep
data class SavedAccountRecord(
    val uid: String,
    val email: String,
    val displayName: String,
    val role: String,
    val providerId: String = "password",
    val lastActiveEpochMs: Long = 0L,
    val photoUrl: String = ""
) {
    val normalizedEmail: String get() = email.trim().lowercase()
    val effectiveTitle: String get() = displayName.trim().ifBlank { maskEmail(email) }
    val maskedEmail: String get() = maskEmail(email)
}

fun maskEmail(rawEmail: String): String {
    val trimmed = rawEmail.trim()
    val at = trimmed.indexOf('@')
    if (at <= 0 || at >= trimmed.lastIndex) return "***"
    val local = trimmed.substring(0, at)
    val domain = trimmed.substring(at + 1)
    val visible = if (local.length <= 2) local.take(1) else local.take(2)
    return "$visible***@$domain"
}

fun initialsForName(name: String, email: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val fromName = parts.take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
    if (fromName.isNotBlank()) return fromName
    val fromEmail = email.trim().substringBefore('@').filter { it.isLetterOrDigit() }.take(2).uppercase()
    return fromEmail.ifBlank { "SA" }
}

fun isValidHttpsPhotoUrl(rawUrl: String?): Boolean {
    val clean = rawUrl?.trim().orEmpty()
    return clean.startsWith("https://", ignoreCase = true) && clean.length <= 500
}

object SavedAccountsCodec {
    private const val KEY_UID = "uid"
    private const val KEY_EMAIL = "email"
    private const val KEY_DISPLAY_NAME = "displayName"
    private const val KEY_ROLE = "role"
    private const val KEY_PROVIDER_ID = "providerId"
    private const val KEY_LAST_ACTIVE = "lastActiveEpochMs"
    private const val KEY_PHOTO_URL = "photoUrl"

    fun sanitizePhotoUrl(rawUrl: String?): String =
        if (isValidHttpsPhotoUrl(rawUrl)) rawUrl!!.trim() else ""

    fun decode(rawJson: String?, isSuperAdminActive: Boolean = false): List<SavedAccountRecord> {
        val limit = if (isSuperAdminActive) MAX_SUPER_ADMIN_SAVED_ACCOUNTS else MAX_SAVED_ACCOUNTS
        return decodeWithLimit(rawJson, limit)
    }

    /**
     * Reads already-stored metadata entries without silently truncating accounts saved during an
     * authorized SUPER_ADMIN session. NEVER grants privileges; UI and write paths must still gate
     * visibility and additions via [isAuthorizedSuperAdminSession].
     */
    fun decodePreservingExtended(rawJson: String?): List<SavedAccountRecord> =
        decodeWithLimit(rawJson, MAX_SUPER_ADMIN_SAVED_ACCOUNTS)

    private fun decodeWithLimit(rawJson: String?, limit: Int): List<SavedAccountRecord> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(rawJson)
            val parsed = mutableListOf<SavedAccountRecord>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val uid = obj.optString(KEY_UID, "").trim()
                val email = obj.optString(KEY_EMAIL, "").trim().lowercase()
                if (uid.isBlank() || email.isBlank()) continue
                parsed += SavedAccountRecord(
                    uid = uid,
                    email = email,
                    displayName = obj.optString(KEY_DISPLAY_NAME, "").trim(),
                    role = obj.optString(KEY_ROLE, "GUEST").trim().uppercase().ifBlank { "GUEST" },
                    providerId = obj.optString(KEY_PROVIDER_ID, "password").trim().ifBlank { "password" },
                    lastActiveEpochMs = obj.optLong(KEY_LAST_ACTIVE, 0L),
                    photoUrl = sanitizePhotoUrl(obj.optString(KEY_PHOTO_URL, ""))
                )
            }
            deduplicate(parsed)
                .sortedByDescending { it.lastActiveEpochMs }
                .take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun deduplicate(accounts: List<SavedAccountRecord>): List<SavedAccountRecord> {
        val seenUids = mutableSetOf<String>()
        val seenEmails = mutableSetOf<String>()
        val unique = mutableListOf<SavedAccountRecord>()
        for (acc in accounts.sortedByDescending { it.lastActiveEpochMs }) {
            val cleanUid = acc.uid.trim()
            val cleanEmail = acc.normalizedEmail
            if (cleanUid.isBlank() || cleanEmail.isBlank()) continue
            if (cleanUid in seenUids || cleanEmail in seenEmails) continue
            seenUids += cleanUid
            seenEmails += cleanEmail
            unique += acc.copy(uid = cleanUid, email = cleanEmail)
        }
        return unique
    }

    fun encode(accounts: List<SavedAccountRecord>, isSuperAdminActive: Boolean = false): String {
        val array = JSONArray()
        val deduplicated = deduplicate(accounts)
        val limit = if (isSuperAdminActive) MAX_SUPER_ADMIN_SAVED_ACCOUNTS else MAX_SAVED_ACCOUNTS
        deduplicated.take(limit).forEach { acc ->
            val obj = JSONObject()
            obj.put(KEY_UID, acc.uid.trim())
            obj.put(KEY_EMAIL, acc.normalizedEmail)
            obj.put(KEY_DISPLAY_NAME, acc.displayName.trim())
            obj.put(KEY_ROLE, acc.role.trim().uppercase().ifBlank { "GUEST" })
            obj.put(KEY_PROVIDER_ID, acc.providerId.trim().ifBlank { "password" })
            obj.put(KEY_LAST_ACTIVE, acc.lastActiveEpochMs)
            val safePhoto = sanitizePhotoUrl(acc.photoUrl)
            if (safePhoto.isNotBlank()) obj.put(KEY_PHOTO_URL, safePhoto)
            array.put(obj)
        }
        return array.toString()
    }

    fun containsAccount(
        existing: List<SavedAccountRecord>,
        candidateUid: String? = null,
        candidateEmail: String? = null
    ): Boolean {
        val cleanUid = candidateUid?.trim().orEmpty()
        val cleanEmail = candidateEmail?.trim()?.lowercase().orEmpty()
        return existing.any {
            (cleanUid.isNotBlank() && it.uid.trim() == cleanUid) ||
                (cleanEmail.isNotBlank() && it.normalizedEmail == cleanEmail)
        }
    }

    fun canAddAccount(
        existing: List<SavedAccountRecord>,
        candidateEmail: String? = null,
        maxAccounts: Int = MAX_SAVED_ACCOUNTS,
        candidateUid: String? = null,
        isSuperAdminActive: Boolean = false
    ): Boolean {
        if (containsAccount(existing, candidateUid = candidateUid, candidateEmail = candidateEmail)) {
            return true
        }
        val limit = if (isSuperAdminActive) MAX_SUPER_ADMIN_SAVED_ACCOUNTS else maxAccounts
        return deduplicate(existing).size < limit
    }

    private fun sanitizeRecord(incoming: SavedAccountRecord): SavedAccountRecord = incoming.copy(
        uid = incoming.uid.trim(),
        email = incoming.normalizedEmail,
        displayName = incoming.displayName.trim(),
        role = incoming.role.trim().uppercase().ifBlank { "GUEST" },
        providerId = incoming.providerId.trim().ifBlank { "password" },
        photoUrl = sanitizePhotoUrl(incoming.photoUrl)
    )

    fun upsertAccount(
        existing: List<SavedAccountRecord>,
        incoming: SavedAccountRecord,
        maxAccounts: Int = MAX_SAVED_ACCOUNTS,
        isSuperAdminActive: Boolean = false
    ): Result<List<SavedAccountRecord>> {
        val sanitizedIncoming = sanitizeRecord(incoming)
        if (sanitizedIncoming.uid.isBlank() || sanitizedIncoming.email.isBlank()) {
            return Result.failure(IllegalArgumentException("La cuenta debe incluir uid y correo válidos."))
        }
        val cleanExisting = deduplicate(existing)
        val alreadyExists = containsAccount(
            cleanExisting,
            candidateUid = sanitizedIncoming.uid,
            candidateEmail = sanitizedIncoming.email
        )
        val limit = if (isSuperAdminActive) MAX_SUPER_ADMIN_SAVED_ACCOUNTS else maxAccounts
        if (!alreadyExists && cleanExisting.size >= limit) {
            return Result.failure(
                IllegalStateException(
                    "Límite alcanzado: máximo $limit cuentas recordadas. Quita una cuenta antes de agregar otra."
                )
            )
        }
        val updated = cleanExisting
            .filterNot { it.uid == sanitizedIncoming.uid || it.normalizedEmail == sanitizedIncoming.email }
            .plus(sanitizedIncoming)
            .sortedByDescending { it.lastActiveEpochMs }
            .take(limit)
        return Result.success(updated)
    }

    /**
     * Updates an already-remembered account in place (matching by UID first, then normalized email)
     * without adding a new slot or replacing an unrelated account when the user chose an ephemeral sign-in.
     */
    fun updateIfPresent(
        existing: List<SavedAccountRecord>,
        incoming: SavedAccountRecord,
        maxAccounts: Int = MAX_SAVED_ACCOUNTS,
        isSuperAdminActive: Boolean = false
    ): List<SavedAccountRecord> {
        val sanitizedIncoming = sanitizeRecord(incoming)
        if (sanitizedIncoming.uid.isBlank() || sanitizedIncoming.email.isBlank()) return existing
        val cleanExisting = deduplicate(existing)
        if (!containsAccount(cleanExisting, candidateUid = sanitizedIncoming.uid, candidateEmail = sanitizedIncoming.email)) {
            return cleanExisting
        }
        val limit = if (isSuperAdminActive) MAX_SUPER_ADMIN_SAVED_ACCOUNTS else maxAccounts
        return cleanExisting
            .filterNot { it.uid == sanitizedIncoming.uid || it.normalizedEmail == sanitizedIncoming.email }
            .plus(sanitizedIncoming)
            .sortedByDescending { it.lastActiveEpochMs }
            .take(limit)
    }

    fun removeAccount(
        existing: List<SavedAccountRecord>,
        uidOrEmail: String
    ): List<SavedAccountRecord> {
        val trimmed = uidOrEmail.trim()
        if (trimmed.isBlank()) return existing
        val lower = trimmed.lowercase()
        val isEmailNeedle = trimmed.contains("@")
        return existing.filterNot {
            it.uid.trim() == trimmed ||
                it.normalizedEmail == lower ||
                (!isEmailNeedle && it.uid.trim().equals(trimmed, ignoreCase = true))
        }
    }
}
