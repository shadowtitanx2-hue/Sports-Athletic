package com.example

import com.example.model.AccountStatus
import com.example.model.GuardianConsent
import com.example.model.GuardianLink
import com.example.model.GuardianLinkStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.FeatureFlags
import com.example.security.PortalDestination
import com.example.util.GuardianPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianPortalTest {

    @Test
    fun compileTimeFlag_isStrictlyFalseByDefault() {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true))
        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = false, buildFlagOverride = true))
        assertTrue(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true, buildFlagOverride = true))
    }

    @Test
    fun resolveDestination_parentRoutedToDisabledWhenFlagOff() {
        val parent = UserAccount(
            userId = "p1",
            email = "tutor@example.com",
            role = UserRole.PARENT.name,
            status = AccountStatus.ACTIVE.name
        )
        assertEquals(
            PortalDestination.PARENT_PORTAL_DISABLED,
            AuthSecurityHelpers.resolveAuthorizedDestination(parent, emailVerified = true, parentPortalEnabled = false)
        )
        assertEquals(
            PortalDestination.PARENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(parent, emailVerified = true, parentPortalEnabled = true)
        )
    }

    @Test
    fun guardianPolicy_requiresActiveLinkConsentAndEnabledFlag() {
        assertEquals("gl_p1_s1", GuardianPolicy.buildLinkDocId("p1", "s1"))
        val active = GuardianLink(guardianUid = "p1", studentUid = "s1", status = GuardianLinkStatus.ACTIVE.name)
        val pending = GuardianLink(guardianUid = "p1", studentUid = "s2", status = GuardianLinkStatus.PENDING_VERIFICATION.name)
        val revoked = GuardianLink(guardianUid = "p1", studentUid = "s3", status = GuardianLinkStatus.REVOKED.name)
        val consent = GuardianConsent(guardianUid = "p1", studentUid = "s1", consentVersion = "2026.1", accepted = true)

        assertFalse(GuardianPolicy.canGuardianViewStudent("p1", "s1", listOf(active), listOf(consent), "2026.1", portalEnabled = false))
        assertFalse(GuardianPolicy.canGuardianViewStudent("p1", "s1", listOf(active), emptyList(), "2026.1", portalEnabled = true))
        assertTrue(GuardianPolicy.canGuardianViewStudent("p1", "s1", listOf(active), listOf(consent), "2026.1", portalEnabled = true))
        assertFalse(GuardianPolicy.canGuardianViewStudent("p1", "s2", listOf(pending), listOf(consent.copy(studentUid = "s2")), "2026.1", portalEnabled = true))
        assertFalse(GuardianPolicy.canGuardianViewStudent("p1", "s3", listOf(revoked), listOf(consent.copy(studentUid = "s3")), "2026.1", portalEnabled = true))
        assertFalse(GuardianPolicy.canGuardianViewStudent("p1", "s99", listOf(active), listOf(consent), "2026.1", portalEnabled = true))
    }

    @Test
    fun guardianPolicy_rejectsSelfLinkAndShortRelationship() {
        assertNotNull(GuardianPolicy.validateLinkCreation("u1", "u1", "Padre"))
        assertNotNull(GuardianPolicy.validateLinkCreation("p1", "s1", "Pa"))
        assertNull(GuardianPolicy.validateLinkCreation("p1", "s1", "Madre"))
    }
}
