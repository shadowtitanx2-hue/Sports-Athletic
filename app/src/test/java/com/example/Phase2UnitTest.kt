package com.example

import com.example.model.AcademySettings
import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.model.WebsiteContent
import com.example.security.AuthSecurityHelpers
import com.example.security.CloudFunctionsConfig
import com.example.security.CloudFunctionsErrorMapper
import com.example.security.CloudFunctionsNotDeployedException
import com.example.security.FirebaseCloudFunctionsGateway
import com.example.security.PortalDestination
import com.example.security.ReauthProviderMode
import com.example.util.AppStatusDraft
import com.example.util.MaintenancePolicy
import com.example.util.WebsiteCmsDraft
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2UnitTest {

    @Test
    fun `resolveReauthProviderMode detects password, google, both, and defaults safely`() {
        assertEquals(
            ReauthProviderMode.EMAIL_PASSWORD,
            AuthSecurityHelpers.resolveReauthProviderMode(listOf("password"))
        )
        assertEquals(
            ReauthProviderMode.GOOGLE,
            AuthSecurityHelpers.resolveReauthProviderMode(listOf("google.com"))
        )
        assertEquals(
            ReauthProviderMode.BOTH,
            AuthSecurityHelpers.resolveReauthProviderMode(listOf("firebase", "password", "google.com"))
        )
        assertEquals(
            ReauthProviderMode.EMAIL_PASSWORD,
            AuthSecurityHelpers.resolveReauthProviderMode(emptyList())
        )
    }

    @Test
    fun `strict WhatsApp validation rejects malformed or dummy inputs and normalizes valid phones`() {
        val validPeru = MaintenancePolicy.validateWhatsAppInput("934 349 867")
        assertTrue(validPeru.isValid)
        assertEquals("51934349867", validPeru.normalizedDigits)
        assertNull(validPeru.errorMessage)

        val validIntl = MaintenancePolicy.validateWhatsAppInput("+1 (555) 234-5678")
        assertTrue(validIntl.isValid)
        assertEquals("15552345678", validIntl.normalizedDigits)

        val empty = MaintenancePolicy.validateWhatsAppInput("   ")
        assertTrue(empty.isEmpty)
        assertFalse(empty.isValid)
        assertEquals("", empty.normalizedDigits)

        val rejectedSamples = listOf(
            "abc934349867",
            "000000000",
            "999999999",
            "12345678",
            "0934349867",
            "+51 1234567",
            "934349",
            "+51+934349867",
            "812345678",
            "93434986"
        )
        rejectedSamples.forEach { sample ->
            val res = MaintenancePolicy.validateWhatsAppInput(sample)
            assertFalse("Expected '$sample' to be rejected", res.isValid)
            assertEquals("Expected empty normalizedDigits for '$sample'", "", res.normalizedDigits)
            assertNotNull("Expected errorMessage for '$sample'", res.errorMessage)
        }
    }

    @Test
    fun `AppStatusDraft and WebsiteCmsDraft preserve dirty edits across server emissions`() {
        val initialServer = AcademySettings(
            maintenanceEnabled = false,
            maintenanceMessage = "Operativo",
            whatsappNumber = "934349867"
        )
        var draft = AppStatusDraft().syncFromServer(initialServer)
        assertFalse(draft.dirty)
        assertEquals("934349867", draft.whatsappNumber)

        // Admin edits WhatsApp and message locally -> dirty = true
        draft = draft.applyUserEdit(
            maintenanceEnabled = true,
            whatsappNumber = "+51 987 654 321",
            maintenanceMessage = "Actualización nocturna"
        )
        assertTrue(draft.dirty)

        // Live Firestore stream emits old/changed server state while admin edits
        val concurrentRemoteUpdate = AcademySettings(
            maintenanceEnabled = false,
            maintenanceMessage = "Mensaje remoto distinto",
            whatsappNumber = "911111111"
        )
        val afterServerEmission = draft.syncFromServer(concurrentRemoteUpdate)
        assertEquals(true, afterServerEmission.maintenanceEnabled)
        assertEquals("+51 987 654 321", afterServerEmission.whatsappNumber)
        assertEquals("Actualización nocturna", afterServerEmission.maintenanceMessage)
        assertTrue(afterServerEmission.dirty)

        // WebsiteCmsDraft behaves identically
        var cmsDraft = WebsiteCmsDraft().syncFromServer(WebsiteContent(motto = "Original", contactPhone = "934349867"))
        cmsDraft = cmsDraft.applyUserEdit(motto = "Nuevo Lema 2026")
        val afterCmsServer = cmsDraft.syncFromServer(WebsiteContent(motto = "Sobrescribir?", contactPhone = "911111111"))
        assertEquals("Nuevo Lema 2026", afterCmsServer.motto)
        assertTrue(afterCmsServer.dirty)
    }

    @Test
    fun `legacy bootstrapped admin stays capped at ADMIN and cannot escalate to SUPER_ADMIN`() {
        val legacy = UserAccount(
            userId = "legacy_uid",
            email = "shadowtitanx2@gmail.com",
            role = UserRole.ADMIN.name,
            status = AccountStatus.ACTIVE.name
        )
        assertFalse(legacy.isSuperAdminAccount)
        assertEquals(
            PortalDestination.ADMIN_DASHBOARD,
            AuthSecurityHelpers.resolveAuthorizedDestination(legacy, tokenRoleClaim = null, emailVerified = true)
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(legacy, tokenRoleClaim = null, emailVerified = false)
        )
    }

    @Test
    fun `CloudFunctionsGateway stays safely disabled pre-Blaze and maps server error codes`() = runTest {
        assertFalse(CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES)
        val gateway = FirebaseCloudFunctionsGateway(
            functionsProvider = { throw AssertionError("Must not touch FirebaseFunctions while disabled") },
            enabledProvider = { false }
        )
        val res = gateway.verifyAdminAccessCode("SPORT-ADMIN-2026-LAMB")
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is CloudFunctionsNotDeployedException)

        assertTrue(CloudFunctionsErrorMapper.map("NOT_FOUND", null) is CloudFunctionsNotDeployedException)
        assertTrue(CloudFunctionsErrorMapper.map("PERMISSION_DENIED", "Denegado") is SecurityException)
        assertTrue(CloudFunctionsErrorMapper.map("INVALID_ARGUMENT", "Inválido") is IllegalArgumentException)
    }
}
