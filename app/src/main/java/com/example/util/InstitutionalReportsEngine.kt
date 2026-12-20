package com.example.util

import com.example.model.AccountStatus
import com.example.model.Announcement
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.AuditLogEntry
import com.example.model.Category
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.FeeStatus
import com.example.model.InventoryItem
import com.example.model.MatchStatus
import com.example.model.SessionStatus
import com.example.model.SportEvaluation
import com.example.model.SportsTvItem
import com.example.model.SportsTvLifecycleStatus
import com.example.model.StudentAchievement
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.TeamCallUp
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TrainingGroup
import com.example.model.UserRole
import kotlin.math.roundToInt

enum class InstitutionalReportType(
    val labelEs: String,
    val adminOnly: Boolean,
    val sourceCollection: String
) {
    ADMINISTRATIVE("Administrativo general", false, "students, teachers, trainingGroups, classSessions"),
    ATTENDANCE("Asistencia", false, "attendanceRecords"),
    GROUP("Por grupo", false, "trainingGroups, students, attendanceRecords"),
    TEACHER("Por profesor", false, "teachers, trainingGroups, classSessions"),
    SPORTS("Deportivo y evaluaciones", false, "sportEvaluations, studentAchievements"),
    TOURNAMENT("Torneos y partidos", false, "tournaments, tournamentMatches"),
    FINANCIAL("Financiero / mensualidades", true, "studentFees"),
    INVENTORY("Inventario deportivo", true, "inventoryItems"),
    ACTIVITY("Actividad institucional", false, "announcements, classSessions, teamCallUps, sportsTvItems")
}

data class ReportFilter(
    val startDateIso: String = "",
    val endDateIso: String = "",
    val groupId: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val seasonLabel: String = ""
) {
    fun matchesDate(dateIso: String): Boolean {
        val d = dateIso.trim().take(10)
        if (d.isBlank()) return startDateIso.isBlank() && endDateIso.isBlank() && seasonLabel.isBlank()
        if (startDateIso.isNotBlank() && d < startDateIso.take(10)) return false
        if (endDateIso.isNotBlank() && d > endDateIso.take(10)) return false
        if (seasonLabel.isNotBlank() && !d.startsWith(seasonLabel.take(4))) return false
        return true
    }

    fun summaryLabel(): String = buildList {
        if (seasonLabel.isNotBlank()) add("Temp. $seasonLabel")
        if (startDateIso.isNotBlank() || endDateIso.isNotBlank()) {
            add("${startDateIso.ifBlank { "…" }} a ${endDateIso.ifBlank { "…" }}")
        }
        if (groupId.isNotBlank()) add("Grupo filtrado")
        if (disciplineId.isNotBlank()) add("Disciplina filtrada")
        if (categoryId.isNotBlank()) add("Categoría filtrada")
    }.ifEmpty { listOf("Sin filtros adicionales") }.joinToString(" · ")
}

data class ReportDataSnapshot(
    val students: List<StudentProfile> = emptyList(),
    val teachers: List<TeacherProfile> = emptyList(),
    val groups: List<TrainingGroup> = emptyList(),
    val disciplines: List<Discipline> = emptyList(),
    val categories: List<Category> = emptyList(),
    val sessions: List<ClassSession> = emptyList(),
    val attendance: List<AttendanceRecord> = emptyList(),
    val evaluations: List<SportEvaluation> = emptyList(),
    val achievements: List<StudentAchievement> = emptyList(),
    val tournaments: List<Tournament> = emptyList(),
    val matches: List<TournamentMatch> = emptyList(),
    val callUps: List<TeamCallUp> = emptyList(),
    val fees: List<StudentFee> = emptyList(),
    val inventory: List<InventoryItem> = emptyList(),
    val announcements: List<Announcement> = emptyList(),
    val sportsTvItems: List<SportsTvItem> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val todayIso: String = LimaTime.todayDateStr()
)

