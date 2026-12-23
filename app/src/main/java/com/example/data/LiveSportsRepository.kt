package com.example.data

import android.content.Context
import com.example.model.LiveActivityType
import com.example.model.LiveDisciplineMetric
import com.example.model.LiveParticipantRef
import com.example.model.LiveRankingPeriod
import com.example.model.LiveRankingStatus
import com.example.model.LiveSessionStatus
import com.example.model.LiveSportsEvent
import com.example.model.LiveSportsSession
import com.example.model.PlayerRankingReport
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.network.RealtimeSyncBus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.ConcurrentHashMap

/**
 * REST-backed repository for LIVE SPORTS sessions, statistical events,
 * and teacher-approved TOP player ranking reports.
 */
class LiveSportsRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    private val aiSummaryOverlays = ConcurrentHashMap<String, Triple<String, List<String>, String>>()
    private val provisionalRankings = ConcurrentHashMap<String, PlayerRankingReport>()

    private fun requireUid(): String = FirestoreRepoHelpers.requireUid(auth)

    fun observeSessions(role: UserRole, uid: String): Flow<List<LiveSportsSession>> {
        if (uid.isBlank() || (!role.isAdminAccess && role != UserRole.TEACHER)) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "live_sessions") {
            requireUid()
            val list = FirestoreRepoHelpers.callApi { apiProvider().getLiveSportsSessions() }
                .items
                .map(BackendMappers::toLiveSportsSession)
                .map { s ->
                    val ai = aiSummaryOverlays[s.id]
                    if (ai != null) s.copy(aiSummary = ai.first, aiTrends = ai.second, aiModelUsed = ai.third) else s
                }
            if (role.isAdminAccess) list else list.filter { it.coachUid.isBlank() || it.coachUid == uid }
        }
    }

    fun observeEventsForSession(role: UserRole, uid: String, sessionId: String): Flow<List<LiveSportsEvent>> {
        if (uid.isBlank() || sessionId.isBlank() || (!role.isAdminAccess && role != UserRole.TEACHER)) {
            return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeRest("sports", "live_events", "live_sessions") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getLiveSportsEvents(sessionId) }
                .items
                .map(BackendMappers::toLiveSportsEvent)
        }
    }

    fun observeRankings(role: UserRole, uid: String): Flow<List<PlayerRankingReport>> {
        if (uid.isBlank() || role == UserRole.GUEST || role == UserRole.PARENT) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "rankings") {
            requireUid()
            val remote = FirestoreRepoHelpers.callApi { apiProvider().getPlayerRankings() }
                .items
                .map(BackendMappers::toPlayerRankingReport)
            val merged = (provisionalRankings.values + remote).distinctBy { it.id }
            when {
                role.isAdminAccess -> merged
                role == UserRole.TEACHER -> merged.filter { it.coachUid.isBlank() || it.coachUid == uid }
                role == UserRole.STUDENT -> merged.filter {
                    it.parsedStatus == LiveRankingStatus.APPROVED_PUBLISHED &&
                        (it.participantUids.isEmpty() || uid in it.participantUids)
                }
                else -> emptyList()
            }
        }
    }

    suspend fun createSession(
        @Suppress("unused") actor: UserAccount,
        title: String,
        activityType: LiveActivityType,
        disciplineId: String,
        @Suppress("unused") disciplineName: String,
        groupId: String,
        groupName: String,
        participants: List<LiveParticipantRef>
    ): Result<String> {
        val cleanTitle = title.trim()
        if (cleanTitle.length < 3 || cleanTitle.length > 140) {
            return Result.failure(IllegalArgumentException("El nombre del evento debe tener entre 3 y 140 caracteres."))
        }
        if (disciplineId.isBlank() || groupId.isBlank()) {
            return Result.failure(IllegalArgumentException("Selecciona una disciplina y un grupo asignado."))
        }
        val cleanParticipants = participants
            .filter { it.studentUid.isNotBlank() && it.displayName.isNotBlank() }
            .distinctBy { it.studentUid }
            .take(60)
        if (cleanParticipants.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selecciona al menos un participante para la sesión."))
        }
        return try {
            requireUid()
            val resp = FirestoreRepoHelpers.callApi("sports", "live_sessions") {
                apiProvider().createLiveSportsSession(
                    mapOf(
                        "title" to cleanTitle,
                        "groupId" to groupId.trim(),
                        "disciplineId" to disciplineId.trim(),
                        "homeTeam" to groupName.trim().ifBlank { "Sports Athletic" }.take(80),
                        "awayTeam" to activityType.spanishLabel.ifBlank { "Entrenamiento" }.take(80)
                    )
                )
            }
            Result.success(BackendMappers.str(resp.item, "id").ifBlank { FirestoreRepoHelpers.newId("live") })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSessionStatus(
        session: LiveSportsSession,
        newStatus: LiveSessionStatus,
        @Suppress("unused") elapsedSeconds: Long
    ): Result<Unit> {
        return try {
            requireUid()
            val apiStatus = when (newStatus) {
                LiveSessionStatus.DRAFT -> "SCHEDULED"
                LiveSessionStatus.LIVE -> "LIVE"
                LiveSessionStatus.PAUSED -> "PAUSED"
                LiveSessionStatus.FINISHED -> "FINISHED"
            }
            FirestoreRepoHelpers.callApi("sports", "live_sessions") {
                apiProvider().updateLiveSportsSessionStatus(session.id, mapOf("status" to apiStatus))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSessionAiSummary(
        sessionId: String,
        summary: String,
        trends: List<String>,
        modelUsed: String
    ): Result<Unit> {
        return try {
            requireUid()
            aiSummaryOverlays[sessionId] = Triple(
                summary.trim().take(1200),
                trends.map { it.trim().take(260) }.take(6),
                modelUsed.trim().take(80)
            )
            RealtimeSyncBus.notifyChanged("live_sessions")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordEvent(
        session: LiveSportsSession,
        participant: LiveParticipantRef,
        metric: LiveDisciplineMetric,
        note: String = ""
    ): Result<String> {
        val err = com.example.util.LiveSportsEngine.validateEventForSession(
            session = session,
            studentUid = participant.studentUid,
            metricKey = metric.key,
            valueDelta = metric.defaultDelta
        )
        if (err != null) return Result.failure(IllegalArgumentException(err))
        if (session.parsedStatus == LiveSessionStatus.FINISHED) {
            return Result.failure(IllegalStateException("La sesión ya está finalizada. Puedes corregir registros existentes."))
        }
        return try {
            requireUid()
            val resp = FirestoreRepoHelpers.callApi("sports", "live_events", "live_sessions") {
                apiProvider().createLiveSportsEvent(
                    session.id,
                    mapOf(
                        "minute" to 0,
                        "eventType" to metric.key.take(60),
                        "teamSide" to "HOME",
                        "playerUid" to participant.studentUid.trim(),
                        "playerName" to participant.displayName.trim().take(120),
                        "detail" to note.trim().take(300)
                    )
                )
            }
            Result.success(BackendMappers.str(resp.item, "id").ifBlank { FirestoreRepoHelpers.newId("lev") })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun correctOrVoidEvent(
        event: LiveSportsEvent,
        newValueDelta: Long,
        newNote: String,
        voidEvent: Boolean,
        reason: String
    ): Result<Unit> {
        val cleanReason = reason.trim()
        if (cleanReason.length < 3 || cleanReason.length > 300) {
            return Result.failure(IllegalArgumentException("Indica el motivo de la corrección (mínimo 3 caracteres)."))
        }
        if (!voidEvent && (newValueDelta < -50L || newValueDelta > 50L || newValueDelta == 0L)) {
            return Result.failure(IllegalArgumentException("El nuevo valor debe estar entre -50 y 50 (distinto de cero)."))
        }
        return try {
            requireUid()
            if (!voidEvent && event.sessionId.isNotBlank()) {
                FirestoreRepoHelpers.callApi("sports", "live_events") {
                    apiProvider().createLiveSportsEvent(
                        event.sessionId,
                        mapOf(
                            "minute" to 0,
                            "eventType" to "${event.metricKey}_CORRECTION".take(60),
                            "teamSide" to "NEUTRAL",
                            "playerUid" to event.studentUid.ifBlank { null },
                            "playerName" to event.participantName.take(120),
                            "detail" to "$cleanReason (${newNote.trim()}) [$newValueDelta]".take(300)
                        )
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveProvisionalRanking(report: PlayerRankingReport): Result<String> {
        val validationError = com.example.util.AiProposalApprovalPolicy.validateProvisionalRanking(report)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val rankingId = report.id.ifBlank { FirestoreRepoHelpers.newId("top") }
        return try {
            requireUid()
            provisionalRankings[rankingId] = report.copy(
                id = rankingId,
                status = LiveRankingStatus.PENDING_APPROVAL.name,
                publicVisibility = false
            )
            RealtimeSyncBus.notifyChanged("rankings")
            Result.success(rankingId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun approveAndPublishRanking(report: PlayerRankingReport, approver: UserAccount): Result<Unit> {
        return try {
            val uid = requireUid()
            val current = provisionalRankings[report.id] ?: report
            if (!com.example.util.AiProposalApprovalPolicy.canTransitionRankingStatus(
                    current.parsedStatus,
                    LiveRankingStatus.APPROVED_PUBLISHED
                )
            ) {
                throw com.example.util.OptimisticConflictException(
                    "Este TOP ya fue revisado (${current.status}) y no puede volver a aprobarse."
                )
            }
            val season = current.periodKey.trim().ifBlank { LiveRankingPeriod.EVENT.name }.take(40)
            current.entries.take(60).forEachIndexed { idx, entry ->
                if (entry.studentUid.trim().length >= 3) {
                    val _upserted = FirestoreRepoHelpers.callApi("sports", "rankings") {
                        apiProvider().upsertPlayerRanking(
                            mutableMapOf<String, Any?>(
                                "season" to season,
                                "studentUid" to entry.studentUid.trim(),
                                "points" to entry.score.toInt().coerceAtLeast(0),
                                "matchesPlayed" to entry.participationCount.toInt().coerceAtLeast(0),
                                "rankPosition" to (entry.position.toInt().takeIf { it >= 1 } ?: (idx + 1))
                            ).apply {
                                if (current.disciplineId.isNotBlank()) put("disciplineId", current.disciplineId)
                            }
                        )
                    }
                }
            }
            provisionalRankings[report.id] = current.copy(
                status = LiveRankingStatus.APPROVED_PUBLISHED.name,
                approvedByUid = uid,
                approvedByName = approver.fullName.trim().take(140),
                rejectionReason = ""
            )
            RealtimeSyncBus.notifyChanged("rankings")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun rejectRanking(report: PlayerRankingReport, reason: String): Result<Unit> {
        val cleanReason = reason.trim().ifBlank { "Rechazado por revisión del profesor." }.take(300)
        return try {
            val uid = requireUid()
            val current = provisionalRankings[report.id] ?: report
            if (!com.example.util.AiProposalApprovalPolicy.canTransitionRankingStatus(
                    current.parsedStatus,
                    LiveRankingStatus.REJECTED
                )
            ) {
                throw com.example.util.OptimisticConflictException(
                    "Este TOP ya fue revisado (${current.status}) y no puede rechazarse."
                )
            }
            provisionalRankings[report.id] = current.copy(
                status = LiveRankingStatus.REJECTED.name,
                rejectionReason = cleanReason,
                approvedByUid = uid
            )
            RealtimeSyncBus.notifyChanged("rankings")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val COL_SESSIONS = "liveSportsSessions"
        const val COL_EVENTS = "liveSportsEvents"
        const val COL_RANKINGS = "playerRankings"
    }
}
