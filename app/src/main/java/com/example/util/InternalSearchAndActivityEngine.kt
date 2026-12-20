package com.example.util

import com.example.model.AcademyEvent
import com.example.model.Announcement
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.MatchStatus
import com.example.model.SessionStatus
import com.example.model.SportsTvItem
import com.example.model.SportsTvLifecycleStatus
import com.example.model.SportsTvVisibility
import com.example.model.StudentAchievement
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.TeamCallUp
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.ui.components.ExpansionModuleKey

enum class SearchEntityType(val labelEs: String) {
    STUDENT("Alumnos"),
    GROUP("Grupos"),
    TEACHER("Profesores"),
    DISCIPLINE("Disciplinas"),
    TOURNAMENT("Torneos"),
    ANNOUNCEMENT("Comunicados"),
    TRAINING("Entrenamientos"),
    VIDEO("Vídeos"),
    EVENT("Eventos")
}

data class SearchResultItem(
    val id: String,
    val type: SearchEntityType,
    val title: String,
    val subtitle: String,
    val dateLabel: String = "",
    val targetModuleKey: ExpansionModuleKey? = null,
    val badge: String = ""
)

enum class ActivityFeedType(val labelEs: String) {
    ANNOUNCEMENT("Comunicado"),
    SESSION_COMPLETED("Sesión finalizada"),
    CALL_UP("Convocatoria"),
    MATCH_RESULT("Resultado deportivo"),
    VIDEO_PUBLISHED("Vídeo publicado"),
    ACHIEVEMENT("Logro aprobado"),
    ADMIN_CHANGE("Cambio de agenda")
}

data class ActivityFeedItem(
    val id: String,
    val type: ActivityFeedType,
    val title: String,
    val subtitle: String,
    val dateIso: String,
    val referenceId: String
)

/**
 * Role-gated internal search and recent activity feed builder.
 * Distinct from immutable `auditLogs` — never exposes other users' private records to students.
 */
object InternalSearchAndActivityEngine {

    fun searchAuthorized(
        role: UserRole,
        currentUid: String,
        currentGroupId: String,
        query: String,
        typeFilter: SearchEntityType? = null,
        students: List<StudentProfile> = emptyList(),
        groups: List<TrainingGroup> = emptyList(),
        teachers: List<TeacherProfile> = emptyList(),
        disciplines: List<Discipline> = emptyList(),
        tournaments: List<Tournament> = emptyList(),
        announcements: List<Announcement> = emptyList(),
        sessions: List<ClassSession> = emptyList(),
        videos: List<SportsTvItem> = emptyList(),
        events: List<AcademyEvent> = emptyList()
    ): List<SearchResultItem> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        if (role == UserRole.GUEST) return emptyList()

        val isAdmin = role.isAdminAccess
        val isTeacher = role == UserRole.TEACHER
        val coachedGroupIds = if (isTeacher) {
            groups.filter { it.coachUid == currentUid || currentUid in it.additionalCoachUids }.map { it.id }.toSet()
        } else emptySet()

        fun matches(vararg fields: String): Boolean = fields.any { it.lowercase().contains(q) }
        val results = mutableListOf<SearchResultItem>()

