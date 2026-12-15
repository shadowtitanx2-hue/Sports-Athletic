package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AcademyOperationsRepository
import com.example.data.AdminAccessCodeConfigResult
import com.example.data.AiAssistantRepository
import com.example.data.AuthProfileRepository
import com.example.data.CreatedInviteResult
import com.example.data.NoticeRepository
import com.example.data.ResetAccessResult
import com.example.data.ScheduleRepository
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
import com.example.model.StudentProfile
import com.example.model.TargetAudience
import com.example.model.TeacherProfile
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.model.WebsiteContent
import com.example.util.AppStatusDraft
import com.example.util.MaintenancePolicy
import com.example.util.WebsiteCmsDraft
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    private val aiRepo: AiAssistantRepository
) : ViewModel() {

    private val uid: String = currentUser.userId
    private val role: UserRole = currentUser.parsedRole
    private val isAdmin: Boolean = role.isAdminAccess
    val isSuperAdmin: Boolean = currentUser.isSuperAdminAccount

    private fun <T> Flow<T>.toSafeState(
        label: String,
        initial: UiState<T> = UiState.Loading
    ): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w(TAG, "Error observing $label", root)
                emit(UiState.Error(root.localizedMessage ?: "Error al cargar $label."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = initial
            )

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
    val appSettingsState = opsRepo.observeAppSettings().toSafeState("configuración")

    val allUsersState: StateFlow<UiState<List<UserAccount>>> =
        if (isAdmin) authRepo.observeAllUsers().toSafeState("usuarios")
        else MutableStateFlow<UiState<List<UserAccount>>>(UiState.Success(emptyList())).asStateFlow()

    val invitesState: StateFlow<UiState<List<MemberInvite>>> =
        if (isAdmin) authRepo.observeInvites().toSafeState("invitaciones")
        else MutableStateFlow<UiState<List<MemberInvite>>>(UiState.Success(emptyList())).asStateFlow()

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

    private fun isTargetedToUser(ann: Announcement, user: UserAccount): Boolean {
        if (ann.targetUids.isNotEmpty()) {
            return user.userId in ann.targetUids
        }
        return when (ann.parsedAudience) {
            TargetAudience.ALL -> true
            TargetAudience.STUDENTS -> user.parsedRole == UserRole.STUDENT
            TargetAudience.TEACHERS -> user.parsedRole == UserRole.TEACHER
            TargetAudience.GROUP -> ann.targetGroupId.isNotBlank() && ann.targetGroupId == user.groupId
        }
    }

    private val _feedbackBanner = MutableStateFlow<String?>(null)
    val feedbackBanner: StateFlow<String?> = _feedbackBanner.asStateFlow()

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
            appSettingsState.collect { st ->
                val persisted = (st as? UiState.Success)?.data ?: return@collect
                _appStatusDraft.update { it.syncFromServer(persisted) }
            }
        }
        viewModelScope.launch {
            websiteContentState.collect { st ->
                val persisted = (st as? UiState.Success)?.data ?: return@collect
                _websiteCmsDraft.update { it.syncFromServer(persisted) }
            }
        }
    }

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
        existingId: String = ""
    ) {
        viewModelScope.launch {
            scheduleRepo.saveGroup(name, disciplineId, categoryId, coachUid, coachName, facilityId, facilityName, capacity, studentUids, existingId).fold(
                onSuccess = { _feedbackBanner.value = "Grupo guardado correctamente." },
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
            scheduleRepo.saveClassSession(session, existing, overrideJustification).fold(
                onSuccess = {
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

    fun reviewScheduleChangeRequest(request: ScheduleChangeRequest, approve: Boolean) {
        viewModelScope.launch {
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
        groupId: String,
        disciplineId: String,
        categoryId: String
    ) {
        viewModelScope.launch {
            authRepo.createMemberInvite(email, nombres, apellidos, roleToAssign, groupId, disciplineId, categoryId).fold(
                onSuccess = { created ->
                    _lastCreatedInvite.value = created
                    _feedbackBanner.value = "Invitación creada para ${created.email}."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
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
            authRepo.updateUserDetails(targetUid, nombres, apellidos, phone, newRole, groupId, disciplineId, categoryId, specialty).fold(
                onSuccess = { _feedbackBanner.value = "Información del usuario actualizada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun toggleUserStatus(targetUid: String, newStatus: AccountStatus, reason: String = "") {
        viewModelScope.launch {
            authRepo.toggleUserStatus(targetUid, newStatus, reason).fold(
                onSuccess = { _feedbackBanner.value = "Estado de cuenta actualizado a ${newStatus.spanishLabel}." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun resetUserAccess(targetUid: String) {
        viewModelScope.launch {
            authRepo.resetUserAccess(targetUid).fold(
                onSuccess = { result ->
                    _lastResetAccess.value = result
                    _feedbackBanner.value = "Código temporal seguro generado para ${result.email}."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun configureAdminAccessCode(targetEmail: String, rawCode: String, requireOnLogin: Boolean) {
        viewModelScope.launch {
            authRepo.saveAdminAccessCode(targetEmail, rawCode, requireOnLogin).fold(
                onSuccess = { saved ->
                    _lastConfiguredAdminCode.value = saved
                    _feedbackBanner.value = "Código de acceso configurado para ${saved.email}."
                },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
            )
        }
    }

    fun regenerateInviteCode(inviteId: String) {
        viewModelScope.launch {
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
            authRepo.revokeInvite(inviteId).fold(
                onSuccess = { _feedbackBanner.value = "Invitación revocada." },
                onFailure = { _feedbackBanner.value = it.localizedMessage }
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
        affectedGroupsLabel: String
    ) {
        viewModelScope.launch {
            val users = if (isAdmin) {
                (allUsersState.value as? UiState.Success)?.data ?: emptyList()
            } else {
                val groups = (groupsState.value as? UiState.Success)?.data ?: emptyList()
                val students = (studentsState.value as? UiState.Success)?.data ?: emptyList()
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
                                groupId = targetGroupId.trim()
                            )
                        )
                    }
                }
            }
            noticeRepo.publishAnnouncement(
                title, body, reason, instructions, additionalInfo, priority, requiresAck,
                audience, targetGroupId, affectedDate, affectedGroupsLabel, users
            ).fold(
                onSuccess = { _feedbackBanner.value = "Comunicado publicado." },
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
        if (!isAdmin) {
            _feedbackBanner.value = "Solo los administradores autorizados pueden modificar el estado de la aplicación."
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
