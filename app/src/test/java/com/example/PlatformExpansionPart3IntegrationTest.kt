package com.example

import com.example.data.PendingBackendVideoAnalysisAdapter
import com.example.model.AccountStatus
import com.example.model.AchievementApprovalStatus
import com.example.model.Announcement
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.CallUpStatus
import com.example.model.ClassSession
import com.example.model.FeeStatus
import com.example.model.MatchStatus
import com.example.model.NotificationCategory
import com.example.model.RankingHistorySnapshot
import com.example.model.SessionStatus
import com.example.model.SportEvaluation
import com.example.model.StudentAchievement
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.TeamCallUp
import com.example.model.TournamentMatch
import com.example.model.TrainingGroup
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.model.SportsAiTaskType
import com.example.model.VideoAnalysisPipelineStep
import com.example.model.VideoAnalysisRequest
import com.example.model.VideoAnalysisReviewStatus
import com.example.model.VideoAnalysisSafetyGuard
import com.example.security.FeatureFlags
import com.example.security.PaymentOrderStatus
import com.example.security.PaymentReconciliationValidator
import com.example.security.ProviderPaymentConfirmation
import com.example.util.AnnouncementTemplateInput
import com.example.util.AnnouncementTemplateType
import com.example.util.AnnouncementTemplates
import com.example.util.ExportReportSpec
import com.example.util.InstitutionalAutomationEngine
import com.example.util.InstitutionalEvent
import com.example.util.InstitutionalEventType
import com.example.util.InstitutionalReportType
import com.example.util.InstitutionalReportsEngine
import com.example.util.InternalSearchAndActivityEngine
import com.example.util.RankingAndAchievementEngine
import com.example.util.ReportDataSnapshot
import com.example.util.ReportExportHelper
import com.example.util.ReportFilter
import com.example.util.SearchEntityType
import com.example.util.TrainingAndAdminIntelligenceEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformExpansionPart3IntegrationTest {

    @Test
    fun featureFlagsDefaultsAndVideoAdapterDataLayerGuard() = runTest {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
        assertFalse(FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED)
        assertTrue(FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED)
        assertFalse(FeatureFlags.ADVANCED_RANKINGS_ENABLED)

        assertEquals(5, FeatureFlags.snapshot().size)
        assertFalse(FeatureFlags.isAiVideoAnalysisEffectivelyEnabled(backendConfigured = true))
        assertTrue(
            FeatureFlags.isAiVideoAnalysisEffectivelyEnabled(
                backendConfigured = true,
                buildFlagOverride = true
            )
        )
        assertFalse(FeatureFlags.isAdvancedRankingsEffectivelyEnabled(remoteEnabled = true))

        val adapterDefault = PendingBackendVideoAnalysisAdapter()
        assertFalse(adapterDefault.isVideoAnalysisBackendConfigured())

        val validRequest = VideoAnalysisRequest(
            videoDraftId = "vid_draft_1",
            groupId = "grp_u15",
            focusArea = "Balance de tiro libre y postura",
            containsMinors = true,
            consentVerified = true,
            disciplineId = "disc_basket",
            sessionId = "ses_1",
            seasonLabel = "2026",
            exerciseType = "Tiro"
        )
        val blockedByFlag = adapterDefault.submitAnalysis(validRequest)
        assertTrue(blockedByFlag.isFailure)
        assertTrue(blockedByFlag.exceptionOrNull()?.message.orEmpty().contains("AI_VIDEO_ANALYSIS_ENABLED"))

        val adapterFlagOnNoBackend = PendingBackendVideoAnalysisAdapter(
            flagProvider = { true },
            backendConfiguredProvider = { false }
        )
        assertFalse(adapterFlagOnNoBackend.isVideoAnalysisBackendConfigured())
        val blockedByBackend = adapterFlagOnNoBackend.submitAnalysis(validRequest)
        assertTrue(blockedByBackend.isFailure)
        assertTrue(blockedByBackend.exceptionOrNull()?.message.orEmpty().contains("PENDIENTE DE INFRAESTRUCTURA"))
    }

    @Test
    fun sportsAiTaskRoleGatingIsolatesStudentTeacherAdminAndGuest() {
        val studentTasks = SportsAiTaskType.allowedFor(UserRole.STUDENT)
        assertTrue(SportsAiTaskType.STUDENT_CONCEPT_HELP in studentTasks)
        assertTrue(SportsAiTaskType.STUDENT_RULES in studentTasks)
        assertTrue(SportsAiTaskType.APP_HELP in studentTasks)
        assertFalse(SportsAiTaskType.SESSION_SUMMARY in studentTasks)
        assertFalse(SportsAiTaskType.ADMIN_STATS_SUMMARY in studentTasks)
        assertFalse(SportsAiTaskType.ADMIN_INCONSISTENCY_CHECK in studentTasks)

        val teacherTasks = SportsAiTaskType.allowedFor(UserRole.TEACHER)
        assertTrue(SportsAiTaskType.SESSION_SUMMARY in teacherTasks)
        assertTrue(SportsAiTaskType.SESSION_PLAN_STRUCTURE in teacherTasks)
        assertTrue(SportsAiTaskType.APP_HELP in teacherTasks)
        assertFalse(SportsAiTaskType.ADMIN_STATS_SUMMARY in teacherTasks)

        val adminTasks = SportsAiTaskType.allowedFor(UserRole.ADMIN)
        assertTrue(SportsAiTaskType.ADMIN_STATS_SUMMARY in adminTasks)
        assertTrue(SportsAiTaskType.SESSION_SUMMARY in adminTasks)

        assertTrue(SportsAiTaskType.allowedFor(UserRole.GUEST).isEmpty())
        assertEquals(22, SportsAiTaskType.entries.size)
    }

    @Test
    fun flowAnnouncementToNotificationToCalendarIsDateBoundAndDeduplicated() {
        assertTrue(AnnouncementTemplates.isValidIsoDate("2026-12-20"))
        assertFalse(AnnouncementTemplates.isValidIsoDate("20/12/2026"))
        assertFalse(AnnouncementTemplates.isValidIsoDate("2026-13-01"))
        assertEquals(7, AnnouncementTemplateType.entries.size)

        val draft = AnnouncementTemplates.render(
            template = AnnouncementTemplateType.CANCELLATION,
            input = AnnouncementTemplateInput(
                groupName = "Sub-15 Varones",
                disciplineName = "Baloncesto",
                exactDateIso = "2026-12-20",
                reason = "Mantenimiento de coliseo"
            )
        )
        assertTrue(draft.dateValid)
        assertTrue(draft.title.contains("2026-12-20"))
        assertTrue(draft.body.contains("exclusivamente a la fecha exacta 2026-12-20"))
        assertTrue(draft.body.contains("no modifica automáticamente otros días"))
        assertTrue(draft.requiresAck)

        val event = InstitutionalEvent(
            eventId = "evt_1",
            type = InstitutionalEventType.TRAINING_CANCELLED,
            entityId = "ses_20261220_u15",
            entityTitle = "Sub-15 Varones",
            eventDateIso = "2026-12-20",
            actorUid = "admin_1",
            groupId = "grp_u15",
            affectedUids = listOf("stu_1", "stu_2", "stu_1", " "),
            reason = "Mantenimiento de coliseo"
        )
        val firstPlan = InstitutionalAutomationEngine.planActions(event)
        assertFalse(firstPlan.alreadyProcessed)
        assertTrue(firstPlan.shouldUpdateCalendar)
        assertTrue(firstPlan.shouldSuggestAnnouncement)
        assertNotNull(firstPlan.announcementDraft)
        assertNotNull(firstPlan.calendarHistoryEntry)
        assertEquals(NotificationCategory.SCHEDULE_CHANGE, firstPlan.targetNotificationCategory)
        assertEquals("URGENT", firstPlan.priority)
        assertEquals(2, firstPlan.notifications.size)
        assertEquals(setOf("stu_1", "stu_2"), firstPlan.notifications.map { it.recipientUid }.toSet())

        val secondPlan = InstitutionalAutomationEngine.planActions(
            event = event,
            processedDedupeKeys = setOf(firstPlan.eventDedupeKey)
        )
        assertTrue(secondPlan.alreadyProcessed)
        assertFalse(secondPlan.shouldUpdateCalendar)
        assertTrue(secondPlan.notifications.isEmpty())
    }

    @Test
    fun flowSessionToAttendanceToStatsReportsMissingDataAndDeduplicates() {
        val session = ClassSession(
            id = "ses_100",
            sessionDate = "2026-12-18",
            startMinutes = 960L,
            endMinutes = 1050L,
            groupId = "grp_u15",
            groupName = "Sub-15",
            disciplineId = "disc_b",
            status = SessionStatus.FINISHED.name,
            facilityName = "Coliseo"
        )
        val attendance = listOf(
            AttendanceRecord(id = "a1", sessionId = "ses_100", sessionDate = "2026-12-18", groupId = "grp_u15", studentUid = "stu_1", status = AttendanceStatus.PRESENT.name),
            // Duplicate (ses_100, stu_1) must be collapsed
            AttendanceRecord(id = "a1_dup", sessionId = "ses_100", sessionDate = "2026-12-18", groupId = "grp_u15", studentUid = "stu_1", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(id = "a2", sessionId = "ses_100", sessionDate = "2026-12-18", groupId = "grp_u15", studentUid = "stu_2", status = AttendanceStatus.ABSENT.name)
        )

        val summary = TrainingAndAdminIntelligenceEngine.analyzeTrainingSession(
            session = session,
            attendance = attendance,
            plans = emptyList(),
            evaluations = emptyList(),
            sportsTvItems = emptyList()
        )
        assertEquals(2, summary.totalAttendanceRecords)
        assertEquals(1, summary.presentCount)
        assertEquals(1, summary.absentCount)
        assertEquals(50.0, summary.attendanceRatePct ?: -1.0, 0.01)
        assertNull(summary.averageEvaluationScore)
        assertTrue(summary.missingDataNotes.any { it.contains("plan", ignoreCase = true) })
        assertTrue(summary.missingDataNotes.any { it.contains("evaluaciones", ignoreCase = true) })
        assertTrue(summary.missingDataNotes.any { it.contains("vídeos", ignoreCase = true) })

        val snapshot = ReportDataSnapshot(
            students = listOf(
                StudentProfile(id = "s1", userId = "stu_1", nombres = "Mateo", apellidos = "Rojas", groupId = "grp_u15", disciplineId = "disc_b"),
                StudentProfile(id = "s2", userId = "stu_2", nombres = "Diego", apellidos = "Paz", groupId = "grp_u15", disciplineId = "disc_b")
            ),
            teachers = listOf(TeacherProfile(id = "t1", userId = "coach_1", nombres = "Carlos", apellidos = "Diaz")),
            groups = listOf(TrainingGroup(id = "grp_u15", name = "Sub-15", disciplineId = "disc_b", coachUid = "coach_1")),
            sessions = listOf(session),
            attendance = attendance,
            todayIso = "2026-12-18"
        )
        val stats = InstitutionalReportsEngine.computeDeduplicatedInstitutionalStats(ReportFilter(), snapshot)
        assertEquals(2, stats.attendanceTotalRecords)
        assertEquals(50.0, stats.attendancePct, 0.01)
        assertEquals(1, stats.completedTrainings)
        assertEquals(11, stats.sources.size)
        assertEquals("attendanceRecords (dedup.)", stats.sources["Asistencia (%)"])
    }

    @Test
    fun flowTrainingToEvaluationToProgressReflectsRealAverageWithoutDuplicates() {
        val session = ClassSession(
            id = "ses_200",
            sessionDate = "2026-12-18",
            groupId = "grp_u15",
            groupName = "Sub-15",
            status = SessionStatus.FINISHED.name
        )
        val evals = listOf(
            SportEvaluation(id = "ev_1", studentUid = "stu_1", groupId = "grp_u15", periodLabel = "2026-Q4", evaluationDate = "2026-12-18", overallScore = 18.0),
            SportEvaluation(id = "ev_1", studentUid = "stu_1", groupId = "grp_u15", periodLabel = "2026-Q4", evaluationDate = "2026-12-18", overallScore = 18.0),
            SportEvaluation(id = "ev_2", studentUid = "stu_2", groupId = "grp_u15", periodLabel = "2026-Q4", evaluationDate = "2026-12-18", overallScore = 14.0)
        )
        val summary = TrainingAndAdminIntelligenceEngine.analyzeTrainingSession(
            session = session,
            attendance = emptyList(),
            plans = emptyList(),
            evaluations = evals,
            sportsTvItems = emptyList()
        )
        assertEquals(2, summary.evaluationCount)
        assertEquals(16.0, summary.averageEvaluationScore ?: -1.0, 0.01)

        val students = listOf(
            StudentProfile(id = "s1", userId = "stu_1", nombres = "Mateo", apellidos = "Rojas", groupId = "grp_u15"),
            StudentProfile(id = "s2", userId = "stu_2", nombres = "Diego", apellidos = "Paz", groupId = "grp_u15")
        )
        val groups = listOf(TrainingGroup(id = "grp_u15", name = "Sub-15", coachUid = "coach_1"))
        val rankings = RankingAndAchievementEngine.deduplicateAndComputeRankings(
            students = students,
            groups = groups,
            attendance = emptyList(),
            evaluations = evals,
            achievements = emptyList(),
            periodLabel = "2026-Q4",
            visibleToStudents = true,
            visibleToTeachers = true,
            updatedByUid = "admin_1"
        )
        val stu1 = rankings.first { it.studentUid == "stu_1" }
        assertTrue(stu1.progressScore > 0.0)
    }

    @Test
    fun flowVideoToAnalysisToTeacherReviewEnforcesPipelineEthicsAndTransitions() {
        assertEquals(9, VideoAnalysisPipelineStep.entries.size)
        assertEquals(1, VideoAnalysisPipelineStep.entries.first().stepNumber)
        assertEquals(9, VideoAnalysisPipelineStep.entries.last().stepNumber)

        val biometric = VideoAnalysisRequest(
            videoDraftId = "v1",
            groupId = "g1",
            focusArea = "Postura",
            requestsBiometricOrFaceId = true,
            consentVerified = true
        )
        assertNotNull(VideoAnalysisSafetyGuard.validateRequest(biometric))

        val medical = VideoAnalysisRequest(
            videoDraftId = "v1",
            groupId = "g1",
            focusArea = "Postura",
            requestsMedicalDiagnosis = true,
            consentVerified = true
        )
        assertNotNull(VideoAnalysisSafetyGuard.validateRequest(medical))

        val missingConsent = VideoAnalysisRequest(
            videoDraftId = "v1",
            groupId = "g1",
            focusArea = "Postura",
            containsMinors = true,
            consentVerified = false
        )
        assertNotNull(VideoAnalysisSafetyGuard.validateRequest(missingConsent))

        assertTrue(VideoAnalysisSafetyGuard.canTransitionReviewStatus(VideoAnalysisReviewStatus.AI_GENERATED, VideoAnalysisReviewStatus.PENDING_REVIEW))
        assertTrue(VideoAnalysisSafetyGuard.canTransitionReviewStatus(VideoAnalysisReviewStatus.PENDING_REVIEW, VideoAnalysisReviewStatus.TEACHER_APPROVED))
        assertTrue(VideoAnalysisSafetyGuard.canTransitionReviewStatus(VideoAnalysisReviewStatus.PENDING_REVIEW, VideoAnalysisReviewStatus.REJECTED))
        assertFalse(VideoAnalysisSafetyGuard.canTransitionReviewStatus(VideoAnalysisReviewStatus.TEACHER_APPROVED, VideoAnalysisReviewStatus.PENDING_REVIEW))
        assertFalse(VideoAnalysisSafetyGuard.canTransitionReviewStatus(VideoAnalysisReviewStatus.REJECTED, VideoAnalysisReviewStatus.TEACHER_APPROVED))
    }

    @Test
    fun flowSportsResultToRankingDeduplicatesAndComputesLatestPositionDeltas() {
        val students = listOf(
            StudentProfile(id = "s1", userId = "stu_1", nombres = "Ana", apellidos = "Cruz", groupId = "grp_1"),
            StudentProfile(id = "s2", userId = "stu_2", nombres = "Beto", apellidos = "Vera", groupId = "grp_1"),
            StudentProfile(id = "s3", userId = "stu_3", nombres = "Carla", apellidos = "Soto", groupId = "grp_1")
        )
        val groups = listOf(TrainingGroup(id = "grp_1", name = "Sub-15", coachUid = "c1"))
        val attendanceWithDupes = listOf(
            AttendanceRecord(id = "r1", sessionId = "s1", sessionDate = "2026-12-01", groupId = "grp_1", studentUid = "stu_1", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(id = "r1b", sessionId = "s1", sessionDate = "2026-12-01", groupId = "grp_1", studentUid = "stu_1", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(id = "r1c", sessionId = "s1", sessionDate = "2026-12-01", groupId = "grp_1", studentUid = "stu_1", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(id = "r2", sessionId = "s1", sessionDate = "2026-12-01", groupId = "grp_1", studentUid = "stu_2", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(id = "r3", sessionId = "s2", sessionDate = "2026-12-02", groupId = "grp_1", studentUid = "stu_1", status = AttendanceStatus.ABSENT.name),
            AttendanceRecord(id = "r4", sessionId = "s2", sessionDate = "2026-12-02", groupId = "grp_1", studentUid = "stu_2", status = AttendanceStatus.PRESENT.name)
        )
        val evals = listOf(
            SportEvaluation(id = "e1", studentUid = "stu_2", groupId = "grp_1", periodLabel = "2026-12", evaluationDate = "2026-12-10", overallScore = 19.0),
            SportEvaluation(id = "e2", studentUid = "stu_1", groupId = "grp_1", periodLabel = "2026-12", evaluationDate = "2026-12-10", overallScore = 12.0)
        )
        val entries = RankingAndAchievementEngine.deduplicateAndComputeRankings(
            students = students,
            groups = groups,
            attendance = attendanceWithDupes,
            evaluations = evals,
            achievements = emptyList(),
            periodLabel = "2026-12",
            visibleToStudents = true,
            visibleToTeachers = true,
            updatedByUid = "admin_1"
        )
        val stu1Entry = entries.first { it.studentUid == "stu_1" }
        assertEquals(50.0, stu1Entry.attendanceRate, 0.01)

        // Ensure newest previous snapshot wins when multiple snapshots exist
        val topUid = entries[0].studentUid
        val secondUid = entries[1].studentUid
        val thirdUid = entries[2].studentUid
        val previous = listOf(
            RankingHistorySnapshot("2026-10", topUid, "Old", rank = 3, participationScore = 50.0, recordedAtIso = "2026-10-01"),
            RankingHistorySnapshot("2026-11", topUid, "Prev", rank = 2, participationScore = 70.0, recordedAtIso = "2026-11-01"),
            RankingHistorySnapshot("2026-11", secondUid, "Prev", rank = 1, participationScore = 80.0, recordedAtIso = "2026-11-01")
        )
        val (changes, newSnaps) = RankingAndAchievementEngine.computePositionHistory(
            previousSnapshots = previous,
            currentEntries = entries,
            periodLabel = "2026-12",
            recordedAtIso = "2026-12-18"
        )
        assertEquals(3, newSnaps.size)
        assertEquals("+1", changes.first { it.studentUid == topUid }.label)
        assertEquals("-1", changes.first { it.studentUid == secondUid }.label)
        assertEquals("Nuevo", changes.first { it.studentUid == thirdUid }.label)
    }

    @Test
    fun flowTournamentAndCallUpEventsProduceCategorizedDedupedNotifications() {
        val callUpPlan = InstitutionalAutomationEngine.planActions(
            InstitutionalEvent(
                eventId = "e_cu",
                type = InstitutionalEventType.CALL_UP_PUBLISHED,
                entityId = "cu_final",
                entityTitle = "Final Copa Lambayeque",
                eventDateIso = "2026-12-22",
                actorUid = "coach_1",
                affectedUids = listOf("stu_1", "stu_2")
            )
        )
        assertEquals(NotificationCategory.CALL_UPS, callUpPlan.targetNotificationCategory)
        assertEquals(2, callUpPlan.notifications.size)
        assertTrue(callUpPlan.shouldUpdateCalendar)

        val tournamentPlan = InstitutionalAutomationEngine.planActions(
            InstitutionalEvent(
                eventId = "e_t",
                type = InstitutionalEventType.TOURNAMENT_CREATED,
                entityId = "t_copa_2026",
                entityTitle = "Copa Verano",
                eventDateIso = "2027-01-10",
                actorUid = "admin_1",
                affectedUids = listOf("stu_1")
            )
        )
        assertEquals(NotificationCategory.TOURNAMENTS, tournamentPlan.targetNotificationCategory)
        assertEquals(1, tournamentPlan.notifications.size)
        assertTrue(tournamentPlan.notifications.first().dedupeKey.startsWith("notif_tournament_created_"))
    }

    @Test
    fun flowPaymentReconciliationAndFinancialReportRoleGateAndCsvSanitization() {
        val base = ProviderPaymentConfirmation(
            transactionId = "tx_9001",
            orderId = "ord_9001",
            feeId = "fee_2026_12_s1",
            studentUid = "stu_1",
            amountPenCents = 7000L,
            currency = "PEN",
            providerStatus = PaymentOrderStatus.PAID,
            verifiedByBackend = true,
            signatureValidatedOnServer = true,
            isLiveMode = false
        )
        assertTrue(PaymentReconciliationValidator.validate(base.copy(verifiedByBackend = false), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(base.copy(signatureValidatedOnServer = false), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(base.copy(isLiveMode = true), 7000L, liveFlagOverride = false).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(base.copy(currency = "USD"), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(base.copy(amountPenCents = 5000L), 7000L).isFailure)
        assertTrue(PaymentReconciliationValidator.validate(base, 7000L, processedTransactionIds = setOf("tx_9001")).isFailure)

        val ok = PaymentReconciliationValidator.validate(base, 7000L)
        assertTrue(ok.isSuccess)
        assertTrue(ok.getOrThrow().approvedForPaidTransition)

        val snapshot = ReportDataSnapshot(
            fees = listOf(StudentFee(id = "fee_1", studentUid = "stu_1", studentName = "Mateo", finalAmountPen = 70.0, status = FeeStatus.PAGADO.name)),
            todayIso = "2026-12-18"
        )
        val teacherFin = InstitutionalReportsEngine.buildReportSpec(InstitutionalReportType.FINANCIAL, UserRole.TEACHER, ReportFilter(), snapshot)
        assertTrue(teacherFin.isFailure)
        assertTrue(teacherFin.exceptionOrNull() is SecurityException)

        val studentFin = InstitutionalReportsEngine.buildReportSpec(InstitutionalReportType.FINANCIAL, UserRole.STUDENT, ReportFilter(), snapshot)
        assertTrue(studentFin.isFailure)

        val adminFin = InstitutionalReportsEngine.buildReportSpec(InstitutionalReportType.FINANCIAL, UserRole.ADMIN, ReportFilter(), snapshot)
        assertTrue(adminFin.isSuccess)

        val csv = ReportExportHelper.buildCsvString(
            ExportReportSpec(
                filePrefix = "test",
                title = "Test",
                subtitle = "Sub",
                sheetName = "S",
                headers = listOf("ColA", "ColB"),
                rows = listOf(listOf("=CMD('calc')", "+SUM(1,2)"))
            )
        )
        assertTrue(csv.startsWith("\uFEFF"))
        assertFalse(csv.contains(",=CMD"))
        assertFalse(csv.contains(",+SUM"))
        assertTrue(csv.contains("'=CMD"))
        assertTrue(csv.contains("'+SUM"))
    }

    @Test
    fun flowAchievementProposalsDetectQualifyingStudentAndSkipDuplicates() {
        val student = StudentProfile(id = "s1", userId = "stu_1", nombres = "Mateo", apellidos = "Rojas", groupId = "grp_1", disciplineId = "disc_1")
        val fivePresent = (1..5).map { day ->
            AttendanceRecord(
                id = "a_$day",
                sessionId = "ses_$day",
                sessionDate = "2026-12-0$day",
                groupId = "grp_1",
                studentUid = "stu_1",
                status = AttendanceStatus.PRESENT.name
            )
        }
        val evals = listOf(
            SportEvaluation(id = "e1", studentUid = "stu_1", groupId = "grp_1", evaluationDate = "2026-12-10", overallScore = 17.5)
        )
        val callUps = listOf(
            TeamCallUp(id = "cu_1", tournamentId = "t_1", groupId = "grp_1", participantUids = listOf("stu_1"), status = CallUpStatus.PUBLISHED.name)
        )
        val existing = listOf(
            StudentAchievement(id = "ach_old", studentUid = "stu_1", title = "Asistencia Destacada 2026", seasonLabel = "2026")
        )

        val proposals = RankingAndAchievementEngine.detectAchievementProposals(
            students = listOf(student),
            attendance = fivePresent,
            evaluations = evals,
            callUps = callUps,
            existingAchievements = existing,
            seasonLabel = "2026"
        )
        val titles = proposals.map { it.title }.toSet()
        assertFalse("Asistencia Destacada 2026" in titles)
        assertTrue("Racha de Constancia (5+)" in titles)
        assertTrue("Progreso Deportivo Sobresaliente" in titles)
        assertTrue("Participación en Torneo 2026" in titles)
    }

    @Test
    fun adminInconsistencyDetectionFlagsAllExpectedIssuesWithoutMutating() {
        val findings = TrainingAndAdminIntelligenceEngine.detectInstitutionalInconsistencies(
            students = listOf(StudentProfile(id = "s1", userId = "stu_1", nombres = "Solo", apellidos = "Alumno", groupId = "", status = AccountStatus.ACTIVE.name)),
            teachers = listOf(TeacherProfile(id = "t1", userId = "coach_off", nombres = "Inactivo", status = AccountStatus.SUSPENDED.name)),
            groups = listOf(
                TrainingGroup(id = "g1", name = "Sin Profe", coachUid = "", status = AccountStatus.ACTIVE.name),
                TrainingGroup(id = "g2", name = "Profe Inactivo", coachUid = "coach_off", status = AccountStatus.ACTIVE.name)
            ),
            sessions = listOf(
                ClassSession(id = "bad_t", sessionDate = "2026-12-18", startMinutes = 1100, endMinutes = 1000, status = SessionStatus.SCHEDULED.name, facilityName = ""),
                ClassSession(id = "fin_no_att", sessionDate = "2026-12-17", startMinutes = 900, endMinutes = 960, status = SessionStatus.FINISHED.name, facilityName = "Cancha 1")
            ),
            attendance = listOf(
                AttendanceRecord(id = "a1", sessionId = "other", studentUid = "stu_1"),
                AttendanceRecord(id = "a2", sessionId = "other", studentUid = "stu_1")
            ),
            fees = listOf(
                StudentFee(id = "f1", studentUid = "stu_1", dueDate = "2026-11-01", status = FeeStatus.PENDIENTE.name)
            ),
            users = listOf(
                UserAccount(id = "u1", userId = "u1", email = "dup@club.pe"),
                UserAccount(id = "u2", userId = "u2", email = "DUP@club.pe")
            ),
            todayIso = "2026-12-18"
        )
        val ids = findings.map { it.id }.toSet()
        assertTrue("inc_students_no_group" in ids)
        assertTrue("inc_groups_no_coach" in ids)
        assertTrue("inc_groups_inactive_coach" in ids)
        assertTrue("inc_sessions_bad_time" in ids)
        assertTrue("inc_sessions_no_facility" in ids)
        assertTrue("inc_finished_no_attendance" in ids)
        assertTrue("inc_duplicate_attendance" in ids)
        assertTrue("inc_overdue_fees" in ids)
        assertTrue("inc_duplicate_emails" in ids)
    }

    @Test
    fun internalSearchAndActivityFeedEnforceStrictRoleIsolation() {
        val students = listOf(
            StudentProfile(id = "s1", userId = "stu_1", nombres = "Mateo", apellidos = "Rojas", groupId = "grp_a", groupName = "A", coachUid = "coach_a"),
            StudentProfile(id = "s2", userId = "stu_2", nombres = "Lucas", apellidos = "Mendoza", groupId = "grp_b", groupName = "B", coachUid = "coach_b")
        )
        val groups = listOf(
            TrainingGroup(id = "grp_a", name = "Grupo A", coachUid = "coach_a"),
            TrainingGroup(id = "grp_b", name = "Grupo B", coachUid = "coach_b")
        )

        val studentSearchOther = InternalSearchAndActivityEngine.searchAuthorized(
            role = UserRole.STUDENT,
            currentUid = "stu_1",
            currentGroupId = "grp_a",
            query = "Lucas",
            typeFilter = SearchEntityType.STUDENT,
            students = students,
            groups = groups
        )
        assertTrue(studentSearchOther.isEmpty())

        val studentSearchSelf = InternalSearchAndActivityEngine.searchAuthorized(
            role = UserRole.STUDENT,
            currentUid = "stu_1",
            currentGroupId = "grp_a",
            query = "Mateo",
            typeFilter = SearchEntityType.STUDENT,
            students = students,
            groups = groups
        )
        assertEquals(1, studentSearchSelf.size)

        val teacherSearchOther = InternalSearchAndActivityEngine.searchAuthorized(
            role = UserRole.TEACHER,
            currentUid = "coach_a",
            currentGroupId = "",
            query = "Lucas",
            typeFilter = SearchEntityType.STUDENT,
            students = students,
            groups = groups
        )
        assertTrue(teacherSearchOther.isEmpty())

        val adminSearchAll = InternalSearchAndActivityEngine.searchAuthorized(
            role = UserRole.ADMIN,
            currentUid = "admin_1",
            currentGroupId = "",
            query = "Lucas",
            typeFilter = SearchEntityType.STUDENT,
            students = students,
            groups = groups
        )
        assertEquals(1, adminSearchAll.size)

        val feed = InternalSearchAndActivityEngine.buildRecentActivityFeed(
            role = UserRole.STUDENT,
            currentUid = "stu_1",
            currentGroupId = "grp_a",
            announcements = listOf(
                Announcement(id = "a_pub", title = "Aviso activo", active = true, publishStatus = "PUBLISHED", affectedDate = "2026-12-18"),
                Announcement(id = "a_sched", title = "Aviso futuro", active = true, publishStatus = "SCHEDULED", affectedDate = "2026-12-25")
            ),
            callUps = listOf(
                TeamCallUp(id = "cu_draft", title = "Borrador", participantUids = listOf("stu_1"), status = CallUpStatus.DRAFT.name, eventDate = "2026-12-20"),
                TeamCallUp(id = "cu_pub", title = "Oficial", participantUids = listOf("stu_1"), status = CallUpStatus.PUBLISHED.name, eventDate = "2026-12-19")
            ),
            matches = listOf(
                TournamentMatch(id = "m_1", homeTeamName = "SAL", awayTeamName = "Rival", homeScore = 48, awayScore = 42, status = MatchStatus.FINISHED.name, matchDate = "2026-12-17")
            ),
            achievements = listOf(
                StudentAchievement(id = "ach_priv", studentUid = "stu_2", studentName = "Lucas", title = "Privado", published = true, approvalStatus = AchievementApprovalStatus.APPROVED.name, hallOfFame = false, awardedDate = "2026-12-18"),
                StudentAchievement(id = "ach_hof", studentUid = "stu_2", studentName = "Lucas", title = "HOF", published = true, approvalStatus = AchievementApprovalStatus.APPROVED.name, hallOfFame = true, awardedDate = "2026-12-18")
            )
        )
        val feedIds = feed.map { it.referenceId }.toSet()
        assertTrue("a_pub" in feedIds)
        assertFalse("a_sched" in feedIds)
        assertFalse("cu_draft" in feedIds)
        assertTrue("cu_pub" in feedIds)
        assertTrue("m_1" in feedIds)
        assertFalse("ach_priv" in feedIds)
        assertTrue("ach_hof" in feedIds)
    }
}
