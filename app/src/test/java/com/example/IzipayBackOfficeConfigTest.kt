package com.example

import com.example.security.CloudFunctionsNotDeployedException
import com.example.security.DEFAULT_IZIPAY_API_ENDPOINT
import com.example.security.DEFAULT_IZIPAY_CHECKOUT_URL
import com.example.security.FirebaseCloudFunctionsGateway
import com.example.security.IzipayBackOfficeDraft
import com.example.security.IzipayConfigStatusSummary
import com.example.security.IzipayConfigValidator
import com.example.security.IzipayCredentialsStatus
import com.example.security.IzipayEnvironmentMode
import com.example.security.SaveIzipayCredentialsRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IzipayBackOfficeConfigTest {

    @Test
    fun `empty configuration resolves as PENDIENTE and masking hides secret prefix`() {
        assertEquals(
            IzipayCredentialsStatus.PENDIENTE,
            IzipayConfigValidator.computeEnvironmentStatus("", "", false, false)
        )
        assertEquals(
            "••••••••••••7890",
            IzipayConfigValidator.maskSecret("testpassword_sample1234567890")
        )
        assertEquals("", IzipayConfigValidator.maskSecret("   "))
    }

    @Test
    fun `partial credentials resolve as INCOMPLETO and prevent enabling payments`() {
        val draft = IzipayBackOfficeDraft(
            shopId = "89289758",
            activeEnvironment = IzipayEnvironmentMode.PRODUCTION,
            enabled = true,
            apiEndpoint = DEFAULT_IZIPAY_API_ENDPOINT,
            checkoutUrl = DEFAULT_IZIPAY_CHECKOUT_URL,
            prodPublicKey = "89289758:prodpublickey_abc1234567890",
            prodPasswordInput = "",
            prodHmacKeyInput = ""
        )
        val result = IzipayConfigValidator.validate(draft, existingStatus = null)
        assertFalse(result.isValid)
        assertEquals(IzipayCredentialsStatus.INCOMPLETO, result.projectedProdStatus)
        assertEquals(IzipayCredentialsStatus.INCOMPLETO, result.projectedOverallStatus)
    }

    @Test
    fun `complete TEST and PRODUCTION credentials allow PRODUCTION activation and enforce official prefixes`() {
        val validProdDraft = IzipayBackOfficeDraft(
            shopId = "89289758",
            activeEnvironment = IzipayEnvironmentMode.PRODUCTION,
            enabled = true,
            apiEndpoint = DEFAULT_IZIPAY_API_ENDPOINT,
            checkoutUrl = DEFAULT_IZIPAY_CHECKOUT_URL,
            testPublicKey = "89289758:testpublickey_demo123456",
            testPasswordInput = "testpassword_demo1234567890abcdef",
            testHmacKeyInput = "1234567890abcdef1234567890abcdef",
            prodPublicKey = "89289758:prodpublickey_live123456",
            prodPasswordInput = "prodpassword_live1234567890abcdef",
            prodHmacKeyInput = "fedcba0987654321fedcba0987654321"
        )
        val ok = IzipayConfigValidator.validate(validProdDraft, existingStatus = null)
        assertTrue(ok.errors.joinToString(), ok.isValid)
        assertEquals(IzipayCredentialsStatus.CONFIGURADO, ok.projectedTestStatus)
        assertEquals(IzipayCredentialsStatus.CONFIGURADO, ok.projectedProdStatus)
        assertEquals(IzipayCredentialsStatus.CONFIGURADO, ok.projectedOverallStatus)

        // Mismatched test key inside prod field must be rejected
        val badPrefix = validProdDraft.copy(prodPasswordInput = "testpassword_wrong_env_prefix_12345")
        val badRes = IzipayConfigValidator.validate(badPrefix, existingStatus = null)
        assertFalse(badRes.isValid)
    }

    @Test
    fun `existing masked backend secrets allow non-secret updates without exposing plaintext and Cancel clears inputs`() {
        val existing = IzipayConfigStatusSummary(
            shopId = "89289758",
            activeEnvironment = IzipayEnvironmentMode.TEST.name,
            enabled = false,
            testPublicKey = "89289758:testpublickey_demo123456",
            testPasswordConfigured = true,
            testPasswordMask = "••••••••••••cdef",
            testHmacConfigured = true,
            testHmacMask = "••••••••••••5678",
            testStatus = IzipayCredentialsStatus.CONFIGURADO.name,
            prodPublicKey = "89289758:prodpublickey_live123456",
            prodPasswordConfigured = true,
            prodPasswordMask = "••••••••••••9999",
            prodHmacConfigured = true,
            prodHmacMask = "••••••••••••0000",
            prodStatus = IzipayCredentialsStatus.CONFIGURADO.name,
            overallStatus = IzipayCredentialsStatus.CONFIGURADO.name
        )

        val draft = IzipayConfigValidator.fromStatusSummary(existing).copy(
            activeEnvironment = IzipayEnvironmentMode.PRODUCTION,
            enabled = true
        )
        val res = IzipayConfigValidator.validate(draft, existing)
        assertTrue(res.errors.joinToString(), res.isValid)
        assertEquals(IzipayCredentialsStatus.CONFIGURADO, res.projectedProdStatus)

        val withSecrets = draft.copy(
            testPasswordInput = "testpassword_new_secret_12345678",
            prodHmacKeyInput = "abcdef1234567890abcdef1234567890"
        )
        val wiped = withSecrets.clearedOfSecrets()
        assertEquals("", wiped.testPasswordInput)
        assertEquals("", wiped.prodHmacKeyInput)
    }

    @Test
    fun `CloudFunctionsGateway refuses client fallback pre-Blaze when reading or saving Izipay credentials`() = runTest {
        val gateway = FirebaseCloudFunctionsGateway(
            functionsProvider = { throw AssertionError("Must not call FirebaseFunctions when disabled") },
            enabledProvider = { false }
        )
        val statusRes = gateway.getIzipayConfigStatus()
        val saveRes = gateway.saveIzipayCredentials(
            SaveIzipayCredentialsRequest(
                shopId = "89289758",
                activeEnvironment = "PRODUCTION",
                enabled = true,
                apiEndpoint = DEFAULT_IZIPAY_API_ENDPOINT,
                checkoutUrl = DEFAULT_IZIPAY_CHECKOUT_URL,
                testPublicKey = "89289758:testpublickey_abc",
                prodPublicKey = "89289758:prodpublickey_xyz"
            )
        )
        assertTrue(statusRes.exceptionOrNull() is CloudFunctionsNotDeployedException)
        assertTrue(saveRes.exceptionOrNull() is CloudFunctionsNotDeployedException)
    }
}