        if (typeFilter == null || typeFilter == SearchEntityType.STUDENT) {
            val allowedStudents = when {
                isAdmin -> students
                isTeacher -> students.filter { it.groupId in coachedGroupIds || it.coachUid == currentUid }
                else -> students.filter { it.userId == currentUid } // NEVER leak other students to a student
            }
            allowedStudents.distinctBy { it.id }.filter { matches(it.fullName, it.groupName) }.forEach { s ->
                results += SearchResultItem(
                    id = "stu_${s.id}",
                    type = SearchEntityType.STUDENT,
                    title = s.fullName.ifBlank { "Deportista" },
                    subtitle = s.groupName.ifBlank { "Sin grupo" },
                    badge = s.status
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.GROUP) {
            val allowedGroups = when {
                isAdmin -> groups
                isTeacher -> groups.filter { it.id in coachedGroupIds }
                else -> groups.filter { it.id == currentGroupId || currentUid in it.studentUids }
            }
            allowedGroups.distinctBy { it.id }.filter { matches(it.name, it.coachName, it.facilityName) }.forEach { g ->
                results += SearchResultItem(
                    id = "grp_${g.id}",
                    type = SearchEntityType.GROUP,
                    title = g.name,
                    subtitle = "Prof.: ${g.coachName.ifBlank { "Sin asignar" }}",
                    badge = g.status
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.TEACHER) {
            teachers.distinctBy { it.id }.filter { matches(it.fullName, it.specialty) }.forEach { t ->
                results += SearchResultItem(
                    id = "tch_${t.id}",
                    type = SearchEntityType.TEACHER,
                    title = t.fullName.ifBlank { "Profesor" },
                    subtitle = t.specialty.ifBlank { "Entrenamiento deportivo" },
                    badge = t.status
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.DISCIPLINE) {
            disciplines.distinctBy { it.id }.filter { matches(it.name, it.description) }.forEach { d ->
                results += SearchResultItem(
                    id = "disc_${d.id}",
                    type = SearchEntityType.DISCIPLINE,
                    title = d.name,
                    subtitle = d.description.ifBlank { "Disciplina oficial" },
                    badge = d.status
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.TOURNAMENT) {
            tournaments.distinctBy { it.id }.filter { matches(it.name, it.disciplineName, it.venue, it.seasonLabel) }.forEach { t ->
                results += SearchResultItem(
                    id = "trn_${t.id}",
                    type = SearchEntityType.TOURNAMENT,
                    title = t.name,
                    subtitle = "${t.disciplineName} · ${t.seasonLabel}",
                    dateLabel = t.startDate,
                    targetModuleKey = ExpansionModuleKey.TOURNAMENTS,
                    badge = t.parsedStatus.spanishLabel
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.ANNOUNCEMENT) {
            val allowedAnns = announcements.filter { a ->
                a.active && (isAdmin || !a.publishStatus.equals("SCHEDULED", ignoreCase = true)) &&
                    (isAdmin || a.targetUids.isEmpty() || currentUid in a.targetUids)
            }
            allowedAnns.distinctBy { it.id }.filter { matches(it.title, it.body, it.reason) }.forEach { a ->
                results += SearchResultItem(
                    id = "ann_${a.id}",
                    type = SearchEntityType.ANNOUNCEMENT,
                    title = a.title,
                    subtitle = a.body.take(90),
                    dateLabel = a.affectedDate,
                    badge = a.parsedPriority.name
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.TRAINING) {
            val allowedSessions = when {
                isAdmin -> sessions
                isTeacher -> sessions.filter { it.coachUid == currentUid || it.groupId in coachedGroupIds }
                else -> sessions.filter { it.groupId == currentGroupId || currentUid in it.participantUids }
            }
            allowedSessions.distinctBy { it.id }.filter { matches(it.groupName, it.facilityName, it.sessionDate, it.notes) }.forEach { s ->
                results += SearchResultItem(
                    id = "ses_${s.id}",
                    type = SearchEntityType.TRAINING,
                    title = "Sesión: ${s.groupName}",
                    subtitle = "${s.facilityName.ifBlank { "Sede" }} · ${s.parsedStatus.name}",
                    dateLabel = s.sessionDate,
                    badge = s.parsedStatus.name
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.VIDEO) {
            val allowedVideos = videos.filter { v ->
                if (isAdmin || isTeacher) true
                else v.resolvedLifecycleStatus == SportsTvLifecycleStatus.PUBLISHED &&
                    (v.parsedVisibility != SportsTvVisibility.GROUP || v.groupId == currentGroupId)
            }
            allowedVideos.distinctBy { it.id }.filter { matches(it.title, it.summary, it.groupName, it.disciplineName) }.forEach { v ->
                results += SearchResultItem(
                    id = "vid_${v.id}",
                    type = SearchEntityType.VIDEO,
                    title = v.title,
                    subtitle = "${v.disciplineName.ifBlank { "SPORTS TV" }} · ${v.resolvedCategory.spanishLabel}",
                    dateLabel = v.eventDate,
                    targetModuleKey = ExpansionModuleKey.SPORTS_TV,
                    badge = v.resolvedLifecycleStatus.spanishLabel
                )
            }
        }

        if (typeFilter == null || typeFilter == SearchEntityType.EVENT) {
            events.distinctBy { it.id }.filter { matches(it.title, it.description, it.location) }.forEach { e ->
                results += SearchResultItem(
                    id = "evt_${e.id}",
                    type = SearchEntityType.EVENT,
                    title = e.title,
                    subtitle = e.location.ifBlank { "Evento institucional" },
                    dateLabel = e.eventDate,
                    badge = e.status
                )
            }
        }

        return results.sortedByDescending { it.dateLabel }.take(60)
    }

    fun buildRecentActivityFeed(
        role: UserRole,
        currentUid: String,
        announcements: List<Announcement> = emptyList(),
        sessions: List<ClassSession> = emptyList(),
        callUps: List<TeamCallUp> = emptyList(),
        matches: List<TournamentMatch> = emptyList(),
        sportsTv: List<SportsTvItem> = emptyList(),
        achievements: List<StudentAchievement> = emptyList(),
        currentGroupId: String = "",
        limit: Int = 50
    ): List<ActivityFeedItem> {
        if (role == UserRole.GUEST) return emptyList()
        val isAdmin = role.isAdminAccess
        val isTeacher = role == UserRole.TEACHER
        val items = mutableListOf<ActivityFeedItem>()

        announcements
            .filter { a ->
                a.active &&
                    (isAdmin || !a.publishStatus.equals("SCHEDULED", ignoreCase = true)) &&
                    (isAdmin || a.targetUids.isEmpty() || currentUid.isBlank() || currentUid in a.targetUids)
            }
            .forEach { a ->
                items += ActivityFeedItem(
                    id = "feed_ann_${a.id}",
                    type = ActivityFeedType.ANNOUNCEMENT,
                    title = a.title,
                    subtitle = a.affectedGroupsLabel.ifBlank { a.parsedAudience.name },
                    dateIso = a.affectedDate.ifBlank { "0000-00-00" },
                    referenceId = a.id
                )
            }

        sessions
            .filter { s ->
                (s.parsedStatus == SessionStatus.FINISHED || s.parsedStatus == SessionStatus.CANCELLED) &&
                    (isAdmin || isTeacher || currentGroupId.isBlank() || s.groupId == currentGroupId || currentUid in s.participantUids)
            }
            .forEach { s ->
                val cancelled = s.parsedStatus == SessionStatus.CANCELLED
                items += ActivityFeedItem(
                    id = "feed_ses_${s.id}",
                    type = if (cancelled) ActivityFeedType.ADMIN_CHANGE else ActivityFeedType.SESSION_COMPLETED,
                    title = if (cancelled) "Sesión cancelada: ${s.groupName}" else "Sesión finalizada: ${s.groupName}",
                    subtitle = if (cancelled) s.cancelReason.ifBlank { "Reprogramada/suspendida" } else s.facilityName,
                    dateIso = s.sessionDate,
                    referenceId = s.id
                )
            }

        callUps
            .filter { c ->
                c.status != "DRAFT" &&
                    (isAdmin || isTeacher || currentUid.isBlank() || currentUid in c.participantUids)
            }
            .forEach { c ->
                items += ActivityFeedItem(
                    id = "feed_cu_${c.id}",
                    type = ActivityFeedType.CALL_UP,
                    title = c.title.ifBlank { "Convocatoria ${c.groupName}" },
                    subtitle = "${c.groupName} · ${c.participantUids.size} convocado(s)",
                    dateIso = c.eventDate,
                    referenceId = c.id
                )
            }

        matches
            .filter { it.parsedStatus == MatchStatus.FINISHED }
            .forEach { m ->
                items += ActivityFeedItem(
                    id = "feed_m_${m.id}",
                    type = ActivityFeedType.MATCH_RESULT,
                    title = "${m.homeTeamName} ${m.homeScore} - ${m.awayScore} ${m.awayTeamName}",
                    subtitle = m.tournamentName,
                    dateIso = m.matchDate,
                    referenceId = m.id
                )
            }

        sportsTv
            .filter { v ->
                v.resolvedLifecycleStatus == SportsTvLifecycleStatus.PUBLISHED &&
                    (isAdmin || isTeacher || v.parsedVisibility != SportsTvVisibility.GROUP || currentGroupId.isBlank() || v.groupId == currentGroupId)
            }
            .forEach { v ->
                items += ActivityFeedItem(
                    id = "feed_tv_${v.id}",
                    type = ActivityFeedType.VIDEO_PUBLISHED,
                    title = v.title,
                    subtitle = v.resolvedCategory.spanishLabel,
                    dateIso = v.eventDate,
                    referenceId = v.id
                )
            }

        achievements
            .filter { a ->
                a.published && a.approvalStatus == "APPROVED" &&
                    (isAdmin || isTeacher || a.hallOfFame || currentUid.isBlank() || a.studentUid == currentUid)
            }
            .forEach { a ->
                items += ActivityFeedItem(
                    id = "feed_ach_${a.id}",
                    type = ActivityFeedType.ACHIEVEMENT,
                    title = "${a.title} — ${a.studentName}",
                    subtitle = a.parsedCategory.spanishLabel,
                    dateIso = a.awardedDate,
                    referenceId = a.id
                )
            }

        return items
            .distinctBy { it.id }
            .sortedByDescending { it.dateIso }
            .take(limit)
    }
}
