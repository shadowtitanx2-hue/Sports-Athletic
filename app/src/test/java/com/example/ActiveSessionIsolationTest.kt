package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPreferencesStore
import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.ActiveSessionGuard
import com.example.security.ActiveSessionSnapshot
import com.example.security.AuthAuditTracer
import com.example.security.AuthSecurityHelpers
import com.example.security.PortalDestination
import com.example.security.SavedAccountRecord
import com.example.security.SessionAction
import com.example.security.SessionAuthDecision
import com.example.security.SessionProfileLoadState
import com.example.security.isAuthorizedSuperAdminSession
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ActiveSessionIsolationTest {

    private lateinit var context: Context
    private lateinit var prefsStore: LocalPreferencesStore

    private val dbId = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854"

    private val adminProfile = UserAccount(
        userId = "uid_admin_001",
        email = "admin@sal.pe",
        nombres = "Carlos",
        apellidos = "Administrador",
        role = UserRole.ADMIN.name,
        status = AccountStatus.ACTIVE.name
    )

    private val teacherProfile = UserAccount(
        userId = "uid_teacher_002",
        email = "profe@sal.pe",
        nombres = "Lucía",
        apellidos = "Entrenadora",
        role = UserRole.TEACHER.name,
        status = AccountStatus.ACTIVE.name
    )

    private val studentProfile = UserAccount(
        userId = "uid_student_003",
        email = "alumno@sal.pe",
        nombres = "Mateo",
        apellidos = "Deportista",
        role = UserRole.STUDENT.name,
        status = AccountStatus.ACTIVE.name
    )

    private val superAdminEmail = "eltails9000@gmail.com"

    private val adminActions = listOf(
        SessionAction.CREATE_INVITE,
        SessionAction.MANAGE_USERS,
        SessionAction.MANAGE_GROUPS,
        SessionAction.MANAGE_TEACHERS_STUDENTS,
        SessionAction.MANAGE_ATTENDANCE_ADMIN,
        SessionAction.MANAGE_PAYMENTS_SETTINGS,
        SessionAction.PUBLISH_ANNOUNCEMENT_ADMIN,
        SessionAction.ACCESS_ADMIN_TOOLS,
        SessionAction.MANAGE_ADMIN_CODES,
        SessionAction.VIEW_AUDIT_LOGS
    )

    private val teacherActions = listOf(
        SessionAction.TEACHER_VIEW_ASSIGNED_GROUPS,
        SessionAction.TEACHER_RECORD_ATTENDANCE,
        SessionAction.TEACHER_MANAGE_TRAINING_PLANS,
        SessionAction.TEACHER_PUBLISH_GROUP_NOTICE
    )

    private val studentActions = listOf(
        SessionAction.STUDENT_VIEW_OWN_PROFILE,
        SessionAction.STUDENT_VIEW_OWN_ATTENDANCE,
        SessionAction.STUDENT_VIEW_OWN_FEES
    )

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        prefsStore = LocalPreferencesStore(context)
        prefsStore.clearAllSavedAccounts()
    }

    @After
    fun tearDown() = runBlocking {
        prefsStore.clearAllSavedAccounts()
        AuthAuditTracer.clearSessionContext()
    }

    private fun savedRecord(account: UserAccount, epochMs: Long): SavedAccountRecord =
        SavedAccountRecord(
            uid = account.userId,
            email = account.email,
            displayName = account.fullName,
            role = account.role,
            providerId = "password",
            lastActiveEpochMs = epochMs
        )

    private fun activeSnapshot(
        account: UserAccount,
        emailVerified: Boolean = true,
        transitioning: Boolean = false,
        loadState: SessionProfileLoadState = SessionProfileLoadState.LOADED,
        authUidOverride: String? = account.userId,
        authEmailOverride: String? = account.email
    ): ActiveSessionSnapshot = ActiveSessionSnapshot(
        authUid = authUidOverride,
        authEmail = authEmailOverride,
        emailVerified = emailVerified,
        isSessionTransitioning = transitioning,
        profileLoadState = loadState,
        loadedAccount = account,
        databaseId = dbId
    )

    private fun assertDenied(
        decision: SessionAuthDecision,
        expectedCode: String
    ) {
        assertFalse("Expected DENIED($expectedCode) but got $decision", decision.isAllowed)
        val denied = decision as SessionAuthDecision.Denied
        assertEquals(expectedCode, denied.code)
    }

    // 1. ADMIN activo con TEACHER y STUDENT guardadas -> acciones administrativas permitidas
    @Test
    fun `01 admin active with teacher and student saved allows admin actions`() = runBlocking {
        prefsStore.upsertSavedAccount(savedRecord(adminProfile, 3_000L))
        prefsStore.upsertSavedAccount(savedRecord(teacherProfile, 2_000L))
        prefsStore.upsertSavedAccount(savedRecord(studentProfile, 1_000L))
        assertEquals(3, prefsStore.savedAccounts.first().size)

        val snapshot = activeSnapshot(adminProfile)
        adminActions.forEach { action ->
            val decision = ActiveSessionGuard.authorize(snapshot, action, logDecision = false)
            assertTrue("ADMIN should be allowed $action", decision.isAllowed)
        }
        assertDenied(
            ActiveSessionGuard.authorize(snapshot, SessionAction.MANAGE_SUPER_ADMIN_ONLY, logDecision = false),
            "ROLE_DENIED"
        )
        assertEquals(
            PortalDestination.ADMIN_DASHBOARD,
            AuthSecurityHelpers.resolveAuthorizedDestination(adminProfile, emailVerified = true)
        )
    }

    // 2. TEACHER activo con ADMIN y STUDENT guardadas -> sin permisos administrativos
    @Test
    fun `02 teacher active with admin and student saved denies admin permissions`() = runBlocking {
        prefsStore.upsertSavedAccount(savedRecord(adminProfile, 3_000L))
        prefsStore.upsertSavedAccount(savedRecord(teacherProfile, 2_000L))
        prefsStore.upsertSavedAccount(savedRecord(studentProfile, 1_000L))

        val snapshot = activeSnapshot(teacherProfile)
        adminActions.forEach { action ->
            assertDenied(
                ActiveSessionGuard.authorize(snapshot, action, logDecision = false),
                "ROLE_DENIED"
            )
        }
        teacherActions.forEach { action ->
            assertTrue(
                "TEACHER should be allowed $action",
                ActiveSessionGuard.authorize(snapshot, action, logDecision = false).isAllowed
            )
        }
        assertDenied(
            ActiveSessionGuard.authorize(snapshot, SessionAction.MANAGE_SUPER_ADMIN_ONLY, logDecision = false),
            "ROLE_DENIED"
        )
        assertEquals(
            PortalDestination.TEACHER_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(teacherProfile, emailVerified = true)
        )
    }

    // 3. STUDENT activo con ADMIN y TEACHER guardadas -> sin permisos de ADMIN ni TEACHER
    @Test
    fun `03 student active with admin and teacher saved denies admin and teacher permissions`() = runBlocking {
        prefsStore.upsertSavedAccount(savedRecord(adminProfile, 3_000L))
        prefsStore.upsertSavedAccount(savedRecord(teacherProfile, 2_000L))
        prefsStore.upsertSavedAccount(savedRecord(studentProfile, 1_000L))

        val snapshot = activeSnapshot(studentProfile)
        (adminActions + teacherActions + listOf(SessionAction.MANAGE_SUPER_ADMIN_ONLY)).forEach { action ->
            assertDenied(
                ActiveSessionGuard.authorize(snapshot, action, logDecision = false),
                "ROLE_DENIED"
            )
        }
        studentActions.forEach { action ->
            assertTrue(
                "STUDENT should be allowed $action",
                ActiveSessionGuard.authorize(snapshot, action, logDecision = false).isAllowed
            )
        }
        assertEquals(
            PortalDestination.STUDENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(studentProfile, emailVerified = true)
        )
    }

    // 4. Cambio ADMIN -> STUDENT: los permisos ADMIN desaparecen inmediatamente
    @Test
    fun `04 switching admin to student clears admin permissions immediately`() {
        // Before switch: ADMIN allowed
        assertTrue(
            ActiveSessionGuard.authorize(
                activeSnapshot(adminProfile),
                SessionAction.CREATE_INVITE,
                logDecision = false
            ).isAllowed
        )

        // During switch: transitioning flag blocks even stale admin profile
        val transitioningSnapshot = activeSnapshot(adminProfile, transitioning = true)
        assertDenied(
            ActiveSessionGuard.authorize(transitioningSnapshot, SessionAction.CREATE_INVITE, logDecision = false),
            "SESSION_TRANSITIONING"
        )

        // After switch with old cached admin profile while FirebaseAuth already points to student UID
        val staleProfileSnapshot = activeSnapshot(
            account = adminProfile,
            authUidOverride = studentProfile.userId,
            authEmailOverride = studentProfile.email
        )
        assertDenied(
            ActiveSessionGuard.authorize(staleProfileSnapshot, SessionAction.CREATE_INVITE, logDecision = false),
            "UID_MISMATCH"
        )

        // After student profile confirms: admin denied, student allowed
        val finalStudentSnapshot = activeSnapshot(studentProfile)
        adminActions.forEach { action ->
            assertDenied(
                ActiveSessionGuard.authorize(finalStudentSnapshot, action, logDecision = false),
                "ROLE_DENIED"
            )
        }
        assertTrue(
            ActiveSessionGuard.authorize(
                finalStudentSnapshot,
                SessionAction.STUDENT_VIEW_OWN_PROFILE,
                logDecision = false
            ).isAllowed
        )
    }

    // 5. Cambio STUDENT -> ADMIN: los permisos ADMIN se cargan limpiamente
    @Test
    fun `05 switching student to admin loads admin permissions cleanly`() {
        val initialStudent = activeSnapshot(studentProfile)
        assertDenied(
            ActiveSessionGuard.authorize(initialStudent, SessionAction.MANAGE_USERS, logDecision = false),
            "ROLE_DENIED"
        )

        val transitioning = activeSnapshot(studentProfile, transitioning = true)
        assertDenied(
            ActiveSessionGuard.authorize(transitioning, SessionAction.MANAGE_USERS, logDecision = false),
            "SESSION_TRANSITIONING"
        )

        val loadingNewProfile = ActiveSessionSnapshot(
            authUid = adminProfile.userId,
            authEmail = adminProfile.email,
            emailVerified = true,
            isSessionTransitioning = false,
            profileLoadState = SessionProfileLoadState.LOADING,
            loadedAccount = null,
            databaseId = dbId
        )
        assertDenied(
            ActiveSessionGuard.authorize(loadingNewProfile, SessionAction.MANAGE_USERS, logDecision = false),
            "PROFILE_LOADING"
        )

        val confirmedAdmin = activeSnapshot(adminProfile)
        adminActions.forEach { action ->
            assertTrue(
                "New ADMIN session should be allowed $action",
                ActiveSessionGuard.authorize(confirmedAdmin, action, logDecision = false).isAllowed
            )
        }
    }

    // 6. Perfil cargando / idle / error -> ninguna operación protegida se ejecuta antes de confirmación
    @Test
    fun `06 profile loading idle or error blocks protected operations`() {
        val idle = activeSnapshot(adminProfile, loadState = SessionProfileLoadState.IDLE)
        val loading = activeSnapshot(adminProfile, loadState = SessionProfileLoadState.LOADING)
        val nullLoaded = ActiveSessionSnapshot(
            authUid = adminProfile.userId,
            authEmail = adminProfile.email,
            emailVerified = true,
            isSessionTransitioning = false,
            profileLoadState = SessionProfileLoadState.LOADED,
            loadedAccount = null,
            databaseId = dbId
        )
        val error = activeSnapshot(adminProfile, loadState = SessionProfileLoadState.ERROR)

        listOf(SessionAction.CREATE_INVITE, SessionAction.TEACHER_RECORD_ATTENDANCE, SessionAction.STUDENT_VIEW_OWN_PROFILE).forEach { action ->
            assertDenied(ActiveSessionGuard.authorize(idle, action, logDecision = false), "PROFILE_LOADING")
            assertDenied(ActiveSessionGuard.authorize(loading, action, logDecision = false), "PROFILE_LOADING")
            assertDenied(ActiveSessionGuard.authorize(nullLoaded, action, logDecision = false), "PROFILE_LOADING")
            assertDenied(ActiveSessionGuard.authorize(error, action, logDecision = false), "PROFILE_ERROR")
        }
    }

    // 7. Perfil en caché de otro UID -> rechazado con UID_MISMATCH
    @Test
    fun `07 cached profile from another uid is rejected`() {
        val mismatched = activeSnapshot(
            account = adminProfile,
            authUidOverride = studentProfile.userId,
            authEmailOverride = studentProfile.email
        )
        assertDenied(
            ActiveSessionGuard.authorize(mismatched, SessionAction.CREATE_INVITE, logDecision = false),
            "UID_MISMATCH"
        )
        assertDenied(
            ActiveSessionGuard.authorize(mismatched, SessionAction.UPDATE_OWN_PROFILE, logDecision = false),
            "UID_MISMATCH"
        )
        val vmSrc = resolveRepoFile("app/src/main/java/com/example/viewmodel/AuthGateViewModel.kt").readText()
        assertTrue(vmSrc.contains("loaded.userId.trim() != firebaseUser.uid.trim()"))
        assertTrue(vmSrc.contains("st.data.userId.trim() != firebaseUser.uid.trim()"))
    }

    // 8. Sesión cerrada -> ninguna operación protegida permitida
    @Test
    fun `08 signed out session denies all protected operations`() {
        val signedOut = activeSnapshot(
            account = adminProfile,
            authUidOverride = null,
            authEmailOverride = null
        )
        (adminActions + teacherActions + studentActions + listOf(SessionAction.UPDATE_OWN_PROFILE, SessionAction.MANAGE_SUPER_ADMIN_ONLY)).forEach { action ->
            assertDenied(
                ActiveSessionGuard.authorize(signedOut, action, logDecision = false),
                "SIGNED_OUT"
            )
        }
    }

    // 9. Múltiples cuentas guardadas (incluida eltails9000@gmail.com) -> cero efecto en permisos
    @Test
    fun `09 multiple saved accounts including super admin never affect active session permissions`() = runBlocking {
        val savedSuper = SavedAccountRecord(
            uid = "uid_super_999",
            email = superAdminEmail,
            displayName = "Super Admin",
            role = UserRole.SUPER_ADMIN.name,
            providerId = "google.com",
            lastActiveEpochMs = 4_000L
        )
        prefsStore.upsertSavedAccount(savedSuper, isSuperAdminActive = true)
        prefsStore.upsertSavedAccount(savedRecord(adminProfile, 3_000L), isSuperAdminActive = true)
        prefsStore.upsertSavedAccount(savedRecord(teacherProfile, 2_000L), isSuperAdminActive = true)
        prefsStore.upsertSavedAccount(savedRecord(studentProfile, 1_000L), isSuperAdminActive = true)
        assertEquals(4, prefsStore.savedAccounts.first().size)

        // Active student must NOT inherit SUPER_ADMIN or ADMIN privileges from DataStore
        val studentSnap = activeSnapshot(studentProfile)
        assertDenied(
            ActiveSessionGuard.authorize(studentSnap, SessionAction.MANAGE_SUPER_ADMIN_ONLY, logDecision = false),
            "ROLE_DENIED"
        )
        assertDenied(
            ActiveSessionGuard.authorize(studentSnap, SessionAction.CREATE_INVITE, logDecision = false),
            "ROLE_DENIED"
        )
        assertFalse(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = studentProfile.email,
                emailVerified = true,
                status = studentProfile.parsedStatus,
                role = studentProfile.parsedRole
            )
        )
        // ActiveSessionSnapshot itself structurally cannot accept saved accounts
        val snapshotFields = ActiveSessionSnapshot::class.java.declaredFields.map { it.name.lowercase() }
        assertTrue(snapshotFields.none { it.contains("saved") || it.contains("remembered") })
    }

    // 10. Cuenta sin autorización institucional -> sin privilegios por correo ni metadata local
    @Test
    fun `10 unauthorized account cannot gain privileges via email or local metadata`() {
        val superEmailDowngradedToStudent = UserAccount(
            userId = "uid_spoof_1",
            email = superAdminEmail,
            nombres = "Cuenta",
            apellidos = "Limitada",
            role = UserRole.STUDENT.name,
            status = AccountStatus.ACTIVE.name
        )
        val superEmailGuest = superEmailDowngradedToStudent.copy(
            userId = "uid_spoof_2",
            role = UserRole.GUEST.name
        )
        val inactiveAdmin = adminProfile.copy(status = AccountStatus.INACTIVE.name)
        val suspendedAdmin = adminProfile.copy(status = AccountStatus.SUSPENDED.name)

        // Even with eltails9000@gmail.com, explicit STUDENT/GUEST role must NOT elevate
        assertEquals(
            PortalDestination.STUDENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(superEmailDowngradedToStudent, emailVerified = true)
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(superEmailGuest, emailVerified = true)
        )
        assertDenied(
            ActiveSessionGuard.authorize(activeSnapshot(superEmailDowngradedToStudent), SessionAction.MANAGE_SUPER_ADMIN_ONLY, logDecision = false),
            "ROLE_DENIED"
        )
        assertDenied(
            ActiveSessionGuard.authorize(activeSnapshot(superEmailDowngradedToStudent), SessionAction.CREATE_INVITE, logDecision = false),
            "ROLE_DENIED"
        )
        assertDenied(
            ActiveSessionGuard.authorize(activeSnapshot(inactiveAdmin), SessionAction.CREATE_INVITE, logDecision = false),
            "ACCOUNT_INACTIVE"
        )
        assertDenied(
            ActiveSessionGuard.authorize(activeSnapshot(suspendedAdmin), SessionAction.CREATE_INVITE, logDecision = false),
            "ACCOUNT_SUSPENDED"
        )
        assertDenied(
            ActiveSessionGuard.authorize(activeSnapshot(adminProfile, emailVerified = false), SessionAction.CREATE_INVITE, logDecision = false),
            "EMAIL_UNVERIFIED"
        )
    }

    @Test
    fun `diagnostic authorization log format includes required fields and sanitizes secrets`() {
        val log = AuthAuditTracer.formatAuthorizationDecision(
            action = SessionAction.CREATE_INVITE.name,
            allowed = false,
            code = "ROLE_DENIED",
            uid = "uid_123456789abcdef",
            role = UserRole.STUDENT.name,
            accountStatus = AccountStatus.ACTIVE.name,
            authState = "AUTHENTICATED",
            profileLoadState = SessionProfileLoadState.LOADED.name,
            databaseId = dbId,
            reason = "Denegado para usuario admin@sal.pe token=secret123"
        )
        assertTrue(log.contains("AUTH_DECISION:"))
        assertTrue(log.contains("op=CREATE_INVITE"))
        assertTrue(log.contains("decision=DENIED"))
        assertTrue(log.contains("code=ROLE_DENIED"))
        assertTrue(log.contains("uid=uid_"))
        assertTrue(log.contains("***"))
        assertTrue(log.contains("role=STUDENT"))
        assertTrue(log.contains("status=ACTIVE"))
        assertTrue(log.contains("authState=AUTHENTICATED"))
        assertTrue(log.contains("profileState=LOADED"))
        assertTrue(log.contains("db=$dbId"))
        assertTrue(log.contains("reason="))
        assertFalse("Email should be redacted from logs: $log", log.contains("admin@sal.pe"))
        assertFalse("Full UID should not leak into logs: $log", log.contains("uid_123456789abcdef"))
    }

    private fun resolveRepoFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        error("Could not locate $relativePath from ${File(".").absolutePath}")
    }
}
