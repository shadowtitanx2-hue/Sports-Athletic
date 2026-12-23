package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CheckInSource(val spanishLabel: String) {
    MANUAL("Manual"),
    QR("QR temporal")
}

@Keep
@IgnoreExtraProperties
data class AttendanceQrToken(
    @DocumentId val id: String = "",
    val tokenId: String = "",
    val sessionId: String = "",
    val sessionDate: String = "",
    val sessionLabel: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val ttlMinutes: Long = 5L,
    val expiresAt: Timestamp? = null,
    val revoked: Boolean = false,
    val revokedByUid: String = "",
    val lateAfterSeconds: Long = 0L,
    val nonce: String = "",
    val signature: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class QrCheckInPayload(
    val version: String,
    val sessionId: String,
    val tokenId: String,
    val nonce: String = "",
    val signature: String = ""
)
