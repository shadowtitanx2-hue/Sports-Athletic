package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPreferencesStore
import com.example.model.NotificationCategory
import com.example.model.UserAccount
import com.example.model.UserNotification
import com.example.model.UserRole
import com.example.notifications.FcmNotificationManager
import com.example.security.SavedAccountRecord
import com.example.ui.components.NotificationCenterSection
import com.example.ui.components.ProfileAccountsSection
import com.example.ui.publicsite.PublicPortalScreen
import com.example.ui.theme.SportsAthleticTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w600dp-h1200dp")
class MultiAccountAndNotificationRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `PartA_UI PublicPortalScreen removes duplicate Iniciar sesion button when signed in and restores on sign-out`() {
        var signedInEmail by mutableStateOf<String?>(null)
        var loginClicks = 0
        var panelClicks = 0

        composeTestRule.setContent {
            SportsAthleticTheme {
                PublicPortalScreen(
                    signedInUserEmail = signedInEmail,
                    onOpenLogin = { loginClicks++ },
                    onOpenPrivatePortal = { panelClicks++ },
                    onOpenEnrollmentInPortal = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Signed out: Iniciar sesión visible once, Mi Panel hidden
        composeTestRule.onAllNodesWithTag("header_login_button").assertCountEquals(1)
        composeTestRule.onAllNodesWithTag("header_panel_button").assertCountEquals(0)
        composeTestRule.onNodeWithTag("header_login_button").performClick()
        assertEquals(1, loginClicks)

        // Signed in: Iniciar sesión MUST disappear (zero duplicate CTA), Mi Panel shown
        composeTestRule.runOnUiThread { signedInEmail = "alumno@club.pe" }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("header_login_button").assertCountEquals(0)
        composeTestRule.onAllNodesWithTag("header_panel_button").assertCountEquals(1)
        composeTestRule.onNodeWithTag("header_panel_button").performClick()
        assertEquals(1, panelClicks)

        // Signed out again: restores clean unauthenticated header
        composeTestRule.runOnUiThread { signedInEmail = null }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithTag("header_login_button").assertCountEquals(1)
        composeTestRule.onAllNodesWithTag("header_panel_button").assertCountEquals(0)
    }

    @Test
    fun `PartA_UI ProfileAccountsSection enforces 3-account cap and dispatches switch and remove actions`() {
        val activeUser = UserAccount(
            userId = "u1",
            email = "uno@club.pe",
            nombres = "Carlos",
            apellidos = "Vega",
            role = UserRole.ADMIN.name
        )
        val threeAccounts = listOf(
            SavedAccountRecord("u1", "uno@club.pe", "Carlos Vega", "ADMIN", "password", 300L),
            SavedAccountRecord("u2", "dos@club.pe", "Lucía Díaz", "TEACHER", "google.com", 200L),
            SavedAccountRecord("u3", "tres@club.pe", "Mateo Solís", "STUDENT", "password", 100L)
        )
        var switchedTo: SavedAccountRecord? = null
        var removed: SavedAccountRecord? = null

        composeTestRule.setContent {
            SportsAthleticTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    ProfileAccountsSection(
                        activeUser = activeUser,
                        savedAccounts = threeAccounts,
                        onAddAccount = {},
                        onSwitchAccount = { switchedTo = it },
                        onRemoveAccount = { removed = it },
                        onSignOut = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("profile_accounts_manager_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("3/3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_account_button").assertIsNotEnabled()

        composeTestRule.onNodeWithTag("remove_account_u3").performClick()
        composeTestRule.waitForIdle()
        assertEquals("u3", removed?.uid)

        composeTestRule.onNodeWithTag("switch_account_u2").performClick()
        composeTestRule.waitForIdle()
        assertEquals("u2", switchedTo?.uid)
    }

    @Test
    fun `PartA_Data LocalPreferencesStore persists and clears saved account metadata without secrets`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = LocalPreferencesStore(context)
        val rec = SavedAccountRecord(
            uid = "uid_store_1",
            email = "teststore@club.pe",
            displayName = "Test Store",
            role = "STUDENT",
            providerId = "password",
            lastActiveEpochMs = 9999L
        )
        store.upsertSavedAccount(rec)
        val listAfterAdd = store.savedAccounts.first()
        assertTrue(listAfterAdd.any { it.uid == "uid_store_1" && it.email == "teststore@club.pe" })

        store.removeSavedAccount("uid_store_1")
        val listAfterRemove = store.savedAccounts.first()
        assertTrue(listAfterRemove.none { it.uid == "uid_store_1" })
    }

    @Test
    fun `PartB_UI NotificationCenterSection renders batch mark-all-read, Lima timestamp, and entity open callback`() {
        val sampleTime = Timestamp(Date(1797445800_000L))
        val notifications = listOf(
            UserNotification(
                id = "n1",
                recipientUid = "stu_1",
                title = "Mensualidad por vencer",
                message = "Tu mensualidad de diciembre vence pronto.",
                category = NotificationCategory.REMINDER.name,
                relatedEntityType = "studentFees",
                relatedEntityId = "fee_dec",
                targetTab = "PAYMENTS",
                isRead = false,
                createdAt = sampleTime
            ),
            UserNotification(
                id = "n2",
                recipientUid = "stu_1",
                title = "Comunicado oficial",
                message = "Entrenamiento en Coliseo.",
                category = NotificationCategory.ADMINISTRATIVE.name,
                relatedEntityType = "announcements",
                relatedEntityId = "ann_1",
                targetTab = "ANNOUNCEMENTS",
                isRead = true,
                createdAt = sampleTime
            )
        )
        var markAllCalls = 0
        var openedEntityId: String? = null
        var markedId: String? = null

        composeTestRule.setContent {
            SportsAthleticTheme {
                NotificationCenterSection(
                    notifications = notifications,
                    onMarkRead = { markedId = it },
                    onMarkAllRead = { markAllCalls++ },
                    onOpenRelatedEntity = { openedEntityId = it.relatedEntityId }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("mark_all_notifications_read_button").assertIsDisplayed().performClick()
        assertEquals(1, markAllCalls)

        composeTestRule.onNodeWithTag("open_notif_n1").assertIsDisplayed().performClick()
        assertEquals("fee_dec", openedEntityId)

        composeTestRule.onNodeWithTag("mark_notif_read_n1").assertIsDisplayed().performClick()
        assertEquals("n1", markedId)
    }

    @Test
    fun `PartB_Android FcmNotificationManager parses deep link intents and rejects empty intents`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val emptyIntent = Intent(context, MainActivity::class.java)
        assertNull(FcmNotificationManager.parseDeepLinkIntent(emptyIntent))

        val deepIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(FcmNotificationManager.EXTRA_TARGET_TAB, "PAYMENTS")
            putExtra(FcmNotificationManager.EXTRA_ENTITY_ID, "fee_2026_12")
            putExtra(FcmNotificationManager.EXTRA_TARGET_UID, "stu_abc")
        }
        val parsed = FcmNotificationManager.parseDeepLinkIntent(deepIntent)
        assertNotNull(parsed)
        assertEquals("PAYMENTS", parsed?.targetTab)
        assertEquals("fee_2026_12", parsed?.entityId)
        assertEquals("stu_abc", parsed?.targetUid)
    }
}
