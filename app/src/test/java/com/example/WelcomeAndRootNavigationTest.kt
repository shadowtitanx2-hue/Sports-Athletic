package com.example

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPreferencesStore
import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.GuestRestrictedReason
import com.example.security.PortalDestination
import com.example.security.RootNavigationPolicy
import com.example.security.RootNavigationState
import com.example.security.RootScreen
import com.example.security.RootTransitionKey
import com.example.security.UnauthenticatedRoute
import com.example.security.toTransitionKey
import com.example.ui.auth.AuthSignInScreen
import com.example.ui.auth.GuestAuthRequiredDialog
import com.example.ui.auth.WelcomeScreen
import com.example.ui.publicsite.PublicPortalScreen
import com.example.ui.publicsite.readSystemPrefersReducedMotion
import com.example.ui.theme.SportsAthleticTheme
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
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class WelcomeAndRootNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class RootHarnessState(
        initialNav: RootNavigationState = RootNavigationState(),
        initialSignedIn: Boolean = false,
        initialMaintenance: Boolean = false
    ) {
        var nav by mutableStateOf(initialNav)
        var isSignedIn by mutableStateOf(initialSignedIn)
        var maintenanceEnabled by mutableStateOf(initialMaintenance)
    }

    private fun advanceAmbient(ms: Long = 1_000L) {
        composeTestRule.mainClock.advanceTimeBy(ms)
        composeTestRule.waitForIdle()
    }

    @Composable
    private fun RootNavigationHarness(state: RootHarnessState) {
        val rootScreen = RootNavigationPolicy.resolveRootScreen(
            state = state.nav,
            isSignedIn = state.isSignedIn,
            maintenanceEnabled = state.maintenanceEnabled
        )
        Box(modifier = Modifier.fillMaxSize()) {
            when (rootScreen.toTransitionKey()) {
                RootTransitionKey.WELCOME -> {
                    WelcomeScreen(
                        animationsEnabled = (rootScreen == RootScreen.WELCOME),
                        onSignInClick = { state.nav = RootNavigationPolicy.openLogin(state.nav, fromPublicSite = false) },
                        onCreateAccountClick = { state.nav = RootNavigationPolicy.openInviteRegistration(state.nav, fromPublicSite = false) },
                        onContinueAsGuestClick = { state.nav = RootNavigationPolicy.continueAsGuest(state.nav) }
                    )
                }
                RootTransitionKey.PUBLIC_SITE -> {
                    PublicPortalScreen(
                        signedInUserEmail = if (state.isSignedIn) "miembro@club.pe" else null,
                        onOpenLogin = { state.nav = RootNavigationPolicy.openLogin(state.nav, fromPublicSite = true) },
                        onOpenPrivatePortal = {
                            if (state.isSignedIn) {
                                state.nav = RootNavigationPolicy.returnToPrivatePortalWhileSignedIn(state.nav, false)
                            } else {
                                state.nav = RootNavigationPolicy.requestRestrictedSectionAsGuest(
                                    state.nav,
                                    GuestRestrictedReason.PRIVATE_PORTAL
                                )
                            }
                        },
                        onOpenEnrollmentInPortal = {
                            if (state.isSignedIn) {
                                state.nav = RootNavigationPolicy.returnToPrivatePortalWhileSignedIn(state.nav, true)
                            } else {
                                state.nav = RootNavigationPolicy.requestRestrictedSectionAsGuest(
                                    state.nav,
                                    GuestRestrictedReason.ENROLLMENT
                                )
                            }
                        },
                        onSignOut = {}
                    )
                }
                RootTransitionKey.AUTH -> {
                    val backCd = if (RootNavigationPolicy.shouldReturnBackToPublicSite(state.nav, state.isSignedIn)) {
                        stringResource(R.string.welcome_back_to_public_cd)
                    } else {
                        stringResource(R.string.welcome_back_to_welcome_cd)
                    }
                    AuthSignInScreen(
                        rememberedEmail = "",
                        rememberEmailEnabled = true,
                        authBusy = false,
                        authError = null,
                        authSuccessMessage = null,
                        highlightEnrollment = (rootScreen == RootScreen.AUTH_REGISTER_INVITE) && !state.nav.isAddingAccountMode,
                        isAddingAccount = state.nav.isAddingAccountMode,
                        backContentDescription = backCd,
                        onModeChanged = { isEnroll ->
                            state.nav = RootNavigationPolicy.switchAuthMode(state.nav, isEnroll)
                        },
                        onRememberChanged = { _, _ -> },
                        onSignInCredentials = { _, _, _ -> },
                        onRegisterCredentials = { _, _, _ -> },
                        onForgotPassword = {},
                        onBackToPublic = {
                            state.nav = RootNavigationPolicy.navigateBackFromAuth(state.nav, state.isSignedIn)
                        }
                    )
                }
                RootTransitionKey.AUTHENTICATED_PORTAL -> {
                    Text(
                        text = "Portal Autenticado",
                        modifier = Modifier.testTag("harness_authenticated_portal")
                    )
                }
                RootTransitionKey.MAINTENANCE -> {
                    Text(
                        text = "Mantenimiento",
                        modifier = Modifier.testTag("harness_maintenance")
                    )
                }
                RootTransitionKey.ACCOUNT_SELECTOR -> {
                    Text(
                        text = "Selector de cuentas",
                        modifier = Modifier.testTag("harness_account_selector")
                    )
                }
            }

            if (!state.isSignedIn) {
                state.nav.guestAuthPrompt?.let { reason ->
                    GuestAuthRequiredDialog(
                        reason = reason,
                        onDismiss = { state.nav = RootNavigationPolicy.dismissGuestAuthPrompt(state.nav) },
                        onSignInClick = { state.nav = RootNavigationPolicy.openLogin(state.nav, fromPublicSite = true) },
                        onCreateAccountClick = { state.nav = RootNavigationPolicy.openInviteRegistration(state.nav, fromPublicSite = true) }
                    )
                }
            }
        }
    }

    private fun resolveRepoFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        assertTrue("Expected repository file at $relativePath", parent.exists())
        return parent
    }

    private fun sampleAccount(
        role: UserRole,
        status: AccountStatus = AccountStatus.ACTIVE,
        email: String = "${role.name.lowercase()}@sportsathletic.pe"
    ): UserAccount = UserAccount(
        id = "uid_${role.name.lowercase()}",
        userId = "uid_${role.name.lowercase()}",
        email = email,
        nombres = "Usuario",
        apellidos = role.name,
        role = role.name,
        status = status.name
    )

    @Test
    fun test01_unauthenticatedUser_seesWelcomeScreenWithIdentityAndThreeActions() {
        val initialScreen = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = false,
            maintenanceEnabled = false
        )
        assertEquals(RootScreen.WELCOME, initialScreen)

        val harness = RootHarnessState(initialSignedIn = false)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                RootNavigationHarness(harness)
            }
        }
        advanceAmbient(1_200L)

        composeTestRule.onNodeWithTag("welcome_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("welcome_official_logo").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Logotipo oficial de Sports Athletic Lambayeque").assertExists()
        composeTestRule.onNodeWithTag("welcome_academy_name").assertIsDisplayed()
        composeTestRule.onNodeWithTag("welcome_slogan").assertIsDisplayed()
        composeTestRule.onNodeWithText("Entrena • Aprende • Compite").assertIsDisplayed()
        composeTestRule.onNodeWithText("¡Bienvenido!").assertIsDisplayed()
        composeTestRule.onNodeWithText("Forma parte de nuestra comunidad deportiva y alcanza tus metas.").assertIsDisplayed()

        composeTestRule.onNodeWithTag("welcome_login_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag("welcome_create_account_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithTag("welcome_guest_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        composeTestRule.onNodeWithContentDescription("Icono de iniciar sesión", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithContentDescription("Icono de crear cuenta con invitación", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithContentDescription("Icono de explorar como invitado", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("welcome_footer").assertIsDisplayed()
        composeTestRule.onNodeWithText("DEPORTE QUE NOS UNE").assertIsDisplayed()
    }

    @Test
    fun test02_loginButton_opensExistingAuthSignInInLoginModeAndReturnsToWelcome() {
        val harness = RootHarnessState(initialSignedIn = false)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                RootNavigationHarness(harness)
            }
        }
        advanceAmbient(1_200L)

        composeTestRule.onNodeWithTag("welcome_login_button").performClick()
        advanceAmbient(500L)

        assertEquals(UnauthenticatedRoute.AUTH_LOGIN, harness.nav.unauthenticatedRoute)
        composeTestRule.onNodeWithText("Portal de Usuarios").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_email_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("email_signin_button").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("auth_confirm_password_input").assertCountEquals(0)
        composeTestRule.onNodeWithContentDescription("Volver a la pantalla de bienvenida").assertExists()

        composeTestRule.onNodeWithTag("auth_back_public").performClick()
        advanceAmbient(1_200L)
        assertEquals(UnauthenticatedRoute.WELCOME, harness.nav.unauthenticatedRoute)
        composeTestRule.onNodeWithTag("welcome_screen").assertIsDisplayed()
    }

    @Test
    fun test03_createAccountButton_opensExistingAuthSignInInInviteRegisterMode() {
        val harness = RootHarnessState(initialSignedIn = false)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                RootNavigationHarness(harness)
            }
        }
        advanceAmbient(1_200L)

        composeTestRule.onNodeWithTag("welcome_create_account_button").performClick()
        advanceAmbient(500L)

        val resolved = RootNavigationPolicy.resolveRootScreen(harness.nav, isSignedIn = false, maintenanceEnabled = false)
        assertEquals(RootScreen.AUTH_REGISTER_INVITE, resolved)
        assertEquals(RootTransitionKey.AUTH, resolved.toTransitionKey())

        composeTestRule.onNodeWithText("Registro con Invitación").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_access_code_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_email_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_confirm_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("register_button").assertIsDisplayed()

        // Switching to LOGIN keeps the same AUTH transition key so the screen is not recreated
        composeTestRule.onNodeWithTag("auth_mode_login").performClick()
        advanceAmbient(300L)
        assertEquals(RootScreen.AUTH_LOGIN, RootNavigationPolicy.resolveRootScreen(harness.nav, false, false))
        assertEquals(RootTransitionKey.AUTH, RootScreen.AUTH_LOGIN.toTransitionKey())

        composeTestRule.onNodeWithTag("auth_back_public").performClick()
        advanceAmbient(1_200L)
        composeTestRule.onNodeWithTag("welcome_screen").assertIsDisplayed()
    }

    @Test
    fun test04_continueAsGuest_entersPublicPortalDirectlyAndStaysInGuestMode() {
        val harness = RootHarnessState(initialSignedIn = false)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                RootNavigationHarness(harness)
            }
        }
        advanceAmbient(1_200L)

        composeTestRule.onNodeWithTag("welcome_guest_button").performClick()
        advanceAmbient(500L)

        assertEquals(UnauthenticatedRoute.PUBLIC_GUEST, harness.nav.unauthenticatedRoute)
        assertFalse(harness.isSignedIn)
        composeTestRule.onAllNodesWithTag("welcome_screen").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("header_login_button").assertCountEquals(1)
        composeTestRule.onAllNodesWithTag("header_panel_button").assertCountEquals(0)

        // Opening login from guest public site and pressing Back returns to public guest site (not Welcome)
        composeTestRule.onNodeWithTag("header_login_button").performClick()
        advanceAmbient(300L)
        assertEquals(UnauthenticatedRoute.AUTH_LOGIN, harness.nav.unauthenticatedRoute)
        composeTestRule.onNodeWithContentDescription("Volver al sitio público").assertExists()

        composeTestRule.onNodeWithTag("auth_back_public").performClick()
        advanceAmbient(300L)
        assertEquals(UnauthenticatedRoute.PUBLIC_GUEST, harness.nav.unauthenticatedRoute)
        composeTestRule.onAllNodesWithTag("welcome_screen").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("header_login_button").assertCountEquals(1)
    }

    @Test
    fun test05_guestCannotAccessPrivatePanels_showsAuthRequiredDialog() {
        val harness = RootHarnessState(initialSignedIn = false)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                RootNavigationHarness(harness)
            }
        }
        advanceAmbient(1_200L)

        composeTestRule.onNodeWithTag("welcome_guest_button").performClick()
        advanceAmbient(500L)
        composeTestRule.onAllNodesWithTag("welcome_screen").assertCountEquals(0)

        // Once off WelcomeScreen, re-enable autoAdvance to confirm no infinite loop leaks
        // and allow Material 3 AlertDialog windows to settle cleanly.
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        // Tap restricted "Inscribirme" CTA in mobile menu drawer -> shows enrollment auth-required dialog
        composeTestRule.onNodeWithTag("mobile_header_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mobile_drawer_enroll_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals(GuestRestrictedReason.ENROLLMENT, harness.nav.guestAuthPrompt)
        composeTestRule.onAllNodesWithTag("harness_authenticated_portal").assertCountEquals(0)
        composeTestRule.onNodeWithTag("guest_auth_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Acceso requerido").assertIsDisplayed()

        // Dismiss stays in guest mode without returning to Welcome
        composeTestRule.onNodeWithTag("guest_dialog_continue_button").performClick()
        composeTestRule.waitForIdle()
        assertNull(harness.nav.guestAuthPrompt)
        assertEquals(UnauthenticatedRoute.PUBLIC_GUEST, harness.nav.unauthenticatedRoute)
        composeTestRule.onAllNodesWithTag("guest_auth_dialog").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("welcome_screen").assertCountEquals(0)

        // Private portal restriction shows sign-in required dialog and routes to AUTH_LOGIN when chosen
        composeTestRule.runOnUiThread {
            harness.nav = RootNavigationPolicy.requestRestrictedSectionAsGuest(
                harness.nav,
                GuestRestrictedReason.PRIVATE_PORTAL
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("guest_auth_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Inicia sesión para continuar").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("harness_authenticated_portal").assertCountEquals(0)

        composeTestRule.onNodeWithTag("guest_dialog_login_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(UnauthenticatedRoute.AUTH_LOGIN, harness.nav.unauthenticatedRoute)
        assertNull(harness.nav.guestAuthPrompt)
        composeTestRule.onNodeWithTag("email_signin_button").assertIsDisplayed()

        // Returning back from that login keeps guest on the public site
        composeTestRule.onNodeWithTag("auth_back_public").performClick()
        composeTestRule.waitForIdle()
        assertEquals(UnauthenticatedRoute.PUBLIC_GUEST, harness.nav.unauthenticatedRoute)

        // Invite action from dialog routes straight to AUTH_REGISTER_INVITE
        composeTestRule.runOnUiThread {
            harness.nav = RootNavigationPolicy.requestRestrictedSectionAsGuest(
                harness.nav,
                GuestRestrictedReason.ENROLLMENT
            )
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("guest_dialog_invite_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(UnauthenticatedRoute.AUTH_REGISTER_INVITE, harness.nav.unauthenticatedRoute)
        assertNull(harness.nav.guestAuthPrompt)
        composeTestRule.onNodeWithTag("register_button").assertIsDisplayed()
    }

    @Test
    fun test06_guestCannotQueryPaymentsOrPersonalData() {
        assertFalse(RootNavigationPolicy.canAccessAuthenticatedPortal(isSignedIn = false))
        assertFalse(RootNavigationPolicy.canAccessPrivateInstitutionalData(isSignedIn = false, role = null))
        assertFalse(RootNavigationPolicy.canAccessPrivateInstitutionalData(isSignedIn = false, role = UserRole.STUDENT))
        assertFalse(RootNavigationPolicy.canAccessPrivateInstitutionalData(isSignedIn = false, role = UserRole.ADMIN))
        assertFalse(RootNavigationPolicy.canAccessPrivateInstitutionalData(isSignedIn = true, role = UserRole.GUEST))
        assertTrue(RootNavigationPolicy.canAccessPrivateInstitutionalData(isSignedIn = true, role = UserRole.STUDENT))

        val student = sampleAccount(UserRole.STUDENT)
        assertNull(RootNavigationPolicy.resolveAuthenticatedPortalOrNull(isSignedIn = false, account = student))
        assertNull(RootNavigationPolicy.resolveAuthenticatedPortalOrNull(isSignedIn = true, account = null))

        // Verify unauthenticated UI screens never invoke Firestore, private repositories, or anonymous auth
        val publicFiles = listOf(
            "app/src/main/java/com/example/ui/auth/WelcomeScreen.kt",
            "app/src/main/java/com/example/ui/publicsite/PublicPortalScreens.kt",
            "app/src/main/java/com/example/ui/publicsite/PublicPortalComponents.kt"
        )
        val forbiddenTokens = listOf(
            "FirebaseFirestore",
            "FinanceRepository",
            "SportsPerformanceRepository",
            "AcademySessionViewModel",
            "studentFees",
            "izipayTransactions",
            "signInAnonymously"
        )
        for (path in publicFiles) {
            val content = resolveRepoFile(path).readText()
            for (token in forbiddenTokens) {
                assertFalse("$path must not reference $token", content.contains(token))
            }
        }

        // Verify firestore.rules keeps private personal & payment collections protected from unauthenticated reads
        val rules = resolveRepoFile("firestore.rules").readText()
        assertTrue(rules.contains("match /users/{uid} {\n      allow get: if isSignedIn()"))
        assertTrue(rules.contains("match /students/{studentId} {\n      allow get: if isSignedIn()"))
        assertTrue(rules.contains("match /invites/{inviteId} {\n      allow get: if isSignedIn()"))
        assertTrue(rules.contains("match /studentFees/{feeId} {\n      allow get: if isSignedIn()"))
        assertTrue(rules.contains("match /izipayTransactions/{txId} {\n      allow get: if isSignedIn()"))
        assertTrue(rules.contains("match /izipayServerSecrets/{docId} {\n      allow read, write: if false;"))
    }

    @Test
    fun test07_authenticatedStudent_entersStudentPortalDirectly() {
        val screen = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = true,
            maintenanceEnabled = false
        )
        assertEquals(RootScreen.AUTHENTICATED_PORTAL, screen)

        val destination = RootNavigationPolicy.resolveAuthenticatedPortalOrNull(
            isSignedIn = true,
            account = sampleAccount(UserRole.STUDENT),
            tokenRoleClaim = null,
            emailVerified = true
        )
        assertEquals(PortalDestination.STUDENT_PORTAL, destination)
    }

    @Test
    fun test08_authenticatedTeacher_entersTeacherPortalDirectly() {
        val screen = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = true,
            maintenanceEnabled = false
        )
        assertEquals(RootScreen.AUTHENTICATED_PORTAL, screen)

        val destination = RootNavigationPolicy.resolveAuthenticatedPortalOrNull(
            isSignedIn = true,
            account = sampleAccount(UserRole.TEACHER),
            tokenRoleClaim = null,
            emailVerified = true
        )
        assertEquals(PortalDestination.TEACHER_PORTAL, destination)
    }

    @Test
    fun test09_authenticatedAdmin_entersAdminDashboardDirectly() {
        val screen = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = true,
            maintenanceEnabled = false
        )
        assertEquals(RootScreen.AUTHENTICATED_PORTAL, screen)

        val destination = RootNavigationPolicy.resolveAuthenticatedPortalOrNull(
            isSignedIn = true,
            account = sampleAccount(UserRole.ADMIN),
            tokenRoleClaim = UserRole.ADMIN.name,
            emailVerified = true
        )
        assertEquals(PortalDestination.ADMIN_DASHBOARD, destination)
    }

    @Test
    fun test10_authenticatedSuperAdmin_entersSuperAdminDashboardAndBlockedStatusesHold() {
        val screen = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = true,
            maintenanceEnabled = false
        )
        assertEquals(RootScreen.AUTHENTICATED_PORTAL, screen)

        val superAdminDest = RootNavigationPolicy.resolveAuthenticatedPortalOrNull(
            isSignedIn = true,
            account = sampleAccount(UserRole.SUPER_ADMIN),
            tokenRoleClaim = UserRole.SUPER_ADMIN.name,
            emailVerified = true
        )
        assertEquals(PortalDestination.SUPER_ADMIN_DASHBOARD, superAdminDest)

        val inactiveDest = RootNavigationPolicy.resolveAuthenticatedPortalOrNull(
            isSignedIn = true,
            account = sampleAccount(UserRole.STUDENT, status = AccountStatus.INACTIVE),
            emailVerified = true
        )
        assertEquals(PortalDestination.BLOCKED_INACTIVE, inactiveDest)

        val suspendedDest = RootNavigationPolicy.resolveAuthenticatedPortalOrNull(
            isSignedIn = true,
            account = sampleAccount(UserRole.TEACHER, status = AccountStatus.SUSPENDED),
            emailVerified = true
        )
        assertEquals(PortalDestination.BLOCKED_SUSPENDED, suspendedDest)

        val guestAccountDest = RootNavigationPolicy.resolveAuthenticatedPortalOrNull(
            isSignedIn = true,
            account = sampleAccount(UserRole.GUEST),
            emailVerified = true
        )
        assertEquals(PortalDestination.GUEST_ENROLLMENT_PORTAL, guestAccountDest)
    }

    @Test
    fun test11_signOut_returnsDirectlyToWelcomeWithoutPublicSiteFlash() {
        val harness = RootHarnessState(
            initialNav = RootNavigationState(
                unauthenticatedRoute = UnauthenticatedRoute.PUBLIC_GUEST,
                authReturnRoute = UnauthenticatedRoute.PUBLIC_GUEST,
                viewingPublicSiteWhileSignedIn = true
            ),
            initialSignedIn = true
        )

        // Prepare sign-out BEFORE FirebaseAuth.signOut() flips isSignedIn to false
        val prepared = RootNavigationPolicy.prepareForSignOut(harness.nav)
        assertEquals(UnauthenticatedRoute.WELCOME, prepared.unauthenticatedRoute)
        assertEquals(
            RootScreen.WELCOME,
            RootNavigationPolicy.resolveRootScreen(prepared, isSignedIn = false, maintenanceEnabled = false)
        )

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                RootNavigationHarness(harness)
            }
        }
        advanceAmbient(300L)

        composeTestRule.runOnUiThread {
            harness.nav = RootNavigationPolicy.prepareForSignOut(harness.nav)
            harness.isSignedIn = false
            harness.nav = RootNavigationPolicy.onSignedOut()
        }
        advanceAmbient(1_200L)

        composeTestRule.onNodeWithTag("welcome_screen").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("harness_authenticated_portal").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("header_login_button").assertCountEquals(0)
    }

    @Test
    fun test12_appRestart_respectsSessionStateAndDoesNotPersistGuest() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsStore = LocalPreferencesStore(context)
        val accountsBefore = prefsStore.savedAccounts.first()

        // Guest enters public portal in-memory
        val guestSessionState = RootNavigationPolicy.continueAsGuest(RootNavigationState())
        assertEquals(RootScreen.PUBLIC_SITE, RootNavigationPolicy.resolveRootScreen(guestSessionState, false, false))

        // Guest navigation must NOT persist any saved account
        val accountsAfterGuest = prefsStore.savedAccounts.first()
        assertEquals(accountsBefore, accountsAfterGuest)

        // Cold restart WITHOUT active Firebase session -> fresh RootNavigationState -> WELCOME
        val coldRestartUnauth = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = false,
            maintenanceEnabled = false
        )
        assertEquals(RootScreen.WELCOME, coldRestartUnauth)

        // Cold restart WITH active Firebase session -> fresh RootNavigationState -> AUTHENTICATED_PORTAL
        val coldRestartAuth = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = true,
            maintenanceEnabled = false
        )
        assertEquals(RootScreen.AUTHENTICATED_PORTAL, coldRestartAuth)

        // Maintenance mode still gates unauthenticated startup, while allowing admin login
        val maintenanceUnauth = RootNavigationPolicy.resolveRootScreen(
            state = RootNavigationState(),
            isSignedIn = false,
            maintenanceEnabled = true
        )
        assertEquals(RootScreen.MAINTENANCE, maintenanceUnauth)
        val maintenanceLogin = RootNavigationPolicy.openLogin(RootNavigationState(), fromPublicSite = false)
        assertEquals(RootScreen.AUTH_LOGIN, RootNavigationPolicy.resolveRootScreen(maintenanceLogin, false, true))
    }

    @Test
    fun test13_welcomeScreen_respectsReducedMotionAndScrollsOnCompactHeight() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val previousScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        var guestClicks = 0
        try {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            assertTrue(readSystemPrefersReducedMotion(context))

            composeTestRule.setContent {
                SportsAthleticTheme {
                    Box(modifier = Modifier.size(width = 320.dp, height = 500.dp)) {
                        WelcomeScreen(
                            onSignInClick = {},
                            onCreateAccountClick = {},
                            onContinueAsGuestClick = { guestClicks++ }
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("welcome_screen").assertIsDisplayed()
            composeTestRule.onNodeWithTag("welcome_official_logo").assertIsDisplayed()
            composeTestRule.onNodeWithTag("welcome_guest_button")
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeTestRule.waitForIdle()
            assertEquals(1, guestClicks)

            composeTestRule.onNodeWithTag("welcome_footer")
                .performScrollTo()
                .assertIsDisplayed()
        } finally {
            Settings.Global.putFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                previousScale
            )
        }
    }
}
