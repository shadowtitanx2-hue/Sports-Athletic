package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminAccessCodeLookupResult
import com.example.data.AdminAccessCodeVerifyResult
import com.example.data.AuthProfileRepository
import com.example.data.LocalPreferencesStore
import com.example.data.SuperAdminRecoveryVerifyResult
import com.example.model.AccountStatus
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.ActiveSessionGuard
import com.example.security.ActiveSessionSnapshot
import com.example.security.AuthSecurityHelpers
import com.example.security.AuthSessionUiState
import com.example.security.GuestRestrictedReason
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.RootNavigationPolicy
import com.example.security.RootNavigationState
import com.example.security.SavedAccountRecord
import com.example.security.SavedAccountsCodec
import com.example.security.SessionAction
import com.example.security.SessionAuthDecision
import com.example.security.SessionProfileLoadState
import com.example.security.isAuthorizedSuperAdminSession
import com.example.security.mapFirebaseAuthSignInError
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class AdminCodeChallenge(
    val email: String,
    val codeId: String,
    val errorMessage: String? = null,
    val isVerifying: Boolean = false,
    val isSuperAdminAccount: Boolean = false,
    val isSuperAdminRecovery: Boolean = false
)

class AuthGateViewModel(
    private val authRepo: AuthProfileRepository,
    private val prefsStore: LocalPreferencesStore
) : ViewModel() {

    val rememberedEmail: StateFlow<String> = prefsStore.rememberedEmail.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ""
    )

    val rememberEmailEnabled: StateFlow<Boolean> = prefsStore.rememberEmailEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = true
    )

    private val savedAccountsRaw: StateFlow<List<SavedAccountRecord>?> = prefsStore.savedAccounts
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    val savedAccountsLoaded: StateFlow<Boolean> = savedAccountsRaw
        .map { it != null }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = false
        )

    val savedAccounts: StateFlow<List<SavedAccountRecord>> = savedAccountsRaw
        .map { it.orEmpty() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    val hasSeenCinematicIntro: StateFlow<Boolean?> = prefsStore.hasSeenCinematicIntro.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null
    )

    var hasCompletedIntroInSession: Boolean = false
        private set

    fun markIntroCompletedInSession() {
        if (hasCompletedIntroInSession) return
        hasCompletedIntroInSession = true
        viewModelScope.launch {
            prefsStore.markCinematicIntroSeen()
        }
    }

    private val _profileState = MutableStateFlow<UiState<UserAccount>?>(null)
    val profileState: StateFlow<UiState<UserAccount>?> = _profileState.asStateFlow()

    private val _tokenRoleClaim = MutableStateFlow<String?>(null)
    val tokenRoleClaim: StateFlow<String?> = _tokenRoleClaim.asStateFlow()

    private val _inviteMessage = MutableStateFlow<String?>(null)
    val inviteMessage: StateFlow<String?> = _inviteMessage.asStateFlow()

    private val _pendingAdminCodeChallenge = MutableStateFlow<AdminCodeChallenge?>(null)
    val pendingAdminCodeChallenge: StateFlow<AdminCodeChallenge?> = _pendingAdminCodeChallenge.asStateFlow()

    private val _navigationState = MutableStateFlow(RootNavigationState())
    val navigationState: StateFlow<RootNavigationState> = _navigationState.asStateFlow()

    private val _isSessionTransitioning = MutableStateFlow(false)
    val isSessionTransitioning: StateFlow<Boolean> = _isSessionTransitioning.asStateFlow()

    private data class VerifiedChallengeIdentity(
        val uid: String,
        val email: String,
        val emailVerified: Boolean,
        val displayName: String = ""
    )

    private var pendingSignInAccessCode: String? = null
    private var pendingChallengeUser: FirebaseUser? = null
    private var pendingChallengeIdentity: VerifiedChallengeIdentity? = null
    private var shouldRememberNextLogin: Boolean = true
    private var hydrateJob: Job? = null
    private var submitChallengeJob: Job? = null

    fun setShouldRememberNextLogin(remember: Boolean) {
        shouldRememberNextLogin = remember
    }

    fun openLogin(fromPublicSite: Boolean = false) {
        shouldRememberNextLogin = rememberEmailEnabled.value
        _navigationState.update { RootNavigationPolicy.openLogin(it, fromPublicSite) }
    }

    fun openInviteRegistration(fromPublicSite: Boolean = false) {
        shouldRememberNextLogin = rememberEmailEnabled.value
        _navigationState.update { RootNavigationPolicy.openInviteRegistration(it, fromPublicSite) }
    }

    fun switchAuthMode(isRegisterInvite: Boolean) {
        _navigationState.update { RootNavigationPolicy.switchAuthMode(it, isRegisterInvite) }
    }

    fun continueAsGuest() {
        _navigationState.update { RootNavigationPolicy.continueAsGuest(it) }
    }

    fun requestRestrictedSectionAsGuest(reason: GuestRestrictedReason) {
        _navigationState.update { RootNavigationPolicy.requestRestrictedSectionAsGuest(it, reason) }
    }

    fun dismissGuestAuthPrompt() {
        _navigationState.update { RootNavigationPolicy.dismissGuestAuthPrompt(it) }
    }

    fun navigateBackFromAuth(isSignedIn: Boolean) {
        _navigationState.update { RootNavigationPolicy.navigateBackFromAuth(it, isSignedIn) }
    }

    fun openPublicSiteWhileSignedIn() {
        _navigationState.update { RootNavigationPolicy.openPublicSiteWhileSignedIn(it) }
    }

    fun returnToPrivatePortal(highlightEnrollment: Boolean = false) {
        _navigationState.update { RootNavigationPolicy.returnToPrivatePortalWhileSignedIn(it, highlightEnrollment) }
    }

    fun openAddAccount() {
        shouldRememberNextLogin = true
        _navigationState.update { RootNavigationPolicy.openAddAccount(it) }
    }

    fun openUseOtherAccount() {
        shouldRememberNextLogin = false
        _navigationState.update { RootNavigationPolicy.openUseOtherAccount(it) }
    }

    fun openAccountSelector() {
        _navigationState.update { RootNavigationPolicy.openAccountSelector(it) }
    }

    fun dismissAccountSelector() {
        _navigationState.update { RootNavigationPolicy.dismissAccountSelector(it) }
    }

    fun openWelcomeFromAccountSelector() {
        _navigationState.update { RootNavigationPolicy.openWelcomeFromAccountSelector(it) }
    }

    fun openAddAccountFromSelector() {
        shouldRememberNextLogin = true
        _navigationState.update { RootNavigationPolicy.openAddAccountFromSelector(it) }
    }

    fun openUseOtherAccountFromSelector() {
        shouldRememberNextLogin = false
        _navigationState.update { RootNavigationPolicy.openUseOtherAccountFromSelector(it) }
    }

    fun onSessionAuthenticated() {
        _navigationState.update { RootNavigationPolicy.onSessionAuthenticated(it) }
    }

    fun prepareForSignOut() {
        _navigationState.update { RootNavigationPolicy.prepareForSignOut(it) }
    }

    fun beginAccountSwitch() {
        _isSessionTransitioning.value = true
        clearProfile()
        com.example.security.AuthAuditTracer.clearSessionContext()
    }

    fun endAccountSwitch() {
        _isSessionTransitioning.value = false
    }

    fun onSignedOut() {
        shouldRememberNextLogin = true
        _isSessionTransitioning.value = false
        clearProfile()
        _navigationState.value = RootNavigationPolicy.onSignedOut()
    }

    fun setPendingSignInAccessCode(rawCode: String?) {
        pendingSignInAccessCode = rawCode?.trim()?.takeIf { it.isNotBlank() }
    }

    fun saveRememberedEmail(email: String, enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setRememberedEmail(email, enabled)
        }
    }

    fun buildActiveSessionSnapshot(
        firebaseUser: FirebaseUser?,
        databaseId: String = ""
    ): ActiveSessionSnapshot {
        val state = _profileState.value
        val loadState = when (state) {
            null -> SessionProfileLoadState.IDLE
            is UiState.Loading -> SessionProfileLoadState.LOADING
            is UiState.Error -> SessionProfileLoadState.ERROR
            is UiState.Success -> SessionProfileLoadState.LOADED
        }
        val loaded = (state as? UiState.Success)?.data
        return ActiveSessionSnapshot(
            authUid = firebaseUser?.uid,
            authEmail = firebaseUser?.email,
            emailVerified = firebaseUser?.isEmailVerified == true,
            isSessionTransitioning = _isSessionTransitioning.value,
            profileLoadState = loadState,
            loadedAccount = loaded,
            databaseId = databaseId
        )
    }

    fun authorizeActiveSession(
        firebaseUser: FirebaseUser?,
        action: SessionAction,
        databaseId: String = ""
    ): SessionAuthDecision = ActiveSessionGuard.authorize(
        snapshot = buildActiveSessionSnapshot(firebaseUser, databaseId),
        action = action
    )

    fun isCurrentSessionAuthorizedSuperAdmin(firebaseUser: FirebaseUser?): Boolean {
        if (firebaseUser == null || _isSessionTransitioning.value) return false
        val loaded = (_profileState.value as? UiState.Success)?.data ?: return false
        if (loaded.userId.trim() != firebaseUser.uid.trim()) return false
        return isAuthorizedSuperAdminSession(
            isSignedIn = true,
            email = firebaseUser.email,
            emailVerified = firebaseUser.isEmailVerified,
            status = loaded.parsedStatus,
            role = loaded.parsedRole
        )
    }

    fun canAddAnotherAccount(
        candidateEmail: String? = null,
        candidateUid: String? = null,
        isSuperAdminActive: Boolean = false
    ): Boolean = SavedAccountsCodec.canAddAccount(
        existing = savedAccounts.value,
        candidateEmail = candidateEmail,
        maxAccounts = MAX_SAVED_ACCOUNTS,
        candidateUid = candidateUid,
        isSuperAdminActive = isSuperAdminActive
    )

    fun removeSavedAccount(uidOrEmail: String, isSuperAdminActive: Boolean = false) {
        viewModelScope.launch {
            prefsStore.removeSavedAccount(uidOrEmail, isSuperAdminActive)
        }
    }

    fun clearAllSavedAccounts() {
        viewModelScope.launch {
            prefsStore.clearAllSavedAccounts()
        }
    }

    fun clearTemporarySessionData() {
        viewModelScope.launch {
            prefsStore.clearTemporarySessionData()
        }
    }

    fun syncLiveAccountMetadata(
        account: UserAccount,
        photoUrl: String? = null,
        activeFirebaseUser: FirebaseUser? = null
    ) {
        if (activeFirebaseUser != null && account.userId.trim() != activeFirebaseUser.uid.trim()) {
            return
        }
        val currentState = _profileState.value
        if (currentState is UiState.Success && currentState.data.userId == account.userId) {
            val prev = currentState.data
            if (prev.role != account.role ||
                prev.status != account.status ||
                prev.email != account.email ||
                prev.nombres != account.nombres ||
                prev.apellidos != account.apellidos
            ) {
                _profileState.value = UiState.Success(account)
            }
        }
        if (account.parsedStatus != AccountStatus.ACTIVE || account.email.isBlank() || account.userId.isBlank()) {
            return
        }
        viewModelScope.launch {
            val currentSaved = prefsStore.savedAccounts.first()
            val cleanUid = account.userId.trim()
            val cleanEmail = account.email.trim().lowercase()
            val existing = currentSaved.firstOrNull {
                it.uid.trim() == cleanUid || it.normalizedEmail == cleanEmail
            } ?: return@launch
            val resolvedPhoto = SavedAccountsCodec.sanitizePhotoUrl(photoUrl).ifBlank { existing.photoUrl }
            val updated = existing.copy(
                uid = cleanUid,
                email = cleanEmail,
                displayName = account.fullName.trim(),
                role = account.role.trim().uppercase().ifBlank { existing.role },
                photoUrl = resolvedPhoto
            )
            if (updated != existing) {
                val isSuper = activeFirebaseUser != null && isAuthorizedSuperAdminSession(
                    isSignedIn = true,
                    email = activeFirebaseUser.email,
                    emailVerified = activeFirebaseUser.isEmailVerified,
                    status = account.parsedStatus,
                    role = account.parsedRole
                )
                prefsStore.updateSavedAccountIfPresent(updated, isSuperAdminActive = isSuper)
            }
        }
    }

    fun resolveSessionUiState(firebaseUser: FirebaseUser?): AuthSessionUiState {
        if (firebaseUser == null) return AuthSessionUiState.SignedOut
        if (_isSessionTransitioning.value) return AuthSessionUiState.Loading
        return when (val st = _profileState.value) {
            null, is UiState.Loading -> AuthSessionUiState.Loading
            is UiState.Error -> AuthSessionUiState.SignedOut
            is UiState.Success -> {
                if (st.data.userId.trim() != firebaseUser.uid.trim()) {
                    AuthSessionUiState.Loading
                } else {
                    AuthSessionUiState.Authenticated(
                        activeAccount = st.data,
                        savedAccounts = savedAccounts.value
                    )
                }
            }
        }
    }

    private suspend fun persistActiveSavedAccount(firebaseUser: FirebaseUser?, account: UserAccount) {
        if (account.parsedStatus != AccountStatus.ACTIVE || account.email.isBlank() || account.userId.isBlank()) {
            shouldRememberNextLogin = true
            return
        }
        val providerId = firebaseUser?.providerData
            ?.firstOrNull { it.providerId == "google.com" }
            ?.providerId ?: "password"
        val record = SavedAccountRecord(
            uid = account.userId,
            email = account.email,
            displayName = account.fullName,
            role = account.role,
            providerId = providerId,
            lastActiveEpochMs = System.currentTimeMillis(),
            photoUrl = SavedAccountsCodec.sanitizePhotoUrl(firebaseUser?.photoUrl?.toString().orEmpty())
        )
        val currentSaved = prefsStore.savedAccounts.first()
        val alreadySaved = SavedAccountsCodec.containsAccount(
            currentSaved,
            candidateUid = record.uid,
            candidateEmail = record.email
        )
        val isSuperAdminActive = isAuthorizedSuperAdminSession(
            isSignedIn = firebaseUser != null,
            email = firebaseUser?.email ?: account.email,
            emailVerified = firebaseUser?.isEmailVerified == true,
            status = account.parsedStatus,
            role = account.parsedRole
        )
        if (alreadySaved) {
            val existing = currentSaved.firstOrNull {
                it.uid.trim() == record.uid.trim() || it.normalizedEmail == record.normalizedEmail
            }
            val merged = if (record.photoUrl.isBlank() && existing != null) {
                record.copy(photoUrl = existing.photoUrl)
            } else {
                record
            }
            prefsStore.updateSavedAccountIfPresent(merged, isSuperAdminActive)
        } else if (shouldRememberNextLogin) {
            prefsStore.upsertSavedAccount(record, isSuperAdminActive)
        }
        shouldRememberNextLogin = true
    }

    fun hydrateProfile(firebaseUser: FirebaseUser) {
        hydrateJob?.cancel()
        submitChallengeJob?.cancel()
        submitChallengeJob = null
        hydrateJob = viewModelScope.launch {
            _profileState.value = UiState.Loading
            _pendingAdminCodeChallenge.value = null
            pendingChallengeUser = null
            pendingChallengeIdentity = null
            try {
                try {
                    firebaseUser.reload().await()
                } catch (reloadErr: CancellationException) {
                    throw reloadErr
                } catch (reloadErr: Exception) {
                    val code = (reloadErr as? FirebaseAuthException)?.errorCode.orEmpty()
                    if (code == "ERROR_USER_DISABLED" || code == "ERROR_USER_NOT_FOUND" || code == "ERROR_USER_TOKEN_EXPIRED") {
                        if (code == "ERROR_USER_NOT_FOUND") {
                            prefsStore.removeSavedAccount(firebaseUser.uid)
                        }
                        val mapped = mapFirebaseAuthSignInError(code, reloadErr.localizedMessage)
                        _profileState.value = UiState.Error(mapped.message)
                        return@launch
                    }
                }
                if (!firebaseUser.isEmailVerified) {
                    _profileState.value = UiState.Error("Debes verificar tu correo electrónico antes de continuar.")
                    return@launch
                }
                if (shouldRememberNextLogin && rememberEmailEnabled.value && !firebaseUser.email.isNullOrBlank()) {
                    prefsStore.setRememberedEmail(firebaseUser.email.orEmpty(), true)
                }
                val claimRole = try {
                    firebaseUser.getIdToken(true).await().claims["role"] as? String
                } catch (_: Exception) {
                    try {
                        firebaseUser.getIdToken(false).await().claims["role"] as? String
                    } catch (_: Exception) {
                        null
                    }
                }
                _tokenRoleClaim.value = claimRole

                val email = firebaseUser.email?.trim()?.lowercase().orEmpty()
                val storedCode = if (email.isNotBlank()) prefsStore.getPendingInviteCodeForEmail(email) else null
                val enteredCode = pendingSignInAccessCode?.takeIf { it.isNotBlank() } ?: storedCode
                pendingSignInAccessCode = null
                val existingAccount = authRepo.fetchExistingUserProfile(firebaseUser.uid)

                if (existingAccount != null && existingAccount.parsedStatus != AccountStatus.ACTIVE) {
                    _profileState.value = UiState.Success(existingAccount)
                    return@launch
                }

                val isAdminCandidate = if (existingAccount != null) {
                    existingAccount.parsedRole.isAdminAccess || existingAccount.isSuperAdminAccount
                } else {
                    claimRole == UserRole.ADMIN.name || claimRole == UserRole.SUPER_ADMIN.name
                }

                var verifiedCodeId: String? = null
                if (isAdminCandidate) {
                    val isSuperAdminProfile = existingAccount?.isSuperAdminAccount == true
                    if (isSuperAdminProfile && existingAccount.mustResetAccessCode) {
                        pendingChallengeUser = firebaseUser
                        pendingChallengeIdentity = VerifiedChallengeIdentity(
                            uid = firebaseUser.uid,
                            email = email,
                            emailVerified = firebaseUser.isEmailVerified,
                            displayName = firebaseUser.displayName.orEmpty()
                        )
                        pendingSignInAccessCode = null
                        _pendingAdminCodeChallenge.value = AdminCodeChallenge(
                            email = email,
                            codeId = "super_admin_recovery",
                            isSuperAdminAccount = true,
                            isSuperAdminRecovery = true
                        )
                        _profileState.value = UiState.Success(existingAccount)
                        return@launch
                    }
                    val configuredCode = when (val lookup = authRepo.fetchAdminAccessCodeForCurrentUser(email)) {
                        is AdminAccessCodeLookupResult.Found -> lookup.code
                        AdminAccessCodeLookupResult.NotConfigured -> null
                        AdminAccessCodeLookupResult.NetworkError -> {
                            _profileState.value = UiState.Error(
                                "No pudimos verificar tu código de acceso administrativo por un problema de conexión. Intenta nuevamente."
                            )
                            return@launch
                        }
                        AdminAccessCodeLookupResult.PermissionDenied -> {
                            _profileState.value = UiState.Error(
                                "No fue posible validar el acceso administrativo con los permisos actuales. Cierra sesión e intenta de nuevo o contacta al administrador principal."
                            )
                            return@launch
                        }
                        AdminAccessCodeLookupResult.UnknownError -> {
                            _profileState.value = UiState.Error(
                                "No se pudo confirmar la verificación de acceso administrativo en este momento. Intenta nuevamente más tarde."
                            )
                            return@launch
                        }
                    }
                    if (configuredCode == null && existingAccount?.mustResetAccessCode == true) {
                        _profileState.value = UiState.Error(
                            "Tu acceso administrativo fue restablecido y requiere un código temporal activo. Solicita al Administrador Principal que genere un nuevo código."
                        )
                        return@launch
                    }
                    if (configuredCode != null && (configuredCode.requireOnLogin || !enteredCode.isNullOrBlank())) {
                        val verifyError: String? = if (enteredCode.isNullOrBlank()) {
                            null
                        } else {
                            when (val vr = authRepo.verifyAdminAccessCode(enteredCode, preliminary = (existingAccount == null))) {
                                is AdminAccessCodeVerifyResult.Verified -> {
                                    verifiedCodeId = vr.codeId
                                    null
                                }
                                AdminAccessCodeVerifyResult.Invalid ->
                                    "El código de acceso ingresado no corresponde a $email. Intenta nuevamente."
                                AdminAccessCodeVerifyResult.NetworkError -> {
                                    _profileState.value = UiState.Error(
                                        "No pudimos verificar tu código de acceso administrativo por un problema de conexión. Intenta nuevamente."
                                    )
                                    return@launch
                                }
                                AdminAccessCodeVerifyResult.PermissionDenied -> {
                                    _profileState.value = UiState.Error(
                                        "No fue posible validar el acceso administrativo con los permisos actuales. Cierra sesión e intenta de nuevo o contacta al administrador principal."
                                    )
                                    return@launch
                                }
                                AdminAccessCodeVerifyResult.SuperAdminRecoveryRequired -> {
                                    pendingChallengeUser = firebaseUser
                                    pendingChallengeIdentity = VerifiedChallengeIdentity(
                                        uid = firebaseUser.uid,
                                        email = email,
                                        emailVerified = firebaseUser.isEmailVerified,
                                        displayName = firebaseUser.displayName.orEmpty()
                                    )
                                    pendingSignInAccessCode = null
                                    _pendingAdminCodeChallenge.value = AdminCodeChallenge(
                                        email = email,
                                        codeId = "super_admin_recovery",
                                        errorMessage = "Esta cuenta requiere completar primero el código de recuperación dedicado de SUPER_ADMIN.",
                                        isSuperAdminAccount = true,
                                        isSuperAdminRecovery = true
                                    )
                                    _profileState.value = UiState.Success(
                                        existingAccount ?: UserAccount(
                                            userId = firebaseUser.uid,
                                            email = email,
                                            role = UserRole.SUPER_ADMIN.name,
                                            status = AccountStatus.ACTIVE.name,
                                            mustResetAccessCode = true
                                        )
                                    )
                                    return@launch
                                }
                                AdminAccessCodeVerifyResult.UnknownError -> {
                                    _profileState.value = UiState.Error(
                                        "No se pudo confirmar la verificación de acceso administrativo en este momento. Intenta nuevamente más tarde."
                                    )
                                    return@launch
                                }
                            }
                        }
                        if (verifiedCodeId == null) {
                            pendingChallengeUser = firebaseUser
                            pendingChallengeIdentity = VerifiedChallengeIdentity(
                                uid = firebaseUser.uid,
                                email = email,
                                emailVerified = firebaseUser.isEmailVerified,
                                displayName = firebaseUser.displayName.orEmpty()
                            )
                            pendingSignInAccessCode = enteredCode
                            _pendingAdminCodeChallenge.value = AdminCodeChallenge(
                                email = email,
                                codeId = configuredCode.id,
                                errorMessage = verifyError,
                                isSuperAdminAccount = isSuperAdminProfile,
                                isSuperAdminRecovery = false
                            )
                            _profileState.value = UiState.Success(
                                existingAccount ?: UserAccount(
                                    userId = firebaseUser.uid,
                                    email = email,
                                    role = UserRole.GUEST.name,
                                    status = AccountStatus.ACTIVE.name
                                )
                            )
                            return@launch
                        }
                    }
                }

                val result = authRepo.ensureAuthenticatedProfile(firebaseUser, enteredCode)
                var account = result.getOrElse { err ->
                    _profileState.value = UiState.Error(
                        com.example.util.SalErrorClassifier.toFriendlyMessage(
                            throwable = err,
                            subject = "tu perfil institucional"
                        )
                    )
                    return@launch
                }

                if (account.parsedRole == UserRole.GUEST && !enteredCode.isNullOrBlank() && enteredCode.length >= 8) {
                    authRepo.claimInviteWithCode(enteredCode).fold(
                        onSuccess = { claimed ->
                            account = claimed
                            _inviteMessage.value = "Acceso institucional activado como ${claimed.role}."
                        },
                        onFailure = { err ->
                            _inviteMessage.value = err.localizedMessage
                        }
                    )
                }

                if (account.parsedRole != UserRole.GUEST) {
                    prefsStore.clearPendingInviteCode()
                }

                _profileState.value = UiState.Success(account)
                persistActiveSavedAccount(firebaseUser, account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _profileState.value = UiState.Error(
                    com.example.util.SalErrorClassifier.toFriendlyMessage(
                        throwable = e,
                        subject = "tu perfil institucional"
                    )
                )
            }
        }
    }

    internal fun seedPendingAdminChallengeForTesting(
        uid: String,
        email: String,
        emailVerified: Boolean = true,
        displayName: String = "",
        challenge: AdminCodeChallenge
    ) {
        submitChallengeJob?.cancel()
        submitChallengeJob = null
        pendingChallengeUser = null
        pendingChallengeIdentity = VerifiedChallengeIdentity(
            uid = uid.trim(),
            email = email.trim().lowercase(),
            emailVerified = emailVerified,
            displayName = displayName
        )
        _pendingAdminCodeChallenge.value = challenge
    }

    fun toggleSuperAdminRecoveryMode(enabled: Boolean) {
        val challenge = _pendingAdminCodeChallenge.value ?: return
        if (!challenge.isSuperAdminAccount || challenge.isVerifying || submitChallengeJob?.isActive == true) return
        if (_isSessionTransitioning.value) return
        if (!enabled && challenge.codeId == "super_admin_recovery") return
        _pendingAdminCodeChallenge.value = challenge.copy(
            isSuperAdminRecovery = enabled,
            errorMessage = null
        )
    }

    fun submitAdminCodeChallenge(rawCode: String) {
        val challenge = _pendingAdminCodeChallenge.value ?: return
        if (challenge.isVerifying || submitChallengeJob?.isActive == true || _isSessionTransitioning.value) return
        val trimmed = rawCode.trim()
        if (trimmed.length < 8) {
            _pendingAdminCodeChallenge.value = challenge.copy(
                errorMessage = "El código de acceso debe tener al menos 8 caracteres."
            )
            return
        }
        val activeUser = pendingChallengeUser
        val sessionIdentity = activeUser?.let { user ->
            VerifiedChallengeIdentity(
                uid = user.uid.trim(),
                email = user.email?.trim()?.lowercase().orEmpty(),
                emailVerified = user.isEmailVerified,
                displayName = user.displayName.orEmpty()
            )
        } ?: pendingChallengeIdentity

        if (sessionIdentity == null || sessionIdentity.uid.isBlank() || sessionIdentity.email.isBlank()) {
            _pendingAdminCodeChallenge.value = challenge.copy(
                isVerifying = false,
                errorMessage = "No hay una sesión Firebase activa válida para completar la verificación."
            )
            return
        }
        if (!sessionIdentity.emailVerified) {
            _pendingAdminCodeChallenge.value = challenge.copy(
                isVerifying = false,
                errorMessage = "Debes verificar tu correo electrónico antes de validar el acceso."
            )
            return
        }

        _pendingAdminCodeChallenge.value = challenge.copy(errorMessage = null, isVerifying = true)
        submitChallengeJob = viewModelScope.launch {
            try {
                if (challenge.isSuperAdminRecovery) {
                    if (!challenge.isSuperAdminAccount) {
                        _pendingAdminCodeChallenge.value = challenge.copy(
                            isVerifying = false,
                            isSuperAdminRecovery = false,
                            errorMessage = "Solo la cuenta SUPER_ADMIN original puede usar este modo de recuperación."
                        )
                        return@launch
                    }
                    when (val res = authRepo.verifySuperAdminRecoveryCode(trimmed)) {
                        is SuperAdminRecoveryVerifyResult.Verified -> {
                            val returnedUid = res.uid.trim()
                            val returnedEmail = res.email.trim().lowercase()
                            val returnedRole = res.role.trim().uppercase()
                            val expectedEmail = sessionIdentity.email.ifBlank { challenge.email.trim().lowercase() }
                            if (returnedUid.isBlank() ||
                                returnedUid != sessionIdentity.uid ||
                                returnedEmail.isBlank() ||
                                returnedEmail != expectedEmail ||
                                returnedRole != UserRole.SUPER_ADMIN.name
                            ) {
                                authRepo.logAuditEvent(
                                    action = "SUPER_ADMIN_RECOVERY_IDENTITY_MISMATCH",
                                    entityType = "SUPER_ADMIN_RECOVERY",
                                    entityId = res.challengeId.ifBlank { sessionIdentity.uid },
                                    summary = "uidMatch=${returnedUid == sessionIdentity.uid} emailMatch=${returnedEmail == expectedEmail} role=$returnedRole",
                                    outcome = "DENIED"
                                )
                                _pendingAdminCodeChallenge.value = challenge.copy(
                                    isVerifying = false,
                                    errorMessage = "La identidad devuelta por el servidor no coincide con la sesión SUPER_ADMIN actual."
                                )
                                return@launch
                            }

                            _pendingAdminCodeChallenge.value = null
                            pendingChallengeUser = null
                            pendingChallengeIdentity = null
                            pendingSignInAccessCode = null
                            _profileState.value = UiState.Loading

                            // Never pass the recovery code into ensureAuthenticatedProfile; reload authenticated profile cleanly.
                            val reloadResult = if (activeUser != null) {
                                authRepo.ensureAuthenticatedProfile(activeUser, null)
                            } else {
                                authRepo.ensureAuthenticatedProfileForVerifiedSession(
                                    uid = sessionIdentity.uid,
                                    email = sessionIdentity.email,
                                    emailVerified = sessionIdentity.emailVerified,
                                    displayName = sessionIdentity.displayName,
                                    enteredAccessCode = null
                                )
                            }
                            val account = reloadResult.getOrElse { err ->
                                _profileState.value = UiState.Error(
                                    com.example.util.SalErrorClassifier.toFriendlyMessage(
                                        throwable = err,
                                        subject = "tu perfil institucional"
                                    )
                                )
                                return@launch
                            }
                            if (account.userId.trim() != sessionIdentity.uid ||
                                account.email.trim().lowercase() != expectedEmail ||
                                account.parsedRole != UserRole.SUPER_ADMIN
                            ) {
                                _profileState.value = UiState.Error(
                                    "No se pudo confirmar la identidad SUPER_ADMIN tras la recuperación."
                                )
                                return@launch
                            }
                            prefsStore.clearPendingInviteCode()
                            _profileState.value = UiState.Success(account)
                            if (activeUser != null) {
                                persistActiveSavedAccount(activeUser, account)
                            }
                        }
                        is SuperAdminRecoveryVerifyResult.Denied -> {
                            _pendingAdminCodeChallenge.value = challenge.copy(
                                isVerifying = false,
                                errorMessage = res.message
                            )
                        }
                        SuperAdminRecoveryVerifyResult.NetworkError -> {
                            _pendingAdminCodeChallenge.value = challenge.copy(
                                isVerifying = false,
                                errorMessage = "No pudimos validar el código de recuperación por un problema de conexión. Intenta nuevamente."
                            )
                        }
                        SuperAdminRecoveryVerifyResult.UnknownError -> {
                            _pendingAdminCodeChallenge.value = challenge.copy(
                                isVerifying = false,
                                errorMessage = "No se pudo validar el código de recuperación en este momento."
                            )
                        }
                    }
                    return@launch
                }

                when (authRepo.verifyAdminAccessCode(trimmed)) {
                    is AdminAccessCodeVerifyResult.Verified -> {
                        _pendingAdminCodeChallenge.value = null
                        pendingChallengeUser = null
                        pendingChallengeIdentity = null
                        pendingSignInAccessCode = null
                        _profileState.value = UiState.Loading

                        val reloadResult = if (activeUser != null) {
                            authRepo.ensureAuthenticatedProfile(activeUser, trimmed)
                        } else {
                            authRepo.ensureAuthenticatedProfileForVerifiedSession(
                                uid = sessionIdentity.uid,
                                email = sessionIdentity.email,
                                emailVerified = sessionIdentity.emailVerified,
                                displayName = sessionIdentity.displayName,
                                enteredAccessCode = trimmed
                            )
                        }
                        val account = reloadResult.getOrElse { err ->
                            _profileState.value = UiState.Error(
                                com.example.util.SalErrorClassifier.toFriendlyMessage(
                                    throwable = err,
                                    subject = "tu perfil institucional"
                                )
                            )
                            return@launch
                        }
                        if (account.userId.trim() != sessionIdentity.uid) {
                            _profileState.value = UiState.Error(
                                "La sesión cargada no coincide con la cuenta autenticada."
                            )
                            return@launch
                        }
                        if (account.parsedRole != UserRole.GUEST) {
                            prefsStore.clearPendingInviteCode()
                        }
                        _profileState.value = UiState.Success(account)
                        if (activeUser != null) {
                            persistActiveSavedAccount(activeUser, account)
                        }
                    }
                    AdminAccessCodeVerifyResult.Invalid -> {
                        _pendingAdminCodeChallenge.value = challenge.copy(
                            isVerifying = false,
                            errorMessage = "El código de acceso ingresado es incorrecto."
                        )
                    }
                    AdminAccessCodeVerifyResult.NetworkError -> {
                        _pendingAdminCodeChallenge.value = challenge.copy(
                            isVerifying = false,
                            errorMessage = "No pudimos verificar el código por un problema de conexión. Intenta nuevamente."
                        )
                    }
                    AdminAccessCodeVerifyResult.PermissionDenied -> {
                        _pendingAdminCodeChallenge.value = challenge.copy(
                            isVerifying = false,
                            errorMessage = "No fue posible validar el acceso administrativo con los permisos actuales."
                        )
                    }
                    AdminAccessCodeVerifyResult.SuperAdminRecoveryRequired -> {
                        _pendingAdminCodeChallenge.value = challenge.copy(
                            codeId = "super_admin_recovery",
                            isVerifying = false,
                            isSuperAdminAccount = true,
                            isSuperAdminRecovery = true,
                            errorMessage = "Esta cuenta requiere completar primero el código de recuperación dedicado de SUPER_ADMIN."
                        )
                    }
                    AdminAccessCodeVerifyResult.UnknownError -> {
                        _pendingAdminCodeChallenge.value = challenge.copy(
                            isVerifying = false,
                            errorMessage = "No se pudo verificar el código en este momento. Intenta nuevamente más tarde."
                        )
                    }
                }
            } catch (e: CancellationException) {
                _pendingAdminCodeChallenge.update { cur ->
                    if (cur != null && cur.isVerifying) cur.copy(isVerifying = false) else cur
                }
                throw e
            } catch (e: Exception) {
                _pendingAdminCodeChallenge.update { cur ->
                    cur?.copy(
                        isVerifying = false,
                        errorMessage = com.example.util.SalErrorClassifier.toFriendlyMessage(
                            throwable = e,
                            subject = "la verificación administrativa"
                        )
                    )
                }
            } finally {
                if (submitChallengeJob === coroutineContext[Job]) {
                    submitChallengeJob = null
                }
            }
        }
    }

    fun registerWithInvite(
        rawCode: String,
        email: String,
        password: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!com.example.security.CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES) {
            onError(
                "El registro directo con invitación está deshabilitado temporalmente. Si ya tienes una cuenta verificada, selecciona «Iniciar Sesión» e ingresa tu código de invitación en el campo opcional para activarlo."
            )
            return
        }
        val cleanCode = rawCode.trim()
        val cleanEmail = email.trim().lowercase()
        if (cleanCode.length < 8) {
            onError("Ingresa el código de invitación provisto (mínimo 8 caracteres).")
            return
        }
        val emailErr = AuthSecurityHelpers.validateRequiredEmail(cleanEmail)
        if (emailErr != null) {
            onError(emailErr)
            return
        }
        if (password.trim().length < 6) {
            onError("La contraseña debe tener al menos 6 caracteres.")
            return
        }

        viewModelScope.launch {
            try {
                val result = authRepo.registerWithInvite(cleanCode, cleanEmail, password.trim())
                result.fold(
                    onSuccess = { userAccount ->
                        if (userAccount.activationStatus == "PENDING_VERIFICATION") {
                            setPendingSignInAccessCode(cleanCode)
                            prefsStore.setPendingInviteCode(cleanEmail, cleanCode)
                        }
                        val successMsg = if (userAccount.activationStatus == "PENDING_VERIFICATION" && userAccount.parsedRole == UserRole.GUEST) {
                            "Cuenta creada exitosamente. Verifica tu correo ($cleanEmail) e inicia sesión para validar y activar tu invitación."
                        } else {
                            val roleLabel = when (userAccount.parsedRole) {
                                UserRole.TEACHER -> "Profesor"
                                UserRole.STUDENT -> "Alumno"
                                UserRole.PARENT -> "Padre/Tutor"
                                else -> userAccount.role
                            }
                            "Cuenta de $roleLabel creada exitosamente. Se envió un enlace de verificación a $cleanEmail para activar tu acceso."
                        }
                        onSuccess(successMsg)
                    },
                    onFailure = { err ->
                        setPendingSignInAccessCode(null)
                        onError(err.localizedMessage ?: "No se pudo completar el registro con la invitación.")
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setPendingSignInAccessCode(null)
                onError("Error inesperado al registrar la invitación. Intenta nuevamente.")
            }
        }
    }

    fun clearProfile() {
        hydrateJob?.cancel()
        hydrateJob = null
        _profileState.value = null
        _tokenRoleClaim.value = null
        _inviteMessage.value = null
        _pendingAdminCodeChallenge.value = null
        pendingSignInAccessCode = null
        pendingChallengeUser = null
        pendingChallengeIdentity = null
        submitChallengeJob?.cancel()
        submitChallengeJob = null
    }

    fun claimInvite(code: String, activeFirebaseUser: FirebaseUser? = null) {
        viewModelScope.launch {
            _inviteMessage.value = null
            if (_isSessionTransitioning.value) {
                _inviteMessage.value = "Cambio de sesión en curso. Espera a que finalice."
                return@launch
            }
            val res = authRepo.claimInviteWithCode(code)
            res.fold(
                onSuccess = { account ->
                    if (activeFirebaseUser != null && account.userId.trim() != activeFirebaseUser.uid.trim()) {
                        _inviteMessage.value = "La invitación reclamada no coincide con la sesión activa."
                        return@fold
                    }
                    _profileState.value = UiState.Success(account)
                    _inviteMessage.value = "Acceso institucional activado como ${account.role}."
                    viewModelScope.launch {
                        persistActiveSavedAccount(activeFirebaseUser, account)
                    }
                },
                onFailure = { err ->
                    _inviteMessage.value = err.localizedMessage ?: "No se pudo validar el código."
                }
            )
        }
    }

    fun clearInviteMessage() {
        _inviteMessage.value = null
    }
}
