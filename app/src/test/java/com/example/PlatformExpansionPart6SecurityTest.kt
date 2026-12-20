package com.example

import com.example.data.AiAssistantRepository
import com.example.model.AccountStatus
import com.example.model.SportsAiTaskType
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.IzipayBackOfficeDraft
import com.example.security.IzipayConfigValidator
import com.example.security.IzipayEnvironmentMode
import com.example.security.IzipayWebCheckoutSecurity
import com.example.security.PortalDestination
import com.example.util.AiPiiSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlatformExpansionPart6SecurityTest {

    @Test
    fun `izipay url allowlist blocks non-https, userinfo, and untrusted hosts`() {
        assertTrue(IzipayWebCheckoutSecurity.isAllowedApiEndpoint("https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"))
        assertTrue(IzipayWebCheckoutSecurity.isAllowedCheckoutUrl("https://static.micuentaweb.pe/static/js/krypton-client/V4.0/stable/kr-payment-form.min.js"))
        assertTrue(IzipayWebCheckoutSecurity.isAllowedNavigationUrl("https://checkout.micuentaweb.pe/pay"))

        assertFalse(IzipayWebCheckoutSecurity.isAllowedApiEndpoint("http://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"))
        assertFalse(IzipayWebCheckoutSecurity.isAllowedApiEndpoint("https://evil.example.com/api.micuentaweb.pe"))
        assertFalse(IzipayWebCheckoutSecurity.isAllowedApiEndpoint("https://user:pass@api.micuentaweb.pe/charge"))
        assertFalse(IzipayWebCheckoutSecurity.isAllowedCheckoutUrl("javascript:alert(1)"))
        assertFalse(IzipayWebCheckoutSecurity.isAllowedNavigationUrl("file:///etc/passwd"))
        assertFalse(IzipayWebCheckoutSecurity.isAllowedNavigationUrl("https://micuentaweb.pe.attacker.net/phish"))
    }

    @Test
    fun `izipay config validator rejects untrusted api and checkout endpoints`() {
        val draft = IzipayBackOfficeDraft(
            shopId = "12345678",
            activeEnvironment = IzipayEnvironmentMode.TEST,
            enabled = false,
            apiEndpoint = "https://attacker.example.com/steal",
            checkoutUrl = "https://attacker.example.com/evil.js"
        )
        val res = IzipayConfigValidator.validate(draft, null)
        assertFalse(res.isValid)
        assertTrue(res.errors.any { it.contains("Endpoint REST") })
        assertTrue(res.errors.any { it.contains("URL JS Krypton") })
    }

    @Test
    fun `html attribute escaping and bridge payload validation sanitize untrusted input`() {
        val escaped = IzipayWebCheckoutSecurity.escapeHtmlAttribute("a\"b'c<d>e&f")
        assertEquals("a&quot;b&#39;c&lt;d&gt;e&amp;f", escaped)

        assertTrue(IzipayWebCheckoutSecurity.isValidBridgePayload("{\"orderStatus\":\"PAID\"}", "0123456789abcdef0123456789abcdef"))
        assertFalse(IzipayWebCheckoutSecurity.isValidBridgePayload("", "0123456789abcdef"))
        assertFalse(IzipayWebCheckoutSecurity.isValidBridgePayload("not-json", "0123456789abcdef"))
        assertFalse(IzipayWebCheckoutSecurity.isValidBridgePayload("{\"ok\":true}", "non-hex-hash!!!!"))
        assertFalse(IzipayWebCheckoutSecurity.isValidBridgePayload("{\"a\":\"" + "x".repeat(70_000) + "\"}", "0123456789abcdef"))
    }

    @Test
    fun `stale custom role claim cannot re-elevate downgraded firestore account`() {
        val downgradedTeacher = UserAccount(
            userId = "u_downgraded",
            email = "exadmin@club.pe",
            role = UserRole.STUDENT.name,
            status = AccountStatus.ACTIVE.name
        )
        assertEquals(
            PortalDestination.STUDENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(
                account = downgradedTeacher,
                tokenRoleClaim = UserRole.ADMIN.name,
                emailVerified = true
            )
        )
        val revokedGuest = downgradedTeacher.copy(role = UserRole.GUEST.name)
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(
                account = revokedGuest,
                tokenRoleClaim = UserRole.TEACHER.name,
                emailVerified = true
            )
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(
                account = revokedGuest,
                tokenRoleClaim = UserRole.SUPER_ADMIN.name,
                emailVerified = true
            )
        )
    }

    @Test
    fun `ai text sanitization strips script tags, javascript uris, and bounds lengths`() {
        val dirty = "Buen trabajo <script>alert('xss')</script> <b>equipo</b> javascript:evil() data:text/html,boom"
        val cleaned = AiAssistantRepository.sanitizeAiText(dirty, 120)
        assertFalse(cleaned.contains("<script", ignoreCase = true))
        assertFalse(cleaned.contains("javascript:", ignoreCase = true))
        assertFalse(cleaned.contains("data:", ignoreCase = true))
        assertFalse(cleaned.contains("<b>"))
        assertTrue(cleaned.contains("Buen trabajo"))

        val draft = AiAssistantRepository.parseSportsAssistantJson(
            SportsAiTaskType.SESSION_SUMMARY,
            """{"title":"<script>x</script>Resumen","summary":"Sesión","bulletPoints":["Pase","javascript:alert(1)"],"cautions":"Agua","disclaimer":"No médico"}""",
            "gemini-test"
        )
        assertEquals("Resumen", draft.title)
        assertFalse(draft.bulletPoints.any { it.contains("javascript:", ignoreCase = true) })
    }

    @Test
    fun `ai pii sanitizer redacts emails, peru phones, and dni and blocks medical body terms`() {
        val raw = "Contacto alumno@club.pe tel +51 987 654 321 DNI 12345678"
        val stripped = AiPiiSanitizer.stripContactPii(raw)
        assertFalse(stripped.contains("alumno@club.pe"))
        assertFalse(stripped.contains("987 654 321"))
        assertFalse(stripped.contains("12345678"))
        assertTrue(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("recomendar ibuprofeno para fractura"))
        assertTrue(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("evaluar imc y peso corporal"))
        assertFalse(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("mejorar bote y pase en transición ofensiva"))
    }
}
