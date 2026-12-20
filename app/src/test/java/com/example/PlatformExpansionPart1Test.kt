package com.example

import com.example.data.PendingBackendVideoAnalysisAdapter
import com.example.media.PendingRemoteVideoStorageAdapter
import com.example.media.PrivateVideoDraft
import com.example.media.VideoUploadStatus
import com.example.model.AnnouncementCategoryType
import com.example.model.SportsTvCategory
import com.example.model.SportsTvContentType
import com.example.model.SportsTvVisibility
import com.example.model.VideoAnalysisRequest
import com.example.model.VideoAnalysisReviewStatus
import com.example.model.VideoAnalysisSafetyGuard
import com.example.security.FeatureFlags
import com.example.security.IzipayOrderRequest
import com.example.security.PaymentOrderStatus
import com.example.security.PendingBackendIzipayAdapter
import com.example.security.PendingServerQrValidationAdapter
import com.example.security.ServerQrValidationRequest
import com.example.util.LimaTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformExpansionPart1Test {

    @Test
    fun featureFlagsKeepParentPortalAndIzipayDisabled() {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true))
        assertFalse(FeatureFlags.isIzipayLiveEffectivelyEnabled(backendEnabled = true))
        assertTrue(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true, buildFlagOverride = true))
        assertTrue(FeatureFlags.isIzipayLiveEffectivelyEnabled(backendEnabled = true, buildFlagOverride = true))
    }

    @Test
    fun paymentOrderStatusCoversAllNineRequiredLifecycleStates() {
        val required = setOf(
            "PENDING", "PROCESSING", "PAID", "OVERDUE",
            "FAILED", "CANCELLED", "REFUND_PENDING", "REFUNDED", "UNDER_REVIEW"
        )
        val actual = PaymentOrderStatus.entries.map { it.name }.toSet()
        assertEquals(required, actual)
        assertTrue(PaymentOrderStatus.PAID.isTerminal)
        assertFalse(PaymentOrderStatus.PROCESSING.isTerminal)
        assertEquals(PaymentOrderStatus.UNDER_REVIEW, PaymentOrderStatus.fromRaw("under_review"))
        assertEquals(PaymentOrderStatus.PENDING, PaymentOrderStatus.fromRaw("UNKNOWN"))
    }

    @Test
    fun izipayAdapterRefusesRealChargesWhileFlagIsDisabled() = runTest {
        val adapter = PendingBackendIzipayAdapter(
            liveFlagProvider = { false },
            backendCallablesEnabled = { false }
        )
        assertFalse(adapter.isLiveProcessingAvailable())
        val createRes = adapter.createOrder(
            IzipayOrderRequest(
                feeId = "fee_1",
                studentUid = "stu_1",
                amountPenCents = 15000L,
                currency = "PEN",
                idempotencyKey = "idem_1",
                conceptDescription = "Mensualidad"
            )
        )
        assertTrue(createRes.isFailure)
        assertTrue(createRes.exceptionOrNull()?.message.orEmpty().contains("PENDIENTE DE INFRAESTRUCTURA"))

        val invalidCurrency = adapter.createOrder(
            IzipayOrderRequest("fee_1", "stu_1", 100L, "USD", "idem_2", "Prueba")
        )
        assertTrue(invalidCurrency.isFailure)
    }

    @Test
    fun videoStorageAdapterNeverReportsFakeCloudUpload() = runTest {
        val adapter = PendingRemoteVideoStorageAdapter()
        assertFalse(adapter.isRemoteStorageConfigured())
        val receipt = adapter.uploadPrivateVideo(
            PrivateVideoDraft(
                localUriString = "content://local/video.mp4",
                title = "Sesión de pases Sub-15",
                description = "Trabajo táctico",
                groupId = "grp_1",
                groupName = "Sub-15",
                visibility = SportsTvVisibility.GROUP,
                containsMinors = true,
                consentVerified = false
            )
        ).getOrThrow()
        assertEquals(VideoUploadStatus.PENDING_BACKEND, receipt.status)
        assertFalse(receipt.sharedAcrossDevices)

        val blockedPublicMinors = adapter.uploadPrivateVideo(
            PrivateVideoDraft(
                localUriString = "content://local/video.mp4",
                title = "Partido público",
                description = "",
                groupId = "grp_1",
                groupName = "Sub-15",
                visibility = SportsTvVisibility.PUBLIC,
                containsMinors = true,
                consentVerified = false
            )
        )
        assertTrue(blockedPublicMinors.isFailure)
    }

    @Test
    fun videoAnalysisSafetyGuardBlocksProhibitedAndPendingAdapterNeverFakesAi() = runTest {
        val reviewStates = VideoAnalysisReviewStatus.entries.map { it.name }.toSet()
        assertEquals(setOf("AI_GENERATED", "PENDING_REVIEW", "TEACHER_APPROVED", "REJECTED"), reviewStates)

        assertNotNull(
            VideoAnalysisSafetyGuard.validateRequest(
                VideoAnalysisRequest("v1", "g1", "Análisis facial de menores", requestsBiometricOrFaceId = true, consentVerified = true)
            )
        )
        assertNotNull(
            VideoAnalysisSafetyGuard.validateRequest(
                VideoAnalysisRequest("v1", "g1", "Diagnóstico de lesión", requestsMedicalDiagnosis = true, consentVerified = true)
            )
        )
        assertNotNull(
            VideoAnalysisSafetyGuard.validateRequest(
                VideoAnalysisRequest("v1", "g1", "Evaluación estética corporal", requestsAppearanceScoring = true, consentVerified = true)
            )
        )
        assertNotNull(
            VideoAnalysisSafetyGuard.validateRequest(
                VideoAnalysisRequest("v1", "g1", "Mecánica de tiro", containsMinors = true, consentVerified = false)
            )
        )
        assertNull(
            VideoAnalysisSafetyGuard.validateRequest(
                VideoAnalysisRequest("v1", "g1", "Mecánica de tiro libre", containsMinors = true, consentVerified = true)
            )
        )

        val adapter = PendingBackendVideoAnalysisAdapter()
        assertFalse(adapter.isVideoAnalysisBackendConfigured())
        val result = adapter.submitAnalysis(
            VideoAnalysisRequest("v1", "g1", "Mecánica de pase", containsMinors = true, consentVerified = true)
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("PENDIENTE DE INFRAESTRUCTURA"))
    }

    @Test
    fun serverQrValidationAdapterSignalsPendingBackend() = runTest {
        val adapter = PendingServerQrValidationAdapter(backendEnabledProvider = { false })
        assertFalse(adapter.isServerValidationActive())
        val res = adapter.validateAndRegisterOnServer(
            ServerQrValidationRequest("123456", "sess_1", "stu_1", "2026-12-18T10:00:00Z")
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message.orEmpty().contains("PENDIENTE DE INFRAESTRUCTURA"))
    }

    @Test
    fun announcementAndSportsTvCategoriesInferAccurately() {
        assertEquals(AnnouncementCategoryType.PAYMENT_REMINDER, AnnouncementCategoryType.infer("Recordatorio de pago", "Vence cuota mensual"))
        assertEquals(AnnouncementCategoryType.CANCELLATION, AnnouncementCategoryType.infer("Entrenamiento cancelado", "Lluvia intensa"))
        assertEquals(AnnouncementCategoryType.CALL_UP, AnnouncementCategoryType.infer("Convocatoria Sub-17", "Alineación confirmada"))
        assertEquals(
            SportsTvCategory.TACTICS,
            SportsTvCategory.infer("Sistema defensivo en zona", "Ajustes", SportsTvContentType.RECAP_RECORDED)
        )
        assertEquals(
            SportsTvCategory.BASKETBALL_TECHNIQUE,
            SportsTvCategory.infer("Mecánica de tiro exterior", "Ejercicios", SportsTvContentType.RECAP_RECORDED)
        )
        assertEquals("2026-12-25", LimaTime.addDaysToDateStr("2026-12-18", 7))
        assertEquals("2026-12-17", LimaTime.addDaysToDateStr("2026-12-18", -1))
    }
}
