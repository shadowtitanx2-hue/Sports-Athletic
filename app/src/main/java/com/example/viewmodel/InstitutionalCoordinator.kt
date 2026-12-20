package com.example.viewmodel

import android.util.Log
import com.example.model.Complaint
import com.example.model.ComplaintStatus
import com.example.model.ComplaintType
import com.example.model.InstitutionalRepository
import com.example.model.PrivacyRequest
import com.example.model.PrivacyRequestStatus
import com.example.model.PrivacyRequestType
import com.example.model.Review
import com.example.model.ReviewStatus
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class InstitutionalCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val institutionalRepo: InstitutionalRepository,
    private val onFeedback: (String) -> Unit
) {
    private val uid: String = currentUser.userId
    private val isAdmin: Boolean = currentUser.parsedRole.isAdminAccess
    private val actorName: String = currentUser.fullName.ifBlank { currentUser.email.ifBlank { "Usuario" } }

    private fun <T> kotlinx.coroutines.flow.Flow<T>.toSafe(label: String, initial: UiState<T> = UiState.Loading): StateFlow<UiState<T>> =
        toSafeSessionState(scope, uid, "InstitutionalCoord", label, initial)

    val approvedReviewsState: StateFlow<UiState<List<Review>>> =
        institutionalRepo.observeApprovedReviews().toSafe("reseñas aprobadas")

    val allReviewsState: StateFlow<UiState<List<Review>>> =
        if (isAdmin) institutionalRepo.observeAllReviews().toSafe("todas las reseñas")
        else MutableStateFlow<UiState<List<Review>>>(UiState.Success(emptyList())).asStateFlow()

    val allComplaintsState: StateFlow<UiState<List<Complaint>>> =
        if (isAdmin) institutionalRepo.observeAllComplaints().toSafe("todas las reclamaciones")
        else MutableStateFlow<UiState<List<Complaint>>>(UiState.Success(emptyList())).asStateFlow()

    val userComplaintsState: StateFlow<UiState<List<Complaint>>> =
        institutionalRepo.observeComplaintsForUser(uid).toSafe("mis reclamaciones")

    val allPrivacyRequestsState: StateFlow<UiState<List<PrivacyRequest>>> =
        if (isAdmin) institutionalRepo.observeAllPrivacyRequests().toSafe("todas las solicitudes de privacidad")
        else MutableStateFlow<UiState<List<PrivacyRequest>>>(UiState.Success(emptyList())).asStateFlow()

    val userPrivacyRequestsState: StateFlow<UiState<List<PrivacyRequest>>> =
        institutionalRepo.observePrivacyRequestsForUser(uid).toSafe("mis solicitudes de privacidad")

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun publishReview(rating: Int, title: String, comment: String, onDone: () -> Unit = {}) {
        scope.launch {
            _busy.value = true
            institutionalRepo.publishReview(rating, title, comment, currentUser.role)
                .onSuccess {
                    onFeedback("Reseña enviada para moderación institucional.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo publicar la reseña.") }
            _busy.value = false
        }
    }

    fun setReviewStatus(reviewId: String, status: ReviewStatus, reason: String) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            institutionalRepo.setReviewStatus(reviewId, status, reason, actorName)
                .onSuccess { onFeedback("Reseña actualizada a ${status.spanishLabel}.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo moderar la reseña.") }
            _busy.value = false
        }
    }

    fun submitComplaint(
        authorName: String,
        contactMedium: String,
        complaintType: ComplaintType,
        incidentDate: String,
        relatedService: String,
        problemDescription: String,
        requestedSolution: String,
        onDone: (String) -> Unit = {}
    ) {
        scope.launch {
            _busy.value = true
            institutionalRepo.submitComplaint(authorName, contactMedium, complaintType, incidentDate, relatedService, problemDescription, requestedSolution)
                .onSuccess { code ->
                    onFeedback("Reclamo/Queja registrado. Código: $code")
                    onDone(code)
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo registrar la reclamación.") }
            _busy.value = false
        }
    }

    fun updateComplaintAdmin(complaintId: String, status: ComplaintStatus, internalNotes: String, officialResponse: String) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            institutionalRepo.updateComplaintAdmin(complaintId, status, internalNotes, officialResponse, actorName)
                .onSuccess { onFeedback("Reclamación actualizada correctamente.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo actualizar la reclamación.") }
            _busy.value = false
        }
    }

    fun submitPrivacyRequest(type: PrivacyRequestType, details: String, onDone: (String) -> Unit = {}) {
        scope.launch {
            _busy.value = true
            institutionalRepo.submitPrivacyRequest(type, details, currentUser)
                .onSuccess { code ->
                    onFeedback("Solicitud de privacidad registrada. Código: $code")
                    onDone(code)
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo registrar la solicitud.") }
            _busy.value = false
        }
    }

    fun updatePrivacyRequestStatus(requestId: String, status: PrivacyRequestStatus, adminNotes: String) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            institutionalRepo.updatePrivacyRequestStatus(requestId, status, adminNotes, actorName)
                .onSuccess { onFeedback("Solicitud de privacidad actualizada.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo actualizar la solicitud.") }
            _busy.value = false
        }
    }
}
