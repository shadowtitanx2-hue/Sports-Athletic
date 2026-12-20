package com.example

import com.example.model.AcademyChallenge
import com.example.model.AchievementApprovalStatus
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.Discipline
import com.example.model.SportEvaluation
import com.example.model.SportsTvContentType
import com.example.model.SportsTvItem
import com.example.model.SportsTvVisibility
import com.example.model.StudentAchievement
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.util.AnalyticsGranularity
import com.example.util.EngagementEngine
import com.example.util.SeasonAnalyticsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngagementAndAnalyticsTest {

    @Test
    fun achievementValidatorBlocksPhysicalAndMedicalTerms() {
        assertNull(EngagementEngine.validateAchievementProposal("Asistencia perfecta", "100% puntualidad en el mes"))
        assertNotNull(EngagementEngine.validateAchievementProposal("Mejor físico", "Por bajar de peso rápido"))
        assertNotNull(EngagementEngine.validateAchievementProposal("Reconocimiento", "Suplemento diario"))
    }

    @Test
    fun challengeValidatorBlocksUnsafeMinorChallenges() {
        val safe = AcademyChallenge(title = "Constancia mensual", targetValue = 12.0, targetMetric = "Sesiones asistidas")
        assertNull(EngagementEngine.validateChallenge(safe))
        val unsafe = safe.copy(description = "Reto de dieta extrema y ayuno")
        assertNotNull(EngagementEngine.validateChallenge(unsafe))
    }

    @Test
    fun sportsTvBlocksRealStreamOfMinorsAndUnverifiedConsent() {
        val minorStream = SportsTvItem(
            title = "Final Sub-12",
            contentType = SportsTvContentType.REAL_STREAM.name,
            containsMinors = true,
            consentVerified = true
        )
        assertNotNull(EngagementEngine.validateSportsTvItem(minorStream, isAdmin = true))

        val noConsent = minorStream.copy(containsMinors = false, consentVerified = false)
        assertNotNull(EngagementEngine.validateSportsTvItem(noConsent, isAdmin = true))

        val adultVerified = noConsent.copy(consentVerified = true, externalUrl = "https://example.org/stream/1")
        assertNull(EngagementEngine.validateSportsTvItem(adultVerified, isAdmin = true))
        assertNotNull(EngagementEngine.validateSportsTvItem(adultVerified, isAdmin = false))
    }

    @Test
    fun sportsTvAndHallOfFameVisibilityRespectRoleAndApproval() {
        val pub = SportsTvItem(published = true, visibility = SportsTvVisibility.PUBLIC.name)
        val mem = SportsTvItem(published = true, visibility = SportsTvVisibility.MEMBERS.name)
        val grp = SportsTvItem(published = true, visibility = SportsTvVisibility.GROUP.name, groupId = "g1")
        val draft = SportsTvItem(published = false, visibility = SportsTvVisibility.PUBLIC.name)

        assertTrue(EngagementEngine.canUserViewSportsTvItem(UserRole.GUEST, "", pub))
        assertFalse(EngagementEngine.canUserViewSportsTvItem(UserRole.GUEST, "", mem))
        assertTrue(EngagementEngine.canUserViewSportsTvItem(UserRole.STUDENT, "g1", grp))
        assertFalse(EngagementEngine.canUserViewSportsTvItem(UserRole.STUDENT, "g2", grp))
        assertFalse(EngagementEngine.canUserViewSportsTvItem(UserRole.STUDENT, "g1", draft))
        assertTrue(EngagementEngine.canUserViewSportsTvItem(UserRole.ADMIN, "", draft))

        val a1 = StudentAchievement(id = "1", studentUid = "u1", hallOfFame = true, published = true, approvalStatus = AchievementApprovalStatus.APPROVED.name, awardedDate = "2026-11-01")
        val a2 = a1.copy(id = "2", approvalStatus = AchievementApprovalStatus.PENDING.name)
        val a3 = a1.copy(id = "3", hallOfFame = false)
        assertEquals(listOf("1"), EngagementEngine.filterHallOfFame(listOf(a1, a2, a3)).map { it.id })
        assertTrue(EngagementEngine.canStudentSeeAchievement("u2", a1))
        assertFalse(EngagementEngine.canStudentSeeAchievement("u2", a3))
        assertFalse(EngagementEngine.canStudentSeeAchievement("u1", a2))
    }

    @Test
    fun seasonAnalyticsBuildsWeeklyMonthlyAndSeasonComparison() {
        val att = listOf(
            AttendanceRecord(sessionDate = "2025-05-10", groupId = "g1", studentUid = "s1", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(sessionDate = "2025-05-12", groupId = "g1", studentUid = "s1", status = AttendanceStatus.ABSENT.name),
            AttendanceRecord(sessionDate = "2026-05-10", groupId = "g1", studentUid = "s1", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(sessionDate = "2026-05-12", groupId = "g1", studentUid = "s1", status = AttendanceStatus.LATE.name)
        )
        val evals = listOf(
            SportEvaluation(evaluationDate = "2025-05-15", groupId = "g1", studentUid = "s1", technicalScore = 10.0, tacticalScore = 10.0, physicalScore = 10.0, attitudeScore = 10.0, overallScore = 10.0),
            SportEvaluation(evaluationDate = "2026-05-15", groupId = "g1", studentUid = "s1", technicalScore = 16.0, tacticalScore = 14.0, physicalScore = 15.0, attitudeScore = 15.0, overallScore = 15.0)
        )
        val monthly = SeasonAnalyticsEngine.buildSeries(att, evals, AnalyticsGranularity.MONTHLY)
        assertEquals(2, monthly.size)
        assertEquals(50.0, monthly[0].attendanceRatePct, 0.01)
        assertEquals(100.0, monthly[1].attendanceRatePct, 0.01)

        val cmp = SeasonAnalyticsEngine.compareSeasons(att, evals, "2025", "2026")
        assertEquals(50.0, cmp.attendanceDelta, 0.01)
        assertEquals(5.0, cmp.evalDelta, 0.01)
        assertEquals(16.0, cmp.avgTechB, 0.01)

        val dist = SeasonAnalyticsEngine.disciplineDistribution(
            listOf(Discipline(id = "d1", name = "Fútbol")),
            listOf(TrainingGroup(id = "g1", disciplineId = "d1", studentUids = listOf("s1", "s2")))
        )
        assertEquals(2.0, dist.first().second, 0.01)
    }
}
