package com.example

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminAccessCodeLookupResult
import com.example.data.AdminAccessCodeVerifyResult
import com.example.data.AuthProfileRepository
import com.example.data.LocalPreferencesStore
import com.example.model.UiState
import com.example.model.UserRole
import com.example.network.AppCheckTokenProvider
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.IdTokenProvider
import com.example.ui.auth.AdminAccessCodeVerificationModal
import com.example.ui.theme.SportsAthleticTheme
import com.example.viewmodel.AdminCodeChallenge
import com.example.viewmodel.AuthGateViewModel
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SuperAdminRecoveryFlowTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        BackendApiClient.setTestConfiguration(
            baseUrl = server.url("/").toString(),
            tokenProvider = IdTokenProvider { "jwt_test_token" },
            appCheckTokenProvider = AppCheckTokenProvider { null }
        )
    }

    @After
    fun tearDown() {
        BackendApiClient.setTestConfiguration(null, null, null)
        server.shutdown()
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

    private fun buildRepo(uid: String = "sa_uid_1", tokenProvider: IdTokenProvider = IdTokenProvider { "jwt_test_token" }): AuthProfileRepository {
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
            currentDisplayNameProvider = { "Super Admin" }
        )
    }

    private fun buildViewModel(uid: String = "sa_uid_1", tokenProvider: IdTokenProvider = IdTokenProvider { "jwt_test_token" }): AuthGateViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = buildRepo(uid, tokenProvider)
        val prefs = LocalPreferencesStore(context)
        return AuthGateViewModel(repo, prefs)
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(15)
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", condition())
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

    @Test
    fun superAdminRecovery_validCode_verifiesIdentityAndReloadsProfileWithoutPassingRecoveryCode() {
        val vm = buildViewModel(uid = "sa_uid_1")
        val recoveryCode = "SALSA-111122223333-444455556666"
        vm.seedPendingAdminChallengeForTesting(
            uid = "sa_uid_1",
            email = "eltails9000@gmail.com",
            emailVerified = true,
            displayName = "Administrador principal",
            challenge = AdminCodeChallenge(
                email = "eltails9000@gmail.com",
                codeId = "super_admin_recovery",
                isSuperAdminAccount = true,
                isSuperAdminRecovery = true
            )
        )

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "verified": true,
                      "challengeId": "sarec_ok_1",
                      "uid": "sa_uid_1",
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
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "uid": "sa_uid_1",
                      "email": "eltails9000@gmail.com",
                      "displayName": "Administrador principal",
                      "role": "SUPER_ADMIN",
                      "status": "ACTIVE",
                      "needsActivation": false,
                      "mustResetAccessCode": false
                    }
                    """.trimIndent()
                )
        )

        vm.submitAdminCodeChallenge(recoveryCode)
        waitUntil {
            vm.pendingAdminCodeChallenge.value == null &&
                vm.profileState.value is UiState.Success
        }

        val profile = (vm.profileState.value as UiState.Success).data
        assertEquals("sa_uid_1", profile.userId)
        assertEquals("eltails9000@gmail.com", profile.email)
        assertEquals(UserRole.SUPER_ADMIN, profile.parsedRole)
        assertFalse(profile.mustResetAccessCode)

        assertEquals(2, server.requestCount)
        val firstReq = server.takeRequest()
        assertEquals("/api/v1/auth/super-admin-recovery/verify", firstReq.path)
        assertTrue(firstReq.body.readUtf8().contains(recoveryCode))

        val secondReq = server.takeRequest()
        assertEquals("/api/v1/auth/session/ensure", secondReq.path)
        assertFalse(secondReq.body.readUtf8().contains(recoveryCode))
    }

    @Test
    fun superAdminRecovery_rejectsMismatchedUidEmailOrRoleFailClosed() {
        val vm = buildViewModel(uid = "sa_uid_1")

        // 1. UID mismatch
        vm.seedPendingAdminChallengeForTesting(
            uid = "sa_uid_1",
            email = "eltails9000@gmail.com",
            challenge = AdminCodeChallenge(
                email = "eltails9000@gmail.com",
                codeId = "super_admin_recovery",
                isSuperAdminAccount = true,
                isSuperAdminRecovery = true
            )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "verified": true,
                      "challengeId": "sarec_bad_uid",
                      "uid": "different_uid_999",
                      "email": "eltails9000@gmail.com",
                      "role": "SUPER_ADMIN"
                    }
                    """.trimIndent()
                )
        )
        vm.submitAdminCodeChallenge("SALSA-MISMATCH-UID-0001")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.errorMessage != null
        }
        assertEquals(1, server.requestCount)
        assertTrue(vm.pendingAdminCodeChallenge.value?.errorMessage.orEmpty().contains("no coincide"))
        server.takeRequest()

        // 2. Email mismatch
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "verified": true,
                      "challengeId": "sarec_bad_email",
                      "uid": "sa_uid_1",
                      "email": "intruder@example.invalid",
                      "role": "SUPER_ADMIN"
                    }
                    """.trimIndent()
                )
        )
        vm.submitAdminCodeChallenge("SALSA-MISMATCH-MAIL-0002")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.errorMessage != null
        }
        assertEquals(2, server.requestCount)
        assertTrue(vm.pendingAdminCodeChallenge.value?.errorMessage.orEmpty().contains("no coincide"))
        server.takeRequest()

        // 3. Role mismatch (not SUPER_ADMIN)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "verified": true,
                      "challengeId": "sarec_bad_role",
                      "uid": "sa_uid_1",
                      "email": "eltails9000@gmail.com",
                      "role": "ADMIN"
                    }
                    """.trimIndent()
                )
        )
        vm.submitAdminCodeChallenge("SALSA-MISMATCH-ROLE-0003")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.errorMessage != null
        }
        assertEquals(3, server.requestCount)
        assertNotNull(vm.pendingAdminCodeChallenge.value)
        assertNull(vm.profileState.value)
    }

    @Test
    fun superAdminRecovery_handlesNetworkErrorInvalidCodeCancellationAndDoubleSubmit() {
        val vm = buildViewModel(uid = "sa_uid_1")
        vm.seedPendingAdminChallengeForTesting(
            uid = "sa_uid_1",
            email = "eltails9000@gmail.com",
            challenge = AdminCodeChallenge(
                email = "eltails9000@gmail.com",
                codeId = "super_admin_recovery",
                isSuperAdminAccount = true,
                isSuperAdminRecovery = true
            )
        )

        // 1. Network failure resets isVerifying and keeps challenge active
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        vm.submitAdminCodeChallenge("SALSA-NETWORK-FAIL-0001")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.errorMessage != null
        }
        assertTrue(vm.pendingAdminCodeChallenge.value?.errorMessage.orEmpty().contains("conexión"))
        server.takeRequest()

        // 2. Wrong code (403) surfaces server denial message
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"INVALID_SUPER_ADMIN_RECOVERY_CODE","message":"Código de recuperación inválido."}}""")
        )
        vm.submitAdminCodeChallenge("SALSA-WRONG-CODE-0002")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.errorMessage != null
        }
        assertEquals("Código de recuperación inválido.", vm.pendingAdminCodeChallenge.value?.errorMessage)
        server.takeRequest()

        // 3. Double submit prevention while request is in-flight
        server.enqueue(
            MockResponse()
                .setBodyDelay(250, TimeUnit.MILLISECONDS)
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"INVALID_SUPER_ADMIN_RECOVERY_CODE","message":"Rechazado una sola vez."}}""")
        )
        vm.submitAdminCodeChallenge("SALSA-DOUBLE-SUBMIT-003")
        assertTrue(vm.pendingAdminCodeChallenge.value?.isVerifying == true)
        vm.submitAdminCodeChallenge("SALSA-DOUBLE-SUBMIT-003")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.errorMessage != null
        }
        assertEquals(3, server.requestCount)
        server.takeRequest()

        // 4. Cancellation via clearProfile during in-flight request never leaves stale challenge
        server.enqueue(
            MockResponse()
                .setBodyDelay(500, TimeUnit.MILLISECONDS)
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"verified":true,"challengeId":"sarec_c","uid":"sa_uid_1","email":"eltails9000@gmail.com","role":"SUPER_ADMIN"}""")
        )
        vm.submitAdminCodeChallenge("SALSA-CANCEL-TEST-0004")
        assertTrue(vm.pendingAdminCodeChallenge.value?.isVerifying == true)
        vm.clearProfile()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNull(vm.pendingAdminCodeChallenge.value)
        assertNull(vm.profileState.value)
    }

    @Test
    fun toggleSuperAdminRecoveryMode_andModalUiRespectAccountAndMandatoryLocks() {
        val vm = buildViewModel(uid = "adm_1")

        // Regular ADMIN cannot switch to SUPER_ADMIN recovery mode
        vm.seedPendingAdminChallengeForTesting(
            uid = "adm_1",
            email = "admin@sal.pe",
            challenge = AdminCodeChallenge(
                email = "admin@sal.pe",
                codeId = "ac_adm_1",
                isSuperAdminAccount = false,
                isSuperAdminRecovery = false
            )
        )
        vm.toggleSuperAdminRecoveryMode(true)
        assertFalse(vm.pendingAdminCodeChallenge.value!!.isSuperAdminRecovery)

        // SUPER_ADMIN with regular admin challenge can toggle recovery mode on & off
        vm.seedPendingAdminChallengeForTesting(
            uid = "sa_uid_1",
            email = "eltails9000@gmail.com",
            challenge = AdminCodeChallenge(
                email = "eltails9000@gmail.com",
                codeId = "ac_sa_optional",
                isSuperAdminAccount = true,
                isSuperAdminRecovery = false
            )
        )
        vm.toggleSuperAdminRecoveryMode(true)
        assertTrue(vm.pendingAdminCodeChallenge.value!!.isSuperAdminRecovery)
        vm.toggleSuperAdminRecoveryMode(false)
        assertFalse(vm.pendingAdminCodeChallenge.value!!.isSuperAdminRecovery)

        // Mandatory recovery (codeId == "super_admin_recovery") cannot be toggled off
        vm.seedPendingAdminChallengeForTesting(
            uid = "sa_uid_1",
            email = "eltails9000@gmail.com",
            challenge = AdminCodeChallenge(
                email = "eltails9000@gmail.com",
                codeId = "super_admin_recovery",
                isSuperAdminAccount = true,
                isSuperAdminRecovery = true
            )
        )
        vm.toggleSuperAdminRecoveryMode(false)
        assertTrue(vm.pendingAdminCodeChallenge.value!!.isSuperAdminRecovery)

        // Compose UI modal switching check
        val challengeState = mutableStateOf(
            AdminCodeChallenge(
                email = "eltails9000@gmail.com",
                codeId = "ac_sa_optional",
                isSuperAdminAccount = true,
                isSuperAdminRecovery = false
            )
        )
        val submitted = mutableListOf<String>()
        composeTestRule.setContent {
            SportsAthleticTheme {
                AdminAccessCodeVerificationModal(
                    challenge = challengeState.value,
                    onSubmitCode = { submitted.add(it) },
                    onSignOut = {},
                    onToggleRecoveryMode = { enabled ->
                        challengeState.value = challengeState.value.copy(
                            isSuperAdminRecovery = enabled,
                            errorMessage = null
                        )
                    }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_challenge_title")
            .assertTextContains("Código de Acceso Administrativo")
        composeTestRule.onNodeWithTag("toggle_super_admin_recovery_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_challenge_title")
            .assertTextContains("Recuperación de SUPER_ADMIN")
        composeTestRule.onNodeWithTag("toggle_super_admin_normal_button")
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_challenge_code_input")
            .performTextInput("SALSA-UI-TEST-0001")
        composeTestRule.onNodeWithTag("admin_challenge_submit_button")
            .performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("SALSA-UI-TEST-0001"), submitted)
    }

    @Test
    fun normalAdminFlow_verifiesViaAdminAccessCodeEndpointAndHandlesRecoveryRequired() {
        val vm = buildViewModel(uid = "adm_1")
        vm.seedPendingAdminChallengeForTesting(
            uid = "adm_1",
            email = "admin@sal.pe",
            challenge = AdminCodeChallenge(
                email = "admin@sal.pe",
                codeId = "ac_adm_1",
                isSuperAdminAccount = false,
                isSuperAdminRecovery = false
            )
        )

        // 1. Invalid normal admin code keeps challenge open
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"INVALID_ACCESS_CODE","message":"Código inválido"}}""")
        )
        vm.submitAdminCodeChallenge("ADMIN-BAD-CODE-01")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.errorMessage != null
        }
        assertEquals("/api/v1/auth/admin-access-codes/verify", server.takeRequest().path)
        assertFalse(vm.pendingAdminCodeChallenge.value!!.isSuperAdminRecovery)

        // 2. Valid normal admin code completes verification and reloads profile via session/ensure
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"verified":true,"codeId":"ac_adm_1","role":"ADMIN"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "uid": "adm_1",
                      "email": "admin@sal.pe",
                      "displayName": "Admin Club",
                      "role": "ADMIN",
                      "status": "ACTIVE",
                      "needsActivation": false,
                      "mustResetAccessCode": false
                    }
                    """.trimIndent()
                )
        )
        vm.submitAdminCodeChallenge("ADMIN-VALID-CODE-01")
        waitUntil {
            vm.pendingAdminCodeChallenge.value == null &&
                vm.profileState.value is UiState.Success
        }
        val adminAccount = (vm.profileState.value as UiState.Success).data
        assertEquals("adm_1", adminAccount.userId)
        assertEquals(UserRole.ADMIN, adminAccount.parsedRole)
        assertEquals("/api/v1/auth/admin-access-codes/verify", server.takeRequest().path)
        assertEquals("/api/v1/auth/session/ensure", server.takeRequest().path)

        // 3. Backend requiring SUPER_ADMIN dedicated recovery switches normal challenge into recovery mode
        vm.seedPendingAdminChallengeForTesting(
            uid = "sa_uid_1",
            email = "eltails9000@gmail.com",
            challenge = AdminCodeChallenge(
                email = "eltails9000@gmail.com",
                codeId = "ac_sa_1",
                isSuperAdminAccount = true,
                isSuperAdminRecovery = false
            )
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"SUPER_ADMIN_RECOVERY_DEDICATED_REQUIRED","message":"Use recuperación dedicada"}}""")
        )
        vm.submitAdminCodeChallenge("SAL-ANY-ADMIN-CODE")
        waitUntil {
            val ch = vm.pendingAdminCodeChallenge.value
            ch != null && !ch.isVerifying && ch.isSuperAdminRecovery
        }
        val switched = vm.pendingAdminCodeChallenge.value!!
        assertEquals("super_admin_recovery", switched.codeId)
        assertTrue(switched.isSuperAdminAccount)
        assertTrue(switched.isSuperAdminRecovery)
        assertEquals("/api/v1/auth/admin-access-codes/verify", server.takeRequest().path)
    }
}
