package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ReviewStatus(val spanishLabel: String) {
    PENDING_MODERATION("Pendiente de moderación"),
    APPROVED("Aprobada y publicada"),
    REJECTED("Rechazada"),
    HIDDEN("Oculta")
}

@Keep
@IgnoreExtraProperties
data class Review(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val authorRole: String = "PARENT",
    val rating: Int = 5,
    val title: String = "",
    val comment: String = "",
    val status: String = ReviewStatus.PENDING_MODERATION.name,
    val moderationReason: String = "",
    val moderatedByUid: String = "",
    val moderatedByName: String = "",
    val deleteRequested: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: ReviewStatus get() = safeEnum(status, ReviewStatus.PENDING_MODERATION)
}

enum class ComplaintType(val spanishLabel: String) {
    CLAIM("Reclamo (Disconformidad sobre servicio)"),
    COMPLAINT("Queja (Malestar sobre atención)")
}

enum class ComplaintStatus(val spanishLabel: String) {
    RECEIVED("Recibido"),
    UNDER_REVIEW("En revisión"),
    UNDER_INVESTIGATION("En investigación"),
    ANSWERED("Respondido"),
    RESOLVED("Resuelto"),
    CLOSED("Cerrado")
}

@Keep
@IgnoreExtraProperties
data class Complaint(
    @DocumentId val id: String = "",
    val trackingCode: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val contactMedium: String = "",
    val complaintType: String = ComplaintType.CLAIM.name,
    val incidentDate: String = "",
    val relatedService: String = "",
    val problemDescription: String = "",
    val requestedSolution: String = "",
    val status: String = ComplaintStatus.RECEIVED.name,
    val assignedAdminUid: String = "",
    val assignedAdminName: String = "",
    val internalNotes: String = "",
    val officialResponse: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: ComplaintType get() = safeEnum(complaintType, ComplaintType.CLAIM)
    val parsedStatus: ComplaintStatus get() = safeEnum(status, ComplaintStatus.RECEIVED)
}

enum class PrivacyRequestType(val spanishLabel: String) {
    DELETE_DATA("Borrar mis datos personales"),
    DELETE_ACCOUNT("Eliminar mi cuenta"),
    SUSPEND_ACCOUNT("Suspender mi cuenta temporalmente"),
    REACTIVATE_ACCOUNT("Solicitar reactivación")
}

enum class PrivacyRequestStatus(val spanishLabel: String) {
    PENDING("Pendiente"),
    PROCESSING("En proceso"),
    COMPLETED("Completado"),
    REJECTED("Rechazado")
}

@Keep
@IgnoreExtraProperties
data class PrivacyRequest(
    @DocumentId val id: String = "",
    val trackingCode: String = "",
    val userUid: String = "",
    val userEmail: String = "",
    val userName: String = "",
    val userRole: String = "",
    val requestType: String = PrivacyRequestType.DELETE_DATA.name,
    val status: String = PrivacyRequestStatus.PENDING.name,
    val details: String = "",
    val adminNotes: String = "",
    val handledByUid: String = "",
    val handledByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: PrivacyRequestType get() = safeEnum(requestType, PrivacyRequestType.DELETE_DATA)
    val parsedStatus: PrivacyRequestStatus get() = safeEnum(status, PrivacyRequestStatus.PENDING)
}
