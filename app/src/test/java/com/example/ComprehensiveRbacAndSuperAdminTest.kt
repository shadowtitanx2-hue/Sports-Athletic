package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminAccessCodeLookupResult
import com.example.data.LocalPreferencesStore
import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.AUTHORIZED_SUPER_ADMIN_EMAIL
import com.example.security.ActiveSessionGuard
import com.example.security.ActiveSessionSnapshot
import com.example.security.AuthAuditTracer
import com.example.security.AuthSecurityHelpers
import com.example.security.PortalDestination
import com.example.security.SavedAccountRecord
import com.example.security.SavedAccountsCodec
import com.example.security.SessionAction
import com.example.security.SessionAuthDecision
import com.example.security.SessionProfileLoadState
import com.example.security.UserCreationQuotaPolicy
import com.example.security.isAuthorizedSuperAdminSession
import com.example.util.SalErrorClassifier
import com.example.util.SalErrorKind
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComprehensiveRbacAndSuperAdminTest {

    private lateinit var context: Context
    private lateinit var store: LocalPreferencesStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = LocalPreferencesStore(context)
        runBlocking { store.clearAllSavedAccounts() }
        AuthAuditTracer.clearSessionContext()
    }

    @After
    fun tearDown() {
        runBlocking { store.clearAllSavedAccounts() }
        AuthAuditTracer.clearSessionContext()
    }

    private fun account(
        uid: String = "uid_1",
        email: String = "user@sal.pe",
        role: String = UserRole.STUDENT.name,
        status: String = AccountStatus.ACTIVE.name
    ) = UserAccount(
        userId = uid,
        email = email,
        nombres = "Usuario",
        apellidos = "Institucional",
        role = role,
        status = status
    )

    private fun snapshot(
        account: UserAccount?,
        authUid: String? = account?.userId,
        authEmail: String? = account?.email,
        emailVerified: Boolean = true,
        transitioning: Boolean = false,
        loadState: SessionProfileLoadState = SessionProfileLoadState.LOADED
    ) = ActiveSessionSnapshot(
        authUid = authUid,
        authEmail = authEmail,
        emailVerified = emailVerified,
        isSessionTransitioning = transitioning,
        profileLoadState = loadState,
        loadedAccount = account,
        databaseId = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854"
    )

    @Test
    fun scenario01_institutionalSuperAdminWithoutPrincipalEmailHasFullSessionAuthority() {
        val institutionalSuper = account(
            uid = "uid_inst_super",
            email = "director@sportsathletic.pe",
            role = UserRole.SUPER_ADMIN.name,
            status = AccountStatus.ACTIVE.name
        )
        assertTrue(institutionalSuper.isSuperAdminAccount)
        assertTrue(institutionalSuper.isActiveSuperAdmin)
        assertTrue(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = institutionalSuper.email,
                emailVerified = true,
                status = institutionalSuper.parsedStatus,
                role = institutionalSuper.parsedRole
            )
        )
        assertEquals(
            PortalDestination.SUPER_ADMIN_DASHBOARD,
            AuthSecurityHelpers.resolveAuthorizedDestination(institutionalSuper, emailVerified = true)
        )
    }

    @Test
    fun scenario02_institutionalSuperAdminAllowedAllAdminAndSuperAdminActionsIncludingInvites() {
        val institutionalSuper = account(
            uid = "uid_inst_super_2",
            email = "shadowtitanx2@gmail.com",
            role = UserRole.SUPER_ADMIN.name,
            status = AccountStatus.ACTIVE.name
        )
        val snap = snapshot(institutionalSuper)
        SessionAction.entries.forEach { action ->
            val decision = ActiveSessionGuard.authorize(snap, action, logDecision = false)
            assertTrue("Expected $action to be ALLOWED for institutional SUPER_ADMIN", decision.isAllowed)
        }
    }

    @Test
    fun scenario03_principalSuperAdminAndClaimSuperAdminRemainAuthorized() {
        val principal = account(
            uid = "uid_principal",
            email = AUTHORIZED_SUPER_ADMIN_EMAIL,
            role = UserRole.SUPER_ADMIN.name,
            status = AccountStatus.ACTIVE.name
        )
        assertTrue(ActiveSessionGuard.authorize(snapshot(principal), SessionAction.MANAGE_SUPER_ADMIN_ONLY, false).isAllowed)
        assertTrue(ActiveSessionGuard.authorize(snapshot(principal), SessionAction.CREATE_INVITE, false).isAllowed)

        val claimOnlyBlankAccount = account(uid = "uid_claim", email = "claim@sal.pe", role = "", status = "ACTIVE")
        assertEquals(
            PortalDestination.SUPER_ADMIN_DASHBOARD,
            AuthSecurityHelpers.resolveAuthorizedDestination(
                account = claimOnlyBlankAccount,
                tokenRoleClaim = "SUPER_ADMIN",
                emailVerified = true
            )
        )
    }

    @Test
    fun scenario04_unverifiedSuperAdminIsDeniedStrictly() {
        val superAcc = account("uid_unver", "director@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.ACTIVE.name)
        val decision = ActiveSessionGuard.authorize(snapshot(superAcc, emailVerified = false), SessionAction.CREATE_INVITE, false)
        assertTrue(decision is SessionAuthDecision.Denied)
        assertEquals("EMAIL_UNVERIFIED", (decision as SessionAuthDecision.Denied).code)
        assertFalse(isAuthorizedSuperAdminSession(true, superAcc.email, false, AccountStatus.ACTIVE, UserRole.SUPER_ADMIN))
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(superAcc, emailVerified = false)
        )
    }

    @Test
    fun scenario05_suspendedSuperAdminIsDeniedAndBlocked() {
        val suspendedSuper = account("uid_susp", "director@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.SUSPENDED.name)
        assertFalse(suspendedSuper.isActiveSuperAdmin)
        val decision = ActiveSessionGuard.authorize(snapshot(suspendedSuper), SessionAction.MANAGE_SUPER_ADMIN_ONLY, false)
        assertEquals("ACCOUNT_SUSPENDED", (decision as SessionAuthDecision.Denied).code)
        assertEquals(PortalDestination.BLOCKED_SUSPENDED, AuthSecurityHelpers.resolveAuthorizedDestination(suspendedSuper))
    }

    @Test
    fun scenario06_inactiveAndMalformedStatusFailClosed() {
        val inactiveSuper = account("uid_inact", "director@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.INACTIVE.name)
        assertEquals("ACCOUNT_INACTIVE", (ActiveSessionGuard.authorize(snapshot(inactiveSuper), SessionAction.CREATE_INVITE, false) as SessionAuthDecision.Denied).code)

        val corruptStatus = account("uid_corrupt", "director@sal.pe", UserRole.SUPER_ADMIN.name, "UNKNOWN_BROKEN_STATE")
        assertEquals(AccountStatus.INACTIVE, corruptStatus.parsedStatus)
        assertFalse(corruptStatus.isActiveSuperAdmin)
        assertEquals(PortalDestination.BLOCKED_INACTIVE, AuthSecurityHelpers.resolveAuthorizedDestination(corruptStatus))
    }

    @Test
    fun scenario07_downgradedPrincipalEmailCannotBypassViaEmailOrClaim() {
        val downgraded = account("uid_down", AUTHORIZED_SUPER_ADMIN_EMAIL, UserRole.STUDENT.name, AccountStatus.ACTIVE.name)
        assertFalse(downgraded.isActiveSuperAdmin)
        assertEquals(
            PortalDestination.STUDENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(downgraded, tokenRoleClaim = "SUPER_ADMIN", emailVerified = true)
        )
        assertEquals("ROLE_DENIED", (ActiveSessionGuard.authorize(snapshot(downgraded), SessionAction.CREATE_INVITE, false) as SessionAuthDecision.Denied).code)
        assertEquals("ROLE_DENIED", (ActiveSessionGuard.authorize(snapshot(downgraded), SessionAction.MANAGE_SUPER_ADMIN_ONLY, false) as SessionAuthDecision.Denied).code)
    }

    @Test
    fun scenario08_normalAdminAllowedOperationalActionsButDeniedSuperAdminOnly() {
        val normalAdmin = account("uid_admin", "admin@sal.pe", UserRole.ADMIN.name, AccountStatus.ACTIVE.name)
        val snap = snapshot(normalAdmin)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, false).isAllowed)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.MANAGE_USERS, false).isAllowed)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.VIEW_AUDIT_LOGS, false).isAllowed)
        val superOnly = ActiveSessionGuard.authorize(snap, SessionAction.MANAGE_SUPER_ADMIN_ONLY, false)
        assertFalse(superOnly.isAllowed)
        assertEquals("ROLE_DENIED", (superOnly as SessionAuthDecision.Denied).code)
    }

    @Test
    fun scenario09_signedOutSessionDeniesAllActions() {
        val superAcc = account("uid_s", "s@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.ACTIVE.name)
        val signedOut = snapshot(superAcc, authUid = null, authEmail = null)
        SessionAction.entries.forEach { action ->
            val d = ActiveSessionGuard.authorize(signedOut, action, false) as SessionAuthDecision.Denied
            assertEquals("SIGNED_OUT", d.code)
        }
    }

    @Test
    fun scenario10_sessionTransitioningFailsClosed() {
        val superAcc = account("uid_tr", "s@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.ACTIVE.name)
        val d = ActiveSessionGuard.authorize(snapshot(superAcc, transitioning = true), SessionAction.CREATE_INVITE, false) as SessionAuthDecision.Denied
        assertEquals("SESSION_TRANSITIONING", d.code)
    }

    @Test
    fun scenario11_profileLoadingAndErrorFailClosed() {
        val superAcc = account("uid_ld", "s@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.ACTIVE.name)
        assertEquals(
            "PROFILE_LOADING",
            (ActiveSessionGuard.authorize(snapshot(superAcc, loadState = SessionProfileLoadState.LOADING), SessionAction.ACCESS_ADMIN_TOOLS, false) as SessionAuthDecision.Denied).code
        )
        assertEquals(
            "PROFILE_ERROR",
            (ActiveSessionGuard.authorize(snapshot(null, authUid = "uid_ld", loadState = SessionProfileLoadState.ERROR), SessionAction.ACCESS_ADMIN_TOOLS, false) as SessionAuthDecision.Denied).code
        )
    }

    @Test
    fun scenario12_uidMismatchFailsClosed() {
        val accA = account("uid_a", "a@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.ACTIVE.name)
        val mismatch = snapshot(accA, authUid = "uid_b", authEmail = "b@sal.pe")
        val d = ActiveSessionGuard.authorize(mismatch, SessionAction.CREATE_INVITE, false) as SessionAuthDecision.Denied
        assertEquals("UID_MISMATCH", d.code)
    }

    @Test
    fun scenario13_savedAccountsNeverGrantPrivilegeAcrossSessions() = runBlocking {
        val savedSuper = SavedAccountRecord("uid_sa", "director@sal.pe", "Director", UserRole.SUPER_ADMIN.name, "google.com", 9000L)
        store.upsertSavedAccount(savedSuper, isSuperAdminActive = true)
        assertEquals(1, store.savedAccounts.first().size)

        val student = account("uid_stu", "alu@sal.pe", UserRole.STUDENT.name, AccountStatus.ACTIVE.name)
        assertFalse(ActiveSessionGuard.authorize(snapshot(student), SessionAction.CREATE_INVITE, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(snapshot(student), SessionAction.MANAGE_SUPER_ADMIN_ONLY, false).isAllowed)
    }

    @Test
    fun scenario14_quotaPolicyAndSavedAccountLimitsForInstitutionalSuperAdmin() {
        val superQuota = UserCreationQuotaPolicy.buildSummary("uid_sa", UserRole.SUPER_ADMIN, currentUsers = 99, parentPortalEnabled = false)
        assertTrue(superQuota.isUnlimited)
        assertTrue(superQuota.canCreateMore)
        assertTrue(UserRole.ADMIN in superQuota.allowedTargetRoles)

        val adminQuota = UserCreationQuotaPolicy.buildSummary("uid_ad", UserRole.ADMIN, currentUsers = 50, parentPortalEnabled = true)
        assertTrue(adminQuota.isUnlimited)
        assertFalse(UserRole.ADMIN in adminQuota.allowedTargetRoles)

        val teacherQuota = UserCreationQuotaPolicy.buildSummary("uid_t", UserRole.TEACHER, currentUsers = 3, parentPortalEnabled = false)
        assertFalse(teacherQuota.isUnlimited)
        assertFalse(teacherQuota.canCreateMore)

        val accounts = (1..3).map {
            SavedAccountRecord("u$it", "u$it@sal.pe", "U$it", UserRole.STUDENT.name)
        }
        assertTrue(SavedAccountsCodec.canAddAccount(accounts, candidateEmail = "u4@sal.pe", isSuperAdminActive = true))
        assertFalse(SavedAccountsCodec.canAddAccount(accounts, candidateEmail = "u4@sal.pe", isSuperAdminActive = false))
    }

    @Test
    fun scenario15_roleAndStatusNormalizationHandlesCaseWhitespaceAndSpanishAliases() {
        assertEquals(UserRole.SUPER_ADMIN, UserRole.fromRaw("  super_admin "))
        assertEquals(UserRole.SUPER_ADMIN, UserRole.fromRaw("superadmin"))
        assertEquals(UserRole.ADMIN, UserRole.fromRaw("administrador"))
        assertEquals(UserRole.TEACHER, UserRole.fromRaw("profesor"))
        assertEquals(UserRole.STUDENT, UserRole.fromRaw("alumno"))
        assertEquals(UserRole.PARENT, UserRole.fromRaw("apoderado"))
        assertEquals(UserRole.GUEST, UserRole.fromRaw("invalid_role_x"))

        assertEquals(AccountStatus.ACTIVE, AccountStatus.fromRaw(" activo "))
        assertEquals(AccountStatus.SUSPENDED, AccountStatus.fromRaw("suspendido"))
        assertEquals(AccountStatus.INACTIVE, AccountStatus.fromRaw("inactivo"))
        assertEquals(AccountStatus.INACTIVE, AccountStatus.fromRaw(""))
    }

    @Test
    fun scenario16_errorClassifierSeparatesAppCheckFromRbacPermissionDenied() {
        val checkPerm = SalErrorClassifier.classify("Check Permission Denied from Firestore", subject = "invitación de usuario")
        assertEquals(SalErrorKind.APP_CHECK_FAILED, checkPerm.kind)

        val appCheckToken = SalErrorClassifier.classify(
            FirebaseFirestoreException("App Check attestation failed (UNAUTHENTICATED)", FirebaseFirestoreException.Code.UNAUTHENTICATED),
            subject = "invitaciones"
        )
        assertEquals(SalErrorKind.APP_CHECK_FAILED, appCheckToken.kind)

        val realRbac = SalErrorClassifier.classify(
            FirebaseFirestoreException("Missing or insufficient permissions.", FirebaseFirestoreException.Code.PERMISSION_DENIED),
            subject = "invitación de usuario"
        )
        assertEquals(SalErrorKind.PERMISSION_DENIED, realRbac.kind)
        assertTrue(realRbac.message.contains("Tu perfil actual no cuenta con permisos habilitados"))

        val lookupPerm = AdminAccessCodeLookupResult.fromError(
            FirebaseFirestoreException("PERMISSION_DENIED", FirebaseFirestoreException.Code.PERMISSION_DENIED)
        )
        assertEquals(AdminAccessCodeLookupResult.PermissionDenied, lookupPerm)
    }

    @Test
    fun scenario17_tracerRedactsSensitiveFieldsInLogs() {
        val formatted = AuthAuditTracer.formatStructuredFirestoreFailure(
            operation = "LIST",
            collection = "invites",
            path = "invites",
            firestoreCode = "APP_CHECK_REJECTED",
            uid = "uid_123456789xyz",
            role = "SUPER_ADMIN",
            profileStatus = "ACTIVE",
            sanitizedMessage = "Check Permission Denied email=admin@sal.pe token=secret999 Bearer eyJhbGciOiJIUzI1NiJ9.eyJhIjoxfQ.sig"
        )
        assertTrue(formatted.contains("appCheck=") || formatted.contains("code=APP_CHECK_REJECTED"))
        assertFalse(formatted.contains("admin@sal.pe"))
        assertFalse(formatted.contains("secret999"))
        assertFalse(formatted.contains("eyJhbGci"))
        assertFalse(formatted.contains("789xyz"))
    }

    @Test
    fun scenario18_teacherAndStudentAndGuestRoleBoundariesInGuard() {
        val teacher = account("uid_t", "t@sal.pe", UserRole.TEACHER.name, AccountStatus.ACTIVE.name)
        val tSnap = snapshot(teacher)
        assertTrue(ActiveSessionGuard.authorize(tSnap, SessionAction.TEACHER_RECORD_ATTENDANCE, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(tSnap, SessionAction.CREATE_INVITE, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(tSnap, SessionAction.MANAGE_USERS, false).isAllowed)

        val student = account("uid_st", "st@sal.pe", UserRole.STUDENT.name, AccountStatus.ACTIVE.name)
        val sSnap = snapshot(student)
        assertTrue(ActiveSessionGuard.authorize(sSnap, SessionAction.STUDENT_VIEW_OWN_FEES, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(sSnap, SessionAction.TEACHER_RECORD_ATTENDANCE, false).isAllowed)

        val guest = account("uid_g", "g@sal.pe", UserRole.GUEST.name, AccountStatus.ACTIVE.name)
        val gSnap = snapshot(guest)
        assertTrue(ActiveSessionGuard.authorize(gSnap, SessionAction.UPDATE_OWN_PROFILE, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(gSnap, SessionAction.STUDENT_VIEW_OWN_PROFILE, false).isAllowed)
    }

    @Test
    fun scenario19_parentRoleBoundariesAndPortalDestination() {
        val parent = account("uid_p", "parent@sal.pe", UserRole.PARENT.name, AccountStatus.ACTIVE.name)
        val pSnap = snapshot(parent)
        assertTrue(ActiveSessionGuard.authorize(pSnap, SessionAction.UPDATE_OWN_PROFILE, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(pSnap, SessionAction.ACCESS_ADMIN_TOOLS, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(pSnap, SessionAction.TEACHER_RECORD_ATTENDANCE, false).isAllowed)
        assertFalse(ActiveSessionGuard.authorize(pSnap, SessionAction.STUDENT_VIEW_OWN_FEES, false).isAllowed)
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
    fun scenario20_classifierDistinguishesAppCheckSessionExpiredAndPermissionDenied() {
        val sessionExpired = SalErrorClassifier.classify(
            FirebaseFirestoreException("Session token expired", FirebaseFirestoreException.Code.UNAUTHENTICATED),
            subject = "perfil"
        )
        assertEquals(SalErrorKind.SESSION_EXPIRED, sessionExpired.kind)

        val playIntegrityFail = SalErrorClassifier.classify(
            IllegalStateException("Play Integrity / reCAPTCHA verification rejected"),
            subject = "invitaciones"
        )
        assertEquals(SalErrorKind.APP_CHECK_FAILED, playIntegrityFail.kind)

        val checkPerm = SalErrorClassifier.classify("Check Permission Denied", subject = "invitación de usuario")
        assertEquals(SalErrorKind.APP_CHECK_FAILED, checkPerm.kind)

        val rbacDenied = SalErrorClassifier.classify(
            FirebaseFirestoreException("PERMISSION_DENIED: Missing or insufficient permissions.", FirebaseFirestoreException.Code.PERMISSION_DENIED),
            subject = "invitaciones de usuario"
        )
        assertEquals(SalErrorKind.PERMISSION_DENIED, rbacDenied.kind)
    }

    @Test
    fun scenario21_superAdminCaseInsensitiveEmailAndActiveRoleCheckForSessionManagement() {
        val upperEmailSuper = account(
            uid = "uid_upper",
            email = "DIRECTOR.LAMBAYEQUE@SAL.PE",
            role = " super_admin ",
            status = " activo "
        )
        assertTrue(upperEmailSuper.isActiveSuperAdmin)
        assertTrue(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = upperEmailSuper.email,
                emailVerified = true,
                status = upperEmailSuper.parsedStatus,
                role = upperEmailSuper.parsedRole
            )
        )
        val decision = ActiveSessionGuard.authorize(
            snapshot(upperEmailSuper, authEmail = "director.lambayeque@sal.pe"),
            SessionAction.MANAGE_SUPER_ADMIN_ONLY,
            false
        )
        assertTrue(decision.isAllowed)
    }

    @Test
    fun scenario22_rememberedSuperAdminSwitchToStudentIsolatesPrivilegeImmediately() = runBlocking {
        val savedSuper = SavedAccountRecord("uid_sa2", "sa2@sal.pe", "Super Dos", UserRole.SUPER_ADMIN.name, "google.com", 1000L)
        val savedStudent = SavedAccountRecord("uid_stu2", "stu2@sal.pe", "Alumno Dos", UserRole.STUDENT.name, "password", 2000L)
        store.upsertSavedAccount(savedSuper, isSuperAdminActive = true)
        store.upsertSavedAccount(savedStudent, isSuperAdminActive = false)
        assertEquals(2, store.savedAccounts.first().size)

        // Active session switches to STUDENT while SUPER_ADMIN remains in savedAccounts
        val activeStudent = account("uid_stu2", "stu2@sal.pe", UserRole.STUDENT.name, AccountStatus.ACTIVE.name)
        val studentSnap = snapshot(activeStudent)
        assertEquals("ROLE_DENIED", (ActiveSessionGuard.authorize(studentSnap, SessionAction.ACCESS_ADMIN_TOOLS, false) as SessionAuthDecision.Denied).code)
        assertEquals("ROLE_DENIED", (ActiveSessionGuard.authorize(studentSnap, SessionAction.CREATE_INVITE, false) as SessionAuthDecision.Denied).code)
        assertEquals("ROLE_DENIED", (ActiveSessionGuard.authorize(studentSnap, SessionAction.MANAGE_SUPER_ADMIN_ONLY, false) as SessionAuthDecision.Denied).code)

        // Only when active session is actually SUPER_ADMIN with matching UID does authority resume
        val activeSuper = account("uid_sa2", "sa2@sal.pe", UserRole.SUPER_ADMIN.name, AccountStatus.ACTIVE.name)
        assertTrue(ActiveSessionGuard.authorize(snapshot(activeSuper), SessionAction.MANAGE_SUPER_ADMIN_ONLY, false).isAllowed)
    }
}
