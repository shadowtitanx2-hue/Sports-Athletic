package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.media.PendingRemoteVideoStorageAdapter
import com.example.media.PrivateVideoDraft
import com.example.media.VideoUploadStatus
import com.example.model.SportsTvVisibility
import com.example.notifications.FcmNotificationManager
import com.example.security.FeatureFlags
import com.example.util.DuplicateOperationException
import com.example.util.OptimisticConflictException
import com.example.util.SyncAndConflictPolicy
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric verification for Part 5 lockscreen notification privacy (financial + sports +
 * targeted administrative), institutional feature-flag safety defaults, and honest local-only
 * video storage adapter behavior while Firebase Storage is not configured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformExpansionPart5RobolectricTest {

    private fun appContext(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun createNotificationChannels_marksAllChannelsPrivateOnLockscreen() {
        val context = appContext()
        FcmNotificationManager.createNotificationChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val expectedChannels = listOf(
            FcmNotificationManager.CHANNEL_FEES_PRIVACY,
            FcmNotificationManager.CHANNEL_SPORTS_PRIVACY,
            FcmNotificationManager.CHANNEL_ANNOUNCEMENTS
        )
        expectedChannels.forEach { channelId ->
            val channel = manager.getNotificationChannel(channelId)
            assertNotNull("Channel $channelId must exist", channel)
            assertEquals(
                "Channel $channelId must be VISIBILITY_PRIVATE",
                Notification.VISIBILITY_PRIVATE,
                channel!!.lockscreenVisibility
            )
        }
    }

    @Test
    fun buildNotification_masksFinancialSportsAndTargetedPrivateInfoOnLockscreen() {
        val context = appContext()

        val feeNotification = FcmNotificationManager.buildNotification(
            context = context,
            title = "Deuda vencida S/ 140.00",
            body = "Mateo Rojas tiene cuota vencida de S/ 140.00 (diciembre).",
            category = "FINANCIAL",
            targetTab = "payments",
            entityId = "fee_12_2026",
            targetUid = "stu_a",
            isSensitiveFee = true
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, feeNotification.visibility)
        assertNotNull(feeNotification.publicVersion)
        val feePublicText = "${feeNotification.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)} " +
            "${feeNotification.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT)}"
        assertFalse(feePublicText.contains("140", ignoreCase = true))
        assertFalse(feePublicText.contains("Mateo", ignoreCase = true))
        assertFalse(feePublicText.contains("deuda", ignoreCase = true))
        assertFalse(feePublicText.contains("vencida", ignoreCase = true))
        assertEquals(FcmNotificationManager.CHANNEL_FEES_PRIVACY, feeNotification.channelId)

        val privateSportsChannels = mapOf(
            "EVALUATIONS" to FcmNotificationManager.CHANNEL_SPORTS_PRIVACY,
            "ATTENDANCE" to FcmNotificationManager.CHANNEL_SPORTS_PRIVACY,
            "CALL_UPS" to FcmNotificationManager.CHANNEL_CALL_UPS,
            "VIDEOS" to FcmNotificationManager.CHANNEL_SPORTS_TV
        )
        privateSportsChannels.forEach { (category, expectedChannel) ->
            val notification = FcmNotificationManager.buildNotification(
                context = context,
                title = "Detalle privado $category",
                body = "Mateo Rojas obtuvo nota 18.5 en sesión Sub-12.",
                category = category,
                targetTab = "performance",
                entityId = "ent_1",
                targetUid = "stu_a",
                isSensitiveFee = false
            )
            assertEquals(
                "Category $category must use VISIBILITY_PRIVATE",
                Notification.VISIBILITY_PRIVATE,
                notification.visibility
            )
            assertEquals(expectedChannel, notification.channelId)
            val publicText = "${notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)} " +
                "${notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT)}"
            assertFalse("Category $category leaked score", publicText.contains("18.5"))
            assertFalse("Category $category leaked student name", publicText.contains("Mateo", ignoreCase = true))
        }

        val targetedAdmin = FcmNotificationManager.buildNotification(
            context = context,
            title = "Aviso personal",
            body = "Observación disciplinaria confidencial para Mateo Rojas.",
            category = "ADMINISTRATIVE",
            targetTab = "notifications",
            entityId = "adm_1",
            targetUid = "stu_a",
            isSensitiveFee = false
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, targetedAdmin.visibility)
        val targetedPublicText = targetedAdmin.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertFalse(targetedPublicText.contains("Mateo", ignoreCase = true))
        assertFalse(targetedPublicText.contains("disciplinaria", ignoreCase = true))

        val generalAdmin = FcmNotificationManager.buildNotification(
            context = context,
            title = "Comunicado oficial",
            body = "Reunión general informativa este sábado.",
            category = "ADMINISTRATIVE",
            targetTab = "announcements",
            entityId = "ann_1",
            targetUid = "",
            isSensitiveFee = false
        )
        assertEquals(FcmNotificationManager.CHANNEL_ADMINISTRATIVE, generalAdmin.channelId)
        assertTrue(
            generalAdmin.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT)
                .toString()
                .contains("comunicado", ignoreCase = true)
        )
        val generalNotice = FcmNotificationManager.buildNotification(
            context = context,
            title = "Aviso institucional",
            body = "Reunión general informativa este sábado.",
            category = "ANNOUNCEMENTS",
            targetTab = "announcements",
            entityId = "ann_2",
            targetUid = "",
            isSensitiveFee = false
        )
        assertEquals(FcmNotificationManager.CHANNEL_ANNOUNCEMENTS, generalNotice.channelId)
    }

    @Test
    fun featureFlags_keepInstitutionalGatedModulesDisabledByDefault() {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
        assertFalse(FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED)
        assertFalse(FeatureFlags.ADVANCED_RANKINGS_ENABLED)
        assertTrue(FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED)

        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true))
        assertFalse(FeatureFlags.isIzipayLiveEffectivelyEnabled(backendEnabled = true))
        assertFalse(FeatureFlags.isAiVideoAnalysisEffectivelyEnabled(backendConfigured = true))
    }

    @Test
    fun pendingRemoteVideoStorageAdapter_rejectsBase64AndInvalidRetention_reportsPendingBackend() = runBlocking {
        val adapter = PendingRemoteVideoStorageAdapter()
        assertFalse(adapter.isRemoteStorageConfigured())

        val base64Result = adapter.uploadPrivateVideo(
            PrivateVideoDraft(
                localUriString = "data:video/mp4;base64,AAAAIGZ0eXA=",
                title = "Resumen Sub-12",
                description = "Intento inválido",
                groupId = "grp_a",
                groupName = "Sub-12 A",
                ownerUid = "teacher_1"
            )
        )
        assertTrue(base64Result.isFailure)
        assertTrue(base64Result.exceptionOrNull() is SecurityException)

        val badRetention = adapter.uploadPrivateVideo(
            PrivateVideoDraft(
                localUriString = "content://media/external/video/media/10",
                title = "Resumen Sub-12",
                description = "Retención demasiado corta",
                groupId = "grp_a",
                groupName = "Sub-12 A",
                ownerUid = "teacher_1",
                retentionPolicyDays = 2L
            )
        )
        assertTrue(badRetention.isFailure)
        assertTrue(badRetention.exceptionOrNull() is IllegalArgumentException)

        val publicMinorNoConsent = adapter.uploadPrivateVideo(
            PrivateVideoDraft(
                localUriString = "content://media/external/video/media/11",
                title = "Entrenamiento público",
                description = "Sin consentimiento",
                groupId = "grp_a",
                groupName = "Sub-12 A",
                visibility = SportsTvVisibility.PUBLIC,
                containsMinors = true,
                consentVerified = false,
                ownerUid = "teacher_1"
            )
        )
        assertTrue(publicMinorNoConsent.isFailure)
        assertTrue(publicMinorNoConsent.exceptionOrNull() is SecurityException)

        val validResult = adapter.uploadPrivateVideo(
            PrivateVideoDraft(
                localUriString = "content://media/external/video/media/42",
                title = "Drills de pase",
                description = "Sesión formativa grabada localmente",
                groupId = "grp_a",
                groupName = "Sub-12 A",
                ownerUid = "teacher_1",
                retentionPolicyDays = 180L
            )
        )
        assertTrue(validResult.isSuccess)
        val receipt = validResult.getOrThrow()
        assertEquals(VideoUploadStatus.PENDING_BACKEND, receipt.status)
        assertFalse(receipt.sharedAcrossDevices)
        assertEquals("", receipt.remoteStoragePath)
    }

    @Test
    fun syncAndConflictPolicy_classifiesAndRetriesTransientFirestoreErrorsOnly() = runBlocking {
        val unavailable = FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
        val unauth = FirebaseFirestoreException("expired", FirebaseFirestoreException.Code.UNAUTHENTICATED)
        assertTrue(SyncAndConflictPolicy.isTransientFirestoreCode(FirebaseFirestoreException.Code.UNAVAILABLE))
        assertTrue(SyncAndConflictPolicy.isTransientFirestoreCode(FirebaseFirestoreException.Code.DEADLINE_EXCEEDED))
        assertFalse(SyncAndConflictPolicy.isTransientFirestoreCode(FirebaseFirestoreException.Code.PERMISSION_DENIED))
        assertTrue(SyncAndConflictPolicy.isOfflineError(unavailable))
        assertTrue(SyncAndConflictPolicy.isAuthExpiredError(unauth))

        var transientCalls = 0
        val recovered = SyncAndConflictPolicy.runWithSafeRetry(maxAttempts = 3, initialDelayMs = 1L) {
            transientCalls++
            if (transientCalls == 1) throw unavailable
            "recovered"
        }
        assertEquals("recovered", recovered)
        assertEquals(2, transientCalls)

        listOf<Throwable>(
            OptimisticConflictException("stale"),
            DuplicateOperationException("dup"),
            unauth
        ).forEach { nonRetryable ->
            var calls = 0
            try {
                SyncAndConflictPolicy.runWithSafeRetry(maxAttempts = 3, initialDelayMs = 1L) {
                    calls++
                    throw nonRetryable
                }
                fail("Expected $nonRetryable to be rethrown")
            } catch (_: Throwable) {
                assertEquals(1, calls)
            }
        }
    }
}
