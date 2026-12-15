package com.example

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.model.AcademySettings
import com.example.security.ReauthProviderMode
import com.example.security.inspectAppCheckReadiness
import com.example.ui.admin.AdminAppStatusContent
import com.example.ui.admin.ReauthRequiredDialog
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.AppStatusDraft
import com.example.util.ExternalIntentHelper
import com.example.util.ExternalIntentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase2RobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `ReauthRequiredDialog adapts to EMAIL_PASSWORD, GOOGLE, and BOTH providers`() {
        var modeState by mutableStateOf(ReauthProviderMode.EMAIL_PASSWORD)
        var capturedPassword: String? = null
        var googleClicks = 0

        composeTestRule.setContent {
            SportsAthleticTheme {
                ReauthRequiredDialog(
                    title = "Reautenticación requerida",
                    description = "Confirma identidad",
                    actorEmail = "admin@sportsathletic.pe",
                    providerMode = modeState,
                    busy = false,
                    errorText = null,
                    onConfirmPasswordReauth = { capturedPassword = it },
                    onConfirmGoogleReauth = { googleClicks++ },
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // EMAIL_PASSWORD: shows password input & disables button until non-blank
        composeTestRule.onNodeWithTag("reauth_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_password_reauth_button").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("reauth_password_input").performTextInput("ClaveSegura2026!")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_password_reauth_button").assertIsEnabled()
        composeTestRule.onNodeWithTag("confirm_password_reauth_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("ClaveSegura2026!", capturedPassword)

        // GOOGLE: hides password input & exposes Google reauth button
        composeTestRule.runOnUiThread { modeState = ReauthProviderMode.GOOGLE }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_google_reauth_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, googleClicks)

        // BOTH: exposes toggle chips between password and Google
        composeTestRule.runOnUiThread { modeState = ReauthProviderMode.BOTH }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reauth_mode_password").assertIsDisplayed()
        composeTestRule.onNodeWithTag("reauth_mode_google").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_google_reauth_button").assertIsDisplayed()
    }

    @Test
    fun `AdminAppStatusContent preserves dirty draft across remote sync and blocks invalid WhatsApp`() {
        var persistedState by mutableStateOf(
            AcademySettings(
                maintenanceEnabled = false,
                maintenanceMessage = "Operativo",
                whatsappNumber = "934349867"
            )
        )
        var draftState by mutableStateOf(AppStatusDraft.fromServer(persistedState))
        var saveCalls = 0
        var lastValidationError: String? = null

        composeTestRule.setContent {
            SportsAthleticTheme {
                AdminAppStatusContent(
                    persisted = persistedState,
                    draft = draftState,
                    statusLogs = emptyList(),
                    onDraftChange = { transform -> draftState = transform(draftState) },
                    onDiscardDraft = { draftState = AppStatusDraft.fromServer(persistedState) },
                    onSaveSettings = { saveCalls++ },
                    onValidationError = { lastValidationError = it }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Scroll to WhatsApp field and edit with invalid repeated digits
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("whatsapp_number_input"))
        composeTestRule.onNodeWithTag("whatsapp_number_input").performTextReplacement("000000000")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("whatsapp_validation_error"))
        composeTestRule.onNodeWithTag("whatsapp_validation_error").assertIsDisplayed()

        // Emulate live Firestore emission arriving while dirty
        composeTestRule.runOnUiThread {
            val newServer = persistedState.copy(whatsappNumber = "988777666", maintenanceMessage = "Remoto")
            persistedState = newServer
            draftState = draftState.syncFromServer(newServer)
        }
        composeTestRule.waitForIdle()
        // Dirty edit stays intact, not overwritten by remote value
        assertEquals("000000000", draftState.whatsappNumber)

        // Clicking save MUST NOT persist invalid WhatsApp
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("save_app_status_button"))
        composeTestRule.onNodeWithTag("save_app_status_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, saveCalls)
        assertFalse(lastValidationError.isNullOrBlank())

        // Unsaved banner remains visible at top
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("app_status_unsaved_banner"))
        composeTestRule.onNodeWithTag("app_status_unsaved_banner").assertIsDisplayed()

        // Fix number to valid Peruvian phone -> save proceeds cleanly
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("whatsapp_number_input"))
        composeTestRule.onNodeWithTag("whatsapp_number_input").performTextReplacement("934 349 867")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("save_app_status_button"))
        composeTestRule.onNodeWithTag("save_app_status_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, saveCalls)
    }

    @Test
    fun `ExternalIntentHelper handles missing handlers and ActivityNotFoundException safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // No handler registered in PackageManager -> Failed without exception
        var callbackErr: String? = null
        val noHandler = ExternalIntentHelper.openWhatsApp(
            context = context,
            uriString = "https://wa.me/51934349867",
            onError = { callbackErr = it }
        )
        assertTrue(noHandler is ExternalIntentResult.Failed)
        assertFalse(callbackErr.isNullOrBlank())

        // Invalid URI -> Failed immediately
        val badUri = ExternalIntentHelper.openWebUrl(context, "javascript:alert(1)")
        assertTrue(badUri is ExternalIntentResult.Failed)

        // Explicit launcher throws ActivityNotFoundException -> caught & mapped cleanly
        var caughtErr: String? = null
        val thrownRes = ExternalIntentHelper.openWhatsApp(
            context = context,
            uriString = "https://wa.me/51934349867",
            onError = { caughtErr = it },
            launcher = { throw ActivityNotFoundException("No browser installed") }
        )
        assertTrue(thrownRes is ExternalIntentResult.Failed)
        assertFalse(caughtErr.isNullOrBlank())

        // With resolved Activity in ShadowPackageManager + safe launcher -> Launched
        val pm = shadowOf(context.packageManager)
        val probe = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/51934349867"))
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.whatsapp"
                name = "com.whatsapp.Main"
            }
        }
        pm.addResolveInfoForIntent(probe, resolveInfo)
        val matched = context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
        assertTrue(matched != null)

        var launchedIntent: Intent? = null
        val okRes = ExternalIntentHelper.openWhatsApp(
            context = context,
            uriString = "https://wa.me/51934349867",
            launcher = { launchedIntent = it }
        )
        assertTrue(okRes is ExternalIntentResult.Launched)
        assertTrue(launchedIntent?.flags?.and(Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun `inspectAppCheckReadiness detects recaptcha site key resource cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val readiness = inspectAppCheckReadiness(context, isDebug = false)
        assertTrue(readiness.hasRecaptchaSiteKey)
        assertEquals("RECAPTCHA_ENTERPRISE", readiness.modeLabel)
    }
}
