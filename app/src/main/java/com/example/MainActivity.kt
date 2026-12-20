package com.example

import android.Manifest
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AcademyOperationsRepository
import com.example.data.AiAssistantRepository
import com.example.data.AppSettingsAccessFailureKind
import com.example.data.AppSettingsReadState
import com.example.data.AuthProfileRepository
import com.example.data.FinanceRepository
import com.example.data.LiveSportsRepository
import com.example.data.LocalPreferencesStore
import com.example.data.NoticeRepository
import com.example.data.PublicAppStatusResult
import com.example.data.PublicAppStatusState
import com.example.data.ScheduleRepository
import com.example.data.SportsPerformanceRepository
import com.example.data.TrainingPlannerRepository
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.notifications.FcmNotificationManager
import com.example.notifications.PushDeepLinkTarget
import com.example.security.AuthSecurityHelpers
import com.example.security.AuthSessionUiState
import com.example.security.AuthSignInErrorKind
import com.example.security.GuestRestrictedReason
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.PortalDestination
import com.example.security.RootNavigationPolicy
import com.example.security.RootScreen
import com.example.security.RootTransitionKey
import com.example.security.SavedAccountRecord
import com.example.security.authStateFlow
import com.example.security.attemptAutoSignIn
import com.example.security.configureAppCheck
import com.example.security.findActivity
import com.example.security.registerWithEmailAndPassword
import com.example.security.refreshEmailVerificationStatus
import com.example.security.resendVerificationEmail
import com.example.security.sendPasswordResetEmailClicked
import com.example.security.signInWithEmailAndPasswordClicked
import com.example.security.signOut
import com.example.security.toTransitionKey
import com.example.ui.admin.AdminShell
import com.example.ui.auth.AccountSelectorScreen
import com.example.ui.auth.AdminAccessCodeVerificationModal
import com.example.ui.auth.AuthSignInScreen
import com.example.ui.auth.CinematicIntroMode
import com.example.ui.auth.CinematicIntroPolicy
import com.example.ui.auth.CinematicSplashIntro
import com.example.ui.auth.EmailVerificationPendingScreen
import com.example.ui.auth.FirstAccessSetupModal
import com.example.ui.auth.GuestAuthRequiredDialog
import com.example.ui.auth.GuestPortalScreen
import com.example.ui.auth.InactiveAccountScreen
import com.example.ui.auth.WelcomeScreen
import com.example.ui.components.CinematicBackdropIntensity
import com.example.ui.components.CinematicBackground
import com.example.ui.components.LoadingSection
import com.example.ui.components.MaintenanceScreen
import com.example.ui.components.MandatoryNoticeBlockingModal
import com.example.ui.components.SalContextualLoadingView
import com.example.ui.components.SalErrorStateCard
import com.example.ui.components.SalLoadingContext
import com.example.ui.components.SwitchAccountReauthDialog
import com.example.ui.components.UnsavedDraftsConfirmDialog
import com.example.ui.publicsite.PublicPortalScreen
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.student.StudentPortalScreen
import com.example.ui.teacher.TeacherPortalScreen
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.MaintenancePolicy
import com.example.util.SalErrorClassifier
import com.example.viewmodel.AcademySessionViewModel
import com.example.viewmodel.AuthGateViewModel
import com.example.widget.QuickRecordWidgetProvider
import com.example.widget.TeacherWidgetAction
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val deepLinkState = mutableStateOf<PushDeepLinkTarget?>(null)
    private val quickRecordLaunchNonce = mutableIntStateOf(0)
    private val pendingWidgetActionState = mutableStateOf<Pair<TeacherWidgetAction, Int>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Switch away from launch splash theme consistently on API 24-30 and API 31+
        setTheme(R.style.Theme_SportsAthletic)
        super.onCreate(savedInstanceState)
        // Mandatory: App Check MUST initialize right after super.onCreate and before any Firebase service calls or setContent()
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        FcmNotificationManager.createNotificationChannels(this)
        handleIncomingIntent(intent)

        setContent {
            SportsAthleticTheme {
                SportsAthleticRootApp(
                    deepLinkTarget = deepLinkState.value,
                    onConsumeDeepLink = { deepLinkState.value = null },
                    quickRecordLaunchNonce = quickRecordLaunchNonce.intValue,
                    widgetLaunchAction = pendingWidgetActionState.value
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        deepLinkState.value = FcmNotificationManager.parseDeepLinkIntent(incoming)
        val resolvedWidget = QuickRecordWidgetProvider.resolveAction(incoming?.action)
        if (resolvedWidget != null) {
            val nextNonce = (pendingWidgetActionState.value?.second ?: 0) + 1
            pendingWidgetActionState.value = resolvedWidget to nextNonce
            if (resolvedWidget == TeacherWidgetAction.RECORD_VIDEO) {
                quickRecordLaunchNonce.intValue += 1
            }
        }
    }
}

@Composable
fun SportsAthleticRootApp(
    deepLinkTarget: PushDeepLinkTarget? = null,
    onConsumeDeepLink: () -> Unit = {},
    quickRecordLaunchNonce: Int = 0,
    widgetLaunchAction: Pair<TeacherWidgetAction, Int>? = null
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val authRepo = remember(appContext) { AuthProfileRepository(appContext) }
    val opsRepo = remember(appContext) { AcademyOperationsRepository(appContext) }
    val prefsStore = remember(appContext) { LocalPreferencesStore(appContext) }
    var publicStatusRetryNonce by remember { mutableIntStateOf(0) }
    val publicAppStatus by remember(opsRepo, publicStatusRetryNonce) {
        opsRepo.observePublicAppStatusState()
    }.collectAsStateWithLifecycle(initialValue = PublicAppStatusResult.Loading)
    val publicAppSettings = (publicAppStatus as? PublicAppStatusResult.Available)?.settings
        ?: (publicAppStatus as? PublicAppStatusResult.PublicRemoteConfigActive)?.settings
        ?: (publicAppStatus as? PublicAppStatusResult.DefaultsActive)?.settings
    val publicStatusUnavailableInfo = (publicAppStatus as? PublicAppStatusResult.Unavailable)
        ?: (publicAppStatus as? PublicAppStatusResult.PublicRemoteConfigActive)?.firestoreDiagnostic
    val publicStatusNetworkUnavailable =
        publicStatusUnavailableInfo?.state == PublicAppStatusState.NETWORK_UNAVAILABLE
    val publicStatusUnavailable = publicAppStatus is PublicAppStatusResult.Unavailable
    val statusNoticeMessage = when (val st = publicAppStatus) {
        is PublicAppStatusResult.DefaultsActive -> st.bannerMessage
        is PublicAppStatusResult.PublicRemoteConfigActive -> if (st.firestoreDiagnostic != null) {
            "Configuración pública activa vía Remote Config. Los ajustes privados permanecen protegidos hasta verificar la lectura institucional."
        } else {
            null
        }
        is PublicAppStatusResult.Unavailable -> when (st.state) {
            PublicAppStatusState.NETWORK_UNAVAILABLE ->
                "Sin conexión temporal con el servidor. Navegación pública disponible; funciones privadas requieren conexión."
            PublicAppStatusState.PERMISSION_DENIED ->
                "Configuración institucional protegida o no verificable en este momento (no corresponde a mantenimiento)."
            else ->
                "No se pudo verificar la configuración del servicio en este momento. Funciones sensibles deshabilitadas por seguridad."
        }
        else -> null
    }
    val confirmedMaintenanceEnabled =
        (publicAppStatus as? PublicAppStatusResult.Available)?.settings?.maintenanceEnabled == true ||
            (publicAppStatus as? PublicAppStatusResult.PublicRemoteConfigActive)?.publicConfig?.maintenanceEnabled == true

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
    val savedAccounts by authGateVm.savedAccounts.collectAsStateWithLifecycle()
    val savedAccountsLoaded by authGateVm.savedAccountsLoaded.collectAsStateWithLifecycle()
    val profileState by authGateVm.profileState.collectAsStateWithLifecycle()
    val tokenRoleClaim by authGateVm.tokenRoleClaim.collectAsStateWithLifecycle()
    val inviteMessage by authGateVm.inviteMessage.collectAsStateWithLifecycle()
    val pendingAdminChallenge by authGateVm.pendingAdminCodeChallenge.collectAsStateWithLifecycle()
    val navState by authGateVm.navigationState.collectAsStateWithLifecycle()
    val isSessionTransitioning by authGateVm.isSessionTransitioning.collectAsStateWithLifecycle()

    val sessionUiState = remember(currentUser, profileState, savedAccounts) {
        authGateVm.resolveSessionUiState(currentUser)
    }

    var targetSwitchAccount by remember { mutableStateOf<SavedAccountRecord?>(null) }
    var switchBusy by remember { mutableStateOf(false) }
    var switchError by remember { mutableStateOf<String?>(null) }
    var switchInfo by remember { mutableStateOf<String?>(null) }
    var switchSuggestRemove by remember { mutableStateOf(false) }
    var fcmRebindNonce by remember { mutableIntStateOf(0) }
    var authBusy by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var authSuccessMessage by remember { mutableStateOf<String?>(null) }

    // Enter portal automatically only when an authenticated session actually changes UID
    // (preserving the cold-start account selector when 2+ accounts are saved).
    var previousAuthUid by remember { mutableStateOf(currentUser?.uid) }
    LaunchedEffect(currentUser?.uid) {
        val latestUid = currentUser?.uid
        if (latestUid != previousAuthUid) {
            if (previousAuthUid != null) {
                authGateVm.clearProfile()
                com.example.security.AuthAuditTracer.clearSessionContext()
            }
            if (latestUid != null) {
                authGateVm.endAccountSwitch()
                authGateVm.onSessionAuthenticated()
            }
        }
        previousAuthUid = latestUid
    }

    val loadedUserAccount = (profileState as? UiState.Success<UserAccount>)?.data
    val configuredDbId = remember(appContext) {
        runCatching { appContext.getString(R.string.firestore_database_id) }.getOrDefault("")
    }
    val configuredProjectId = remember {
        runCatching { com.google.firebase.FirebaseApp.getInstance().options.projectId }.getOrNull().orEmpty()
    }
    LaunchedEffect(
        currentUser?.uid,
        currentUser?.isEmailVerified,
        loadedUserAccount?.role,
        loadedUserAccount?.status,
        configuredDbId,
        configuredProjectId
    ) {
        if (currentUser == null) {
            com.example.security.AuthAuditTracer.updateSessionContext(
                role = "GUEST",
                profileStatus = "SIGNED_OUT",
                authState = "SIGNED_OUT",
                emailVerified = false,
                projectId = configuredProjectId,
                databaseId = configuredDbId
            )
        } else {
            com.example.security.AuthAuditTracer.updateSessionContext(
                role = loadedUserAccount?.role?.ifBlank { "UNKNOWN" } ?: "UNKNOWN",
                profileStatus = loadedUserAccount?.status?.ifBlank { "LOADING" } ?: "LOADING",
                authState = "AUTHENTICATED",
                emailVerified = currentUser?.isEmailVerified == true,
                projectId = configuredProjectId,
                databaseId = configuredDbId
            )
        }
    }
    // Fail-closed: only trigger institutional defaults creation once Firebase Auth email is verified
    // AND the live institutional profile explicitly confirms ACTIVE + admin role.
    val isVerifiedAdminSession = remember(currentUser?.isEmailVerified, loadedUserAccount) {
        currentUser?.isEmailVerified == true &&
            loadedUserAccount?.parsedStatus == com.example.model.AccountStatus.ACTIVE &&
            loadedUserAccount.parsedRole.isAdminAccess
    }
    var autoInitAttemptedUid by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentUser?.uid, isVerifiedAdminSession, publicAppStatus) {
        val uid = currentUser?.uid
        if (uid != null &&
            isVerifiedAdminSession &&
            publicAppStatus is PublicAppStatusResult.DefaultsActive &&
            autoInitAttemptedUid != uid
        ) {
            autoInitAttemptedUid = uid
            opsRepo.initializeAppSettingsIfMissing(
                actorName = currentUser?.displayName?.ifBlank { "Administración" } ?: "Administración"
            ).onSuccess { created ->
                if (created) {
                    publicStatusRetryNonce += 1
                }
            }
        }
    }

    // Silent Credential Manager restoration only when no remembered accounts exist on this device,
    // ensuring users with remembered accounts always see the explicit account selector when signed out.
    LaunchedEffect(Unit) {
        val initialSaved = prefsStore.savedAccounts.first()
        if (Firebase.auth.currentUser == null && initialSaved.isEmpty()) {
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
        val uidToUnbind = Firebase.auth.currentUser?.uid
        // Prepare fallback route BEFORE signOut emits null so there is no transient flash
        // (shows AccountSelectorScreen if >= 1 account is remembered, else WelcomeScreen).
        authGateVm.prepareForSignOut()
        authGateVm.clearProfile()
        com.example.security.AuthAuditTracer.clearSessionContext()
        targetSwitchAccount = null
        switchError = null
        switchInfo = null
        switchSuggestRemove = false
        authError = null
        authSuccessMessage = null
        FcmNotificationManager.clearDisplayedNotifications(appContext)
        QuickRecordWidgetProvider.clearWidgetState(appContext)
        onConsumeDeepLink()
        scope.launch {
            if (!uidToUnbind.isNullOrBlank()) {
                FcmNotificationManager.unbindTokenForUser(appContext, uidToUnbind)
            }
            prefsStore.clearTemporarySessionData()
            signOut(credentialManager, scope) {
                authGateVm.clearProfile()
                authGateVm.onSignedOut()
                publicStatusRetryNonce += 1
            }
        }
    }

    val isSignedIn = currentUser != null
    // Solo el mantenimiento confirmado (Firestore o Remote Config público) activa MaintenanceScreen.
    // Los errores PERMISSION_DENIED, App Check o de red NUNCA se interpretan como mantenimiento administrativo.
    val maintenanceEnabled = confirmedMaintenanceEnabled
    val rootScreen = remember(navState, isSignedIn, maintenanceEnabled, savedAccounts.size) {
        RootNavigationPolicy.resolveRootScreen(
            state = navState,
            isSignedIn = isSignedIn,
            maintenanceEnabled = maintenanceEnabled,
            savedAccountsCount = savedAccounts.size
        )
    }
    val reducedMotion = rememberPrefersReducedMotion()
    val transitionKey = rootScreen.toTransitionKey()
    val isSensitiveScreen = transitionKey == RootTransitionKey.AUTHENTICATED_PORTAL ||
        transitionKey == RootTransitionKey.ACCOUNT_SELECTOR
    DisposableEffect(context, isSensitiveScreen) {
        val window = context.findActivity()?.window
        if (isSensitiveScreen) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (isSensitiveScreen) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
    val activePortalEmail = (sessionUiState as? AuthSessionUiState.Authenticated)?.activeAccount?.email
        ?: currentUser?.email

    val hasSeenIntroPersisted by authGateVm.hasSeenCinematicIntro.collectAsStateWithLifecycle()
    var introVisible by remember(authGateVm) {
        mutableStateOf(CinematicIntroPolicy.shouldShowIntro(authGateVm.hasCompletedIntroInSession))
    }
    var lockedIntroMode by remember(authGateVm) {
        mutableStateOf<CinematicIntroMode?>(
            if (reducedMotion) CinematicIntroMode.REDUCED_MOTION else CinematicIntroMode.FULL
        )
    }
    LaunchedEffect(hasSeenIntroPersisted, reducedMotion, introVisible) {
        if (introVisible && hasSeenIntroPersisted == true && lockedIntroMode == CinematicIntroMode.FULL) {
            lockedIntroMode = CinematicIntroMode.SHORT
        }
    }
    val exitFadeMs = lockedIntroMode?.let { CinematicIntroPolicy.timingsFor(it).exitFadeDurationMs } ?: 320

    Box(modifier = Modifier.fillMaxSize().background(SportBlack)) {
    if (!savedAccountsLoaded && !isSignedIn) {
        Box(modifier = Modifier.fillMaxSize().background(SportBlack))
    } else {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = rootScreen.toTransitionKey(),
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(animationSpec = tween(260)) + scaleIn(
                        initialScale = 0.985f,
                        animationSpec = tween(260)
                    )) togetherWith fadeOut(animationSpec = tween(180))
                }
            },
            label = "root_navigation_transition"
        ) { targetKey ->
            when (targetKey) {
                RootTransitionKey.WELCOME -> {
                    WelcomeScreen(
                        animationsEnabled = (rootScreen == RootScreen.WELCOME && !introVisible),
                        savedAccountsCount = savedAccounts.size,
                        onOpenSavedAccounts = { authGateVm.openAccountSelector() },
                        pendingSetupMessage = statusNoticeMessage,
                        onRetryStatus = if (publicStatusUnavailableInfo != null) {
                            { publicStatusRetryNonce += 1 }
                        } else {
                            null
                        },
                        onSignInClick = {
                            authError = null
                            authSuccessMessage = null
                            authGateVm.openLogin(fromPublicSite = false)
                        },
                        onCreateAccountClick = {
                            authError = null
                            authSuccessMessage = null
                            authGateVm.openInviteRegistration(fromPublicSite = false)
                        },
                        onContinueAsGuestClick = {
                            authGateVm.continueAsGuest()
                        }
                    )
                }

                RootTransitionKey.ACCOUNT_SELECTOR -> {
                    val isSuperAdminAuthorized = authGateVm.isCurrentSessionAuthorizedSuperAdmin(currentUser)
                    AccountSelectorScreen(
                        savedAccounts = savedAccounts,
                        isSignedIn = isSignedIn,
                        activeUid = currentUser?.uid,
                        activeEmail = activePortalEmail,
                        isSuperAdminAuthorized = isSuperAdminAuthorized,
                        onContinueActive = { authGateVm.dismissAccountSelector() },
                        onSelectInactiveAccount = { rec ->
                            switchError = null
                            switchInfo = null
                            switchSuggestRemove = false
                            targetSwitchAccount = rec
                        },
                        onRemoveAccount = { rec ->
                            authGateVm.removeSavedAccount(
                                uidOrEmail = rec.uid.ifBlank { rec.email },
                                isSuperAdminActive = isSuperAdminAuthorized
                            )
                        },
                        onClearAllAccounts = {
                            authGateVm.clearAllSavedAccounts()
                        },
                        onAddAccount = {
                            if (authGateVm.canAddAnotherAccount(isSuperAdminActive = isSuperAdminAuthorized)) {
                                authError = null
                                authSuccessMessage = null
                                authGateVm.openAddAccountFromSelector()
                            }
                        },
                        onUseOtherAccount = {
                            authError = null
                            authSuccessMessage = null
                            authGateVm.openUseOtherAccountFromSelector()
                        },
                        onGoToWelcome = { authGateVm.openWelcomeFromAccountSelector() }
                    )
                }

                RootTransitionKey.MAINTENANCE -> {
                    MaintenanceScreen(
                        settings = publicAppSettings,
                        isSignedInNonAdmin = false,
                        statusUnavailable = publicStatusUnavailable && !confirmedMaintenanceEnabled,
                        unavailableInfo = if (!confirmedMaintenanceEnabled) publicStatusUnavailableInfo else null,
                        onRetryVerification = { publicStatusRetryNonce += 1 },
                        onAdminLoginClick = {
                            authError = null
                            authSuccessMessage = null
                            if (isSignedIn) {
                                authGateVm.returnToPrivatePortal(highlightEnrollment = false)
                            } else {
                                authGateVm.openLogin(fromPublicSite = false)
                            }
                        },
                        onSignOutClick = performSignOut
                    )
                }

                RootTransitionKey.PUBLIC_SITE -> {
                    PublicPortalScreen(
                        signedInUserEmail = activePortalEmail,
                        onOpenLogin = {
                            authError = null
                            authSuccessMessage = null
                            if (isSignedIn) {
                                authGateVm.returnToPrivatePortal(highlightEnrollment = false)
                            } else {
                                authGateVm.openLogin(fromPublicSite = true)
                            }
                        },
                        onOpenPrivatePortal = {
                            authError = null
                            authSuccessMessage = null
                            if (isSignedIn) {
                                authGateVm.returnToPrivatePortal(highlightEnrollment = false)
                            } else {
                                authGateVm.requestRestrictedSectionAsGuest(GuestRestrictedReason.PRIVATE_PORTAL)
                            }
                        },
                        onOpenEnrollmentInPortal = {
                            authError = null
                            authSuccessMessage = null
                            if (isSignedIn) {
                                authGateVm.returnToPrivatePortal(highlightEnrollment = true)
                            } else {
                                authGateVm.requestRestrictedSectionAsGuest(GuestRestrictedReason.ENROLLMENT)
                            }
                        },
                        onSignOut = performSignOut,
                        configuredWhatsAppNumber = when (val st = publicAppStatus) {
                            is PublicAppStatusResult.Available -> st.settings.whatsappNumber
                            is PublicAppStatusResult.PublicRemoteConfigActive -> st.publicConfig.whatsappNumber
                            else -> ""
                        },
                        pendingSetupMessage = statusNoticeMessage,
                        onRetryStatus = if (publicStatusUnavailableInfo != null) {
                            { publicStatusRetryNonce += 1 }
                        } else {
                            null
                        }
                    )
                }

                RootTransitionKey.AUTH -> {
                    // Freeze mode during exit fade so the title does not flicker when navigating back
                    val isSpecialAccountFlow = navState.isAddingAccountMode || navState.isUsingOtherAccountMode
                    var lastRegisterMode by remember {
                        mutableStateOf(rootScreen == RootScreen.AUTH_REGISTER_INVITE && !isSpecialAccountFlow)
                    }
                    if (rootScreen == RootScreen.AUTH_LOGIN || rootScreen == RootScreen.AUTH_REGISTER_INVITE) {
                        lastRegisterMode = (rootScreen == RootScreen.AUTH_REGISTER_INVITE) && !isSpecialAccountFlow
                    }
                    val backCd = when {
                        RootNavigationPolicy.shouldReturnBackToAccountSelector(navState, savedAccounts.size) ->
                            stringResource(R.string.welcome_back_to_selector_cd)
                        isSpecialAccountFlow && isSignedIn -> stringResource(R.string.welcome_back_to_portal_cd)
                        RootNavigationPolicy.shouldReturnBackToPublicSite(navState, isSignedIn) ->
                            stringResource(R.string.welcome_back_to_public_cd)
                        else -> stringResource(R.string.welcome_back_to_welcome_cd)
                    }
                    AuthSignInScreen(
                        rememberedEmail = if (isSpecialAccountFlow) "" else rememberedEmail,
                        rememberEmailEnabled = if (navState.isUsingOtherAccountMode) false else rememberEnabled,
                        authBusy = authBusy,
                        authError = authError,
                        authSuccessMessage = authSuccessMessage,
                        highlightEnrollment = lastRegisterMode,
                        maintenanceModeActive = confirmedMaintenanceEnabled,
                        serviceStatusUnverified = !confirmedMaintenanceEnabled && publicStatusUnavailable,
                        isAddingAccount = navState.isAddingAccountMode,
                        isUsingOtherAccount = navState.isUsingOtherAccountMode,
                        savedAccountsAtLimit = !authGateVm.canAddAnotherAccount(
                            isSuperAdminActive = authGateVm.isCurrentSessionAuthorizedSuperAdmin(currentUser)
                        ),
                        backContentDescription = backCd,
                        onModeChanged = { isEnroll ->
                            authGateVm.switchAuthMode(isEnroll)
                            authError = null
                            authSuccessMessage = null
                        },
                        onRememberChanged = { email, enabled ->
                            authGateVm.setShouldRememberNextLogin(
                                if (navState.isAddingAccountMode) true else enabled
                            )
                            if (!isSpecialAccountFlow) {
                                authGateVm.saveRememberedEmail(email, enabled)
                            }
                        },
                        onSignInCredentials = { email, password, enteredAccessCode ->
                            val isSuperActive = authGateVm.isCurrentSessionAuthorizedSuperAdmin(currentUser)
                            if (navState.isAddingAccountMode && !authGateVm.canAddAnotherAccount(email, isSuperAdminActive = isSuperActive)) {
                                authError = "Límite de $MAX_SAVED_ACCOUNTS cuentas recordadas alcanzado. Quita una cuenta para agregar otra o elige «Usar otra cuenta»."
                                return@AuthSignInScreen
                            }
                            if (navState.isAddingAccountMode) {
                                authGateVm.setShouldRememberNextLogin(true)
                            }
                            val previousUid = Firebase.auth.currentUser?.uid
                            val previousEmail = Firebase.auth.currentUser?.email?.trim()?.lowercase()
                            val switchingUser = !previousUid.isNullOrBlank() &&
                                previousEmail != email.trim().lowercase()
                            authGateVm.setPendingSignInAccessCode(enteredAccessCode)
                            authBusy = true
                            authError = null
                            authSuccessMessage = null
                            scope.launch {
                                if (switchingUser && !previousUid.isNullOrBlank()) {
                                    authGateVm.beginAccountSwitch()
                                    FcmNotificationManager.unbindTokenForUser(appContext, previousUid)
                                }
                                signInWithEmailAndPasswordClicked(
                                    email = email,
                                    pass = password,
                                    accessCode = enteredAccessCode,
                                    onAuthSuccess = {
                                        authBusy = false
                                        authError = null
                                        if (switchingUser) {
                                            FcmNotificationManager.clearDisplayedNotifications(appContext)
                                            QuickRecordWidgetProvider.clearWidgetState(appContext)
                                            onConsumeDeepLink()
                                            authGateVm.clearTemporarySessionData()
                                            authGateVm.clearProfile()
                                            authGateVm.endAccountSwitch()
                                        }
                                        authGateVm.onSessionAuthenticated()
                                    },
                                    onAuthError = { err: String ->
                                        authBusy = false
                                        authError = err
                                        authGateVm.endAccountSwitch()
                                        if (switchingUser && !previousUid.isNullOrBlank() &&
                                            Firebase.auth.currentUser?.uid == previousUid
                                        ) {
                                            fcmRebindNonce += 1
                                        }
                                    },
                                    scope = scope
                                )
                            }
                        },
                        onRegisterCredentials = { email, password, accessCode ->
                            if (Firebase.auth.currentUser != null) {
                                authError = "Ya tienes una sesión activa. Cierra sesión primero o comparte el código con la persona invitada para crear su cuenta."
                                return@AuthSignInScreen
                            }
                            if (navState.isAddingAccountMode && !authGateVm.canAddAnotherAccount(email)) {
                                authError = "Límite de $MAX_SAVED_ACCOUNTS cuentas alcanzado. Quita una cuenta guardada para agregar otra."
                                return@AuthSignInScreen
                            }
                            authBusy = true
                            authError = null
                            authSuccessMessage = null
                            authGateVm.registerWithInvite(
                                rawCode = accessCode,
                                email = email,
                                password = password,
                                onSuccess = { msg ->
                                    authBusy = false
                                    if (Firebase.auth.currentUser != null) {
                                        authGateVm.onSessionAuthenticated()
                                    }
                                    authSuccessMessage = msg
                                },
                                onError = { err: String ->
                                    authBusy = false
                                    authError = err
                                }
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
                        onBackToPublic = {
                            authError = null
                            authSuccessMessage = null
                            authGateVm.navigateBackFromAuth(isSignedIn = currentUser != null)
                        }
                    )
                }

                RootTransitionKey.AUTHENTICATED_PORTAL -> {
                    val firebaseUser = currentUser ?: return@AnimatedContent
            key(firebaseUser.uid) {
                var isEmailVerified by remember(firebaseUser.uid) { mutableStateOf(firebaseUser.isEmailVerified) }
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
                            CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    SalContextualLoadingView(
                                        context = SalLoadingContext.PROFILE,
                                        reducedMotion = reducedMotion,
                                        modifier = Modifier.widthIn(max = 520.dp)
                                    )
                                }
                            }
                        }

                        is UiState.Error -> {
                            val friendlyError = remember(st.message) {
                                SalErrorClassifier.classify(
                                    rawMessage = st.message,
                                    subject = "tu perfil institucional"
                                )
                            }
                            CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    SalErrorStateCard(
                                        error = friendlyError,
                                        onRetry = { authGateVm.hydrateProfile(firebaseUser) },
                                        secondaryLabel = "Cerrar Sesión",
                                        onSecondaryAction = performSignOut,
                                        modifier = Modifier.widthIn(max = 480.dp)
                                    )
                                }
                            }
                        }

                        is UiState.Success -> {
                            val account = st.data
                            if (isSessionTransitioning || account.userId != firebaseUser.uid) {
                                LaunchedEffect(firebaseUser.uid, account.userId, isSessionTransitioning) {
                                    if (!isSessionTransitioning) {
                                        authGateVm.clearProfile()
                                        authGateVm.hydrateProfile(firebaseUser)
                                    }
                                }
                                CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
                                    Box(
                                        modifier = Modifier.fillMaxSize().padding(20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        SalContextualLoadingView(
                                            context = SalLoadingContext.PROFILE,
                                            reducedMotion = reducedMotion,
                                            modifier = Modifier.widthIn(max = 520.dp)
                                        )
                                    }
                                }
                            } else {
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
                                    savedAccounts = savedAccounts,
                                    tokenRoleClaim = tokenRoleClaim,
                                    emailVerified = isEmailVerified,
                                    inviteMessage = inviteMessage,
                                    highlightEnrollment = navState.highlightEnrollmentForAuthenticatedGuest && !maintenanceEnabled,
                                    activeSessionProvider = {
                                        authGateVm.buildActiveSessionSnapshot(
                                            firebaseUser = Firebase.auth.currentUser,
                                            databaseId = com.example.security.AuthAuditTracer.currentSessionContext().databaseId
                                        )
                                    },
                                    publicSettingsFallback = publicAppSettings,
                                    publicStatusUnavailable = publicStatusUnavailable,
                                    publicStatusUnavailableInfo = publicStatusUnavailableInfo,
                                    onRetryServiceStatus = { publicStatusRetryNonce += 1 },
                                    deepLinkTarget = deepLinkTarget,
                                    onConsumeDeepLink = onConsumeDeepLink,
                                    quickRecordLaunchNonce = quickRecordLaunchNonce,
                                    widgetLaunchAction = widgetLaunchAction,
                                    onClaimInvite = { code -> authGateVm.claimInvite(code, firebaseUser) },
                                    onClearInviteMessage = { authGateVm.clearInviteMessage() },
                                    onOpenPublicSite = { authGateVm.openPublicSiteWhileSignedIn() },
                                    onAddAccount = {
                                        val isSuperActive = authGateVm.isCurrentSessionAuthorizedSuperAdmin(firebaseUser)
                                        if (authGateVm.canAddAnotherAccount(isSuperAdminActive = isSuperActive)) {
                                            authError = null
                                            authSuccessMessage = null
                                            authGateVm.openAddAccount()
                                        }
                                    },
                                    onUseOtherAccount = {
                                        authError = null
                                        authSuccessMessage = null
                                        authGateVm.openUseOtherAccount()
                                    },
                                    onSwitchAccount = { rec ->
                                        switchError = null
                                        switchInfo = null
                                        switchSuggestRemove = false
                                        targetSwitchAccount = rec
                                    },
                                    onRemoveSavedAccount = { rec ->
                                        val isSuperActive = authGateVm.isCurrentSessionAuthorizedSuperAdmin(firebaseUser)
                                        authGateVm.removeSavedAccount(
                                            uidOrEmail = rec.uid.ifBlank { rec.email },
                                            isSuperAdminActive = isSuperActive
                                        )
                                    },
                                    onClearAllSavedAccounts = {
                                        authGateVm.clearAllSavedAccounts()
                                    },
                                    onLiveAccountSynced = { liveAcc ->
                                        authGateVm.syncLiveAccountMetadata(
                                            account = liveAcc,
                                            photoUrl = firebaseUser.photoUrl?.toString(),
                                            activeFirebaseUser = firebaseUser
                                        )
                                    },
                                    fcmRebindNonce = fcmRebindNonce,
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
        }
    }
    }

    AnimatedVisibility(
        visible = introVisible,
        enter = EnterTransition.None,
        exit = if (reducedMotion) {
            fadeOut(animationSpec = tween(exitFadeMs))
        } else {
            fadeOut(animationSpec = tween(exitFadeMs)) +
                scaleOut(targetScale = 1.04f, animationSpec = tween(exitFadeMs))
        },
        modifier = Modifier.fillMaxSize()
    ) {
        val resolvedMode = lockedIntroMode
        if (resolvedMode == null) {
            Box(modifier = Modifier.fillMaxSize().background(SportBlack))
        } else {
            CinematicSplashIntro(
                mode = resolvedMode,
                onIntroFinished = {
                    authGateVm.markIntroCompletedInSession()
                    introVisible = false
                }
            )
        }
    }
    }

    if (!isSignedIn) {
        navState.guestAuthPrompt?.let { reason ->
            GuestAuthRequiredDialog(
                reason = reason,
                onDismiss = { authGateVm.dismissGuestAuthPrompt() },
                onSignInClick = {
                    authError = null
                    authSuccessMessage = null
                    authGateVm.openLogin(fromPublicSite = true)
                },
                onCreateAccountClick = {
                    authError = null
                    authSuccessMessage = null
                    authGateVm.openInviteRegistration(fromPublicSite = true)
                }
            )
        }
    }

    targetSwitchAccount?.let { target ->
        SwitchAccountReauthDialog(
            targetAccount = target,
            busy = switchBusy,
            errorText = switchError,
            infoText = switchInfo,
            isSignedIn = isSignedIn,
            suggestRemoveFromDevice = switchSuggestRemove,
            onDismiss = {
                if (!switchBusy) {
                    targetSwitchAccount = null
                    switchError = null
                    switchInfo = null
                    switchSuggestRemove = false
                }
            },
            onForgotPassword = {
                if (!switchBusy) {
                    switchBusy = true
                    switchError = null
                    switchInfo = null
                    sendPasswordResetEmailClicked(
                        email = target.normalizedEmail,
                        onSuccess = { msg ->
                            switchBusy = false
                            switchInfo = msg
                        },
                        onError = { err ->
                            switchBusy = false
                            switchError = err
                        },
                        scope = scope
                    )
                }
            },
            onUseOtherAccount = {
                if (!switchBusy) {
                    targetSwitchAccount = null
                    switchError = null
                    switchInfo = null
                    switchSuggestRemove = false
                    authError = null
                    authSuccessMessage = null
                    if (transitionKey == RootTransitionKey.ACCOUNT_SELECTOR) {
                        authGateVm.openUseOtherAccountFromSelector()
                    } else {
                        authGateVm.openUseOtherAccount()
                    }
                }
            },
            onRemoveFromDevice = {
                if (!switchBusy) {
                    authGateVm.removeSavedAccount(
                        uidOrEmail = target.uid.ifBlank { target.email },
                        isSuperAdminActive = authGateVm.isCurrentSessionAuthorizedSuperAdmin(currentUser)
                    )
                    targetSwitchAccount = null
                    switchError = null
                    switchInfo = null
                    switchSuggestRemove = false
                }
            },
            onConfirmPasswordSwitch = { pass, accessCode ->
                switchBusy = true
                switchError = null
                switchInfo = null
                switchSuggestRemove = false
                authGateVm.setShouldRememberNextLogin(true)
                if (accessCode.isNotBlank()) {
                    authGateVm.setPendingSignInAccessCode(accessCode)
                }
                val previousUid = Firebase.auth.currentUser?.uid
                val isSwitchingActive = !previousUid.isNullOrBlank() && previousUid != target.uid
                scope.launch {
                    if (isSwitchingActive && !previousUid.isNullOrBlank()) {
                        authGateVm.beginAccountSwitch()
                        FcmNotificationManager.unbindTokenForUser(appContext, previousUid)
                    }
                    signInWithEmailAndPasswordClicked(
                        email = target.normalizedEmail,
                        pass = pass,
                        accessCode = accessCode,
                        onAuthSuccess = {
                            switchBusy = false
                            switchError = null
                            switchInfo = null
                            switchSuggestRemove = false
                            targetSwitchAccount = null
                            FcmNotificationManager.clearDisplayedNotifications(appContext)
                            QuickRecordWidgetProvider.clearWidgetState(appContext)
                            onConsumeDeepLink()
                            authGateVm.clearTemporarySessionData()
                            authGateVm.clearProfile()
                            authGateVm.endAccountSwitch()
                            authGateVm.onSessionAuthenticated()
                        },
                        onAuthError = { err ->
                            switchBusy = false
                            switchError = err
                            authGateVm.endAccountSwitch()
                            if (isSwitchingActive && !previousUid.isNullOrBlank() &&
                                Firebase.auth.currentUser?.uid == previousUid
                            ) {
                                fcmRebindNonce += 1
                            }
                        },
                        onAuthErrorDetail = { detail ->
                            switchSuggestRemove = detail.kind == AuthSignInErrorKind.USER_NOT_FOUND ||
                                detail.kind == AuthSignInErrorKind.USER_DISABLED
                        },
                        scope = scope
                    )
                }
            }
        )
    }
}

