package com.example.model

import android.content.Context
import com.example.data.FirestoreRepoHelpers
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class InstitutionalRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    // --- REVIEWS ---
    fun observeApprovedReviews(): Flow<List<Review>> =
        FirestoreRepoHelpers.observeQuery<Review>(
            db.collection("reviews").whereEqualTo("status", ReviewStatus.APPROVED.name)
        ).map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeAllReviews(): Flow<List<Review>> =
        FirestoreRepoHelpers.observeQuery<Review>(db.collection("reviews"))
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    suspend fun publishReview(rating: Int, title: String, comment: String, role: String): Result<String> {
        val id = FirestoreRepoHelpers.newId("rev")
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val email = auth.currentUser?.email.orEmpty()
            val batch = db.batch()
            batch.set(
                db.collection("reviews").document(id),
                mapOf(
                    "authorUid" to actorUid,
                    "authorName" to email.substringBefore('@').ifBlank { "Usuario" },
                    "authorRole" to role.take(32),
                    "rating" to rating.coerceIn(1, 5),
                    "title" to title.trim().take(120),
                    "comment" to comment.trim().take(500),
                    "status" to ReviewStatus.PENDING_MODERATION.name,
                    "moderationReason" to "",
                    "moderatedByUid" to "",
                    "moderatedByName" to "",
                    "deleteRequested" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(auth, actorUid, "PUBLISH_REVIEW", "reviews", id, "Reseña publicada para moderación")
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "reviews/$id")
            Result.failure(e)
        }
    }

    suspend fun setReviewStatus(reviewId: String, status: ReviewStatus, reason: String, adminName: String): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("reviews").document(reviewId),
            mapOf(
                "status" to status.name,
                "moderationReason" to reason.trim().take(300),
                "moderatedByUid" to actorUid,
                "moderatedByName" to adminName.trim().take(140),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "MODERATE_REVIEW", "reviews", reviewId, "Estado: ${status.name}")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "reviews/$reviewId")
        Result.failure(e)
    }

    // --- COMPLAINTS (LIBRO DE RECLAMACIONES) ---
    fun observeAllComplaints(): Flow<List<Complaint>> =
        FirestoreRepoHelpers.observeQuery<Complaint>(db.collection("complaints"))
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observeComplaintsForUser(uid: String): Flow<List<Complaint>> =
        if (uid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery<Complaint>(
            db.collection("complaints").whereEqualTo("authorUid", uid)
        ).map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    suspend fun submitComplaint(
        authorName: String,
        contactMedium: String,
        complaintType: ComplaintType,
        incidentDate: String,
        relatedService: String,
        problemDescription: String,
        requestedSolution: String
    ): Result<String> {
        val id = FirestoreRepoHelpers.newId("cmp")
        val trackingCode = "SAL-REC-${System.currentTimeMillis().toString().takeLast(6)}"
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val batch = db.batch()
            batch.set(
                db.collection("complaints").document(id),
                mapOf(
                    "trackingCode" to trackingCode,
                    "authorUid" to actorUid,
                    "authorName" to authorName.trim().take(140),
                    "contactMedium" to contactMedium.trim().take(160),
                    "complaintType" to complaintType.name,
                    "incidentDate" to incidentDate.trim().take(32),
                    "relatedService" to relatedService.trim().take(120),
                    "problemDescription" to problemDescription.trim().take(800),
                    "requestedSolution" to requestedSolution.trim().take(500),
                    "status" to ComplaintStatus.RECEIVED.name,
                    "assignedAdminUid" to "",
                    "assignedAdminName" to "",
                    "internalNotes" to "",
                    "officialResponse" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(auth, actorUid, "SUBMIT_COMPLAINT", "complaints", id, "Código: $trackingCode")
            )
            batch.commit().await()
            Result.success(trackingCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "complaints/$id")
            Result.failure(e)
        }
    }

    suspend fun updateComplaintAdmin(
        complaintId: String,
        status: ComplaintStatus,
        internalNotes: String,
        officialResponse: String,
        adminName: String
    ): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("complaints").document(complaintId),
            mapOf(
                "status" to status.name,
                "internalNotes" to internalNotes.trim().take(600),
                "officialResponse" to officialResponse.trim().take(800),
                "assignedAdminUid" to actorUid,
                "assignedAdminName" to adminName.trim().take(140),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "UPDATE_COMPLAINT", "complaints", complaintId, "Estado: ${status.name}")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "complaints/$complaintId")
        Result.failure(e)
    }

    // --- PRIVACY & ACCOUNT REQUESTS ---
    fun observeAllPrivacyRequests(): Flow<List<PrivacyRequest>> =
        FirestoreRepoHelpers.observeQuery<PrivacyRequest>(db.collection("privacyRequests"))
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    fun observePrivacyRequestsForUser(uid: String): Flow<List<PrivacyRequest>> =
        if (uid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery<PrivacyRequest>(
            db.collection("privacyRequests").whereEqualTo("userUid", uid)
        ).map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L } }

    suspend fun submitPrivacyRequest(type: PrivacyRequestType, details: String, user: UserAccount): Result<String> {
        val id = FirestoreRepoHelpers.newId("prv")
        val trackingCode = "SAL-PRV-${System.currentTimeMillis().toString().takeLast(6)}"
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val batch = db.batch()
            batch.set(
                db.collection("privacyRequests").document(id),
                mapOf(
                    "trackingCode" to trackingCode,
                    "userUid" to actorUid,
                    "userEmail" to user.email.trim().lowercase().take(160),
                    "userName" to user.fullName.trim().take(140),
                    "userRole" to user.role.take(32),
                    "requestType" to type.name,
                    "status" to PrivacyRequestStatus.PENDING.name,
                    "details" to details.trim().take(600),
                    "adminNotes" to "",
                    "handledByUid" to "",
                    "handledByName" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(auth, actorUid, "SUBMIT_PRIVACY_REQUEST", "privacyRequests", id, "Tipo: ${type.name}")
            )
            batch.commit().await()
            Result.success(trackingCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "privacyRequests/$id")
            Result.failure(e)
        }
    }

    suspend fun updatePrivacyRequestStatus(requestId: String, status: PrivacyRequestStatus, adminNotes: String, adminName: String): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("privacyRequests").document(requestId),
            mapOf(
                "status" to status.name,
                "adminNotes" to adminNotes.trim().take(600),
                "handledByUid" to actorUid,
                "handledByName" to adminName.trim().take(140),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "UPDATE_PRIVACY_REQUEST", "privacyRequests", requestId, "Estado: ${status.name}")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "privacyRequests/$requestId")
        Result.failure(e)
    }
}
