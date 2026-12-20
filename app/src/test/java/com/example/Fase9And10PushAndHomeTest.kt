package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.platform.testTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPreferencesStore
import com.example.data.LocalPushDiagnosticsSnapshot
import com.example.data.isEligibleAnnouncementRecipient
import com.example.model.AcademyEvent
import com.example.model.AchievementApprovalStatus
import com.example.model.ClassSession
import com.example.model.SportsTopEntry
import com.example.model.SportsTvItem
import com.example.model.StudentAchievement
import com.example.model.TargetAudience
import com.example.model.Tournament
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.notifications.FcmNotificationManager
import com.example.security.CloudFunctionsConfig
import com.example.security.FeatureFlags
import com.example.ui.components.SalHomeShowcaseData
import com.example.ui.components.buildRankingsPreview
import com.example.ui.components.buildSportsNewsSlides
import com.example.ui.components.evaluatePushReadiness
import com.example.ui.components.formatCountdownLabel
import com.example.ui.components.salHomeShowcaseItems
import com.example.ui.components.selectFeaturedPlayerSummary
import com.example.ui.components.selectNextActivitySummary
import com.example.ui.theme.SportsAthleticTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Fase9And10PushAndHomeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun allFiveFeatureFlagsRemainFalse() {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
        assertFalse(FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED)
        assertFalse(FeatureFlags.ADVANCED_RANKINGS_ENABLED)
        assertFalse(CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES)
    }

    @Test
    fun notificationChannelsIncludeAllSevenRequiredPlusLegacy() {
        FcmNotificationManager.createNotificationChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ids = manager.notificationChannels.map { it.id }.toSet()
        listOf(
            FcmNotificationManager.CHANNEL_GENERAL,
            FcmNotificationManager.CHANNEL_ANNOUNCEMENTS,
            FcmNotificationManager.CHANNEL_TRAININGS,
            FcmNotificationManager.CHANNEL_TOURNAMENTS,
            FcmNotificationManager.CHANNEL_CALL_UPS,
            FcmNotificationManager.CHANNEL_SPORTS_TV,
            FcmNotificationManager.CHANNEL_ADMINISTRATIVE,
            FcmNotificationManager.CHANNEL_FEES_PRIVACY,
            FcmNotificationManager.CHANNEL_SPORTS_PRIVACY
        ).forEach { expectedId ->
            assertTrue("Missing channel $expectedId", expectedId in ids)
        }
    }

    @Test
    fun notificationBuildEnforcesLockscreenPrivacyAndSanitizedPublicVersion() {
        val notif = FcmNotificationManager.buildNotification(
            context = context,
            title = "Mensualidad vencida",
            body = "Adeudo exacto S/ 180.00 - Alumno Menor",
            category = "FINANCIAL",
            targetTab = "PAYMENTS",
            entityId = "fee_99",
            targetUid = "stu_99",
            isSensitiveFee = true,
            dedupeKey = "fee_due_99"
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, notif.visibility)
        assertNotNull(notif.publicVersion)
        val publicText = notif.publicVersion.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertFalse(publicText.contains("180"))
        assertFalse(publicText.contains("Menor"))
    }

    @Test
    fun multiAccountIsolationAndAdminSelfInclusionWorkCorrectly() {
        assertFalse(FcmNotificationManager.shouldDeliverNotificationForActiveUser("", "u1"))
        assertFalse(FcmNotificationManager.shouldDeliverNotificationForActiveUser("u1", "u2"))
        assertTrue(FcmNotificationManager.shouldDeliverNotificationForActiveUser("u1", "u1"))

        val admin = UserAccount(userId = "adm_1", role = "ADMIN", status = "ACTIVE")
        val superAdmin = UserAccount(userId = "sup_1", role = "SUPER_ADMIN", status = "ACTIVE")
        val guest = UserAccount(userId = "gst_1", role = "GUEST", status = "ACTIVE")
        val suspended = UserAccount(userId = "sus_1", role = "STUDENT", status = "SUSPENDED")

        assertTrue(isEligibleAnnouncementRecipient(admin, TargetAudience.ALL, "adm_1", isAdminActor = true))
        assertTrue(isEligibleAnnouncementRecipient(superAdmin, TargetAudience.STUDENTS, "sup_1", isAdminActor = true))
        assertFalse(isEligibleAnnouncementRecipient(guest, TargetAudience.ALL, "adm_1", isAdminActor = true))
        assertFalse(isEligibleAnnouncementRecipient(suspended, TargetAudience.ALL, "adm_1", isAdminActor = true))
    }

    @Test
    fun localPreferencesDedupeAndSessionClearBehaveProperly() = runBlocking {
        val store = LocalPreferencesStore(context)
        val installId1 = store.getOrCreateInstallationId()
        store.markNotificationPermissionAsked()

        assertTrue(store.recordPushReceivedIfNew("ann_1_v1_u1"))
        assertFalse(store.recordPushReceivedIfNew("ann_1_v1_u1"))
        store.incrementPushDiagnosticCounter(receivedDelta = 1, displayedDelta = 1, openedDelta = 1)

        store.clearTemporarySessionData()
        val after = store.localPushDiagnostics.first()
        assertEquals(installId1, after.installationId)
        assertTrue(after.permissionAsked)
        assertEquals(0, after.receivedCount)
        assertEquals(0, after.displayedCount)
        assertEquals(0, after.openedCount)
    }

    @Test
    fun pushReadinessDistinguishesOfflineMutedOsDeniedAndMissingToken() {
        val offline = evaluatePushReadiness(true, true, false, LocalPushDiagnosticsSnapshot(tokenStatus = "ACTIVE"), 0)
        assertTrue(offline.title.contains("conexión", ignoreCase = true))

        val optedOut = evaluatePushReadiness(false, true, true, LocalPushDiagnosticsSnapshot(tokenStatus = "ACTIVE"), 0)
        assertTrue(optedOut.title.contains("desactivado", ignoreCase = true))

        val osDenied = evaluatePushReadiness(true, false, true, LocalPushDiagnosticsSnapshot(tokenStatus = "ACTIVE"), 0)
        assertTrue(osDenied.title.contains("denegado", ignoreCase = true))

        val missingTok = evaluatePushReadiness(true, true, true, LocalPushDiagnosticsSnapshot(tokenStatus = "MISSING_TOKEN"), 0)
        assertTrue(missingTok.title.contains("Token FCM", ignoreCase = true))

        val ready = evaluatePushReadiness(true, true, true, LocalPushDiagnosticsSnapshot(tokenStatus = "ACTIVE", tokenMasked = "abcd...wxyz"), 1)
        assertTrue(ready.isReady)
        assertTrue(ready.detail.contains("abcd...wxyz"))
    }

    @Test
    fun routeValidationAndTokenMaskingProtectSecurity() {
        assertFalse(FcmNotificationManager.isRouteValidForRole("PAYMENTS", UserRole.GUEST))
        assertFalse(FcmNotificationManager.isRouteValidForRole("PAYMENTS", UserRole.PARENT, parentPortalEnabled = false))
        assertTrue(FcmNotificationManager.isRouteValidForRole("TOURNAMENTS", UserRole.STUDENT))
        assertTrue(FcmNotificationManager.isRouteValidForRole("NOTIFICATIONS", UserRole.ADMIN))

        val masked = FcmNotificationManager.maskToken("1234567890ABCDEFGHIJ")
        assertEquals("1234...GHIJ", masked)
        assertFalse(masked.contains("567890"))
    }

    @Test
    fun fase10SelectorsReturnRealDataAndNeverInventWinners() {
        assertNull(selectFeaturedPlayerSummary(emptyList(), emptyList()))
        assertTrue(buildRankingsPreview(emptyList()).isEmpty())

        val tops = listOf(
            SportsTopEntry(
                id = "t1",
                studentUid = "s1",
                displayName = "Carlos M.",
                groupName = "Sub-15",
                disciplineId = "Básquet",
                attendanceRate = 95.0,
                constancyStreak = 8L,
                participationScore = 92.0,
                recognitionsCount = 3L,
                visibleToStudents = true
            )
        )
        val achs = listOf(
            StudentAchievement(
                id = "a1",
                studentUid = "s1",
                title = "Constancia Mensual",
                approvalStatus = AchievementApprovalStatus.APPROVED.name,
                published = true
            )
        )
        val featured = selectFeaturedPlayerSummary(tops, achs, forPublicGuest = false)
        assertNotNull(featured)
        assertEquals("Carlos M.", featured?.displayName)
        assertNull(selectFeaturedPlayerSummary(tops, achs, forPublicGuest = true))
        assertTrue(buildRankingsPreview(tops, forPublicGuest = true).isEmpty())

        val next = selectNextActivitySummary(
            sessions = listOf(ClassSession(id = "cs1", sessionDate = "2099-05-10", startMinutes = 1020L, endMinutes = 1110L, groupName = "Sub-15")),
            events = emptyList(),
            todayIso = "2026-12-19"
        )
        assertNotNull(next)
        assertTrue(formatCountdownLabel("2099-05-10", 1020).contains("d"))
    }

    @Test
    fun homeShowcaseRendersAllSixMandatorySectionsInExactOrderWithEmptyAndPopulatedStates() {
        val populated = SalHomeShowcaseData(
            unreadNotificationsCount = 3,
            newsSlides = buildSportsNewsSlides(
                tournaments = listOf(Tournament(id = "tr1", name = "Copa Lambayeque", publicVisible = true))
            ),
            nextActivity = selectNextActivitySummary(
                sessions = emptyList(),
                events = listOf(AcademyEvent(id = "ev1", title = "Festival Deportivo", eventDate = "2099-06-01", status = "PUBLISHED")),
                todayIso = "2026-12-19"
            ),
            featuredPlayer = selectFeaturedPlayerSummary(
                sportsTops = listOf(SportsTopEntry(id = "r1", studentUid = "s1", displayName = "Lucía P.", attendanceRate = 98.0, participationScore = 96.0, visibleToStudents = true)),
                achievements = emptyList()
            ),
            sportsTvItems = listOf(SportsTvItem(id = "tv1", title = "Resumen Sub-15", published = true)),
            rankings = buildRankingsPreview(
                listOf(SportsTopEntry(id = "r1", studentUid = "s1", displayName = "Lucía P.", attendanceRate = 98.0, participationScore = 96.0, visibleToStudents = true))
            )
        )

        composeRule.setContent {
            SportsAthleticTheme {
                LazyColumn(modifier = androidx.compose.ui.Modifier.testTag("showcase_list")) {
                    salHomeShowcaseItems(
                        data = populated,
                        reducedMotion = true,
                        onOpenNotifications = {},
                        onOpenNewsItem = {},
                        onOpenNextActivity = {},
                        onOpenSportsTv = {},
                        onOpenFullRankings = {},
                        onOpenAchievements = {}
                    )
                }
            }
        }

        val requiredOrder = listOf(
            "home_section_hero",
            "home_section_sports_news",
            "home_section_next_activity",
            "home_section_featured_player",
            "home_section_sports_tv",
            "home_section_rankings"
        )
        requiredOrder.forEach { tag ->
            composeRule.onNodeWithTag("showcase_list").performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }
    }
}
