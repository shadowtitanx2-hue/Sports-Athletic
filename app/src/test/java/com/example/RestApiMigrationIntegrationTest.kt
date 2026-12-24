package com.example

import com.example.data.EngagementRepository
import com.example.data.FirestoreRepoHelpers
import com.example.data.InviteSelfRegistrationDisabledException
import com.example.data.ScheduleRepository
import com.example.data.isEligibleAnnouncementRecipient
import com.example.model.AccountStatus
import com.example.model.AnnouncementPriority
import com.example.model.ChallengeStatus
import com.example.model.FeeStatus
import com.example.model.GuardianLinkStatus
import com.example.model.LiveRankingStatus
import com.example.model.ReviewStatus
import com.example.model.SessionStatus
import com.example.model.StudentRequestStatus
import com.example.model.TargetAudience
import com.example.model.TournamentStatus
import com.example.model.ComplaintStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.network.AppCheckTokenProvider
import com.example.network.BackendApiClient
import com.example.network.BackendApiErrorParser
import com.example.network.BackendApiException
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.network.FirebaseAuthInterceptor
import com.example.network.IdTokenProvider
import com.example.network.RealtimeSyncBus
import com.example.network.isPublicApiPath
import com.example.network.isSecureTransport
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthProfileRepository
import com.example.security.ActiveSessionGuard
import com.example.security.ActiveSessionSnapshot
import com.example.security.AuthAuditTracer
import com.example.security.AuthSecurityHelpers
import com.example.security.CloudFunctionsConfig
import com.example.security.FeatureFlags
import com.example.security.PortalDestination
import com.example.security.SessionAction
import com.example.security.SessionProfileLoadState
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import okhttp3.HttpUrl.Companion.toHttpUrl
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

    private fun buildTestRepo(
        uid: String,
        tokenProvider: IdTokenProvider
    ): AuthProfileRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:testappid")
                    .setApiKey("test-api-key-only")
                    .setProjectId("test-sports-project")
                    .build()
            )
        }
        return AuthProfileRepository(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
            apiProvider = { buildService(tokenProvider = tokenProvider) },
            currentUidProvider = { uid },
            currentDisplayNameProvider = { "Usuario Test" }
        )
    }

    private fun buildService(
        appCheckTokenProvider: AppCheckTokenProvider = AppCheckTokenProvider { null },
        tokenProvider: IdTokenProvider
    ): BackendApiService =
        BackendApiClient.createService(
            baseUrl = server.url("/").toString(),
            tokenProvider = tokenProvider,
            appCheckTokenProvider = appCheckTokenProvider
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

    @Test
    fun backendApiClient_rejectsNonLoopbackCleartextHttp_andAllowsHttpsOrLoopback() {
        assertTrue(isSecureTransport("https://api.example.invalid/".toHttpUrl()))
        assertTrue(isSecureTransport("http://127.0.0.1:8080/".toHttpUrl()))
        assertTrue(isSecureTransport("http://localhost:8080/".toHttpUrl()))
        assertFalse(isSecureTransport("http://10.0.2.2:3000/".toHttpUrl()))
        assertFalse(isSecureTransport("http://api.example.invalid/".toHttpUrl()))

        try {
            BackendApiClient.createService(
                baseUrl = "http://10.0.2.2:3000/",
                tokenProvider = { "jwt_should_never_leak" }
            )
            fail("Expected IllegalArgumentException for cleartext non-loopback URL")
        } catch (ex: IllegalArgumentException) {
            assertTrue(ex.message.orEmpty().contains("HTTPS"))
        }
    }

    @Test
    fun appCheckHeader_attachedOnPrivateRequestsAndOmittedOnPublicRoutes() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"academyName":"Sports Athletic","timezone":"America/Lima"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"user":{"uid":"u1","email":"u1@example.invalid","role":"ADMIN","status":"ACTIVE"}}""")
        )

        val api = buildService(
            tokenProvider = { "jwt_private" },
            appCheckTokenProvider = { "appcheck_tok_123" }
        )

        api.getPublicAppStatus()
        val pubReq = server.takeRequest()
        assertNull(pubReq.getHeader("Authorization"))
        assertNull(pubReq.getHeader(FirebaseAuthInterceptor.APP_CHECK_HEADER))

        api.getOwnProfile()
        val privReq = server.takeRequest()
        assertEquals("Bearer jwt_private", privReq.getHeader("Authorization"))
        assertEquals("appcheck_tok_123", privReq.getHeader(FirebaseAuthInterceptor.APP_CHECK_HEADER))
    }

    @Test
    fun quotaMapper_parsesNestedUsageAndLimitsFromBackendResponse() {
        val responseMap: Map<String, Any?> = mapOf(
            "usage" to mapOf(
                "scope" to "GLOBAL",
                "admins_created" to 2,
                "teachers_created" to 5,
                "students_created" to 40,
                "parents_created" to 3
            ),
            "limits" to mapOf(
                "ADMIN" to 5,
                "TEACHER" to 30,
                "STUDENT" to 400,
                "PARENT" to 400
            )
        )
        val quota = BackendMappers.toUserCreationQuota(responseMap, "sa_1")
        assertEquals("GLOBAL", quota.id)
        assertEquals(50, quota.currentUsers)
        assertEquals(835, quota.maximumUsers)
        assertEquals(785, quota.remainingUsers)
    }

    @Test
    fun verifyAdminAccessCodeEndpoint_sendsPostAndHandles200And403() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"verified":true,"codeId":"ac_123","role":"ADMIN"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"INVALID_ACCESS_CODE","message":"Código inválido"}}""")
        )

        val api = buildService(
            tokenProvider = { "jwt_admin" },
            appCheckTokenProvider = { "appcheck_tok" }
        )

        val okBody = BackendApiErrorParser.requireBody(api.verifyAdminAccessCode(mapOf("code" to "SAL-AAAA-BBBB")))
        val okReq = server.takeRequest()
        assertEquals("POST", okReq.method)
        assertEquals("/api/v1/auth/admin-access-codes/verify", okReq.path)
        assertEquals(true, okBody["verified"])
        assertEquals("ac_123", okBody["codeId"])

        try {
            BackendApiErrorParser.requireBody(api.verifyAdminAccessCode(mapOf("code" to "SAL-0000-0000")))
            fail("Expected BackendApiException 403")
        } catch (ex: BackendApiException) {
            assertEquals(403, ex.httpStatus)
            assertEquals("INVALID_ACCESS_CODE", ex.errorCode)
        }
    }

    @Test
    fun releaseLoopbackCleartextBlocked_andPublicSubpathSpoofingRejected() = runBlocking {
        assertFalse(isSecureTransport("http://127.0.0.1:8080/".toHttpUrl(), allowLoopback = false))
        assertFalse(isSecureTransport("http://localhost:8080/".toHttpUrl(), allowLoopback = false))
        assertTrue(isSecureTransport("https://api.example.invalid/".toHttpUrl(), allowLoopback = false))

        try {
            BackendApiClient.createService(
                baseUrl = "http://127.0.0.1:8080/",
                tokenProvider = { "jwt_should_not_pass" },
                allowLoopback = false
            )
            fail("Expected IllegalArgumentException for loopback cleartext when allowLoopback=false")
        } catch (ex: IllegalArgumentException) {
            assertTrue(ex.message.orEmpty().contains("HTTPS"))
        }

        assertTrue(isPublicApiPath("/api/v1/health"))
        assertTrue(isPublicApiPath("/api/v1/public/app-status"))
        assertFalse(isPublicApiPath("/api/v1/admin/export/api/v1/public/fake"))
        assertFalse(isPublicApiPath("/api/v1/users/..%2Fpublic/app-status"))
        assertFalse(isPublicApiPath("/api/v1/other/health"))

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"ok":true}""")
        )
        val okHttp = okhttp3.OkHttpClient.Builder()
            .addInterceptor(
                FirebaseAuthInterceptor(
                    tokenProvider = { "jwt_private" },
                    appCheckTokenProvider = { "appcheck_tok" },
                    allowLoopback = true
                )
            )
            .build()
        val spoofedUrl = server.url("/api/v1/admin/export/api/v1/public/fake")
        okHttp.newCall(okhttp3.Request.Builder().url(spoofedUrl).build()).execute().close()
        val recorded = server.takeRequest()
        assertEquals("Bearer jwt_private", recorded.getHeader("Authorization"))
        assertEquals("appcheck_tok", recorded.getHeader(FirebaseAuthInterceptor.APP_CHECK_HEADER))
    }

    @Test
    fun hardcodedEmailsDoNotEscalatePrivilegesWithoutAuthoritativeRole() {
        val principalNoRole = UserAccount(
            userId = "u_sa_no_role",
            email = "eltails9000@gmail.com",
            role = "",
            status = AccountStatus.ACTIVE.name
        )
        assertFalse(principalNoRole.isSuperAdminAccount)
        assertFalse(principalNoRole.isActiveSuperAdmin)
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(principalNoRole, tokenRoleClaim = null, emailVerified = true)
        )

        val secondaryNoRole = UserAccount(
            userId = "u_adm_no_role",
            email = "shadowtitanx2@gmail.com",
            role = "",
            status = AccountStatus.ACTIVE.name
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(secondaryNoRole, tokenRoleClaim = null, emailVerified = true)
        )
    }

    @Test
    fun debugBuildConfig_pointsToRenderBackend_andNormalizesRetrofitRoot() = runBlocking {
        assertTrue(BuildConfig.DEBUG)
        assertEquals("https://sports-athletic-api.onrender.com/api/v1/", BuildConfig.BACKEND_API_BASE_URL)
        assertEquals("https://sports-athletic-api.onrender.com/", BackendApiClient.resolveBaseUrl())
        assertEquals(
            "https://sports-athletic-api.onrender.com/",
            BackendApiClient.normalizeRetrofitBaseUrl("https://sports-athletic-api.onrender.com/api/v1/")
        )
        assertEquals(
            "https://sports-athletic-api.onrender.com/",
            BackendApiClient.normalizeRetrofitBaseUrl("https://sports-athletic-api.onrender.com/api/v1")
        )
        assertEquals(
            "https://sports-athletic-api.onrender.com/",
            BackendApiClient.normalizeRetrofitBaseUrl("https://sports-athletic-api.onrender.com/")
        )

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"academyName":"Sports Athletic Lambayeque","timezone":"America/Lima"}""")
        )
        val api = BackendApiClient.createService(
            baseUrl = server.url("/api/v1/").toString(),
            tokenProvider = { null },
            appCheckTokenProvider = { null }
        )
        val status = BackendApiErrorParser.requireBody(api.getPublicAppStatus())
        val recorded = server.takeRequest()
        assertEquals("/api/v1/public/app-status", recorded.path)
        assertEquals("Sports Athletic Lambayeque", status.academyName)
    }

    @Test
    fun renderHttps_allowedInDebugAndRelease_andCleartextLanOrCloudBlocked() {
        assertTrue(isSecureTransport("https://sports-athletic-api.onrender.com/api/v1/".toHttpUrl()))
        assertTrue(isSecureTransport("https://sports-athletic-api.onrender.com/api/v1/".toHttpUrl(), allowLoopback = false))
        assertFalse(isSecureTransport("http://sports-athletic-api.onrender.com/api/v1/".toHttpUrl()))
        assertFalse(isSecureTransport("http://192.168.1.3:8080/api/v1/".toHttpUrl()))
        assertFalse(isSecureTransport("http://192.168.1.3:8080/api/v1/".toHttpUrl(), allowLoopback = false))

        assertNotNull(
            BackendApiClient.createService(
                baseUrl = "https://sports-athletic-api.onrender.com/api/v1/",
                tokenProvider = { "jwt_debug" }
            )
        )
        assertNotNull(
            BackendApiClient.createService(
                baseUrl = "https://sports-athletic-api.onrender.com/api/v1/",
                tokenProvider = { "jwt_release" },
                allowLoopback = false
            )
        )

        try {
            BackendApiClient.createService(
                baseUrl = "http://192.168.1.3:8080/api/v1/",
                tokenProvider = { "jwt_release_must_block" },
                allowLoopback = false
            )
            fail("Expected IllegalArgumentException for LAN cleartext when allowLoopback=false (RELEASE)")
        } catch (ex: IllegalArgumentException) {
            assertTrue(ex.message.orEmpty().contains("HTTPS"))
        }

        try {
            BackendApiClient.createService(
                baseUrl = "http://sports-athletic-api.onrender.com/api/v1/",
                tokenProvider = { "jwt_http_must_block" }
            )
            fail("Expected IllegalArgumentException for non-HTTPS Render URL")
        } catch (ex: IllegalArgumentException) {
            assertTrue(ex.message.orEmpty().contains("HTTPS"))
        }
    }

    @Test
    fun accessRecoveryReset_requiresSuperAdminGuard_andParsesResponse() = runBlocking {
        val superAdminUser = UserAccount(
            userId = "sa_1",
            email = "eltails9000@gmail.com",
            role = UserRole.SUPER_ADMIN.name,
            status = AccountStatus.ACTIVE.name
        )
        val regularAdmin = UserAccount(
            userId = "adm_1",
            email = "adm@example.invalid",
            role = UserRole.ADMIN.name,
            status = AccountStatus.ACTIVE.name
        )
        val teacher = UserAccount(
            userId = "tea_1",
            email = "tea@example.invalid",
            role = UserRole.TEACHER.name,
            status = AccountStatus.ACTIVE.name
        )
        val superSnap = ActiveSessionSnapshot(
            authUid = "sa_1",
            authEmail = "eltails9000@gmail.com",
            emailVerified = true,
            isSessionTransitioning = false,
            profileLoadState = SessionProfileLoadState.LOADED,
            loadedAccount = superAdminUser
        )
        assertTrue(ActiveSessionGuard.authorize(superSnap, SessionAction.MANAGE_SUPER_ADMIN_ONLY, false).isAllowed)
        assertFalse(
            ActiveSessionGuard.authorize(
                superSnap.copy(authUid = "adm_1", authEmail = "adm@example.invalid", loadedAccount = regularAdmin),
                SessionAction.MANAGE_SUPER_ADMIN_ONLY,
                false
            ).isAllowed
        )
        assertFalse(
            ActiveSessionGuard.authorize(
                superSnap.copy(authUid = "tea_1", authEmail = "tea@example.invalid", loadedAccount = teacher),
                SessionAction.MANAGE_SUPER_ADMIN_ONLY,
                false
            ).isAllowed
        )

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "userId": "tea_1",
                      "email": "tea@example.invalid",
                      "fullName": "Coach Prueba",
                      "role": "TEACHER",
                      "status": "ACTIVE",
                      "codeId": "ac_rec_1",
                      "temporaryAccessCode": "SAL-REC1-TEST",
                      "maxUses": 1,
                      "expiresAt": "2026-12-24T12:00:00.000Z",
                      "revokedPreviousCodesCount": 2
                    }
                    """.trimIndent()
                )
        )

        val repo = buildTestRepo(uid = "sa_1") { "jwt_super_admin" }

        val res = repo.resetUserAccess("tea_1")
        assertTrue(res.isSuccess)
        val data = res.getOrThrow()
        assertEquals("tea_1", data.userId)
        assertEquals("TEACHER", data.role)
        assertEquals("SAL-REC1-TEST", data.temporaryAccessCode)
        assertEquals(2, data.revokedPreviousCodesCount)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v1/users/tea_1/reset-access", req.path)
    }

    @Test
    fun recoveryVerification_routesNonAdminToRecoveryEndpoint_adminToAdminVerify_andMapsSnakeCaseFlag() = runBlocking {
        val mapped = BackendMappers.toUserAccount(
            mapOf(
                "uid" to "stu_rec",
                "email" to "stu@example.invalid",
                "role" to "STUDENT",
                "status" to "ACTIVE",
                "must_reset_access_code" to true
            )
        )
        assertTrue(mapped.mustResetAccessCode)
        assertEquals(UserRole.STUDENT, mapped.parsedRole)

        // 1. Existing TEACHER with must_reset_access_code = true -> /auth/recovery-code/verify (never /auth/invites/claim)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "user": {
                        "uid": "tea_rec",
                        "email": "tea@example.invalid",
                        "display_name": "Profesor Uno",
                        "role": "TEACHER",
                        "status": "ACTIVE",
                        "must_reset_access_code": true
                      }
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"verified":true,"codeId":"ac_rec_2","uid":"tea_rec","role":"TEACHER","mustResetAccessCode":false}""")
        )

        val teacherRepo = buildTestRepo(uid = "tea_rec") { "jwt_teacher" }
        val teaRes = teacherRepo.completeFirstAccessSetup("SAL-TEACH-9988")
        assertTrue(teaRes.isSuccess)

        assertEquals("/api/v1/auth/profile", server.takeRequest().path)
        val teaVerifyReq = server.takeRequest()
        assertEquals("POST", teaVerifyReq.method)
        assertEquals("/api/v1/auth/recovery-code/verify", teaVerifyReq.path)

        // 2. Existing ADMIN -> routes strictly to /auth/admin-access-codes/verify
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "user": {
                        "uid": "adm_rec",
                        "email": "adm@example.invalid",
                        "display_name": "Admin Uno",
                        "role": "ADMIN",
                        "status": "ACTIVE",
                        "must_reset_access_code": true
                      }
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"verified":true,"codeId":"ac_adm_2","role":"ADMIN","consumed":true}""")
        )

        val adminRepo = buildTestRepo(uid = "adm_rec") { "jwt_admin" }
        val admRes = adminRepo.completeFirstAccessSetup("SAL-ADMIN-7744")
        assertTrue(admRes.isSuccess)

        assertEquals("/api/v1/auth/profile", server.takeRequest().path)
        val admVerifyReq = server.takeRequest()
        assertEquals("POST", admVerifyReq.method)
        assertEquals("/api/v1/auth/admin-access-codes/verify", admVerifyReq.path)
    }

    @Test
    fun superAdminRecoveryVerify_callsDedicatedEndpoint_handlesErrors_andBlocksFirstAccessSetup() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "verified": true,
                      "challengeId": "sarec_101",
                      "uid": "sa_orig_uid",
                      "email": "eltails9000@gmail.com",
                      "role": "SUPER_ADMIN",
                      "status": "ACTIVE",
                      "mustResetAccessCode": false
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"SUPER_ADMIN_RECOVERY_LOCKED","message":"Código bloqueado tras demasiados intentos"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "user": {
                        "uid": "sa_orig_uid",
                        "email": "eltails9000@gmail.com",
                        "display_name": "Administrador Principal",
                        "role": "SUPER_ADMIN",
                        "status": "ACTIVE",
                        "must_reset_access_code": true
                      }
                    }
                    """.trimIndent()
                )
        )

        val repo = buildTestRepo(uid = "sa_orig_uid") { "jwt_super_admin" }

        val ok = repo.verifySuperAdminRecoveryCode("SALSA-111122223333-444455556666-777788889999")
        assertTrue(ok is com.example.data.SuperAdminRecoveryVerifyResult.Verified)
        val okData = ok as com.example.data.SuperAdminRecoveryVerifyResult.Verified
        assertEquals("sarec_101", okData.challengeId)
        assertEquals("sa_orig_uid", okData.uid)
        assertEquals("eltails9000@gmail.com", okData.email)

        val verifyReq = server.takeRequest()
        assertEquals("POST", verifyReq.method)
        assertEquals("/api/v1/auth/super-admin-recovery/verify", verifyReq.path)
        assertEquals("Bearer jwt_super_admin", verifyReq.getHeader("Authorization"))

        val locked = repo.verifySuperAdminRecoveryCode("SALSA-BADCODE00000-000000000000-000000000000")
        assertTrue(locked is com.example.data.SuperAdminRecoveryVerifyResult.Denied)
        assertEquals("SUPER_ADMIN_RECOVERY_LOCKED", (locked as com.example.data.SuperAdminRecoveryVerifyResult.Denied).errorCode)
        server.takeRequest()

        val firstSetupAttempt = repo.completeFirstAccessSetup("SALSA-111122223333-444455556666-777788889999")
        assertTrue(firstSetupAttempt.isFailure)
        assertTrue(firstSetupAttempt.exceptionOrNull() is SecurityException)
    }

    @Test
    fun phase1_mappersNormalizeBackendStatusesAndBuildDisciplineSlug() {
        assertEquals("basquetbol-sub-12", ScheduleRepository.buildDisciplineSlug("Básquetbol Sub-12", "disc_1"))
        assertEquals("disc-1", ScheduleRepository.buildDisciplineSlug("!", "disc_1"))

        val pendingLink = BackendMappers.toGuardianLink(
            mapOf("id" to "gl_1", "parent_uid" to "p1", "student_uid" to "s1", "status" to "PENDING")
        )
        assertEquals(GuardianLinkStatus.PENDING_VERIFICATION, pendingLink.parsedStatus)

        assertEquals(TournamentStatus.OPEN.name, BackendMappers.toTournament(mapOf("id" to "t1", "status" to "UPCOMING")).status)
        assertEquals(TournamentStatus.IN_PROGRESS.name, BackendMappers.toTournament(mapOf("id" to "t2", "status" to "ACTIVE")).status)
        assertEquals(TournamentStatus.COMPLETED.name, BackendMappers.toTournament(mapOf("id" to "t3", "status" to "FINISHED")).status)

        assertEquals(ComplaintStatus.RECEIVED.name, BackendMappers.toComplaint(mapOf("id" to "c1", "status" to "OPEN")).status)
        assertEquals(ComplaintStatus.UNDER_INVESTIGATION.name, BackendMappers.toComplaint(mapOf("id" to "c2", "status" to "IN_PROGRESS")).status)

        val inReviewReq = BackendMappers.toStudentRequest(mapOf("id" to "req_1", "status" to "IN_REVIEW"))
        assertEquals(StudentRequestStatus.IN_REVIEW, inReviewReq.parsedStatus)

        val ranking = BackendMappers.toPlayerRankingReport(
            mapOf(
                "id" to "rk_1",
                "season" to "2026",
                "discipline_id" to "disc_basquetbol",
                "student_uid" to "stu_1",
                "points" to 42,
                "matches_played" to 5,
                "rank_position" to 2
            )
        )
        assertEquals(LiveRankingStatus.APPROVED_PUBLISHED.name, ranking.status)
        assertFalse(ranking.publicVisibility)
        assertEquals(listOf("stu_1"), ranking.participantUids)
        assertEquals(1, ranking.entries.size)
        assertEquals(2L, ranking.entries.first().position)
        assertEquals(42.0, ranking.entries.first().score, 0.01)
    }

    @Test
    fun phase2_personalQuotaMapperAndChallengeProgressPayload() = runBlocking {
        val personalQuota = BackendMappers.toUserCreationQuota(
            mapOf(
                "scope" to "tea_1",
                "creatorUsage" to mapOf(
                    "scope" to "tea_1",
                    "currentUsers" to 1,
                    "maximumUsers" to 3,
                    "remainingUsers" to 2
                )
            ),
            "tea_1"
        )
        assertEquals("tea_1", personalQuota.id)
        assertEquals(1, personalQuota.currentUsers)
        assertEquals(3, personalQuota.maximumUsers)
        assertEquals(2, personalQuota.remainingUsers)

        val groupAnn = BackendMappers.toAnnouncement(
            mapOf("id" to "ann_g", "title" to "Aviso", "body" to "Contenido", "audience_role" to "ALL", "group_id" to "grp_a")
        )
        assertEquals(TargetAudience.GROUP.name, groupAnn.targetAudience)
        assertEquals("grp_a", groupAnn.targetGroupId)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"item":{"id":"cp_1","challenge_id":"chl_1","student_uid":"stu_a","status":"VERIFIED"}}""")
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:testappid")
                    .setApiKey("test-api-key-only")
                    .setProjectId("test-sports-project")
                    .build()
            )
        }
        val repo = EngagementRepository(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
            apiProvider = { buildService { "jwt_tea" } }
        )
        // Call underlying API directly when FirebaseAuth.currentUser is null in JVM unit test
        val apiResp = buildService { "jwt_tea" }.updateChallengeProgress(
            "chl_1",
            mapOf("status" to "VERIFIED", "note" to "Avance: 100.0", "studentUid" to "stu_a")
        )
        assertTrue(apiResp.isSuccessful)
        val recorded = server.takeRequest()
        assertEquals("PATCH", recorded.method)
        assertEquals("/api/v1/sports/challenges/chl_1/progress", recorded.path)
        val reqBody = recorded.body.readUtf8()
        assertTrue(reqBody.contains("\"studentUid\":\"stu_a\""))
        assertTrue(reqBody.contains("\"status\":\"VERIFIED\""))
        assertNotNull(repo)
    }

    @Test
    fun err01_disabledInviteSelfRegistrationReturnsTypedDomainError() = runBlocking {
        val repo = buildTestRepo(uid = "guest_0") { "jwt_none" }
        val result = repo.registerWithInvite(
            rawCode = "INVITE_CODE_12345",
            email = "nuevo@sportsathletic.pe",
            password = "Password123!"
        )
        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull()
        assertTrue(ex is InviteSelfRegistrationDisabledException)
        assertFalse(ex is UnsupportedOperationException)
        assertTrue(ex?.message.orEmpty().contains("ENABLE_BACKEND_CALLABLES=false"))
    }

    @Test
    fun featureFlags_remainStrictlyDisabled() {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
        assertFalse(FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED)
        assertFalse(FeatureFlags.ADVANCED_RANKINGS_ENABLED)
        assertFalse(CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES)
    }
}
