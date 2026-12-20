package com.example

import com.example.data.CrossModuleEventDispatcher
import com.example.data.SportsAnalyticsCalculator
import com.example.model.AttendanceRecord
import com.example.model.InventoryMovementType
import com.example.model.LiveRankingStatus
import com.example.model.NotificationCategory
import com.example.model.NotificationPreference
import com.example.model.PlayerRankingEntry
import com.example.model.PlayerRankingReport
import com.example.model.SportsTvItem
import com.example.model.SportsTvVisibility
import com.example.model.StudentAchievement
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.model.VideoAnalysisResult
import com.example.model.VideoAnalysisReviewStatus
import com.example.security.FeatureFlags
import com.example.security.PaymentOrderStatus
import com.example.security.PaymentReconciliationValidator
import com.example.security.ProviderPaymentConfirmation
import com.example.util.AiProposalApprovalPolicy
import com.example.util.DuplicateOperationException
import com.example.util.EngagementEngine
import com.example.util.InstitutionalAutomationEngine
import com.example.util.InstitutionalEvent
import com.example.util.InstitutionalEventType
import com.example.util.InventoryValidator
import com.example.util.OptimisticConflictException
import com.example.util.PaymentLifecyclePolicy
import com.example.util.SyncAndConflictPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Pure JVM integration tests covering Part 5 cross-module contracts:
 * student lifecycle TOP calculation & deduplication, teacher QR/manual candidate IDs,
 * institutional automation planning & versionTag dedupe, guardian SPORTS TV consent rules,
 * Base64 rejection, AI proposal ethics & approval gates, inventory non-negative stock,
 * Izipay backend-only payment transitions & reconciliation, deterministic safe IDs,
 * transient retry & conflict handling, audit log redaction, and notification preferences.
 */
class PlatformExpansionPart5IntegrationTest {

    @Test
    fun studentLifecycle_sportsTopsCountsOnlyApprovedAchievements_andDedupesBlankSessionAttendanceByDate() {
        val students = listOf(
            StudentProfile(id = "stu_a", userId = "u_a", nombres = "Mateo", apellidos = "Rojas", groupId = "grp_a", status = "ACTIVE")
        )
        val groups = listOf(TrainingGroup(id = "grp_a", name = "Sub-12 A", disciplineId = "disc_bask"))
        val attendance = listOf(
            AttendanceRecord(sessionDate = "2026-12-01", studentUid = "u_a", status = "PRESENT"),
            AttendanceRecord(sessionDate = "2026-12-01", studentUid = "u_a", status = "PRESENT"), // duplicate date
            AttendanceRecord(sessionDate = "2026-12-02", studentUid = "u_a", status = "PRESENT"),
            AttendanceRecord(sessionDate = "2026-12-03", studentUid = "u_a", status = "LATE"),
            AttendanceRecord(sessionDate = "2026-12-04", studentUid = "u_a", status = "ABSENT")
        )
        val achievements = listOf(
            StudentAchievement(id = "a1", studentUid = "u_a", title = "Aprobado", approvalStatus = "APPROVED"),
            StudentAchievement(id = "a2", studentUid = "u_a", title = "Pendiente", approvalStatus = "PENDING"),
            StudentAchievement(id = "a3", studentUid = "u_a", title = "Rechazado", approvalStatus = "REJECTED")
        )

        val entries = SportsAnalyticsCalculator.computeSportsTopsEntries(
            students = students,
            groups = groups,
            attendance = attendance,
            evaluations = emptyList(),
            achievements = achievements,
            periodLabel = "2026-12",
            visibleToStudents = true,
            visibleToTeachers = true,
            updatedByUid = "admin_1"
        )

        assertEquals(1, entries.size)
        val entry = entries.first()
        assertEquals(75.0, entry.attendanceRate, 0.01)
        assertEquals(1L, entry.recognitionsCount)
        assertEquals(0L, entry.constancyStreak)
    }

    @Test
    fun teacherAttendance_buildsDeterministicQrAndLegacyCandidateIds() {
        val (qrId, legacyId) = SyncAndConflictPolicy.buildAttendanceCandidateIds(" s1 ", " u1 ")
        assertEquals("att_s1_u1", qrId)
        assertEquals("s1_u1", legacyId)
    }