@Composable
private fun AuthenticatedPortalShell(
    account: UserAccount,
    savedAccounts: List<SavedAccountRecord>,
    tokenRoleClaim: String?,
    emailVerified: Boolean,
    inviteMessage: String?,
    highlightEnrollment: Boolean,
    publicSettingsFallback: com.example.model.AcademySettings?,
    publicStatusUnavailable: Boolean = false,
    publicStatusUnavailableInfo: PublicAppStatusResult.Unavailable? = null,
    onRetryServiceStatus: () -> Unit = {},
    deepLinkTarget: PushDeepLinkTarget?,
    onConsumeDeepLink: () -> Unit,
    quickRecordLaunchNonce: Int = 0,
    widgetLaunchAction: Pair<TeacherWidgetAction, Int>? = null,
    onClaimInvite: (String) -> Unit,
    onClearInviteMessage: () -> Unit,
    onOpenPublicSite: () -> Unit,
    onAddAccount: () -> Unit,
    onUseOtherAccount: () -> Unit,
    onSwitchAccount: (SavedAccountRecord) -> Unit,
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit,
    onClearAllSavedAccounts: () -> Unit,
    onLiveAccountSynced: (UserAccount) -> Unit,
    fcmRebindNonce: Int = 0,
    activeSessionProvider: (() -> com.example.security.ActiveSessionSnapshot)? = null,
    onSignOut: () -> Unit
) {
    val appContext = LocalContext.current.applicationContext
    val sessionScopeKey = "${account.userId}_${account.role}"
    val sessionStoreOwner = remember(sessionScopeKey) {
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(sessionStoreOwner) {
        onDispose {
            sessionStoreOwner.viewModelStore.clear()
        }
    }
    val sessionVm: AcademySessionViewModel = viewModel(
        viewModelStoreOwner = sessionStoreOwner,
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
                    aiRepo = AiAssistantRepository(),
                    perfRepo = SportsPerformanceRepository(appContext),
                    financeRepo = FinanceRepository(appContext),
                    liveRepo = LiveSportsRepository(appContext),
                    plannerRepo = TrainingPlannerRepository(appContext),
                    expansionRepos = com.example.data.AcademyExpansionRepos(appContext),
                    activeSessionProvider = activeSessionProvider
                ) as T
            }
        }
    )

    var pendingUnsavedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val guardDrafts: (() -> Unit) -> Unit = { action ->
        if (sessionVm.hasUnsavedDrafts()) {
            pendingUnsavedAction = action
        } else {
            action()
        }
    }

    val liveAccountState by sessionVm.accountState.collectAsStateWithLifecycle()
    val liveAccount = (liveAccountState as? UiState.Success)?.data ?: account
    val liveReadState by sessionVm.appSettingsReadState.collectAsStateWithLifecycle()
    val liveSettingsState by sessionVm.appSettingsState.collectAsStateWithLifecycle()
    val verifiedLiveSettings = (liveReadState as? AppSettingsReadState.Verified)?.settings
    val liveSettings = verifiedLiveSettings
        ?: (liveReadState as? AppSettingsReadState.Unavailable)?.publicConfig?.toSafePublicAcademySettings()
        ?: publicSettingsFallback
    val prefsState by sessionVm.preferencesState.collectAsStateWithLifecycle()
    val allowPush = (prefsState as? UiState.Success)?.data?.allowPush ?: false

    val prefsStore = remember(appContext) { com.example.data.LocalPreferencesStore(appContext) }
    val notificationPermissionAsked by prefsStore.notificationPermissionAsked
        .collectAsStateWithLifecycle(initialValue = true)
    val coroutineScope = rememberCoroutineScope()

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        coroutineScope.launch {
            prefsStore.markNotificationPermissionAsked()
            if (granted) {
                FcmNotificationManager.syncTokenForActiveUser(appContext, liveAccount.userId, allowPush)
            }
        }
    }

    LaunchedEffect(
        liveAccount.userId,
        liveAccount.nombres,
        liveAccount.apellidos,
        liveAccount.email,
        liveAccount.role,
        liveAccount.status
    ) {
        if (liveAccountState is UiState.Success) {
            onLiveAccountSynced(liveAccount)
        }
    }

    LaunchedEffect(liveAccount.userId, allowPush, fcmRebindNonce, notificationPermissionAsked) {
        if (allowPush && !notificationPermissionAsked &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !FcmNotificationManager.hasPostNotificationsPermission(appContext)
        ) {
            prefsStore.markNotificationPermissionAsked()
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        FcmNotificationManager.syncTokenForActiveUser(appContext, liveAccount.userId, allowPush)
    }

    var studentDeepTab by remember(liveAccount.userId) { mutableIntStateOf(0) }
    var studentDeepMoreSubTab by remember(liveAccount.userId) { mutableIntStateOf(0) }
    var teacherDeepTab by remember(liveAccount.userId) { mutableIntStateOf(0) }
    var teacherDeepReportsSubTab by remember(liveAccount.userId) { mutableIntStateOf(0) }
    var adminDeepLinkTarget by remember(liveAccount.userId) { mutableStateOf<PushDeepLinkTarget?>(null) }

    val effectiveParentEnabledForLink = com.example.security.FeatureFlags.isParentPortalEffectivelyEnabled(
        remoteSettingEnabled = liveSettings?.parentPortalEnabled == true
    )

    LaunchedEffect(deepLinkTarget, liveAccount.userId) {
        val link = deepLinkTarget ?: return@LaunchedEffect
        if (link.targetUid.isNotBlank() && link.targetUid != liveAccount.userId) {
            onConsumeDeepLink()
            return@LaunchedEffect
        }
        if (!FcmNotificationManager.isRouteValidForRole(link.targetTab, liveAccount.parsedRole, effectiveParentEnabledForLink)) {
            sessionVm.showFeedback("No tienes permisos para abrir esta notificación con tu cuenta actual.")
            onConsumeDeepLink()
            return@LaunchedEffect
        }
        prefsStore.incrementPushDiagnosticCounter(openedDelta = 1)
        when (link.targetTab.uppercase()) {
            "PAYMENTS" -> {
                studentDeepTab = 3
                adminDeepLinkTarget = link
            }
            "AGENDA", "TRAININGS" -> {
                studentDeepTab = 1
                teacherDeepTab = 1
                adminDeepLinkTarget = link
            }
            "PROGRESS", "ACHIEVEMENTS", "RANKINGS" -> {
                studentDeepTab = 2
                teacherDeepTab = 4
                adminDeepLinkTarget = link
            }
            "ANNOUNCEMENTS" -> {
                studentDeepTab = 4
                studentDeepMoreSubTab = 3
                teacherDeepTab = 4
                teacherDeepReportsSubTab = 1
                adminDeepLinkTarget = link
            }
            "TOURNAMENTS", "SPORTS_TV", "CALL_UPS" -> {
                studentDeepTab = 4
                studentDeepMoreSubTab = 0
                teacherDeepTab = 4
                teacherDeepReportsSubTab = 2
                adminDeepLinkTarget = link
            }
            "NOTIFICATIONS" -> {
                studentDeepTab = 4
                studentDeepMoreSubTab = 0
                teacherDeepTab = 4
                teacherDeepReportsSubTab = 2
                adminDeepLinkTarget = link
            }
            else -> {
                adminDeepLinkTarget = link
            }
        }
        onConsumeDeepLink()
    }

    val effectiveParentEnabled = com.example.security.FeatureFlags.isParentPortalEffectivelyEnabled(
        remoteSettingEnabled = verifiedLiveSettings?.parentPortalEnabled == true
    )
    val destination = AuthSecurityHelpers.resolveAuthorizedDestination(
        account = liveAccount,
        tokenRoleClaim = tokenRoleClaim,
        emailVerified = emailVerified,
        parentPortalEnabled = effectiveParentEnabled
    )
    if (destination == PortalDestination.BLOCKED_INACTIVE || destination == PortalDestination.BLOCKED_SUSPENDED) {
        InactiveAccountScreen(user = liveAccount, onSignOut = onSignOut)
        return
    }

    val effectiveIsAdmin = destination == PortalDestination.SUPER_ADMIN_DASHBOARD ||
        destination == PortalDestination.ADMIN_DASHBOARD
    val unavailableReadState = liveReadState as? AppSettingsReadState.Unavailable
    val confirmedLiveMaintenance = verifiedLiveSettings?.maintenanceEnabled == true ||
        unavailableReadState?.publicConfig?.maintenanceEnabled == true
    val effectiveLiveSettings = liveSettings ?: com.example.model.AcademySettings(
        izipayEnabled = false,
        parentPortalEnabled = false,
        pushConfigured = false,
        emailConfigured = false
    )
    val maintenanceBlocked = !effectiveIsAdmin && MaintenancePolicy.shouldShowMaintenance(
        maintenanceEnabled = confirmedLiveMaintenance,
        role = liveAccount.parsedRole
    )
    if (maintenanceBlocked) {
        MaintenanceScreen(
            settings = effectiveLiveSettings,
            isSignedInNonAdmin = true,
            statusUnavailable = false,
            unavailableInfo = null,
            onRetryVerification = {
                onRetryServiceStatus()
                sessionVm.retryAppSettings()
            },
            onAdminLoginClick = {},
            onSignOutClick = onSignOut
        )
        return
    }

    val pendingMandatory by sessionVm.pendingMandatoryNotices.collectAsStateWithLifecycle()
    val connectivityMonitor = remember(appContext) { com.example.util.NetworkConnectivityMonitor(appContext) }
    var connectivityRetryNonce by remember { mutableIntStateOf(0) }
    val connectivity by remember(connectivityMonitor, connectivityRetryNonce) { connectivityMonitor.observe() }
        .collectAsStateWithLifecycle(initialValue = connectivityMonitor.currentSnapshot())

    val reducedMotion = rememberPrefersReducedMotion()
    Column(modifier = Modifier.fillMaxSize()) {
        com.example.util.ConnectivityStatusBanner(
            isOnline = connectivity.isOnline,
            hasPendingSync = sessionVm.hasUnsavedDrafts(),
            isSlowConnection = connectivity.isSlowConnection,
            reducedMotion = reducedMotion,
            onRetry = { connectivityRetryNonce += 1 },
            applyStatusBarsPadding = true
        )
        if (unavailableReadState != null) {
            val isSevereAuthOrAppCheck = unavailableReadState.kind == AppSettingsAccessFailureKind.APP_CHECK_REJECTED ||
                unavailableReadState.kind == AppSettingsAccessFailureKind.SESSION_EXPIRED ||
                unavailableReadState.kind == AppSettingsAccessFailureKind.PERMISSION_DENIED
            Surface(
                color = if (isSevereAuthOrAppCheck) {
                    com.example.ui.theme.StatusCancelledBg
                } else {
                    com.example.ui.theme.StatusInProgressBg
                },
                border = BorderStroke(
                    1.dp,
                    if (isSevereAuthOrAppCheck) {
                        com.example.ui.theme.StatusCancelledFg.copy(alpha = 0.45f)
                    } else {
                        com.example.ui.theme.StatusInProgressFg.copy(alpha = 0.45f)
                    }
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("portal_app_settings_unavailable_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (unavailableReadState.remoteConfigAvailable) {
                                "Configuración institucional privada no verificable (modo público seguro activo)"
                            } else {
                                "Configuración institucional no verificable"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isSevereAuthOrAppCheck) {
                                com.example.ui.theme.StatusCancelledFg
                            } else {
                                com.example.ui.theme.StatusInProgressFg
                            }
                        )
                        Text(
                            text = unavailableReadState.userMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSevereAuthOrAppCheck) {
                                com.example.ui.theme.StatusCancelledFg
                            } else {
                                com.example.ui.theme.StatusInProgressFg
                            }
                        )
                    }
                    TextButton(
                        onClick = {
                            onRetryServiceStatus()
                            sessionVm.retryAppSettings()
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("portal_app_settings_retry_button")
                    ) {
                        Text("Reintentar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Automatic role-based redirection from server-authoritative sources
            when (destination) {
                PortalDestination.SUPER_ADMIN_DASHBOARD,
                PortalDestination.ADMIN_DASHBOARD -> AdminShell(
                    vm = sessionVm,
                    onOpenPublicSite = onOpenPublicSite,
                    onSignOut = { guardDrafts(onSignOut) },
                    savedAccounts = savedAccounts,
                    onAddAccount = { guardDrafts(onAddAccount) },
                    onUseOtherAccount = { guardDrafts(onUseOtherAccount) },
                    onSwitchAccount = { rec -> guardDrafts { onSwitchAccount(rec) } },
                    onRemoveSavedAccount = onRemoveSavedAccount,
                    onClearAllSavedAccounts = onClearAllSavedAccounts,
                    launchQuickRecordNonce = quickRecordLaunchNonce,
                    widgetLaunchAction = widgetLaunchAction,
                    deepLinkTarget = adminDeepLinkTarget,
                    onConsumeDeepLink = { adminDeepLinkTarget = null },
                    emailVerified = emailVerified
                )
                PortalDestination.TEACHER_PORTAL -> TeacherPortalScreen(
                    vm = sessionVm,
                    onOpenPublicSite = onOpenPublicSite,
                    onSignOut = { guardDrafts(onSignOut) },
                    savedAccounts = savedAccounts,
                    onAddAccount = { guardDrafts(onAddAccount) },
                    onUseOtherAccount = { guardDrafts(onUseOtherAccount) },
                    onSwitchAccount = { rec -> guardDrafts { onSwitchAccount(rec) } },
                    onRemoveSavedAccount = onRemoveSavedAccount,
                    onClearAllSavedAccounts = onClearAllSavedAccounts,
                    initialTab = teacherDeepTab,
                    initialReportsSubTab = teacherDeepReportsSubTab,
                    launchQuickRecordNonce = quickRecordLaunchNonce,
                    widgetLaunchAction = widgetLaunchAction
                )
                PortalDestination.STUDENT_PORTAL -> StudentPortalScreen(
                    vm = sessionVm,
                    onOpenPublicSite = onOpenPublicSite,
                    onSignOut = { guardDrafts(onSignOut) },
                    savedAccounts = savedAccounts,
                    onAddAccount = { guardDrafts(onAddAccount) },
                    onUseOtherAccount = { guardDrafts(onUseOtherAccount) },
                    onSwitchAccount = { rec -> guardDrafts { onSwitchAccount(rec) } },
                    onRemoveSavedAccount = onRemoveSavedAccount,
                    onClearAllSavedAccounts = onClearAllSavedAccounts,
                    initialTab = studentDeepTab,
                    initialMoreSubTab = studentDeepMoreSubTab
                )
                PortalDestination.PARENT_PORTAL -> com.example.ui.parent.ParentPortalScreen(
                    vm = sessionVm,
                    settings = liveSettings,
                    savedAccounts = savedAccounts,
                    onAddAccount = { guardDrafts(onAddAccount) },
                    onUseOtherAccount = { guardDrafts(onUseOtherAccount) },
                    onSwitchAccount = { rec -> guardDrafts { onSwitchAccount(rec) } },
                    onRemoveSavedAccount = onRemoveSavedAccount,
                    onClearAllSavedAccounts = onClearAllSavedAccounts,
                    onOpenPublicSite = onOpenPublicSite,
                    onSignOut = { guardDrafts(onSignOut) }
                )
                PortalDestination.PARENT_PORTAL_DISABLED -> com.example.ui.parent.ParentPortalDisabledScreen(
                    user = liveAccount,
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
        }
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

    pendingUnsavedAction?.let { pending ->
        UnsavedDraftsConfirmDialog(
            onConfirmDiscard = {
                pendingUnsavedAction = null
                pending()
            },
            onDismiss = { pendingUnsavedAction = null }
        )
    }
}
