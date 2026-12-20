package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.PublicAppStatusFailureKind
import com.example.data.PublicAppStatusResult
import com.example.model.AcademySettings
import com.example.ui.admin.AdminAppStatusContent
import com.example.ui.auth.WelcomeScreen
import com.example.ui.components.LocalCinematicAmbientEnabled
import com.example.ui.components.MaintenanceScreen
import com.example.ui.publicsite.PublicPortalScreen
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.AppStatusDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class ServiceVerificationRecoveryTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `confirmed maintenance with unconfigured whatsapp displays exact admin unconfigured copy`() {
        val settings = AcademySettings(
            maintenanceEnabled = true,
            maintenanceMessage = "Ventana de mejora programada.",
            whatsappNumber = ""
        )
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    MaintenanceScreen(
                        settings = settings,
                        isSignedInNonAdmin = false,
                        statusUnavailable = false,
                        onAdminLoginClick = {},
                        onSignOutClick = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("APLICACIÓN EN MANTENIMIENTO").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Ventana de mejora programada.").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Las inscripciones dentro de la aplicación se encuentran temporalmente deshabilitadas.").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("El canal oficial de WhatsApp para inscripciones aún no ha sido configurado por administración.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `connection error does not claim admin maintenance or missing whatsapp and supports retry`() {
        var retries = 0
        val info = PublicAppStatusResult.Unavailable(
            failureKind = PublicAppStatusFailureKind.NETWORK_UNAVAILABLE,
            errorCode = "UNAVAILABLE",
            isNetworkError = true,
            isRetrying = true,
            attempt = 2,
            databaseId = "ai-studio-android-sportsat"
        )
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    MaintenanceScreen(
                        settings = null,
                        isSignedInNonAdmin = false,
                        statusUnavailable = true,
                        unavailableInfo = info,
                        onRetryVerification = { retries += 1 },
                        onAdminLoginClick = {},
                        onSignOutClick = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("VERIFICACIÓN DEL SERVICIO").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "No pudimos verificar temporalmente el estado del servicio. Estamos intentando restablecer la conexión. Por seguridad, algunas funciones permanecen pausadas."
        ).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Error temporal de conexión con el servidor. Reintentando automáticamente (intento 2).").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Pausadas temporalmente por seguridad hasta verificar el estado real (no corresponde a una deshabilitación administrativa).").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("No verificable mientras no se restablezca la lectura de la configuración institucional.").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("maintenance_retry_button").performScrollTo().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `permission denied and missing document render distinct diagnostic labels and sign out works`() {
        var signedOut = false
        val infoState = mutableStateOf(
            PublicAppStatusResult.Unavailable(
                failureKind = PublicAppStatusFailureKind.PERMISSION_DENIED,
                errorCode = "PERMISSION_DENIED",
                isPermissionDenied = true,
                databaseId = "named-db"
            )
        )
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    val info by infoState
                    MaintenanceScreen(
                        settings = null,
                        isSignedInNonAdmin = true,
                        statusUnavailable = true,
                        unavailableInfo = info,
                        onRetryVerification = {},
                        onAdminLoginClick = {},
                        onSignOutClick = { signedOut = true }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("No verificable: permiso denegado al consultar appSettings/main.").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("maintenance_signout_button").performScrollTo().performClick()
        assertTrue(signedOut)

        composeTestRule.runOnUiThread {
            infoState.value = PublicAppStatusResult.missingDocument(databaseId = "named-db")
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Configuración institucional aún no inicializada (appSettings/main no existe).").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("El canal oficial de WhatsApp para inscripciones aún no ha sido configurado por administración.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `admin status screen exposes missing document initializer and read error retry`() {
        var initialized = false
        var retried = false
        val errorMsg = mutableStateOf<String?>(null)
        composeTestRule.setContent {
            SportsAthleticTheme {
                val err by errorMsg
                AdminAppStatusContent(
                    persisted = AcademySettings(),
                    draft = AppStatusDraft(),
                    statusLogs = emptyList(),
                    isSuperAdmin = true,
                    settingsErrorMessage = err,
                    settingsDocMissing = err == null,
                    onRetryLoadSettings = { retried = true },
                    onInitializeSafeDefaults = { initialized = true },
                    onDraftChange = {},
                    onDiscardDraft = {},
                    onSaveSettings = {},
                    onValidationError = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_app_status_missing_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("init_app_settings_button").performClick()
        assertTrue(initialized)

        composeTestRule.runOnUiThread {
            errorMsg.value = "PERMISSION_DENIED al leer appSettings/main"
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_app_status_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_app_status_retry_button").performClick()
        assertTrue(retried)
    }

    @Test
    fun `recovery transitions cleanly from temporary error to available status`() {
        var recovered by mutableStateOf(false)
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    if (!recovered) {
                        MaintenanceScreen(
                            settings = null,
                            isSignedInNonAdmin = false,
                            statusUnavailable = true,
                            unavailableInfo = PublicAppStatusResult.Unavailable(
                                failureKind = PublicAppStatusFailureKind.DEADLINE_EXCEEDED,
                                errorCode = "DEADLINE_EXCEEDED",
                                isNetworkError = true
                            ),
                            onRetryVerification = { recovered = true },
                            onAdminLoginClick = {},
                            onSignOutClick = {}
                        )
                    } else {
                        androidx.compose.material3.Text("SERVICIO_RECUPERADO")
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("VERIFICACIÓN DEL SERVICIO").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("maintenance_retry_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SERVICIO_RECUPERADO").assertIsDisplayed()
    }

    @Test
    fun `welcome screen stays interactive with discrete defaults banner when appSettings main is missing`() {
        var loginClicked = false
        var guestClicked = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    WelcomeScreen(
                        animationsEnabled = false,
                        pendingSetupMessage = PublicAppStatusResult.defaultsActive().bannerMessage,
                        onSignInClick = { loginClicked = true },
                        onCreateAccountClick = {},
                        onContinueAsGuestClick = { guestClicked = true }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("welcome_defaults_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("welcome_login_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("welcome_guest_button").performScrollTo().performClick()
        assertTrue(loginClicked)
        assertTrue(guestClicked)
    }

    @Test
    fun `public portal shows discrete banner and hides fake whatsapp button when unconfigured, then updates when configured`() {
        val whatsappState = mutableStateOf("")
        val bannerState = mutableStateOf<String?>("Aviso institucional: Configuración en modo seguro local (inicialización remota pendiente).")
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalCinematicAmbientEnabled provides false) {
                    val wa by whatsappState
                    val banner by bannerState
                    PublicPortalScreen(
                        configuredWhatsAppNumber = wa,
                        pendingSetupMessage = banner,
                        onOpenLogin = {},
                        onOpenPrivatePortal = {},
                        onOpenEnrollmentInPortal = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("public_portal_defaults_banner").assertIsDisplayed()
        // Switch to Contact tab and confirm unconfigured message is shown instead of fake WhatsApp link
        composeTestRule.onNodeWithText("Contacto").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("public_whatsapp_unconfigured_label").performScrollTo().assertIsDisplayed()

        // Simulate real-time update once admin saves official WhatsApp number in appSettings/main
        composeTestRule.runOnUiThread {
            whatsappState.value = "+51 999 888 777"
            bannerState.value = null
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Teléfono / WhatsApp oficial: +51 999 888 777").performScrollTo().assertIsDisplayed()
    }
}
