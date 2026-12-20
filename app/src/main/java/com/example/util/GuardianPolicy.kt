package com.example.util

import com.example.model.GuardianConsent
import com.example.model.GuardianLink
import com.example.model.GuardianLinkStatus
import com.example.security.FeatureFlags

/**
 * Pure deterministic policy for Phase 4 PARENT/GUARDIAN verification, deterministic link IDs,
 * consent tracking, and strict read-only access checks.
 */
object GuardianPolicy {
    fun buildLinkDocId(guardianUid: String, studentUid: String): String =
        "gl_${guardianUid.trim()}_${studentUid.trim()}"

    fun isPortalAllowed(
        remoteSettingEnabled: Boolean,
        buildFlagEnabled: Boolean = FeatureFlags.PARENT_PORTAL_ENABLED
    ): Boolean = buildFlagEnabled && remoteSettingEnabled

    fun canGuardianViewStudent(
        guardianUid: String,
        studentUid: String,
        links: List<GuardianLink>,
        consents: List<GuardianConsent>,
        requiredConsentVersion: String = FeatureFlags.PARENT_CONSENT_VERSION,
        portalEnabled: Boolean
    ): Boolean {
        if (!portalEnabled || guardianUid.isBlank() || studentUid.isBlank()) return false
        val hasActiveLink = links.any {
            it.guardianUid == guardianUid &&
                it.studentUid == studentUid &&
                it.parsedStatus == GuardianLinkStatus.ACTIVE
        }
        if (!hasActiveLink) return false
        return hasAcceptedCurrentConsent(guardianUid, studentUid, consents, requiredConsentVersion)
    }

    fun hasAcceptedCurrentConsent(
        guardianUid: String,
        studentUid: String,
        consents: List<GuardianConsent>,
        requiredVersion: String = FeatureFlags.PARENT_CONSENT_VERSION
    ): Boolean = consents.any {
        it.guardianUid == guardianUid &&
            it.studentUid == studentUid &&
            it.accepted &&
            it.consentVersion == requiredVersion
    }

    fun validateLinkCreation(
        guardianUid: String,
        studentUid: String,
        relationship: String
    ): String? {
        if (guardianUid.isBlank()) return "Selecciona la cuenta del padre o tutor."
        if (studentUid.isBlank()) return "Selecciona al deportista menor a vincular."
        if (guardianUid.trim() == studentUid.trim()) return "El tutor y el alumno no pueden ser la misma cuenta."
        if (relationship.trim().length < 3) return "Indica el vínculo o parentesco (ej. Madre, Padre, Tutor legal)."
        return null
    }
}
