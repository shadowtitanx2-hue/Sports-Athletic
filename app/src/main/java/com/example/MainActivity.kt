package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AcademyOperationsRepository
import com.example.data.AiAssistantRepository
import com.example.data.AuthProfileRepository
import com.example.data.LocalPreferencesStore
import com.example.data.NoticeRepository
import com.example.data.ScheduleRepository
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.security.AuthSecurityHelpers
import com.example.security.PortalDestination
import com.example.security.authStateFlow
import com.example.security.attemptAutoSignIn
import com.example.security.configureAppCheck
import com.example.security.registerWithEmailAndPassword
import com.example.security.refreshEmailVerificationStatus
import com.example.security.resendVerificationEmail
import com.example.security.sendPasswordResetEmailClicked
import com.example.security.signInWithEmailAndPasswordClicked
import com.example.security.signOut
import com.example.ui.admin.AdminShell
import com.example.ui.auth.AdminAccessCodeVerificationModal
import com.example.ui.auth.AuthSignInScreen
import com.example.ui.auth.EmailVerificationPendingScreen
import com.example.ui.auth.FirstAccessSetupModal
import com.example.ui.auth.GuestPortalScreen
import com.example.ui.auth.InactiveAccountScreen
import com.example.ui.components.LoadingSection
import com.example.ui.components.MaintenanceScreen
import com.example.ui.components.MandatoryNoticeBlockingModal
import com.example.ui.publicsite.PublicPortalScreen
import com.example.ui.student.StudentPortalScreen
import com.example.ui.teacher.TeacherPortalScreen
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel
import com.example.viewmodel.AuthGateViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Mandatory: App Check MUST initialize before any Firebase service calls or setContent()
        configureAppCheck(this, intent)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            SportsAthleticTheme {
                SportsAthleticRootApp()
            }
        }
    }
}

