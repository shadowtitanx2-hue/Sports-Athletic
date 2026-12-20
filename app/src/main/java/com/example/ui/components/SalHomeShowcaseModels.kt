package com.example.ui.components

import com.example.model.AcademyEvent
import com.example.model.AchievementApprovalStatus
import com.example.model.Announcement
import com.example.model.CallUpStatus
import com.example.model.ClassSession
import com.example.model.SessionStatus
import com.example.model.SportsTopEntry
import com.example.model.SportsTvItem
import com.example.model.StudentAchievement
import com.example.model.TeamCallUp
import com.example.model.Tournament
import com.example.model.TournamentStatus
import com.example.util.LimaTime
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class SalNewsCategory(val label: String) {
    ANUNCIO("Comunicado"),
    TORNEO("Torneo"),
    EVENTO("Evento"),
    CONVOCATORIA("Convocatoria"),
    LOGRO("Logro")
}

data class SalNewsSlide(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: SalNewsCategory,
    val dateLabel: String,
    val targetTab: String,
    val entityId: String,
    val sortKey: Long
)

data class SalNextActivitySummary(
    val id: String,
    val title: String,
    val dateIso: String,
    val timeLabel: String,
    val startMinutes: Int,
    val groupLabel: String,
    val disciplineLabel: String,
    val venueLabel: String,
    val isEvent: Boolean
)

data class SalFeaturedPlayerSummary(
    val studentUid: String,
    val displayName: String,
    val groupLabel: String,
    val disciplineLabel: String,
    val criteriaReason: String,
    val attendancePct: Int,
    val constancyStreak: Long,
    val recognitionsCount: Long,
    val achievementTitles: List<String>
)

data class SalRankingRowSummary(
    val rank: Int,
    val studentUid: String,
    val displayName: String,
    val groupId: String,
    val groupLabel: String,
    val score: Double,
    val attendancePct: Int,
    val recognitionsCount: Long,
    val progressFraction: Float
)

data class SalHomeShowcaseData(
    val heroSubtitle: String = "Disciplina, formación y alto rendimiento",
    val seasonLabel: String = "Temporada 2026",
    val unreadNotificationsCount: Int = 0,
    val isLoading: Boolean = false,
    val newsSlides: List<SalNewsSlide> = emptyList(),
    val nextActivity: SalNextActivitySummary? = null,
    val featuredPlayer: SalFeaturedPlayerSummary? = null,
    val sportsTvItems: List<SportsTvItem> = emptyList(),
    val rankings: List<SalRankingRowSummary> = emptyList(),
    val isPublicGuestMode: Boolean = false
)

/**
 * Combines real Firestore announcements, tournaments, events, call-ups, and approved achievements
 * into ordered SPORTS NEWS slides. Never invents fake content.
 */
