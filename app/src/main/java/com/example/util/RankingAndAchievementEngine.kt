package com.example.util

import com.example.data.SportsAnalyticsCalculator
import com.example.model.AccountStatus
import com.example.model.AchievementCategory
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.BadgeTier
import com.example.model.RankingHistorySnapshot
import com.example.model.SportEvaluation
import com.example.model.SportsTopEntry
import com.example.model.StudentAchievement
import com.example.model.StudentProfile
import com.example.model.TeamCallUp
import com.example.model.TournamentMatch
import com.example.model.TrainingGroup
import com.example.security.FeatureFlags
import kotlin.math.roundToInt

data class RankingPositionChange(
    val studentUid: String,
    val displayName: String,
    val currentRank: Int,
    val previousRank: Int?,
    val delta: Int?, // positive = moved up (e.g. 4 -> 2 => +2)
    val label: String
)

data class AchievementProposal(
    val id: String,
    val studentUid: String,
    val studentName: String,
    val groupId: String,
    val disciplineId: String,
    val title: String,
    val description: String,
    val category: AchievementCategory,
    val tier: BadgeTier,
    val seasonLabel: String,
    val evidenceLabel: String
)

/**
 * Pure ranking deduplication, position-history delta, and achievement proposal engine.
 * AI observations NEVER alter official ranking scores or auto-publish achievements.
 */
object RankingAndAchievementEngine {

    fun isAdvancedRankingsEnabled(
        remoteEnabled: Boolean = true,
        buildFlagOverride: Boolean = FeatureFlags.ADVANCED_RANKINGS_ENABLED
    ): Boolean = FeatureFlags.isAdvancedRankingsEffectivelyEnabled(remoteEnabled, buildFlagOverride)

    fun deduplicateAndComputeRankings(
        students: List<StudentProfile>,
        groups: List<TrainingGroup>,
        attendance: List<AttendanceRecord>,
        evaluations: List<SportEvaluation>,
        achievements: List<StudentAchievement>,
        periodLabel: String,
        visibleToStudents: Boolean,
        visibleToTeachers: Boolean,
        updatedByUid: String
    ): List<SportsTopEntry> = SportsAnalyticsCalculator.computeSportsTopsEntries(
        students = students,
        groups = groups,
        attendance = attendance,
        evaluations = evaluations,
        achievements = achievements,
        periodLabel = periodLabel,
        visibleToStudents = visibleToStudents,
        visibleToTeachers = visibleToTeachers,
        updatedByUid = updatedByUid
    ).sortedWith(
        compareByDescending<SportsTopEntry> { it.participationScore }
            .thenByDescending { it.attendanceRate }
            .thenBy { it.displayName }
    )

    fun computePositionHistory(
        previousSnapshots: List<RankingHistorySnapshot>,
        currentEntries: List<SportsTopEntry>,
        periodLabel: String,
        recordedAtIso: String
    ): Pair<List<RankingPositionChange>, List<RankingHistorySnapshot>> {
        val ordered = currentEntries.sortedWith(
            compareByDescending<SportsTopEntry> { it.participationScore }
                .thenByDescending { it.attendanceRate }
                .thenBy { it.displayName }
        )
        val latestPrevByStudent = previousSnapshots
            .filter { it.periodLabel != periodLabel || it.recordedAtIso != recordedAtIso }
            .sortedBy { it.recordedAtIso }
            .associateBy { it.studentUid }

        val changes = ordered.mapIndexed { idx, entry ->
            val currentRank = idx + 1
            val prev = latestPrevByStudent[entry.studentUid]?.rank
            val delta = if (prev != null) prev - currentRank else null
            val label = when {
                delta == null -> "Nuevo"
                delta > 0 -> "+$delta"
                delta < 0 -> "$delta"
                else -> "="
            }
            RankingPositionChange(
                studentUid = entry.studentUid,
                displayName = entry.displayName,
                currentRank = currentRank,
                previousRank = prev,
                delta = delta,
                label = label
            )
        }
        val newSnapshots = ordered.mapIndexed { idx, entry ->
            RankingHistorySnapshot(
                periodLabel = periodLabel,
                studentUid = entry.studentUid,
                displayName = entry.displayName,
                rank = idx + 1,
                participationScore = entry.participationScore,
                recordedAtIso = recordedAtIso
            )
        }
        return changes to newSnapshots
    }