data class DeduplicatedInstitutionalStats(
    val activeStudents: Int,
    val activeGroups: Int,
    val activeTeachers: Int,
    val attendancePct: Double,
    val attendanceTotalRecords: Int,
    val completedTrainings: Int,
    val cancelledSessions: Int,
    val tournamentParticipants: Int,
    val finishedMatches: Int,
    val achievementsCount: Int,
    val seasonEvalAvg: Double,
    val sportsTvPublishedCount: Int,
    val sources: Map<String, String>
)

data class ReportGenerationHistoryItem(
    val id: String,
    val reportType: String,
    val reportLabel: String,
    val format: String,
    val filterSummary: String,
    val rowCount: Int,
    val generatedAtIso: String
)

/**
 * Pure, deduplicated institutional statistics & 9-type report builder.
 * Minimizes PII (omits email, phone, DNI, address) and enforces admin-only restrictions
 * on financial and inventory reports.
 */
object InstitutionalReportsEngine {

    fun availableTypesFor(role: UserRole): List<InstitutionalReportType> = when {
        role.isAdminAccess -> InstitutionalReportType.entries
        role == UserRole.TEACHER -> InstitutionalReportType.entries.filterNot { it.adminOnly }
        else -> emptyList()
    }

    fun computeDeduplicatedInstitutionalStats(
        filter: ReportFilter,
        data: ReportDataSnapshot
    ): DeduplicatedInstitutionalStats {
        val groupsById = data.groups.associateBy { it.id }

        val filteredGroups = data.groups.distinctBy { it.id }.filter { g ->
            g.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) &&
                (filter.groupId.isBlank() || g.id == filter.groupId) &&
                (filter.disciplineId.isBlank() || g.disciplineId == filter.disciplineId) &&
                (filter.categoryId.isBlank() || g.categoryId == filter.categoryId)
        }
        val activeGroupIds = filteredGroups.map { it.id }.toSet()