fun buildSportsNewsSlides(
    announcements: List<Announcement> = emptyList(),
    tournaments: List<Tournament> = emptyList(),
    events: List<AcademyEvent> = emptyList(),
    callUps: List<TeamCallUp> = emptyList(),
    achievements: List<StudentAchievement> = emptyList(),
    includePrivateMemberContent: Boolean = true,
    maxItems: Int = 10
): List<SalNewsSlide> {
    val slides = mutableListOf<SalNewsSlide>()

    if (includePrivateMemberContent) {
        announcements.filter { it.active && it.publishStatus != "SCHEDULED" }.forEach { ann ->
            slides += SalNewsSlide(
                id = "ann_${ann.id}",
                title = ann.title.ifBlank { "Comunicado oficial" },
                subtitle = ann.body.take(120),
                category = SalNewsCategory.ANUNCIO,
                dateLabel = ann.affectedDate.ifBlank { "Oficial" },
                targetTab = "ANNOUNCEMENTS",
                entityId = ann.id,
                sortKey = ann.createdAt?.seconds ?: 0L
            )
        }
    }

    tournaments
        .filter { includePrivateMemberContent || it.publicVisible }
        .filter { it.parsedStatus != TournamentStatus.CANCELLED }
        .forEach { t ->
            slides += SalNewsSlide(
                id = "tour_${t.id}",
                title = t.name.ifBlank { "Torneo oficial" },
                subtitle = listOf(t.disciplineName, t.categoryName, t.venue)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { t.description.take(110) },
                category = SalNewsCategory.TORNEO,
                dateLabel = t.startDate.ifBlank { t.seasonLabel },
                targetTab = "TOURNAMENTS",
                entityId = t.id,
                sortKey = t.updatedAt?.seconds ?: t.createdAt?.seconds ?: 0L
            )
        }

    if (includePrivateMemberContent) {
        events.filter { it.status != "CANCELLED" }.forEach { ev ->
            slides += SalNewsSlide(
                id = "ev_${ev.id}",
                title = ev.title.ifBlank { "Evento institucional" },
                subtitle = ev.description.take(110).ifBlank { ev.location },
                category = SalNewsCategory.EVENTO,
                dateLabel = ev.eventDate.ifBlank { "Próximamente" },
                targetTab = "AGENDA",
                entityId = ev.id,
                sortKey = ev.createdAt?.seconds ?: 0L
            )
        }
        callUps
            .filter { it.parsedStatus != CallUpStatus.CANCELLED && it.parsedStatus != CallUpStatus.DRAFT }
            .forEach { c ->
                slides += SalNewsSlide(
                    id = "cu_${c.id}",
                    title = c.title.ifBlank { "Convocatoria oficial" },
                    subtitle = listOf(c.groupName, c.venue).filter { it.isNotBlank() }.joinToString(" · "),
                    category = SalNewsCategory.CONVOCATORIA,
                    dateLabel = c.eventDate.ifBlank { "Convocado" },
                    targetTab = "CALL_UPS",
                    entityId = c.id,
                    sortKey = c.updatedAt?.seconds ?: c.createdAt?.seconds ?: 0L
                )
            }
        achievements
            .filter { it.published && it.parsedApprovalStatus == AchievementApprovalStatus.APPROVED }
            .forEach { ach ->
                slides += SalNewsSlide(
                    id = "ach_${ach.id}",
                    title = ach.title.ifBlank { "Logro deportivo" },
                    subtitle = ach.description.take(110).ifBlank { ach.parsedCategory.spanishLabel },
                    category = SalNewsCategory.LOGRO,
                    dateLabel = ach.awardedDate.ifBlank { ach.periodLabel },
                    targetTab = "ACHIEVEMENTS",
                    entityId = ach.id,
                    sortKey = ach.createdAt?.seconds ?: 0L
                )
            }
    }

    return slides.sortedByDescending { it.sortKey }.take(maxItems)
}

/**
 * Selects the single nearest upcoming non-cancelled, non-finished training session or event.
 */
fun selectNextActivitySummary(
    sessions: List<ClassSession> = emptyList(),
    events: List<AcademyEvent> = emptyList(),
    todayIso: String = LimaTime.todayDateStr()
): SalNextActivitySummary? {
    val nextSession = sessions
        .filter {
            it.sessionDate >= todayIso &&
                it.parsedStatus != SessionStatus.CANCELLED &&
                it.parsedStatus != SessionStatus.FINISHED
        }
        .sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
        .firstOrNull()

    val nextEvent = events
        .filter { it.status != "CANCELLED" && it.eventDate >= todayIso }
        .sortedBy { it.eventDate }
        .firstOrNull()

    val sessionCandidate = nextSession?.let { s ->
        SalNextActivitySummary(
            id = s.id,
            title = s.groupName.ifBlank { s.disciplineId.ifBlank { "Entrenamiento programado" } },
            dateIso = s.sessionDate,
            timeLabel = LimaTime.formatRange12h(s.startMinutes.toInt(), s.endMinutes.toInt()),
            startMinutes = s.startMinutes.toInt(),
            groupLabel = s.groupName.ifBlank { "Grupo asignado" },
            disciplineLabel = s.disciplineId.ifBlank { s.categoryId.ifBlank { "Deporte" } },
            venueLabel = s.facilityName.ifBlank { "Sede principal" },
            isEvent = false
        )
    }
    val eventCandidate = nextEvent?.let { e ->
        SalNextActivitySummary(
            id = e.id,
            title = e.title.ifBlank { "Evento institucional" },
            dateIso = e.eventDate,
            timeLabel = "Horario por confirmar",
            startMinutes = 9 * 60,
            groupLabel = "Toda la academia",
            disciplineLabel = "Evento",
            venueLabel = e.location.ifBlank { "Sede principal" },
            isEvent = true
        )
    }

    return when {
        sessionCandidate == null -> eventCandidate
        eventCandidate == null -> sessionCandidate
        sessionCandidate.dateIso <= eventCandidate.dateIso -> sessionCandidate
        else -> eventCandidate
    }
}

/**
 * Computes a clean Spanish countdown label ("2d 04h 12m 05s", "En curso", or "Próximamente").
 */
