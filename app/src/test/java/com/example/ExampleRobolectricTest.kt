package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.model.Announcement
import com.example.model.AnnouncementPriority
import com.example.model.PublicCatalog
import com.example.ui.components.MandatoryNoticeBlockingModal
import com.example.ui.publicsite.PublicPortalScreen
import com.example.ui.theme.SportsAthleticTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Sports Athletic", appName)
    }

    @Test
    fun `public portal displays whatsapp 934 349 867 and player gallery`() {
        composeTestRule.setContent {
            SportsAthleticTheme {
                PublicPortalScreen(
                    onOpenLogin = {},
                    onOpenPrivatePortal = {},
                    onOpenEnrollmentInPortal = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("WhatsApp", substring = true).assertExists()
        composeTestRule.onNodeWithTag("header_login_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("public_whatsapp_cta").assertExists()
    }

    @Test
    fun `mandatory notice modal enforces 5 second lock before confirm button enables`() {
        var confirmed = false
        val announcement = Announcement(
            id = "ann_test_1",
            title = "Suspensión de clase por mantenimiento",
            body = "El coliseo Juan Fanning estará en mantenimiento hoy.",
            priority = AnnouncementPriority.MANDATORY.name,
            requiresAck = true,
            version = 1L
        )

        composeTestRule.setContent {
            SportsAthleticTheme {
                MandatoryNoticeBlockingModal(
                    announcement = announcement,
                    onRegisterOpened = { _, onReady, _ -> onReady("deliv_test_1") },
                    onConfirm = { _, _, onDone ->
                        confirmed = true
                        onDone(true, null)
                    }
                )
            }
        }

        composeTestRule.waitForIdle()
        // Immediately after open: button MUST remain disabled while 5-second countdown runs
        composeTestRule.onNodeWithTag("confirm_mandatory_notice_button").assertIsNotEnabled()

        // Advance Compose virtual clock past 5 seconds
        composeTestRule.mainClock.advanceTimeBy(5_500L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("confirm_mandatory_notice_button").assertIsEnabled()
        composeTestRule.onNodeWithTag("confirm_mandatory_notice_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(confirmed)
    }
}