        val filteredStudents = data.students.distinctBy { it.userId.ifBlank { it.id } }.filter { s ->
            s.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) &&
                (filter.groupId.isBlank() || s.groupId == filter.groupId) &&
                (filter.disciplineId.isBlank() || s.disciplineId == filter.disciplineId) &&
                (filter.categoryId.isBlank() || s.categoryId == filter.categoryId)
        }

        val activeTeachers = data.teachers.distinctBy { it.userId.ifBlank { it.id } }.count { t ->
            t.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) &&
                (filter.groupId.isBlank() || filteredGroups.any { it.coachUid == t.userId })
        }

        val filteredSessions = data.sessions.distinctBy { it.id }.filter { s ->
            filter.matchesDate(s.sessionDate) &&
                (filter.groupId.isBlank() || s.groupId == filter.groupId) &&
                (filter.disciplineId.isBlank() || s.disciplineId == filter.disciplineId) &&
                (filter.categoryId.isBlank() || s.categoryId == filter.categoryId)
        }
        val completedTrainings = filteredSessions.count { it.parsedStatus == SessionStatus.FINISHED }
        val cancelledSessions = filteredSessions.count { it.parsedStatus == SessionStatus.CANCELLED }

        val dedupedAttendance = data.attendance
            .distinctBy { "${it.sessionId.ifBlank { it.id }}|${it.studentUid}" }
            .filter { a ->
                val grp = groupsById[a.groupId]
                filter.matchesDate(a.sessionDate) &&
                    (filter.groupId.isBlank() || a.groupId == filter.groupId) &&
                    (filter.disciplineId.isBlank() || grp?.disciplineId == filter.disciplineId) &&
                    (filter.categoryId.isBlank() || grp?.categoryId == filter.categoryId)
            }
        val attended = dedupedAttendance.count {
            it.parsedStatus == AttendanceStatus.PRESENT ||
                it.parsedStatus == AttendanceStatus.LATE ||
                it.parsedStatus == AttendanceStatus.EXCUSED
        }
        val attendancePct = if (dedupedAttendance.isEmpty()) 0.0
        else ((attended * 1000.0) / dedupedAttendance.size).roundToInt() / 10.0

        val filteredTournaments = data.tournaments.distinctBy { it.id }.filter { t ->
            (filter.disciplineId.isBlank() || t.disciplineId == filter.disciplineId) &&
                (filter.categoryId.isBlank() || t.categoryId == filter.categoryId) &&
                (filter.seasonLabel.isBlank() || t.seasonLabel.contains(filter.seasonLabel, ignoreCase = true)) &&
                (filter.startDateIso.isBlank() && filter.endDateIso.isBlank() || filter.matchesDate(t.startDate))
        }
        val tournamentIds = filteredTournaments.map { it.id }.toSet()

        val filteredMatches = data.matches.distinctBy { it.id }.filter { m ->
            (tournamentIds.isEmpty() && filter.disciplineId.isBlank() && filter.categoryId.isBlank() && filter.seasonLabel.isBlank() ||
                m.tournamentId in tournamentIds) &&
                (filter.groupId.isBlank() || m.homeGroupId == filter.groupId || m.awayGroupId == filter.groupId) &&
                (filter.startDateIso.isBlank() && filter.endDateIso.isBlank() || filter.matchesDate(m.matchDate))
        }
        val finishedMatches = filteredMatches.count { it.parsedStatus == MatchStatus.FINISHED }

        val tournamentParticipantUids = data.callUps.distinctBy { it.id }
            .filter { c ->
                c.tournamentId.isNotBlank() &&
                    (tournamentIds.isEmpty() && filter.seasonLabel.isBlank() || c.tournamentId in tournamentIds) &&
                    (filter.groupId.isBlank() || c.groupId == filter.groupId) &&
                    (filter.disciplineId.isBlank() || c.disciplineId == filter.disciplineId)
            }
            .flatMap { it.participantUids }
            .filter { it.isNotBlank() }
            .toSet()

        val filteredEvals = data.evaluations
            .distinctBy { it.id.ifBlank { "${it.studentUid}|${it.periodLabel}|${it.evaluationDate}" } }
            .filter { e ->
                filter.matchesDate(e.evaluationDate) &&
                    (filter.groupId.isBlank() || e.groupId == filter.groupId) &&
                    (filter.disciplineId.isBlank() || e.disciplineId == filter.disciplineId) &&
                    (filter.categoryId.isBlank() || e.categoryId == filter.categoryId)
            }
        val evalAvg = if (filteredEvals.isEmpty()) 0.0
        else ((filteredEvals.map { it.overallScore }.average() * 10.0).roundToInt() / 10.0)

        val filteredAchievements = data.achievements
            .distinctBy { it.id.ifBlank { "${it.studentUid}|${it.title}|${it.seasonLabel}" } }
            .filter { a ->
                (filter.groupId.isBlank() || a.groupId == filter.groupId) &&
                    (filter.disciplineId.isBlank() || a.disciplineId == filter.disciplineId) &&
                    (filter.seasonLabel.isBlank() || a.seasonLabel.contains(filter.seasonLabel, ignoreCase = true)) &&
                    (filter.startDateIso.isBlank() && filter.endDateIso.isBlank() || filter.matchesDate(a.awardedDate))
            }

        val sportsTvPublished = data.sportsTvItems.distinctBy { it.id }.count { item ->
            item.resolvedLifecycleStatus == SportsTvLifecycleStatus.PUBLISHED &&
                (filter.groupId.isBlank() || item.groupId == filter.groupId) &&
                (filter.disciplineId.isBlank() || item.disciplineId == filter.disciplineId) &&
                (filter.startDateIso.isBlank() && filter.endDateIso.isBlank() && filter.seasonLabel.isBlank() ||
                    filter.matchesDate(item.eventDate))
        }

        // Fallback count of distinct participating groups if no call-ups linked to tournaments yet
        val tournamentParticipants = if (tournamentParticipantUids.isNotEmpty()) {
            tournamentParticipantUids.size
        } else {
            filteredMatches
                .flatMap { listOf(it.homeGroupId, it.awayGroupId) }
                .filter { it.isNotBlank() && (activeGroupIds.isEmpty() || it in activeGroupIds) }
                .distinct()
                .sumOf { gid -> filteredStudents.count { it.groupId == gid } }
        }

        return DeduplicatedInstitutionalStats(
            activeStudents = filteredStudents.size,
            activeGroups = filteredGroups.size,
            activeTeachers = activeTeachers,
            attendancePct = attendancePct,
            attendanceTotalRecords = dedupedAttendance.size,
            completedTrainings = completedTrainings,
            cancelledSessions = cancelledSessions,
            tournamentParticipants = tournamentParticipants,
            finishedMatches = finishedMatches,
            achievementsCount = filteredAchievements.size,
            seasonEvalAvg = evalAvg,
            sportsTvPublishedCount = sportsTvPublished,
            sources = mapOf(
                "Alumnos activos" to "students",
                "Grupos activos" to "trainingGroups",
                "Profesores activos" to "teachers",
                "Asistencia (%)" to "attendanceRecords (dedup.)",
                "Entrenamientos finalizados" to "classSessions",
                "Sesiones canceladas" to "classSessions",
                "Participación en torneos" to "teamCallUps / tournamentMatches",
                "Partidos finalizados" to "tournamentMatches",
                "Logros registrados" to "studentAchievements",
                "Promedio evaluaciones" to "sportEvaluations",
                "Vídeos SPORTS TV" to "sportsTvItems"
            )
        )
    }

    fun buildReportSpec(
        type: InstitutionalReportType,
        role: UserRole,
        filter: ReportFilter,
        data: ReportDataSnapshot
    ): Result<ExportReportSpec> {
        if (!role.isAdminAccess && role != UserRole.TEACHER) {
            return Result.failure(SecurityException("No tienes permiso para generar reportes institucionales."))
        }
        if (type.adminOnly && !role.isAdminAccess) {
            return Result.failure(SecurityException("El reporte ${type.labelEs} es exclusivo de administración."))
        }
        val subtitle = "${filter.summaryLabel()} · Fuente: ${type.sourceCollection} · PII minimizada"
        val groupsById = data.groups.associateBy { it.id }
        val disciplinesById = data.disciplines.associateBy { it.id }
        val dateStamp = data.todayIso.replace("-", "")

        val (headers, rows) = when (type) {
            InstitutionalReportType.ADMINISTRATIVE -> {
                val stats = computeDeduplicatedInstitutionalStats(filter, data)
                listOf("Indicador", "Valor", "Fuente") to listOf(
                    listOf("Alumnos activos", stats.activeStudents.toString(), "students"),
                    listOf("Grupos activos", stats.activeGroups.toString(), "trainingGroups"),
                    listOf("Profesores activos", stats.activeTeachers.toString(), "teachers"),
                    listOf("Asistencia (%)", "${stats.attendancePct}%", "attendanceRecords"),
                    listOf("Registros de asistencia", stats.attendanceTotalRecords.toString(), "attendanceRecords"),
                    listOf("Entrenamientos finalizados", stats.completedTrainings.toString(), "classSessions"),
                    listOf("Sesiones canceladas", stats.cancelledSessions.toString(), "classSessions"),
                    listOf("Participantes en torneos", stats.tournamentParticipants.toString(), "teamCallUps/matches"),
                    listOf("Partidos finalizados", stats.finishedMatches.toString(), "tournamentMatches"),
                    listOf("Logros registrados", stats.achievementsCount.toString(), "studentAchievements"),
                    listOf("Promedio evaluación (/20)", stats.seasonEvalAvg.toString(), "sportEvaluations"),
                    listOf("Vídeos SPORTS TV publicados", stats.sportsTvPublishedCount.toString(), "sportsTvItems")
                )
            }
            InstitutionalReportType.ATTENDANCE -> {
                val deduped = data.attendance
                    .distinctBy { "${it.sessionId.ifBlank { it.id }}|${it.studentUid}" }
                    .filter { a ->
                        val grp = groupsById[a.groupId]
                        filter.matchesDate(a.sessionDate) &&
                            (filter.groupId.isBlank() || a.groupId == filter.groupId) &&
                            (filter.disciplineId.isBlank() || grp?.disciplineId == filter.disciplineId) &&
                            (filter.categoryId.isBlank() || grp?.categoryId == filter.categoryId)
                    }
                    .sortedByDescending { it.sessionDate }
                listOf("Fecha", "Grupo", "Deportista", "Estado", "Origen") to deduped.map { a ->
                    listOf(
                        a.sessionDate,
                        groupsById[a.groupId]?.name ?: a.groupId,
                        a.studentName.ifBlank { a.studentUid.take(8) },
                        a.parsedStatus.name,
                        a.checkInSource
                    )
                }
            }
            InstitutionalReportType.GROUP -> {
                val filteredGroups = data.groups.distinctBy { it.id }.filter { g ->
                    (filter.groupId.isBlank() || g.id == filter.groupId) &&
                        (filter.disciplineId.isBlank() || g.disciplineId == filter.disciplineId) &&
                        (filter.categoryId.isBlank() || g.categoryId == filter.categoryId)
                }
                listOf("Grupo", "Disciplina", "Profesor", "Activos", "Capacidad", "Estado") to filteredGroups.map { g ->
                    val count = data.students.distinctBy { it.userId.ifBlank { it.id } }
                        .count { it.groupId == g.id && it.status.equals(AccountStatus.ACTIVE.name, true) }
                    listOf(
                        g.name,
                        disciplinesById[g.disciplineId]?.name.orEmpty(),
                        g.coachName.ifBlank { "Sin asignar" },
                        count.toString(),
                        g.capacity.toString(),
                        g.status
                    )
                }
            }
            InstitutionalReportType.TEACHER -> {
                val dedupedTeachers = data.teachers.distinctBy { it.userId.ifBlank { it.id } }
                listOf("Profesor", "Especialidad", "Grupos", "Sesiones fin.", "Estado") to dedupedTeachers.map { t ->
                    val gCount = data.groups.count { it.coachUid == t.userId && it.status.equals(AccountStatus.ACTIVE.name, true) }
                    val sCount = data.sessions.count {
                        it.coachUid == t.userId && it.parsedStatus == SessionStatus.FINISHED && filter.matchesDate(it.sessionDate)
                    }
                    listOf(t.fullName.ifBlank { t.userId.take(8) }, t.specialty.ifBlank { "General" }, gCount.toString(), sCount.toString(), t.status)
                }
            }
            InstitutionalReportType.SPORTS -> {
                val dedupedEvals = data.evaluations
                    .distinctBy { it.id.ifBlank { "${it.studentUid}|${it.periodLabel}|${it.evaluationDate}" } }
                    .filter { e ->
                        filter.matchesDate(e.evaluationDate) &&
                            (filter.groupId.isBlank() || e.groupId == filter.groupId) &&
                            (filter.disciplineId.isBlank() || e.disciplineId == filter.disciplineId) &&
                            (filter.categoryId.isBlank() || e.categoryId == filter.categoryId)
                    }
                    .sortedByDescending { it.evaluationDate }
                listOf("Fecha", "Periodo", "Grupo", "Deportista", "Nota (/20)") to dedupedEvals.map { e ->
                    listOf(e.evaluationDate, e.periodLabel, e.groupName, e.studentName.ifBlank { e.studentUid.take(8) }, "%.1f".format(e.overallScore))
                }
            }
            InstitutionalReportType.TOURNAMENT -> {
                val filtered = data.matches.distinctBy { it.id }.filter { m ->
                    (filter.disciplineId.isBlank() || m.disciplineId == filter.disciplineId) &&
                        (filter.groupId.isBlank() || m.homeGroupId == filter.groupId || m.awayGroupId == filter.groupId) &&
                        filter.matchesDate(m.matchDate)
                }.sortedByDescending { it.matchDate }
                listOf("Fecha", "Torneo", "Local", "Marcador", "Visitante", "Estado") to filtered.map { m ->
                    listOf(
                        m.matchDate,
                        m.tournamentName,
                        m.homeTeamName,
                        "${m.homeScore} - ${m.awayScore}",
                        m.awayTeamName,
                        m.parsedStatus.spanishLabel
                    )
                }
            }
            InstitutionalReportType.FINANCIAL -> {
                val filtered = data.fees.distinctBy { it.id }.filter { f ->
                    val grp = groupsById[f.groupId]
                    (filter.groupId.isBlank() || f.groupId == filter.groupId) &&
                        (filter.disciplineId.isBlank() || grp?.disciplineId == filter.disciplineId) &&
                        (filter.categoryId.isBlank() || grp?.categoryId == filter.categoryId) &&
                        (filter.seasonLabel.isBlank() || f.year.toString() == filter.seasonLabel.take(4)) &&
                        (filter.startDateIso.isBlank() && filter.endDateIso.isBlank() || filter.matchesDate(f.dueDate))
                }.sortedWith(compareByDescending<StudentFee> { it.year }.thenByDescending { it.month })
                listOf("Periodo", "Grupo", "Deportista", "Monto PEN", "Estado", "Método") to filtered.map { f ->
                    val eff = f.effectiveStatus(data.todayIso)
                    listOf(
                        "${f.year}-${f.month.toString().padStart(2, '0')}",
                        f.groupName.ifBlank { groupsById[f.groupId]?.name.orEmpty() },
                        f.studentName.ifBlank { f.studentUid.take(8) },
                        "%.2f".format(f.finalAmountPen),
                        eff.spanishLabel,
                        f.paymentMethod
                    )
                }
            }
            InstitutionalReportType.INVENTORY -> {
                val filtered = data.inventory.distinctBy { it.id }.filter { i ->
                    (filter.disciplineId.isBlank() || i.disciplineId == filter.disciplineId) &&
                        (filter.groupId.isBlank() || i.assignedGroupId == filter.groupId)
                }
                listOf("Artículo", "Categoría", "Total", "Prestado", "Disponible", "Condición") to filtered.map { i ->
                    listOf(
                        i.name,
                        i.category,
                        i.quantity.toString(),
                        i.loanedQuantity.toString(),
                        i.availableQuantity.toString(),
                        i.parsedCondition.spanishLabel
                    )
                }
            }
            InstitutionalReportType.ACTIVITY -> {
                val feed = InternalSearchAndActivityEngine.buildRecentActivityFeed(
                    role = role,
                    currentUid = "",
                    announcements = data.announcements,
                    sessions = data.sessions,
                    callUps = data.callUps,
                    matches = data.matches,
                    sportsTv = data.sportsTvItems,
                    achievements = data.achievements,
                    limit = 100
                ).filter { filter.matchesDate(it.dateIso) }
                listOf("Fecha", "Tipo", "Título", "Referencia") to feed.map { item ->
                    listOf(item.dateIso, item.type.labelEs, item.title, item.referenceId)
                }
            }
        }

        return Result.success(
            ExportReportSpec(
                filePrefix = "SAL_${type.name.lowercase()}_$dateStamp",
                title = "Reporte: ${type.labelEs}",
                subtitle = subtitle,
                sheetName = type.labelEs.take(30),
                headers = headers,
                rows = rows
            )
        )
    }
}
