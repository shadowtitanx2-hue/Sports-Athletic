package com.example.util

import com.example.model.AccountStatus
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.FeeStatus
import com.example.model.SessionStatus
import com.example.model.SportEvaluation
import com.example.model.SportsTvItem
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.TrainingGroup
import com.example.model.TrainingIntelligenceSummary
import com.example.model.TrainingPlan
import com.example.model.UserAccount
import kotlin.math.roundToInt

enum class InconsistencySeverity(val labelEs: String) {
    HIGH("Alta"),
    MEDIUM("Media"),
    LOW("Baja")
}

data class DataInconsistencyItem(
    val id: String,
    val severity: InconsistencySeverity,
    val category: String,
    val title: String,
    val detail: String,
    val recommendedAction: String
)

/**
 * Pure, deterministic intelligence helpers grounded strictly in real academy records.
 * Never fabricates missing numbers and never mutates documents automatically.
 */
object TrainingAndAdminIntelligenceEngine {

    fun analyzeTrainingSession(
        session: ClassSession,
        attendance: List<AttendanceRecord>,
        plans: List<TrainingPlan>,
        evaluations: List<SportEvaluation>,
        sportsTvItems: List<SportsTvItem>
    ): TrainingIntelligenceSummary {
        val missing = mutableListOf<String>()

        val matchingPlan = plans.firstOrNull {
            !it.isTemplate && it.groupId == session.groupId && it.planDate == session.sessionDate
        } ?: plans.firstOrNull {
            !it.isTemplate && it.groupId == session.groupId && it.planDate.isBlank()
        }

        if (matchingPlan == null) {
            missing += "Sin plan de entrenamiento vinculado para esta fecha/grupo."
        }

        val sessionAttendance = attendance
            .filter {
                (it.sessionId.isNotBlank() && it.sessionId == session.id) ||
                    (it.sessionId.isBlank() && it.groupId == session.groupId && it.sessionDate == session.sessionDate)
            }
            .distinctBy { "${it.sessionId.ifBlank { it.id }}|${it.studentUid}" }

        if (sessionAttendance.isEmpty()) {
            missing += "Sin registros de asistencia para esta sesión."
        }

        val present = sessionAttendance.count { it.parsedStatus == AttendanceStatus.PRESENT }
        val late = sessionAttendance.count { it.parsedStatus == AttendanceStatus.LATE }
        val excused = sessionAttendance.count { it.parsedStatus == AttendanceStatus.EXCUSED }
        val absent = sessionAttendance.count { it.parsedStatus == AttendanceStatus.ABSENT }
        val total = sessionAttendance.size
        val rate = if (total == 0) null else (((present + late + excused) * 1000.0) / total).roundToInt() / 10.0

        val sessionEvals = evaluations
            .filter {
                it.groupId == session.groupId &&
                    (it.evaluationDate == session.sessionDate ||
                        (session.sessionDate.length >= 7 && it.evaluationDate.startsWith(session.sessionDate.take(7))))
            }
            .distinctBy { it.id.ifBlank { "${it.studentUid}|${it.evaluationDate}|${it.overallScore}" } }

        if (sessionEvals.isEmpty()) {
            missing += "Sin evaluaciones deportivas registradas en el periodo de esta sesión."
        }
        val avgEval = if (sessionEvals.isEmpty()) null else ((sessionEvals.map { it.overallScore }.average() * 10.0).roundToInt() / 10.0)

        val linkedVideos = sportsTvItems.filter {
            it.linkedSessionId == session.id ||
                (it.groupId == session.groupId && it.eventDate == session.sessionDate && session.sessionDate.isNotBlank())
        }.distinctBy { it.id }

        if (linkedVideos.isEmpty()) {
            missing += "Sin vídeos vinculados a esta sesión en SPORTS TV."
        }

        val observations = buildList {
            if (session.notes.isNotBlank()) add("Sesión: ${session.notes.trim()}")
            if (session.cancelReason.isNotBlank()) add("Motivo de cancelación: ${session.cancelReason.trim()}")
            sessionAttendance.mapNotNull { rec ->
                rec.sportObservation.trim().takeIf { it.isNotBlank() }?.let { "Asistencia: $it" }
            }.distinct().take(6).forEach { add(it) }
        }
        if (observations.isEmpty()) {
            missing += "Sin observaciones docentes registradas."
        }

        val activities = when {
            matchingPlan != null && matchingPlan.orderedBlocks.isNotEmpty() ->
                matchingPlan.orderedBlocks.map { "${it.name} (${it.durationMinutes} min)" }
            matchingPlan != null && matchingPlan.activitiesSummary.isNotBlank() ->
                matchingPlan.activitiesSummary.split('\n', ';').map { it.trim() }.filter { it.isNotBlank() }
            else -> emptyList()
        }

        val duration = (session.endMinutes - session.startMinutes).coerceAtLeast(0L)
            .takeIf { it > 0L } ?: (matchingPlan?.durationMinutes ?: 0L)

        return TrainingIntelligenceSummary(
            sessionId = session.id,
            sessionDate = session.sessionDate,
            groupName = session.groupName.ifBlank { "Grupo sin nombre" },
            statusLabel = session.parsedStatus.name,
            durationMinutes = duration,
            planTitle = matchingPlan?.title.orEmpty(),
            objective = matchingPlan?.objective.orEmpty(),
            plannedActivities = activities,
            totalAttendanceRecords = total,
            presentCount = present,
            lateCount = late,
            excusedCount = excused,
            absentCount = absent,
            attendanceRatePct = rate,
            evaluationCount = sessionEvals.size,
            averageEvaluationScore = avgEval,
            linkedVideoCount = linkedVideos.size,
            teacherObservations = observations,
            missingDataNotes = missing
        )
    }

