package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.data.AdminAccessCodeLookupResult
import com.example.data.AuthProfileRepository
import com.example.data.CrossModuleEventDispatcher
import com.example.data.PublicAppStatusResult
import com.example.model.AccountStatus
import com.example.model.AdminAccessCode
import com.example.model.NotificationCategory
import com.example.model.NotificationPreference
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.CloudFunctionsConfig
import com.example.security.FeatureFlags
import com.example.security.PortalDestination
import com.example.ui.components.LocalCinematicAmbientEnabled
import com.example.ui.components.MaintenanceScreen
import com.example.ui.components.salDarkBackgroundScrimColors
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.InstitutionalAutomationEngine
import com.example.util.InstitutionalEvent
import com.example.util.InstitutionalEventType
import com.example.util.PlannedNotification
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class Fase8SecurityAndCinematicTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `demoted bootstrapped admin is never routed to ADMIN_DASHBOARD`() {
        val demotedTeacher = UserAccount(
            id = "boot_1",
            userId = "boot_1",
            email = AuthProfileRepository.BOOTSTRAPPED_ADMIN_EMAIL,
            role = UserRole.TEACHER.name,
            status = AccountStatus.ACTIVE.name
        )
        assertEquals(
            PortalDestination.TEACHER_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(
                account = demotedTeacher,
                tokenRoleClaim = UserRole.ADMIN.name,
                emailVerified = true
            )
        )

        val demotedStudent = demotedTeacher.copy(role = UserRole.STUDENT.name)
        assertEquals(
            PortalDestination.STUDENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(demotedStudent, tokenRoleClaim = "ADMIN", emailVerified = true)
        )

        val demotedGuest = demotedTeacher.copy(role = UserRole.GUEST.name)
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(demotedGuest, tokenRoleClaim = "ADMIN", emailVerified = true)
        )

        val activeAdmin = demotedTeacher.copy(role = UserRole.ADMIN.name)
        assertEquals(
            PortalDestination.ADMIN_DASHBOARD,
            AuthSecurityHelpers.resolveAuthorizedDestination(activeAdmin, emailVerified = true)
        )

        val suspendedPrincipal = UserAccount(
            id = "sa_1",
            userId = "sa_1",
            email = AuthProfileRepository.SUPER_ADMIN_EMAIL,
            role = UserRole.SUPER_ADMIN.name,
            status = AccountStatus.SUSPENDED.name
        )
        assertEquals(
            PortalDestination.BLOCKED_SUSPENDED,
            AuthSecurityHelpers.resolveAuthorizedDestination(suspendedPrincipal, tokenRoleClaim = "SUPER_ADMIN", emailVerified = true)
        )
    }

    @Test
    fun `admin access code lookup result distinguishes missing code from errors fail-closed`() {
        val found: AdminAccessCodeLookupResult = AdminAccessCodeLookupResult.Found(AdminAccessCode(id = "c1", requireOnLogin = true))
        assertTrue(found is AdminAccessCodeLookupResult.Found)
        assertFalse(found is AdminAccessCodeLookupResult.NotConfigured)

        assertEquals(
            AdminAccessCodeLookupResult.PermissionDenied,
            AdminAccessCodeLookupResult.fromError(
                FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
            )
        )
        assertEquals(
            AdminAccessCodeLookupResult.PermissionDenied,
            AdminAccessCodeLookupResult.fromError(
                FirebaseFirestoreException("unauth", FirebaseFirestoreException.Code.UNAUTHENTICATED)
            )
        )
        assertEquals(
            AdminAccessCodeLookupResult.NetworkError,
            AdminAccessCodeLookupResult.fromError(
                FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
            )
        )
        assertEquals(
            AdminAccessCodeLookupResult.NetworkError,
            AdminAccessCodeLookupResult.fromError(IOException("timeout"))
        )
        assertEquals(
            AdminAccessCodeLookupResult.UnknownError,
            AdminAccessCodeLookupResult.fromError(IllegalStateException("boom"))
        )
    }

    @Test
    fun `public app status result maps errors to fail-closed Unavailable state`() {
        val perm = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
        )
        assertTrue(perm.isPermissionDenied)
        assertFalse(perm.isNetworkError)

        val net = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("unavailable", FirebaseFirestoreException.Code.UNAVAILABLE)
        )
        assertFalse(net.isPermissionDenied)
        assertTrue(net.isNetworkError)

        val unknown = PublicAppStatusResult.fromError(RuntimeException("unexpected"))
        assertFalse(unknown.isPermissionDenied)
        assertFalse(unknown.isNetworkError)
    }

    @Test
    fun `dispatcher payload and teacher eligibility enforce senderUid groupId and no self or priority`() {
        val event = InstitutionalEvent(
            eventId = "evt_1",
            type = InstitutionalEventType.TRAINING_CREATED,
            entityId = "plan_1",
            entityTitle = "Sesión táctica",
            eventDateIso = "2026-12-19",
            actorUid = "teacher_1",
            groupId = "grp_a",
            affectedUids = listOf("student_1")
        )
        val plan = InstitutionalAutomationEngine.planActions(event)
        assertEquals(1, plan.notifications.size)
        val planned = plan.notifications.first()
        assertEquals("grp_a", planned.groupId)

        assertTrue(
            CrossModuleEventDispatcher.isNotificationEligibleForActor(
                actorRole = UserRole.TEACHER,
                actorUid = "teacher_1",
                planned = planned,
                resolvedGroupId = "grp_a",
                preference = NotificationPreference(),
                isMandatory = false
            )
        )
        // Missing groupId -> rejected for TEACHER
        assertFalse(
            CrossModuleEventDispatcher.isNotificationEligibleForActor(
                actorRole = UserRole.TEACHER,
                actorUid = "teacher_1",
                planned = planned.copy(groupId = ""),
                resolvedGroupId = "",
                preference = NotificationPreference(),
                isMandatory = false
            )
        )
        // Self-targeted -> rejected for TEACHER
        assertFalse(
            CrossModuleEventDispatcher.isNotificationEligibleForActor(
                actorRole = UserRole.TEACHER,
                actorUid = "teacher_1",
                planned = planned.copy(recipientUid = "teacher_1"),
                resolvedGroupId = "grp_a",
                preference = NotificationPreference(),
                isMandatory = false
            )
        )
        // Admin-only category -> rejected for TEACHER
        val financialPlanned = PlannedNotification(
            dedupeKey = "k_fin",
            recipientUid = "student_1",
            title = "Pago",
            message = "Pendiente",
            category = NotificationCategory.FINANCIAL,
            priority = "NORMAL",
            relatedEntityType = "studentFees",
            relatedEntityId = "fee_1",
            eventDateLabel = "2026-12-19",
            targetTab = "payments",
            groupId = "grp_a"
        )
        assertFalse(
            CrossModuleEventDispatcher.isNotificationEligibleForActor(
                actorRole = UserRole.TEACHER,
                actorUid = "teacher_1",
                planned = financialPlanned,
                resolvedGroupId = "grp_a",
                preference = NotificationPreference(),
                isMandatory = false
            )
        )
        // Payload contains senderUid & groupId and strictly excludes priority
        val payload = CrossModuleEventDispatcher.buildNotificationPayload(
            planned = planned,
            actorUid = "teacher_1",
            resolvedGroupId = "grp_a",
            safeDocId = "notif_plan_1_student_1",
            createdAt = "SERVER_TS"
        )
        assertEquals("teacher_1", payload["senderUid"])
        assertEquals("grp_a", payload["groupId"])
        assertEquals("student_1", payload["recipientUid"])
        assertFalse(payload.containsKey("priority"))
    }

    @Test
    fun `salDarkBackgroundScrimColors stays translucent across every gradient stop`() {
        val stops = salDarkBackgroundScrimColors()
        assertTrue(stops.size >= 2)
        stops.forEach { color ->
            assertTrue("Expected alpha > 0f, got ${color.alpha}", color.alpha > 0f)
            assertTrue("Expected translucent alpha < 0.5f, got ${color.alpha}", color.alpha < 0.5f)
        }
    }

    @Test
    fun `maintenance screen fail-closed unavailable state preserves safe copy actions and single cinematic backdrop`() {
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    MaintenanceScreen(
                        settings = null,
                        isSignedInNonAdmin = false,
                        statusUnavailable = true,
                        onAdminLoginClick = {},
                        onSignOutClick = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(1, composeTestRule.onAllNodesWithTag("cinematic_background").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithText("VERIFICACIÓN DEL SERVICIO").assertIsDisplayed()
        composeTestRule.onNodeWithTag("status_row_service").assertIsDisplayed()
        composeTestRule.onNodeWithTag("status_row_enrollments").assertIsDisplayed()
        composeTestRule.onNodeWithTag("status_row_whatsapp").assertIsDisplayed()
        composeTestRule.onNodeWithTag("maintenance_admin_login_button").assertIsDisplayed()
    }

    @Test
    fun `all guarded release and backend callable flags remain disabled and invite messages are explicit`() {
        assertFalse(BuildConfig.PARENT_PORTAL_ENABLED)
        assertFalse(BuildConfig.IZIPAY_LIVE_ENABLED)
        assertFalse(BuildConfig.AI_VIDEO_ANALYSIS_ENABLED)
        assertFalse(BuildConfig.ADVANCED_RANKINGS_ENABLED)
        assertFalse(CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES)
        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true))
        assertTrue(AuthProfileRepository.INVITE_SIGNUP_BACKEND_DISABLED_MESSAGE.contains("ENABLE_BACKEND_CALLABLES=false"))
    }
}
