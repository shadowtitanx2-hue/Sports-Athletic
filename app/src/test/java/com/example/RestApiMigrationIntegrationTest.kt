package com.example

import com.example.data.FirestoreRepoHelpers
import com.example.data.isEligibleAnnouncementRecipient
import com.example.model.AccountStatus
import com.example.model.AnnouncementPriority
import com.example.model.FeeStatus
import com.example.model.ReviewStatus
import com.example.model.SessionStatus
import com.example.model.TargetAudience
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiErrorParser
import com.example.network.BackendApiException
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.network.IdTokenProvider
import com.example.network.RealtimeSyncBus
import com.example.security.AuthAuditTracer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RestApiMigrationIntegrationTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        BackendApiClient.setTestConfiguration(null, null)
    }

    @After
    fun tearDown() {
        BackendApiClient.setTestConfiguration(null, null)
        server.shutdown()
    }

    private fun buildService(tokenProvider: IdTokenProvider): BackendApiService =
        BackendApiClient.createService(
            baseUrl = server.url("/").toString(),
            tokenProvider = tokenProvider
        )

    @Test
    fun publicEndpoint_omitsBearerHeader_andParsesAppStatus() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "academyName": "Sports Athletic Lambayeque",
                      "timezone": "America/Lima",
                      "primaryPhone": "934349867",
                      "maintenanceEnabled": false,
                      "whatsappNumber": "51934349867"
                    }
                    """.trimIndent()
                )
        )

        val api = buildService { "should_not_be_sent_on_public_routes" }
        val response = api.getPublicAppStatus()
        val dto = BackendApiErrorParser.requireBody(response)
        val recorded = server.takeRequest()

        assertEquals("/api/v1/public/app-status", recorded.path)
        assertNull(recorded.getHeader("Authorization"))
        assertFalse(recorded.getHeader("X-Correlation-Id").isNullOrBlank())
        assertEquals("Sports Athletic Lambayeque", dto.academyName)
        assertEquals("934349867", dto.primaryPhone)
        assertFalse(dto.maintenanceEnabled)
    }

    @Test
    fun privateEndpoint_attachesBearerToken_andRetriesOnceOn401WithForcedRefresh() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"TOKEN_EXPIRED","message":"Token expirado"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "settings": {
                        "id": "main",
                        "academy_name": "Sports Athletic Lambayeque",
                        "timezone": "America/Lima",
                        "default_monthly_fee_pen": 130,
                        "default_fee_due_day": 5,
                        "izipay_enabled": false,
                        "izipay_environment": "TEST",
                        "parent_portal_enabled": false
                      }
                    }
                    """.trimIndent()
                )
        )

        val refreshCalls = mutableListOf<Boolean>()
        val api = buildService { forceRefresh ->
            refreshCalls.add(forceRefresh)
            if (forceRefresh) "fresh_firebase_jwt_token" else "stale_firebase_jwt_token"
        }

        val wrapper = BackendApiErrorParser.requireBody(api.getAdminSettings())
        val settings = BackendMappers.toAcademySettings(wrapper.settings)

        val firstReq = server.takeRequest()
        val secondReq = server.takeRequest()
        assertEquals("Bearer stale_firebase_jwt_token", firstReq.getHeader("Authorization"))
        assertEquals("Bearer fresh_firebase_jwt_token", secondReq.getHeader("Authorization"))
        assertEquals(listOf(false, true), refreshCalls)
        assertEquals(130.0, settings.defaultMonthlyFeePen, 0.01)
        assertFalse(settings.izipayEnabled)
        assertFalse(settings.parentPortalEnabled)
    }

    @Test
    fun apiErrorParser_andAuditTracer_classify403And503ResponsesCorrectly() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"PERMISSION_DENIED","message":"Rol insuficiente","correlationId":"corr_rbac_403"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"IZIPAY_DISABLED","message":"Izipay LIVE deshabilitado","correlationId":"corr_izi_503"}}""")
        )

        val api = buildService { "jwt_student" }

        try {
            BackendApiErrorParser.requireBody(api.getInventoryItems())
            fail("Expected BackendApiException 403")
        } catch (ex: BackendApiException) {
            assertEquals(403, ex.httpStatus)
            assertEquals("PERMISSION_DENIED", ex.errorCode)
            assertEquals("Rol insuficiente", ex.serverMessage)
            assertEquals("corr_rbac_403", ex.correlationId)
            assertEquals("PERMISSION_DENIED", AuthAuditTracer.classifyFirestoreErrorCode(ex))
        }

        try {
            BackendApiErrorParser.requireBody(api.createIzipaySession(mapOf("feeId" to "fee_1")))
            fail("Expected BackendApiException 503")
        } catch (ex: BackendApiException) {
            assertEquals(503, ex.httpStatus)
            assertEquals("IZIPAY_DISABLED", ex.errorCode)
            assertEquals("IZIPAY_DISABLED", AuthAuditTracer.classifyFirestoreErrorCode(ex))
        }
    }

    @Test
    fun mappers_convertPostgresRestPayloadsAcrossCoreAndExtendedDomains() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "fee_101",
                          "student_uid": "stu_1",
                          "group_id": "grp_u14",
                          "period_key": "2026-12",
                          "amount_pen": 135.5,
                          "due_date": "2026-12-05",
                          "status": "PENDIENTE",
                          "concept": "Mensualidad Diciembre",
                          "created_at": "2026-12-01T10:00:00.000Z"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "ses_101",
                          "template_id": "tpl_1",
                          "session_date": "2026-12-26",
                          "start_time": "17:30",
                          "end_time": "19:00",
                          "group_id": "grp_u14",
                          "teacher_uid": "tea_1",
                          "facility_id": "fac_1",
                          "status": "SCHEDULED"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "items": [
                        {
                          "id": "inv_101",
                          "name": "Balones N5",
                          "category": "EQUIPAMIENTO",
                          "facility_id": "fac_1",
                          "total_qty": 20,
                          "available_qty": 15,
                          "min_threshold": 5,
                          "condition": "GOOD"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )

        val api = buildService { "jwt_admin" }
        val fees = BackendApiErrorParser.requireBody(api.getStudentFees()).items.map(BackendMappers::toStudentFee)
        assertEquals(1, fees.size)
        assertEquals("fee_101", fees[0].id)
        assertEquals(2026L, fees[0].year)
        assertEquals(12L, fees[0].month)
        assertEquals(135.5, fees[0].finalAmountPen, 0.01)
        assertEquals(FeeStatus.PENDIENTE.name, fees[0].status)
        assertNotNull(fees[0].createdAt)

        val sessions = BackendApiErrorParser.requireBody(api.getClassSessions()).items.map(BackendMappers::toClassSession)
        assertEquals(1, sessions.size)
        assertEquals("2026-12-26", sessions[0].sessionDate)
        assertEquals(17L * 60L + 30L, sessions[0].startMinutes)
        assertEquals(19L * 60L, sessions[0].endMinutes)
        assertEquals(SessionStatus.SCHEDULED.name, sessions[0].status)

        val inventory = BackendApiErrorParser.requireBody(api.getInventoryItems()).items.map(BackendMappers::toInventoryItem)
        assertEquals(1, inventory.size)
        assertEquals(20L, inventory[0].quantity)
        assertEquals(5L, inventory[0].loanedQuantity)
        assertEquals(5L, inventory[0].minStock)

        val review = BackendMappers.toReview(
            mapOf("id" to "rev_1", "author_uid" to "stu_1", "rating" to 5, "comment" to "Gran academia", "published" to true)
        )
        assertEquals(ReviewStatus.APPROVED.name, review.status)

        val complaint = BackendMappers.toComplaint(
            mapOf("id" to "cmp_1", "reporter_uid" to "stu_1", "category" to "RECLAMO", "detail" to "Detalle", "status" to "RESOLVED")
        )
        assertEquals("RECLAMO", complaint.complaintType)
        assertEquals("RESOLVED", complaint.status)
    }

    @Test
    fun realtimeSyncBus_emitsInvalidationOnCallApiWrite() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"movement":{"id":"mov_1"},"totalQty":20,"availableQty":14}""")
        )
        val api = buildService { "jwt_admin" }

        val emittedTopics = mutableListOf<String>()
        val collectorJob = launch {
            RealtimeSyncBus.events.take(1).toList(emittedTopics)
        }
        yield()

        val resp = FirestoreRepoHelpers.callApi("inventory") {
            api.recordInventoryMovement(
                mapOf(
                    "itemId" to "inv_101",
                    "movementType" to "LOAN",
                    "quantity" to 1,
                    "notes" to "Préstamo de prueba"
                )
            )
        }
        collectorJob.join()

        assertEquals(14.0, (resp["availableQty"] as Number).toDouble(), 0.01)
        assertEquals(listOf("inventory"), emittedTopics)
    }

    @Test
    fun announcementEligibility_excludesGuestAndDisabledParentPortal_preservesActiveStudents() {
        val admin = UserAccount(userId = "sa_1", role = UserRole.SUPER_ADMIN.name, status = AccountStatus.ACTIVE.name)
        val student = UserAccount(userId = "stu_1", role = UserRole.STUDENT.name, status = AccountStatus.ACTIVE.name, groupId = "grp_1")
        val guest = UserAccount(userId = "gst_1", role = UserRole.GUEST.name, status = AccountStatus.ACTIVE.name)
        val parent = UserAccount(userId = "par_1", role = UserRole.PARENT.name, status = AccountStatus.ACTIVE.name)
        val suspended = UserAccount(userId = "stu_2", role = UserRole.STUDENT.name, status = AccountStatus.SUSPENDED.name)

        assertTrue(isEligibleAnnouncementRecipient(admin, TargetAudience.ALL, "sa_1", isAdminActor = true))
        assertTrue(isEligibleAnnouncementRecipient(student, TargetAudience.GROUP, "sa_1", isAdminActor = true, effectiveGroupId = "grp_1"))
        assertFalse(isEligibleAnnouncementRecipient(guest, TargetAudience.ALL, "sa_1", isAdminActor = true))
        assertFalse(isEligibleAnnouncementRecipient(parent, TargetAudience.ALL, "sa_1", isAdminActor = true, parentPortalEnabled = false))
        assertTrue(isEligibleAnnouncementRecipient(parent, TargetAudience.ALL, "sa_1", isAdminActor = true, parentPortalEnabled = true))
        assertFalse(isEligibleAnnouncementRecipient(suspended, TargetAudience.ALL, "sa_1", isAdminActor = true))
        assertEquals(AnnouncementPriority.MANDATORY.name, AnnouncementPriority.MANDATORY.name)
    }
}
