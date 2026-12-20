package com.example

import com.example.security.FeatureFlags
import com.example.ui.components.SalLoadingContext
import com.example.ui.components.SalSemanticStatus
import com.example.util.SalErrorClassifier
import com.example.util.SalErrorKind
import com.example.widget.QuickRecordWidgetProvider
import com.example.widget.TeacherWidgetAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests validating Part 4 error classification, privacy-safe widget helpers,
 * semantic status/loading vocabularies, and preserved security feature flag invariants.
 */
class PlatformExpansionPart4UxTest {

    @Test
    fun errorClassifier_coversAllNineKinds_andNeverLeaksSdkTokens() {
        val offlineByFlag = SalErrorClassifier.classify("anything", isOnline = false, subject = "los grupos")
        assertEquals(SalErrorKind.OFFLINE, offlineByFlag.kind)
        assertTrue(offlineByFlag.canRetry)

        val offlineByCode = SalErrorClassifier.classify("UNAVAILABLE: Unable to resolve host firestore.googleapis.com")
        assertEquals(SalErrorKind.OFFLINE, offlineByCode.kind)

        val slow = SalErrorClassifier.classify("DEADLINE_EXCEEDED after 30s")
        assertEquals(SalErrorKind.SLOW_CONNECTION, slow.kind)
        assertTrue(slow.canRetry)

        val expired = SalErrorClassifier.classify("UNAUTHENTICATED: id token has been revoked")
        assertEquals(SalErrorKind.SESSION_EXPIRED, expired.kind)
        assertFalse(expired.canRetry)

        val denied = SalErrorClassifier.classify("FirebaseFirestoreException: PERMISSION_DENIED: Missing or insufficient permissions.")
        assertEquals(SalErrorKind.PERMISSION_DENIED, denied.kind)
        assertFalse(denied.canRetry)

        val auth = SalErrorClassifier.classify("FirebaseAuthInvalidCredentialsException: wrong-password")
        assertEquals(SalErrorKind.AUTH_ERROR, auth.kind)
        assertTrue(auth.canRetry)

        val upload = SalErrorClassifier.classify("Upload canceled due to broken pipe")
        assertEquals(SalErrorKind.UPLOAD_INTERRUPTED, upload.kind)
        assertTrue(upload.canRetry)

        val pending = SalErrorClassifier.classify("Documento con hasPendingWrites en espera")
        assertEquals(SalErrorKind.PENDING_SYNC, pending.kind)
        assertTrue(pending.canRetry)

        val notFound = SalErrorClassifier.classify("NOT_FOUND: document does not exist")
        assertEquals(SalErrorKind.NOT_FOUND, notFound.kind)
        assertFalse(notFound.canRetry)

        val genericThrowable = SalErrorClassifier.classify(
            RuntimeException("Status{code=INTERNAL} Bearer eyJhbGciOiJIUzI1NiJ9.secret")
        )
        assertEquals(SalErrorKind.GENERIC, genericThrowable.kind)
        assertTrue(genericThrowable.canRetry)

        val leakMarkers = listOf("PERMISSION_DENIED", "FirebaseFirestoreException", "Bearer ", "eyJ", "Status{", "UNAUTHENTICATED")
        val allMessages = listOf(offlineByFlag, offlineByCode, slow, expired, denied, auth, upload, pending, notFound, genericThrowable)
            .map { "${it.title} ${it.message} ${it.actionHint}" }
        allMessages.forEach { combined ->
            leakMarkers.forEach { marker ->
                assertFalse("Leaked raw marker '$marker' in: $combined", combined.contains(marker, ignoreCase = false))
            }
        }
    }

    @Test
    fun errorClassifier_preservesCleanSpanishDomainMessage_andBlocksTokenString() {
        val clean = SalErrorClassifier.classify("El grupo ya alcanzó su cupo máximo permitido.")
        assertEquals(SalErrorKind.GENERIC, clean.kind)
        assertEquals("El grupo ya alcanzó su cupo máximo permitido.", clean.message)

        val tainted = SalErrorClassifier.classify("Fallo con token Bearer eyJabc123")
        assertFalse(tainted.message.contains("eyJ"))
        assertFalse(tainted.message.contains("Bearer"))

        val formatted = SalErrorClassifier.toFriendlyMessage("DEADLINE_EXCEEDED", subject = "las sesiones")
        assertTrue(formatted.contains("las sesiones"))
    }

