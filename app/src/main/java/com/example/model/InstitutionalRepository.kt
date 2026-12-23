package com.example.model

import android.content.Context
import com.example.data.FirestoreRepoHelpers
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class InstitutionalRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    // --- REVIEWS ---
    fun observeApprovedReviews(): Flow<List<Review>> =
        FirestoreRepoHelpers.observeRest("institutional", "public") {
            runCatching {
                val res = FirestoreRepoHelpers.callApi {
                    if (auth.currentUser == null) apiProvider().getPublicReviews()
                    else apiProvider().getReviews()
                }
                res.items.map(BackendMappers::toReview)
                    .filter { it.parsedStatus == ReviewStatus.APPROVED }
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                emptyList()
            }
        }

    fun observeAllReviews(): Flow<List<Review>> =
        FirestoreRepoHelpers.observeRest("institutional") {
            val res = FirestoreRepoHelpers.callApi {
                if (auth.currentUser == null) apiProvider().getPublicReviews()
                else apiProvider().getReviews()
            }
            res.items.map(BackendMappers::toReview)
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    suspend fun publishReview(
        rating: Int,
        title: String,
        comment: String,
        @Suppress("UNUSED_PARAMETER") role: String
    ): Result<String> = try {
        FirestoreRepoHelpers.requireUid(auth)
        val combinedComment = listOf(title.trim(), comment.trim())
            .filter { it.isNotBlank() }
            .joinToString(" — ")
            .let { if (it.length < 3) it.padEnd(3, '.') else it }
            .take(1000)
        val res = FirestoreRepoHelpers.callApi("institutional", "public") {
            apiProvider().createReview(
                mapOf(
                    "rating" to rating.coerceIn(1, 5),
                    "comment" to combinedComment
                )
            )
        }
        Result.success(BackendMappers.str(res.item, "id").ifBlank { FirestoreRepoHelpers.newId("rev") })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun setReviewStatus(
        reviewId: String,
        status: ReviewStatus,
        @Suppress("UNUSED_PARAMETER") reason: String,
        @Suppress("UNUSED_PARAMETER") adminName: String
    ): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        FirestoreRepoHelpers.callApi("institutional", "public") {
            apiProvider().moderateReview(
                reviewId.trim(),
                mapOf("published" to (status == ReviewStatus.APPROVED))
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- COMPLAINTS (LIBRO DE RECLAMACIONES) ---
    fun observeAllComplaints(): Flow<List<Complaint>> =
        FirestoreRepoHelpers.observeRest("institutional") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getComplaints() }
                .items
                .map(BackendMappers::toComplaint)
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    fun observeComplaintsForUser(uid: String): Flow<List<Complaint>> =
        if (uid.isBlank()) {
            flowOf(emptyList())
        } else {
            FirestoreRepoHelpers.observeRest("institutional") {
                FirestoreRepoHelpers.requireUid(auth)
                FirestoreRepoHelpers.callApi { apiProvider().getComplaints() }
                    .items
                    .map(BackendMappers::toComplaint)
                    .filter { it.authorUid == uid }
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
        }

    suspend fun submitComplaint(
        @Suppress("UNUSED_PARAMETER") authorName: String,
        @Suppress("UNUSED_PARAMETER") contactMedium: String,
        complaintType: ComplaintType,
        incidentDate: String,
        relatedService: String,
        problemDescription: String,
        requestedSolution: String
    ): Result<String> {
        val trackingCode = "SAL-REC-${System.currentTimeMillis().toString().takeLast(6)}"
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val category = when (complaintType) {
                ComplaintType.CLAIM -> "RECLAMO"
                ComplaintType.COMPLAINT -> "QUEJA"
            }
            val detail = listOfNotNull(
                relatedService.trim().takeIf { it.isNotBlank() }?.let { "Servicio: $it" },
                incidentDate.trim().takeIf { it.isNotBlank() }?.let { "Fecha: $it" },
                problemDescription.trim().takeIf { it.isNotBlank() },
                requestedSolution.trim().takeIf { it.isNotBlank() }?.let { "Solicitud: $it" }
            ).joinToString(" | ").let { if (it.length < 5) it.padEnd(5, '.') else it }.take(2000)

            FirestoreRepoHelpers.callApi("institutional") {
                apiProvider().createComplaint(
                    mapOf(
                        "category" to category,
                        "detail" to detail
                    )
                )
            }
            Result.success(trackingCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateComplaintAdmin(
        complaintId: String,
        status: ComplaintStatus,
        internalNotes: String,
        officialResponse: String,
        @Suppress("UNUSED_PARAMETER") adminName: String
    ): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        val backendStatus = when (status) {
            ComplaintStatus.RECEIVED, ComplaintStatus.UNDER_REVIEW -> "OPEN"
            ComplaintStatus.UNDER_INVESTIGATION -> "IN_PROGRESS"
            ComplaintStatus.ANSWERED, ComplaintStatus.RESOLVED -> "RESOLVED"
            ComplaintStatus.CLOSED -> "CLOSED"
        }
        val notes = listOfNotNull(
            officialResponse.trim().takeIf { it.isNotBlank() },
            internalNotes.trim().takeIf { it.isNotBlank() }?.let { "[Interno] $it" }
        ).joinToString("\n").take(1000)

        FirestoreRepoHelpers.callApi("institutional") {
            apiProvider().updateComplaint(
                complaintId.trim(),
                mapOf(
                    "status" to backendStatus,
                    "resolutionNotes" to notes
                )
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- PRIVACY & ACCOUNT REQUESTS ---
    fun observeAllPrivacyRequests(): Flow<List<PrivacyRequest>> =
        FirestoreRepoHelpers.observeRest("institutional") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getPrivacyRequests() }
                .items
                .map(BackendMappers::toPrivacyRequest)
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    fun observePrivacyRequestsForUser(uid: String): Flow<List<PrivacyRequest>> =
        if (uid.isBlank()) {
            flowOf(emptyList())
        } else {
            FirestoreRepoHelpers.observeRest("institutional") {
                FirestoreRepoHelpers.requireUid(auth)
                FirestoreRepoHelpers.callApi { apiProvider().getPrivacyRequests() }
                    .items
                    .map(BackendMappers::toPrivacyRequest)
                    .filter { it.userUid == uid }
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
        }

    suspend fun submitPrivacyRequest(
        type: PrivacyRequestType,
        details: String,
        @Suppress("UNUSED_PARAMETER") user: UserAccount
    ): Result<String> {
        val trackingCode = "SAL-PRV-${System.currentTimeMillis().toString().takeLast(6)}"
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val backendType = when (type) {
                PrivacyRequestType.DELETE_DATA,
                PrivacyRequestType.DELETE_ACCOUNT,
                PrivacyRequestType.SUSPEND_ACCOUNT -> "DELETION"
                PrivacyRequestType.REACTIVATE_ACCOUNT -> "CORRECTION"
            }
            FirestoreRepoHelpers.callApi("institutional") {
                apiProvider().createPrivacyRequest(
                    mapOf(
                        "requestType" to backendType,
                        "reason" to "[${type.name}] ${details.trim()}".take(600)
                    )
                )
            }
            Result.success(trackingCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updatePrivacyRequestStatus(
        requestId: String,
        status: PrivacyRequestStatus,
        @Suppress("UNUSED_PARAMETER") adminNotes: String,
        @Suppress("UNUSED_PARAMETER") adminName: String
    ): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        FirestoreRepoHelpers.callApi("institutional") {
            apiProvider().updatePrivacyRequest(
                requestId.trim(),
                mapOf("status" to status.name)
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
