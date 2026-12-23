package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminAccessCodeLookupResult
import com.example.data.AdminAccessCodeVerifyResult
import com.example.data.AuthProfileRepository
import com.example.network.AppCheckTokenProvider
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.IdTokenProvider
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SuperAdminRecoveryFlowTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun buildRepo(uid: String = "sa_uid_1"): AuthProfileRepository {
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
        val api: BackendApiService = BackendApiClient.createService(
            baseUrl = server.url("/").toString(),
            tokenProvider = IdTokenProvider { "jwt_test_token" },
            appCheckTokenProvider = AppCheckTokenProvider { null }
        )
        return AuthProfileRepository(
            db = FirebaseFirestore.getInstance(),
            auth = FirebaseAuth.getInstance(),
            apiProvider = { api },
            currentUidProvider = { uid },
            currentDisplayNameProvider = { "Super Admin" }
        )
    }

    @Test
    fun verifyAdminAccessCode_mapsSuperAdminRecoveryRequiredExplicitly() = runBlocking {
        val repo = buildRepo()
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"SUPER_ADMIN_RECOVERY_DEDICATED_REQUIRED","message":"Use recuperación dedicada"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"INVALID_ACCESS_CODE","message":"Inválido"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"ROLE_FORBIDDEN","message":"Sin permiso"}}""")
        )

        assertEquals(
            AdminAccessCodeVerifyResult.SuperAdminRecoveryRequired,
            repo.verifyAdminAccessCode("SAL-AAAA-BBBB")
        )
        assertEquals(
            AdminAccessCodeVerifyResult.Invalid,
            repo.verifyAdminAccessCode("SAL-CCCC-DDDD")
        )
        assertEquals(
            AdminAccessCodeVerifyResult.PermissionDenied,
            repo.verifyAdminAccessCode("SAL-EEEE-FFFF")
        )
    }

    @Test
    fun fetchAdminAccessCodeForCurrentUser_trimsEmailAndRequiresAdminRole() = runBlocking {
        val repo = buildRepo()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {"items":[
                      {"id":"ac_teacher","role":"TEACHER","target_email":"  sa.test@example.invalid  ","status":"ACTIVE"},
                      {"id":"ac_admin","role":"ADMIN","target_email":"  SA.TEST@example.invalid  ","status":"ACTIVE","require_on_login":true}
                    ]}
                    """.trimIndent()
                )
        )

        val res = repo.fetchAdminAccessCodeForCurrentUser("sa.test@example.invalid")
        assertTrue(res is AdminAccessCodeLookupResult.Found)
        assertEquals("ac_admin", (res as AdminAccessCodeLookupResult.Found).code.id)
    }

    @Test
    fun fetchAdminAccessCodeForCurrentUser_ignoresNonAdminActiveCode() = runBlocking {
        val repo = buildRepo()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {"items":[
                      {"id":"ac_stu","role":"STUDENT","target_email":"sa.test@example.invalid","status":"ACTIVE"}
                    ]}
                    """.trimIndent()
                )
        )

        val res = repo.fetchAdminAccessCodeForCurrentUser("sa.test@example.invalid")
        assertEquals(AdminAccessCodeLookupResult.NotConfigured, res)
    }

    @Test
    fun fetchExistingUserProfile_rethrowsIoExceptionForCurrentUser() = runBlocking {
        val repo = buildRepo(uid = "sa_uid_1")
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        try {
            repo.fetchExistingUserProfile("sa_uid_1")
            fail("Expected IOException to propagate for current user profile lookup")
        } catch (_: IOException) {
            // Expected
        }
    }
}
