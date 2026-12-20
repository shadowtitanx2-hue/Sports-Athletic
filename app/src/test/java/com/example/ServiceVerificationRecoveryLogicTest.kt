package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AcademyOperationsRepository
import com.example.data.PublicAppStatusFailureKind
import com.example.data.PublicAppStatusResult
import com.example.data.PublicAppStatusState
import com.example.model.AcademySettings
import com.example.model.UserRole
import com.example.security.inspectAppCheckReadiness
import com.example.util.MaintenancePolicy
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * Pure-logic and configuration tests isolated from createComposeRule() so Robolectric's
 * HardwareRenderer/ActivityScenario lifecycle never interferes with non-UI assertions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ServiceVerificationRecoveryLogicTest {

    @Test
    fun `error classification distinguishes permission denied, not found, network, deadline, config, and missing document`() {
        val perm = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED),
            databaseId = "named-db"
        )
        assertEquals(PublicAppStatusFailureKind.PERMISSION_DENIED, perm.failureKind)
        assertEquals("PERMISSION_DENIED", perm.errorCode)
        assertTrue(perm.isPermissionDenied)
        assertFalse(perm.canAutoRetry)

        val unauth = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("unauth", FirebaseFirestoreException.Code.UNAUTHENTICATED)
        )
        assertEquals(PublicAppStatusFailureKind.UNAUTHENTICATED, unauth.failureKind)
        assertTrue(unauth.isPermissionDenied)
        assertFalse(unauth.canAutoRetry)

        val notFound = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("missing db", FirebaseFirestoreException.Code.NOT_FOUND)
        )
        assertEquals(PublicAppStatusFailureKind.NOT_FOUND, notFound.failureKind)
        assertFalse(notFound.isNetworkError)
        assertFalse(notFound.canAutoRetry)

        val unavailable = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
        )
        assertEquals(PublicAppStatusFailureKind.NETWORK_UNAVAILABLE, unavailable.failureKind)
        assertTrue(unavailable.isNetworkError)
        assertTrue(unavailable.canAutoRetry)

        val deadline = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("timeout", FirebaseFirestoreException.Code.DEADLINE_EXCEEDED)
        )
        assertEquals(PublicAppStatusFailureKind.DEADLINE_EXCEEDED, deadline.failureKind)
        assertTrue(deadline.isNetworkError)
        assertTrue(deadline.canAutoRetry)

        val io = PublicAppStatusResult.fromError(IOException("network reset"))
        assertEquals(PublicAppStatusFailureKind.NETWORK_UNAVAILABLE, io.failureKind)
        assertTrue(io.canAutoRetry)

        val configErr = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("bad config", FirebaseFirestoreException.Code.FAILED_PRECONDITION)
        )
        assertEquals(PublicAppStatusFailureKind.CONFIGURATION_ERROR, configErr.failureKind)
        assertFalse(configErr.canAutoRetry)

        val missing = PublicAppStatusResult.missingDocument(databaseId = "named-db")
        assertEquals(PublicAppStatusFailureKind.DOCUMENT_MISSING, missing.failureKind)
        assertTrue(missing.isDocumentMissing)
        assertFalse(missing.isPermissionDenied)
        assertFalse(missing.isNetworkError)
        assertFalse(missing.canAutoRetry)
    }

    @Test
    fun `available document with maintenance off and admin bypass behave safely`() {
        assertFalse(MaintenancePolicy.shouldShowMaintenance(false, UserRole.STUDENT))
        assertFalse(MaintenancePolicy.shouldShowMaintenance(false, UserRole.GUEST))
        assertTrue(MaintenancePolicy.shouldShowMaintenance(true, UserRole.STUDENT))
        assertTrue(MaintenancePolicy.shouldShowMaintenance(true, UserRole.TEACHER))
        assertFalse(MaintenancePolicy.shouldShowMaintenance(true, UserRole.ADMIN))
        assertFalse(MaintenancePolicy.shouldShowMaintenance(true, UserRole.SUPER_ADMIN))
    }

    @Test
    fun `safe initial appSettings payload disables maintenance, parent portal, izipay, and leaves whatsapp empty`() {
        val payload = AcademyOperationsRepository.buildSafeInitialAppSettingsPayload(
            adminUid = "admin_123",
            actorName = "SUPER_ADMIN"
        )
        assertEquals(false, payload["maintenanceEnabled"])
        assertEquals("", payload["whatsappNumber"])
        assertEquals(false, payload["parentPortalEnabled"])
        assertEquals(false, payload["izipayEnabled"])
        assertEquals(false, payload["pushConfigured"])
        assertEquals(false, payload["emailConfigured"])
        assertEquals("admin_123", payload["updatedByUid"])
        assertEquals("America/Lima", payload["timezone"])
    }

    @Test
    fun `app check readiness separates debug and release modes and requires recaptcha key in release`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val createdApp = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("test-api-key-only")
                    .setProjectId("test-project-only")
                    .build()
            )
        } else {
            null
        }
        try {
            val debugReadiness = inspectAppCheckReadiness(context, isDebug = true)
            assertTrue(debugReadiness.isDebugBuild)
            assertTrue(debugReadiness.hasFirebaseApp)
            assertTrue(debugReadiness.providerConfigured)
            assertEquals("DEBUG_APP_CHECK", debugReadiness.modeLabel)
            assertTrue(debugReadiness.diagnosticMessage.contains("debugImplementation"))

            val releaseReadiness = inspectAppCheckReadiness(context, isDebug = false)
            assertFalse(releaseReadiness.isDebugBuild)
            assertTrue(releaseReadiness.hasFirebaseApp)
            assertTrue(releaseReadiness.hasRecaptchaSiteKey)
            assertTrue(releaseReadiness.providerConfigured)
            assertEquals("RECAPTCHA_ENTERPRISE", releaseReadiness.modeLabel)
            assertTrue(releaseReadiness.diagnosticMessage.contains("RecaptchaAppCheckProviderFactory"))
            assertFalse(releaseReadiness.diagnosticMessage.contains("DebugAppCheckProviderFactory"))
        } finally {
            createdApp?.delete()
        }
    }

    @Test
    fun `configured firestore database id matches canonical named production database`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        assertEquals(
            "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854",
            dbId
        )
        assertFalse(dbId.contains("8a9a"))
        val siteKey = context.getString(R.string.recaptcha_site_key)
        assertTrue(siteKey.isNotBlank())
    }

    @Test
    fun `diagnostic metadata captures project, variant, auth, app check and sanitizes messages without leaks`() {
        val errorWithEmail = FirebaseFirestoreException(
            "Access denied for user testadmin@sportsathletic.pe on resource 12345678-1234-1234-1234-123456789abc",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val result = PublicAppStatusResult.fromError(
            error = errorWithEmail,
            databaseId = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854",
            hasAuthenticatedUser = true,
            attempt = 1,
            isRetrying = false,
            projectId = "gen-lang-client-0793346512",
            buildVariant = "debug",
            isEmailVerified = false,
            appCheckStatus = "TOKEN_EMITTED(len=210)"
        )

        assertEquals("gen-lang-client-0793346512", result.projectId)
        assertEquals("ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854", result.databaseId)
        assertEquals("debug", result.buildVariant)
        assertTrue(result.hasAuthenticatedUser)
        assertFalse(result.isEmailVerified)
        assertEquals("TOKEN_EMITTED(len=210)", result.appCheckStatus)
        assertTrue(result.isPermissionDenied)
        assertFalse(result.technicalMessage.contains("testadmin@sportsathletic.pe"))
        assertTrue(result.technicalMessage.contains("[REDACTED_EMAIL]"))
        assertFalse(result.technicalMessage.contains("123456789abc"))
    }

    @Test
    fun `public app status differentiates available, initializing, defaults active, maintenance, permission denied, and network unavailable`() {
        val existing = AcademySettings(
            maintenanceEnabled = false,
            whatsappNumber = "+51 987 654 321",
            parentPortalEnabled = false,
            izipayEnabled = false,
            pushConfigured = true,
            emailConfigured = true
        )
        val available = PublicAppStatusResult.Available(existing)
        assertEquals(PublicAppStatusState.AVAILABLE, available.state)
        assertTrue(available.isAvailable)
        assertFalse(available.isConfirmedMaintenance)
        assertEquals("+51 987 654 321", available.currentSettings?.whatsappNumber)
        assertEquals(true, available.currentSettings?.pushConfigured)

        val maintenance = PublicAppStatusResult.Available(existing.copy(maintenanceEnabled = true))
        assertEquals(PublicAppStatusState.MAINTENANCE, maintenance.state)
        assertTrue(maintenance.isConfirmedMaintenance)
        assertFalse(maintenance.isAvailable)

        val initializing = PublicAppStatusResult.defaultsActive(isInitializing = true)
        assertEquals(PublicAppStatusState.INITIALIZING, initializing.state)
        assertTrue(initializing.isInitializing)
        assertTrue(initializing.isDefaultsActive)
        assertFalse(initializing.isConfirmedMaintenance)
        assertEquals(false, initializing.settings.maintenanceEnabled)
        assertEquals(false, initializing.settings.parentPortalEnabled)
        assertEquals(false, initializing.settings.izipayEnabled)
        assertEquals("", initializing.settings.whatsappNumber)
        assertEquals(false, initializing.settings.pushConfigured)
        assertEquals(false, initializing.settings.emailConfigured)

        val defaults = PublicAppStatusResult.defaultsActive(isInitializing = false)
        assertEquals(PublicAppStatusState.DEFAULTS_ACTIVE, defaults.state)
        assertFalse(defaults.isInitializing)
        assertTrue(defaults.isDefaultsActive)
        assertFalse(defaults.isAvailable)

        val permDenied = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
        )
        assertEquals(PublicAppStatusState.PERMISSION_DENIED, permDenied.state)
        assertFalse(permDenied.isAvailable)
        assertFalse(permDenied.isDefaultsActive)
        assertEquals(null, permDenied.currentSettings)

        val offline = PublicAppStatusResult.fromError(
            FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
        )
        assertEquals(PublicAppStatusState.NETWORK_UNAVAILABLE, offline.state)
        assertTrue(offline.isNetworkError)
        assertTrue(offline.canAutoRetry)
        assertFalse(offline.isAvailable)
        assertEquals(null, offline.currentSettings)
    }
}
