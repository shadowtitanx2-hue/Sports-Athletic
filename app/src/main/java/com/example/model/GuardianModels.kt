package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class GuardianLinkStatus(val spanishLabel: String) {
    PENDING_VERIFICATION("Pendiente de verificación"),
    ACTIVE("Activo y verificado"),
    REVOKED("Revocado")
}

@Keep
@IgnoreExtraProperties
data class GuardianLink(
    @DocumentId val id: String = "",
    val guardianUid: String = "",
    val guardianName: String = "",
    val guardianEmail: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val relationship: String = "Madre / Padre / Tutor",
    val status: String = GuardianLinkStatus.PENDING_VERIFICATION.name,
    val verifiedByUid: String = "",
    val verifiedByName: String = "",
    val revokedByUid: String = "",
    val revokedReason: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: GuardianLinkStatus get() = safeEnum(status, GuardianLinkStatus.PENDING_VERIFICATION)
}

@Keep
@IgnoreExtraProperties
data class GuardianConsent(
    @DocumentId val id: String = "",
    val guardianUid: String = "",
    val guardianEmail: String = "",
    val studentUid: String = "",
    val consentVersion: String = "2026.1",
    val consentSummary: String = "",
    val accepted: Boolean = true,
    @ServerTimestamp val acceptedAt: Timestamp? = null
)