    @Test
    fun automationEngine_plansCrossModuleEvents_withVersionTagDedupeAndBoundedTargetTabs() {
        val cancelEvent = InstitutionalEvent(
            eventId = "e_cancel",
            type = InstitutionalEventType.TRAINING_CANCELLED,
            entityId = "ses_100",
            entityTitle = "Sub-12 A",
            eventDateIso = "2026-12-20",
            actorUid = "admin_1",
            groupId = "grp_a",
            affectedUids = listOf("u_a", "u_a", "u_b"),
            reason = "Mantenimiento de cancha"
        )
        val planV1 = InstitutionalAutomationEngine.planActions(cancelEvent, versionTag = "v1")
        assertFalse(planV1.alreadyProcessed)
        assertTrue(planV1.shouldUpdateCalendar)
        assertTrue(planV1.shouldSuggestAnnouncement)
        assertNotNull(planV1.announcementDraft)
        assertNotNull(planV1.calendarHistoryEntry)
        assertEquals(2, planV1.notifications.size)

        // Same versionTag already processed -> no duplicate emissions
        val planDup = InstitutionalAutomationEngine.planActions(
            event = cancelEvent,
            processedDedupeKeys = setOf(planV1.eventDedupeKey),
            versionTag = "v1"
        )
        assertTrue(planDup.alreadyProcessed)
        assertTrue(planDup.notifications.isEmpty())

        // Distinct versionTag generates distinct notification dedupe keys
        val planV2 = InstitutionalAutomationEngine.planActions(cancelEvent, versionTag = "v2")
        assertNotEquals(planV1.notifications.first().dedupeKey, planV2.notifications.first().dedupeKey)

        // Verify all 16 institutional event types produce valid targetTab <= 40 chars & safe dedupeKey <= 120
        val idRegex = Regex("^[a-zA-Z0-9_\\-]+$")
        InstitutionalEventType.entries.forEach { type ->
            val plan = InstitutionalAutomationEngine.planActions(
                InstitutionalEvent(
                    eventId = "ev_${type.name}",
                    type = type,
                    entityId = "ent/with spaces#1",
                    entityTitle = "Evento ${type.name}",
                    eventDateIso = "2026-12-20",
                    actorUid = "admin_1",
                    affectedUids = listOf("u_1")
                )
            )
            val notif = plan.notifications.single()
            assertTrue("targetTab too long for $type: ${notif.targetTab}", notif.targetTab.length <= 40)
            assertTrue("dedupeKey invalid for $type: ${notif.dedupeKey}", notif.dedupeKey.length <= 120 && idRegex.matches(notif.dedupeKey))
        }

        val trainingCreated = InstitutionalAutomationEngine.planActions(
            InstitutionalEvent("e_tc", InstitutionalEventType.TRAINING_CREATED, "p1", "Pase", "2026-12-21", "t1", affectedUids = listOf("u1"))
        )
        assertTrue(trainingCreated.shouldUpdateCalendar)

        val paymentPending = InstitutionalAutomationEngine.planActions(
            InstitutionalEvent("e_pp", InstitutionalEventType.PAYMENT_PENDING, "f1", "Dic 2026", "2026-12-10", "a1", affectedUids = listOf("u1"))
        )
        assertEquals("payments", paymentPending.notifications.single().targetTab)
    }

