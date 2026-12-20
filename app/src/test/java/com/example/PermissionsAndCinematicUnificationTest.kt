package com.example

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.model.AccountStatus
import com.example.model.LineupSlot
import com.example.model.PublicCatalog
import com.example.model.SportsTvItem
import com.example.model.StudentFee
import com.example.model.TrainingPlan
import com.example.model.UserAccount
import com.example.model.UserNotification
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.PortalDestination
import com.example.ui.auth.EmailVerificationPendingScreen
import com.example.ui.auth.InactiveAccountScreen
import com.example.ui.components.CinematicBackdropIntensity
import com.example.ui.components.CinematicBackground
import com.example.ui.components.LocalCinematicAmbientEnabled
import com.example.ui.parent.ParentPortalDisabledScreen
import com.example.ui.publicsite.PublicPortalScreen
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.SalErrorClassifier
import com.example.util.SalErrorKind
import com.example.viewmodel.isSessionTeardownFor
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.PropertyName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class PermissionsAndCinematicUnificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun account(
        uid: String = "uid_test",
        email: String = "miembro@sportsathletic.pe",
        role: UserRole = UserRole.GUEST,
        status: AccountStatus = AccountStatus.ACTIVE
    ): UserAccount = UserAccount(
        id = uid,
        userId = uid,
        email = email,
        nombres = "Prueba",
        apellidos = "Lambayeque",
        role = role.name,
        status = status.name
    )

    private fun assertFirestoreBooleanPropertyName(clazz: Class<*>, expectedName: String) {
        val getter = clazz.getMethod(expectedName)
        val getterAnnotation = getter.getAnnotation(PropertyName::class.java)
        assertNotNull(
            "Expected @get:PropertyName(\"$expectedName\") on ${clazz.simpleName}.$expectedName()",
            getterAnnotation
        )
        assertEquals(expectedName, getterAnnotation?.value)

        val field = clazz.getDeclaredField(expectedName)
        val fieldAnnotation = field.getAnnotation(PropertyName::class.java)
        assertNotNull(
            "Expected @field:PropertyName(\"$expectedName\") on ${clazz.simpleName}.$expectedName",
            fieldAnnotation
        )
        assertEquals(expectedName, fieldAnnotation?.value)
    }

    @Test
    fun `error classifier maps email verification missing index permission and core failures`() {
        val unverified = SalErrorClassifier.classify("EMAIL_NOT_VERIFIED", subject = "tu perfil")
        assertEquals(SalErrorKind.EMAIL_NOT_VERIFIED, unverified.kind)
        assertTrue(unverified.canRetry)
        assertFalse(unverified.message.contains("EMAIL_NOT_VERIFIED"))

        val unverifiedSpanish = SalErrorClassifier.classify("Debes verificar tu correo electrónico antes de continuar.")
        assertEquals(SalErrorKind.EMAIL_NOT_VERIFIED, unverifiedSpanish.kind)

        val missingIndex = SalErrorClassifier.classify(
            "FAILED_PRECONDITION: The query requires an index.",
            subject = "las notificaciones"
        )
        assertEquals(SalErrorKind.MISSING_INDEX, missingIndex.kind)
        assertTrue(missingIndex.canRetry)

        val denied = SalErrorClassifier.classify(
            "PERMISSION_DENIED: Missing or insufficient permissions.",
            subject = "los anuncios"
        )
        assertEquals(SalErrorKind.PERMISSION_DENIED, denied.kind)
        assertFalse(denied.canRetry)

        val expired = SalErrorClassifier.classify("UNAUTHENTICATED: ID token has been revoked")
        assertEquals(SalErrorKind.SESSION_EXPIRED, expired.kind)
        assertFalse(expired.canRetry)

        val offlineFlag = SalErrorClassifier.classify("any", isOnline = false)
        assertEquals(SalErrorKind.OFFLINE, offlineFlag.kind)
        assertEquals(SalErrorKind.OFFLINE, SalErrorClassifier.classify("UNAVAILABLE: network error").kind)

        assertEquals(SalErrorKind.AUTH_ERROR, SalErrorClassifier.classify("ERROR_WRONG_PASSWORD wrong-password").kind)
        assertEquals(SalErrorKind.NOT_FOUND, SalErrorClassifier.classify("NOT_FOUND: document does not exist").kind)
    }

    @Test
    fun `resolveAuthorizedDestination covers all six roles unverified emails blocked states and parent flag`() {
        val superAdmin = account(email = "eltails9000@gmail.com", role = UserRole.SUPER_ADMIN)
        val admin = account(email = "admin@sportsathletic.pe", role = UserRole.ADMIN)
        val teacher = account(email = "coach@sportsathletic.pe", role = UserRole.TEACHER)
        val student = account(email = "alumno@sportsathletic.pe", role = UserRole.STUDENT)
        val parent = account(email = "padre@sportsathletic.pe", role = UserRole.PARENT)
        val guest = account(email = "invitado@sportsathletic.pe", role = UserRole.GUEST)

        assertEquals(
            PortalDestination.SUPER_ADMIN_DASHBOARD,
            AuthSecurityHelpers.resolveAuthorizedDestination(superAdmin, emailVerified = true)
        )
        assertEquals(
            PortalDestination.ADMIN_DASHBOARD,
            AuthSecurityHelpers.resolveAuthorizedDestination(admin, emailVerified = true)
        )
        assertEquals(
            PortalDestination.TEACHER_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(teacher, emailVerified = true)
        )
        assertEquals(
            PortalDestination.STUDENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(student, emailVerified = true)
        )
        assertEquals(
            PortalDestination.PARENT_PORTAL_DISABLED,
            AuthSecurityHelpers.resolveAuthorizedDestination(parent, emailVerified = true, parentPortalEnabled = false)
        )
        assertEquals(
            PortalDestination.PARENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(parent, emailVerified = true, parentPortalEnabled = true)
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(guest, emailVerified = true)
        )

        // Unverified email must never reach privileged dashboards (including principal SUPER_ADMIN).
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(superAdmin, tokenRoleClaim = "SUPER_ADMIN", emailVerified = false)
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(admin, tokenRoleClaim = "ADMIN", emailVerified = false)
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(teacher, emailVerified = false)
        )

        // Inactive and suspended accounts are always blocked.
        assertEquals(
            PortalDestination.BLOCKED_INACTIVE,
            AuthSecurityHelpers.resolveAuthorizedDestination(
                admin.copy(status = AccountStatus.INACTIVE.name),
                tokenRoleClaim = "ADMIN",
                emailVerified = true
            )
        )
        assertEquals(
            PortalDestination.BLOCKED_SUSPENDED,
            AuthSecurityHelpers.resolveAuthorizedDestination(
                superAdmin.copy(status = AccountStatus.SUSPENDED.name),
                tokenRoleClaim = "SUPER_ADMIN",
                emailVerified = true
            )
        )
    }

    @Test
    fun `public portal renders cinematic backdrop header state toggle bottom nav and spotlight ctas`() {
        var signedInEmail by mutableStateOf<String?>(null)
        var loginClicks = 0
        var portalClicks = 0

        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides true) {
                    PublicPortalScreen(
                        signedInUserEmail = signedInEmail,
                        onOpenLogin = { loginClicks++ },
                        onOpenPrivatePortal = { portalClicks++ },
                        onOpenEnrollmentInPortal = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("cinematic_background").assertExists()
        composeTestRule.onNodeWithText(PublicCatalog.MOTTO, substring = true).assertExists()
        composeTestRule.onNodeWithText(PublicCatalog.SUB_MOTTO, substring = true).assertExists()

        // Bottom navigation tabs for compact viewport
        composeTestRule.onNodeWithTag("bottom_nav_inicio").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_jugadores").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_categorías").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_nav_contacto").assertIsDisplayed()

        // Signed-out header CTA -> signed-in header CTA
        composeTestRule.onNodeWithTag("header_login_button").assertIsDisplayed().performClick()
        assertEquals(1, loginClicks)
        composeTestRule.onAllNodesWithTag("header_panel_button").fetchSemanticsNodes().let {
            assertEquals(0, it.size)
        }

        signedInEmail = "alumno@sportsathletic.pe"
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("header_panel_button").assertIsDisplayed().performClick()
        assertEquals(1, portalClicks)

        // Scroll vertical list to verify spotlight CTAs and community/attention section
        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeTestRule.onAllNodes(verticalScroller).onFirst()
            .performScrollToNode(hasTestTag("public_tournaments_cta"))
        composeTestRule.onNodeWithTag("public_tournaments_cta").assertExists().assertHasClickAction()
        composeTestRule.onNodeWithTag("public_sports_tv_cta").assertExists().assertHasClickAction()
    }

    @Test
    fun `public portal renders cleanly when cinematic ambient motion is disabled`() {
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    PublicPortalScreen(
                        onOpenLogin = {},
                        onOpenPrivatePortal = {},
                        onOpenEnrollmentInPortal = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cinematic_background").assertExists()
        composeTestRule.onNodeWithTag("header_login_button").assertIsDisplayed()
    }

    @Test
    fun `cinematic background hero layer does not intercept touch events`() {
        var clicks = 0
        composeTestRule.setContent {
            SportsAthleticTheme {
                CinematicBackground(intensity = CinematicBackdropIntensity.HERO) {
                    Button(
                        onClick = { clicks++ },
                        modifier = Modifier.testTag("cinematic_touch_probe")
                    ) {
                        Text("Probar toque")
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cinematic_background").assertExists()
        composeTestRule.onNodeWithTag("cinematic_touch_probe").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clicks)
    }

    @Test
    fun `boolean is-prefixed firestore models carry matching getter and field PropertyName annotations`() {
        assertFirestoreBooleanPropertyName(TrainingPlan::class.java, "isTemplate")
        assertFirestoreBooleanPropertyName(StudentFee::class.java, "isScholarshipExempt")
        assertFirestoreBooleanPropertyName(UserNotification::class.java, "isRead")
        assertFirestoreBooleanPropertyName(LineupSlot::class.java, "isStarter")
        assertFirestoreBooleanPropertyName(SportsTvItem::class.java, "isLiveNow")
    }

    @Test
    fun `isSessionTeardownFor fails closed for blank uid and behaves safely under jvm auth state`() {
        assertFalse(isSessionTeardownFor(""))
        assertFalse(isSessionTeardownFor("   "))

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val hasFirebase = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
        if (!hasFirebase) {
            assertFalse(isSessionTeardownFor("uid_active"))
        } else {
            // With an initialized FirebaseApp and no signed-in user, currentUser.uid != "uid_active".
            assertTrue(isSessionTeardownFor("uid_active"))
        }
    }

    @Test
    fun `parent disabled inactive and email verification gate screens render unified cinematic backdrop`() {
        var activeGate by mutableStateOf(0)

        composeTestRule.setContent {
            SportsAthleticTheme {
                when (activeGate) {
                    0 -> ParentPortalDisabledScreen(
                        user = account(role = UserRole.PARENT),
                        onOpenPublicSite = {},
                        onSignOut = {}
                    )
                    1 -> InactiveAccountScreen(
                        user = account(role = UserRole.STUDENT, status = AccountStatus.INACTIVE),
                        onSignOut = {}
                    )
                    else -> EmailVerificationPendingScreen(
                        email = "nuevo@sportsathletic.pe",
                        busy = false,
                        statusMessage = null,
                        errorMessage = null,
                        onCheckVerified = {},
                        onResendVerification = {},
                        onSignOut = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cinematic_background").assertExists()
        composeTestRule.onNodeWithTag("parent_disabled_public_btn").assertExists()

        activeGate = 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cinematic_background").assertExists()
        composeTestRule.onNodeWithTag("inactive_signout_button").assertExists()

        activeGate = 2
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cinematic_background").assertExists()
        composeTestRule.onNodeWithTag("verify_email_refresh_button").assertExists()
    }
}