    /**
     * Detects eligible achievement proposals from real records.
     * Always excludes already-awarded (studentUid, normalizedTitle) pairs.
     * Must be explicitly reviewed and approved by an authorized teacher/admin before publishing.
     */
    fun detectAchievementProposals(
        students: List<StudentProfile>,
        attendance: List<AttendanceRecord>,
        evaluations: List<SportEvaluation>,
        matches: List<TournamentMatch> = emptyList(),
        callUps: List<TeamCallUp> = emptyList(),
        existingAchievements: List<StudentAchievement> = emptyList(),
        seasonLabel: String = "2026"
    ): List<AchievementProposal> {
        val existingKeys = existingAchievements.map {
            "${it.studentUid.trim()}|${it.title.trim().lowercase()}"
        }.toSet()
        val dedupedAttendance = attendance.distinctBy { "${it.sessionId.ifBlank { it.id }.ifBlank { it.sessionDate }}|${it.studentUid}" }
        val dedupedEvals = evaluations.distinctBy { it.id.ifBlank { "${it.studentUid}|${it.periodLabel}|${it.evaluationDate}" } }
        val proposals = mutableListOf<AchievementProposal>()

        fun addIfNew(
            student: StudentProfile,
            title: String,
            description: String,
            category: AchievementCategory,
            tier: BadgeTier,
            evidence: String
        ) {
            val uid = student.userId.trim()
            val key = "$uid|${title.trim().lowercase()}"
            if (uid.isBlank() || key in existingKeys) return
            proposals += AchievementProposal(
                id = "prop_${uid}_${category.name.lowercase()}_${title.hashCode()}",
                studentUid = uid,
                studentName = student.fullName.ifBlank { "Deportista" },
                groupId = student.groupId,
                disciplineId = student.disciplineId,
                title = title,
                description = description,
                category = category,
                tier = tier,
                seasonLabel = seasonLabel,
                evidenceLabel = evidence
            )
        }

        students.filter { it.status.equals(AccountStatus.ACTIVE.name, ignoreCase = true) && it.userId.isNotBlank() }
            .forEach { stu ->
                val stuAtt = dedupedAttendance.filter { it.studentUid == stu.userId }.sortedBy { it.sessionDate }
                if (stuAtt.size >= 5) {
                    val attended = stuAtt.count {
                        it.parsedStatus == AttendanceStatus.PRESENT ||
                            it.parsedStatus == AttendanceStatus.LATE ||
                            it.parsedStatus == AttendanceStatus.EXCUSED
                    }
                    val pct = (attended * 100.0 / stuAtt.size).roundToInt()
                    if (pct >= 90) {
                        addIfNew(
                            student = stu,
                            title = "Asistencia Destacada $seasonLabel",
                            description = "Superó el 90% de asistencia en al menos 5 sesiones registradas.",
                            category = AchievementCategory.ATTENDANCE,
                            tier = if (pct == 100) BadgeTier.GOLD else BadgeTier.SILVER,
                            evidence = "$attended/${stuAtt.size} sesiones ($pct%)"
                        )
                    }
                    var streak = 0
                    for (rec in stuAtt.asReversed()) {
                        if (rec.parsedStatus == AttendanceStatus.PRESENT || rec.parsedStatus == AttendanceStatus.LATE) {
                            streak++
                        } else break
                    }
                    if (streak >= 5) {
                        addIfNew(
                            student = stu,
                            title = "Racha de Constancia (5+)",
                            description = "Acumuló $streak entrenamientos consecutivos sin inasistencias.",
                            category = AchievementCategory.CONSTANCY,
                            tier = BadgeTier.BRONZE,
                            evidence = "Racha actual: $streak sesiones"
                        )
                    }
                }

                val stuEvals = dedupedEvals.filter { it.studentUid == stu.userId }
                if (stuEvals.isNotEmpty()) {
                    val avg = stuEvals.map { it.overallScore }.average()
                    if (avg >= 16.0) {
                        val avgStr = "%.1f".format(avg)
                        addIfNew(
                            student = stu,
                            title = "Progreso Deportivo Sobresaliente",
                            description = "Alcanzó un promedio formativo de $avgStr/20 en evaluaciones registradas.",
                            category = AchievementCategory.OBJECTIVE,
                            tier = if (avg >= 18.0) BadgeTier.GOLD else BadgeTier.SILVER,
                            evidence = "${stuEvals.size} eval. · Promedio $avgStr/20"
                        )
                    }
                }

                val stuCallUps = callUps.distinctBy { it.id }.count {
                    it.tournamentId.isNotBlank() && stu.userId in it.participantUids && it.status != "DRAFT"
                }
                val groupMatches = if (stu.groupId.isNotBlank()) {
                    matches.count { it.homeGroupId == stu.groupId || it.awayGroupId == stu.groupId }
                } else 0
                if (stuCallUps >= 1 || groupMatches >= 2) {
                    addIfNew(
                        student = stu,
                        title = "Participación en Torneo $seasonLabel",
                        description = "Representó a su grupo en competencia oficial de la academia.",
                        category = AchievementCategory.TOURNAMENT,
                        tier = BadgeTier.BRONZE,
                        evidence = if (stuCallUps >= 1) "$stuCallUps convocatoria(s)" else "$groupMatches partido(s) de grupo"
                    )
                }
            }

        return proposals.distinctBy { "${it.studentUid}|${it.title.lowercase()}" }
    }
}