    @Test
    fun widgetResolveAction_mapsAllFourActionsOnlyWhenEnabled() {
        assertEquals(
            TeacherWidgetAction.RECORD_VIDEO,
            QuickRecordWidgetProvider.resolveAction(QuickRecordWidgetProvider.ACTION_QUICK_RECORD_VIDEO, enabled = true)
        )
        assertEquals(
            TeacherWidgetAction.ATTENDANCE,
            QuickRecordWidgetProvider.resolveAction(QuickRecordWidgetProvider.ACTION_QUICK_ATTENDANCE, enabled = true)
        )
        assertEquals(
            TeacherWidgetAction.NEXT_SESSION,
            QuickRecordWidgetProvider.resolveAction(QuickRecordWidgetProvider.ACTION_QUICK_NEXT_SESSION, enabled = true)
        )
        assertEquals(
            TeacherWidgetAction.TRAINING,
            QuickRecordWidgetProvider.resolveAction(QuickRecordWidgetProvider.ACTION_QUICK_TRAINING, enabled = true)
        )

        assertNull(QuickRecordWidgetProvider.resolveAction(QuickRecordWidgetProvider.ACTION_QUICK_RECORD_VIDEO, enabled = false))
        assertNull(QuickRecordWidgetProvider.resolveAction(QuickRecordWidgetProvider.ACTION_QUICK_ATTENDANCE, enabled = false))
        assertNull(QuickRecordWidgetProvider.resolveAction("com.example.action.UNKNOWN", enabled = true))
        assertNull(QuickRecordWidgetProvider.resolveAction("   ", enabled = true))
        assertNull(QuickRecordWidgetProvider.resolveAction(null, enabled = true))
    }

    @Test
    fun widgetSanitizeNextSessionHint_allowsTimeOnly_andRejectsSensitivePatterns() {
        assertEquals("Hoy · 5:00 p. m.", QuickRecordWidgetProvider.sanitizeNextSessionHint("  Hoy   · 5:00 p. m. "))
        assertEquals("", QuickRecordWidgetProvider.sanitizeNextSessionHint(null))
        assertEquals("", QuickRecordWidgetProvider.sanitizeNextSessionHint("   "))
        assertEquals("", QuickRecordWidgetProvider.sanitizeNextSessionHint("ana@mail.com"))
        assertEquals("", QuickRecordWidgetProvider.sanitizeNextSessionHint("https://x.com/session"))
        assertEquals("", QuickRecordWidgetProvider.sanitizeNextSessionHint("http://x.com"))
        assertEquals("", QuickRecordWidgetProvider.sanitizeNextSessionHint("DNI 12345678"))
        assertEquals("", QuickRecordWidgetProvider.sanitizeNextSessionHint("Tel 987654321"))

        val longHint = "Próx. · Miércoles 24 de diciembre 10:30 a. m."
        val sanitized = QuickRecordWidgetProvider.sanitizeNextSessionHint(longHint)
        assertTrue(sanitized.length <= 32)
        assertTrue(sanitized.isNotEmpty())
    }

    @Test
    fun featureFlags_invariantsRemainUnchangedInPart4() {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
        assertFalse(FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED)
        assertFalse(FeatureFlags.ADVANCED_RANKINGS_ENABLED)
        assertTrue(FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED)
    }

    @Test
    fun semanticStatusVocabulary_hasSevenDistinctIconsAndLabels() {
        val entries = SalSemanticStatus.entries
        assertEquals(7, entries.size)
        assertEquals(7, entries.map { it.icon }.distinct().size)
        assertTrue(entries.all { it.defaultLabel.isNotBlank() })
    }

    @Test
    fun loadingContextVocabulary_hasTenNonBlankEntries() {
        val entries = SalLoadingContext.entries
        assertEquals(10, entries.size)
        assertTrue(entries.all { it.title.isNotBlank() && it.subtitle.isNotBlank() })
    }
}
