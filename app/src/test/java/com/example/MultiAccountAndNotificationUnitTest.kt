package com.example

import com.example.data.FinanceCalculators
import com.example.model.AcademySettings
import com.example.model.Announcement
import com.example.model.FeeStatus
import com.example.model.NotificationCategory
import com.example.model.StudentFee
import com.example.model.TargetAudience
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.notifications.FcmNotificationManager
import com.example.security.AuthSessionUiState
import com.example.security.DEFAULT_IZIPAY_API_ENDPOINT
import com.example.security.DEFAULT_IZIPAY_CHECKOUT_URL
import com.example.security.IzipayBackOfficeDraft
import com.example.security.IzipayConfigStatusSummary
import com.example.security.IzipayConfigValidator
import com.example.security.IzipayCredentialsStatus
import com.example.security.IzipayEnvironmentMode
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.SavedAccountRecord
import com.example.security.SavedAccountsCodec
import com.example.util.AppStatusDraft
import com.example.util.LimaTime
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class MultiAccountAndNotificationUnitTest {

    // -------------------------------------------------------------------------
    // PART A — Izipay 2 Environments, AuthSessionUiState, Multi-Account, Drafts
    // -------------------------------------------------------------------------

    @Test
    fun `PartA_1 Izipay two-environment config separates TEST and PRODUCTION without overwriting the other`() {
        val summary = IzipayConfigStatusSummary(
            shopId = "89289758",
            activeEnvironment = IzipayEnvironmentMode.TEST.name,
            enabled = false,
            apiEndpoint = DEFAULT_IZIPAY_API_ENDPOINT,
            checkoutUrl = DEFAULT_IZIPAY_CHECKOUT_URL,
            testPublicKey = "89289758:testpublickey_abc123456",
            testPasswordConfigured = true,
            testPasswordMask = "••••••••••••cdef",
            testHmacConfigured = true,
            testHmacMask = "••••••••••••5678",
            testStatus = IzipayCredentialsStatus.CONFIGURADO.name,
            prodPublicKey = "89289758:prodpublickey_xyz987654",
            prodPasswordConfigured = true,
            prodPasswordMask = "••••••••••••9999",
            prodHmacConfigured = true,
            prodHmacMask = "••••••••••••0000",
            prodStatus = IzipayCredentialsStatus.CONFIGURADO.name,
            overallStatus = IzipayCredentialsStatus.CONFIGURADO.name
        )

        val draftSwitchedToProd = IzipayConfigValidator.fromStatusSummary(summary).copy(
            activeEnvironment = IzipayEnvironmentMode.PRODUCTION,
            prodPasswordInput = "prodpassword_rotated_1234567890"
        )
        val validation = IzipayConfigValidator.validate(draftSwitchedToProd, summary)
        assertTrue(validation.errors.joinToString(), validation.isValid)
        // TEST remains CONFIGURADO and its public key is untouched when switching/editing PRODUCTION
        assertEquals(IzipayCredentialsStatus.CONFIGURADO, validation.projectedTestStatus)
        assertEquals(IzipayCredentialsStatus.CONFIGURADO, validation.projectedProdStatus)
        assertEquals("89289758:testpublickey_abc123456", draftSwitchedToProd.testPublicKey)
    }

    @Test
    fun `PartA_2 Izipay rejects mismatched environment prefixes and requires Shop ID digits`() {
        val draft = IzipayBackOfficeDraft(
            shopId = "abc",
            activeEnvironment = IzipayEnvironmentMode.TEST,
            enabled = true,
            testPublicKey = "89289758:prodpublickey_wrong",
            testPasswordInput = "prodpassword_wrong_env_1234567"
        )
        val res = IzipayConfigValidator.validate(draft, null)
        assertFalse(res.isValid)
        assertTrue(res.errors.size >= 3)
    }

    @Test
    fun `PartA_3 AuthSessionUiState exposes single source of truth for signed-in vs signed-out email`() {
        val signedOut: AuthSessionUiState = AuthSessionUiState.SignedOut
        assertFalse(signedOut.isAuthenticated)
        assertNull(signedOut.activeEmailOrNull)

        val loading: AuthSessionUiState = AuthSessionUiState.Loading
        assertFalse(loading.isAuthenticated)
        assertNull(loading.activeEmailOrNull)

        val student = UserAccount(
            userId = "stu_1",
            email = "alumno@club.pe",
            nombres = "Mateo",
            apellidos = "Rojas",
            role = UserRole.STUDENT.name
        )
        val authenticated: AuthSessionUiState = AuthSessionUiState.Authenticated(
            activeAccount = student,
            savedAccounts = emptyList()
        )
        assertTrue(authenticated.isAuthenticated)
        assertEquals("alumno@club.pe", authenticated.activeEmailOrNull)
    }

    @Test
    fun `PartA_4 MultiAccount enforces 3-account cap and updates existing account without exceeding limit`() {
        var list = emptyList<SavedAccountRecord>()
        val a1 = SavedAccountRecord("u1", "Uno@Club.PE", "Uno", "STUDENT", "password", 100L)
        val a2 = SavedAccountRecord("u2", "dos@club.pe", "Dos", "TEACHER", "google.com", 200L)
        val a3 = SavedAccountRecord("u3", "tres@club.pe", "Tres", "ADMIN", "password", 300L)
        val a4 = SavedAccountRecord("u4", "cuatro@club.pe", "Cuatro", "STUDENT", "password", 400L)

        list = SavedAccountsCodec.upsertAccount(list, a1).getOrThrow()
        list = SavedAccountsCodec.upsertAccount(list, a2).getOrThrow()
        list = SavedAccountsCodec.upsertAccount(list, a3).getOrThrow()
        assertEquals(MAX_SAVED_ACCOUNTS, list.size)
        assertFalse(SavedAccountsCodec.canAddAccount(list, "cuatro@club.pe"))
        assertTrue(SavedAccountsCodec.canAddAccount(list, "uno@club.pe"))

        // Adding 4th distinct account must fail cleanly
        val fourthAttempt = SavedAccountsCodec.upsertAccount(list, a4)
        assertTrue(fourthAttempt.isFailure)

        // Updating existing email succeeds without exceeding cap
        val updatedA1 = a1.copy(displayName = "Uno Actualizado", lastActiveEpochMs = 500L)
        list = SavedAccountsCodec.upsertAccount(list, updatedA1).getOrThrow()
        assertEquals(MAX_SAVED_ACCOUNTS, list.size)
        assertEquals("u1", list.first().uid)

        // Removing frees a slot
        list = SavedAccountsCodec.removeAccount(list, "u2")
        assertEquals(2, list.size)
        assertTrue(SavedAccountsCodec.canAddAccount(list, "cuatro@club.pe"))
    }

    @Test
    fun `PartA_5 SavedAccountsCodec stores metadata only and never persists passwords or tokens`() {
        val fields = SavedAccountRecord::class.java.declaredFields.map { it.name.lowercase() }
        assertFalse(fields.any { it.contains("password") || it.contains("token") || it.contains("secret") || it.contains("hash") })

        val sample = SavedAccountRecord("u1", "a@b.pe", "Ana", "STUDENT", "google.com", 12345L)
        assertEquals("a@b.pe", sample.normalizedEmail)
        assertEquals("Ana", sample.effectiveTitle)
    }

    @Test
    fun `PartA_6 AppStatusDraft dirty tracking guards unsaved changes across server sync`() {
        val base = AcademySettings(
            maintenanceEnabled = false,
            maintenanceMessage = "Normal",
            whatsappNumber = "934349867"
        )
        val initialDraft = AppStatusDraft.fromServer(base)
        assertFalse(initialDraft.dirty)

        val editedDraft = initialDraft.copy(maintenanceMessage = "Mantenimiento programado", dirty = true)
        val incomingRemote = base.copy(maintenanceMessage = "Valor remoto")
        val afterSync = editedDraft.syncFromServer(incomingRemote)
        assertTrue(afterSync.dirty)
        assertEquals("Mantenimiento programado", afterSync.maintenanceMessage)
    }

    // -------------------------------------------------------------------------
    // PART B — Fees, Payment Guards, Notifications, Privacy, Targeting, Config
    // -------------------------------------------------------------------------

    @Test
    fun `PartB_1 StudentFee effectiveStatus computes VENCIDO for past pending fee and preserves PAGADO`() {
        val today = "2026-12-16"
        val pendingPast = StudentFee(id = "f1", status = FeeStatus.PENDIENTE.name, dueDate = "2026-12-10", finalAmountPen = 70.0)
        val pendingFuture = StudentFee(id = "f2", status = FeeStatus.PENDIENTE.name, dueDate = "2026-12-22", finalAmountPen = 70.0)
        val paidPast = StudentFee(id = "f3", status = FeeStatus.PAGADO.name, dueDate = "2026-12-01", finalAmountPen = 70.0)
        val inReview = StudentFee(id = "f4", status = FeeStatus.EN_REVISION.name, dueDate = "2026-12-05", finalAmountPen = 70.0)

        assertEquals(FeeStatus.VENCIDO, pendingPast.effectiveStatus(today))
        assertEquals(FeeStatus.PENDIENTE, pendingFuture.effectiveStatus(today))
        assertEquals(FeeStatus.PAGADO, paidPast.effectiveStatus(today))
        assertEquals(FeeStatus.EN_REVISION, inReview.effectiveStatus(today))
    }

    @Test
    fun `PartB_2 Paid and in-review fees are blocked from duplicate payment attempts`() {
        val today = "2026-12-16"
        fun isPayable(fee: StudentFee): Boolean {
            val st = fee.effectiveStatus(today)
            return st != FeeStatus.PAGADO && st != FeeStatus.EN_REVISION
        }

        assertFalse(isPayable(StudentFee(id = "f_paid", status = FeeStatus.PAGADO.name, dueDate = "2026-12-10")))
        assertFalse(isPayable(StudentFee(id = "f_rev", status = FeeStatus.EN_REVISION.name, dueDate = "2026-12-10")))
        assertTrue(isPayable(StudentFee(id = "f_pend", status = FeeStatus.PENDIENTE.name, dueDate = "2026-12-20")))
        assertTrue(isPayable(StudentFee(id = "f_over", status = FeeStatus.PENDIENTE.name, dueDate = "2026-12-01")))
        assertTrue(isPayable(StudentFee(id = "f_rej", status = FeeStatus.RECHAZADO.name, dueDate = "2026-12-01")))
    }

    @Test
    fun `PartB_3 Lockscreen privacy summary hides debt amounts and overdue details for financial pushes`() {
        val reminderPrivacy = FcmNotificationManager.buildFeePrivacySummary("REMINDER", isSensitiveFee = true)
        assertFalse(reminderPrivacy.publicBody.contains("70"))
        assertFalse(reminderPrivacy.publicBody.contains("vencid", ignoreCase = true))
        assertFalse(reminderPrivacy.publicBody.contains("deuda", ignoreCase = true))
        assertEquals("Sports Athletic Lambayeque", reminderPrivacy.publicTitle)

        val announcementPrivacy = FcmNotificationManager.buildFeePrivacySummary(
            NotificationCategory.ADMINISTRATIVE.name,
            isSensitiveFee = false
        )
        assertTrue(announcementPrivacy.publicBody.contains("comunicado", ignoreCase = true))
    }

    @Test
    fun `PartB_4 FCM tokenDocumentId hashes tokens deterministically with SHA-256`() {
        val idA1 = FcmNotificationManager.tokenDocumentId("fcm_token_device_123")
        val idA2 = FcmNotificationManager.tokenDocumentId("fcm_token_device_123")
        val idB = FcmNotificationManager.tokenDocumentId("fcm_token_device_456")

        assertEquals(32, idA1.length)
        assertEquals(idA1, idA2)
        assertNotEquals(idA1, idB)
        assertTrue(idA1.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `PartB_5 LimaTime formats Timestamp in America Lima timezone`() {
        // 2026-12-16 18:30:00 UTC == 2026-12-16 13:30:00 America/Lima (01:30 p. m.)
        val utcMs = 1797445800_000L
        val formatted = LimaTime.formatTimestampPe(Timestamp(Date(utcMs)))
        assertTrue("Expected Peruvian dd/MM/yyyy format, got: $formatted", formatted.contains("16/12/2026"))
        assertTrue("Expected 01:30 in Lima, got: $formatted", formatted.contains("01:30"))
        assertEquals("Pendiente", LimaTime.formatTimestampPe(null))
    }

    @Test
    fun `PartB_6 AcademySettings includes valid notification reminder defaults and Finance summary excludes paid from pending`() {
        val settings = AcademySettings()
        assertTrue(settings.feeRemindersEnabled)
        assertEquals(3L, settings.reminderDaysBeforeDue)
        assertTrue(settings.overdueRemindersEnabled)
        assertTrue(settings.announcementPushDefaultEnabled)

        val summary = FinanceCalculators.summarize(
            fees = listOf(
                StudentFee(id = "1", finalAmountPen = 70.0, status = FeeStatus.PAGADO.name, dueDate = "2026-12-10"),
                StudentFee(id = "2", finalAmountPen = 70.0, status = FeeStatus.PENDIENTE.name, dueDate = "2026-12-28")
            ),
            todayIso = "2026-12-16"
        )
        assertEquals(70.0, summary.totalCollectedPen, 0.001)
        assertEquals(70.0, summary.totalPendingPen, 0.001)
        assertEquals(0, summary.overdueCount)
    }

    @Test
    fun `PartB_7 Announcement targeting supports CATEGORY, DISCIPLINE, SCHEDULED, and expiration fields`() {
        val ann = Announcement(
            id = "ann_1",
            title = "Torneo Sub-14",
            targetAudience = TargetAudience.CATEGORY.name,
            targetCategoryId = "cat_u14",
            targetDisciplineId = "disc_basket",
            sendPushNotification = true,
            publishStatus = "SCHEDULED",
            scheduledAtIso = "2026-12-20T09:00",
            expiresAtIso = "2026-12-30"
        )
        assertEquals(TargetAudience.CATEGORY, ann.parsedAudience)
        assertTrue(ann.sendPushNotification)
        assertEquals("SCHEDULED", ann.publishStatus)
        assertEquals("cat_u14", ann.targetCategoryId)
    }
}
