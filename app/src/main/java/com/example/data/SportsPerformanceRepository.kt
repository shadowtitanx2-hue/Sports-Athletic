package com.example.data

import android.content.Context
import com.example.model.AchievementCategory
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.DocumentCategory
import com.example.model.InstitutionalDocument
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
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.util.LimaTime
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    private fun requireUid(): String = FirestoreRepoHelpers.requireUid(auth)

    fun observeEvaluations(role: UserRole, uid: String): Flow<List<SportEvaluation>> = when {
        role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT ->
            FirestoreRepoHelpers.observeRest("sports", "evaluations") {
                requireUid()
                val filterUid = if (role == UserRole.STUDENT) uid else null
                FirestoreRepoHelpers.callApi { apiProvider().getEvaluations(filterUid) }
                    .items
                    .map(BackendMappers::toSportEvaluation)
            }
        else -> flowOf(emptyList())
    }

    fun observeTrainingPlans(role: UserRole, @Suppress("unused") uid: String, groupId: String): Flow<List<TrainingPlan>> = when {
        role.isAdminAccess || role == UserRole.TEACHER || (role == UserRole.STUDENT && groupId.isNotBlank()) ->
            FirestoreRepoHelpers.observeRest("sports", "training_plans") {
                requireUid()
                FirestoreRepoHelpers.callApi { apiProvider().getTrainingPlans() }
                    .items
                    .map(BackendMappers::toTrainingPlan)
            }
        else -> flowOf(emptyList())
    }

    fun observeIncidents(role: UserRole, @Suppress("unused") uid: String): Flow<List<SportIncident>> {
        if (!role.isAdminAccess && role != UserRole.TEACHER) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "incidents") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getIncidents() }
                .items
                .map(BackendMappers::toSportIncident)
        }
    }

    fun observeAchievements(role: UserRole, uid: String): Flow<List<StudentAchievement>> = when {
        role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT ->
            FirestoreRepoHelpers.observeRest("sports", "achievements") {
                requireUid()
                val filterUid = if (role == UserRole.STUDENT) uid else null
                FirestoreRepoHelpers.callApi { apiProvider().getAchievements(filterUid) }
                    .items
                    .map(BackendMappers::toStudentAchievement)
            }
        else -> flowOf(emptyList())
    }

    fun observeStudentRequests(role: UserRole, @Suppress("unused") uid: String): Flow<List<StudentRequest>> {
        if (!role.isAdminAccess && role != UserRole.STUDENT) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("institutional", "student_requests") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getStudentRequests() }
                .items
                .map(BackendMappers::toStudentRequest)
        }
    }

    fun observeDocuments(role: UserRole): Flow<List<InstitutionalDocument>> {
        if (role == UserRole.GUEST) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("institutional", "documents") {
            requireUid()
            val list = FirestoreRepoHelpers.callApi { apiProvider().getInstitutionalDocuments() }
                .items
                .map(BackendMappers::toInstitutionalDocument)
            if (role.isAdminAccess) {
                list
            } else {
                val allowed = when (role) {
                    UserRole.TEACHER -> setOf("ALL", "TEACHERS")
                    UserRole.STUDENT -> setOf("ALL", "STUDENTS")
                    else -> setOf("ALL")
                }
                list.filter { it.active && it.audience in allowed }
            }
        }
    }

    fun observeUserNotifications(role: UserRole, @Suppress("unused") uid: String): Flow<List<UserNotification>> {
        if (role == UserRole.GUEST) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("notifications", "inbox") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getUserNotifications() }
                .items
                .map(BackendMappers::toUserNotification)
        }
    }

    fun observeNotificationDispatchLogs(role: UserRole): Flow<List<NotificationDispatchLog>> {
        if (!role.isAdminAccess) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("notifications", "dispatch_logs") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getNotificationDispatchLogs() }
                .items
                .map(BackendMappers::toNotificationDispatchLog)
        }
    }

    fun observeSportsTops(role: UserRole): Flow<List<SportsTopEntry>> = when {
        role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT ->
            FirestoreRepoHelpers.observeRest("sports", "tops") {
                requireUid()
                val list = FirestoreRepoHelpers.callApi { apiProvider().getSportsTops() }
                    .items
                    .map(BackendMappers::toSportsTopEntry)
                when {
                    role.isAdminAccess -> list
                    role == UserRole.TEACHER -> list.filter { it.visibleToTeachers }
                    role == UserRole.STUDENT -> list.filter { it.visibleToStudents }
                    else -> emptyList()
                }
            }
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
        return try {
            requireUid()
            val comments = listOf(evaluation.periodLabel.trim(), evaluation.objectiveSummary.trim(), evaluation.observations.trim())
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .take(500)
            FirestoreRepoHelpers.callApi("sports", "evaluations") {
                apiProvider().createEvaluation(
                    mapOf(
                        "studentUid" to evaluation.studentUid.trim(),
                        "groupId" to evaluation.groupId.trim(),
                        "technicalScore" to evaluation.technicalScore.coerceIn(0.0, 20.0),
                        "tacticalScore" to evaluation.tacticalScore.coerceIn(0.0, 20.0),
                        "physicalScore" to evaluation.physicalScore.coerceIn(0.0, 20.0),
                        "attitudeScore" to evaluation.attitudeScore.coerceIn(0.0, 20.0),
                        "comments" to comments
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveTrainingPlan(plan: TrainingPlan): Result<Unit> {
        if (plan.groupId.isBlank() || plan.title.trim().length < 2 || plan.objective.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Grupo, título y objetivo son obligatorios."))
        }
        return try {
            requireUid()
            val cleanDate = plan.planDate.trim().take(10).let {
                if (Regex("""\d{4}-\d{2}-\d{2}""").matches(it)) it else SportsAnalyticsCalculator.todayLimaIso()
            }
            val apiStatus = when (plan.status.trim().uppercase()) {
                "DRAFT", "PUBLISHED", "COMPLETED", "ARCHIVED" -> plan.status.trim().uppercase()
                else -> "PUBLISHED"
            }
            if (plan.id.isBlank()) {
                FirestoreRepoHelpers.callApi("sports", "training_plans") {
                    apiProvider().createTrainingPlan(
                        mapOf(
                            "groupId" to plan.groupId.trim(),
                            "title" to plan.title.trim().take(160),
                            "objective" to plan.objective.trim().take(400),
                            "microcycle" to plan.activitiesSummary.trim().take(80),
                            "sessionDate" to cleanDate,
                            "status" to apiStatus
                        )
                    )
                }
            } else {
                FirestoreRepoHelpers.callApi("sports", "training_plans") {
                    apiProvider().updateTrainingPlan(
                        plan.id.trim(),
                        mapOf(
                            "title" to plan.title.trim().take(160),
                            "objective" to plan.objective.trim().take(400),
                            "microcycle" to plan.activitiesSummary.trim().take(80),
                            "sessionDate" to cleanDate,
                            "status" to apiStatus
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

    suspend fun saveIncident(incident: SportIncident): Result<Unit> {
        if (incident.groupId.isBlank() || incident.title.trim().length < 2 || incident.description.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Grupo, título y descripción son obligatorios."))
        }
        if (incident.studentUid.trim().length < 3) {
            return Result.failure(IllegalArgumentException("Selecciona un deportista para registrar la incidencia."))
        }
        return try {
            requireUid()
            val mergedDesc = "${incident.title.trim()}: ${incident.description.trim()}"
                .let { if (it.length < 3) it.padEnd(3, '.') else it }
                .take(600)
            FirestoreRepoHelpers.callApi("sports", "incidents") {
                apiProvider().createIncident(
                    mapOf(
                        "studentUid" to incident.studentUid.trim(),
                        "groupId" to incident.groupId.trim(),
                        "severity" to incident.parsedSeverity.name,
                        "category" to incident.title.trim().take(40).ifBlank { "INCIDENCIA" },
                        "description" to mergedDesc
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun grantAchievement(
        studentUid: String,
        @Suppress("unused") studentName: String,
        @Suppress("unused") groupId: String,
        @Suppress("unused") disciplineId: String,
        title: String,
        description: String,
        category: AchievementCategory,
        @Suppress("unused") periodLabel: String,
        @Suppress("unused") awardedByName: String
    ): Result<Unit> {
        if (studentUid.isBlank() || title.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Selecciona un alumno e ingresa un título de logro."))
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("sports", "achievements") {
                apiProvider().createAchievement(
                    mapOf(
                        "studentUid" to studentUid.trim(),
                        "title" to title.trim().take(160),
                        "description" to description.trim().take(400),
                        "badgeCode" to category.name.take(40),
                        "points" to 10
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitStudentRequest(
        @Suppress("unused") studentName: String,
        @Suppress("unused") groupId: String,
        type: StudentRequestType,
        subject: String,
        details: String,
        @Suppress("unused") relatedDate: String
    ): Result<Unit> {
        if (subject.trim().length < 2 || details.trim().length < 3) {
            return Result.failure(IllegalArgumentException("Asunto y detalle son obligatorios."))
        }
        return try {
            requireUid()
            val mappedType = when (type) {
                StudentRequestType.ABSENCE_JUSTIFICATION -> "PERMISO"
                StudentRequestType.PROFILE_UPDATE -> "OTRO"
                StudentRequestType.ADMIN_INQUIRY -> "CONSTANCIA"
            }
            val safeSubject = subject.trim().let { if (it.length < 3) it.padEnd(3, '.') else it }.take(160)
            val safeDetails = details.trim().let { if (it.length < 5) it.padEnd(5, '.') else it }.take(2000)
            FirestoreRepoHelpers.callApi("institutional", "student_requests") {
                apiProvider().createStudentRequest(
                    mapOf(
                        "requestType" to mappedType,
                        "subject" to safeSubject,
                        "description" to safeDetails
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reviewStudentRequest(
        request: StudentRequest,
        newStatus: StudentRequestStatus,
        resolutionNotes: String,
        @Suppress("unused") reviewerName: String
    ): Result<Unit> {
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("institutional", "student_requests") {
                apiProvider().reviewStudentRequest(
                    request.id,
                    mapOf(
                        "status" to newStatus.name,
                        "responseNotes" to resolutionNotes.trim().take(500)
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
        val id = existingId.ifBlank { FirestoreRepoHelpers.newId("doc") }
        val normalizedAudience = when (audience) {
            TargetAudience.STUDENTS -> TargetAudience.STUDENTS.name
            TargetAudience.TEACHERS -> TargetAudience.TEACHERS.name
            else -> TargetAudience.ALL.name
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("institutional", "documents") {
                apiProvider().upsertInstitutionalDocument(
                    mapOf(
                        "id" to id,
                        "title" to title.trim().take(160),
                        "category" to category.name.take(40),
                        "content" to "${summary.trim()}\n\n${contentBody.trim()}".take(8000),
                        "documentUrl" to externalUrl.trim().take(400),
                        "version" to versionLabel.trim().ifBlank { "1.0" }.take(32),
                        "audience" to normalizedAudience,
                        "published" to active
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("notifications", "inbox") {
                apiProvider().markUserNotificationRead(notificationId)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markAllNotificationsRead(notifications: List<UserNotification>): Result<Int> {
        return try {
            val uid = requireUid()
            val unread = notifications.filter {
                !it.isRead && it.id.isNotBlank() && (it.recipientUid.isBlank() || it.recipientUid == uid)
            }
            var marked = 0
            unread.forEach { notif ->
                FirestoreRepoHelpers.callApi("notifications", "inbox") {
                    apiProvider().markUserNotificationRead(notif.id)
                }
                marked++
            }
            Result.success(marked)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
            if (computed.isEmpty()) return Result.success(0)
            val sorted = computed.sortedByDescending { it.participationScore }.take(200)
            val entriesPayload = sorted.mapIndexed { idx, entry ->
                mutableMapOf<String, Any?>(
                    "studentUid" to entry.studentUid,
                    "studentName" to entry.displayName.trim().ifBlank { "Deportista" }.take(140),
                    "metricValue" to entry.participationScore.coerceAtLeast(0.0),
                    "rankPosition" to (idx + 1)
                ).apply {
                    if (entry.disciplineId.isNotBlank()) put("disciplineId", entry.disciplineId)
                }
            }
            FirestoreRepoHelpers.callApi("sports", "tops") {
                apiProvider().recomputeSportsTops(
                    mapOf(
                        "periodKey" to periodLabel.trim().ifBlank { "Periodo Actual" }.take(40),
                        "entries" to entriesPayload
                    )
                )
            }
            Result.success(sorted.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
