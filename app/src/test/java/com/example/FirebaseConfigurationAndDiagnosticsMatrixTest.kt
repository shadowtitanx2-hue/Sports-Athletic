package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PublicAppStatusFailureKind
import com.example.data.PublicAppStatusResult
import com.example.model.UserRole
import com.example.notifications.FcmNotificationManager
import com.example.security.AuthAuditTracer
import com.example.security.CloudFunctionsConfig
import com.example.util.SalErrorClassifier
import com.example.util.SalErrorKind
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * Phase 2 verification matrix covering:
 * 1) Strict separation of all 6 failure diagnostics:
 *    AUTHENTICATION_FAILED, APP_CHECK_REJECTED, PERMISSION_DENIED,
 *    FAILED_PRECONDITION, DOCUMENT_MISSING, and NETWORK_ERROR.
 * 2) Role access matrix expectations across SUPER_ADMIN, ADMIN, TEACHER, STUDENT, PARENT, GUEST.
 * 3) Named database, App Check release config, Cloud Functions flag, and FCM token ID schema.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseConfigurationAndDiagnosticsMatrixTest {

    @Test
    fun `diagnostic classifiers strictly distinguish all 6 failure modes`() {
        // 1. AUTHENTICATION_FAILED (Auth credentials / unauthenticated / email not verified)
        val authInvalidCreds = SalErrorClassifier.classify("INVALID_LOGIN_CREDENTIALS wrong-password")
        assertEquals(SalErrorKind.AUTH_ERROR, authInvalidCreds.kind)

        val unauthFs = FirebaseFirestoreException(
            "UNAUTHENTICATED: Request had invalid authentication credentials.",
            FirebaseFirestoreException.Code.UNAUTHENTICATED
        )
        val unauthPublic = PublicAppStatusResult.fromError(unauthFs)
        assertEquals(PublicAppStatusFailureKind.UNAUTHENTICATED, unauthPublic.failureKind)
        assertEquals("UNAUTHENTICATED", AuthAuditTracer.classifyFirestoreErrorCode(unauthFs))
        assertEquals(SalErrorKind.SESSION_EXPIRED, SalErrorClassifier.classify(unauthFs).kind)

        val unverifiedEmail = SalErrorClassifier.classify("EMAIL_NOT_VERIFIED")
        assertEquals(SalErrorKind.EMAIL_NOT_VERIFIED, unverifiedEmail.kind)

        // 2. APP_CHECK_REJECTED (must NEVER be misclassified as pure RBAC PERMISSION_DENIED)
        val appCheckFs = FirebaseFirestoreException(
            "App Check attestation failed: placeholder token rejected",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val appCheckPublic = PublicAppStatusResult.fromError(appCheckFs)
        assertEquals(PublicAppStatusFailureKind.APP_CHECK_REJECTED, appCheckPublic.failureKind)
        assertEquals("APP_CHECK_REJECTED", appCheckPublic.errorCode)
        assertEquals("APP_CHECK_REJECTED", AuthAuditTracer.classifyFirestoreErrorCode(appCheckFs))
        assertEquals(SalErrorKind.APP_CHECK_FAILED, SalErrorClassifier.classify(appCheckFs).kind)

        val degradedStateClassifier = SalErrorClassifier.classify(
            rawMessage = "PERMISSION_DENIED: Missing or insufficient permissions.",
            appCheckState = "TOKEN_FAILED(FirebaseException)"
        )
        assertEquals(SalErrorKind.APP_CHECK_FAILED, degradedStateClassifier.kind)

        // 3. PERMISSION_DENIED (valid Auth + valid App Check, denied by Firestore Security Rules)
        val rbacDeniedFs = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val rbacPublic = PublicAppStatusResult.fromError(
            error = rbacDeniedFs,
            appCheckStatus = "PROVIDER_INITIALIZED"
        )
        assertEquals(PublicAppStatusFailureKind.PERMISSION_DENIED, rbacPublic.failureKind)
        assertEquals("PERMISSION_DENIED", rbacPublic.errorCode)
        assertEquals("PERMISSION_DENIED", AuthAuditTracer.classifyFirestoreErrorCode(rbacDeniedFs))
        assertEquals(
            SalErrorKind.PERMISSION_DENIED,
            SalErrorClassifier.classify(rbacDeniedFs, appCheckState = "PROVIDER_INITIALIZED").kind
        )

        // 4. FAILED_PRECONDITION (missing composite index or invalid backend precondition)
        val missingIndexFs = FirebaseFirestoreException(
            "FAILED_PRECONDITION: The query requires an index.",
            FirebaseFirestoreException.Code.FAILED_PRECONDITION
        )
        val precondPublic = PublicAppStatusResult.fromError(missingIndexFs)
        assertEquals(PublicAppStatusFailureKind.CONFIGURATION_ERROR, precondPublic.failureKind)
        assertEquals("FAILED_PRECONDITION", precondPublic.errorCode)
        assertEquals("FAILED_PRECONDITION", AuthAuditTracer.classifyFirestoreErrorCode(missingIndexFs))
        assertEquals(SalErrorKind.MISSING_INDEX, SalErrorClassifier.classify(missingIndexFs).kind)

        // 5. DOCUMENT_MISSING (authorized read where document does not exist)
        val docMissing = PublicAppStatusResult.missingDocument(
            databaseId = "ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854",
            hasAuthenticatedUser = true
        )
        assertEquals(PublicAppStatusFailureKind.DOCUMENT_MISSING, docMissing.failureKind)
        assertEquals("DOCUMENT_MISSING", docMissing.errorCode)
        assertTrue(docMissing.isDocumentMissing)
        assertFalse(docMissing.isPermissionDenied)

        val notFoundClassifier = SalErrorClassifier.classify("NOT_FOUND: document does not exist")
        assertEquals(SalErrorKind.NOT_FOUND, notFoundClassifier.kind)

        // 6. NETWORK_ERROR (connectivity unavailable / IO / timeout)
        val unavailableFs = FirebaseFirestoreException(
            "UNAVAILABLE: Unable to resolve host firestore.googleapis.com",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
        val networkPublic = PublicAppStatusResult.fromError(unavailableFs)
        assertEquals(PublicAppStatusFailureKind.NETWORK_UNAVAILABLE, networkPublic.failureKind)
        assertTrue(networkPublic.isNetworkError)
        assertEquals("UNAVAILABLE", AuthAuditTracer.classifyFirestoreErrorCode(unavailableFs))
        assertEquals(SalErrorKind.OFFLINE, SalErrorClassifier.classify(unavailableFs).kind)

        val ioPublic = PublicAppStatusResult.fromError(IOException("Connection reset by peer"))
        assertEquals(PublicAppStatusFailureKind.NETWORK_UNAVAILABLE, ioPublic.failureKind)
        assertEquals("IO_ERROR", ioPublic.errorCode)
        assertEquals(SalErrorKind.OFFLINE, SalErrorClassifier.classify("any", isOnline = false).kind)

        // Ensure all 6 classification kinds are pairwise distinct
        val distinctKinds = setOf(
            authInvalidCreds.kind,
            degradedStateClassifier.kind,
            SalErrorClassifier.classify(rbacDeniedFs, appCheckState = "PROVIDER_INITIALIZED").kind,
            SalErrorClassifier.classify(missingIndexFs).kind,
            notFoundClassifier.kind,
            SalErrorClassifier.classify(unavailableFs).kind
        )
        assertEquals(6, distinctKinds.size)
    }

    @Test
    fun `all 6 institutional roles have expected privilege hierarchy`() {
        val allRoles = UserRole.entries.toSet()
        assertEquals(
            setOf(
                UserRole.SUPER_ADMIN,
                UserRole.ADMIN,
                UserRole.TEACHER,
                UserRole.STUDENT,
                UserRole.PARENT,
                UserRole.GUEST
            ),
            allRoles
        )

        assertTrue(UserRole.SUPER_ADMIN.isSuperAdmin)
        assertTrue(UserRole.SUPER_ADMIN.isAdminAccess)

        assertFalse(UserRole.ADMIN.isSuperAdmin)
        assertTrue(UserRole.ADMIN.isAdminAccess)

        listOf(UserRole.TEACHER, UserRole.STUDENT, UserRole.PARENT, UserRole.GUEST).forEach { role ->
            assertFalse("Role $role must not have super admin access", role.isSuperAdmin)
            assertFalse("Role $role must not have admin access", role.isAdminAccess)
        }
    }

    @Test
    fun `named firestore database, backend callables flag, and fcm token document id match rules invariants`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        assertEquals("ai-studio-android-sportsat-d673b08d-fd25-4b84-8a9b-ab7d1d993854", dbId)
        assertNotEquals("(default)", dbId)

        // Backend Cloud Functions stay disabled until Blaze + deploy
        assertFalse(CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES)

        // FCM document ID must satisfy firestore.rules isValidId(): ^[a-zA-Z0-9_\-]+$ and length 1..128
        val sampleDocId = FcmNotificationManager.tokenDocumentId("fcm_sample_token_value_1234567890_abcdef")
        assertTrue(sampleDocId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")))
        assertEquals(32, sampleDocId.length)
    }
}
