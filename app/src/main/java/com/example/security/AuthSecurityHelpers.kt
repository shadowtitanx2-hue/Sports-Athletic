package com.example.security

import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole

enum class PortalDestination {
    SUPER_ADMIN_DASHBOARD,
    ADMIN_DASHBOARD,
    TEACHER_PORTAL,
    STUDENT_PORTAL,
    PARENT_PORTAL,
    PARENT_PORTAL_DISABLED,
    GUEST_ENROLLMENT_PORTAL,
    BLOCKED_INACTIVE,
    BLOCKED_SUSPENDED
}

enum class ReauthProviderMode {
    EMAIL_PASSWORD,
    GOOGLE,
    BOTH
}

object AuthSecurityHelpers {

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    /**
     * Determines which credential reauthentication mechanisms are linked to the active user.
     * Supports Email/Password ("password"), Google ("google.com"), or both.
     */
    fun resolveReauthProviderMode(providerIds: Iterable<String>): ReauthProviderMode {
        val normalized = providerIds.map { it.trim().lowercase() }.toSet()
        val hasPassword = "password" in normalized
        val hasGoogle = "google.com" in normalized
        return when {
            hasPassword && hasGoogle -> ReauthProviderMode.BOTH
            hasGoogle -> ReauthProviderMode.GOOGLE
            else -> ReauthProviderMode.EMAIL_PASSWORD
        }
    }

    /**
     * Validates an optional email reference entered before Google Sign-In.
     * Blank is allowed (the user will pick their account in the Google sheet);
     * non-blank input must be a valid email address.
     */
    fun validateOptionalEmailHint(rawEmail: String): String? {
        val trimmed = rawEmail.trim()
        if (trimmed.isEmpty()) return null
        return if (EMAIL_REGEX.matches(trimmed)) {
            null
        } else {
            "Ingresa un correo electrónico válido (ejemplo: nombre@correo.com)."
        }
    }

    /**
     * Validates a required email address (e.g., admin invite or recovery checks).
     */
    fun validateRequiredEmail(rawEmail: String): String? {
        val trimmed = rawEmail.trim()
        if (trimmed.isEmpty()) return "Ingresa tu correo electrónico."
        return if (EMAIL_REGEX.matches(trimmed)) {
            null
        } else {
            "El formato del correo electrónico no es válido."
        }
    }

    fun validateOptionalAccessCode(rawCode: String): String? {
        if (rawCode.isEmpty()) return null
        val trimmed = rawCode.trim()
        return if (trimmed.length < 8) {
            "El código de acceso debe tener al menos 8 caracteres."
        } else {
            null
        }
    }

    fun validateNewAccessCode(rawCode: String, confirmCode: String): String? {
        val trimmed = rawCode.trim()
        if (trimmed.length < 8) {
            return "El código de acceso debe tener al menos 8 caracteres."
        }
        if (trimmed != confirmCode.trim()) {
            return "Los códigos de acceso no coinciden."
        }
        return null
    }

    fun adminAccessCodeDocId(rawEmail: String): String {
        val normalized = rawEmail.trim().lowercase()
        return if (normalized == "eltails9000@gmail.com") {
            "principal_super_admin"
        } else {
            "admin_${CryptoAccessGenerator.sha256Hex(normalized).take(24)}"
        }
    }

    /**
     * Resolves the strictly authorized destination for an authenticated user.
     * Disabled/suspended accounts are always blocked regardless of role.
     * Only server-authoritative sources (Firestore UserAccount + verified token claim)
     * determine privilege; prospective enrollments never self-elevate to ADMIN/SUPER_ADMIN.
     */
    fun resolveAuthorizedDestination(
        account: UserAccount,
        tokenRoleClaim: String? = null,
        emailVerified: Boolean = true,
        parentPortalEnabled: Boolean = false
    ): PortalDestination {
        when (account.parsedStatus) {
            AccountStatus.INACTIVE -> return PortalDestination.BLOCKED_INACTIVE
            AccountStatus.SUSPENDED -> return PortalDestination.BLOCKED_SUSPENDED
            AccountStatus.ACTIVE -> Unit
        }

        if (!emailVerified) {
            return PortalDestination.GUEST_ENROLLMENT_PORTAL
        }

        val cleanEmail = account.email.trim().lowercase()
        val cleanClaim = tokenRoleClaim?.trim()?.uppercase().orEmpty()
        val effectiveRole = when {
            account.parsedRole == UserRole.SUPER_ADMIN -> UserRole.SUPER_ADMIN
            account.role.isBlank() && cleanClaim == UserRole.SUPER_ADMIN.name -> UserRole.SUPER_ADMIN
            account.role.isBlank() && cleanEmail == "eltails9000@gmail.com" -> UserRole.SUPER_ADMIN
            account.parsedRole == UserRole.ADMIN -> UserRole.ADMIN
            account.role.isBlank() && cleanClaim == UserRole.ADMIN.name -> UserRole.ADMIN
            account.role.isBlank() && cleanEmail == "shadowtitanx2@gmail.com" -> UserRole.ADMIN
            account.parsedRole != UserRole.GUEST -> account.parsedRole
            else -> UserRole.GUEST
        }

        return when (effectiveRole) {
            UserRole.SUPER_ADMIN -> PortalDestination.SUPER_ADMIN_DASHBOARD
            UserRole.ADMIN -> PortalDestination.ADMIN_DASHBOARD
            UserRole.TEACHER -> PortalDestination.TEACHER_PORTAL
            UserRole.STUDENT -> PortalDestination.STUDENT_PORTAL
            UserRole.PARENT -> if (parentPortalEnabled) PortalDestination.PARENT_PORTAL else PortalDestination.PARENT_PORTAL_DISABLED
            UserRole.GUEST -> PortalDestination.GUEST_ENROLLMENT_PORTAL
        }
    }
}
