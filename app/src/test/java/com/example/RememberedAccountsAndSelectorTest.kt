package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPreferencesStore
import com.example.model.AccountStatus
import com.example.model.RankingHistorySnapshot
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.model.VideoAnalysisProposalRecord
import com.example.security.AuthSecurityHelpers
import com.example.security.AuthSignInErrorKind
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.PortalDestination
import com.example.security.RootNavigationPolicy
import com.example.security.RootNavigationState
import com.example.security.RootScreen
import com.example.security.SavedAccountRecord
import com.example.security.SavedAccountsCodec
import com.example.security.UnauthenticatedRoute
import com.example.security.UserCreationQuotaPolicy
import com.example.security.mapFirebaseAuthSignInError
import com.example.ui.auth.AccountSelectorScreen
import com.example.ui.components.ProfileAccountsSection
import com.example.ui.components.SwitchAccountReauthDialog
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.ReportGenerationHistoryItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class RememberedAccountsAndSelectorTest {

    private class ProbeSessionViewModel : ViewModel() {
        var cleared = false
        override fun onCleared() {
            cleared = true
        }
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var store: LocalPreferencesStore

    private val account1 = SavedAccountRecord(
        uid = "uid_1",
        email = "carlos.vega@sal.pe",
        displayName = "Carlos Vega",
        role = UserRole.TEACHER.name,
        providerId = "password",
        lastActiveEpochMs = 1_000L
    )
    private val account2 = SavedAccountRecord(
        uid = "uid_2",
        email = "lucia.diaz@sal.pe",
        displayName = "Lucía Díaz",
        role = UserRole.STUDENT.name,
        providerId = "password",
        lastActiveEpochMs = 2_000L
    )
    private val account3 = SavedAccountRecord(
        uid = "uid_3",
        email = "maria.torres@sal.pe",
        displayName = "María Torres",
        role = UserRole.PARENT.name,
        providerId = "password",
        lastActiveEpochMs = 3_000L
    )
    private val account4 = SavedAccountRecord(
        uid = "uid_4",
        email = "jorge.admin@sal.pe",
        displayName = "Jorge Ramírez",
        role = UserRole.ADMIN.name,
        providerId = "password",
        lastActiveEpochMs = 4_000L
    )

    private fun resolveProjectFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        throw IllegalStateException("File not found for test assertion: $relativePath (cwd=${File(".").absolutePath})")
    }

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        store = LocalPreferencesStore(context)
        store.clearAllSavedAccounts()
        store.clearTemporarySessionData()
        store.setRememberedEmail("", enabled = true)
    }

    // 1. Primera cuenta recordada
    @Test
    fun test01_firstRememberedAccount() {
        val saved = runBlocking {
            val res = store.upsertSavedAccount(account1)
            assertTrue(res.isSuccess)
            store.savedAccounts.first()
        }
        assertEquals(1, saved.size)
        assertEquals("uid_1", saved[0].uid)
        assertEquals("carlos.vega@sal.pe", saved[0].normalizedEmail)

        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = saved,
                    isSignedIn = false,
                    activeUid = null,
                    activeEmail = null,
                    onContinueActive = {},
                    onSelectInactiveAccount = {},
                    onRemoveAccount = {},
                    onAddAccount = {},
                    onGoToWelcome = {},
                    onUseOtherAccount = {},
                    onClearAllAccounts = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("account_selector_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("¿Quién va a iniciar sesión?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_account_count_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("1/$MAX_SAVED_ACCOUNTS", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_account_uid_1").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeTestRule.onNodeWithText("Carlos Vega", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("carlos.vega@sal.pe", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("PROFESOR", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Recordada", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_add_account_button").assertIsEnabled()
        composeTestRule.onNodeWithTag("selector_use_other_account_button").assertIsEnabled()
    }

    // 2. Segunda cuenta recordada (ordenada por último uso descendente)
    @Test
    fun test02_secondRememberedAccount() {
        val saved = runBlocking {
            assertTrue(store.upsertSavedAccount(account1).isSuccess)
            assertTrue(store.upsertSavedAccount(account2).isSuccess)
            store.savedAccounts.first()
        }
        assertEquals(2, saved.size)
        assertEquals(listOf("uid_2", "uid_1"), saved.map { it.uid })

        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = saved,
                    isSignedIn = false,
                    activeUid = null,
                    activeEmail = null,
                    onContinueActive = {},
                    onSelectInactiveAccount = {},
                    onRemoveAccount = {},
                    onAddAccount = {},
                    onGoToWelcome = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("2/$MAX_SAVED_ACCOUNTS", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_account_uid_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_account_uid_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_add_account_button").assertIsEnabled()
        composeTestRule.onNodeWithTag("selector_use_other_account_button").assertIsEnabled()
    }

    // 3. Tercera cuenta recordada (alcanza límite 3/3)
    @Test
    fun test03_thirdRememberedAccount() {
        val saved = runBlocking {
            assertTrue(store.upsertSavedAccount(account1).isSuccess)
            assertTrue(store.upsertSavedAccount(account2).isSuccess)
            assertTrue(store.upsertSavedAccount(account3).isSuccess)
            store.savedAccounts.first()
        }
        assertEquals(3, saved.size)
        assertEquals(listOf("uid_3", "uid_2", "uid_1"), saved.map { it.uid })

        var useOtherClicked = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = saved,
                    isSignedIn = false,
                    activeUid = null,
                    activeEmail = null,
                    onContinueActive = {},
                    onSelectInactiveAccount = {},
                    onRemoveAccount = {},
                    onAddAccount = {},
                    onGoToWelcome = {},
                    onUseOtherAccount = { useOtherClicked = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("3/$MAX_SAVED_ACCOUNTS", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_account_uid_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_account_uid_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_account_uid_3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_limit_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_add_account_button").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("selector_use_other_account_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertTrue(useOtherClicked)
    }

    // 4. Cuarta cuenta bloqueada y deduplicación por UID y correo normalizado
    @Test
    fun test04_fourthAccountBlockedAndDeduplicated() = runBlocking {
        val three = listOf(account3, account2, account1)
        three.forEach { assertTrue(store.upsertSavedAccount(it).isSuccess) }

        assertFalse(SavedAccountsCodec.canAddAccount(three, candidateEmail = account4.email, candidateUid = account4.uid))
        val fourthResult = store.upsertSavedAccount(account4)
        assertTrue(fourthResult.isFailure)
        assertEquals(3, store.savedAccounts.first().size)

        // Deduplicate by normalized email (uppercase/whitespace, different UID) without failing at 3/3
        val dupByEmail = account1.copy(
            uid = "uid_1_recreated",
            email = "  CARLOS.VEGA@SAL.PE ",
            lastActiveEpochMs = 5_000L
        )
        assertTrue(SavedAccountsCodec.canAddAccount(three, candidateEmail = dupByEmail.email))
        val dupEmailRes = SavedAccountsCodec.upsertAccount(three, dupByEmail)
        assertTrue(dupEmailRes.isSuccess)
        assertEquals(3, dupEmailRes.getOrThrow().size)
        assertEquals(1, dupEmailRes.getOrThrow().count { it.normalizedEmail == "carlos.vega@sal.pe" })

        // Decode corrupted JSON containing duplicate email with different UIDs (most recent wins)
        val corruptedJson = """
            [
              {"uid":"old_u","email":"DUPE@sal.pe","displayName":"Antiguo","role":"STUDENT","lastActiveEpochMs":100},
              {"uid":"new_u","email":"dupe@sal.pe","displayName":"Nuevo","role":"TEACHER","lastActiveEpochMs":900}
            ]
        """.trimIndent()
        val decoded = SavedAccountsCodec.decode(corruptedJson)
        assertEquals(1, decoded.size)
        assertEquals("new_u", decoded[0].uid)
        assertEquals("Nuevo", decoded[0].displayName)

        // Ephemeral "Usar otra cuenta" via updateSavedAccountIfPresent at 3/3 never overwrites or adds a 4th slot
        val afterEphemeral = store.updateSavedAccountIfPresent(account4)
        assertEquals(3, afterEphemeral.size)
        assertFalse(afterEphemeral.any { it.uid == account4.uid })
    }

    // 5. Quitar una cuenta recordada (menú contextual, modo administrar y DataStore)
    @Test
    fun test05_removeSingleRememberedAccount() {
        runBlocking {
            store.upsertSavedAccount(account1)
            store.upsertSavedAccount(account2)
            store.setRememberedEmail("carlos.vega@sal.pe", enabled = true)
            val remaining = store.removeSavedAccount("uid_1")
            assertEquals(listOf("uid_2"), remaining.map { it.uid })
            assertEquals("", store.rememberedEmail.first())
            assertTrue(SavedAccountsCodec.canAddAccount(remaining, candidateEmail = account4.email, candidateUid = account4.uid))
        }

        val removed = mutableListOf<String>()
        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = listOf(account2, account1),
                    isSignedIn = false,
                    activeUid = null,
                    activeEmail = null,
                    onContinueActive = {},
                    onSelectInactiveAccount = {},
                    onRemoveAccount = { removed += it.uid },
                    onAddAccount = {},
                    onGoToWelcome = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        // Overflow menu removal
        composeTestRule.onNodeWithTag("selector_menu_uid_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selector_menu_remove_uid_1").performClick()
        assertEquals(listOf("uid_1"), removed)

        // Manage mode direct delete icon removal
        composeTestRule.onNodeWithTag("selector_manage_accounts_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selector_remove_uid_2").assertIsDisplayed().performClick()
        assertEquals(listOf("uid_1", "uid_2"), removed)

        // Removing last account routes back to WELCOME when signed out
        assertEquals(
            RootScreen.WELCOME,
            RootNavigationPolicy.resolveRootScreen(
                state = RootNavigationPolicy.openAccountSelector(RootNavigationState()),
                isSignedIn = false,
                maintenanceEnabled = false,
                savedAccountsCount = 0
            )
        )
    }

    // 6. Limpiar todas las cuentas recordadas con confirmación obligatoria
    @Test
    fun test06_clearAllRememberedAccountsRequiresConfirmation() {
        runBlocking {
            store.upsertSavedAccount(account1)
            store.upsertSavedAccount(account2)
            store.upsertSavedAccount(account3)
            store.setRememberedEmail(account3.email, enabled = true)
        }

        var clearAllConfirmedCount = 0
        var displayedAccounts by mutableStateOf(listOf(account3, account2, account1))
        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = displayedAccounts,
                    isSignedIn = false,
                    activeUid = null,
                    activeEmail = null,
                    onContinueActive = {},
                    onSelectInactiveAccount = {},
                    onRemoveAccount = {},
                    onAddAccount = {},
                    onGoToWelcome = {},
                    onClearAllAccounts = {
                        clearAllConfirmedCount++
                        displayedAccounts = emptyList()
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Cancel keeps all accounts intact
        composeTestRule.onNodeWithTag("selector_clear_all_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("cancel_clear_all_accounts_button").assertIsDisplayed().performClick()
        assertEquals(0, clearAllConfirmedCount)

        // Confirm invokes callback and empty fallback renders cleanly
        composeTestRule.onNodeWithTag("selector_clear_all_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_clear_all_accounts_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, clearAllConfirmedCount)
        composeTestRule.onNodeWithTag("selector_empty_state").assertIsDisplayed()

        runBlocking {
            store.clearAllSavedAccounts()
            assertTrue(store.savedAccounts.first().isEmpty())
            assertEquals("", store.rememberedEmail.first())
        }
    }

    // 7. Cerrar sesión lleva al selector, preserva cuentas recordadas y limpia datos temporales
    @Test
    fun test07_signOutNavigatesToSelectorAndPreservesRememberedAccounts() = runBlocking {
        val prepared = RootNavigationPolicy.prepareForSignOut(
            RootNavigationState(accountSelectorDismissedThisLaunch = true, viewingPublicSiteWhileSignedIn = true)
        )
        assertFalse(prepared.accountSelectorDismissedThisLaunch)
        assertEquals(
            RootScreen.ACCOUNT_SELECTOR,
            RootNavigationPolicy.resolveRootScreen(prepared, isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 1)
        )

        val signedOut = RootNavigationPolicy.onSignedOut()
        for (count in 1..3) {
            assertEquals(
                RootScreen.ACCOUNT_SELECTOR,
                RootNavigationPolicy.resolveRootScreen(signedOut, isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = count)
            )
        }
        assertEquals(
            RootScreen.WELCOME,
            RootNavigationPolicy.resolveRootScreen(signedOut, isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 0)
        )

        // Populate remembered account + device flag + user-scoped caches
        store.upsertSavedAccount(account1)
        store.markCinematicIntroSeen()
        store.setPendingInviteCode(account1.email, "INV-998877")
        store.toggleSportsTvFavorite("video_1")
        store.recordSportsTvView("video_1")
        store.toggleMutedNotificationCategory("URGENT")
        store.appendReportHistory(
            ReportGenerationHistoryItem("r1", "ATTENDANCE", "Asistencia", "PDF", "Sub-14", 12, "2026-01-01T10:00:00Z")
        )
        store.appendVideoAnalysisProposal(
            VideoAnalysisProposalRecord(
                id = "v1", videoDraftId = "d1", groupId = "g1", disciplineId = "disc1", sessionId = "s1",
                seasonLabel = "2026", exerciseType = "Tiro", focusArea = "Postura",
                sourceOrigin = "coach", statusLabel = "DRAFT", createdAtIso = "2026-01-01T10:00:00Z"
            )
        )
        store.saveRankingSnapshots(
            listOf(RankingHistorySnapshot("2026-Q1", "stu_1", "Mateo", 1, 95.0, "2026-01-01T10:00:00Z"))
        )

        store.clearTemporarySessionData()

        // Preserved
        assertEquals(1, store.savedAccounts.first().size)
        assertTrue(store.hasSeenCinematicIntro.first())
        // Cleared
        assertEquals("", store.pendingInviteCode.first())
        assertNull(store.getPendingInviteCodeForEmail(account1.email))
        assertTrue(store.sportsTvFavoriteIds.first().isEmpty())
        assertTrue(store.sportsTvHistoryIds.first().isEmpty())
        assertTrue(store.mutedNotificationCategories.first().isEmpty())
        assertTrue(store.reportHistory.first().isEmpty())
        assertTrue(store.videoAnalysisProposals.first().isEmpty())
        assertTrue(store.rankingSnapshots.first().isEmpty())
    }

    // 8. Seleccionar cuenta recordada abre reautenticación y exige contraseña
    @Test
    fun test08_selectAccountOpensReauthAndRequiresPassword() {
        var selectedFromCard: SavedAccountRecord? = null
        var submittedPassword: String? = null
        var showDialog by mutableStateOf(false)

        composeTestRule.setContent {
            SportsAthleticTheme {
                if (!showDialog) {
                    AccountSelectorScreen(
                        savedAccounts = listOf(account1),
                        isSignedIn = false,
                        activeUid = null,
                        activeEmail = null,
                        onContinueActive = {},
                        onSelectInactiveAccount = { selectedFromCard = it },
                        onRemoveAccount = {},
                        onAddAccount = {},
                        onGoToWelcome = {}
                    )
                } else {
                    SwitchAccountReauthDialog(
                        targetAccount = account1,
                        busy = false,
                        errorText = null,
                        isSignedIn = false,
                        onDismiss = {},
                        onConfirmPasswordSwitch = { pass, _ -> submittedPassword = pass }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selector_account_uid_1").performClick()
        assertEquals("uid_1", selectedFromCard?.uid)

        // Also test overflow menu "Seleccionar cuenta"
        selectedFromCard = null
        composeTestRule.onNodeWithTag("selector_menu_uid_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selector_menu_select_uid_1").performClick()
        assertEquals("uid_1", selectedFromCard?.uid)

        showDialog = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Iniciar sesión").assertIsDisplayed()
        composeTestRule.onNodeWithText("Carlos Vega").assertIsDisplayed()
        composeTestRule.onNodeWithText("carlos.vega@sal.pe").assertIsDisplayed()
        composeTestRule.onNodeWithText("Continuar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_switch_account_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("switch_account_password_input").performTextInput("12345")
        composeTestRule.onNodeWithTag("confirm_switch_account_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("switch_account_password_input").performTextInput("678 ")
        composeTestRule.onNodeWithTag("confirm_switch_account_button").assertIsEnabled().performClick()
        assertEquals("12345678", submittedPassword)
    }

    // 9. Contraseña incorrecta se mapea de forma segura y muestra error sin botón de eliminar cuenta
    @Test
    fun test09_wrongPasswordMapsSafelyAndShowsError() {
        val wrongPass = mapFirebaseAuthSignInError("ERROR_WRONG_PASSWORD", "The password is invalid")
        assertEquals(AuthSignInErrorKind.INVALID_CREDENTIALS, wrongPass.kind)

        val invalidCred = mapFirebaseAuthSignInError("ERROR_INVALID_CREDENTIAL", "INVALID_LOGIN_CREDENTIALS")
        assertEquals(AuthSignInErrorKind.INVALID_CREDENTIALS, invalidCred.kind)

        val tooMany = mapFirebaseAuthSignInError("ERROR_TOO_MANY_REQUESTS", null)
        assertEquals(AuthSignInErrorKind.TOO_MANY_REQUESTS, tooMany.kind)

        val network = mapFirebaseAuthSignInError("ERROR_NETWORK_REQUEST_FAILED", "network timeout")
        assertEquals(AuthSignInErrorKind.NETWORK_OR_UNKNOWN, network.kind)

        composeTestRule.setContent {
            SportsAthleticTheme {
                SwitchAccountReauthDialog(
                    targetAccount = account1,
                    busy = false,
                    errorText = wrongPass.message,
                    isSignedIn = false,
                    suggestRemoveFromDevice = false,
                    onDismiss = {},
                    onConfirmPasswordSwitch = { _, _ -> },
                    onRemoveFromDevice = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("switch_account_error_banner").assertIsDisplayed()
        composeTestRule.onAllNodesWithTag("switch_account_remove_device_button").assertCountEquals(0)
    }

    // 10. Cuenta suspendida queda bloqueada aunque se recuerde como ADMIN
    @Test
    fun test10_suspendedAccountBlockedEvenWhenRememberedAsAdmin() {
        val suspendedAdmin = UserAccount(
            userId = account4.uid,
            email = account4.email,
            nombres = "Jorge",
            apellidos = "Ramírez",
            role = UserRole.ADMIN.name,
            status = AccountStatus.SUSPENDED.name
        )
        assertEquals(
            PortalDestination.BLOCKED_SUSPENDED,
            AuthSecurityHelpers.resolveAuthorizedDestination(suspendedAdmin)
        )
        val disabled = mapFirebaseAuthSignInError("ERROR_USER_DISABLED", "The user account has been disabled")
        assertEquals(AuthSignInErrorKind.USER_DISABLED, disabled.kind)

        composeTestRule.setContent {
            SportsAthleticTheme {
                SwitchAccountReauthDialog(
                    targetAccount = account4,
                    busy = false,
                    errorText = disabled.message,
                    isSignedIn = false,
                    suggestRemoveFromDevice = true,
                    onDismiss = {},
                    onConfirmPasswordSwitch = { _, _ -> },
                    onRemoveFromDevice = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("switch_account_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("switch_account_remove_device_button").assertIsDisplayed()
    }

    // 11. Cuenta eliminada o inactiva no recupera acceso y permite retirarla del dispositivo
    @Test
    fun test11_deletedOrInactiveAccountCannotRegainAccess() {
        val notFound = mapFirebaseAuthSignInError("ERROR_USER_NOT_FOUND", "USER_NOT_FOUND")
        assertEquals(AuthSignInErrorKind.USER_NOT_FOUND, notFound.kind)

        val inactive = UserAccount(
            userId = account2.uid,
            email = account2.email,
            role = UserRole.STUDENT.name,
            status = AccountStatus.INACTIVE.name
        )
        assertEquals(
            PortalDestination.BLOCKED_INACTIVE,
            AuthSecurityHelpers.resolveAuthorizedDestination(inactive)
        )

        var removedLocally = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                SwitchAccountReauthDialog(
                    targetAccount = account2,
                    busy = false,
                    errorText = notFound.message,
                    isSignedIn = false,
                    suggestRemoveFromDevice = true,
                    onDismiss = {},
                    onConfirmPasswordSwitch = { _, _ -> },
                    onRemoveFromDevice = { removedLocally = true }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("switch_account_remove_device_button").assertIsDisplayed().performClick()
        assertTrue(removedLocally)

        runBlocking {
            store.upsertSavedAccount(account2)
            assertTrue(store.removeSavedAccount(account2.uid).isEmpty())
        }
    }

    // 12. Cambio de rol en Firebase prevalece sobre el rol referencial guardado localmente
    @Test
    fun test12_roleChangeUpdatesDestinationAndSavedMetadata() = runBlocking {
        // Local record says STUDENT; authoritative Firestore UserAccount says TEACHER
        store.upsertSavedAccount(account2)
        val promoted = UserAccount(
            userId = account2.uid,
            email = account2.email,
            nombres = "Lucía",
            apellidos = "Díaz",
            role = UserRole.TEACHER.name,
            status = AccountStatus.ACTIVE.name
        )
        assertEquals(
            PortalDestination.TEACHER_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(promoted)
        )

        val updated = store.updateSavedAccountIfPresent(
            account2.copy(role = promoted.role, lastActiveEpochMs = 9_000L)
        )
        assertEquals(1, updated.size)
        assertEquals(UserRole.TEACHER.name, updated[0].role)
    }

    // 13. Cambio de nombre o correo actualiza el mismo UID sin duplicar ni superar 3/3
    @Test
    fun test13_nameAndEmailChangeUpdatesInPlaceByUid() = runBlocking {
        val three = listOf(account3, account2, account1)
        three.forEach { assertTrue(store.upsertSavedAccount(it).isSuccess) }

        assertTrue(
            SavedAccountsCodec.canAddAccount(
                existing = three,
                candidateEmail = "carlos.nuevo@sal.pe",
                candidateUid = "uid_1"
            )
        )

        val renamed = account1.copy(
            displayName = "Carlos Vega Mendoza",
            email = "CARLOS.NUEVO@SAL.PE",
            lastActiveEpochMs = 9_500L
        )
        val res = store.upsertSavedAccount(renamed)
        assertTrue(res.isSuccess)
        val list = res.getOrThrow()
        assertEquals(3, list.size)
        val match = list.firstOrNull { it.uid == "uid_1" }
        assertNotNull(match)
        assertEquals("Carlos Vega Mendoza", match?.displayName)
        assertEquals("carlos.nuevo@sal.pe", match?.normalizedEmail)
        assertFalse(list.any { it.normalizedEmail == "carlos.vega@sal.pe" })
    }

    // 14. Persistencia tras reinicio de la app sin almacenar contraseñas, tokens ni secretos
    @Test
    fun test14_appRestartPersistsRememberedAccountsWithoutSecrets() = runBlocking {
        listOf(account1, account2, account3).forEach {
            assertTrue(store.upsertSavedAccount(it).isSuccess)
        }

        // Simulate reading from a fresh LocalPreferencesStore instance after restart
        val reloadedStore = LocalPreferencesStore(context)
        val reloaded = reloadedStore.savedAccounts.first()
        assertEquals(3, reloaded.size)
        assertEquals(setOf("uid_1", "uid_2", "uid_3"), reloaded.map { it.uid }.toSet())

        val rawJson = reloadedStore.rawSavedAccountsJson.first()
        assertTrue(rawJson.isNotBlank())
        val allowedKeys = setOf("uid", "email", "displayName", "role", "providerId", "lastActiveEpochMs", "photoUrl")
        val forbiddenFragments = listOf("password", "passwd", "pwd", "token", "secret", "hash", "refresh", "credential", "accesscode")
        val array = JSONArray(rawJson)
        assertEquals(3, array.length())
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                assertTrue("Unexpected persisted key: $k", k in allowedKeys)
                val lower = k.lowercase()
                assertFalse("Forbidden persisted key: $k", forbiddenFragments.any { it in lower })
            }
        }

        val fieldNames = SavedAccountRecord::class.java.declaredFields.map { it.name.lowercase() }
        for (field in fieldNames) {
            if (field.startsWith("$") || field == "companion") continue
            assertFalse("Forbidden field on SavedAccountRecord: $field", forbiddenFragments.any { it in field })
        }

        // Cold-start signed-out resolves to ACCOUNT_SELECTOR
        assertEquals(
            RootScreen.ACCOUNT_SELECTOR,
            RootNavigationPolicy.resolveRootScreen(
                state = RootNavigationState(),
                isSignedIn = false,
                maintenanceEnabled = false,
                savedAccountsCount = reloaded.size
            )
        )
    }

    // 15. Cambio entre todos los roles (SUPER_ADMIN, ADMIN, TEACHER, STUDENT, PARENT, GUEST) y retorno al selector
    @Test
    fun test15_switchingBetweenAllRolesRoutesCorrectly() {
        fun accountFor(role: UserRole) = UserAccount(
            userId = "u_${role.name}",
            email = "${role.name.lowercase()}@sal.pe",
            role = role.name,
            status = AccountStatus.ACTIVE.name
        )

        assertEquals(PortalDestination.SUPER_ADMIN_DASHBOARD, AuthSecurityHelpers.resolveAuthorizedDestination(accountFor(UserRole.SUPER_ADMIN)))
        assertEquals(PortalDestination.ADMIN_DASHBOARD, AuthSecurityHelpers.resolveAuthorizedDestination(accountFor(UserRole.ADMIN)))
        assertEquals(PortalDestination.TEACHER_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(accountFor(UserRole.TEACHER)))
        assertEquals(PortalDestination.STUDENT_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(accountFor(UserRole.STUDENT)))
        assertEquals(PortalDestination.PARENT_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(accountFor(UserRole.PARENT), parentPortalEnabled = true))
        assertEquals(PortalDestination.PARENT_PORTAL_DISABLED, AuthSecurityHelpers.resolveAuthorizedDestination(accountFor(UserRole.PARENT), parentPortalEnabled = false))
        assertEquals(PortalDestination.GUEST_ENROLLMENT_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(accountFor(UserRole.GUEST)))

        // Opening add-account or use-other-account from selector returns back to selector
        val fromAdd = RootNavigationPolicy.openAddAccountFromSelector(RootNavigationState())
        assertEquals(UnauthenticatedRoute.ACCOUNT_SELECTOR, fromAdd.authReturnRoute)
        assertTrue(RootNavigationPolicy.shouldReturnBackToAccountSelector(fromAdd, savedAccountsCount = 1))
        val backFromAdd = RootNavigationPolicy.navigateBackFromAuth(fromAdd, isSignedIn = false)
        assertEquals(
            RootScreen.ACCOUNT_SELECTOR,
            RootNavigationPolicy.resolveRootScreen(backFromAdd, isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 1)
        )

        val fromUseOther = RootNavigationPolicy.openUseOtherAccountFromSelector(RootNavigationState())
        assertTrue(fromUseOther.isUsingOtherAccountMode)
        assertFalse(fromUseOther.isAddingAccountMode)
        val backFromUseOther = RootNavigationPolicy.navigateBackFromAuth(fromUseOther, isSignedIn = false)
        assertEquals(
            RootScreen.ACCOUNT_SELECTOR,
            RootNavigationPolicy.resolveRootScreen(backFromUseOther, isSignedIn = false, maintenanceEnabled = false, savedAccountsCount = 2)
        )

        // Render 3 distinct roles including SUPER_ADMIN & PARENT badges cleanly
        val mixed = listOf(
            SavedAccountRecord("sa", "sa@sal.pe", "Director General", UserRole.SUPER_ADMIN.name, lastActiveEpochMs = 3),
            SavedAccountRecord("pa", "pa@sal.pe", "Apoderado Uno", UserRole.PARENT.name, lastActiveEpochMs = 2),
            SavedAccountRecord("st", "st@sal.pe", "Alumno Uno", UserRole.STUDENT.name, lastActiveEpochMs = 1)
        )
        composeTestRule.setContent {
            SportsAthleticTheme {
                AccountSelectorScreen(
                    savedAccounts = mixed,
                    isSignedIn = false,
                    activeUid = null,
                    activeEmail = null,
                    onContinueActive = {},
                    onSelectInactiveAccount = {},
                    onRemoveAccount = {},
                    onAddAccount = {},
                    onGoToWelcome = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SUPER_ADMIN", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("APODERADO", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("ALUMNO", useUnmergedTree = true).assertIsDisplayed()
    }

    // 16. Protección de datos privados entre sesiones, cuotas RBAC intactas y viewport compacto
    @Test
    fun test16_privateDataProtectionAndQuotaUntouched() {
        // Disposable per-session ViewModelStore clears session ViewModel on scope change
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }
        val vm = ViewModelProvider(
            owner,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = ProbeSessionViewModel() as T
            }
        )[ProbeSessionViewModel::class.java]
        assertFalse(vm.cleared)
        owner.viewModelStore.clear()
        assertTrue(vm.cleared)

        // UserCreationQuotaPolicy remains untouched
        assertEquals(UserCreationQuotaPolicy.UNLIMITED_MAX, UserCreationQuotaPolicy.maxUsersFor(UserRole.SUPER_ADMIN))
        assertEquals(UserCreationQuotaPolicy.UNLIMITED_MAX, UserCreationQuotaPolicy.maxUsersFor(UserRole.ADMIN))
        assertEquals(3, UserCreationQuotaPolicy.maxUsersFor(UserRole.TEACHER))
        assertEquals(3, UserCreationQuotaPolicy.maxUsersFor(UserRole.STUDENT))
        assertEquals(3, UserCreationQuotaPolicy.maxUsersFor(UserRole.PARENT))
        assertEquals(0, UserCreationQuotaPolicy.maxUsersFor(UserRole.GUEST))

        // MainActivity enforces disposable ViewModelStore, DataStore session cleanup, and FLAG_SECURE
        val mainSrc = resolveProjectFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(mainSrc.contains("ViewModelStoreOwner"))
        assertTrue(mainSrc.contains(".clear()"))
        assertTrue(mainSrc.contains("clearTemporarySessionData"))
        assertTrue(mainSrc.contains("FLAG_SECURE"))

        // ParentPortalScreen exposes ProfileAccountsSection consistently
        val parentSrc = resolveProjectFile("app/src/main/java/com/example/ui/parent/ParentPortalScreen.kt").readText()
        assertTrue(parentSrc.contains("ProfileAccountsSection("))

        // ProfileAccountsSection does not fabricate an unremembered active ephemeral account into the saved list
        val ephemeralActive = UserAccount(
            userId = "uid_4",
            email = "jorge.admin@sal.pe",
            nombres = "Jorge",
            apellidos = "Ramírez",
            role = UserRole.ADMIN.name
        )
        var stage by mutableIntStateOf(0)
        composeTestRule.setContent {
            SportsAthleticTheme {
                if (stage == 0) {
                    ProfileAccountsSection(
                        activeUser = ephemeralActive,
                        savedAccounts = listOf(account1, account2),
                        onAddAccount = {},
                        onSwitchAccount = {},
                        onRemoveAccount = {},
                        onSignOut = {},
                        onClearAllAccounts = {},
                        onUseOtherAccount = {}
                    )
                } else {
                    Box(modifier = Modifier.size(320.dp, 520.dp)) {
                        AccountSelectorScreen(
                            savedAccounts = listOf(account1, account2, account3),
                            isSignedIn = false,
                            activeUid = null,
                            activeEmail = null,
                            onContinueActive = {},
                            onSelectInactiveAccount = {},
                            onRemoveAccount = {},
                            onAddAccount = {},
                            onGoToWelcome = {},
                            onUseOtherAccount = {},
                            onClearAllAccounts = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("saved_account_row_jorge.admin@sal.pe").assertCountEquals(0)
        composeTestRule.onNodeWithText("2/3", useUnmergedTree = true).assertIsDisplayed()

        // Compact viewport (320x520dp) scrolls to reach primary & secondary actions
        stage = 1
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("selector_add_account_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("selector_use_other_account_button").performScrollTo().assertIsDisplayed()
    }
}
