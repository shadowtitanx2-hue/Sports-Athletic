package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AchievementCategory
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.DocumentCategory
import com.example.model.IncidentSeverity
import com.example.model.IncidentStatus
import com.example.model.InstitutionalDocument
import com.example.model.NotificationCategory
import com.example.model.NotificationDispatchLog
import com.example.model.SportEvaluation
import com.example.model.SportIncident
import com.example.model.SportsTopEntry
import com.example.model.StudentAchievement
import com.example.model.StudentProfile
import com.example.model.StudentRequest
import com.example.model.StudentRequestStatus
import com.example.model.StudentRequestType
import com.example.model.TargetAudience
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.UserNotification
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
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
import com.example.util.LimaTime
import java.util.UUID
import kotlin.math.roundToInt

object SportsAnalyticsCalculator {
    fun todayLimaIso(): String = LimaTime.todayDateStr()

    fun computeSportsTopsEntries(
        students: List<StudentProfile>,
        groups: List<TrainingGroup>,
        attendance: List<AttendanceRecord>,
        evaluations: List<SportEvaluation>,
        achievements: List<StudentAchievement>,
        periodLabel: String,
        visibleToStudents: Boolean,
        visibleToTeachers: Boolean,
        updatedByUid: String
    ): List<SportsTopEntry> {
        val groupMap = groups.associateBy { it.id }
        val activeStudents = students.filter { it.status == "ACTIVE" && it.userId.isNotBlank() }

        val dedupedAttendance = attendance.distinctBy { rec ->
            val key = rec.sessionId.ifBlank { rec.id }.ifBlank { rec.sessionDate }
            "${key.trim()}|${rec.studentUid.trim()}"
        }
        val dedupedEvaluations = evaluations.distinctBy { ev ->
            ev.id.ifBlank { "${ev.studentUid}|${ev.periodLabel}|${ev.evaluationDate}|${ev.overallScore}" }
        }
        val dedupedAchievements = achievements
            .filter {
                it.approvalStatus.isBlank() ||
                    it.approvalStatus == com.example.model.AchievementApprovalStatus.APPROVED.name
            }
            .distinctBy { ach ->
                ach.id.ifBlank { "${ach.studentUid}|${ach.title.trim().lowercase()}|${ach.seasonLabel}" }
            }

        return activeStudents.map { student ->
            val stuAttendance = dedupedAttendance.filter { it.studentUid == student.userId }
                .sortedBy { it.sessionDate }
            val totalAtt = stuAttendance.size
            val presentOrExcused = stuAttendance.count {
                it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.EXCUSED
            }
            val lateCount = stuAttendance.count { it.parsedStatus == AttendanceStatus.LATE }
            val attendedCount = presentOrExcused + lateCount

            val attendanceRate = if (totalAtt == 0) 0.0 else ((attendedCount * 100.0) / totalAtt)
            val punctualityRate = if (attendedCount == 0) 0.0 else ((presentOrExcused * 100.0) / attendedCount)

            var streak = 0L
            for (record in stuAttendance.asReversed()) {
                if (record.parsedStatus == AttendanceStatus.PRESENT || record.parsedStatus == AttendanceStatus.LATE) {
                    streak++
                } else {
                    break
                }
            }

            val stuEvals = dedupedEvaluations.filter { it.studentUid == student.userId }
            val avgEvalScore = if (stuEvals.isEmpty()) 0.0 else stuEvals.map { it.overallScore }.average()
            val stuAchievements = dedupedAchievements.filter { it.studentUid == student.userId }
            val recognitionsCount = stuAchievements.size.toLong()

            val participationScore = (
                (attendanceRate * 0.45) +
                    (punctualityRate * 0.25) +
                    ((avgEvalScore / 20.0) * 100.0 * 0.20) +
                    (recognitionsCount.coerceAtMost(5) * 2.0)
                ).coerceIn(0.0, 100.0)

            val group = groupMap[student.groupId]
            SportsTopEntry(
                id = "top_${student.userId}",
                studentUid = student.userId,
                displayName = student.fullName.ifBlank { "Deportista" },
                groupId = student.groupId.ifBlank { group?.id ?: "general" },
                groupName = student.groupName.ifBlank { group?.name ?: "Sin grupo" },
                disciplineId = student.disciplineId.ifBlank { group?.disciplineId.orEmpty() },
                categoryId = student.categoryId.ifBlank { group?.categoryId.orEmpty() },
                periodLabel = periodLabel.ifBlank { "Periodo Actual" },
                attendanceRate = (attendanceRate * 10.0).roundToInt() / 10.0,
                constancyStreak = streak,
                punctualityRate = (punctualityRate * 10.0).roundToInt() / 10.0,
                participationScore = (participationScore * 10.0).roundToInt() / 10.0,
                progressScore = (avgEvalScore * 10.0).roundToInt() / 10.0,
                recognitionsCount = recognitionsCount,
                visibleToStudents = visibleToStudents,
                visibleToTeachers = visibleToTeachers,
                updatedByUid = updatedByUid
            )
        }
    }
}

