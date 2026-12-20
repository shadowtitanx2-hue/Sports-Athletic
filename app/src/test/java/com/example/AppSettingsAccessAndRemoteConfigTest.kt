package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AcademyOperationsRepository
import com.example.data.AppSettingsAccessFailureKind
import com.example.data.AppSettingsClassification
import com.example.data.AppSettingsDocumentSource
import com.example.data.AppSettingsReadState
import com.example.data.AppSettingsRemoteSnapshot
import com.example.data.AuthReadSnapshot
import com.example.data.PublicAcademyConfig
import com.example.data.PublicAppStatusFailureKind
import com.example.data.PublicAppStatusResult
import com.example.data.PublicAppStatusState
import com.example.data.PublicRemoteConfigDataSource
import com.example.data.PublicRemoteConfigFetchResult
import com.example.data.PublicRemoteConfigKeys
import com.example.model.AcademySettings
import com.example.security.AuthAuditTracer
import com.example.ui.admin.AdminAppStatusContent
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.AppStatusDraft
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class AppSettingsAccessAndRemoteConfigTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var firestore: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    @Before
    fun setUp() {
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
        firestore = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
        AuthAuditTracer.clearSessionContext()
    }

    private class FakeRemoteConfigDataSource(
        private val resultProvider: suspend () -> PublicRemoteConfigFetchResult
    ) : PublicRemoteConfigDataSource {
        var calls = 0
        override suspend fun fetchPublicConfig(): PublicRemoteConfigFetchResult {
            calls += 1
            return resultProvider()
        }
    }

    private fun buildRepo(
        remoteConfig: PublicRemoteConfigDataSource = FakeRemoteConfigDataSource {
            PublicRemoteConfigFetchResult.Failure("NOT_CONFIGURED", "Remote Config unavailable")
        },
        docSource: AppSettingsDocumentSource = AppSettingsDocumentSource {
            flowOf(AppSettingsRemoteSnapshot(exists = false))
        },
        appCheckInspector: suspend () -> String = { "TOKEN_EMITTED(len=64)" },
        tokenChecker: suspend () -> Result<Unit> = { Result.success(Unit) },
        authSnapshot: () -> AuthReadSnapshot? = { AuthReadSnapshot(uid = "uid_super_admin", isEmailVerified = true) }
    ): AcademyOperationsRepository = AcademyOperationsRepository(
        db = firestore,
        auth = auth,
        databaseId = "ai-studio-android-sportsat-test",
        remoteConfigDataSource = remoteConfig,
        appSettingsDocumentSource = docSource,
        appCheckInspector = appCheckInspector,
        idTokenFreshnessChecker = tokenChecker,
        authSnapshotProvider = authSnapshot
    )

    // 1. Lectura exitosa de appSettings/main
    @Test
    fun scenario1_successful_read_returns_verified_sensitive_and_public_settings() = runBlocking {
        val expectedSettings = AcademySettings(
            academyName = "Sports Athletic Lambayeque",
            maintenanceEnabled = false,
            whatsappNumber = "934349867",
            defaultMonthlyFeePen = 85.0,
            izipayEnabled = true,
            parentPortalEnabled = true,
            pushConfigured = true,
            emailConfigured = true
        )
        val repo = buildRepo(
            docSource = {
                flowOf(AppSettingsRemoteSnapshot(exists = true, settings = expectedSettings))
            }
        )

        val readState = repo.observeAppSettingsReadState(
            expectedProfileUid = "uid_super_admin",
            expectedProfileActive = true,
            requireVerifiedEmail = true
        ).first()

        assertTrue(readState is AppSettingsReadState.Verified)
        assertTrue(readState.isSensitiveConfigVerified)
        val verified = readState as AppSettingsReadState.Verified
        assertEquals(85.0, verified.settings.defaultMonthlyFeePen, 0.01)
        assertTrue(verified.settings.izipayEnabled)
        assertTrue(verified.settings.parentPortalEnabled)

        val publicResult = repo.observePublicAppStatusState(maxAutoRetries = 0).first()
        assertTrue(publicResult is PublicAppStatusResult.Available)
        assertTrue(publicResult.isSensitiveConfigVerified)
        assertEquals("934349867", publicResult.currentSettings?.whatsappNumber)
    }

    // 2. PERMISSION_DENIED (sin simular éxito y sin falso mantenimiento)
    @Test
    fun scenario2_permission_denied_marks_sensitive_unverified_and_does_not_simulate_success() = runBlocking {
        val repo = buildRepo(
            docSource = {
                flow {
                    throw FirebaseFirestoreException(
                        "Missing or insufficient permissions.",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED
                    )
                }
            }
        )

        val readState = repo.observeAppSettingsReadState(
            expectedProfileUid = "uid_super_admin",
            expectedProfileActive = true,
            requireVerifiedEmail = true
        ).first()

        assertTrue(readState is AppSettingsReadState.Unavailable)
        val unavailable = readState as AppSettingsReadState.Unavailable
        assertEquals(AppSettingsAccessFailureKind.PERMISSION_DENIED, unavailable.kind)
        assertEquals("PERMISSION_DENIED", unavailable.errorCode)
        assertFalse(unavailable.isSensitiveConfigVerified)
        assertTrue(unavailable.authVerified)
        assertTrue(unavailable.uidMatched)
        assertNull(unavailable.publicConfig)

        val publicResult = repo.observePublicAppStatusState(maxAutoRetries = 0).first()
        assertTrue(publicResult is PublicAppStatusResult.Unavailable)
        assertEquals(PublicAppStatusState.PERMISSION_DENIED, publicResult.state)
        assertFalse(publicResult.isConfirmedMaintenance)
        assertNull(publicResult.currentSettings)
    }

    // 3. Usuario no autenticado
    @Test
    fun scenario3_unauthenticated_user_blocked_on_verified_read_while_public_uses_remote_config() = runBlocking {
        var firestoreTouched = false
        val fakeRc = FakeRemoteConfigDataSource {
            PublicRemoteConfigFetchResult.Success(
                config = PublicAcademyConfig(
                    academyName = "Sports Athletic Lambayeque",
                    whatsappNumber = "934349867",
                    maintenanceEnabled = false,
                    sourceLabel = "REMOTE_CONFIG"
                ),
                activatedFromServer = true
            )
        }
        val repo = buildRepo(
            remoteConfig = fakeRc,
            docSource = {
                flow {
                    firestoreTouched = true
                    throw FirebaseFirestoreException(
                        "Missing or insufficient permissions.",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED
                    )
                }
            },
            authSnapshot = { null }
        )

        val readState = repo.observeAppSettingsReadState(
            expectedProfileUid = "uid_any",
            expectedProfileActive = true
        ).first()

        assertFalse("No debe consultar Firestore autenticado si currentUser es null", firestoreTouched)
        assertTrue(readState is AppSettingsReadState.Unavailable)
        val unavailable = readState as AppSettingsReadState.Unavailable
        assertEquals(AppSettingsAccessFailureKind.UNAUTHENTICATED, unavailable.kind)
        assertFalse(unavailable.authVerified)
        assertFalse(unavailable.isSensitiveConfigVerified)
        assertTrue(unavailable.remoteConfigAvailable)
        assertEquals("934349867", unavailable.publicConfig?.whatsappNumber)

        val publicResult = repo.observePublicAppStatusState(maxAutoRetries = 0).first()
        assertTrue(publicResult is PublicAppStatusResult.PublicRemoteConfigActive)
        val rcPublic = publicResult as PublicAppStatusResult.PublicRemoteConfigActive
        assertFalse(rcPublic.isSensitiveConfigVerified)
        assertFalse(rcPublic.settings.izipayEnabled)
        assertFalse(rcPublic.settings.parentPortalEnabled)
        assertEquals("934349867", rcPublic.publicConfig.whatsappNumber)
    }

    // 4. Sesión expirada, UID mismatch y correo sin verificar
    @Test
    fun scenario4_expired_session_uid_mismatch_and_unverified_email_fail_closed_before_firestore() = runBlocking {
        var firestoreTouched = false
        val neverTouchFirestore = AppSettingsDocumentSource {
            flow {
                firestoreTouched = true
                emit(AppSettingsRemoteSnapshot(exists = true, settings = AcademySettings()))
            }
        }

        val expiredRepo = buildRepo(
            docSource = neverTouchFirestore,
            tokenChecker = { Result.failure(IllegalStateException("TOKEN_EXPIRED")) },
            authSnapshot = { AuthReadSnapshot(uid = "uid_admin", isEmailVerified = true) }
        )
        val expiredState = expiredRepo.observeAppSettingsReadState(
            expectedProfileUid = "uid_admin",
            expectedProfileActive = true
        ).first() as AppSettingsReadState.Unavailable
        assertEquals(AppSettingsAccessFailureKind.SESSION_EXPIRED, expiredState.kind)
        assertFalse(expiredState.authVerified)
        assertFalse(firestoreTouched)

        val mismatchRepo = buildRepo(
            docSource = neverTouchFirestore,
            authSnapshot = { AuthReadSnapshot(uid = "uid_other", isEmailVerified = true) }
        )
        val mismatchState = mismatchRepo.observeAppSettingsReadState(
            expectedProfileUid = "uid_admin",
            expectedProfileActive = true
        ).first() as AppSettingsReadState.Unavailable
        assertEquals(AppSettingsAccessFailureKind.UID_MISMATCH, mismatchState.kind)
        assertFalse(mismatchState.uidMatched)
        assertFalse(firestoreTouched)

        val unverifiedRepo = buildRepo(
            docSource = neverTouchFirestore,
            authSnapshot = { AuthReadSnapshot(uid = "uid_admin", isEmailVerified = false) }
        )
        val unverifiedState = unverifiedRepo.observeAppSettingsReadState(
            expectedProfileUid = "uid_admin",
            expectedProfileActive = true,
            requireVerifiedEmail = true
        ).first() as AppSettingsReadState.Unavailable
        assertEquals(AppSettingsAccessFailureKind.EMAIL_UNVERIFIED, unverifiedState.kind)
        assertFalse(firestoreTouched)
    }

    // 5. App Check rechazado
    @Test
    fun scenario5_app_check_rejection_is_isolated_from_generic_permission_denied() = runBlocking {
        val preflightRejectedRepo = buildRepo(
            appCheckInspector = { "ERROR_FirebaseException_AppCheckTokenFailed" },
            docSource = {
                flowOf(AppSettingsRemoteSnapshot(exists = true, settings = AcademySettings()))
            }
        )
        val preflightState = preflightRejectedRepo.observeAppSettingsReadState(
            expectedProfileUid = "uid_super_admin",
            expectedProfileActive = true
        ).first() as AppSettingsReadState.Unavailable
        assertEquals(AppSettingsAccessFailureKind.APP_CHECK_REJECTED, preflightState.kind)
        assertEquals("APP_CHECK_REJECTED", preflightState.errorCode)
        assertFalse(preflightState.isSensitiveConfigVerified)

        val serverAppCheckRepo = buildRepo(
            appCheckInspector = { "TOKEN_EMITTED(len=64)" },
            docSource = {
                flow {
                    throw FirebaseFirestoreException(
                        "Check Permission Denied: App Check token is invalid.",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED
                    )
                }
            }
        )
        val serverState = serverAppCheckRepo.observeAppSettingsReadState(
            expectedProfileUid = "uid_super_admin",
            expectedProfileActive = true
        ).first() as AppSettingsReadState.Unavailable
        assertEquals(AppSettingsAccessFailureKind.APP_CHECK_REJECTED, serverState.kind)

        val publicResult = serverAppCheckRepo.observePublicAppStatusState(maxAutoRetries = 0).first()
        assertTrue(publicResult is PublicAppStatusResult.Unavailable)
        assertEquals(
            PublicAppStatusFailureKind.APP_CHECK_REJECTED,
            (publicResult as PublicAppStatusResult.Unavailable).failureKind
        )
    }

    // 6. Configuración pública disponible vía Remote Config
    @Test
    fun scenario6_public_config_delivered_via_remote_config_without_exposing_sensitive_controls() = runBlocking {
        val fakeRc = FakeRemoteConfigDataSource {
            PublicRemoteConfigFetchResult.Success(
                config = PublicAcademyConfig(
                    academyName = "Sports Athletic Lambayeque",
                    timezone = "America/Lima",
                    primaryPhone = "934349867",
                    maintenanceEnabled = true,
                    maintenanceMessage = "Ventana programada comunicada por Remote Config.",
                    whatsappNumber = "+51 934 349 867",
                    officialContactInfo = "Coliseo Juan Fanning García",
                    sportsTopsVisibleToStudents = false,
                    sourceLabel = "REMOTE_CONFIG"
                ),
                activatedFromServer = true
            )
        }
        val repo = buildRepo(
            remoteConfig = fakeRc,
            docSource = {
                flow {
                    throw FirebaseFirestoreException(
                        "Missing or insufficient permissions.",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED
                    )
                }
            }
        )

        val publicStatus = repo.observePublicAppStatusState(maxAutoRetries = 0).first()
        assertTrue(publicStatus is PublicAppStatusResult.PublicRemoteConfigActive)
        val active = publicStatus as PublicAppStatusResult.PublicRemoteConfigActive
        assertEquals(PublicAppStatusState.MAINTENANCE, active.state)
        assertTrue(active.isConfirmedMaintenance)
        assertFalse(active.isSensitiveConfigVerified)
        assertEquals("+51 934 349 867", active.settings.whatsappNumber)
        assertEquals("Ventana programada comunicada por Remote Config.", active.settings.maintenanceMessage)
        // Controles sensibles estrictamente bloqueados
        assertFalse(active.settings.izipayEnabled)
        assertFalse(active.settings.parentPortalEnabled)
        assertFalse(active.settings.pushConfigured)
        assertFalse(active.settings.emailConfigured)
        assertEquals("", active.settings.izipayMerchantId)
        assertEquals("", active.settings.izipayPublicKey)
        assertEquals("", active.settings.izipayEndpoint)
    }

    // 7. Configuración sensible no verificable (clasificación + UI sin simulación ni edición)
    @Test
    fun scenario7_sensitive_fields_never_in_remote_config_and_admin_ui_locks_edits() {
        val overlap = AppSettingsClassification.PUBLIC_CONFIG_FIELDS intersect
            AppSettingsClassification.SENSITIVE_INSTITUTIONAL_FIELDS
        assertTrue("Clasificación pública y sensible deben ser disjuntas", overlap.isEmpty())

        val forbiddenTokens = listOf("izipay", "parent", "push", "email", "fee", "consent", "reminder", "updated")
        PublicRemoteConfigKeys.ALL_KEYS.forEach { rcKey ->
            forbiddenTokens.forEach { forbidden ->
                assertFalse(
                    "La llave de Remote Config '$rcKey' no debe contener configuración sensible ('$forbidden')",
                    rcKey.contains(forbidden, ignoreCase = true)
                )
            }
        }

        val unavailable = AppSettingsReadState.Unavailable(
            kind = AppSettingsAccessFailureKind.PERMISSION_DENIED,
            userMessage = "Permiso denegado en Firestore al consultar appSettings/main.",
            errorCode = "PERMISSION_DENIED",
            appCheckStatus = "TOKEN_EMITTED(len=64)",
            authVerified = true,
            uidMatched = true,
            publicConfig = PublicAcademyConfig(whatsappNumber = "934349867", maintenanceEnabled = false),
            remoteConfigAvailable = true
        )

        composeTestRule.setContent {
            SportsAthleticTheme {
                AdminAppStatusContent(
                    persisted = AcademySettings(),
                    draft = AppStatusDraft(),
                    statusLogs = emptyList(),
                    isSuperAdmin = true,
                    settingsErrorMessage = unavailable.userMessage,
                    settingsDocMissing = false,
                    readState = unavailable,
                    onDraftChange = {},
                    onDiscardDraft = {},
                    onSaveSettings = {},
                    onValidationError = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithText("NO VERIFICABLE").onFirst().assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_app_status_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_remote_config_public_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("maintenance_mode_switch"))
        composeTestRule.onNodeWithTag("maintenance_mode_switch").assertIsNotEnabled()
        composeTestRule.onNodeWithTag("app_status_lazy_column")
            .performScrollToNode(hasTestTag("save_app_status_button"))
        composeTestRule.onNodeWithTag("save_app_status_button").assertIsNotEnabled()
    }

    // 8. Reintento tras recuperación de conexión (repositorio)
    @Test
    fun scenario8_retry_after_connection_recovery_restores_verified_state(): Unit = runBlocking {
        var failNetwork = true
        val repo = buildRepo(
            docSource = {
                flow {
                    if (failNetwork) {
                        throw FirebaseFirestoreException(
                            "Network unreachable",
                            FirebaseFirestoreException.Code.UNAVAILABLE
                        )
                    } else {
                        emit(
                            AppSettingsRemoteSnapshot(
                                exists = true,
                                settings = AcademySettings(
                                    academyName = "Sports Athletic Lambayeque",
                                    whatsappNumber = "934349867",
                                    parentPortalEnabled = false,
                                    izipayEnabled = false
                                )
                            )
                        )
                    }
                }
            }
        )

        val firstRead = repo.observeAppSettingsReadState(
            expectedProfileUid = "uid_super_admin",
            expectedProfileActive = true
        ).first()
        assertTrue(firstRead is AppSettingsReadState.Unavailable)
        assertEquals(
            AppSettingsAccessFailureKind.NETWORK_UNAVAILABLE,
            (firstRead as AppSettingsReadState.Unavailable).kind
        )

        failNetwork = false
        val recoveredRead = repo.observeAppSettingsReadState(
            expectedProfileUid = "uid_super_admin",
            expectedProfileActive = true
        ).first()
        assertTrue(recoveredRead is AppSettingsReadState.Verified)
        assertTrue(recoveredRead.isSensitiveConfigVerified)
        assertNotNull((recoveredRead as AppSettingsReadState.Verified).settings)
    }

    // 8b. Reintento manual desde UI administrativa tras error temporal
    @Test
    fun scenario8b_admin_ui_retry_button_recovers_to_online() {
        val unavailable = AppSettingsReadState.Unavailable(
            kind = AppSettingsAccessFailureKind.NETWORK_UNAVAILABLE,
            userMessage = "No se pudo verificar la configuración institucional por falta de conexión.",
            errorCode = "UNAVAILABLE",
            appCheckStatus = "TOKEN_EMITTED(len=64)",
            authVerified = true,
            uidMatched = true
        )
        val recovered = AppSettingsReadState.Verified(
            settings = AcademySettings(
                academyName = "Sports Athletic Lambayeque",
                whatsappNumber = "934349867",
                maintenanceEnabled = false
            )
        )
        var currentReadState: AppSettingsReadState by mutableStateOf(unavailable)
        var currentError: String? by mutableStateOf(unavailable.userMessage)
        composeTestRule.setContent {
            SportsAthleticTheme {
                AdminAppStatusContent(
                    persisted = (currentReadState as? AppSettingsReadState.Verified)?.settings ?: AcademySettings(),
                    draft = AppStatusDraft(),
                    statusLogs = emptyList(),
                    isSuperAdmin = true,
                    settingsErrorMessage = currentError,
                    settingsDocMissing = false,
                    readState = currentReadState,
                    onRetryLoadSettings = {
                        currentReadState = recovered
                        currentError = null
                    },
                    onDraftChange = {},
                    onDiscardDraft = {},
                    onSaveSettings = {},
                    onValidationError = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_app_status_retry_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("EN LÍNEA").performScrollTo().assertIsDisplayed()
    }
}