    fun detectInstitutionalInconsistencies(
        students: List<StudentProfile>,
        teachers: List<TeacherProfile>,
        groups: List<TrainingGroup>,
        sessions: List<ClassSession>,
        attendance: List<AttendanceRecord>,
        fees: List<StudentFee>,
        users: List<UserAccount> = emptyList(),
        todayIso: String = LimaTime.todayDateStr()
    ): List<DataInconsistencyItem> {
        val findings = mutableListOf<DataInconsistencyItem>()

        // 1. Active students without group
        val activeNoGroup = students.filter {
            it.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) && it.groupId.isBlank()
        }
        if (activeNoGroup.isNotEmpty()) {
            findings += DataInconsistencyItem(
                id = "inc_students_no_group",
                severity = InconsistencySeverity.MEDIUM,
                category = "Alumnos",
                title = "${activeNoGroup.size} alumno(s) activo(s) sin grupo asignado",
                detail = "Los deportistas activos sin grupo no aparecen en asistencia ni convocatorias grupales.",
                recommendedAction = "Asignar grupo desde Catálogo y Listas."
            )
        }

        // 2. Active groups without assigned coach
        val groupsNoCoach = groups.filter {
            it.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) && it.coachUid.isBlank()
        }
        if (groupsNoCoach.isNotEmpty()) {
            val names = groupsNoCoach.take(4).joinToString(", ") { it.name.ifBlank { it.id } }
            findings += DataInconsistencyItem(
                id = "inc_groups_no_coach",
                severity = InconsistencySeverity.HIGH,
                category = "Grupos",
                title = "${groupsNoCoach.size} grupo(s) activo(s) sin profesor titular",
                detail = "Afectados: $names${if (groupsNoCoach.size > 4) "…" else ""}.",
                recommendedAction = "Asignar profesor responsable en Gestión de Grupos."
            )
        }

        // 3. Inactive coach still assigned to an active group
        val inactiveTeacherUids = teachers
            .filterNot { it.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) }
            .map { it.userId }
            .filter { it.isNotBlank() }
            .toSet()
        val groupsWithInactiveCoach = groups.filter {
            it.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) &&
                it.coachUid.isNotBlank() && it.coachUid in inactiveTeacherUids
        }
        if (groupsWithInactiveCoach.isNotEmpty()) {
            findings += DataInconsistencyItem(
                id = "inc_groups_inactive_coach",
                severity = InconsistencySeverity.HIGH,
                category = "Grupos",
                title = "${groupsWithInactiveCoach.size} grupo(s) con profesor inactivo",
                detail = "Grupos activos vinculados a cuentas de profesor no activas.",
                recommendedAction = "Reasignar profesor activo para continuidad operativa."
            )
        }

        // 4. Sessions with missing facility or invalid time window
        val badTimeSessions = sessions.filter { it.startMinutes >= it.endMinutes }
        if (badTimeSessions.isNotEmpty()) {
            findings += DataInconsistencyItem(
                id = "inc_sessions_bad_time",
                severity = InconsistencySeverity.HIGH,
                category = "Horarios",
                title = "${badTimeSessions.size} sesión(es) con horario inválido",
                detail = "La hora de inicio es mayor o igual a la hora de fin.",
                recommendedAction = "Corregir rango horario en Horarios y Clases."
            )
        }
        val noFacilitySessions = sessions.filter {
            it.parsedStatus != SessionStatus.CANCELLED && it.facilityId.isBlank() && it.facilityName.isBlank()
        }
        if (noFacilitySessions.isNotEmpty()) {
            findings += DataInconsistencyItem(
                id = "inc_sessions_no_facility",
                severity = InconsistencySeverity.LOW,
                category = "Horarios",
                title = "${noFacilitySessions.size} sesión(es) sin sede/cancha asignada",
                detail = "Asignar instalación mejora la comunicación en agenda y convocatorias.",
                recommendedAction = "Completar instalación en la sesión correspondiente."
            )
        }

        // 5. Finished sessions without attendance records
        val attendedSessionIds = attendance.map { it.sessionId }.filter { it.isNotBlank() }.toSet()
        val finishedWithoutAttendance = sessions.filter {
            it.parsedStatus == SessionStatus.FINISHED && it.id !in attendedSessionIds
        }
        if (finishedWithoutAttendance.isNotEmpty()) {
            findings += DataInconsistencyItem(
                id = "inc_finished_no_attendance",
                severity = InconsistencySeverity.MEDIUM,
                category = "Asistencia",
                title = "${finishedWithoutAttendance.size} sesión(es) finalizada(s) sin asistencia",
                detail = "Impide calcular tasas reales de asistencia y constancia para esas fechas.",
                recommendedAction = "Solicitar al profesor registrar o confirmar la asistencia."
            )
        }

        // 6. Duplicate attendance records for the same (sessionId, studentUid)
        val duplicateAttendanceGroups = attendance
            .filter { it.sessionId.isNotBlank() && it.studentUid.isNotBlank() }
            .groupBy { "${it.sessionId}|${it.studentUid}" }
            .filterValues { it.size > 1 }
        if (duplicateAttendanceGroups.isNotEmpty()) {
            val extraCount = duplicateAttendanceGroups.values.sumOf { it.size - 1 }
            findings += DataInconsistencyItem(
                id = "inc_duplicate_attendance",
                severity = InconsistencySeverity.HIGH,
                category = "Asistencia",
                title = "$extraCount registro(s) duplicado(s) de asistencia",
                detail = "Se detectaron múltiples registros para el mismo alumno y sesión (${duplicateAttendanceGroups.size} par(es)). Los motores de estadísticas los deduplican automáticamente.",
                recommendedAction = "Depurar registros duplicados en asistencia tras validar el estado correcto."
            )
        }

        // 7. Overdue fees
        val overdueFees = fees.filter { it.effectiveStatus(todayIso) == FeeStatus.VENCIDO }
        if (overdueFees.isNotEmpty()) {
            findings += DataInconsistencyItem(
                id = "inc_overdue_fees",
                severity = InconsistencySeverity.MEDIUM,
                category = "Finanzas",
                title = "${overdueFees.size} mensualidad(es) en estado vencido",
                detail = "Solo informativo; la IA nunca modifica montos ni estados de pago.",
                recommendedAction = "Revisar seguimiento en Cuotas y Finanzas."
            )
        }

        // 8. Duplicate account emails (when user accounts provided)
        val duplicateEmails = users
            .map { it.email.trim().lowercase() }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
        if (duplicateEmails.isNotEmpty()) {
            findings += DataInconsistencyItem(
                id = "inc_duplicate_emails",
                severity = InconsistencySeverity.HIGH,
                category = "Usuarios",
                title = "${duplicateEmails.size} correo(s) duplicado(s) en perfiles",
                detail = "Correos repetidos pueden causar confusión al vincular invitaciones.",
                recommendedAction = "Auditar perfiles duplicados desde Gestión de Usuarios."
            )
        }

        return findings.sortedBy { it.severity.ordinal }
    }
}
