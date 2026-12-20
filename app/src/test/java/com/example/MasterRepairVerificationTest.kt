package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPreferencesStore
import com.example.data.PublicAppStatusFailureKind
import com.example.data.PublicAppStatusResult
import com.example.data.PublicAppStatusState
import com.example.model.AccountStatus
import com.example.model.UserRole
import com.example.security.AUTHORIZED_SUPER_ADMIN_EMAIL
import com.example.security.AuthAuditTracer
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.MAX_SUPER_ADMIN_SAVED_ACCOUNTS
import com.example.security.SavedAccountRecord
import com.example.security.SavedAccountsCodec
import com.example.security.isAuthorizedSuperAdminSession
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
class MasterRepairVerificationTest {

    private lateinit var context: Context
    private lateinit var store: LocalPreferencesStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = LocalPreferencesStore(context)
        runBlocking { store.clearAllSavedAccounts() }
    }

    @After
    fun tearDown() {
        runBlocking { store.clearAllSavedAccounts() }
    }

    @Test
    fun isAuthorizedSuperAdminSession_requiresAllFiveLiveConditions() {
        assertTrue(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = "  ELTAILS9000@GMAIL.COM ",
                emailVerified = true,
                status = AccountStatus.ACTIVE,
                role = UserRole.SUPER_ADMIN
            )
        )
        assertFalse(
            isAuthorizedSuperAdminSession(
                isSignedIn = false,
                email = AUTHORIZED_SUPER_ADMIN_EMAIL,
                emailVerified = true,
                status = AccountStatus.ACTIVE,
                role = UserRole.SUPER_ADMIN
            )
        )
        assertFalse(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = AUTHORIZED_SUPER_ADMIN_EMAIL,
                emailVerified = false,
                status = AccountStatus.ACTIVE,
                role = UserRole.SUPER_ADMIN
            )
        )
        assertTrue(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = "director.institucional@sal.pe",
                emailVerified = true,
                status = AccountStatus.ACTIVE,
                role = UserRole.SUPER_ADMIN
            )
        )
        assertFalse(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = "   ",
                emailVerified = true,
                status = AccountStatus.ACTIVE,
                role = UserRole.SUPER_ADMIN
            )
        )
        assertFalse(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = AUTHORIZED_SUPER_ADMIN_EMAIL,
                emailVerified = true,
                status = AccountStatus.SUSPENDED,
                role = UserRole.SUPER_ADMIN
            )
        )
        assertFalse(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = AUTHORIZED_SUPER_ADMIN_EMAIL,
                emailVerified = true,
                status = AccountStatus.ACTIVE,
                role = UserRole.ADMIN
            )
        )
        assertFalse(
            isAuthorizedSuperAdminSession(
                isSignedIn = true,
                email = AUTHORIZED_SUPER_ADMIN_EMAIL,
                emailVerified = true,
                status = AccountStatus.ACTIVE,
                role = UserRole.TEACHER
            )
        )
    }

    @Test
    fun savedAccountsCodec_enforcesThreeForStandardAndPreservesExtendedForSuperAdmin() {
        val accounts = (1..5).map { idx ->
            SavedAccountRecord(
                uid = "uid_$idx",
                email = "user$idx@sal.pe",
                displayName = "Usuario $idx",
                role = UserRole.STUDENT.name,
                lastActiveEpochMs = idx * 1_000L
            )
        }
        val encodedExtended = SavedAccountsCodec.encode(accounts, isSuperAdminActive = true)
        assertEquals(MAX_SAVED_ACCOUNTS, SavedAccountsCodec.decode(encodedExtended, isSuperAdminActive = false).size)
        assertEquals(5, SavedAccountsCodec.decode(encodedExtended, isSuperAdminActive = true).size)
        assertEquals(5, SavedAccountsCodec.decodePreservingExtended(encodedExtended).size)

        val three = accounts.take(3)
        assertFalse(SavedAccountsCodec.canAddAccount(three, candidateEmail = "new@sal.pe", isSuperAdminActive = false))
        assertTrue(SavedAccountsCodec.canAddAccount(three, candidateEmail = "new@sal.pe", isSuperAdminActive = true))
        assertTrue(SavedAccountsCodec.upsertAccount(three, accounts[3], isSuperAdminActive = false).isFailure)
        assertTrue(SavedAccountsCodec.upsertAccount(three, accounts[3], isSuperAdminActive = true).isSuccess)
        assertEquals(200, MAX_SUPER_ADMIN_SAVED_ACCOUNTS)
    }

    @Test
    fun localPreferencesStore_preservesExtendedAccountsAcrossNonSuperSwitchAndBlocksNewSlots() = runBlocking {
        val accounts = (1..4).map { idx ->
            SavedAccountRecord(
                uid = "sa_uid_$idx",
                email = "acc$idx@sal.pe",
                displayName = "Cuenta $idx",
                role = if (idx == 1) UserRole.SUPER_ADMIN.name else UserRole.TEACHER.name,
                lastActiveEpochMs = idx * 1_000L
            )
        }
        accounts.forEach { acc ->
            assertTrue(store.upsertSavedAccount(acc, isSuperAdminActive = true).isSuccess)
        }
        assertEquals(4, store.savedAccounts.first().size)

        // Switching to a remembered non-SUPER_ADMIN must NOT truncate existing entries
        val updated = store.updateSavedAccountIfPresent(
            accounts[1].copy(displayName = "Cuenta 2 Actualizada"),
            isSuperAdminActive = false
        )
        assertEquals(4, updated.size)
        assertEquals(4, store.savedAccounts.first().size)

        // Non-SUPER_ADMIN must still be blocked from adding a 5th new account
        val fifth = SavedAccountRecord(
            uid = "sa_uid_5",
            email = "acc5@sal.pe",
            displayName = "Cuenta 5",
            role = UserRole.STUDENT.name,
            lastActiveEpochMs = 5_000L
        )
        assertTrue(store.upsertSavedAccount(fifth, isSuperAdminActive = false).isFailure)
        assertEquals(4, store.savedAccounts.first().size)

        // Removing one entry preserves the remaining 3+ entries without truncation
        val afterRemove = store.removeSavedAccount("sa_uid_4", isSuperAdminActive = false)
        assertEquals(3, afterRemove.size)
    }

    @Test
    fun authAuditTracer_redactsSecretsAndClassifiesExplicitAppCheckOnly() {
        val raw = "Failed for eltails9000@gmail.com token=secret123 password=abc " +
            "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.signature1234 " +
            "code=INVITE99 api_key=XYZ uuid=12345678-1234-1234-1234-1234567890ab"
        val clean = AuthAuditTracer.sanitizeText(raw, maxLen = 400)
        assertFalse(clean.contains("eltails9000@gmail.com"))
        assertFalse(clean.contains("secret123"))
        assertFalse(clean.contains("password=abc"))
        assertFalse(clean.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(clean.contains("INVITE99"))
        assertFalse(clean.contains("XYZ"))
        assertFalse(clean.contains("1234567890ab"))
        assertTrue(clean.contains("[REDACTED_EMAIL]"))
        assertTrue(clean.contains("[REDACTED_TOKEN]"))

        assertEquals("uid_abcdef***", AuthAuditTracer.sanitizeUid("abcdefghijklm"))
        assertEquals("uid_none", AuthAuditTracer.sanitizeUid(null))

        val plainPerm = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val appCheckPerm = FirebaseFirestoreException(
            "App Check token is invalid.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        assertFalse(AuthAuditTracer.isExplicitAppCheckRejection(plainPerm.message))
        assertTrue(AuthAuditTracer.isExplicitAppCheckRejection(appCheckPerm.message))
        assertEquals("PERMISSION_DENIED", AuthAuditTracer.classifyFirestoreErrorCode(plainPerm))
        assertEquals("APP_CHECK_REJECTED", AuthAuditTracer.classifyFirestoreErrorCode(appCheckPerm))
    }

    @Test
    fun publicAppStatusResult_classifiesPermissionAppCheckAndQuotaWithoutMasking() {
        val plainPerm = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val resPerm = PublicAppStatusResult.fromError(plainPerm)
        assertEquals(PublicAppStatusFailureKind.PERMISSION_DENIED, resPerm.failureKind)
        assertEquals(PublicAppStatusState.PERMISSION_DENIED, resPerm.state)
        assertTrue(resPerm.isPermissionDenied)
        assertFalse(resPerm.isAvailable)
        assertFalse(resPerm.isDefaultsActive)

        val appCheckErr = FirebaseFirestoreException(
            "Missing App Check attestation header.",
            FirebaseFirestoreException.Code.UNAUTHENTICATED
        )
        val resAppCheck = PublicAppStatusResult.fromError(appCheckErr)
        assertEquals(PublicAppStatusFailureKind.APP_CHECK_REJECTED, resAppCheck.failureKind)
        assertEquals(PublicAppStatusState.PERMISSION_DENIED, resAppCheck.state)
        assertEquals("APP_CHECK_REJECTED", resAppCheck.errorCode)
        assertTrue(resAppCheck.isPermissionDenied)

        val quotaErr = FirebaseFirestoreException(
            "Quota exceeded.",
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED
        )
        val resQuota = PublicAppStatusResult.fromError(quotaErr)
        assertEquals(PublicAppStatusFailureKind.RESOURCE_EXHAUSTED, resQuota.failureKind)
        assertEquals(PublicAppStatusState.NETWORK_UNAVAILABLE, resQuota.state)
        assertFalse(resQuota.isPermissionDenied)
    }

    @Test
    fun authAuditTracer_formatsProfileStatusAndSessionContextWithoutPii() {
        AuthAuditTracer.updateSessionContext(
            role = "TEACHER",
            profileStatus = "ACTIVE",
            authState = "AUTHENTICATED",
            emailVerified = true,
            projectId = "gen-lang-client-0793346512",
            databaseId = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854",
            appCheckState = "TOKEN_EMITTED"
        )
        val line = AuthAuditTracer.formatStructuredFirestoreFailure(
            operation = "LIST",
            collection = "studentFees",
            path = "studentFees",
            repository = "FinanceRepository",
            function = "observeStudentFees",
            firestoreCode = "PERMISSION_DENIED",
            uid = "teacher_uid_9999",
            buildVariant = "debug",
            sanitizedMessage = "Denied for eltails9000@gmail.com token=abc123",
            correlationId = "corr_test01",
            timestampMs = 1_700_000_000_000L
        )
        assertTrue(line.contains("op=LIST"))
        assertTrue(line.contains("path=studentFees"))
        assertTrue(line.contains("repo=FinanceRepository"))
        assertTrue(line.contains("fn=observeStudentFees"))
        assertTrue(line.contains("code=PERMISSION_DENIED"))
        assertTrue(line.contains("role=TEACHER"))
        assertTrue(line.contains("authState=AUTHENTICATED"))
        assertTrue(line.contains("emailVerified=true"))
        assertTrue(line.contains("profileStatus=ACTIVE"))
        assertTrue(line.contains("project=gen-lang-client-0793346512"))
        assertTrue(line.contains("db=ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854"))
        assertTrue(line.contains("variant=debug"))
        assertTrue(line.contains("appCheck=TOKEN_EMITTED"))
        assertTrue(line.contains("uid=uid_teache***"))
        assertFalse(line.contains("eltails9000@gmail.com"))
        assertFalse(line.contains("abc123"))

        AuthAuditTracer.clearSessionContext()
        val cleared = AuthAuditTracer.currentSessionContext()
        assertEquals("UNKNOWN", cleared.role)
        assertEquals("UNKNOWN", cleared.profileStatus)
        assertEquals("SIGNED_OUT", cleared.authState)
        assertFalse(cleared.emailVerified)
    }
}