    @Test
    fun guardianAndSportsTv_enforcesConsentVisibilityFlagAndRejectsBase64() {
        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true))

        assertTrue(SyncAndConflictPolicy.isBase64OrDataUri("data:video/mp4;base64,AAAA"))
        assertTrue(SyncAndConflictPolicy.isBase64OrDataUri("   DATA:image/png;base64,BBBB"))
        assertFalse(EngagementEngine.isSafeHttpsUrl("data:video/mp4;base64,AAAA"))
        assertTrue(EngagementEngine.isSafeHttpsUrl("https://cdn.example.pe/video.mp4"))

        val base64Item = SportsTvItem(
            title = "Vídeo inválido",
            externalUrl = "data:video/mp4;base64,AAAA",
            groupId = "grp_a",
            published = true
        )
        assertNotNull(EngagementEngine.validateSportsTvItem(base64Item, isAdmin = true))

        val hiddenFromGuardian = SportsTvItem(
            title = "Resumen interno",
            visibility = SportsTvVisibility.GROUP.name,
            groupId = "grp_a",
            published = true,
            containsMinors = true,
            consentVerified = true,
            guardianVisible = false
        )
        assertFalse(EngagementEngine.canUserViewSportsTvItem(UserRole.PARENT, "grp_a", hiddenFromGuardian))

        val missingConsent = hiddenFromGuardian.copy(guardianVisible = true, consentVerified = false)
        assertFalse(EngagementEngine.canUserViewSportsTvItem(UserRole.PARENT, "grp_a", missingConsent))

        val authorized = hiddenFromGuardian.copy(guardianVisible = true, consentVerified = true)
        assertTrue(EngagementEngine.canUserViewSportsTvItem(UserRole.PARENT, "grp_a", authorized))
        assertFalse(EngagementEngine.canUserViewSportsTvItem(UserRole.PARENT, "grp_b", authorized))
    }

    @Test
    fun aiProposalPolicy_blocksProhibitedCriteria_requiresTeacherApproval_andPreventsDoubleReview() {
        assertNotNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Usar reconocimiento facial en menores"))
        assertNotNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Evaluar IMC y bajar de peso"))
        assertNotNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Basado en apariencia física"))
        assertNotNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Diagnóstico médico sugerido"))
        assertNotNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Control biométrico de acceso"))
        assertNotNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Validación por biometría facial"))
        assertNotNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Diagnostico medico sin tilde"))
        assertNull(AiProposalApprovalPolicy.containsProhibitedMinorOrBodyCriteria("Buen pase de pecho y defensa en ayuda"))

        val validEntry = PlayerRankingEntry(
            participantName = "Mateo",
            score = 88.0,
            effectivenessPct = 75L,
            performanceSummary = "Constancia en rebotes",
            positionExplanation = "Alta participación en bloque defensivo"
        )
        val pendingReport = PlayerRankingReport(
            id = "rk_1",
            groupId = "grp_a",
            status = LiveRankingStatus.PENDING_APPROVAL.name,
            overallSummary = "Sesión con gran intensidad colectiva",
            entries = listOf(validEntry)
        )
        assertNull(AiProposalApprovalPolicy.validateProvisionalRanking(pendingReport))
        assertFalse(AiProposalApprovalPolicy.canEnterOfficialStats(pendingReport))

        val prohibitedReport = pendingReport.copy(overallSummary = "Recomendar bajar de peso por IMC")
        assertNotNull(AiProposalApprovalPolicy.validateProvisionalRanking(prohibitedReport))

        val outOfBoundsReport = pendingReport.copy(entries = listOf(validEntry.copy(effectivenessPct = 140L)))
        assertNotNull(AiProposalApprovalPolicy.validateProvisionalRanking(outOfBoundsReport))

        assertTrue(AiProposalApprovalPolicy.canTransitionRankingStatus(LiveRankingStatus.PENDING_APPROVAL, LiveRankingStatus.APPROVED_PUBLISHED))
        assertFalse(AiProposalApprovalPolicy.canTransitionRankingStatus(LiveRankingStatus.APPROVED_PUBLISHED, LiveRankingStatus.APPROVED_PUBLISHED))
        assertFalse(AiProposalApprovalPolicy.canTransitionRankingStatus(LiveRankingStatus.REJECTED, LiveRankingStatus.APPROVED_PUBLISHED))

        val approvedReport = pendingReport.copy(
            status = LiveRankingStatus.APPROVED_PUBLISHED.name,
            approvedByUid = "teacher_1"
        )
        assertTrue(AiProposalApprovalPolicy.canEnterOfficialStats(approvedReport))

        val aiVideo = VideoAnalysisResult(
            requestId = "req_1",
            status = VideoAnalysisReviewStatus.AI_GENERATED,
            technicalObservations = listOf("Codo alineado al lanzar"),
            suggestedDrills = listOf("Tiro libre estático 3x10"),
            disclaimer = "Propuesta formativa",
            sourceOrigin = "AI_PROVIDER",
            confidenceScore = 0.82,
            verifiableCounts = mapOf("tiros" to 10)
        )
        assertNull(AiProposalApprovalPolicy.validateVideoAnalysisOutput(aiVideo))
        assertFalse(AiProposalApprovalPolicy.canEnterOfficialStats(aiVideo))

        val badVideo = aiVideo.copy(canMutateOfficialStats = true)
        assertNotNull(AiProposalApprovalPolicy.validateVideoAnalysisOutput(badVideo))
        assertNotNull(AiProposalApprovalPolicy.validateVideoAnalysisOutput(aiVideo.copy(confidenceScore = 1.5)))
        assertNotNull(AiProposalApprovalPolicy.validateVideoAnalysisOutput(aiVideo.copy(verifiableCounts = mapOf("tiros" to -1))))

        val approvedVideo = AiProposalApprovalPolicy.approveVideoAnalysis(
            result = aiVideo,
            reviewerUid = "teacher_1",
            reviewerName = "Profe A",
            approvedAtIso = "2026-12-20T18:00:00Z",
            correctedObservations = listOf("Buen arco de tiro y equilibrio")
        ).getOrThrow()
        assertEquals(VideoAnalysisReviewStatus.TEACHER_APPROVED, approvedVideo.status)
        assertEquals(listOf("Buen arco de tiro y equilibrio"), approvedVideo.technicalObservations)
        assertFalse(approvedVideo.canMutateOfficialStats)
        assertTrue(AiProposalApprovalPolicy.canEnterOfficialStats(approvedVideo))

        // Double review rejected
        assertTrue(
            AiProposalApprovalPolicy.approveVideoAnalysis(approvedVideo, "teacher_1", "Profe A", "2026-12-20T18:05:00Z").isFailure
        )
        assertTrue(AiProposalApprovalPolicy.rejectVideoAnalysis(approvedVideo, "teacher_1", "Profe A").isFailure)

        val rejectedVideo = AiProposalApprovalPolicy.rejectVideoAnalysis(aiVideo, "teacher_1", "Profe A").getOrThrow()
        assertEquals(VideoAnalysisReviewStatus.REJECTED, rejectedVideo.status)
        assertFalse(AiProposalApprovalPolicy.canEnterOfficialStats(rejectedVideo))
    }

    @Test
    fun inventoryAndPayments_preventNegativeStockAndUnverifiedClientConfirmations() {
        // Inventory
        assertTrue(InventoryValidator.computeNextStock(5, 2, InventoryMovementType.EXIT, 4).isFailure)
        assertTrue(InventoryValidator.computeNextStock(5, 0, InventoryMovementType.ADJUSTMENT, -6).isFailure)
        val loan = InventoryValidator.computeNextStock(10, 1, InventoryMovementType.LOAN, 3).getOrThrow()
        assertEquals(10L, loan.nextQuantity)
        assertEquals(4L, loan.nextLoaned)
        val ret = InventoryValidator.computeNextStock(10, 4, InventoryMovementType.RETURN, 2).getOrThrow()
        assertEquals(2L, ret.nextLoaned)

        // Payment lifecycle transitions
        assertFalse(PaymentLifecyclePolicy.canTransition(PaymentOrderStatus.PENDING, PaymentOrderStatus.PAID, isVerifiedBackend = false))
        assertFalse(PaymentLifecyclePolicy.canTransition(PaymentOrderStatus.PAID, PaymentOrderStatus.REFUNDED, isVerifiedBackend = false))
        assertTrue(PaymentLifecyclePolicy.canTransition(PaymentOrderStatus.PROCESSING, PaymentOrderStatus.PAID, isVerifiedBackend = true))
        assertTrue(PaymentLifecyclePolicy.canTransition(PaymentOrderStatus.PAID, PaymentOrderStatus.REFUNDED, isVerifiedBackend = true))
        assertFalse(PaymentLifecyclePolicy.canTransition(PaymentOrderStatus.CANCELLED, PaymentOrderStatus.PAID, isVerifiedBackend = true))

        val validConfirmation = ProviderPaymentConfirmation(
            transactionId = "tx_sbx_001",
            orderId = "ord_001",
            feeId = "fee_001",
            studentUid = "u_a",
            amountPenCents = 7000L,
            currency = "PEN",
            providerStatus = PaymentOrderStatus.PAID,
            verifiedByBackend = true,
            signatureValidatedOnServer = true,
            isLiveMode = false
        )

        assertTrue(PaymentReconciliationValidator.validate(validConfirmation.copy(signatureValidatedOnServer = false), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(validConfirmation.copy(verifiedByBackend = false), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(validConfirmation.copy(isLiveMode = true), 7000L, liveFlagOverride = false).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(validConfirmation.copy(amountPenCents = 6500L), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(validConfirmation.copy(currency = "USD"), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(validConfirmation, 7000L, processedTransactionIds = setOf("tx_sbx_001")).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(validConfirmation, 7000L, currentStatus = PaymentOrderStatus.CANCELLED).isFailure)

        val decision = PaymentReconciliationValidator.validate(
            confirmation = validConfirmation,
            expectedFeeAmountCents = 7000L,
            currentStatus = PaymentOrderStatus.PROCESSING
        ).getOrThrow()
        assertTrue(decision.approvedForPaidTransition)
        assertEquals(PaymentOrderStatus.PAID, decision.targetStatus)
    }

    @Test
    fun resilience_safeIdsRoleCategoriesRetriesConflictsAuditRedactionAndNotificationPrefs() = runBlocking {
        val idRegex = Regex("^[a-zA-Z0-9_\\-]+$")
        val id1 = SyncAndConflictPolicy.safeDeterministicDocId("notif", "a/b", "c", maxLen = 128)
        val id2 = SyncAndConflictPolicy.safeDeterministicDocId("notif", "a_b", "c", maxLen = 128)
        assertTrue(id1.length <= 128 && idRegex.matches(id1))
        assertTrue(id2.length <= 128 && idRegex.matches(id2))
        assertNotEquals(id1, id2)

        val longA = SyncAndConflictPolicy.safeDeterministicDocId("notif", "x".repeat(200) + "1", maxLen = 120)
        val longB = SyncAndConflictPolicy.safeDeterministicDocId("notif", "x".repeat(200) + "2", maxLen = 120)
        assertTrue(longA.length <= 120 && longB.length <= 120)
        assertNotEquals(longA, longB)

        // Role category scope
        assertTrue(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.TEACHER, NotificationCategory.ATTENDANCE))
        assertTrue(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.TEACHER, NotificationCategory.CALL_UPS))
        assertFalse(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.TEACHER, NotificationCategory.FINANCIAL))
        assertFalse(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.TEACHER, NotificationCategory.TOURNAMENTS))
        assertFalse(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.TEACHER, NotificationCategory.ADMINISTRATIVE))
        assertFalse(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.TEACHER, NotificationCategory.PAYMENT_CONFIRMATION))
        assertTrue(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.ADMIN, NotificationCategory.FINANCIAL))
        assertFalse(CrossModuleEventDispatcher.canActorEmitCategory(UserRole.STUDENT, NotificationCategory.ATTENDANCE))

        // Message-based classifiers (FirebaseFirestoreException.Code uses SparseArray and is verified in Robolectric)
        assertTrue(SyncAndConflictPolicy.isOfflineError(IllegalStateException("Client is offline")))
        assertTrue(SyncAndConflictPolicy.isAuthExpiredError(IllegalStateException("ID token has expired")))

        // Does NOT retry OptimisticConflictException or DuplicateOperationException
        listOf<Throwable>(
            OptimisticConflictException("stale"),
            DuplicateOperationException("dup")
        ).forEach { nonRetryable ->
            var calls = 0
            try {
                SyncAndConflictPolicy.runWithSafeRetry(maxAttempts = 3, initialDelayMs = 1L) {
                    calls++
                    throw nonRetryable
                }
                fail("Expected $nonRetryable to be rethrown")
            } catch (e: Throwable) {
                assertEquals(1, calls)
            }
        }

        // Version & timestamp conflict detection
        assertTrue(SyncAndConflictPolicy.hasVersionConflict(2L, 3L))
        assertFalse(SyncAndConflictPolicy.hasVersionConflict(2L, 2L))
        assertFalse(SyncAndConflictPolicy.hasVersionConflict(null, 2L))
        assertTrue(SyncAndConflictPolicy.hasTimestampConflict(1000L, 1005L))
        assertFalse(SyncAndConflictPolicy.hasTimestampConflict(1000L, 1000L))

        // Audit text redaction
        val rawAudit = "Bearer abcdefgh123456 eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3OCJ9.sig123 " +
            "password=Secret123 secret:topkey hmac=deadbeef kr-hash=998877 api-key=AIzaFakeKey"
        val scrubbed = SyncAndConflictPolicy.sanitizeAuditText(rawAudit)
        assertFalse(scrubbed.contains("abcdefgh123456"))
        assertFalse(scrubbed.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(scrubbed.contains("Secret123"))
        assertFalse(scrubbed.contains("topkey"))
        assertFalse(scrubbed.contains("deadbeef"))
        assertFalse(scrubbed.contains("998877"))
        assertFalse(scrubbed.contains("AIzaFakeKey"))
        assertTrue(scrubbed.contains("[REDACTED]"))
        assertTrue(scrubbed.contains("[REDACTED_JWT]"))

        // Notification preferences
        val muted = NotificationPreference(userId = "u_1", allowNormalInternal = false)
        assertFalse(SyncAndConflictPolicy.canDeliverNotificationForPreference(muted, NotificationCategory.ACHIEVEMENTS, isMandatory = false))
        assertTrue(SyncAndConflictPolicy.canDeliverNotificationForPreference(muted, NotificationCategory.ACHIEVEMENTS, isMandatory = true))
        assertTrue(SyncAndConflictPolicy.canDeliverNotificationForPreference(muted, NotificationCategory.PAYMENT_CONFIRMATION, isMandatory = false))
        assertTrue(SyncAndConflictPolicy.canDeliverNotificationForPreference(muted, NotificationCategory.SCHEDULE_CHANGE, isMandatory = false))
        assertTrue(InstitutionalAutomationEngine.shouldNotify(null, NotificationCategory.SPORTS, isMandatory = false))
    }
}
