package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuthProfileRepository
import com.example.data.LocalPreferencesStore
import com.example.model.AccountStatus
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.CryptoAccessGenerator
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class AdminCodeChallenge(
    val email: String,
    val codeId: String,
    val expectedHash: String,
    val errorMessage: String? = null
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

    private val _profileState = MutableStateFlow<UiState<UserAccount>?>(null)
    val profileState: StateFlow<UiState<UserAccount>?> = _profileState.asStateFlow()

    private val _tokenRoleClaim = MutableStateFlow<String?>(null)
    val tokenRoleClaim: StateFlow<String?> = _tokenRoleClaim.asStateFlow()

    private val _inviteMessage = MutableStateFlow<String?>(null)
    val inviteMessage: StateFlow<String?> = _inviteMessage.asStateFlow()

    private val _pendingAdminCodeChallenge = MutableStateFlow<AdminCodeChallenge?>(null)
    val pendingAdminCodeChallenge: StateFlow<AdminCodeChallenge?> = _pendingAdminCodeChallenge.asStateFlow()

    private var pendingSignInAccessCode: String? = null
    private var pendingChallengeUser: FirebaseUser? = null

    fun setPendingSignInAccessCode(rawCode: String?) {
        pendingSignInAccessCode = rawCode?.trim()?.takeIf { it.isNotBlank() }
    }

    fun saveRememberedEmail(email: String, enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.setRememberedEmail(email, enabled)
        }
    }

    fun hydrateProfile(firebaseUser: FirebaseUser) {
        viewModelScope.launch {
            val email = firebaseUser.email?.trim()?.lowercase().orEmpty()
            val isSuperAdminPrincipal = email == AuthProfileRepository.SUPER_ADMIN_EMAIL
            if (!firebaseUser.isEmailVerified && !isSuperAdminPrincipal) {
                _profileState.value = UiState.Error("Debes verificar tu correo electrónico antes de continuar.")
                return@launch
            }
            _profileState.value = UiState.Loading
            _pendingAdminCodeChallenge.value = null
            pendingChallengeUser = null
            try {
                if (rememberEmailEnabled.value && !firebaseUser.email.isNullOrBlank()) {
                    prefsStore.setRememberedEmail(firebaseUser.email.orEmpty(), true)
                }
                val claimRole = try {
                    firebaseUser.getIdToken(false).await().claims["role"] as? String
                } catch (_: Exception) {
                    null
                }
                _tokenRoleClaim.value = claimRole

                val enteredCode = pendingSignInAccessCode
                pendingSignInAccessCode = null
                val email = firebaseUser.email?.trim()?.lowercase().orEmpty()
                val existingAccount = authRepo.fetchExistingUserProfile(firebaseUser.uid)

                if (existingAccount != null && existingAccount.parsedStatus != AccountStatus.ACTIVE) {
                    _profileState.value = UiState.Success(existingAccount)
                    return@launch
                }

                val isAdminCandidate =
                    existingAccount?.parsedRole?.isAdminAccess == true ||
                        existingAccount?.isSuperAdminAccount == true ||
                        claimRole == UserRole.ADMIN.name ||
                        claimRole == UserRole.SUPER_ADMIN.name ||
                        email == AuthProfileRepository.SUPER_ADMIN_EMAIL ||
                        email == AuthProfileRepository.BOOTSTRAPPED_ADMIN_EMAIL

                var verifiedCodeId: String? = null
                if (isAdminCandidate) {
                    val configuredCode = authRepo.fetchAdminAccessCodeForCurrentUser(email)
                    if (configuredCode != null && (configuredCode.requireOnLogin || !enteredCode.isNullOrBlank())) {
                        val matchesEntered = !enteredCode.isNullOrBlank() &&
                            CryptoAccessGenerator.sha256Hex(enteredCode) == configuredCode.codeHash
                        if (!matchesEntered) {
                            pendingChallengeUser = firebaseUser
                            pendingSignInAccessCode = enteredCode
                            _pendingAdminCodeChallenge.value = AdminCodeChallenge(
                                email = email,
                                codeId = configuredCode.id,
                                expectedHash = configuredCode.codeHash,
                                errorMessage = if (!enteredCode.isNullOrBlank()) {
                                    "El código de acceso ingresado no corresponde a $email. Intenta nuevamente."
                                } else {
                                    null
                                }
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
                        } else {
                            verifiedCodeId = configuredCode.id
                        }
                    }
                }

                val result = authRepo.ensureAuthenticatedProfile(firebaseUser, enteredCode)
                var account = result.getOrElse { err ->
                    _profileState.value = UiState.Error(err.localizedMessage ?: "Error cargando perfil.")
                    return@launch
                }

                if (verifiedCodeId != null) {
                    authRepo.logAuditEvent(
                        action = "VERIFY_ADMIN_ACCESS_CODE",
                        entityType = "adminAccessCodes",
                        entityId = verifiedCodeId,
                        summary = "Acceso administrativo validado antes de conceder sesión para ${account.email}"
                    )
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

                _profileState.value = UiState.Success(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _profileState.value = UiState.Error(e.localizedMessage ?: "Error inesperado.")
            }
        }
    }

    fun submitAdminCodeChallenge(rawCode: String) {
        val challenge = _pendingAdminCodeChallenge.value ?: return
        val trimmed = rawCode.trim()
        if (trimmed.length < 8) {
            _pendingAdminCodeChallenge.value = challenge.copy(
                errorMessage = "El código de acceso debe tener al menos 8 caracteres."
            )
            return
        }
        val matches = CryptoAccessGenerator.sha256Hex(trimmed) == challenge.expectedHash
        if (matches) {
            val targetUser = pendingChallengeUser
            _pendingAdminCodeChallenge.value = null
            pendingChallengeUser = null
            viewModelScope.launch {
                if (targetUser != null) {
                    _profileState.value = UiState.Loading
                    val result = authRepo.ensureAuthenticatedProfile(targetUser, trimmed)
                    val account = result.getOrElse { err ->
                        _profileState.value = UiState.Error(err.localizedMessage ?: "Error cargando perfil.")
                        return@launch
                    }
                    authRepo.logAuditEvent(
                        action = "VERIFY_ADMIN_ACCESS_CODE",
                        entityType = "adminAccessCodes",
                        entityId = challenge.codeId,
                        summary = "Acceso administrativo verificado para ${challenge.email}"
                    )
                    _profileState.value = UiState.Success(account)
                }
            }
        } else {
            _pendingAdminCodeChallenge.value = challenge.copy(
                errorMessage = "El código de acceso ingresado es incorrecto."
            )
            viewModelScope.launch {
                authRepo.logAuditEvent(
                    action = "FAILED_ADMIN_ACCESS_CODE",
                    entityType = "adminAccessCodes",
                    entityId = challenge.codeId,
                    summary = "Intento con código incorrecto para ${challenge.email}",
                    outcome = "DENIED"
                )
            }
        }
    }

    fun clearProfile() {
        _profileState.value = null
        _tokenRoleClaim.value = null
        _pendingAdminCodeChallenge.value = null
        pendingSignInAccessCode = null
        pendingChallengeUser = null
    }

    fun claimInvite(code: String) {
        viewModelScope.launch {
            _inviteMessage.value = null
            val res = authRepo.claimInviteWithCode(code)
            res.fold(
                onSuccess = { account ->
                    _profileState.value = UiState.Success(account)
                    _inviteMessage.value = "Acceso institucional activado como ${account.role}."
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
