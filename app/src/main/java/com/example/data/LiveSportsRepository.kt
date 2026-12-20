package com.example.data

import android.content.Context
import com.example.R
import com.example.model.LiveActivityType
import com.example.model.LiveDisciplineMetric
import com.example.model.LiveParticipantRef
import com.example.model.LiveRankingPeriod
import com.example.model.LiveRankingStatus
import com.example.model.LiveSessionStatus
import com.example.model.LiveSportsEvent
import com.example.model.LiveSportsSession
import com.example.model.LiveTrackingMode
import com.example.model.PlayerRankingEntry
import com.example.model.PlayerRankingReport
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.LimaTime
import com.example.util.LiveSportsEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Firestore repository for LIVE SPORTS sessions, structured statistical events,
 * and teacher-approved TOP player ranking reports.
 * Always targets the configured named Firestore database and aligns queries 1:1 with firestore.rules.
 */
class LiveSportsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sesión requerida.")

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    private inline fun <reified T> observeQuery(
        path: String,
        crossinline buildQuery: () -> Query
    ): Flow<List<T>> = flow {
        val uid = requireUid()
        emitAll(
            buildQuery().snapshots()
                .map { it.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSessions(role: UserRole, uid: String): Flow<List<LiveSportsSession>> {
        if (uid.isBlank()) return flowOf(emptyList())
        return when {
            role.isAdminAccess -> observeQuery(COL_SESSIONS) { db.collection(COL_SESSIONS) }
            role == UserRole.TEACHER -> observeQuery(COL_SESSIONS) {
                db.collection(COL_SESSIONS).whereEqualTo("coachUid", uid)
            }
            else -> flowOf(emptyList())
        }
    }

    fun observeEventsForSession(role: UserRole, uid: String, sessionId: String): Flow<List<LiveSportsEvent>> {
        if (uid.isBlank() || sessionId.isBlank()) return flowOf(emptyList())
        return when {
            role.isAdminAccess -> observeQuery(COL_EVENTS) {
                db.collection(COL_EVENTS).whereEqualTo("sessionId", sessionId)
            }
            role == UserRole.TEACHER -> observeQuery(COL_EVENTS) {
                db.collection(COL_EVENTS)
                    .whereEqualTo("sessionId", sessionId)
                    .whereEqualTo("coachUid", uid)
            }
            else -> flowOf(emptyList())
        }
    }

    fun observeRankings(role: UserRole, uid: String): Flow<List<PlayerRankingReport>> {
        if (uid.isBlank()) return flowOf(emptyList())
        return when {
            role.isAdminAccess -> observeQuery(COL_RANKINGS) { db.collection(COL_RANKINGS) }
            role == UserRole.TEACHER -> observeQuery(COL_RANKINGS) {
                db.collection(COL_RANKINGS).whereEqualTo("coachUid", uid)
            }
            role == UserRole.STUDENT -> observeQuery(COL_RANKINGS) {
                db.collection(COL_RANKINGS)
                    .whereEqualTo("status", LiveRankingStatus.APPROVED_PUBLISHED.name)
                    .whereArrayContains("participantUids", uid)
            }
            else -> flowOf(emptyList())
        }
    }

    suspend fun createSession(
        actor: UserAccount,
        title: String,
        activityType: LiveActivityType,
        disciplineId: String,
        disciplineName: String,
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

        val sessionId = newId("live")
        return try {
            val uid = requireUid()
            val payload = hashMapOf<String, Any>(
                "title" to cleanTitle,
                "activityType" to activityType.name,
                "trackingMode" to LiveTrackingMode.STATISTICAL_ONLY.name,
                "status" to LiveSessionStatus.DRAFT.name,
                "disciplineId" to disciplineId.trim(),
                "disciplineName" to disciplineName.trim().take(120),
                "groupId" to groupId.trim(),
                "groupName" to groupName.trim().take(120),
                "coachUid" to uid,
                "coachName" to actor.fullName.trim().take(140),
                "sessionDate" to LimaTime.todayDateStr(),
                "participants" to cleanParticipants.map { participantToMap(it) },
                "participantUids" to cleanParticipants.map { it.studentUid },
                "elapsedSeconds" to 0L,
                "totalEvents" to 0L,
                "publicVisibility" to false,
                "aiSummary" to "",
                "aiTrends" to emptyList<String>(),
                "aiModelUsed" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection(COL_SESSIONS).document(sessionId).set(payload).await()
            writeAuditBestEffort(
                action = "CREATE_LIVE_SESSION",
                entityType = COL_SESSIONS,
                entityId = sessionId,
                newSummary = "Sesión '$cleanTitle' (${activityType.spanishLabel}) en grupo $groupName"
            )
            Result.success(sessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "$COL_SESSIONS/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun updateSessionStatus(
        session: LiveSportsSession,
        newStatus: LiveSessionStatus,
        elapsedSeconds: Long
    ): Result<Unit> {
        val safeElapsed = elapsedSeconds.coerceIn(0L, 86_400L)
        return try {
            requireUid()
            val updates = hashMapOf<String, Any>(
                "status" to newStatus.name,
                "elapsedSeconds" to safeElapsed,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            when (newStatus) {
                LiveSessionStatus.LIVE -> updates["startedAt"] = FieldValue.serverTimestamp()
                LiveSessionStatus.PAUSED -> updates["pausedAt"] = FieldValue.serverTimestamp()
                LiveSessionStatus.FINISHED -> updates["finishedAt"] = FieldValue.serverTimestamp()
                LiveSessionStatus.DRAFT -> Unit
            }
            db.collection(COL_SESSIONS).document(session.id).update(updates).await()
            val auditAction = when (newStatus) {
                LiveSessionStatus.LIVE -> "START_LIVE_SESSION"
                LiveSessionStatus.PAUSED -> "PAUSE_LIVE_SESSION"
                LiveSessionStatus.FINISHED -> "FINISH_LIVE_SESSION"
                LiveSessionStatus.DRAFT -> "UPDATE_LIVE_SESSION"
            }
            writeAuditBestEffort(
                action = auditAction,
                entityType = COL_SESSIONS,
                entityId = session.id,
                previousSummary = session.status,
                newSummary = "${newStatus.name} (${LiveSportsEngine.formatDuration(safeElapsed)})"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$COL_SESSIONS/${session.id}")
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
            db.collection(COL_SESSIONS).document(sessionId).update(
                mapOf(
                    "aiSummary" to summary.trim().take(1200),
                    "aiTrends" to trends.map { it.trim().take(260) }.take(6),
                    "aiModelUsed" to modelUsed.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$COL_SESSIONS/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun recordEvent(
        session: LiveSportsSession,
        participant: LiveParticipantRef,
        metric: LiveDisciplineMetric,
        note: String = ""
    ): Result<String> {
        val err = LiveSportsEngine.validateEventForSession(
            session = session,
            studentUid = participant.studentUid,
            metricKey = metric.key,
            valueDelta = metric.defaultDelta
        )
        if (err != null) return Result.failure(IllegalArgumentException(err))
        if (session.parsedStatus == LiveSessionStatus.FINISHED) {
            return Result.failure(IllegalStateException("La sesión ya está finalizada. Puedes corregir registros existentes."))
        }

        val eventId = newId("lev")
        return try {
            val uid = requireUid()
            val payload = hashMapOf<String, Any>(
                "sessionId" to session.id,
                "groupId" to session.groupId,
                "disciplineId" to session.disciplineId,
                "coachUid" to session.coachUid,
                "studentUid" to participant.studentUid,
                "studentId" to participant.studentId.take(128),
                "participantName" to participant.displayName.take(140),
                "jerseyNumber" to participant.jerseyNumber.take(12),
                "metricKey" to metric.key,
                "metricLabel" to metric.label.take(80),
                "valueDelta" to metric.defaultDelta,
                "note" to note.trim().take(240),
                "corrected" to false,
                "correctionReason" to "",
                "correctedByUid" to "",
                "voided" to false,
                "recordedByUid" to uid,
                "recordedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            batch.set(db.collection(COL_EVENTS).document(eventId), payload)
            batch.update(
                db.collection(COL_SESSIONS).document(session.id),
                mapOf(
                    "totalEvents" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(eventId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "$COL_EVENTS/$eventId")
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
            val uid = requireUid()
            val safeDelta = if (voidEvent) event.valueDelta else newValueDelta
            db.collection(COL_EVENTS).document(event.id).update(
                mapOf(
                    "valueDelta" to safeDelta,
                    "note" to newNote.trim().take(240),
                    "voided" to voidEvent,
                    "corrected" to true,
                    "correctionReason" to cleanReason,
                    "correctedByUid" to uid,
                    "correctedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditBestEffort(
                action = "CORRECT_LIVE_EVENT",
                entityType = COL_EVENTS,
                entityId = event.id,
                previousSummary = "${event.metricKey}=${event.valueDelta}, voided=${event.voided}",
                newSummary = "${event.metricKey}=$safeDelta, voided=$voidEvent ($cleanReason)"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$COL_EVENTS/${event.id}")
            Result.failure(e)
        }
    }

    /**
     * Persists a provisional ranking report ALWAYS as PENDING_APPROVAL and publicVisibility = false.
     */
    suspend fun saveProvisionalRanking(report: PlayerRankingReport): Result<String> {
        val validationError = com.example.util.AiProposalApprovalPolicy.validateProvisionalRanking(report)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val rankingId = report.id.ifBlank { newId("top") }
        return try {
            val uid = requireUid()
            val payload = hashMapOf<String, Any>(
                "sessionId" to report.sessionId.take(128),
                "sessionTitle" to report.sessionTitle.take(160),
                "periodType" to (report.periodType.ifBlank { LiveRankingPeriod.EVENT.name }),
                "periodKey" to report.periodKey.take(32),
                "disciplineId" to report.disciplineId.take(128),
                "disciplineName" to report.disciplineName.take(120),
                "groupId" to report.groupId.take(128),
                "groupName" to report.groupName.take(120),
                "coachUid" to report.coachUid.take(128),
                "participantUids" to report.participantUids.distinct().take(60),
                "status" to LiveRankingStatus.PENDING_APPROVAL.name,
                "publicVisibility" to false,
                "generatedByAi" to report.generatedByAi,
                "aiModelUsed" to report.aiModelUsed.take(80),
                "overallSummary" to report.overallSummary.take(1200),
                "trends" to report.trends.map { it.take(260) }.take(6),
                "improvements" to report.improvements.map { it.take(260) }.take(6),
                "entries" to report.entries.take(60).map { entryToMap(it) },
                "approvedByUid" to "",
                "approvedByName" to "",
                "rejectionReason" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            batch.set(db.collection(COL_RANKINGS).document(rankingId), payload)
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth = auth,
                    actorUid = uid,
                    action = "GENERATE_AI_LIVE_RANKING",
                    entityType = COL_RANKINGS,
                    entityId = rankingId,
                    newSummary = "TOP provisional (${report.periodType}) para ${report.groupName} (${report.entries.size} jugadores, IA=${report.generatedByAi})"
                )
            )
            batch.commit().await()
            Result.success(rankingId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "$COL_RANKINGS/$rankingId")
            Result.failure(e)
        }
    }

    suspend fun approveAndPublishRanking(report: PlayerRankingReport, approver: UserAccount): Result<Unit> {
        return try {
            val uid = requireUid()
            val rankRef = db.collection(COL_RANKINGS).document(report.id)
            val logRef = db.collection("auditLogs").document(newId("log"))
            db.runTransaction { tx ->
                val snap = tx.get(rankRef)
                if (!snap.exists()) throw IllegalStateException("El reporte TOP ya no existe.")
                val rawStatus = snap.getString("status").orEmpty()
                val parsed = runCatching { LiveRankingStatus.valueOf(rawStatus) }
                    .getOrDefault(LiveRankingStatus.PENDING_APPROVAL)
                if (!com.example.util.AiProposalApprovalPolicy.canTransitionRankingStatus(parsed, LiveRankingStatus.APPROVED_PUBLISHED)) {
                    throw com.example.util.OptimisticConflictException(
                        "Este TOP ya fue revisado ($rawStatus) y no puede volver a aprobarse."
                    )
                }
                tx.update(
                    rankRef,
                    mapOf(
                        "status" to LiveRankingStatus.APPROVED_PUBLISHED.name,
                        "approvedByUid" to uid,
                        "approvedByName" to approver.fullName.trim().take(140),
                        "approvedAt" to FieldValue.serverTimestamp(),
                        "rejectionReason" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = uid,
                        action = "APPROVE_PLAYER_RANKING",
                        entityType = COL_RANKINGS,
                        entityId = report.id,
                        previousSummary = rawStatus.ifBlank { report.status },
                        newSummary = "Aprobado por ${approver.fullName} para grupo ${report.groupName}"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$COL_RANKINGS/${report.id}")
            Result.failure(e)
        }
    }

    suspend fun rejectRanking(report: PlayerRankingReport, reason: String): Result<Unit> {
        val cleanReason = reason.trim().ifBlank { "Rechazado por revisión del profesor." }.take(300)
        return try {
            val uid = requireUid()
            val rankRef = db.collection(COL_RANKINGS).document(report.id)
            val logRef = db.collection("auditLogs").document(newId("log"))
            db.runTransaction { tx ->
                val snap = tx.get(rankRef)
                if (!snap.exists()) throw IllegalStateException("El reporte TOP ya no existe.")
                val rawStatus = snap.getString("status").orEmpty()
                val parsed = runCatching { LiveRankingStatus.valueOf(rawStatus) }
                    .getOrDefault(LiveRankingStatus.PENDING_APPROVAL)
                if (!com.example.util.AiProposalApprovalPolicy.canTransitionRankingStatus(parsed, LiveRankingStatus.REJECTED)) {
                    throw com.example.util.OptimisticConflictException(
                        "Este TOP ya fue revisado ($rawStatus) y no puede rechazarse."
                    )
                }
                tx.update(
                    rankRef,
                    mapOf(
                        "status" to LiveRankingStatus.REJECTED.name,
                        "rejectionReason" to cleanReason,
                        "approvedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = uid,
                        action = "REJECT_PLAYER_RANKING",
                        entityType = COL_RANKINGS,
                        entityId = report.id,
                        previousSummary = rawStatus.ifBlank { report.status },
                        newSummary = "Rechazado: $cleanReason"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "$COL_RANKINGS/${report.id}")
            Result.failure(e)
        }
    }

    private suspend fun writeAuditBestEffort(
        action: String,
        entityType: String,
        entityId: String,
        newSummary: String,
        previousSummary: String = ""
    ) {
        val uid = auth.currentUser?.uid ?: return
        runCatching {
            db.collection("auditLogs").document(newId("log")).set(
                FirestoreRepoHelpers.auditPayload(
                    auth = auth,
                    actorUid = uid,
                    action = action,
                    entityType = entityType,
                    entityId = entityId,
                    previousSummary = previousSummary,
                    newSummary = newSummary
                )
            ).await()
        }
    }

    private fun participantToMap(p: LiveParticipantRef): Map<String, Any> = mapOf(
        "studentUid" to p.studentUid.trim(),
        "studentId" to p.studentId.trim().take(128),
        "displayName" to p.displayName.trim().take(140),
        "jerseyNumber" to p.jerseyNumber.trim().take(12)
    )

    private fun entryToMap(e: PlayerRankingEntry): Map<String, Any> = mapOf(
        "position" to e.position,
        "studentUid" to e.studentUid,
        "studentId" to e.studentId.take(128),
        "participantName" to e.participantName.take(140),
        "jerseyNumber" to e.jerseyNumber.take(12),
        "score" to e.score,
        "indicators" to e.indicators,
        "effectivenessPct" to e.effectivenessPct,
        "participationCount" to e.participationCount,
        "performanceSummary" to e.performanceSummary.take(600),
        "positionExplanation" to e.positionExplanation.take(600)
    )

    companion object {
        const val COL_SESSIONS = "liveSportsSessions"
        const val COL_EVENTS = "liveSportsEvents"
        const val COL_RANKINGS = "playerRankings"
    }
}