class SportsPerformanceRepository(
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

    fun observeEvaluations(role: UserRole, uid: String): Flow<List<SportEvaluation>> = when {
        role.isAdminAccess -> observeQuery("sportEvaluations") { db.collection("sportEvaluations") }
        role == UserRole.TEACHER -> observeQuery("sportEvaluations") { db.collection("sportEvaluations").whereEqualTo("coachUid", uid) }
        role == UserRole.STUDENT -> observeQuery("sportEvaluations") { db.collection("sportEvaluations").whereEqualTo("studentUid", uid) }
        else -> flowOf(emptyList())
    }

    fun observeTrainingPlans(role: UserRole, uid: String, groupId: String): Flow<List<TrainingPlan>> = when {
        role.isAdminAccess -> observeQuery("trainingPlans") { db.collection("trainingPlans") }
        role == UserRole.TEACHER -> observeQuery("trainingPlans") {
            db.collection("trainingPlans").whereEqualTo("coachUid", uid)
        }
        role == UserRole.STUDENT && groupId.isNotBlank() -> observeQuery("trainingPlans") {
            db.collection("trainingPlans")
                .whereEqualTo("groupId", groupId)
                .whereEqualTo("status", "ACTIVE")
                .whereEqualTo("isTemplate", false)
                .whereEqualTo("approvalStatus", "APPROVED")
        }
        else -> flowOf(emptyList())
    }

    fun observeIncidents(role: UserRole, uid: String): Flow<List<SportIncident>> {
        if (!role.isAdminAccess && role != UserRole.TEACHER) return flowOf(emptyList())
        return observeQuery("sportIncidents") {
            val col = db.collection("sportIncidents")
            if (role.isAdminAccess) col else col.whereEqualTo("coachUid", uid)
        }
    }

    fun observeAchievements(role: UserRole, uid: String): Flow<List<StudentAchievement>> = when {
        role.isAdminAccess -> observeQuery("studentAchievements") { db.collection("studentAchievements") }
        role == UserRole.TEACHER -> observeQuery("studentAchievements") { db.collection("studentAchievements").whereEqualTo("awardedByUid", uid) }
        role == UserRole.STUDENT -> observeQuery("studentAchievements") { db.collection("studentAchievements").whereEqualTo("studentUid", uid) }
        else -> flowOf(emptyList())
    }

    fun observeStudentRequests(role: UserRole, uid: String): Flow<List<StudentRequest>> {
        if (!role.isAdminAccess && role != UserRole.STUDENT) return flowOf(emptyList())
        return observeQuery("studentRequests") {
            val col = db.collection("studentRequests")
            if (role.isAdminAccess) col else col.whereEqualTo("studentUid", uid)
        }
    }

    fun observeDocuments(role: UserRole): Flow<List<InstitutionalDocument>> {
        if (role == UserRole.GUEST) return flowOf(emptyList())
        return observeQuery("institutionalDocuments") {
            val col = db.collection("institutionalDocuments")
            if (role.isAdminAccess) {
                col
            } else {
                val allowed = when (role) {
                    UserRole.TEACHER -> listOf("ALL", "TEACHERS")
                    UserRole.STUDENT -> listOf("ALL", "STUDENTS")
                    else -> listOf("ALL")
                }
                col.whereEqualTo("active", true).whereIn("audience", allowed)
            }
        }
    }

    fun observeUserNotifications(role: UserRole, uid: String): Flow<List<UserNotification>> {
        if (role == UserRole.GUEST) return flowOf(emptyList())
        return observeQuery("userNotifications") {
            val col = db.collection("userNotifications")
            if (role.isAdminAccess) col else col.whereEqualTo("recipientUid", uid)
        }
    }

    fun observeNotificationDispatchLogs(role: UserRole): Flow<List<NotificationDispatchLog>> {
        if (!role.isAdminAccess) return flowOf(emptyList())
        return observeQuery("notificationDispatchLogs") {
            db.collection("notificationDispatchLogs")
        }
    }

    fun observeSportsTops(role: UserRole): Flow<List<SportsTopEntry>> = when {
        role.isAdminAccess -> observeQuery("sportsTopsEntries") { db.collection("sportsTopsEntries") }
        role == UserRole.TEACHER -> observeQuery("sportsTopsEntries") { db.collection("sportsTopsEntries").whereEqualTo("visibleToTeachers", true) }
        role == UserRole.STUDENT -> observeQuery("sportsTopsEntries") { db.collection("sportsTopsEntries").whereEqualTo("visibleToStudents", true) }
        else -> flowOf(emptyList())
    }

    suspend fun saveEvaluation(evaluation: SportEvaluation): Result<Unit> {
        if (evaluation.studentUid.isBlank() || evaluation.groupId.isBlank() || evaluation.periodLabel.isBlank()) {
            return Result.failure(IllegalArgumentException("Alumno, grupo y periodo son obligatorios."))
        }
        if (com.example.util.AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("${evaluation.objectiveSummary} ${evaluation.observations}")) {
            return Result.failure(
                IllegalArgumentException("Bloqueado por política formativa: no se permiten evaluaciones médicas, peso ni medidas o apariencia corporal.")
            )
        }
        val overall = ((evaluation.technicalScore + evaluation.tacticalScore + evaluation.physicalScore + evaluation.attitudeScore) / 4.0)
        val roundedOverall = (overall * 10.0).roundToInt() / 10.0
        val id = evaluation.id.ifBlank { newId("eval") }
        return try {
            val actorUid = requireUid()
            val coachUid = evaluation.coachUid.ifBlank { actorUid }
            val batch = db.batch()
            val payload = mutableMapOf<String, Any>(
                "studentUid" to evaluation.studentUid.trim(),
                "studentName" to evaluation.studentName.trim().ifBlank { "Deportista" },
                "groupId" to evaluation.groupId.trim(),
                "groupName" to evaluation.groupName.trim(),
                "disciplineId" to evaluation.disciplineId.trim(),
                "categoryId" to evaluation.categoryId.trim(),
                "coachUid" to coachUid,
                "coachName" to evaluation.coachName.trim(),
                "periodLabel" to evaluation.periodLabel.trim(),
                "evaluationDate" to evaluation.evaluationDate.ifBlank { SportsAnalyticsCalculator.todayLimaIso() },
                "technicalScore" to evaluation.technicalScore.coerceIn(0.0, 20.0),
                "tacticalScore" to evaluation.tacticalScore.coerceIn(0.0, 20.0),
                "physicalScore" to evaluation.physicalScore.coerceIn(0.0, 20.0),
                "attitudeScore" to evaluation.attitudeScore.coerceIn(0.0, 20.0),
                "overallScore" to roundedOverall,
                "objectiveSummary" to evaluation.objectiveSummary.trim().take(400),
                "observations" to evaluation.observations.trim().take(1000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (evaluation.id.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(db.collection("sportEvaluations").document(id), payload)
            } else {
                batch.update(db.collection("sportEvaluations").document(id), payload)
            }
            val evalDate = evaluation.evaluationDate.ifBlank { SportsAnalyticsCalculator.todayLimaIso() }
            val notifDedupeKey = FirestoreRepoHelpers.safeDocId("eval", id, evaluation.studentUid.trim())
            val notifDocId = if (evaluation.id.isBlank()) {
                notifDedupeKey
            } else {
                FirestoreRepoHelpers.safeDocId("evalupd", id, evaluation.studentUid.trim(), System.currentTimeMillis().toString())
            }
            val evalGroupId = evaluation.groupId.trim()
            val evalNotifPayload = mutableMapOf<String, Any>(
                "recipientUid" to evaluation.studentUid.trim(),
                "senderUid" to actorUid,
                "title" to if (evaluation.id.isBlank()) "Nueva evaluación deportiva" else "Evaluación deportiva actualizada",
                "message" to "Periodo ${evaluation.periodLabel}: Promedio $roundedOverall/20 en ${evaluation.groupName}.",
                "category" to NotificationCategory.EVALUATIONS.name,
                "isRead" to false,
                "relatedEntityType" to "sportEvaluations",
                "relatedEntityId" to id,
                "eventDateLabel" to evalDate,
                "dedupeKey" to notifDocId,
                "targetTab" to "performance",
                "deepLinkEntityId" to id,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (evalGroupId.isNotBlank()) {
                evalNotifPayload["groupId"] = evalGroupId
            }
            batch.set(
                db.collection("userNotifications").document(notifDocId),
                evalNotifPayload
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth = auth,
                    actorUid = actorUid,
                    action = "SAVE_EVALUATION",
                    entityType = "sportEvaluations",
                    entityId = id,
                    newSummary = "${evaluation.studentName} (${evaluation.periodLabel}) = $roundedOverall/20"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sportEvaluations/$id")
            Result.failure(e)
        }
    }

    suspend fun saveTrainingPlan(plan: TrainingPlan): Result<Unit> {
        if (plan.groupId.isBlank() || plan.title.trim().length < 2 || plan.objective.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Grupo, título y objetivo son obligatorios."))
        }
        val id = plan.id.ifBlank { newId("plan") }
        return try {
            val actorUid = requireUid()
            val coachUid = plan.coachUid.ifBlank { actorUid }
            val batch = db.batch()
            val payload = mutableMapOf<String, Any>(
                "groupId" to plan.groupId.trim(),
                "groupName" to plan.groupName.trim(),
                "disciplineId" to plan.disciplineId.trim(),
                "coachUid" to coachUid,
                "coachName" to plan.coachName.trim(),
                "planDate" to plan.planDate.ifBlank { SportsAnalyticsCalculator.todayLimaIso() },
                "title" to plan.title.trim().take(160),
                "objective" to plan.objective.trim().take(500),
                "activitiesSummary" to plan.activitiesSummary.trim().take(2000),
                "durationMinutes" to plan.durationMinutes.coerceIn(15L, 360L),
                "status" to plan.status.ifBlank { "ACTIVE" },
                "isTemplate" to plan.isTemplate,
                "approvalStatus" to plan.approvalStatus.ifBlank { "APPROVED" },
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (plan.id.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(db.collection("trainingPlans").document(id), payload)
            } else {
                batch.update(db.collection("trainingPlans").document(id), payload)
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to actorUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
                    "action" to "SAVE_TRAINING_PLAN",
                    "entityType" to "trainingPlans",
                    "entityId" to id,
                    "newSummary" to "${plan.title.trim()} · ${plan.groupName}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "trainingPlans/$id")
            Result.failure(e)
        }
    }

    suspend fun saveIncident(incident: SportIncident): Result<Unit> {
        if (incident.groupId.isBlank() || incident.title.trim().length < 2 || incident.description.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Grupo, título y descripción son obligatorios."))
        }
        val id = incident.id.ifBlank { newId("inc") }
        return try {
            val actorUid = requireUid()
            val coachUid = incident.coachUid.ifBlank { actorUid }
            val batch = db.batch()
            val payload = mutableMapOf<String, Any>(
                "groupId" to incident.groupId.trim(),
                "groupName" to incident.groupName.trim(),
                "studentUid" to incident.studentUid.trim(),
                "studentName" to incident.studentName.trim(),
                "coachUid" to coachUid,
                "incidentDate" to incident.incidentDate.ifBlank { SportsAnalyticsCalculator.todayLimaIso() },
                "title" to incident.title.trim().take(160),
                "description" to incident.description.trim().take(1500),
                "severity" to incident.parsedSeverity.name,
                "followUpNotes" to incident.followUpNotes.trim().take(1000),
                "status" to incident.parsedStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (incident.id.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(db.collection("sportIncidents").document(id), payload)
            } else {
                batch.update(db.collection("sportIncidents").document(id), payload)
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to actorUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
                    "action" to "SAVE_INCIDENT",
                    "entityType" to "sportIncidents",
                    "entityId" to id,
                    "newSummary" to "${incident.title.trim()} (${incident.parsedSeverity.spanishLabel})",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sportIncidents/$id")
            Result.failure(e)
        }
    }

    suspend fun grantAchievement(
        studentUid: String,
        studentName: String,
        groupId: String,
        disciplineId: String,
        title: String,
        description: String,
        category: AchievementCategory,
        periodLabel: String,
        awardedByName: String
    ): Result<Unit> {
        if (studentUid.isBlank() || title.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Selecciona un alumno e ingresa un título de logro."))
        }
        val id = newId("ach")
        val today = SportsAnalyticsCalculator.todayLimaIso()
        return try {
            val actorUid = requireUid()
            val batch = db.batch()
            batch.set(
                db.collection("studentAchievements").document(id),
                mapOf(
                    "studentUid" to studentUid.trim(),
                    "studentName" to studentName.trim().ifBlank { "Deportista" },
                    "groupId" to groupId.trim(),
                    "disciplineId" to disciplineId.trim(),
                    "title" to title.trim().take(160),
                    "description" to description.trim().take(600),
                    "category" to category.name,
                    "periodLabel" to periodLabel.trim().take(60),
                    "awardedByUid" to actorUid,
                    "awardedByName" to awardedByName.trim().take(140),
                    "awardedDate" to today,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            val notifId = FirestoreRepoHelpers.safeDocId("ach", id, studentUid.trim())
            val achGroupId = groupId.trim()
            val achNotifPayload = mutableMapOf<String, Any>(
                "recipientUid" to studentUid.trim(),
                "senderUid" to actorUid,
                "title" to "¡Nuevo reconocimiento deportivo!",
                "message" to "Has recibido el logro '${title.trim()}' (${category.spanishLabel}).",
                "category" to NotificationCategory.ACHIEVEMENTS.name,
                "isRead" to false,
                "relatedEntityType" to "studentAchievements",
                "relatedEntityId" to id,
                "eventDateLabel" to today,
                "dedupeKey" to notifId,
                "targetTab" to "progress",
                "deepLinkEntityId" to id,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (achGroupId.isNotBlank()) {
                achNotifPayload["groupId"] = achGroupId
            }
            batch.set(
                db.collection("userNotifications").document(notifId),
                achNotifPayload
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth = auth,
                    actorUid = actorUid,
                    action = "GRANT_ACHIEVEMENT",
                    entityType = "studentAchievements",
                    entityId = id,
                    newSummary = "$studentName <- ${title.trim()}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "studentAchievements/$id")
            Result.failure(e)
        }
    }

    suspend fun submitStudentRequest(
        studentName: String,
        groupId: String,
        type: StudentRequestType,
        subject: String,
        details: String,
        relatedDate: String
    ): Result<Unit> {
        if (subject.trim().length < 2 || details.trim().length < 3) {
            return Result.failure(IllegalArgumentException("Asunto y detalle son obligatorios."))
        }
        val id = newId("sreq")
        return try {
            val uid = requireUid()
            val batch = db.batch()
            batch.set(
                db.collection("studentRequests").document(id),
                mapOf(
                    "studentUid" to uid,
                    "studentName" to studentName.trim().ifBlank { "Alumno" },
                    "groupId" to groupId.trim(),
                    "requestType" to type.name,
                    "subject" to subject.trim().take(160),
                    "details" to details.trim().take(1500),
                    "relatedDate" to relatedDate.trim().take(40),
                    "status" to StudentRequestStatus.PENDING.name,
                    "resolutionNotes" to "",
                    "reviewedByUid" to "",
                    "reviewedByName" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
                    "action" to "SUBMIT_STUDENT_REQUEST",
                    "entityType" to "studentRequests",
                    "entityId" to id,
                    "newSummary" to "${type.spanishLabel}: ${subject.trim().take(100)}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "studentRequests/$id")
            Result.failure(e)
        }
    }

    suspend fun reviewStudentRequest(
        request: StudentRequest,
        newStatus: StudentRequestStatus,
        resolutionNotes: String,
        reviewerName: String
    ): Result<Unit> {
        return try {
            val adminUid = requireUid()
            val batch = db.batch()
            batch.update(
                db.collection("studentRequests").document(request.id),
                mapOf(
                    "status" to newStatus.name,
                    "resolutionNotes" to resolutionNotes.trim().take(800),
                    "reviewedByUid" to adminUid,
                    "reviewedByName" to reviewerName.trim().take(140),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val reqNotifPayload = mutableMapOf<String, Any>(
                "recipientUid" to request.studentUid,
                "senderUid" to adminUid,
                "title" to "Solicitud ${newStatus.spanishLabel.lowercase()}",
                "message" to "Tu solicitud '${request.subject}' fue ${newStatus.spanishLabel.lowercase()}. ${resolutionNotes.trim()}".trim(),
                "category" to NotificationCategory.ADMINISTRATIVE.name,
                "isRead" to false,
                "relatedEntityType" to "studentRequests",
                "relatedEntityId" to request.id,
                "eventDateLabel" to SportsAnalyticsCalculator.todayLimaIso(),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (request.groupId.trim().isNotBlank()) {
                reqNotifPayload["groupId"] = request.groupId.trim()
            }
            batch.set(
                db.collection("userNotifications").document(newId("notif")),
                reqNotifPayload
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
                    "action" to "REVIEW_STUDENT_REQUEST",
                    "entityType" to "studentRequests",
                    "entityId" to request.id,
                    "newSummary" to "${request.studentName} -> ${newStatus.name}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "studentRequests/${request.id}")
            Result.failure(e)
        }
    }

    suspend fun saveInstitutionalDocument(
        title: String,
        summary: String,
        contentBody: String,
        category: DocumentCategory,
        audience: TargetAudience,
        externalUrl: String,
        versionLabel: String,
        active: Boolean,
        existingId: String = ""
    ): Result<Unit> {
        if (title.trim().length < 2 || summary.trim().length < 2 || contentBody.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Título, resumen y contenido son obligatorios."))
        }
        val id = existingId.ifBlank { newId("doc") }
        val normalizedAudience = when (audience) {
            TargetAudience.STUDENTS -> TargetAudience.STUDENTS.name
            TargetAudience.TEACHERS -> TargetAudience.TEACHERS.name
            else -> TargetAudience.ALL.name
        }
        return try {
            val adminUid = requireUid()
            val batch = db.batch()
            val payload = mutableMapOf<String, Any>(
                "title" to title.trim().take(160),
                "summary" to summary.trim().take(500),
                "contentBody" to contentBody.trim().take(6000),
                "category" to category.name,
                "audience" to normalizedAudience,
                "externalUrl" to externalUrl.trim().take(400),
                "versionLabel" to versionLabel.trim().ifBlank { "v1.0" }.take(40),
                "active" to active,
                "uploadedByUid" to adminUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (existingId.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(db.collection("institutionalDocuments").document(id), payload)
            } else {
                batch.update(db.collection("institutionalDocuments").document(id), payload)
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
                    "action" to "SAVE_INSTITUTIONAL_DOCUMENT",
                    "entityType" to "institutionalDocuments",
                    "entityId" to id,
                    "newSummary" to "${title.trim()} (${category.spanishLabel})",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "institutionalDocuments/$id")
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        return try {
            requireUid()
            db.collection("userNotifications").document(notificationId)
                .update("isRead", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "userNotifications/$notificationId")
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(notifications: List<UserNotification>): Result<Int> {
        return try {
            val uid = requireUid()
            val unread = notifications.filter {
                !it.isRead && it.id.isNotBlank() && (it.recipientUid.isBlank() || it.recipientUid == uid)
            }
            if (unread.isEmpty()) return Result.success(0)
            unread.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { notif ->
                    batch.update(
                        db.collection("userNotifications").document(notif.id),
                        "isRead",
                        true
                    )
                }
                batch.commit().await()
            }
            Result.success(unread.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "userNotifications")
            Result.failure(e)
        }
    }

    suspend fun recomputeAndPublishSportsTops(
        students: List<StudentProfile>,
        groups: List<TrainingGroup>,
        attendance: List<AttendanceRecord>,
        evaluations: List<SportEvaluation>,
        achievements: List<StudentAchievement>,
        periodLabel: String,
        visibleToStudents: Boolean,
        visibleToTeachers: Boolean
    ): Result<Int> {
        return try {
            val adminUid = requireUid()
            val computed = SportsAnalyticsCalculator.computeSportsTopsEntries(
                students = students,
                groups = groups,
                attendance = attendance,
                evaluations = evaluations,
                achievements = achievements,
                periodLabel = periodLabel,
                visibleToStudents = visibleToStudents,
                visibleToTeachers = visibleToTeachers,
                updatedByUid = adminUid
            )
            if (computed.isEmpty()) {
                return Result.success(0)
            }
            val chunks = computed.chunked(450)
            chunks.forEachIndexed { index, chunk ->
                val batch = db.batch()
                chunk.forEach { entry ->
                    batch.set(
                        db.collection("sportsTopsEntries").document(entry.id),
                        mapOf(
                            "studentUid" to entry.studentUid,
                            "displayName" to entry.displayName,
                            "groupId" to entry.groupId,
                            "groupName" to entry.groupName,
                            "disciplineId" to entry.disciplineId,
                            "categoryId" to entry.categoryId,
                            "periodLabel" to entry.periodLabel,
                            "attendanceRate" to entry.attendanceRate,
                            "constancyStreak" to entry.constancyStreak,
                            "punctualityRate" to entry.punctualityRate,
                            "participationScore" to entry.participationScore,
                            "progressScore" to entry.progressScore,
                            "recognitionsCount" to entry.recognitionsCount,
                            "visibleToStudents" to entry.visibleToStudents,
                            "visibleToTeachers" to entry.visibleToTeachers,
                            "updatedByUid" to adminUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                if (index == chunks.lastIndex) {
                    batch.set(
                        db.collection("auditLogs").document(newId("log")),
                        FirestoreRepoHelpers.auditPayload(
                            auth = auth,
                            actorUid = adminUid,
                            action = "RECOMPUTE_SPORTS_TOPS",
                            entityType = "sportsTopsEntries",
                            entityId = "batch_${computed.size}",
                            newSummary = "Actualizados ${computed.size} rankings ($periodLabel)"
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(computed.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "sportsTopsEntries")
            Result.failure(e)
        }
    }
}
