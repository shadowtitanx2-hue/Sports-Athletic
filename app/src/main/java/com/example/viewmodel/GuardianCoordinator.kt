package com.example.viewmodel

import android.util.Log
import com.example.data.GuardianRepository
import com.example.model.AttendanceRecord
import com.example.model.ClassSession
import com.example.model.GuardianConsent
import com.example.model.GuardianLink
import com.example.model.GuardianLinkStatus
import com.example.model.PlayerRankingReport
import com.example.model.SportEvaluation
import com.example.model.StudentAchievement
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.FeatureFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Coordinates Phase 4 PARENT/GUARDIAN links (admin management) and strictly read-only linked minor
 * streams (active only when `role == PARENT` AND the portal is effectively enabled).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GuardianCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val guardianRepo: GuardianRepository,
    private val onFeedback: (String) -> Unit,
    private val eventDispatcher: com.example.data.CrossModuleEventDispatcher? = null
) {
    private val uid: String = currentUser.userId
    private val role: UserRole = currentUser.parsedRole
    private val isAdmin: Boolean = role.isAdminAccess
    private val isParent: Boolean = role == UserRole.PARENT
    private val actorName: String = currentUser.fullName.ifBlank { currentUser.email.ifBlank { "Usuario" } }

    private fun <T> Flow<T>.toSafe(label: String, initial: UiState<T> = UiState.Loading): StateFlow<UiState<T>> =
        toSafeSessionState(scope, uid, "GuardianCoord", label, initial)

    val allLinksState: StateFlow<UiState<List<GuardianLink>>> =
        if (isAdmin) guardianRepo.observeAllLinks().toSafe("vínculos de tutores")
        else MutableStateFlow<UiState<List<GuardianLink>>>(UiState.Success(emptyList())).asStateFlow()

    val ownLinksState: StateFlow<UiState<List<GuardianLink>>> =
        if (isParent) guardianRepo.observeLinksForGuardian(uid).toSafe("mis vínculos")
        else MutableStateFlow<UiState<List<GuardianLink>>>(UiState.Success(emptyList())).asStateFlow()

    val ownConsentsState: StateFlow<UiState<List<GuardianConsent>>> =
        if (isParent) guardianRepo.observeConsentsForGuardian(uid).toSafe("consentimientos")
        else MutableStateFlow<UiState<List<GuardianConsent>>>(UiState.Success(emptyList())).asStateFlow()

    private val _selectedChildUid = MutableStateFlow("")
    val selectedChildUid: StateFlow<String> = _selectedChildUid.asStateFlow()

    private val _portalEnabled = MutableStateFlow(false)

    fun setPortalEnabled(remoteEnabled: Boolean) {
        _portalEnabled.value = FeatureFlags.isParentPortalEffectivelyEnabled(remoteEnabled)
    }

    fun selectChild(studentUid: String) {
        _selectedChildUid.value = studentUid.trim()
    }

    private val verifiedActiveChildUid: Flow<String?> = kotlinx.coroutines.flow.combine(
        _portalEnabled,
        _selectedChildUid,
        ownLinksState,
        ownConsentsState
    ) { enabled, childUid, linksUi, consentsUi ->
        val cleanUid = childUid.trim()
        if (!isParent || !enabled || cleanUid.isBlank()) return@combine null
        val links = (linksUi as? UiState.Success)?.data ?: return@combine null
        val consents = (consentsUi as? UiState.Success)?.data ?: return@combine null
        val hasActiveLink = links.any {
            it.guardianUid == uid && it.studentUid == cleanUid && it.parsedStatus == GuardianLinkStatus.ACTIVE
        }
        val hasAcceptedConsent = consents.any {
            it.guardianUid == uid && it.studentUid == cleanUid && it.accepted
        }
        if (hasActiveLink && hasAcceptedConsent) cleanUid else null
    }

    private fun <T> observeForActiveChild(empty: T, block: (String) -> Flow<T>): StateFlow<UiState<T>> =
        verifiedActiveChildUid.flatMapLatest { childUid ->
            if (childUid.isNullOrBlank()) flowOf(empty)
            else block(childUid)
        }.toSafe("datos del menor")

    val childProfileState: StateFlow<UiState<StudentProfile?>> =
        observeForActiveChild(null) { guardianRepo.observeLinkedStudentProfile(it) }
    val childAttendanceState: StateFlow<UiState<List<AttendanceRecord>>> =
        observeForActiveChild(emptyList()) { guardianRepo.observeLinkedAttendance(it) }
    val childEvaluationsState: StateFlow<UiState<List<SportEvaluation>>> =
        observeForActiveChild(emptyList()) { guardianRepo.observeLinkedEvaluations(it) }
    val childAchievementsState: StateFlow<UiState<List<StudentAchievement>>> =
        observeForActiveChild(emptyList()) { guardianRepo.observeLinkedAchievements(it) }
    val childFeesState: StateFlow<UiState<List<StudentFee>>> =
        observeForActiveChild(emptyList()) { guardianRepo.observeLinkedFees(it) }
    val childTransactionsState: StateFlow<UiState<List<com.example.model.IzipayTransaction>>> =
        observeForActiveChild(emptyList()) { guardianRepo.observeLinkedIzipayTransactions(it) }
    val childAuthorizedVideosState: StateFlow<UiState<List<com.example.model.SportsTvItem>>> =
        kotlinx.coroutines.flow.combine(
            verifiedActiveChildUid,
            childProfileState
        ) { childUid, profileUi ->
            val groupId = (profileUi as? UiState.Success)?.data?.groupId?.trim().orEmpty()
            if (childUid.isNullOrBlank() || groupId.isBlank()) null else groupId
        }.flatMapLatest { groupId ->
            if (groupId.isNullOrBlank()) flowOf(emptyList())
            else guardianRepo.observeLinkedAuthorizedVideos(groupId)
        }.toSafe("vídeos autorizados")
    val childSessionsState: StateFlow<UiState<List<ClassSession>>> =
        observeForActiveChild(emptyList()) { guardianRepo.observeLinkedSessions(it) }
    val childRankingsState: StateFlow<UiState<List<PlayerRankingReport>>> =
        observeForActiveChild(emptyList()) { guardianRepo.observeLinkedRankings(it) }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun createOrVerifyLink(
        guardian: UserAccount,
        student: StudentProfile,
        relationship: String,
        notes: String,
        verifyImmediately: Boolean,
        onDone: () -> Unit = {}
    ) {
        if (!isAdmin) {
            onFeedback("Solo administración puede vincular tutores con menores.")
            return
        }
        scope.launch {
            _busy.value = true
            guardianRepo.createOrVerifyLink(
                guardianUid = guardian.userId,
                guardianName = guardian.fullName,
                guardianEmail = guardian.email,
                studentUid = student.userId,
                studentName = student.fullName,
                relationship = relationship,
                notes = notes,
                verifyImmediately = verifyImmediately,
                adminName = actorName
            )
                .onSuccess { linkId ->
                    val statusLabel = if (verifyImmediately) GuardianLinkStatus.ACTIVE else GuardianLinkStatus.PENDING_VERIFICATION
                    eventDispatcher?.dispatchBestEffort(
                        actorRole = role,
                        type = com.example.util.InstitutionalEventType.GUARDIAN_LINK_UPDATED,
                        entityId = linkId,
                        entityTitle = student.fullName.ifBlank { "Alumno" },
                        eventDateIso = com.example.util.LimaTime.todayDateStr(),
                        actorUid = uid,
                        affectedUids = listOf(guardian.userId),
                        reason = statusLabel.spanishLabel,
                        versionTag = statusLabel.name,
                        isMandatory = true
                    )
                    onFeedback("Vínculo de tutor guardado.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo crear el vínculo.") }
            _busy.value = false
        }
    }

    fun setLinkStatus(link: GuardianLink, status: GuardianLinkStatus, reason: String = "") {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            guardianRepo.setLinkStatus(link, status, reason, actorName)
                .onSuccess {
                    eventDispatcher?.dispatchBestEffort(
                        actorRole = role,
                        type = com.example.util.InstitutionalEventType.GUARDIAN_LINK_UPDATED,
                        entityId = link.id,
                        entityTitle = link.studentName.ifBlank { "Alumno" },
                        eventDateIso = com.example.util.LimaTime.todayDateStr(),
                        actorUid = uid,
                        affectedUids = listOf(link.guardianUid),
                        reason = reason.trim().ifBlank { status.spanishLabel },
                        versionTag = status.name,
                        isMandatory = true
                    )
                    onFeedback("Vínculo actualizado a ${status.spanishLabel}.")
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo actualizar el vínculo.") }
            _busy.value = false
        }
    }

    fun acceptConsent(studentUid: String, version: String, summary: String) {
        if (!isParent) return
        scope.launch {
            _busy.value = true
            guardianRepo.recordConsent(studentUid, version, summary)
                .onSuccess { onFeedback("Consentimiento registrado.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo registrar el consentimiento.") }
            _busy.value = false
        }
    }

    fun toggleRemotePortalFlag(enabled: Boolean) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            guardianRepo.updateParentPortalRemoteFlag(enabled)
                .onSuccess {
                    onFeedback(
                        if (enabled) "Configuración remota activada. Recuerda que PARENT_PORTAL_ENABLED en compilación sigue en ${FeatureFlags.PARENT_PORTAL_ENABLED}."
                        else "Portal de tutores desactivado en la configuración remota."
                    )
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo actualizar la configuración.") }
            _busy.value = false
        }
    }
}
