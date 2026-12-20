package com.example

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.AiAssistantRepository
import com.example.data.LocalPreferencesStore
import com.example.model.AiLiveAnalysisOutput
import com.example.model.AiPlayerRankingNote
import com.example.model.Discipline
import com.example.model.LiveActivityType
import com.example.model.LiveParticipantRef
import com.example.model.LiveRankingPeriod
import com.example.model.LiveRankingStatus
import com.example.model.LiveSessionStatus
import com.example.model.LiveSportsCatalog
import com.example.model.LiveSportsEvent
import com.example.model.LiveSportsSession
import com.example.model.LiveTrackingMode
import com.example.model.PlayerRankingEntry
import com.example.model.PlayerRankingReport
import com.example.model.TrainingGroup
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.notifications.FcmNotificationManager
import com.example.security.AuthSessionUiState
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.RootNavigationPolicy
import com.example.security.RootNavigationState
import com.example.security.RootScreen
import com.example.security.RootTransitionKey
import com.example.security.SavedAccountRecord
import com.example.security.SavedAccountsCodec
import com.example.security.initialsForName
import com.example.security.isValidHttpsPhotoUrl
import com.example.security.maskEmail
import com.example.security.toTransitionKey
import com.example.ui.auth.AccountSelectorScreen
import com.example.ui.components.LiveSportsRankingsView
import com.example.ui.components.LiveTrackingModeBanner
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.LimaTime
import com.example.util.LiveSportsEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class LiveSportsAndMultiAccountTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val groupA = TrainingGroup(
        id = "grp_a",
        name = "Básquet Sub-14",
        disciplineId = "disc_basket",
        coachUid = "teacher_a",
        coachName = "Prof. A",
        studentUids = listOf("stu_1", "stu_2"),
        status = "ACTIVE"
    )
    private val groupB = TrainingGroup(
        id = "grp_b",
        name = "Vóley Sub-16",
        disciplineId = "disc_volley",
        coachUid = "teacher_b",
        coachName = "Prof. B",
        studentUids = listOf("stu_3"),
        status = "ACTIVE"
    )
    private val inactiveGroupA = groupA.copy(id = "grp_a_old", status = "INACTIVE")

    private val p1 = LiveParticipantRef("stu_1", "st_1", "Mateo Rojas", "10")
    private val p2 = LiveParticipantRef("stu_2", "st_2", "Lucas Paredes", "7")

    private fun sampleSession(
        id: String = "live_1",
        coachUid: String = "teacher_a",
        groupId: String = "grp_a",
        status: LiveSessionStatus = LiveSessionStatus.LIVE
    ) = LiveSportsSession(
        id = id,
        title = "Partido amistoso Sub-14",
        activityType = LiveActivityType.MATCH.name,
        trackingMode = LiveTrackingMode.STATISTICAL_ONLY.name,
        status = status.name,
        disciplineId = "disc_basket",
        disciplineName = "Básquetbol",
        groupId = groupId,
        groupName = "Básquet Sub-14",
        coachUid = coachUid,
        coachName = "Prof. A",
        sessionDate = LimaTime.todayDateStr(),
        participants = listOf(p1, p2),
        participantUids = listOf("stu_1", "stu_2"),
        publicVisibility = false
    )

    private fun resolveRepoFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        assertTrue("Expected file at $relativePath", parent.exists())
        return parent
    }

    // 1. Profesor autorizado inicia LIVE
    @Test
    fun test01_authorizedTeacherCanCreateAndManageLiveSessionOnOwnGroup() {
        assertTrue(LiveSportsEngine.canCreateOrManageLive(UserRole.TEACHER, "teacher_a", groupA))
        assertTrue(LiveSportsEngine.canCreateOrManageLive(UserRole.ADMIN, "admin_1", groupA))
        assertTrue(LiveSportsEngine.canCreateOrManageLive(UserRole.SUPER_ADMIN, "sa_1", groupB))

        val session = sampleSession()
        assertTrue(LiveSportsEngine.canAccessLiveSession(UserRole.TEACHER, "teacher_a", session))
        assertEquals(LiveTrackingMode.STATISTICAL_ONLY.name, session.trackingMode)
        assertFalse(session.publicVisibility)
    }

    // 2. Profesor no autorizado no puede iniciar LIVE
    @Test
    fun test02_unauthorizedTeacherOrStudentCannotStartLiveOnOtherGroup() {
        assertFalse(LiveSportsEngine.canCreateOrManageLive(UserRole.TEACHER, "teacher_b", groupA))
        assertFalse(LiveSportsEngine.canCreateOrManageLive(UserRole.TEACHER, "teacher_a", groupB))
        assertFalse(LiveSportsEngine.canCreateOrManageLive(UserRole.STUDENT, "stu_1", groupA))
        assertFalse(LiveSportsEngine.canCreateOrManageLive(UserRole.GUEST, "guest_1", groupA))
        assertFalse(LiveSportsEngine.canCreateOrManageLive(UserRole.TEACHER, "", groupA))
        assertFalse(LiveSportsEngine.canCreateOrManageLive(UserRole.TEACHER, "teacher_a", null))
        assertFalse(LiveSportsEngine.canAccessLiveSession(UserRole.TEACHER, "teacher_b", sampleSession()))
    }

    // 3. Selección de disciplina y grupo
    @Test
    fun test03_disciplineAndGroupSelectionFiltersOnlyActiveAssignedGroupsAndKpis() {
        val all = listOf(groupA, groupB, inactiveGroupA)
        val teacherAGroups = LiveSportsEngine.filterGroupsForLiveTeacher(UserRole.TEACHER, "teacher_a", all)
        assertEquals(listOf("grp_a"), teacherAGroups.map { it.id })

        val teacherAVolley = LiveSportsEngine.filterGroupsForLiveTeacher(UserRole.TEACHER, "teacher_a", all, "disc_volley")
        assertTrue(teacherAVolley.isEmpty())

        val adminAll = LiveSportsEngine.filterGroupsForLiveTeacher(UserRole.ADMIN, "admin_1", all)
        assertEquals(listOf("grp_a", "grp_b"), adminAll.map { it.id })

        assertTrue(LiveSportsCatalog.metricsForDiscipline("Básquetbol").any { it.key == "points_3" })
        assertTrue(LiveSportsCatalog.metricsForDiscipline("Vóley").any { it.key == "ace" })
        assertTrue(LiveSportsCatalog.metricsForDiscipline("Futsal").any { it.key == "goals" })
        assertFalse(LiveSportsCatalog.isAllowedMetricKey("Básquetbol", "peso"))
        assertFalse(LiveSportsCatalog.isAllowedMetricKey("Básquetbol", "estatura"))
        assertFalse(LiveSportsCatalog.isAllowedMetricKey("Básquetbol", "imc"))
    }

    // 4. Registro de estadísticas
    @Test
    fun test04_statLoggingValidatesParticipantsMetricsAndComputesTotals() {
        val session = sampleSession()
        assertNull(LiveSportsEngine.validateEventForSession(session, "stu_1", "points_2", 2L))
        assertTrue(LiveSportsEngine.validateEventForSession(session, "stu_other", "points_2", 2L) != null)
        assertTrue(LiveSportsEngine.validateEventForSession(session, "stu_1", "apariencia", 1L) != null)
        assertTrue(LiveSportsEngine.validateEventForSession(session, "stu_1", "points_2", 0L) != null)
        assertTrue(LiveSportsEngine.validateEventForSession(session, "stu_1", "points_2", 99L) != null)

        val events = listOf(
            LiveSportsEvent(id = "e1", sessionId = "live_1", studentUid = "stu_1", metricKey = "points_3", valueDelta = 3L),
            LiveSportsEvent(id = "e2", sessionId = "live_1", studentUid = "stu_1", metricKey = "assists", valueDelta = 1L),
            LiveSportsEvent(id = "e3", sessionId = "live_1", studentUid = "stu_1", metricKey = "missed_shot", valueDelta = 1L),
            LiveSportsEvent(id = "e4", sessionId = "live_1", studentUid = "stu_2", metricKey = "points_2", valueDelta = 2L)
        )
        val stats = LiveSportsEngine.computeSessionStats(session, events)
        val s1 = stats.first { it.participant.studentUid == "stu_1" }
        assertEquals(3L, s1.indicators["points_total"])
        assertEquals(1L, s1.indicators["assists"])
        assertEquals(3L, s1.participationCount)
        assertEquals(67L, s1.effectivenessPct)
        assertEquals("stu_1", stats.first().participant.studentUid)
    }

    // 5. Generación de TOP (grounding IA + bloqueo de datos inventados y rasgos físicos)
    @Test
    fun test05_topGenerationGroundsAiOutputRejectsHallucinationsAndForbiddenTraits() {
        val session = sampleSession()
        val events = listOf(
            LiveSportsEvent(id = "e1", sessionId = "live_1", studentUid = "stu_1", metricKey = "points_2", valueDelta = 2L),
            LiveSportsEvent(id = "e2", sessionId = "live_1", studentUid = "stu_1", metricKey = "points_3", valueDelta = 3L),
            LiveSportsEvent(id = "e3", sessionId = "live_1", studentUid = "stu_2", metricKey = "rebounds", valueDelta = 1L)
        )
        val stats = LiveSportsEngine.computeSessionStats(session, events)

        val rawJson = """
            {
              "overallSummary": "Buen ritmo colectivo basado en los registros.",
              "trends": ["Alta efectividad en lanzamientos", "Buen peso y estatura del equipo"],
              "improvements": ["Aumentar rebotes defensivos"],
              "playerNotes": [
                {
                  "studentUid": "stu_1",
                  "proposedPosition": 1,
                  "performanceSummary": "Gran aporte por su estatura e IMC bajo.",
                  "positionExplanation": "5 puntos totales en dos conversiones."
                },
                {
                  "studentUid": "invented_ghost_uid",
                  "proposedPosition": 1,
                  "performanceSummary": "Jugador inexistente",
                  "positionExplanation": "Inventado"
                }
              ]
            }
        """.trimIndent()
        val parsed = AiAssistantRepository.parseLiveAnalysisJson(rawJson, AiAssistantRepository.PRIMARY_MODEL_NAME)
        val report = LiveSportsEngine.buildProvisionalRankingFromAi("top_1", session, stats, parsed)

        assertEquals(LiveRankingStatus.PENDING_APPROVAL.name, report.status)
        assertFalse(report.publicVisibility)
        assertTrue(report.generatedByAi)
        assertEquals(2, report.entries.size)
        assertTrue(report.entries.none { it.studentUid == "invented_ghost_uid" })
        // Forbidden trend filtered out
        assertEquals(listOf("Alta efectividad en lanzamientos"), report.trends)
        // Forbidden player summary replaced by factual fallback
        val e1 = report.entries.first { it.studentUid == "stu_1" }
        assertFalse(LiveSportsEngine.containsForbiddenTrait(e1.performanceSummary))
        assertEquals(1L, e1.position)
        assertEquals("5 puntos totales en dos conversiones.", e1.positionExplanation)

        // Period aggregation check
        val weekly = LiveSportsEngine.aggregateReportsByPeriod(
            reports = listOf(report),
            period = LiveRankingPeriod.WEEKLY,
            disciplineId = "disc_basket",
            groupId = "grp_a"
        )
        assertEquals(2, weekly.size)
    }

    // 6. Corrección de estadísticas
    @Test
    fun test06_statCorrectionUpdatesOrVoidsEventsAndEnforcesOwnership() {
        val session = sampleSession()
        val ev1 = LiveSportsEvent(id = "e1", sessionId = "live_1", coachUid = "teacher_a", studentUid = "stu_1", metricKey = "points_2", valueDelta = 2L)
        val ev2 = LiveSportsEvent(id = "e2", sessionId = "live_1", coachUid = "teacher_a", studentUid = "stu_1", metricKey = "points_3", valueDelta = 3L)

        assertTrue(LiveSportsEngine.canCorrectEvent(UserRole.TEACHER, "teacher_a", ev2))
        assertFalse(LiveSportsEngine.canCorrectEvent(UserRole.TEACHER, "teacher_b", ev2))
        assertFalse(LiveSportsEngine.canCorrectEvent(UserRole.STUDENT, "stu_1", ev2))

        val before = LiveSportsEngine.computeSessionStats(session, listOf(ev1, ev2))
        assertEquals(5L, before.first { it.participant.studentUid == "stu_1" }.indicators["points_total"])

        // Void mistaken triple
        val voidedEv2 = ev2.copy(voided = true, corrected = true, correctionReason = "Anotado a dorsal equivocado")
        val after = LiveSportsEngine.computeSessionStats(session, listOf(ev1, voidedEv2))
        val s1After = after.first { it.participant.studentUid == "stu_1" }
        assertEquals(2L, s1After.indicators["points_total"])
        assertEquals(1L, s1After.participationCount)
    }

    // 7. Aprobación del TOP por el profesor
    @Test
    fun test07_topApprovalWorkflowRequiresTeacherAndBlocksStudentUntilApproved() {
        val pendingReport = PlayerRankingReport(
            id = "top_1",
            sessionId = "live_1",
            sessionTitle = "Partido Sub-14",
            periodType = LiveRankingPeriod.EVENT.name,
            periodKey = "2026-12-17",
            disciplineId = "disc_basket",
            disciplineName = "Básquetbol",
            groupId = "grp_a",
            groupName = "Básquet Sub-14",
            coachUid = "teacher_a",
            participantUids = listOf("stu_1", "stu_2"),
            status = LiveRankingStatus.PENDING_APPROVAL.name,
            publicVisibility = false,
            generatedByAi = true,
            entries = listOf(PlayerRankingEntry(1L, "stu_1", "st_1", "Mateo Rojas", "10", 6.5, mapOf("points_total" to 5L), 100L, 2L))
        )

        assertTrue(LiveSportsEngine.canApproveOrRejectRanking(UserRole.TEACHER, "teacher_a", pendingReport))
        assertFalse(LiveSportsEngine.canApproveOrRejectRanking(UserRole.TEACHER, "teacher_b", pendingReport))
        assertFalse(LiveSportsEngine.canApproveOrRejectRanking(UserRole.STUDENT, "stu_1", pendingReport))
        assertFalse(LiveSportsEngine.canViewRankingReport(UserRole.STUDENT, "stu_1", pendingReport))

        val approved = pendingReport.copy(status = LiveRankingStatus.APPROVED_PUBLISHED.name, approvedByUid = "teacher_a", approvedByName = "Prof. A")
        assertTrue(LiveSportsEngine.canViewRankingReport(UserRole.STUDENT, "stu_1", approved))
        assertFalse(LiveSportsEngine.canApproveOrRejectRanking(UserRole.TEACHER, "teacher_a", approved))

        var approvedCalled = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                LiveSportsRankingsView(
                    reports = listOf(pendingReport),
                    disciplines = listOf(Discipline(id = "disc_basket", name = "Básquetbol")),
                    groups = listOf(groupA),
                    canApprove = true,
                    onApprove = { approvedCalled = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_sports_pending_approval_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("approve_ranking_top_1").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_approve_ranking_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(approvedCalled)
    }

    // 8. Aislamiento entre grupos
    @Test
    fun test08_isolationBetweenGroupsPreventsCrossTeacherAndCrossStudentAccess() {
        val approvedGroupA = PlayerRankingReport(
            id = "top_a",
            groupId = "grp_a",
            coachUid = "teacher_a",
            participantUids = listOf("stu_1", "stu_2"),
            status = LiveRankingStatus.APPROVED_PUBLISHED.name
        )
        assertTrue(LiveSportsEngine.canViewRankingReport(UserRole.TEACHER, "teacher_a", approvedGroupA))
        assertFalse(LiveSportsEngine.canViewRankingReport(UserRole.TEACHER, "teacher_b", approvedGroupA))
        assertTrue(LiveSportsEngine.canViewRankingReport(UserRole.STUDENT, "stu_1", approvedGroupA))
        assertFalse(LiveSportsEngine.canViewRankingReport(UserRole.STUDENT, "stu_3", approvedGroupA))

        // Student view filters out non-participant reports
        composeTestRule.setContent {
            SportsAthleticTheme {
                LiveSportsRankingsView(
                    reports = listOf(approvedGroupA),
                    disciplines = emptyList(),
                    groups = emptyList(),
                    canApprove = false,
                    isStudentView = true,
                    currentUid = "stu_3"
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("ranking_card_top_a").assertCountEquals(0)
        composeTestRule.onNodeWithText("Sin TOPs aprobados aún").assertIsDisplayed()
    }

    // 9. Invitado sin acceso a LIVE privado
    @Test
    fun test09_guestHasZeroAccessToPrivateLiveAndRulesBlockUnauthenticatedReads() {
        val session = sampleSession()
        val approved = PlayerRankingReport(
            id = "top_a",
            coachUid = "teacher_a",
            participantUids = listOf("stu_1"),
            status = LiveRankingStatus.APPROVED_PUBLISHED.name
        )
        assertFalse(LiveSportsEngine.canAccessLiveSession(UserRole.GUEST, "guest_1", session))
        assertFalse(LiveSportsEngine.canAccessLiveSession(UserRole.GUEST, "", session))
        assertFalse(LiveSportsEngine.canViewRankingReport(UserRole.GUEST, "guest_1", approved))
        assertFalse(LiveSportsEngine.canViewRankingReport(UserRole.STUDENT, "", approved))

        val rules = resolveRepoFile("firestore.rules").readText()
        assertTrue(rules.contains("match /liveSportsSessions/{sessionId}"))
        assertTrue(rules.contains("match /liveSportsEvents/{eventId}"))
        assertTrue(rules.contains("match /playerRankings/{rankingId}"))
        assertTrue(rules.contains("publicVisibility == false"))
    }

    // 10. Agregar primera, segunda y tercera cuenta
    @Test
    fun test10_addFirstSecondAndThirdAccountWithSanitizedMetadata() {
        var list = emptyList<SavedAccountRecord>()
        list = SavedAccountsCodec.upsertAccount(
            list,
            SavedAccountRecord("u1", "carlos@club.pe", "Carlos Vega", "TEACHER", "password", 100L, "https://example.com/u1.png")
        ).getOrThrow()
        assertEquals(1, list.size)

        list = SavedAccountsCodec.upsertAccount(
            list,
            SavedAccountRecord("u2", "lucia@club.pe", "Lucía Díaz", "STUDENT", "google.com", 200L, "http://insecure.example.com/x.png")
        ).getOrThrow()
        assertEquals(2, list.size)
        // Non-HTTPS photoUrl is stripped
        assertEquals("", list.first { it.uid == "u2" }.photoUrl)

        list = SavedAccountsCodec.upsertAccount(
            list,
            SavedAccountRecord("u3", "admin@club.pe", "Admin SAL", "ADMIN", "password", 300L)
        ).getOrThrow()
        assertEquals(3, list.size)
        assertEquals(MAX_SAVED_ACCOUNTS, list.size)

        val encoded = SavedAccountsCodec.encode(list)
        val decoded = SavedAccountsCodec.decode(encoded)
        assertEquals(3, decoded.size)
        assertEquals("https://example.com/u1.png", decoded.first { it.uid == "u1" }.photoUrl)
        assertEquals("ca***@club.pe", decoded.first { it.uid == "u1" }.maskedEmail)
    }

    // 11. Bloquear cuarta cuenta
    @Test
    fun test11_blockFourthSavedAccountInCodecAndSelectorUi() {
        val three = listOf(
            SavedAccountRecord("u1", "uno@club.pe", "Uno", "TEACHER", "password", 300L),
            SavedAccountRecord("u2", "dos@club.pe", "Dos", "STUDENT", "password", 200L),
            SavedAccountRecord("u3", "tres@club.pe", "Tres", "ADMIN", "password", 100L)
        )
        assertFalse(SavedAccountsCodec.canAddAccount(three, "cuatro@club.pe"))
        val res = SavedAccountsCodec.upsertAccount(
            three,
            SavedAccountRecord("u4", "cuatro@club.pe", "Cuatro", "STUDENT", "password", 400L)
        )
        assertTrue(res.isFailure)

        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = three,
                    isSignedIn = true,
                    activeUid = "u1",
                    activeEmail = "uno@club.pe",
                    onContinueActive = {},
                    onSelectInactiveAccount = {},
                    onRemoveAccount = {},
                    onAddAccount = {},
                    onGoToWelcome = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("account_selector_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_limit_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_add_account_button").assertIsNotEnabled()
    }

    // 12. Cambiar de cuenta (selector al inicio con >= 2 cuentas y reautenticación de inactiva)
    @Test
    fun test12_switchAccountSelectorAppearsForTwoOrMoreAccountsAndRoutesActions() {
        // 0 accounts -> WELCOME; 1+ unauthenticated -> ACCOUNT_SELECTOR; 1 signed-in -> PORTAL
        assertEquals(RootScreen.WELCOME, RootNavigationPolicy.resolveRootScreen(RootNavigationState(), isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 0))
        assertEquals(RootScreen.ACCOUNT_SELECTOR, RootNavigationPolicy.resolveRootScreen(RootNavigationState(), isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 1))
        assertEquals(RootScreen.AUTHENTICATED_PORTAL, RootNavigationPolicy.resolveRootScreen(RootNavigationState(), isSignedIn = true, maintenanceEnabled = false, savedAccountsCount = 1))

        // 2+ accounts -> ACCOUNT_SELECTOR on cold start
        assertEquals(RootScreen.ACCOUNT_SELECTOR, RootNavigationPolicy.resolveRootScreen(RootNavigationState(), isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 2))
        assertEquals(RootScreen.ACCOUNT_SELECTOR, RootNavigationPolicy.resolveRootScreen(RootNavigationState(), isSignedIn = true, maintenanceEnabled = false, savedAccountsCount = 2))
        assertEquals(RootTransitionKey.ACCOUNT_SELECTOR, RootScreen.ACCOUNT_SELECTOR.toTransitionKey())

        // Dismissing selector enters portal
        val dismissed = RootNavigationPolicy.dismissAccountSelector(RootNavigationState())
        assertEquals(RootScreen.AUTHENTICATED_PORTAL, RootNavigationPolicy.resolveRootScreen(dismissed, isSignedIn = true, maintenanceEnabled = false, savedAccountsCount = 2))

        // Sign-out goes to ACCOUNT_SELECTOR when remembered accounts exist (and WELCOME when 0)
        val afterSignOut = RootNavigationPolicy.onSignedOut()
        assertEquals(RootScreen.ACCOUNT_SELECTOR, RootNavigationPolicy.resolveRootScreen(afterSignOut, isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 2))

        val two = listOf(
            SavedAccountRecord("u1", "carlos@club.pe", "Carlos Vega", "TEACHER", "password", 200L),
            SavedAccountRecord("u2", "lucia@club.pe", "Lucía Díaz", "STUDENT", "password", 100L)
        )
        var continuedActive = false
        var selectedInactive: SavedAccountRecord? = null
        var welcomeClicked = false

        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = two,
                    isSignedIn = true,
                    activeUid = "u1",
                    activeEmail = "carlos@club.pe",
                    onContinueActive = { continuedActive = true },
                    onSelectInactiveAccount = { selectedInactive = it },
                    onRemoveAccount = {},
                    onAddAccount = {},
                    onGoToWelcome = { welcomeClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selector_account_u1").assertHeightIsAtLeast(48.dp).performClick()
        composeTestRule.onNodeWithTag("selector_account_u2").assertHeightIsAtLeast(48.dp).performClick()
        composeTestRule.onNodeWithTag("selector_add_account_button").assertIsEnabled()
        // Normalized emails and role pills are displayed clearly to distinguish remembered accounts
        composeTestRule.onNodeWithText("carlos@club.pe", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("lucia@club.pe", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("PROFESOR", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("ALUMNO", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(continuedActive)
        assertEquals("u2", selectedInactive?.uid)
        assertFalse(welcomeClicked)
    }

    // 13. Aislamiento de datos entre cuentas
    @Test
    fun test13_dataIsolationBetweenAccountsAndMaskedEmailPrivacy() {
        assertEquals("ca***@club.pe", maskEmail("carlos@club.pe"))
        assertEquals("a***@x.pe", maskEmail("ab@x.pe"))
        assertEquals("a***@x.pe", maskEmail("a@x.pe"))
        assertEquals("***", maskEmail("not-an-email"))
        assertEquals("CV", initialsForName("Carlos Vega", "carlos@club.pe"))
        assertEquals("CA", initialsForName("", "carlos@club.pe"))
        assertTrue(isValidHttpsPhotoUrl("https://lh3.googleusercontent.com/avatar.png"))
        assertFalse(isValidHttpsPhotoUrl("javascript:alert(1)"))

        // Verify MainActivity scopes portal UI & ViewModel strictly by UID/role and StudentProfileTab renders ProfileAccountsSection
        val mainActivitySrc = resolveRepoFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(mainActivitySrc.contains("key(firebaseUser.uid)"))
        assertTrue(mainActivitySrc.contains("key = \"\${account.userId}_\${account.role}\""))

        val studentPortalSrc = resolveRepoFile("app/src/main/java/com/example/ui/student/StudentPortalScreens.kt").readText()
        assertTrue(studentPortalSrc.contains("ProfileAccountsSection("))
    }

    // 14. Limpieza de sesión anterior
    @Test
    fun test14_previousSessionCleanupResetsAuthStateAndPrefStore() = runTest {
        val active = UserAccount(userId = "u1", email = "u1@club.pe", nombres = "Uno", role = UserRole.TEACHER.name)
        val authed: AuthSessionUiState = AuthSessionUiState.Authenticated(active, emptyList())
        assertTrue(authed.isAuthenticated)
        val signedOut: AuthSessionUiState = AuthSessionUiState.SignedOut
        assertFalse(signedOut.isAuthenticated)
        assertNull(signedOut.activeEmailOrNull)

        // Verify MainActivity unbinds FCM token, clears tray notifications, consumes deep link, and clears profile on sign-out & switch
        val mainSrc = resolveRepoFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(mainSrc.contains("FcmNotificationManager.clearDisplayedNotifications(appContext)"))
        assertTrue(mainSrc.contains("FcmNotificationManager.unbindTokenForUser"))
        assertTrue(mainSrc.contains("authGateVm.clearProfile()"))

        val vmSrc = resolveRepoFile("app/src/main/java/com/example/viewmodel/AuthGateViewModel.kt").readText()
        assertTrue(vmSrc.contains("_inviteMessage.value = null"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalPreferencesStore(context)
        store.setPendingInviteCode("u1@club.pe", "CODE123456")
        assertEquals("CODE123456", store.getPendingInviteCodeForEmail("u1@club.pe"))
        store.clearPendingInviteCode()
        assertNull(store.getPendingInviteCodeForEmail("u1@club.pe"))
    }

    // 15. Manejo de notificaciones al cambiar de cuenta
    @Test
    fun test15_notificationIsolationAndTrayClearOnAccountSwitch() {
        // Guard checks
        assertFalse(FcmNotificationManager.shouldDeliverNotificationForActiveUser(null, "u1"))
        assertFalse(FcmNotificationManager.shouldDeliverNotificationForActiveUser("", "u1"))
        assertFalse(FcmNotificationManager.shouldDeliverNotificationForActiveUser("u2", "u1"))
        assertTrue(FcmNotificationManager.shouldDeliverNotificationForActiveUser("u1", "u1"))
        assertTrue(FcmNotificationManager.shouldDeliverNotificationForActiveUser("u2", ""))

        // Tray clear check via Robolectric ShadowNotificationManager
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel("test_ch", "Test", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notif = NotificationCompat.Builder(context, "test_ch")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Cuenta anterior")
            .setContentText("Mensaje privado de u1")
            .build()
        nm.notify(101, notif)
        assertEquals(1, shadowNm.size())

        FcmNotificationManager.clearDisplayedNotifications(context)
        assertEquals(0, shadowNm.size())
    }

    @Test
    fun test16_trackingModeBannerAndAiHelperSmokeCheck() {
        composeTestRule.setContent {
            SportsAthleticTheme {
                LiveTrackingModeBanner()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("live_tracking_mode_banner").assertIsDisplayed()
        assertEquals("02:05", LiveSportsEngine.formatDuration(125L))
        assertEquals("01:01:01", LiveSportsEngine.formatDuration(3661L))

        val aiNote = AiPlayerRankingNote("stu_1", 1, "Sólido", "Basado en 2 goles")
        val out = AiLiveAnalysisOutput("Resumen", listOf("Tendencia"), listOf("Mejora"), listOf(aiNote), "gemini-4-hydrogen")
        assertEquals("gemini-4-hydrogen", out.modelUsed)
    }
}