fun formatCountdownLabel(
    dateIso: String,
    startMinutes: Int,
    nowMillis: Long = System.currentTimeMillis()
): String = runCatching {
    val parts = dateIso.take(10).split("-")
    if (parts.size != 3) return "Próximamente"
    val year = parts[0].toInt()
    val month = parts[1].toInt()
    val day = parts[2].toInt()
    if (month !in 1..12 || day !in 1..31) return "Próximamente"
    val safeMinutes = startMinutes.coerceIn(0, 23 * 60 + 59)
    val targetCal = Calendar.getInstance(TimeZone.getTimeZone("America/Lima")).apply {
        isLenient = false
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, safeMinutes / 60)
        set(Calendar.MINUTE, safeMinutes % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val diffMillis = targetCal.timeInMillis - nowMillis
    if (diffMillis <= 0L) {
        return "Inicia pronto / En curso"
    }
    val totalSeconds = diffMillis / 1000L
    val days = totalSeconds / 86400L
    val hours = (totalSeconds % 86400L) / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    buildString {
        if (days > 0L) append("${days}d ")
        append(String.format(Locale.US, "%02dh %02dm %02ds", hours, minutes, seconds))
    }
}.getOrDefault("Próximamente")

/**
 * Transparent, objective featured-athlete selector based STRICTLY on verified sports metrics
 * (attendance, constancy streak, participation, and approved recognitions).
 * NEVER uses facial recognition, biometrics, weight, or physical appearance.
 * Returns null when no verified authorized candidate exists — NEVER invents winners.
 */
fun selectFeaturedPlayerSummary(
    sportsTops: List<SportsTopEntry>,
    achievements: List<StudentAchievement>,
    forPublicGuest: Boolean = false
): SalFeaturedPlayerSummary? {
    if (forPublicGuest) return null
    val eligibleTop = sportsTops
        .filter { it.visibleToStudents && it.displayName.isNotBlank() }
        .filter { it.attendanceRate > 0.0 || it.constancyStreak > 0L || it.recognitionsCount > 0L || it.participationScore > 0.0 }
        .sortedWith(
            compareByDescending<SportsTopEntry> { it.participationScore }
                .thenByDescending { it.attendanceRate }
                .thenByDescending { it.constancyStreak }
                .thenByDescending { it.recognitionsCount }
                .thenBy { it.displayName }
        )
        .firstOrNull() ?: return null

    val verifiedAchievements = achievements
        .filter {
            it.published &&
                it.parsedApprovalStatus == AchievementApprovalStatus.APPROVED &&
                it.studentUid.isNotBlank() &&
                it.studentUid == eligibleTop.studentUid
        }
        .map { it.title }
        .filter { it.isNotBlank() }
        .distinct()
        .take(3)

    return SalFeaturedPlayerSummary(
        studentUid = eligibleTop.studentUid,
        displayName = eligibleTop.displayName,
        groupLabel = eligibleTop.groupName.ifBlank { "Academia SAL" },
        disciplineLabel = eligibleTop.disciplineId.ifBlank { "Formación Deportiva" },
        criteriaReason = "Seleccionado por asistencia, constancia y reconocimientos deportivos verificados.",
        attendancePct = eligibleTop.attendanceRate.toInt().coerceIn(0, 100),
        constancyStreak = eligibleTop.constancyStreak.coerceAtLeast(0L),
        recognitionsCount = maxOf(eligibleTop.recognitionsCount, verifiedAchievements.size.toLong()),
        achievementTitles = verifiedAchievements
    )
}

/**
 * Builds verified TOP Deportivos rows. Respects ADVANCED_RANKINGS_ENABLED = false by showing
 * only transparent basic verified participation/attendance/recognition metrics.
 */
fun buildRankingsPreview(
    sportsTops: List<SportsTopEntry>,
    forPublicGuest: Boolean = false,
    limit: Int = 5
): List<SalRankingRowSummary> {
    if (forPublicGuest) return emptyList()
    val filtered = sportsTops
        .filter { it.visibleToStudents && it.displayName.isNotBlank() }
        .sortedWith(
            compareByDescending<SportsTopEntry> { it.participationScore }
                .thenByDescending { it.attendanceRate }
                .thenByDescending { it.recognitionsCount }
                .thenBy { it.displayName }
        )
        .take(limit)
    val maxScore = filtered.maxOfOrNull { maxOf(it.participationScore, it.attendanceRate) }
        ?.takeIf { it > 0.0 } ?: 100.0
    return filtered.mapIndexed { index, entry ->
        val rawScore = maxOf(entry.participationScore, entry.attendanceRate)
        SalRankingRowSummary(
            rank = index + 1,
            studentUid = entry.studentUid,
            displayName = entry.displayName,
            groupId = entry.groupId,
            groupLabel = entry.groupName.ifBlank { "General" },
            score = rawScore,
            attendancePct = entry.attendanceRate.toInt().coerceIn(0, 100),
            recognitionsCount = entry.recognitionsCount.coerceAtLeast(0L),
            progressFraction = (rawScore / maxScore).toFloat().coerceIn(0f, 1f)
        )
    }
}
