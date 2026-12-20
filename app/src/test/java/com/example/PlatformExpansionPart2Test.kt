package com.example

import com.example.data.FinanceCalculators
import com.example.media.PendingRemoteVideoStorageAdapter
import com.example.media.PrivateVideoDraft
import com.example.media.VideoMetadataSummary
import com.example.media.VideoMetadataValidator
import com.example.model.AcademyChallenge
import com.example.model.Announcement
import com.example.model.CallUpStatus
import com.example.model.InventoryMovementType
import com.example.model.SportEvaluationPresets
import com.example.model.SportsTopCategory
import com.example.model.SportsTvCategory
import com.example.model.SportsTvContentType
import com.example.model.SportsTvItem
import com.example.model.SportsTvLifecycleStatus
import com.example.model.TeamCallUp
import com.example.model.Tournament
import com.example.model.TournamentFormat
import com.example.model.TournamentTeam
import com.example.model.UserRole
import com.example.model.VideoAnalysisResult
import com.example.model.VideoAnalysisReviewStatus
import com.example.model.VideoAnalysisSafetyGuard
import com.example.security.FeatureFlags
import com.example.util.AiPiiSanitizer
import com.example.util.InventoryValidator
import com.example.util.LineupEngine
import com.example.util.TournamentBracketEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformExpansionPart2Test {

    @Test
    fun videoMetadataValidatorEnforcesFormatSizeDurationAndNonEmpty() = runTest {
        val valid = VideoMetadataValidator.validate(
            VideoMetadataSummary(
                mimeType = "video/mp4",
                sizeBytes = 12L * 1024L * 1024L,
                durationMs = 95_000L,
                width = 1280,
                height = 720,
                thumbnailExtracted = true,
                displayName = "practica.mp4"
            )
        )
        assertTrue(valid.isValid)
        assertTrue(valid.errors.isEmpty())

        val badMime = VideoMetadataValidator.validate(
            VideoMetadataSummary(mimeType = "video/x-msvideo", sizeBytes = 1024L, durationMs = 5_000L)
        )
        assertFalse(badMime.isValid)

        val oversized = VideoMetadataValidator.validate(
            VideoMetadataSummary(mimeType = "video/mp4", sizeBytes = 251L * 1024L * 1024L, durationMs = 10_000L)
        )
        assertFalse(oversized.isValid)

        val tooLong = VideoMetadataValidator.validate(
            VideoMetadataSummary(mimeType = "video/mp4", sizeBytes = 5L * 1024L * 1024L, durationMs = 601_000L)
        )
        assertFalse(tooLong.isValid)

        val empty = VideoMetadataValidator.validate(
            VideoMetadataSummary(mimeType = "video/mp4", sizeBytes = 0L, durationMs = 1_000L)
        )
        assertFalse(empty.isValid)

        val adapter = PendingRemoteVideoStorageAdapter()
        val rejected = adapter.uploadPrivateVideo(
            PrivateVideoDraft(
                localUriString = "content://local/bad.avi",
                title = "Clip inválido",
                description = "",
                groupId = "grp_1",
                groupName = "Sub-15",
                metadata = VideoMetadataSummary(mimeType = "video/x-msvideo", sizeBytes = 2048L)
            )
        )
        assertTrue(rejected.isFailure)
    }

    @Test
    fun videoAnalysisResultAndReviewTransitionsFollowHumanInTheLoopRules() {
        val result = VideoAnalysisResult(
            requestId = "req_1",
            status = VideoAnalysisReviewStatus.AI_GENERATED,
            technicalObservations = listOf("Buen balance en la recepción del balón."),
            suggestedDrills = listOf("Pase de pecho en parejas"),
            disclaimer = "Solo apoyo formativo; no modifica estadísticas oficiales.",
            videoId = "vid_1",
            analyzedAtIso = "2026-12-18T10:00:00Z",
            modelUsed = "pending",
            sessionSummary = "Sesión enfocada en fundamentos de pase.",
            confidenceScore = 0.82
        )
        assertFalse(result.canMutateOfficialStats)
        assertEquals("vid_1", result.videoId)
        assertEquals(0.82, result.confidenceScore ?: 0.0, 0.001)

        assertTrue(
            VideoAnalysisSafetyGuard.canTransitionReviewStatus(
                VideoAnalysisReviewStatus.AI_GENERATED,
                VideoAnalysisReviewStatus.PENDING_REVIEW
            )
        )
        assertTrue(
            VideoAnalysisSafetyGuard.canTransitionReviewStatus(
                VideoAnalysisReviewStatus.PENDING_REVIEW,
                VideoAnalysisReviewStatus.TEACHER_APPROVED
            )
        )
        assertTrue(
            VideoAnalysisSafetyGuard.canTransitionReviewStatus(
                VideoAnalysisReviewStatus.PENDING_REVIEW,
                VideoAnalysisReviewStatus.REJECTED
            )
        )
        assertFalse(
            VideoAnalysisSafetyGuard.canTransitionReviewStatus(
                VideoAnalysisReviewStatus.TEACHER_APPROVED,
                VideoAnalysisReviewStatus.REJECTED
            )
        )
        assertFalse(
            VideoAnalysisSafetyGuard.canTransitionReviewStatus(
                VideoAnalysisReviewStatus.REJECTED,
                VideoAnalysisReviewStatus.TEACHER_APPROVED
            )
        )
    }

    @Test
    fun inventoryMaintenanceReservesAvailableStockWithoutChangingTotal() {
        val next = InventoryValidator.computeNextStock(
            currentQuantity = 10L,
            currentLoaned = 2L,
            type = InventoryMovementType.MAINTENANCE,
            amount = 3L
        ).getOrThrow()
        assertEquals(10L, next.nextQuantity)
        assertEquals(5L, next.nextLoaned)

        val overflow = InventoryValidator.computeNextStock(
            currentQuantity = 10L,
            currentLoaned = 8L,
            type = InventoryMovementType.MAINTENANCE,
            amount = 3L
        )
        assertTrue(overflow.isFailure)
    }

    @Test
    fun sportsTvCategoriesAndLifecycleStatusResolveAccurately() {
        assertEquals(12, SportsTvCategory.entries.size)
        assertTrue(SportsTvCategory.WARM_UP in SportsTvCategory.entries)
        assertTrue(SportsTvCategory.COLLECTIVE_TECHNIQUE in SportsTvCategory.entries)
        assertTrue(SportsTvCategory.FUNDAMENTALS in SportsTvCategory.entries)
        assertTrue(SportsTvCategory.BASKETBALL_TECHNIQUE in SportsTvCategory.entries)

        assertEquals(
            SportsTvCategory.WARM_UP,
            SportsTvCategory.infer("Calentamiento y movilidad", "Inicio de sesión", SportsTvContentType.RECAP_RECORDED)
        )
        assertEquals(
            SportsTvCategory.COLLECTIVE_TECHNIQUE,
            SportsTvCategory.infer("Pick and roll colectivo", "Lectura de bloqueo", SportsTvContentType.RECAP_RECORDED)
        )

        assertEquals(7, SportsTvLifecycleStatus.entries.size)
        assertEquals(
            SportsTvLifecycleStatus.ARCHIVED,
            SportsTvItem(published = false, lifecycleStatus = "ARCHIVED").resolvedLifecycleStatus
        )
        assertEquals(
            SportsTvLifecycleStatus.PUBLISHED,
            SportsTvItem(published = true, lifecycleStatus = "").resolvedLifecycleStatus
        )
        assertEquals(
            SportsTvLifecycleStatus.PENDING_REVIEW,
            SportsTvItem(published = false, createdByUid = "teacher_1", lifecycleStatus = "").resolvedLifecycleStatus
        )
        assertEquals(
            SportsTvLifecycleStatus.DRAFT,
            SportsTvItem(published = false, createdByUid = "", lifecycleStatus = "").resolvedLifecycleStatus
        )
    }

    @Test
    fun unifiedCalendarIncludesAnnouncementsChallengesAndCallUpStatusesWithDeduplication() {
        val announcements = listOf(
            Announcement(id = "a1", title = "Cambio de sede", active = true, affectedDate = "2026-12-20"),
            Announcement(id = "a1", title = "Cambio de sede dup", active = true, affectedDate = "2026-12-20"),
            Announcement(id = "a2", title = "Fecha inválida", active = true, affectedDate = "por-definir"),
            Announcement(id = "a3", title = "Inactivo", active = false, affectedDate = "2026-12-21")
        )
        val challenges = listOf(
            AcademyChallenge(id = "c1", title = "Reto de pases", status = "ACTIVE", startDate = "2026-12-22", endDate = "2026-12-29"),
            AcademyChallenge(id = "c2", title = "Reto cerrado", status = "COMPLETED", startDate = "2026-12-10")
        )
        val callUps = listOf(
            TeamCallUp(id = "u1", title = "Copa Regional", status = CallUpStatus.CONFIRMED.name, eventDate = "2026-12-23"),
            TeamCallUp(id = "u2", title = "Amistoso", status = CallUpStatus.COMPLETED.name, eventDate = "2026-12-24"),
            TeamCallUp(id = "u3", title = "Borrador", status = CallUpStatus.DRAFT.name, eventDate = "2026-12-25")
        )

        val items = FinanceCalculators.buildUnifiedCalendar(
            sessions = emptyList(),
            events = emptyList(),
            trainingPlans = emptyList(),
            callUps = callUps,
            announcements = announcements,
            challenges = challenges
        )
        val ids = items.map { it.id }.toSet()
        assertEquals(4, items.size)
        assertEquals(setOf("ann_a1", "chl_c1", "callup_u1", "callup_u2"), ids)
    }

    @Test
    fun topsGeneralAndBasketballCriteriaAndSafetySanitizerWork() {
        assertEquals(SportsTopCategory.GENERAL, SportsTopCategory.entries.first())
        assertEquals(7, SportEvaluationPresets.basketballCriteria.size)

        assertTrue(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("Registrar medidas corporales del grupo"))
        assertTrue(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("Control de peso corporal semanal"))
        assertTrue(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("Posible diagnóstico de esguince"))
        assertFalse(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("Mejoró el bote con mano izquierda y defensa en equipo"))

        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
    }

    @Test
    fun pointsClassificationTournamentAndCallUpVisibilityWork() {
        val tournament = Tournament(
            id = "t1",
            name = "Liga Apertura",
            disciplineId = "disc_basket",
            format = TournamentFormat.POINTS_CLASSIFICATION.name,
            startDate = "2026-12-20"
        )
        val teams = listOf(
            TournamentTeam(id = "tm1", name = "Equipo A"),
            TournamentTeam(id = "tm2", name = "Equipo B"),
            TournamentTeam(id = "tm3", name = "Equipo C")
        )
        val matches = TournamentBracketEngine.generateMatches(tournament, teams)
        assertEquals(3, matches.size)

        val confirmed = TeamCallUp(id = "u1", status = CallUpStatus.CONFIRMED.name, participantUids = listOf("stu_1"))
        val completed = TeamCallUp(id = "u2", status = CallUpStatus.COMPLETED.name, participantUids = listOf("stu_1"))
        val draft = TeamCallUp(id = "u3", status = CallUpStatus.DRAFT.name, participantUids = listOf("stu_1"))

        assertTrue(LineupEngine.canStudentViewCallUp(UserRole.STUDENT, "stu_1", confirmed))
        assertTrue(LineupEngine.canStudentViewCallUp(UserRole.STUDENT, "stu_1", completed))
        assertFalse(LineupEngine.canStudentViewCallUp(UserRole.STUDENT, "stu_2", confirmed))
        assertFalse(LineupEngine.canStudentViewCallUp(UserRole.STUDENT, "stu_1", draft))
    }
}
