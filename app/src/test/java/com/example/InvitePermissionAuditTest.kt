package com.example

import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.ActiveSessionGuard
import com.example.security.ActiveSessionSnapshot
import com.example.security.SessionAction
import com.example.security.SessionAuthDecision
import com.example.security.SessionProfileLoadState
import com.example.security.UserCreationQuotaPolicy
import com.example.util.LocalAuthorizationException
import com.example.util.SalErrorClassifier
import com.example.util.SalErrorKind
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InvitePermissionAuditTest {

    private fun account(
        uid: String,
        email: String = "$uid@sportsathletic.pe",
        role: String,
        status: String = AccountStatus.ACTIVE.name
    ) = UserAccount(
        userId = uid,
        email = email,
        nombres = "Usuario",
        apellidos = "Prueba",
        role = role,
        status = status
    )

    private fun snapshot(
        account: UserAccount?,
        authUid: String? = account?.userId,
        authEmail: String? = account?.email,
        emailVerified: Boolean = true,
        loadState: SessionProfileLoadState = SessionProfileLoadState.LOADED
    ) = ActiveSessionSnapshot(
        authUid = authUid,
        authEmail = authEmail,
        emailVerified = emailVerified,
        isSessionTransitioning = false,
        profileLoadState = loadState,
        loadedAccount = account,
        databaseId = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854"
    )

    @Test
    fun superAdminActiveVerifiedCanCreateInviteAndAllAllowedTargetRoles() {
        val superAdmin = account("uid_super_1", role = UserRole.SUPER_ADMIN.name)
        val guardDecision = ActiveSessionGuard.authorize(
            snapshot = snapshot(superAdmin),
            action = SessionAction.CREATE_INVITE,
            logDecision = false
        )
        assertTrue(guardDecision.isAllowed)

        assertTrue(UserCreationQuotaPolicy.isUnlimited(UserRole.SUPER_ADMIN))
        assertFalse(UserCreationQuotaPolicy.isLimitedCreator(UserRole.SUPER_ADMIN))

        for (portalEnabled in listOf(false, true)) {
            assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.STUDENT, portalEnabled))
            assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.TEACHER, portalEnabled))
            assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.PARENT, portalEnabled))
            assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.ADMIN, portalEnabled))
            assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.SUPER_ADMIN, portalEnabled))
            assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.GUEST, portalEnabled))
        }
    }

    @Test
    fun superAdminInactiveSuspendedUnverifiedOrMismatchedIsDenied() {
        val suspended = account("uid_super_susp", role = UserRole.SUPER_ADMIN.name, status = AccountStatus.SUSPENDED.name)
        val dSuspended = ActiveSessionGuard.authorize(snapshot(suspended), SessionAction.CREATE_INVITE, false)
        assertEquals("ACCOUNT_SUSPENDED", (dSuspended as SessionAuthDecision.Denied).code)

        val inactive = account("uid_super_inact", role = UserRole.SUPER_ADMIN.name, status = AccountStatus.INACTIVE.name)
        val dInactive = ActiveSessionGuard.authorize(snapshot(inactive), SessionAction.CREATE_INVITE, false)
        assertEquals("ACCOUNT_INACTIVE", (dInactive as SessionAuthDecision.Denied).code)

        val active = account("uid_super_ok", role = UserRole.SUPER_ADMIN.name)
        val dUnverified = ActiveSessionGuard.authorize(snapshot(active, emailVerified = false), SessionAction.CREATE_INVITE, false)
        assertEquals("EMAIL_UNVERIFIED", (dUnverified as SessionAuthDecision.Denied).code)

        val dMismatch = ActiveSessionGuard.authorize(snapshot(active, authUid = "uid_other"), SessionAction.CREATE_INVITE, false)
        assertEquals("UID_MISMATCH", (dMismatch as SessionAuthDecision.Denied).code)
    }

    @Test
    fun adminCanInviteNonAdminRolesButCannotCreateAdminOrSuperAdmin() {
        val admin = account("uid_admin_1", role = UserRole.ADMIN.name)
        assertTrue(ActiveSessionGuard.authorize(snapshot(admin), SessionAction.CREATE_INVITE, false).isAllowed)

        assertTrue(UserCreationQuotaPolicy.isUnlimited(UserRole.ADMIN))
        assertFalse(UserCreationQuotaPolicy.isLimitedCreator(UserRole.ADMIN))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.STUDENT, parentPortalEnabled = false))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.TEACHER, parentPortalEnabled = false))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.PARENT, parentPortalEnabled = false))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.ADMIN, parentPortalEnabled = true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.SUPER_ADMIN, parentPortalEnabled = true))
    }

    @Test
    fun nonAdminRolesAreDeniedAdminCreateInviteAction() {
        val nonAdminRoles = listOf(UserRole.TEACHER, UserRole.STUDENT, UserRole.PARENT, UserRole.GUEST)
        for (role in nonAdminRoles) {
            val user = account("uid_${role.name.lowercase()}", role = role.name)
            val decision = ActiveSessionGuard.authorize(snapshot(user), SessionAction.CREATE_INVITE, false)
            assertTrue("Expected $role to be denied SessionAction.CREATE_INVITE", decision is SessionAuthDecision.Denied)
            assertEquals("ROLE_DENIED", (decision as SessionAuthDecision.Denied).code)
        }
    }

    @Test
    fun nonAdminQuotaPolicyRespectsLimitsAndParentPortalFlag() {
        assertTrue(UserCreationQuotaPolicy.isLimitedCreator(UserRole.TEACHER))
        assertTrue(UserCreationQuotaPolicy.isLimitedCreator(UserRole.STUDENT))
        assertTrue(UserCreationQuotaPolicy.isLimitedCreator(UserRole.PARENT))
        assertFalse(UserCreationQuotaPolicy.isLimitedCreator(UserRole.GUEST))

        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.TEACHER, UserRole.STUDENT, parentPortalEnabled = false))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.TEACHER, UserRole.PARENT, parentPortalEnabled = false))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.TEACHER, UserRole.PARENT, parentPortalEnabled = true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.TEACHER, UserRole.TEACHER, parentPortalEnabled = true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.TEACHER, UserRole.ADMIN, parentPortalEnabled = true))

        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.STUDENT, UserRole.TEACHER, parentPortalEnabled = true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.STUDENT, UserRole.ADMIN, parentPortalEnabled = true))

        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.STUDENT, parentPortalEnabled = false))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.STUDENT, parentPortalEnabled = true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.TEACHER, parentPortalEnabled = true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.ADMIN, parentPortalEnabled = true))

        for (target in UserRole.entries) {
            assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.GUEST, target, parentPortalEnabled = true))
        }
    }

    @Test
    fun roleParserHandlesSuperAdminVariantsWithoutElevatingUnknownRoles() {
        assertEquals(UserRole.SUPER_ADMIN, UserRole.fromRaw("SUPER_ADMIN"))
        assertEquals(UserRole.SUPER_ADMIN, UserRole.fromRaw("super_admin"))
        assertEquals(UserRole.SUPER_ADMIN, UserRole.fromRaw("superadmin"))
        assertEquals(UserRole.ADMIN, UserRole.fromRaw("Admin"))
        assertEquals(UserRole.GUEST, UserRole.fromRaw("UNKNOWN_ROLE"))
        assertEquals(UserRole.GUEST, UserRole.fromRaw(""))
    }

    @Test
    fun errorClassifierDistinguishesLocalPolicyFirestorePermissionDeniedAndAppCheck() {
        val localEx = LocalAuthorizationException(
            message = "Solo el Administrador principal (SUPER_ADMIN) puede crear administradores adicionales.",
            policyCode = "ADMIN_REQUIRES_SUPER_ADMIN"
        )
        val localInfo = SalErrorClassifier.classify(localEx, subject = "invitación de usuario")
        assertEquals("Acción bloqueada por política de rol", localInfo.title)
        assertEquals(localEx.message, localInfo.message)
        assertFalse(localInfo.canRetry)
        assertFalse(localInfo.message.contains("Tu perfil actual no cuenta con permisos habilitados"))

        val fsDenied = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val healthyInfo = SalErrorClassifier.classify(
            throwable = fsDenied,
            subject = "invitación de usuario",
            appCheckState = "TOKEN_EMITTED(len=958)"
        )
        assertEquals(SalErrorKind.PERMISSION_DENIED, healthyInfo.kind)
        assertTrue(healthyInfo.message.contains("Tu perfil actual no cuenta con permisos habilitados"))

        for (degradedState in listOf(
            "TOKEN_FAILED(FirebaseException)",
            "INIT_FAILED(ERROR)",
            "TOKEN_EMPTY",
            "TOKEN_BLANK",
            "APP_CHECK_REJECTED"
        )) {
            val degradedInfo = SalErrorClassifier.classify(
                throwable = fsDenied,
                subject = "invitación de usuario",
                appCheckState = degradedState
            )
            assertEquals(
                "Expected APP_CHECK_FAILED for appCheckState=$degradedState",
                SalErrorKind.APP_CHECK_FAILED,
                degradedInfo.kind
            )
            assertTrue(degradedInfo.canRetry)
        }

        val checkPermInfo = SalErrorClassifier.classify("Check Permission Denied", subject = "invitación de usuario")
        assertEquals(SalErrorKind.APP_CHECK_FAILED, checkPermInfo.kind)
    }
}