@Composable
fun SportsAthleticRootApp() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val authRepo = remember(appContext) { AuthProfileRepository(appContext) }
    val opsRepo = remember(appContext) { AcademyOperationsRepository(appContext) }
    val prefsStore = remember(appContext) { LocalPreferencesStore(appContext) }
    val publicAppSettings by remember(opsRepo) { opsRepo.observePublicAppStatus() }
        .collectAsStateWithLifecycle(initialValue = null)

    val authGateVm: AuthGateViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AuthGateViewModel(authRepo, prefsStore) as T
            }
        }
    )

    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val rememberedEmail by authGateVm.rememberedEmail.collectAsStateWithLifecycle()
    val rememberEnabled by authGateVm.rememberEmailEnabled.collectAsStateWithLifecycle()
    val profileState by authGateVm.profileState.collectAsStateWithLifecycle()
    val tokenRoleClaim by authGateVm.tokenRoleClaim.collectAsStateWithLifecycle()
    val inviteMessage by authGateVm.inviteMessage.collectAsStateWithLifecycle()
    val pendingAdminChallenge by authGateVm.pendingAdminCodeChallenge.collectAsStateWithLifecycle()

    var showAuthOrPortal by remember { mutableStateOf(false) }
    var highlightEnrollment by remember { mutableStateOf(false) }
    var authBusy by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var authSuccessMessage by remember { mutableStateOf<String?>(null) }

    // Automatically enter portal when authenticated
    LaunchedEffect(currentUser) {
        if (currentUser != null) {
            showAuthOrPortal = true
        }
    }

    // Silent Credential Manager restoration when eligible, while public site remains browsable
    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { authError = null },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val performSignOut: () -> Unit = {
        signOut(credentialManager, scope) {
            authGateVm.clearProfile()
            showAuthOrPortal = false
            highlightEnrollment = false
            authError = null
        }
    }

    val maintenanceEnabled = publicAppSettings?.maintenanceEnabled == true

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (!showAuthOrPortal) {
            if (maintenanceEnabled) {
                MaintenanceScreen(
                    settings = publicAppSettings,
                    isSignedInNonAdmin = false,
                    onAdminLoginClick = {
                        highlightEnrollment = false
                        authError = null
                        showAuthOrPortal = true
                    },
                    onSignOutClick = performSignOut
                )
            } else {
                PublicPortalScreen(
                    signedInUserEmail = currentUser?.email,
                    onOpenLogin = {
                        highlightEnrollment = false
                        authError = null
                        showAuthOrPortal = true
                    },
                    onOpenPrivatePortal = {
                        highlightEnrollment = false
                        authError = null
                        showAuthOrPortal = true
                    },
                    onOpenEnrollmentInPortal = {
                        highlightEnrollment = true
                        authError = null
                        showAuthOrPortal = true
                    },
                    onSignOut = performSignOut
                )
            }
        } else if (currentUser == null) {
            // Unauthenticated gate: ZERO Firestore queries constructed here
            AuthSignInScreen(
                rememberedEmail = rememberedEmail,
                rememberEmailEnabled = rememberEnabled,
                authBusy = authBusy,
                authError = authError,
                authSuccessMessage = authSuccessMessage,
                highlightEnrollment = highlightEnrollment,
                maintenanceModeActive = maintenanceEnabled,
                onModeChanged = { isEnroll ->
                    highlightEnrollment = isEnroll
                    authError = null
                    authSuccessMessage = null
                },
                onRememberChanged = { email, enabled ->
                    authGateVm.saveRememberedEmail(email, enabled)
                },
                onSignInCredentials = { email, password, enteredAccessCode ->
                    authGateVm.setPendingSignInAccessCode(enteredAccessCode)
                    authBusy = true
                    authError = null
                    authSuccessMessage = null
                    signInWithEmailAndPasswordClicked(
                        email = email,
                        pass = password,
                        accessCode = enteredAccessCode,
                        onAuthSuccess = {
                            authBusy = false
                            authError = null
                        },
                        onAuthError = { err: String ->
                            authBusy = false
                            authError = err
                        },
                        scope = scope
                    )
                },
                onRegisterCredentials = { email, password, accessCode ->
                    authGateVm.setPendingSignInAccessCode(accessCode)
                    authBusy = true
                    authError = null
                    authSuccessMessage = null
                    registerWithEmailAndPassword(
                        email = email,
                        pass = password,
                        accessCode = accessCode,
                        onSuccess = {
                            authBusy = false
                            authSuccessMessage = "Cuenta creada. Verifica el enlace enviado a $email para activar tu acceso."
                        },
                        onError = { err: String ->
                            authGateVm.setPendingSignInAccessCode(null)
                            authBusy = false
                            authError = err
                        },
                        scope = scope
                    )
                },
                onForgotPassword = { email ->
                    authBusy = true
                    authError = null
                    authSuccessMessage = null
                    sendPasswordResetEmailClicked(
                        email = email,
                        onSuccess = { msg ->
                            authBusy = false
                            authSuccessMessage = msg
                        },
                        onError = { err ->
                            authBusy = false
                            authError = err
                        },
                        scope = scope
                    )
                },
                onBackToPublic = { showAuthOrPortal = false }
            )
        } else {
            val firebaseUser = currentUser!!
            key(firebaseUser.uid) {
                val email = firebaseUser.email?.trim()?.lowercase().orEmpty()
                val isSuperAdminPrincipal = email == AuthProfileRepository.SUPER_ADMIN_EMAIL
                var isEmailVerified by remember(firebaseUser.uid) { mutableStateOf(firebaseUser.isEmailVerified || isSuperAdminPrincipal) }
                var verifyBusy by remember(firebaseUser.uid) { mutableStateOf(false) }
                var verifyMessage by remember(firebaseUser.uid) { mutableStateOf<String?>(null) }
                var verifyError by remember(firebaseUser.uid) { mutableStateOf<String?>(null) }

                if (!isEmailVerified) {
                    EmailVerificationPendingScreen(
                        email = firebaseUser.email.orEmpty(),
                        busy = verifyBusy,
                        statusMessage = verifyMessage,
                        errorMessage = verifyError,
                        onCheckVerified = {
                            verifyBusy = true
                            verifyMessage = null
                            verifyError = null
                            refreshEmailVerificationStatus(
                                onVerified = {
                                    verifyBusy = false
                                    isEmailVerified = true
                                },
                                onNotVerifiedYet = { msg ->
                                    verifyBusy = false
                                    verifyError = msg
                                },
                                onError = { err ->
                                    verifyBusy = false
                                    verifyError = err
                                },
                                scope = scope
                            )
                        },
                        onResendVerification = {
                            verifyBusy = true
                            verifyMessage = null
                            verifyError = null
                            resendVerificationEmail(
                                onSuccess = { msg ->
                                    verifyBusy = false
                                    verifyMessage = msg
                                },
                                onError = { err ->
                                    verifyBusy = false
                                    verifyError = err
                                },
                                scope = scope
                            )
                        },
                        onSignOut = performSignOut
                    )
                } else {
                    LaunchedEffect(firebaseUser.uid, isEmailVerified) {
                        authGateVm.hydrateProfile(firebaseUser)
                    }

                    when (val st = profileState) {
                        null, is UiState.Loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                LoadingSection("Verificando cuenta institucional...")
                            }
                        }

                        is UiState.Error -> {
                            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Card(modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("No se pudo cargar tu perfil", style = MaterialTheme.typography.titleLarge)
                                        Text(st.message, style = MaterialTheme.typography.bodyMedium)
                                        Button(onClick = { authGateVm.hydrateProfile(firebaseUser) }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Reintentar")
                                        }
                                        OutlinedButton(onClick = performSignOut, modifier = Modifier.fillMaxWidth()) {
                                            Text("Cerrar Sesión")
                                        }
                                    }
                                }
                            }
                        }

                        is UiState.Success -> {
                            val account = st.data
                            val destination = AuthSecurityHelpers.resolveAuthorizedDestination(
                                account = account,
                                tokenRoleClaim = tokenRoleClaim,
                                emailVerified = isEmailVerified
                            )
                            val activeChallenge = pendingAdminChallenge
                            if (destination == PortalDestination.BLOCKED_INACTIVE || destination == PortalDestination.BLOCKED_SUSPENDED) {
                                InactiveAccountScreen(user = account, onSignOut = performSignOut)
                            } else if (activeChallenge != null) {
                                AdminAccessCodeVerificationModal(
                                    challenge = activeChallenge,
                                    onSubmitCode = { code -> authGateVm.submitAdminCodeChallenge(code) },
                                    onSignOut = performSignOut
                                )
                            } else {
                                AuthenticatedPortalShell(
                                    account = account,
                                    tokenRoleClaim = tokenRoleClaim,
                                    emailVerified = isEmailVerified,
                                    inviteMessage = inviteMessage,
                                    highlightEnrollment = highlightEnrollment && !maintenanceEnabled,
                                    publicSettingsFallback = publicAppSettings,
                                    onClaimInvite = { code -> authGateVm.claimInvite(code) },
                                    onClearInviteMessage = { authGateVm.clearInviteMessage() },
                                    onOpenPublicSite = { showAuthOrPortal = false },
                                    onSignOut = performSignOut
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedPortalShell(
    account: UserAccount,
    tokenRoleClaim: String?,
    emailVerified: Boolean,
    inviteMessage: String?,
    highlightEnrollment: Boolean,
    publicSettingsFallback: com.example.model.AcademySettings?,
    onClaimInvite: (String) -> Unit,
    onClearInviteMessage: () -> Unit,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val sessionVm: AcademySessionViewModel = viewModel(
        key = "${account.userId}_${account.role}",
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AcademySessionViewModel(
                    currentUser = account,
                    authRepo = AuthProfileRepository(appContext),
                    scheduleRepo = ScheduleRepository(appContext),
                    noticeRepo = NoticeRepository(appContext),
                    opsRepo = AcademyOperationsRepository(appContext),
                    aiRepo = AiAssistantRepository()
                ) as T
            }
        }
    )

    val liveAccountState by sessionVm.accountState.collectAsStateWithLifecycle()
    val liveAccount = (liveAccountState as? UiState.Success)?.data ?: account
    val liveSettingsState by sessionVm.appSettingsState.collectAsStateWithLifecycle()
    val liveSettings = (liveSettingsState as? UiState.Success)?.data ?: publicSettingsFallback
    val destination = AuthSecurityHelpers.resolveAuthorizedDestination(liveAccount, tokenRoleClaim, emailVerified)
    if (destination == PortalDestination.BLOCKED_INACTIVE || destination == PortalDestination.BLOCKED_SUSPENDED) {
        InactiveAccountScreen(user = liveAccount, onSignOut = onSignOut)
        return
    }

    val effectiveIsAdmin = destination == PortalDestination.SUPER_ADMIN_DASHBOARD ||
        destination == PortalDestination.ADMIN_DASHBOARD
    val maintenanceBlocked = !effectiveIsAdmin &&
        MaintenancePolicy.shouldShowMaintenance(
            maintenanceEnabled = liveSettings?.maintenanceEnabled == true,
            role = liveAccount.parsedRole
        )
    if (maintenanceBlocked) {
        MaintenanceScreen(
            settings = liveSettings,
            isSignedInNonAdmin = true,
            onAdminLoginClick = {},
            onSignOutClick = onSignOut
        )
        return
    }

    val pendingMandatory by sessionVm.pendingMandatoryNotices.collectAsStateWithLifecycle()

    // Automatic role-based redirection from server-authoritative sources
    when (destination) {
        PortalDestination.SUPER_ADMIN_DASHBOARD,
        PortalDestination.ADMIN_DASHBOARD -> AdminShell(
            vm = sessionVm,
            onOpenPublicSite = onOpenPublicSite,
            onSignOut = onSignOut
        )
        PortalDestination.TEACHER_PORTAL -> TeacherPortalScreen(
            vm = sessionVm,
            onOpenPublicSite = onOpenPublicSite,
            onSignOut = onSignOut
        )
        PortalDestination.STUDENT_PORTAL -> StudentPortalScreen(
            vm = sessionVm,
            onOpenPublicSite = onOpenPublicSite,
            onSignOut = onSignOut
        )
        PortalDestination.GUEST_ENROLLMENT_PORTAL -> GuestPortalScreen(
            user = liveAccount,
            sessionVm = sessionVm,
            inviteMessage = inviteMessage,
            initialOpenEnrollment = highlightEnrollment,
            onClaimInvite = onClaimInvite,
            onClearInviteMessage = onClearInviteMessage,
            onOpenPublicSite = onOpenPublicSite,
            onSignOut = onSignOut
        )
        PortalDestination.BLOCKED_INACTIVE,
        PortalDestination.BLOCKED_SUSPENDED -> InactiveAccountScreen(
            user = liveAccount,
            onSignOut = onSignOut
        )
    }

    // First-access activation gate for newly provisioned or reset accounts
    if (liveAccount.mustResetAccessCode && !liveAccount.isSuperAdminAccount) {
        FirstAccessSetupModal(
            user = liveAccount,
            onComplete = { code, onErr, onDone ->
                sessionVm.completeFirstAccessSetup(code, onErr, onDone)
            },
            onSignOut = onSignOut
        )
    }

    // Mandatory 5-second blocking announcement gate across ALL roles
    pendingMandatory.firstOrNull()?.let { mandatoryAnnouncement ->
        MandatoryNoticeBlockingModal(
            announcement = mandatoryAnnouncement,
            onRegisterOpened = { ann, onReady, onError ->
                sessionVm.markNoticeOpened(ann, onReady, onError)
            },
            onConfirm = { ann, deliveryId, onDone ->
                sessionVm.confirmMandatoryNotice(ann, deliveryId, onDone)
            }
        )
    }
}
