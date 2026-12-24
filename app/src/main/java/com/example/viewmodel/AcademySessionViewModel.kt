package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AcademyExpansionRepos
import com.example.data.AcademyOperationsRepository
import com.example.data.AdminAccessCodeConfigResult
import com.example.data.AiAssistantRepository
import com.example.data.AppSettingsAccessException
import com.example.data.AppSettingsReadState
import com.example.data.AuthProfileRepository
import com.example.data.CreatedInviteResult
import com.example.data.FinanceRepository
import com.example.data.LiveSportsRepository
import com.example.data.NoticeRepository
import com.example.data.ResetAccessResult
import com.example.data.ScheduleRepository
import com.example.data.SportsPerformanceRepository
import com.example.data.TrainingPlannerRepository
import com.example.model.AcademyEvent
import com.example.model.AcademySettings
import com.example.model.AccountStatus
import com.example.model.AdminAccessCode
import com.example.model.Announcement
import com.example.model.AnnouncementPriority
import com.example.model.AnnouncementVersion
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.AuditLogEntry
import com.example.model.Category
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentStatus
import com.example.model.EventStatus
import com.example.model.Facility
import com.example.model.MemberInvite
import com.example.model.NotificationAcknowledgement
import com.example.model.NotificationDelivery
import com.example.model.NotificationPreference
import com.example.model.ScheduleChangeRequest
import com.example.model.ScheduleTemplate
import com.example.model.SessionStatus
import com.example.model.StudentProfile
import com.example.model.TargetAudience
import com.example.model.TeacherProfile
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserCreationQuota
import com.example.model.UserRole
import com.example.model.WebsiteContent
import com.example.security.ActiveSessionGuard
import com.example.security.ActiveSessionSnapshot
import com.example.security.FeatureFlags
import com.example.security.SessionAction
import com.example.security.SessionAuthDecision
import com.example.security.SessionProfileLoadState
import com.example.security.UserCreationQuotaPolicy
import com.example.security.UserCreationQuotaSummary
import com.example.util.AppStatusDraft
import com.example.util.MaintenancePolicy
import com.example.util.SalErrorClassifier
import com.example.util.WebsiteCmsDraft
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AiDraftUiState {
    data object Idle : AiDraftUiState
    data object Loading : AiDraftUiState
    data class Streaming(val text: String) : AiDraftUiState
    data class Success(val text: String) : AiDraftUiState
    data class Error(val message: String) : AiDraftUiState
}

