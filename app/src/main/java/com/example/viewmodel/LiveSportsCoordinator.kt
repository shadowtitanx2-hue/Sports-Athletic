package com.example.viewmodel

import android.util.Log
import com.example.data.AiAssistantRepository
import com.example.data.LiveSportsRepository
import com.example.model.LiveActivityType
import com.example.model.LiveAiAnalysisUiState
import com.example.model.LiveDisciplineMetric
import com.example.model.LiveParticipantRef
import com.example.model.LiveRankingStatus
import com.example.model.LiveSessionStatus
import com.example.model.LiveSportsEvent
import com.example.model.LiveSportsSession
import com.example.model.PlayerRankingReport
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.util.LiveSportsEngine
import com.google.firebase.firestore.FirebaseFirestoreException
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
 * Coordinates LIVE SPORTS state, authorization checks, Firestore mutations,
 * and structured Firebase AI Logic analysis inside AcademySessionViewModel.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveSportsCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val liveRepo: LiveSportsRepository,
    private val aiRepo: AiAssistantRepository,
    private val onFeedback: (String) -> Unit,
    private val eventDispatcher: com.example.data.CrossModuleEventDispatcher? = null
) {
    private val uid: String = currentUser.userId
    private val role: UserRole = currentUser.parsedRole

    private fun <T> Flow<T>.toSafeState(
        label: String,
        initial: UiState<T> = UiState.Loading
    ): StateFlow<UiState<T>> =
        toSafeSessionState(scope, uid, TAG, label, initial)

    val sessionsState: StateFlow<UiState<List<LiveSportsSession>>> =
        if (role.isAdminAccess || role == UserRole.TEACHER) {
            liveRepo.observeSessions(role, uid)
                .map { list ->
                    list.sortedWith(
                        compareBy<LiveSportsSession> { statusSortRank(it.parsedStatus) }
                            .thenByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                    )
                }
                .toSafeState("sesiones LIVE")
        } else {
            MutableStateFlow<UiState<List<LiveSportsSession>>>(UiState.Success(emptyList())).asStateFlow()
        }

    val rankingsState: StateFlow<UiState<List<PlayerRankingReport>>> =
        if (role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            liveRepo.observeRankings(role, uid)
                .map { list ->
                    list.filter { LiveSportsEngine.canViewRankingReport(role, uid, it) }
                        .sortedByDescending { it.createdAt?.seconds ?: it.updatedAt?.seconds ?: 0L }
                }
                .toSafeState("rankings LIVE", initial = UiState.Success(emptyList()))
        } else {
            MutableStateFlow<UiState<List<PlayerRankingReport>>>(UiState.Success(emptyList())).asStateFlow()
        }

    private val _selectedSessionId = MutableStateFlow<String?>(null)
    val selectedSessionId: StateFlow<String?> = _selectedSessionId.asStateFlow()

    val selectedSessionEventsState: StateFlow<UiState<List<LiveSportsEvent>>> =
        _selectedSessionId.flatMapLatest { sessionId ->
            if (sessionId.isNullOrBlank() || (!role.isAdminAccess && role != UserRole.TEACHER)) {
                flowOf(emptyList())
            } else {
                liveRepo.observeEventsForSession(role, uid, sessionId)
                    .map { list ->
                        list.sortedByDescending { it.recordedAt?.seconds ?: it.updatedAt?.seconds ?: 0L }
                    }
            }
        }.toSafeState("eventos LIVE", initial = UiState.Success(emptyList()))

    private val _aiState = MutableStateFlow<LiveAiAnalysisUiState>(LiveAiAnalysisUiState.Idle)
    val aiState: StateFlow<LiveAiAnalysisUiState> = _aiState.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun selectSession(sessionId: String?) {
        _selectedSessionId.value = sessionId
        _aiState.value = LiveAiAnalysisUiState.Idle
    }

    fun resetAiState() {
        _aiState.value = LiveAiAnalysisUiState.Idle
    }

    fun createSession(
        title: String,
        activityType: LiveActivityType,
        disciplineId: String,
        disciplineName: String,
        group: TrainingGroup?,
        participants: List<LiveParticipantRef>,
        onCreated: (String) -> Unit = {}
    ) {
        if (!LiveSportsEngine.canCreateOrManageLive(role, uid, group)) {
            onFeedback("No tienes permiso para crear una sesión LIVE en este grupo.")
            return
        }
        val targetGroup = group ?: return
        scope.launch {
            _busy.value = true
            try {
                liveRepo.createSession(
                    actor = currentUser,
                    title = title,
                    activityType = activityType,
                    disciplineId = disciplineId.ifBlank { targetGroup.disciplineId },
                    disciplineName = disciplineName,
                    groupId = targetGroup.id,
                    groupName = targetGroup.name,
                    participants = participants
                ).fold(
                    onSuccess = { sessionId ->
                        _selectedSessionId.value = sessionId
                        onFeedback("Sesión LIVE creada en borrador. Presiona Iniciar LIVE para comenzar.")
                        onCreated(sessionId)
                    },
                    onFailure = { err ->
                        onFeedback(err.localizedMessage ?: "No se pudo crear la sesión LIVE.")
                    }
                )
            } finally {
                _busy.value = false
            }
        }
    }

    fun startSession(session: LiveSportsSession, elapsedSeconds: Long) {
        updateStatus(session, LiveSessionStatus.LIVE, elapsedSeconds, "Sesión LIVE iniciada (modo estadístico).")
    }

    fun pauseSession(session: LiveSportsSession, elapsedSeconds: Long) {
        updateStatus(session, LiveSessionStatus.PAUSED, elapsedSeconds, "Sesión LIVE pausada.")
    }

    fun finishSession(
        session: LiveSportsSession,
        elapsedSeconds: Long,
        events: List<LiveSportsEvent>,
        generateAiTop: Boolean
    ) {
        if (!LiveSportsEngine.canAccessLiveSession(role, uid, session)) {
            onFeedback("No tienes permiso para finalizar esta sesión LIVE.")
            return
        }
        scope.launch {
            _busy.value = true
            val finishResult = try {
                liveRepo.updateSessionStatus(session, LiveSessionStatus.FINISHED, elapsedSeconds)
            } finally {
                _busy.value = false
            }
            finishResult.fold(
                onSuccess = {
                    val activeEvents = events.filter { it.sessionId == session.id && !it.voided }
                    if (generateAiTop && activeEvents.isNotEmpty()) {
                        onFeedback("Sesión finalizada. Generando TOP provisional con IA...")
                        val updated = session.copy(
                            status = LiveSessionStatus.FINISHED.name,
                            elapsedSeconds = elapsedSeconds,
                            totalEvents = activeEvents.size.toLong()
                        )
                        runAiAnalysisInternal(updated, events, isFinalRanking = true)
                    } else {
                        onFeedback("Sesión LIVE finalizada correctamente.")
                    }
                },
                onFailure = { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo finalizar la sesión LIVE.")
                }
            )
        }
    }

    private fun updateStatus(
        session: LiveSportsSession,
        newStatus: LiveSessionStatus,
        elapsedSeconds: Long,
        successMsg: String
    ) {
        if (!LiveSportsEngine.canAccessLiveSession(role, uid, session)) {
            onFeedback("No tienes permiso para controlar esta sesión LIVE.")
            return
        }
        scope.launch {
            _busy.value = true
            try {
                liveRepo.updateSessionStatus(session, newStatus, elapsedSeconds).fold(
                    onSuccess = { onFeedback(successMsg) },
                    onFailure = { err -> onFeedback(err.localizedMessage ?: "No se pudo actualizar el estado LIVE.") }
                )
            } finally {
                _busy.value = false
            }
        }
    }

    fun recordEvent(
        session: LiveSportsSession,
        participant: LiveParticipantRef,
        metric: LiveDisciplineMetric,
        note: String = ""
    ) {
        if (!LiveSportsEngine.canAccessLiveSession(role, uid, session)) {
            onFeedback("No tienes permiso para registrar estadísticas en esta sesión.")
            return
        }
        scope.launch {
            liveRepo.recordEvent(session, participant, metric, note).fold(
                onSuccess = {
                    onFeedback("${metric.shortLabel} registrado para ${participant.labelWithJersey}.")
                },
                onFailure = { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo registrar la estadística.")
                }
            )
        }
    }

    fun correctOrVoidEvent(
        event: LiveSportsEvent,
        newValueDelta: Long,
        newNote: String,
        voidEvent: Boolean,
        reason: String,
        onDone: () -> Unit = {}
    ) {
        if (!LiveSportsEngine.canCorrectEvent(role, uid, event)) {
            onFeedback("No tienes permiso para corregir este registro.")
            return
        }
        scope.launch {
            _busy.value = true
            try {
                liveRepo.correctOrVoidEvent(event, newValueDelta, newNote, voidEvent, reason).fold(
                    onSuccess = {
                        onFeedback(if (voidEvent) "Registro anulado con trazabilidad." else "Registro corregido correctamente.")
                        onDone()
                    },
                    onFailure = { err ->
                        onFeedback(err.localizedMessage ?: "No se pudo corregir el registro.")
                    }
                )
            } finally {
                _busy.value = false
            }
        }
    }

    fun runAiAnalysis(
        session: LiveSportsSession,
        events: List<LiveSportsEvent>,
        isFinalRanking: Boolean
    ) {
        if (!LiveSportsEngine.canAccessLiveSession(role, uid, session)) {
            onFeedback("No tienes permiso para analizar esta sesión LIVE.")
            return
        }
        if (_aiState.value is LiveAiAnalysisUiState.Loading) return
        scope.launch {
            runAiAnalysisInternal(session, events, isFinalRanking)
        }
    }

    private suspend fun runAiAnalysisInternal(
        session: LiveSportsSession,
        events: List<LiveSportsEvent>,
        isFinalRanking: Boolean
    ) {
        val computed = LiveSportsEngine.computeSessionStats(session, events)
        val totalActions = computed.sumOf { it.participationCount }
        if (totalActions == 0L) {
            val msg = "Registra al menos una estadística deportiva real antes de consultar la IA."
            _aiState.value = LiveAiAnalysisUiState.Error(msg)
            onFeedback(msg)
            return
        }

        _aiState.value = LiveAiAnalysisUiState.Loading
        val snapshotSession = session.copy(totalEvents = totalActions)
        val aiResult = aiRepo.analyzeLiveSportsSession(snapshotSession, computed, isFinalRanking)
        aiResult.fold(
            onSuccess = { aiOutput ->
                val groundedReport = LiveSportsEngine.buildProvisionalRankingFromAi(
                    reportId = "",
                    session = snapshotSession,
                    computedStats = computed,
                    aiOutput = aiOutput
                )
                liveRepo.updateSessionAiSummary(
                    sessionId = session.id,
                    summary = groundedReport.overallSummary,
                    trends = groundedReport.trends,
                    modelUsed = groundedReport.aiModelUsed
                )
                if (isFinalRanking) {
                    liveRepo.saveProvisionalRanking(groundedReport).fold(
                        onSuccess = {
                            val msg = "TOP provisional generado con IA (${groundedReport.aiModelUsed}). Pendiente de aprobación del profesor."
                            _aiState.value = LiveAiAnalysisUiState.Success(msg, groundedReport.aiModelUsed)
                            onFeedback(msg)
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "El análisis se generó pero no se pudo guardar el TOP provisional."
                            _aiState.value = LiveAiAnalysisUiState.Error(msg)
                            onFeedback(msg)
                        }
                    )
                } else {
                    val msg = "Análisis IA actualizado (${groundedReport.aiModelUsed}) con $totalActions registro(s) reales."
                    _aiState.value = LiveAiAnalysisUiState.Success(msg, groundedReport.aiModelUsed)
                    onFeedback(msg)
                }
            },
            onFailure = { err ->
                val msg = err.localizedMessage ?: "No se pudo completar el análisis con IA."
                _aiState.value = LiveAiAnalysisUiState.Error(msg)
                onFeedback(msg)
            }
        )
    }

    fun approveRanking(report: PlayerRankingReport, onDone: () -> Unit = {}) {
        if (!LiveSportsEngine.canApproveOrRejectRanking(role, uid, report)) {
            onFeedback("No tienes permiso para aprobar este TOP o ya fue publicado.")
            return
        }
        scope.launch {
            _busy.value = true
            try {
                liveRepo.approveAndPublishRanking(report, currentUser).fold(
                    onSuccess = {
                        val targets = (report.participantUids + report.coachUid)
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.AI_ANALYSIS_APPROVED,
                            entityId = report.id,
                            entityTitle = report.sessionTitle.ifBlank { "Ranking ${report.groupName}" },
                            eventDateIso = com.example.util.LimaTime.todayDateStr(),
                            actorUid = uid,
                            affectedUids = targets,
                            groupId = report.groupId,
                            groupName = report.groupName,
                            disciplineId = report.disciplineId
                        )
                        onFeedback("TOP aprobado y publicado para los alumnos del grupo ${report.groupName}.")
                        onDone()
                    },
                    onFailure = { err ->
                        onFeedback(err.localizedMessage ?: "No se pudo aprobar el TOP.")
                    }
                )
            } finally {
                _busy.value = false
            }
        }
    }

    fun rejectRanking(report: PlayerRankingReport, reason: String, onDone: () -> Unit = {}) {
        if (!LiveSportsEngine.canApproveOrRejectRanking(role, uid, report)) {
            onFeedback("No tienes permiso para rechazar este TOP.")
            return
        }
        if (report.parsedStatus == LiveRankingStatus.APPROVED_PUBLISHED) {
            onFeedback("Un TOP ya aprobado y publicado no puede rechazarse.")
            return
        }
        scope.launch {
            _busy.value = true
            try {
                liveRepo.rejectRanking(report, reason).fold(
                    onSuccess = {
                        onFeedback("TOP provisional rechazado. Permanece oculto para alumnos.")
                        onDone()
                    },
                    onFailure = { err ->
                        onFeedback(err.localizedMessage ?: "No se pudo rechazar el TOP.")
                    }
                )
            } finally {
                _busy.value = false
            }
        }
    }

    private fun statusSortRank(status: LiveSessionStatus): Int = when (status) {
        LiveSessionStatus.LIVE -> 0
        LiveSessionStatus.PAUSED -> 1
        LiveSessionStatus.DRAFT -> 2
        LiveSessionStatus.FINISHED -> 3
    }

    private companion object {
        const val TAG = "LiveSportsCoord"
    }
}
