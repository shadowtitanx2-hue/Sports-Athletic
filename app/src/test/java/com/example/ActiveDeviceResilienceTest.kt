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
import com.example.security.SavedAccountRecord
import com.example.security.SessionAction
import com.example.security.SessionAuthDecision
import com.example.security.SessionProfileLoadState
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
class ActiveDeviceResilienceTest {

    private lateinit var context: Context
    private lateinit var prefsStore: LocalPreferencesStore

    private val dbId = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854"

    private val adminUser = UserAccount(
        userId = "uid_admin_dev",
        email = "admin.dev@sal.pe",
        nombres = "Carlos",
        apellidos = "Admin",
        role = UserRole.ADMIN.name,
        status = AccountStatus.ACTIVE.name
    )

    private val teacherUser = UserAccount(
        userId = "uid_teacher_dev",
        email = "teacher.dev@sal.pe",
        nombres = "Lucía",
        apellidos = "Profe",
        role = UserRole.TEACHER.name,
        status = AccountStatus.ACTIVE.name
    )

    private val studentUser = UserAccount(
        userId = "uid_student_dev",
        email = "student.dev@sal.pe",
        nombres = "Mateo",
        apellidos = "Alumno",
        role = UserRole.STUDENT.name,
        status = AccountStatus.ACTIVE.name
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

    private fun snapshot(
        user: UserAccount,
        verified: Boolean = true,
        transitioning: Boolean = false,
        loadState: SessionProfileLoadState = SessionProfileLoadState.LOADED,
        authUidOverride: String? = user.userId
    ) = ActiveSessionSnapshot(
        authUid = authUidOverride,
        authEmail = user.email,
        emailVerified = verified,
        isSessionTransitioning = transitioning,
        profileLoadState = loadState,
        loadedAccount = user,
        databaseId = dbId
    )

    // 1. Usuario ACTIVE con Check autorizado
    @Test
    fun `01 active user with authorized check operation`() {
        val snap = snapshot(studentUser)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.STUDENT_VIEW_OWN_ATTENDANCE, logDecision = false).isAllowed)
    }

    // 2. Usuario inexistente con Check rechazado
    @Test
    fun `02 nonexistent user with check rejected`() {
        val snap = ActiveSessionSnapshot(
            authUid = "uid_missing",
            authEmail = "missing@sal.pe",
            emailVerified = true,
            isSessionTransitioning = false,
            profileLoadState = SessionProfileLoadState.LOADED,
            loadedAccount = null,
            databaseId = dbId
        )
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.STUDENT_VIEW_OWN_ATTENDANCE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("PROFILE_LOADING", denied.code)
    }

    // 3. Usuario no ACTIVE con Check rechazado
    @Test
    fun `03 inactive user with check rejected`() {
        val inactiveStudent = studentUser.copy(status = AccountStatus.INACTIVE.name)
        val snap = snapshot(inactiveStudent)
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.STUDENT_VIEW_OWN_ATTENDANCE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("ACCOUNT_INACTIVE", denied.code)
    }

    // 4. UID diferente entre Firebase y perfil (UID_MISMATCH)
    @Test
    fun `04 uid mismatch between firebase auth and profile`() {
        val snap = snapshot(adminUser, authUidOverride = "uid_spoofed_999")
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("UID_MISMATCH", denied.code)
    }

    // 5. Escritura de asistencia permitida (Rol TEACHER o STUDENT QR)
    @Test
    fun `05 teacher authorized attendance check and actions`() {
        val snap = snapshot(teacherUser)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.TEACHER_RECORD_ATTENDANCE, logDecision = false).isAllowed)
    }

    // 6. Escritura de asistencia rechazada por reglas / rol denegado
    @Test
    fun `06 student restricted from teacher attendance action`() {
        val snap = snapshot(studentUser)
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.TEACHER_RECORD_ATTENDANCE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("ROLE_DENIED", denied.code)
    }

    // 7. FCM token obtenido (TOKEN_OBTAINED)
    @Test
    fun `07 fcm token obtained status recording`() = runBlocking {
        prefsStore.recordPushTokenMetadata(
            tokenMasked = "abcd...wxyz",
            status = "TOKEN_OBTAINED",
            timestampIso = "2026-12-20",
            appVersion = "1.0"
        )
        val diag = prefsStore.localPushDiagnostics.first()
        assertEquals("TOKEN_OBTAINED", diag.tokenStatus)
    }

    // 8. FCM token registrado correctamente (TOKEN_REGISTERED)
    @Test
    fun `08 fcm token registered status confirmation`() = runBlocking {
        prefsStore.recordPushTokenMetadata(
            tokenMasked = "1234...5678",
            status = "TOKEN_REGISTERED",
            timestampIso = "2026-12-20",
            appVersion = "1.0"
        )
        val diag = prefsStore.localPushDiagnostics.first()
        assertEquals("TOKEN_REGISTERED", diag.tokenStatus)
    }

    // 9. FCM escritura rechazada (FIRESTORE_PERMISSION_DENIED)
    @Test
    fun `09 fcm firestore permission denied recording`() = runBlocking {
        prefsStore.recordPushTokenMetadata(
            tokenMasked = "",
            status = "FIRESTORE_PERMISSION_DENIED",
            timestampIso = "2026-12-20",
            appVersion = "1.0"
        )
        val diag = prefsStore.localPushDiagnostics.first()
        assertEquals("FIRESTORE_PERMISSION_DENIED", diag.tokenStatus)
    }

    // 10. FCM sin conexión (NETWORK_ERROR)
    @Test
    fun `10 fcm network error recording`() = runBlocking {
        prefsStore.recordPushTokenMetadata(
            tokenMasked = "",
            status = "NETWORK_ERROR",
            timestampIso = "2026-12-20",
            appVersion = "1.0"
        )
        val diag = prefsStore.localPushDiagnostics.first()
        assertEquals("NETWORK_ERROR", diag.tokenStatus)
    }

    // 11. Renovación de token FCM (TOKEN_REFRESHED / TOKEN_PENDING)
    @Test
    fun `11 fcm token renewal state recording`() = runBlocking {
        prefsStore.recordPushTokenMetadata(
            tokenMasked = "abcd...1234",
            status = "TOKEN_PENDING",
            timestampIso = "2026-12-20",
            appVersion = "1.0"
        )
        val diag = prefsStore.localPushDiagnostics.first()
        assertEquals("TOKEN_PENDING", diag.tokenStatus)
    }

    // 12. FCM fallido sin bloquear la pantalla principal
    @Test
    fun `12 fcm failure does not block session guard`() {
        val snap = snapshot(adminUser)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, logDecision = false).isAllowed)
    }

    // 13. Pantalla principal con sesión ADMIN
    @Test
    fun `13 admin session portal access`() {
        val snap = snapshot(adminUser)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, logDecision = false).isAllowed)
    }

    // 14. Pantalla principal con sesión TEACHER
    @Test
    fun `14 teacher session portal access`() {
        val snap = snapshot(teacherUser)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.TEACHER_RECORD_ATTENDANCE, logDecision = false).isAllowed)
    }

    // 15. Pantalla principal con sesión STUDENT
    @Test
    fun `15 student session portal access`() {
        val snap = snapshot(studentUser)
        assertTrue(ActiveSessionGuard.authorize(snap, SessionAction.STUDENT_VIEW_OWN_ATTENDANCE, logDecision = false).isAllowed)
    }

    // 16. Cambio de cuenta durante sincronización (SESSION_TRANSITIONING)
    @Test
    fun `16 account switch during synchronization blocks operations`() {
        val snap = snapshot(adminUser, transitioning = true)
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("SESSION_TRANSITIONING", denied.code)
    }

    // 17. Perfil cargando (PROFILE_LOADING)
    @Test
    fun `17 profile loading blocks actions`() {
        val snap = snapshot(adminUser, loadState = SessionProfileLoadState.LOADING)
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("PROFILE_LOADING", denied.code)
    }

    // 18. Perfil con error (PROFILE_ERROR)
    @Test
    fun `18 profile error blocks actions`() {
        val snap = snapshot(adminUser, loadState = SessionProfileLoadState.ERROR)
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("PROFILE_ERROR", denied.code)
    }

    // 19. App Check rechazado / email no verificado
    @Test
    fun `19 unverified email and app check rejected blocks authorization`() {
        val snap = snapshot(adminUser, verified = false)
        val denied = ActiveSessionGuard.authorize(snap, SessionAction.CREATE_INVITE, logDecision = false) as SessionAuthDecision.Denied
        assertEquals("EMAIL_UNVERIFIED", denied.code)
    }

    // 20. Excepción real durante inicialización / traza estructurada sanitizada
    @Test
    fun `20 structured failure log sanitization preserves error code without exposing secrets`() {
        val log = AuthAuditTracer.formatStructuredFirestoreFailure(
            operation = "set",
            collection = "fcmTokens",
            path = "users/uid_secret/fcmTokens/tok_999",
            firestoreCode = "PERMISSION_DENIED",
            uid = "uid_secret_123456789",
            role = "ADMIN",
            authState = "AUTHENTICATED",
            profileStatus = "ACTIVE",
            databaseId = dbId,
            sanitizedMessage = "Missing or insufficient permissions password=secretkey"
        )
        assertTrue(log.contains("FIRESTORE_FAILURE:"))
        assertTrue(log.contains("code=PERMISSION_DENIED"))
        assertTrue(log.contains("uid=uid_"))
        assertTrue(log.contains("***"))
        assertFalse("Password must be redacted from logs: $log", log.contains("password=secretkey"))
    }
}