class AcademySessionViewModel(
    val currentUser: UserAccount,
    private val authRepo: AuthProfileRepository,
    private val scheduleRepo: ScheduleRepository,
    private val noticeRepo: NoticeRepository,
    private val opsRepo: AcademyOperationsRepository,
    private val aiRepo: AiAssistantRepository,
    private val perfRepo: SportsPerformanceRepository,
    val financeRepo: FinanceRepository,
    private val liveRepo: LiveSportsRepository,
    private val plannerRepo: TrainingPlannerRepository,
    private val expansionRepos: AcademyExpansionRepos,
    private val activeSessionProvider: (() -> ActiveSessionSnapshot)? = null
) : ViewModel() {

    private val uid: String = currentUser.userId
    private val role: UserRole = currentUser.parsedRole
    private val isAdmin: Boolean = role.isAdminAccess
    val isSuperAdmin: Boolean =
        currentUser.parsedRole == UserRole.SUPER_ADMIN &&
            currentUser.parsedStatus == AccountStatus.ACTIVE

    private fun currentActiveSessionSnapshot(): ActiveSessionSnapshot {
        val provided = activeSessionProvider?.invoke()
        val accState = accountState.value
        if (provided != null) {
            val liveProfile = when (accState) {
                is UiState.Success -> accState.data
                is UiState.Error -> null
                is UiState.Loading -> provided.loadedAccount
            }
            val liveLoadState = when (accState) {
                is UiState.Success -> if (liveProfile != null) SessionProfileLoadState.LOADED else SessionProfileLoadState.ERROR
                is UiState.Error -> SessionProfileLoadState.ERROR
                is UiState.Loading -> provided.profileLoadState
            }
            return provided.copy(
                loadedAccount = liveProfile,
                profileLoadState = liveLoadState
            )
        }
        val fbUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        val liveProfile = when (accState) {
            is UiState.Success -> accState.data
            is UiState.Error -> null
            is UiState.Loading -> currentUser
        }
        val loadState = when (accState) {
            is UiState.Success -> if (liveProfile != null) SessionProfileLoadState.LOADED else SessionProfileLoadState.ERROR
            is UiState.Error -> SessionProfileLoadState.ERROR
            is UiState.Loading -> SessionProfileLoadState.LOADED
        }
        return ActiveSessionSnapshot(
            authUid = fbUser?.uid,
            authEmail = fbUser?.email,
            emailVerified = fbUser?.isEmailVerified == true,
            isSessionTransitioning = false,
            profileLoadState = loadState,
            loadedAccount = liveProfile,
            databaseId = com.example.security.AuthAuditTracer.currentSessionContext().databaseId
        )
    }

    private fun requireAuthorized(action: SessionAction): Boolean {
        val decision = ActiveSessionGuard.authorize(currentActiveSessionSnapshot(), action)
        return when (decision) {
            is SessionAuthDecision.Allowed -> true
            is SessionAuthDecision.Denied -> {
                _feedbackBanner.value = decision.reason
                false
            }
        }
    }

    private fun <T> Flow<T>.toSafeState(
        label: String,
        initial: UiState<T> = UiState.Loading
    ): StateFlow<UiState<T>> =
        toSafeSessionState(viewModelScope, uid, TAG, label, initial)

    val accountState: StateFlow<UiState<UserAccount?>> =
        authRepo.observeUserAccount(uid).toSafeState("perfil")

    val disciplinesState = scheduleRepo.observeDisciplines(isAdmin).toSafeState("disciplinas")
    val categoriesState = scheduleRepo.observeCategories(isAdmin).toSafeState("categorías")
    val facilitiesState = scheduleRepo.observeFacilities(isAdmin).toSafeState("instalaciones")
    val groupsState = scheduleRepo.observeGroups(role, uid).toSafeState("grupos")
    val templatesState = scheduleRepo.observeScheduleTemplates(role, uid).toSafeState("horarios base")
    val sessionsState = scheduleRepo.observeClassSessions(role, uid).toSafeState("sesiones")
    val changeRequestsState = if (isAdmin || role == UserRole.TEACHER) {
        scheduleRepo.observeScheduleChangeRequests(role, uid).toSafeState("solicitudes de cambio")
    } else {
        MutableStateFlow<UiState<List<ScheduleChangeRequest>>>(UiState.Success(emptyList())).asStateFlow()
    }

    val announcementsState = noticeRepo.observeAnnouncements(role, uid).toSafeState("comunicados")
    val deliveriesState = noticeRepo.observeDeliveries(isAdmin, uid).toSafeState("entregas")
    val acknowledgementsState = noticeRepo.observeAcknowledgements(isAdmin, uid).toSafeState("confirmaciones")
    val preferencesState = noticeRepo.observePreferences(uid).toSafeState("preferencias")

    val studentsState: StateFlow<UiState<List<StudentProfile>>> =
        if (isAdmin || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            opsRepo.observeStudents(role, uid).toSafeState("alumnos")
        } else {
            MutableStateFlow<UiState<List<StudentProfile>>>(UiState.Success(emptyList())).asStateFlow()
        }

    val teachersState: StateFlow<UiState<List<TeacherProfile>>> =
        if (isAdmin || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            opsRepo.observeTeachers(isAdmin).toSafeState("profesores")
        } else {
            MutableStateFlow<UiState<List<TeacherProfile>>>(UiState.Success(emptyList())).asStateFlow()
        }

    val attendanceState = opsRepo.observeAttendance(role, uid).toSafeState("asistencia")
    val eventsState = opsRepo.observeEvents(role).toSafeState("eventos")
    val enrollmentsState = opsRepo.observeEnrollmentRequests(role, uid).toSafeState("inscripciones")
    val websiteContentState = opsRepo.observeWebsiteContent().toSafeState("sitio web")
    private val appSettingsRetryNonce = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val appSettingsReadState: StateFlow<AppSettingsReadState> = appSettingsRetryNonce
        .flatMapLatest {
            opsRepo.observeAppSettingsReadState(
                expectedProfileUid = uid,
                expectedProfileActive = currentUser.parsedStatus == AccountStatus.ACTIVE,
                requireVerifiedEmail = true
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = AppSettingsReadState.Loading
        )

    val appSettingsState: StateFlow<UiState<AcademySettings?>> = appSettingsReadState
        .map { st ->
            when (st) {
                AppSettingsReadState.Loading -> UiState.Loading
                is AppSettingsReadState.Verified -> UiState.Success(st.settings)
                is AppSettingsReadState.DocumentMissing -> UiState.Success(null)
                is AppSettingsReadState.Unavailable -> UiState.Error(
                    SalErrorClassifier.toFriendlyMessage(
                        AppSettingsAccessException(st.kind, "${st.errorCode}: ${st.userMessage}", st.errorCode),
                        subject = "configuración institucional"
                    )
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    fun retryAppSettings() {
        appSettingsRetryNonce.value += 1
    }
    val studentFeesState = financeRepo.observeStudentFees(role, uid).toSafeState("mensualidades")

    val allUsersState: StateFlow<UiState<List<UserAccount>>> =
        if (isAdmin) authRepo.observeAllUsers().toSafeState("usuarios")
        else MutableStateFlow<UiState<List<UserAccount>>>(UiState.Success(emptyList())).asStateFlow()

    val invitesState: StateFlow<UiState<List<MemberInvite>>> =
        if (isAdmin) authRepo.observeInvites().toSafeState("invitaciones")
        else MutableStateFlow<UiState<List<MemberInvite>>>(UiState.Success(emptyList())).asStateFlow()

    val userCreationQuotaState: StateFlow<UiState<UserCreationQuota?>> =
        if (UserCreationQuotaPolicy.isLimitedCreator(role)) {
            authRepo.observeUserCreationQuota(uid).toSafeState("cuota de usuarios", initial = UiState.Success(null))
        } else {
            MutableStateFlow<UiState<UserCreationQuota?>>(UiState.Success(null)).asStateFlow()
        }

    val myCreatedInvitesState: StateFlow<UiState<List<MemberInvite>>> =
        when {
            isAdmin -> invitesState
            UserCreationQuotaPolicy.isLimitedCreator(role) ->
                authRepo.observeCreatedInvites(uid).toSafeState("mis invitaciones")
            else -> MutableStateFlow<UiState<List<MemberInvite>>>(UiState.Success(emptyList())).asStateFlow()
        }

    val userCreationQuotaSummary: StateFlow<UserCreationQuotaSummary> = combine(
        userCreationQuotaState,
        appSettingsState,
        accountState
    ) { quotaUi, settingsUi, accountUi ->
        val effectiveRole = (accountUi as? UiState.Success)?.data?.parsedRole ?: role
        val remoteParentEnabled = (settingsUi as? UiState.Success)?.data?.parentPortalEnabled == true
        val effectiveParentEnabled = FeatureFlags.isParentPortalEffectivelyEnabled(remoteParentEnabled)
        val currentUsers = (quotaUi as? UiState.Success)?.data?.currentUsers ?: 0
        val base = UserCreationQuotaPolicy.buildSummary(
            creatorUid = uid,
            creatorRole = effectiveRole,
            currentUsers = currentUsers,
            parentPortalEnabled = effectiveParentEnabled
        )
        if (quotaUi is UiState.Error && UserCreationQuotaPolicy.isLimitedCreator(effectiveRole)) {
            base.copy(
                canCreateMore = false,
                limitReason = quotaUi.message.ifBlank { "No se pudo verificar tu cuota de creación. Intenta recargar." }
            )
        } else {
            base
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UserCreationQuotaPolicy.buildSummary(
            creatorUid = uid,
            creatorRole = role,
            currentUsers = 0,
            parentPortalEnabled = FeatureFlags.isParentPortalEffectivelyEnabled(false)
        )
    )

    val adminAccessCodesState: StateFlow<UiState<List<AdminAccessCode>>> =
        if (isAdmin) authRepo.observeAdminAccessCodes(isSuperAdmin, currentUser.email).toSafeState("códigos de acceso")
        else MutableStateFlow<UiState<List<AdminAccessCode>>>(UiState.Success(emptyList())).asStateFlow()

    val auditLogsState: StateFlow<UiState<List<AuditLogEntry>>> =
        if (isAdmin) authRepo.observeAuditLogs().toSafeState("auditoría")
        else MutableStateFlow<UiState<List<AuditLogEntry>>>(UiState.Success(emptyList())).asStateFlow()

    /**
     * Real-time list of mandatory announcements awaiting this user's confirmation
     * for their current version. Blocks portal access until acknowledged.
     */
    val pendingMandatoryNotices: StateFlow<List<Announcement>> = combine(
        announcementsState,
        acknowledgementsState,
        accountState
    ) { annState, ackState, accState ->
        val announcements = (annState as? UiState.Success)?.data ?: emptyList()
        val acks = (ackState as? UiState.Success)?.data ?: emptyList()
        val liveUser = (accState as? UiState.Success)?.data ?: currentUser
        announcements.filter { ann ->
            ann.active &&
                ann.requiresAck &&
                isTargetedToUser(ann, liveUser) &&
                acks.none { it.userId == uid && it.announcementId == ann.id && it.version == ann.version && it.declaredRead }
        }.sortedByDescending { it.createdAt?.seconds ?: 0L }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    private val effectiveStudentGroupIdFlow: Flow<String> = combine(
        accountState,
        groupsState
    ) { accState, grpState ->
        val liveUser = (accState as? UiState.Success)?.data ?: currentUser
        val groups = (grpState as? UiState.Success)?.data.orEmpty()
        liveUser.groupId.trim().ifBlank {
            groups.firstOrNull { uid in it.studentUids }?.id.orEmpty().trim()
        }
    }

    private fun isTargetedToUser(ann: Announcement, user: UserAccount): Boolean {
        if (!ann.active) return false
        if (!user.parsedRole.isAdminAccess) {
            if (ann.publishStatus.equals("SCHEDULED", ignoreCase = true)) return false
            val today = com.example.util.LimaTime.todayDateStr()
            if (ann.expiresAtIso.isNotBlank() && ann.expiresAtIso.take(10) < today) return false
        }
        if (ann.targetUids.isNotEmpty()) {
            return user.userId in ann.targetUids
        }
        val groups = (groupsState.value as? UiState.Success)?.data.orEmpty()
        val effectiveGroupId = user.groupId.trim().ifBlank {
            groups.firstOrNull { user.userId in it.studentUids }?.id.orEmpty().trim()
        }
        return when (ann.parsedAudience) {
            TargetAudience.ALL -> true
            TargetAudience.STUDENTS -> user.parsedRole == UserRole.STUDENT
            TargetAudience.TEACHERS -> user.parsedRole == UserRole.TEACHER
            TargetAudience.GROUP -> ann.targetGroupId.isNotBlank() && (
                ann.targetGroupId == effectiveGroupId ||
                    (user.parsedRole == UserRole.TEACHER && groups.any { it.id == ann.targetGroupId && it.coachUid == user.userId })
                )
            TargetAudience.CATEGORY -> ann.targetCategoryId.isNotBlank() && ann.targetCategoryId == user.categoryId
            TargetAudience.DISCIPLINE -> ann.targetDisciplineId.isNotBlank() && ann.targetDisciplineId == user.disciplineId
        }
    }

    private val _feedbackBanner = MutableStateFlow<String?>(null)
    val feedbackBanner: StateFlow<String?> = _feedbackBanner.asStateFlow()

    val guardian: GuardianCoordinator = GuardianCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        guardianRepo = expansionRepos.guardianRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg },
        eventDispatcher = expansionRepos.eventDispatcher
    )

    val institutional: InstitutionalCoordinator = InstitutionalCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        institutionalRepo = expansionRepos.institutionalRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg }
    )

    private fun resolveGuardianUids(studentUids: Collection<String>): List<String> {
        val remoteEnabled = (appSettingsState.value as? UiState.Success)?.data?.parentPortalEnabled == true
        if (!com.example.security.FeatureFlags.isParentPortalEffectivelyEnabled(remoteEnabled)) {
            return emptyList()
        }
        val targetSet = studentUids.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        if (targetSet.isEmpty()) return emptyList()
        val links = (guardian.allLinksState.value as? UiState.Success)?.data.orEmpty()
        return links
            .filter {
                it.parsedStatus == com.example.model.GuardianLinkStatus.ACTIVE &&
                    it.studentUid.trim() in targetSet
            }
            .map { it.guardianUid.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun resolveGroupMemberUids(groupId: String): List<String> {
        val target = groupId.trim()
        if (target.isBlank()) return emptyList()
        val fromGroup = (groupsState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.id == target }
            .flatMap { it.studentUids }
        val fromStudents = (studentsState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.groupId == target }
            .map { it.userId }
        return (fromGroup + fromStudents)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun resolveAdminUids(): List<String> =
        (allUsersState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.parsedStatus == AccountStatus.ACTIVE && it.parsedRole.isAdminAccess }
            .map { it.userId.trim() }
            .filter { it.isNotBlank() }
            .distinct()

    private fun resolveAllActiveMemberUids(): List<String> {
        val memberRoles = setOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN)
        return (allUsersState.value as? UiState.Success)?.data.orEmpty()
            .filter { it.parsedStatus == AccountStatus.ACTIVE && it.parsedRole in memberRoles }
            .map { it.userId.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    val expansion: AcademyExpansionCoordinator = AcademyExpansionCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        perfRepo = perfRepo,
        financeRepo = financeRepo,
        opsRepo = opsRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg },
        guardianUidsForStudents = ::resolveGuardianUids,
        effectiveGroupIdFlow = effectiveStudentGroupIdFlow
    )

    val liveSports: LiveSportsCoordinator = LiveSportsCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        liveRepo = liveRepo,
        aiRepo = aiRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg },
        eventDispatcher = expansionRepos.eventDispatcher
    )

    val trainingPlanner: TrainingPlannerCoordinator = TrainingPlannerCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        plansState = expansion.trainingPlansState,
        plannerRepo = plannerRepo,
        aiRepo = aiRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg },
        eventDispatcher = expansionRepos.eventDispatcher,
        groupMemberUidsProvider = ::resolveGroupMemberUids
    )

    val competition: CompetitionCoordinator = CompetitionCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        tournamentsRepo = expansionRepos.tournamentsRepo,
        lineupsRepo = expansionRepos.lineupsRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg },
        eventDispatcher = expansionRepos.eventDispatcher,
        allMemberUidsProvider = ::resolveAllActiveMemberUids,
        guardianUidsForStudents = ::resolveGuardianUids
    )

    val engagement: EngagementCoordinator = EngagementCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        repo = expansionRepos.engagementRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg },
        eventDispatcher = expansionRepos.eventDispatcher,
        groupMemberUidsProvider = ::resolveGroupMemberUids,
        guardianUidsForStudents = ::resolveGuardianUids
    )

    val inventory: InventoryCoordinator = InventoryCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        repo = expansionRepos.inventoryRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg },
        eventDispatcher = expansionRepos.eventDispatcher,
        adminUidsProvider = ::resolveAdminUids
    )

    val qrAttendance: QrAttendanceCoordinator = QrAttendanceCoordinator(
        currentUser = currentUser,
        scope = viewModelScope,
        repo = expansionRepos.qrRepo,
        onFeedback = { msg -> _feedbackBanner.value = msg }
    )

    private val _sportsAiState = MutableStateFlow<com.example.model.SportsAiHubUiState>(com.example.model.SportsAiHubUiState.Idle)
    val sportsAiState: StateFlow<com.example.model.SportsAiHubUiState> = _sportsAiState.asStateFlow()

    private val _sessionPlanDraftState = MutableStateFlow<com.example.model.AiSessionPlanDraftUiState>(com.example.model.AiSessionPlanDraftUiState.Idle)
    val sessionPlanDraftState: StateFlow<com.example.model.AiSessionPlanDraftUiState> = _sessionPlanDraftState.asStateFlow()

    private val _trainingAnalysisState = MutableStateFlow<com.example.model.TrainingAnalysisUiState>(com.example.model.TrainingAnalysisUiState.Idle)
    val trainingAnalysisState: StateFlow<com.example.model.TrainingAnalysisUiState> = _trainingAnalysisState.asStateFlow()

    fun generateSportsAiDraft(
        taskType: com.example.model.SportsAiTaskType,
        disciplineLabel: String,
        groupLabel: String,
        sanitizedPrompt: String,
        contextJson: String = ""
    ) {
        if (!taskType.isAllowedFor(role)) {
            _sportsAiState.value = com.example.model.SportsAiHubUiState.Error(
                "Tu rol no tiene acceso a la tarea \"${taskType.spanishLabel}\"."
            )
            return
        }
        viewModelScope.launch {
            _sportsAiState.value = com.example.model.SportsAiHubUiState.Loading
            aiRepo.generateRoleAwareDraft(role, taskType, disciplineLabel, groupLabel, sanitizedPrompt, contextJson)
                .onSuccess { _sportsAiState.value = com.example.model.SportsAiHubUiState.Success(it) }
                .onFailure { _sportsAiState.value = com.example.model.SportsAiHubUiState.Error(it.localizedMessage ?: "Error al generar borrador.") }
        }
    }

    fun generateEditableSessionPlan(
        disciplineName: String,
        categoryLabel: String,
        durationMinutes: Int,
        focusObjective: String,
        availableMaterial: String
    ) {
        if (!isAdmin && role != UserRole.TEACHER) return
        viewModelScope.launch {
            _sessionPlanDraftState.value = com.example.model.AiSessionPlanDraftUiState.Loading
            val req = com.example.model.AiTrainingPlanRequest(
                disciplineName = disciplineName.ifBlank { "Baloncesto" },
                categoryLabel = categoryLabel.ifBlank { "Formativa" },
                ageRangeLabel = "Formativa",
                durationMinutes = durationMinutes.coerceIn(15, 240).toLong(),
                focusObjective = focusObjective,
                difficulty = com.example.model.ExerciseDifficulty.INTERMEDIATE,
                availableMaterial = availableMaterial,
                groupSizeApprox = 12
            )
            aiRepo.proposeTrainingPlan(req)
                .onSuccess { _sessionPlanDraftState.value = com.example.model.AiSessionPlanDraftUiState.Ready(it) }
                .onFailure {
                    _sessionPlanDraftState.value = com.example.model.AiSessionPlanDraftUiState.Error(
                        it.localizedMessage ?: "No se pudo generar el plan borrador."
                    )
                }
        }
    }

    fun saveGeneratedSessionPlanAsDraft(
        title: String,
        objective: String,
        instructions: String,
        proposal: com.example.model.AiTrainingPlanProposal,
        group: TrainingGroup?
    ) {
        if (!isAdmin && role != UserRole.TEACHER) return
        val totalMinutes = proposal.blocks.sumOf { it.durationMinutes }.coerceAtLeast(15L)
        val draft = com.example.model.TrainingPlan(
            groupId = group?.id.orEmpty(),
            groupName = group?.name.orEmpty(),
            disciplineId = group?.disciplineId.orEmpty(),
            planDate = com.example.util.LimaTime.todayDateStr(),
            title = title.trim().ifBlank { proposal.title },
            objective = objective.trim().ifBlank { proposal.objective },
            instructions = instructions.trim().ifBlank { proposal.instructions },
            durationMinutes = totalMinutes,
            blocks = proposal.blocks,
            aiGenerated = true,
            aiModelUsed = proposal.modelUsed,
            approvalStatus = com.example.model.TrainingPlanApprovalStatus.PENDING_REVIEW.name,
            status = com.example.model.TrainingPlanStatus.DRAFT.name
        )
        // Always saves strictly as DRAFT (never auto-published)
        trainingPlanner.savePlan(
            draft = draft,
            group = group,
            requestedStatus = com.example.model.TrainingPlanStatus.DRAFT
        )
    }

    fun analyzeTrainingSession(session: ClassSession) {
        if (!isAdmin && role != UserRole.TEACHER) return
        val attendance = (attendanceState.value as? UiState.Success)?.data ?: emptyList()
        val plans = (expansion.trainingPlansState.value as? UiState.Success)?.data ?: emptyList()
        val evals = (expansion.evaluationsState.value as? UiState.Success)?.data ?: emptyList()
        val videos = (engagement.sportsTvState.value as? UiState.Success)?.data ?: emptyList()
        val summary = com.example.util.TrainingAndAdminIntelligenceEngine.analyzeTrainingSession(
            session = session,
            attendance = attendance,
            plans = plans,
            evaluations = evals,
            sportsTvItems = videos
        )
        _trainingAnalysisState.value = com.example.model.TrainingAnalysisUiState.Computed(summary = summary)
    }

    fun summarizeTrainingAnalysisWithAi() {
        val current = _trainingAnalysisState.value as? com.example.model.TrainingAnalysisUiState.Computed ?: return
        if (!isAdmin && role != UserRole.TEACHER) return
        viewModelScope.launch {
            _trainingAnalysisState.value = current.copy(aiLoading = true, aiError = null)
            aiRepo.summarizeTrainingSessionWithAi(role, current.summary)
                .onSuccess { draft ->
                    _trainingAnalysisState.value = current.copy(aiLoading = false, aiDraft = draft, aiError = null)
                }
                .onFailure { err ->
                    _trainingAnalysisState.value = current.copy(
                        aiLoading = false,
                        aiError = err.localizedMessage ?: "No se pudo resumir la sesión con IA."
                    )
                }
        }
    }

    private val _lastCreatedInvite = MutableStateFlow<CreatedInviteResult?>(null)
    val lastCreatedInvite: StateFlow<CreatedInviteResult?> = _lastCreatedInvite.asStateFlow()

    private val _lastResetAccess = MutableStateFlow<ResetAccessResult?>(null)
    val lastResetAccess: StateFlow<ResetAccessResult?> = _lastResetAccess.asStateFlow()

    private val _lastConfiguredAdminCode = MutableStateFlow<AdminAccessCodeConfigResult?>(null)
    val lastConfiguredAdminCode: StateFlow<AdminAccessCodeConfigResult?> = _lastConfiguredAdminCode.asStateFlow()

    private val _aiState = MutableStateFlow<AiDraftUiState>(AiDraftUiState.Idle)
    val aiState: StateFlow<AiDraftUiState> = _aiState.asStateFlow()

    private val _appStatusDraft = MutableStateFlow(AppStatusDraft())
    val appStatusDraft: StateFlow<AppStatusDraft> = _appStatusDraft.asStateFlow()

    private val _websiteCmsDraft = MutableStateFlow(WebsiteCmsDraft())
    val websiteCmsDraft: StateFlow<WebsiteCmsDraft> = _websiteCmsDraft.asStateFlow()

    init {
        viewModelScope.launch {
            appSettingsReadState.collect { st ->
                when (st) {
                    is AppSettingsReadState.Verified -> {
                        guardian.setPortalEnabled(st.settings.parentPortalEnabled)
                        _appStatusDraft.update { it.syncFromServer(st.settings) }
                    }
                    is AppSettingsReadState.DocumentMissing,
                    is AppSettingsReadState.Unavailable -> {
                        guardian.setPortalEnabled(false)
                    }
                    AppSettingsReadState.Loading -> Unit
                }
            }
        }
        viewModelScope.launch {
            websiteContentState.collect { st ->
                val persisted = (st as? UiState.Success)?.data ?: return@collect
                _websiteCmsDraft.update { it.syncFromServer(persisted) }
            }
        }
    }

    fun hasUnsavedDrafts(): Boolean =
        _appStatusDraft.value.dirty || _websiteCmsDraft.value.dirty

    fun reportActionMessage(message: String) {
        if (message.isNotBlank()) {
            _feedbackBanner.value = message
        }
    }

    fun updateAppStatusDraft(transform: (AppStatusDraft) -> AppStatusDraft) {
        _appStatusDraft.update { transform(it) }
    }

    fun discardAppStatusDraft() {
        val persisted = (appSettingsState.value as? UiState.Success)?.data ?: AcademySettings()
        _appStatusDraft.value = AppStatusDraft.fromServer(persisted)
    }

    fun saveAppStatusDraft() {
        if (appSettingsReadState.value is AppSettingsReadState.Unavailable) {
            _feedbackBanner.value = "No se puede guardar porque la configuración institucional actual no pudo verificarse. Reintenta la lectura primero."
            return
        }
        val base = (appSettingsState.value as? UiState.Success)?.data ?: AcademySettings()
        val draft = _appStatusDraft.value
        val candidate = draft.toAcademySettings(base)
        if (candidate.whatsappNumber.isNotBlank()) {
            val validation = MaintenancePolicy.validateWhatsAppInput(candidate.whatsappNumber)
            if (!validation.isValid) {
                _feedbackBanner.value = validation.errorMessage ?: "El número de WhatsApp no es válido."
                return
            }
        }
        saveAppSettings(candidate)
    }

    fun updateWebsiteCmsDraft(transform: (WebsiteCmsDraft) -> WebsiteCmsDraft) {
        _websiteCmsDraft.update { transform(it) }
    }

    fun discardWebsiteCmsDraft() {
        val persisted = (websiteContentState.value as? UiState.Success)?.data ?: WebsiteContent()
        _websiteCmsDraft.value = WebsiteCmsDraft.fromServer(persisted)
    }

    fun saveWebsiteCmsDraft() {
        val base = (websiteContentState.value as? UiState.Success)?.data ?: WebsiteContent()
        val draft = _websiteCmsDraft.value
        val candidate = draft.toWebsiteContent(base)
        val cleanPhone = candidate.contactPhone.trim().ifBlank { WebsiteCmsDraft.DEFAULT_PHONE }
        val validation = MaintenancePolicy.validateWhatsAppInput(cleanPhone)
        if (!validation.isValid) {
            _feedbackBanner.value = validation.errorMessage ?: "Ingresa un número de contacto/WhatsApp válido."
            return
        }
        saveWebsiteContent(candidate)
    }

    fun showFeedback(message: String) {
        _feedbackBanner.value = message
    }

    fun dismissFeedback() {
        _feedbackBanner.value = null
    }

    fun dismissCreatedInvite() {
        _lastCreatedInvite.value = null
    }

    fun dismissResetAccess() {
        _lastResetAccess.value = null
    }

    fun dismissConfiguredAdminCode() {
        _lastConfiguredAdminCode.value = null
    }

    // --- MANDATORY NOTICE 5-SECOND FLOW ---
    fun markNoticeOpened(announcement: Announcement, onReady: (String) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val deliveries = (deliveriesState.value as? UiState.Success)?.data ?: emptyList()
            val existing = deliveries.firstOrNull {
                it.announcementId == announcement.id && it.version == announcement.version && it.userId == uid
            }
            val liveUser = (accountState.value as? UiState.Success)?.data ?: currentUser
            noticeRepo.ensureDeliveryOpened(announcement, liveUser, existing).fold(
                onSuccess = { deliveryId -> onReady(deliveryId) },
                onFailure = { err -> onError(err.localizedMessage ?: "No se pudo registrar apertura.") }
            )
        }
    }

    fun confirmMandatoryNotice(announcement: Announcement, deliveryId: String, onDone: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            noticeRepo.confirmMandatoryRead(announcement, deliveryId).fold(
                onSuccess = {
                    _feedbackBanner.value = "Lectura confirmada para '${announcement.title}'."
                    onDone(true, null)
                },
                onFailure = { err ->
                    onDone(false, err.localizedMessage ?: "Espera al menos 5 segundos antes de confirmar.")
                }
            )
        }
    }

    // --- ADMIN CATALOG & SCHEDULE ACTIONS ---
    fun initializeOfficialCatalog() {
        viewModelScope.launch {
            scheduleRepo.initializeOfficialAcademyCatalog().fold(
                onSuccess = { _feedbackBanner.value = "Catálogo oficial de Sports Athletic Lambayeque inicializado." },
                onFailure = { _feedbackBanner.value = "Error: ${it.localizedMessage}" }
            )
        }
    }

    fun saveDiscipline(name: String, description: String, publicInfo: String, existingId: String = "") {
        viewModelScope.launch {
            scheduleRepo.saveDiscipline(name, description, publicInfo, existingId).fold(
                onSuccess = { _feedbackBanner.value = "Disciplina guardada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun saveCategory(name: String, ageRange: String, description: String, requirements: String, existingId: String = "") {
        viewModelScope.launch {
            scheduleRepo.saveCategory(name, ageRange, description, requirements, existingId).fold(
                onSuccess = { _feedbackBanner.value = "Categoría guardada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun saveFacility(name: String, address: String, district: String, capacity: Long, existingId: String = "") {
        viewModelScope.launch {
            scheduleRepo.saveFacility(name, address, district, capacity, existingId).fold(
                onSuccess = { _feedbackBanner.value = "Instalación guardada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun saveGroup(
        name: String,
        disciplineId: String,
        categoryId: String,
        coachUid: String,
        coachName: String,
        facilityId: String,
        facilityName: String,
        capacity: Long,
        studentUids: List<String>,
        existingId: String = "",
        status: String = AccountStatus.ACTIVE.name,
        onResult: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            scheduleRepo.saveGroup(name, disciplineId, categoryId, coachUid, coachName, facilityId, facilityName, capacity, studentUids, existingId, status).fold(
                onSuccess = {
                    _feedbackBanner.value = "Grupo guardado correctamente."
                    onResult(true)
                },
                onFailure = {
                    _feedbackBanner.value = it.localizedMessage ?: "No se pudo guardar el grupo."
                    onResult(false)
                }
            )
        }
    }

    fun toggleGroupStatus(group: TrainingGroup) {
        val nextActive = group.status.uppercase() != AccountStatus.ACTIVE.name
        viewModelScope.launch {
            scheduleRepo.setGroupStatus(group.id, group.name, nextActive).fold(
                onSuccess = {
                    _feedbackBanner.value = if (nextActive) "Grupo reactivado." else "Grupo desactivado."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun saveScheduleTemplate(
        template: ScheduleTemplate,
        overrideJustification: String? = null,
        onConflict: (String) -> Unit,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val existing = (templatesState.value as? UiState.Success)?.data ?: emptyList()
            scheduleRepo.saveScheduleTemplate(template, existing, overrideJustification).fold(
                onSuccess = {
                    _feedbackBanner.value = "Horario base guardado."
                    onSuccess()
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Error al guardar horario."
                    if (msg.contains("•")) onConflict(msg) else _feedbackBanner.value = msg
                }
            )
        }
    }

    fun saveClassSession(
        session: ClassSession,
        overrideJustification: String? = null,
        onConflict: (String) -> Unit,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val existing = (sessionsState.value as? UiState.Success)?.data ?: emptyList()
            val isNew = session.id.isBlank()
            scheduleRepo.saveClassSession(session, existing, overrideJustification).fold(
                onSuccess = { savedId ->
                    val memberUids = resolveGroupMemberUids(session.groupId)
                    val affectedStudents = (session.participantUids + memberUids)
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                    val recipients = (listOf(session.coachUid) + affectedStudents + resolveGuardianUids(affectedStudents))
                        .map { it.trim() }
                        .filter { it.isNotBlank() && it != uid }
                        .distinct()
                    expansionRepos.eventDispatcher?.dispatchBestEffort(
                        actorRole = role,
                        type = if (isNew) {
                            com.example.util.InstitutionalEventType.TRAINING_CREATED
                        } else {
                            com.example.util.InstitutionalEventType.SCHEDULE_MODIFIED
                        },
                        entityId = savedId,
                        entityTitle = session.groupName.ifBlank { "Entrenamiento" },
                        eventDateIso = session.sessionDate,
                        actorUid = uid,
                        affectedUids = recipients,
                        groupId = session.groupId,
                        groupName = session.groupName,
                        disciplineId = session.disciplineId,
                        reason = overrideJustification.orEmpty(),
                        versionTag = if (isNew) {
                            "v1"
                        } else {
                            "${session.sessionDate}_${session.startMinutes}_${session.endMinutes}_${session.facilityId}"
                        },
                        isMandatory = !isNew
                    )
                    _feedbackBanner.value = "Sesión actualizada en agenda."
                    onSuccess()
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Error al guardar sesión."
                    if (msg.contains("•")) onConflict(msg) else _feedbackBanner.value = msg
                }
            )
        }
    }

    fun loadAnnouncementVersions(announcementId: String, onLoaded: (List<AnnouncementVersion>) -> Unit) {
        viewModelScope.launch {
            noticeRepo.observeAnnouncementVersions(announcementId).fold(
                onSuccess = { onLoaded(it) },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun generateUpcomingSessions() {
        viewModelScope.launch {
            val tpls = (templatesState.value as? UiState.Success)?.data ?: emptyList()
            val grps = (groupsState.value as? UiState.Success)?.data ?: emptyList()
            val sess = (sessionsState.value as? UiState.Success)?.data ?: emptyList()
            scheduleRepo.generateSessionsFromTemplates(tpls, grps, sess, 14).fold(
                onSuccess = { count ->
                    _feedbackBanner.value = if (count > 0) "Se generaron $count sesiones para los próximos 14 días." else "La agenda ya está al día."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun cancelSessions(
        sessions: List<ClassSession>,
        reason: String,
        additionalInfo: String,
        requiresMandatoryAck: Boolean
    ) {
        viewModelScope.launch {
            val allUsers = (allUsersState.value as? UiState.Success)?.data ?: emptyList()
            scheduleRepo.cancelSessionsAtomically(sessions, reason, additionalInfo, requiresMandatoryAck, allUsers).fold(
                onSuccess = { count ->
                    _feedbackBanner.value = "Canceladas $count sesión(es) y notificadas a los afectados."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun requestScheduleChange(
        session: ClassSession,
        proposedDate: String,
        startMinutes: Int,
        endMinutes: Int,
        reason: String
    ) {
        viewModelScope.launch {
            scheduleRepo.requestScheduleChange(session, proposedDate, startMinutes, endMinutes, reason, currentUser.fullName).fold(
                onSuccess = { _feedbackBanner.value = "Solicitud enviada a administración para aprobación." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun updateSessionStatus(
        session: ClassSession,
        newStatus: SessionStatus,
        notes: String = session.notes,
        cancelReason: String = session.cancelReason,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            scheduleRepo.updateSessionStatus(session, newStatus, notes, cancelReason).fold(
                onSuccess = {
                    _feedbackBanner.value = "Sesión actualizada a: ${newStatus.spanishLabel}."
                    onSuccess()
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage ?: "No se pudo actualizar la sesión." }
            )
        }
    }

    fun rescheduleSession(
        session: ClassSession,
        newDate: String,
        newStartMinutes: Int,
        newEndMinutes: Int,
        reason: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val liveRole = (accountState.value as? UiState.Success)?.data?.parsedRole ?: currentUser.parsedRole
            if (!liveRole.isAdminAccess) {
                if (!requireAuthorized(SessionAction.TEACHER_VIEW_ASSIGNED_GROUPS)) return@launch
                requestScheduleChange(session, newDate, newStartMinutes, newEndMinutes, reason)
                onSuccess()
                return@launch
            }
            if (!requireAuthorized(SessionAction.MANAGE_GROUPS)) return@launch
            scheduleRepo.rescheduleSessionPreservingHistory(session, newDate, newStartMinutes, newEndMinutes, reason).fold(
                onSuccess = {
                    _feedbackBanner.value = "Sesión reprogramada conservando el historial y notificando a los afectados."
                    onSuccess()
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage ?: "No se pudo reprogramar la sesión." }
            )
        }
    }

    fun reviewScheduleChangeRequest(request: ScheduleChangeRequest, approve: Boolean) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.MANAGE_GROUPS)) return@launch
            scheduleRepo.reviewScheduleChangeRequest(request, approve).fold(
                onSuccess = { _feedbackBanner.value = if (approve) "Cambio aprobado y aplicado." else "Solicitud rechazada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    // --- USERS & CRYPTOGRAPHIC INVITES ---
    fun createInvite(
        email: String,
        nombres: String,
        apellidos: String,
        roleToAssign: UserRole,
        groupId: String = "",
        disciplineId: String = "",
        categoryId: String = ""
    ) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.CREATE_INVITE)) return@launch
            val remoteParentEnabled = (appSettingsState.value as? UiState.Success)?.data?.parentPortalEnabled == true
            val effectiveParentEnabled = FeatureFlags.isParentPortalEffectivelyEnabled(remoteParentEnabled)
            val summary = userCreationQuotaSummary.value
            if (!summary.isUnlimited && !summary.canCreateMore) {
                _feedbackBanner.value = summary.limitReason ?: "Alcanzaste el límite global de usuarios permitidos para tu cuenta."
                return@launch
            }
            authRepo.createMemberInvite(
                email = email,
                nombres = nombres,
                apellidos = apellidos,
                role = roleToAssign,
                groupId = groupId,
                disciplineId = disciplineId,
                categoryId = categoryId,
                parentPortalEnabled = effectiveParentEnabled
            ).fold(
                onSuccess = { created ->
                    _lastCreatedInvite.value = created
                    _feedbackBanner.value = "Invitación creada para ${created.email} (${created.role.spanishLabel})."
                },
                onFailure = {
                    val acState = com.example.security.AuthAuditTracer.currentSessionContext().appCheckState
                    _feedbackBanner.value = SalErrorClassifier.toFriendlyMessage(
                        throwable = it,
                        subject = "invitación de usuario",
                        appCheckState = acState
                    )
                }
            )
        }
    }

    fun updateUserDetails(
        targetUid: String,
        nombres: String,
        apellidos: String,
        phone: String,
        newRole: UserRole,
        groupId: String,
        disciplineId: String,
        categoryId: String,
        specialty: String
    ) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.MANAGE_USERS)) return@launch
            authRepo.updateUserDetails(targetUid, nombres, apellidos, phone, newRole, groupId, disciplineId, categoryId, specialty).fold(
                onSuccess = { _feedbackBanner.value = "Información del usuario actualizada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun toggleUserStatus(targetUid: String, newStatus: AccountStatus, reason: String = "") {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.MANAGE_USERS)) return@launch
            authRepo.toggleUserStatus(targetUid, newStatus, reason).fold(
                onSuccess = { _feedbackBanner.value = "Estado de cuenta actualizado a ${newStatus.spanishLabel}." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun resetUserAccess(targetUid: String) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.MANAGE_SUPER_ADMIN_ONLY)) return@launch
            authRepo.resetUserAccess(targetUid).fold(
                onSuccess = { result ->
                    _lastResetAccess.value = result
                    _feedbackBanner.value = "Nuevo código único generado para ${result.email}."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun configureAdminAccessCode(targetEmail: String) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.MANAGE_ADMIN_CODES)) return@launch
            authRepo.saveAdminAccessCode(targetEmail).fold(
                onSuccess = { saved ->
                    _lastConfiguredAdminCode.value = saved
                    _feedbackBanner.value = "Código administrativo emitido en servidor para ${saved.email}."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun regenerateInviteCode(inviteId: String) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.CREATE_INVITE)) return@launch
            authRepo.regenerateInviteCode(inviteId).fold(
                onSuccess = { created ->
                    _lastCreatedInvite.value = created
                    _feedbackBanner.value = "Nuevo código generado para ${created.email}."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun revokeInvite(inviteId: String) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.CREATE_INVITE)) return@launch
            authRepo.revokeInvite(inviteId).fold(
                onSuccess = {
                    val liveRole = (accountState.value as? UiState.Success)?.data?.parsedRole ?: role
                    _feedbackBanner.value = if (UserCreationQuotaPolicy.isLimitedCreator(liveRole)) {
                        "Invitación revocada. Se liberó 1 plaza global de tu cuota."
                    } else {
                        "Invitación revocada."
                    }
                },
                onFailure = {
                    _feedbackBanner.value = SalErrorClassifier.toFriendlyMessage(
                        it,
                        subject = "revocación de invitación"
                    )
                }
            )
        }
    }

    fun completeFirstAccessSetup(newPersonalCode: String, onError: (String) -> Unit, onSuccess: () -> Unit) {
        viewModelScope.launch {
            authRepo.completeFirstAccessSetup(newPersonalCode).fold(
                onSuccess = {
                    _feedbackBanner.value = "Activación completada. Acceso verificado."
                    onSuccess()
                },
                onFailure = { err ->
                    onError(err.localizedMessage ?: "No se pudo completar la activación.")
                }
            )
        }
    }

    fun logSecurityAudit(action: String, entityType: String, entityId: String, summary: String) {
        viewModelScope.launch {
            authRepo.logAuditEvent(action, entityType, entityId, summary)
        }
    }

    fun updateOwnProfile(nombres: String, apellidos: String, phone: String) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.UPDATE_OWN_PROFILE)) return@launch
            authRepo.updateOwnBasicProfile(nombres, apellidos, phone).fold(
                onSuccess = { _feedbackBanner.value = "Perfil actualizado." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    // --- STUDENTS, ATTENDANCE, NOTICES, EVENTS, ENROLLMENTS, CMS ---
    fun saveStudentProfile(
        studentUid: String,
        nombres: String,
        apellidos: String,
        groupId: String,
        groupName: String,
        disciplineId: String,
        categoryId: String,
        coachUid: String,
        guardianSummary: String,
        existingId: String = ""
    ) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.MANAGE_TEACHERS_STUDENTS)) return@launch
            opsRepo.saveStudentProfile(studentUid, nombres, apellidos, groupId, groupName, disciplineId, categoryId, coachUid, guardianSummary, existingId).fold(
                onSuccess = { _feedbackBanner.value = "Ficha de alumno guardada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun recordAttendance(
        session: ClassSession,
        studentUid: String,
        studentName: String,
        status: AttendanceStatus,
        observation: String,
        correctionReason: String = "",
        previousStatus: String = ""
    ) {
        viewModelScope.launch {
            if (!requireAuthorized(SessionAction.TEACHER_RECORD_ATTENDANCE)) return@launch
            opsRepo.recordAttendance(session, studentUid, studentName, status, observation, correctionReason, previousStatus).fold(
                onSuccess = { _feedbackBanner.value = "Asistencia guardada para $studentName." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun publishAnnouncement(
        title: String,
        body: String,
        reason: String,
        instructions: String,
        additionalInfo: String,
        priority: AnnouncementPriority,
        requiresAck: Boolean,
        audience: TargetAudience,
        targetGroupId: String,
        affectedDate: String,
        affectedGroupsLabel: String,
        targetDisciplineId: String = "",
        targetCategoryId: String = "",
        sendPushNotification: Boolean = false,
        publishStatus: String = "PUBLISHED",
        scheduledAtIso: String = "",
        expiresAtIso: String = ""
    ) {
        viewModelScope.launch {
            val requiredAction = if (isAdmin) SessionAction.PUBLISH_ANNOUNCEMENT_ADMIN else SessionAction.TEACHER_PUBLISH_GROUP_NOTICE
            if (!requireAuthorized(requiredAction)) return@launch
            val groups = (groupsState.value as? UiState.Success)?.data ?: emptyList()
            val students = (studentsState.value as? UiState.Success)?.data ?: emptyList()
            val users = if (isAdmin) {
                val baseUsers = (allUsersState.value as? UiState.Success)?.data ?: emptyList()
                val groupsById = groups.associateBy { it.id }
                val studentByUid = students.associateBy { it.userId }
                baseUsers.map { u ->
                    val st = studentByUid[u.userId]
                    val resolvedGroupId = u.groupId.trim().ifBlank {
                        st?.groupId.orEmpty().trim().ifBlank {
                            groups.firstOrNull { u.userId in it.studentUids }?.id.orEmpty().trim()
                        }
                    }
                    val grp = groupsById[resolvedGroupId]
                    u.copy(
                        groupId = resolvedGroupId,
                        disciplineId = u.disciplineId.ifBlank { st?.disciplineId.orEmpty().ifBlank { grp?.disciplineId.orEmpty() } },
                        categoryId = u.categoryId.ifBlank { st?.categoryId.orEmpty().ifBlank { grp?.categoryId.orEmpty() } }
                    )
                }
            } else {
                val targetGroup = groups.firstOrNull { it.id == targetGroupId.trim() }
                val groupStudentsByUid = students
                    .filter { it.groupId == targetGroupId.trim() && !it.userId.startsWith("stu_") }
                    .associateBy { it.userId }
                val memberUids = (targetGroup?.studentUids.orEmpty() + groupStudentsByUid.keys).distinct()
                buildList {
                    add(currentUser.copy(groupId = targetGroupId.trim()))
                    memberUids.forEach { memberUid ->
                        val st = groupStudentsByUid[memberUid]
                        add(
                            UserAccount(
                                id = memberUid,
                                userId = memberUid,
                                nombres = st?.nombres?.ifBlank { "Alumno" } ?: "Alumno",
                                apellidos = st?.apellidos.orEmpty(),
                                role = UserRole.STUDENT.name,
                                status = AccountStatus.ACTIVE.name,
                                groupId = targetGroupId.trim(),
                                disciplineId = st?.disciplineId.orEmpty(),
                                categoryId = st?.categoryId.orEmpty()
                            )
                        )
                    }
                }
            }
            noticeRepo.publishAnnouncement(
                title = title,
                body = body,
                reason = reason,
                instructions = instructions,
                additionalInfo = additionalInfo,
                priority = priority,
                requiresAck = requiresAck,
                audience = audience,
                targetGroupId = targetGroupId,
                affectedDate = affectedDate,
                affectedGroupsLabel = affectedGroupsLabel,
                recipients = users,
                targetDisciplineId = targetDisciplineId,
                targetCategoryId = targetCategoryId,
                sendPushNotification = sendPushNotification,
                publishStatus = publishStatus,
                scheduledAtIso = scheduledAtIso,
                expiresAtIso = expiresAtIso,
                actorRole = currentUser.parsedRole
            ).fold(
                onSuccess = {
                    _feedbackBanner.value = if (publishStatus == "SCHEDULED") {
                        "Comunicado programado guardado."
                    } else {
                        "Comunicado publicado."
                    }
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun publishNewAnnouncementVersion(existing: Announcement, newTitle: String, newBody: String, editReason: String) {
        viewModelScope.launch {
            val users = (allUsersState.value as? UiState.Success)?.data ?: emptyList()
            noticeRepo.publishNewVersion(existing, newTitle, newBody, editReason, users).fold(
                onSuccess = { ver -> _feedbackBanner.value = "Publicada versión v$ver del comunicado." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun savePreferences(allowInternal: Boolean, allowPush: Boolean, allowEmail: Boolean) {
        viewModelScope.launch {
            noticeRepo.savePreferences(allowInternal, allowPush, allowEmail).fold(
                onSuccess = { _feedbackBanner.value = "Preferencias guardadas." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun saveEvent(title: String, description: String, eventDate: String, location: String, authorizedResults: String, status: EventStatus, publicVisible: Boolean, existingId: String = "") {
        viewModelScope.launch {
            opsRepo.saveEvent(title, description, eventDate, location, authorizedResults, status, publicVisible, existingId).fold(
                onSuccess = { _feedbackBanner.value = "Evento guardado." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun submitEnrollmentRequest(
        nombres: String,
        apellidos: String,
        contactEmail: String,
        contactPhone: String,
        disciplineName: String,
        categoryName: String,
        minorApplicant: Boolean,
        guardianName: String,
        guardianConsent: Boolean,
        message: String,
        onSubmitted: () -> Unit
    ) {
        viewModelScope.launch {
            opsRepo.submitEnrollmentRequest(
                nombres, apellidos, contactEmail, contactPhone, disciplineName,
                categoryName, minorApplicant, guardianName, guardianConsent, message
            ).fold(
                onSuccess = {
                    _feedbackBanner.value = "Solicitud de inscripción enviada. Administración se pondrá en contacto."
                    onSubmitted()
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun updateEnrollmentStatus(requestId: String, status: EnrollmentStatus) {
        viewModelScope.launch {
            opsRepo.updateEnrollmentStatus(requestId, status).fold(
                onSuccess = { _feedbackBanner.value = "Estado de inscripción actualizado." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun saveWebsiteContent(content: WebsiteContent) {
        if (!isAdmin) {
            _feedbackBanner.value = "Solo administradores autorizados pueden editar el contenido público."
            return
        }
        viewModelScope.launch {
            opsRepo.saveWebsiteContent(content).fold(
                onSuccess = {
                    _websiteCmsDraft.value = WebsiteCmsDraft.fromServer(content)
                    _feedbackBanner.value = "Contenido del sitio público actualizado."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun saveAppSettings(settings: AcademySettings) {
        if (!requireAuthorized(SessionAction.MANAGE_PAYMENTS_SETTINGS)) {
            return
        }
        if (appSettingsReadState.value is AppSettingsReadState.Unavailable) {
            _feedbackBanner.value = "No se puede sobrescribir appSettings/main mientras su lectura siga sin verificarse."
            return
        }
        viewModelScope.launch {
            val previous = (appSettingsState.value as? UiState.Success)?.data
            opsRepo.saveAppSettings(
                settings = settings,
                previousSettings = previous,
                actorName = "${currentUser.parsedRole.spanishLabel} · ${currentUser.fullName}"
            ).fold(
                onSuccess = {
                    _appStatusDraft.value = AppStatusDraft.fromServer(settings)
                    _feedbackBanner.value = if (settings.maintenanceEnabled) {
                        "Modo mantenimiento activado y registrado en auditoría."
                    } else {
                        "Estado de la aplicación actualizado y registrado en auditoría."
                    }
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun initializeAppSettingsIfMissing() {
        if (!isAdmin) {
            _feedbackBanner.value = "Solo los administradores autorizados pueden inicializar la configuración institucional."
            return
        }
        viewModelScope.launch {
            opsRepo.initializeAppSettingsIfMissing(
                actorName = "${currentUser.parsedRole.spanishLabel} · ${currentUser.fullName}"
            ).fold(
                onSuccess = { created ->
                    _feedbackBanner.value = if (created) {
                        "appSettings/main inicializado con valores seguros y registrado en auditoría."
                    } else {
                        "appSettings/main ya existía. Se preservaron los valores configurados sin sobrescribir."
                    }
                    retryAppSettings()
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    // --- GEMINI ADMIN DRAFTING ASSISTANT (DRAFT-ONLY) ---
    fun generateAdminDraft(prompt: String) {
        if (!isAdmin) return
        viewModelScope.launch {
            _aiState.value = AiDraftUiState.Loading
            try {
                var latest = ""
                aiRepo.draftStream(prompt).collect { accumulated ->
                    latest = accumulated
                    _aiState.value = AiDraftUiState.Streaming(accumulated)
                }
                _aiState.value = if (latest.isNotBlank()) AiDraftUiState.Success(latest) else AiDraftUiState.Error("Sin contenido generado.")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI draft timed out", e)
                _aiState.value = AiDraftUiState.Error("El asistente tardó demasiado. Intenta nuevamente.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI draft failed", e)
                _aiState.value = AiDraftUiState.Error(e.localizedMessage ?: "Error al consultar el asistente IA.")
            }
        }
    }

    fun resetAiDraft() {
        _aiState.value = AiDraftUiState.Idle
    }

    private companion object {
        const val TAG = "AcademySessionVM"
    }
}
