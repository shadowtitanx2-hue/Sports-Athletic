package com.example.data

import android.content.Context
import com.example.model.AccountStatus
import com.example.model.AdminAccessCode
import com.example.model.AuditLogEntry
import com.example.model.MemberInvite
import com.example.model.UserAccount
import com.example.model.UserCreationQuota
import com.example.model.UserRole
import com.example.model.safeEnum
import com.example.network.BackendApiClient
import com.example.network.BackendApiException
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.security.AuthSecurityHelpers
import com.example.security.CloudFunctionsConfig
import com.example.security.UserCreationQuotaPolicy
import com.example.util.LocalAuthorizationException
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class CreatedInviteResult(
    val inviteId: String,
    val oneTimeAccessCode: String,
    val email: String,
    val nombres: String,
    val apellidos: String,
    val role: UserRole
)

data class ResetAccessResult(
    val userId: String,
    val email: String,
    val fullName: String,
    val temporaryAccessCode: String,
    val role: String = "",
    val codeId: String = "",
    val expiresAt: String = "",
    val revokedPreviousCodesCount: Int = 0
)

data class AdminAccessCodeConfigResult(
    val codeId: String,
    val email: String,
    val accessCode: String,
    val requireOnLogin: Boolean,
    val lockedBySuperAdmin: Boolean
)

sealed interface AdminAccessCodeLookupResult {
    data class Found(val code: AdminAccessCode) : AdminAccessCodeLookupResult
    data object NotConfigured : AdminAccessCodeLookupResult
    data object NetworkError : AdminAccessCodeLookupResult
    data object PermissionDenied : AdminAccessCodeLookupResult
    data object UnknownError : AdminAccessCodeLookupResult

    companion object {
        fun fromError(error: Throwable): AdminAccessCodeLookupResult {
            val be = generateSequence(error) { it.cause }
                .filterIsInstance<BackendApiException>()
                .firstOrNull()
            if (be != null) {
                return when (be.httpStatus) {
                    401, 403 -> PermissionDenied
                    404 -> NotConfigured
                    408, 429, 502, 503, 504 -> NetworkError
                    else -> UnknownError
                }
            }
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            return when (fsErr?.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> PermissionDenied
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.ABORTED,
                FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> NetworkError
                else -> if (error is java.io.IOException) NetworkError else UnknownError
            }
        }
    }
}

sealed interface AdminAccessCodeVerifyResult {
    data class Verified(val codeId: String, val role: String) : AdminAccessCodeVerifyResult
    data object Invalid : AdminAccessCodeVerifyResult
    data object NetworkError : AdminAccessCodeVerifyResult
    data object PermissionDenied : AdminAccessCodeVerifyResult
    data object SuperAdminRecoveryRequired : AdminAccessCodeVerifyResult
    data object UnknownError : AdminAccessCodeVerifyResult
}

sealed interface SuperAdminRecoveryVerifyResult {
    data class Verified(
        val challengeId: String,
        val uid: String,
        val email: String,
        val role: String = UserRole.SUPER_ADMIN.name
    ) : SuperAdminRecoveryVerifyResult
    data class Denied(val errorCode: String, val message: String) : SuperAdminRecoveryVerifyResult
    data object NetworkError : SuperAdminRecoveryVerifyResult
    data object UnknownError : SuperAdminRecoveryVerifyResult
}

class AuthProfileRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() },
    private val currentUidProvider: () -> String? = { auth.currentUser?.uid },
    private val currentDisplayNameProvider: () -> String = { auth.currentUser?.displayName.orEmpty() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    private fun requireUid(): String =
        currentUidProvider() ?: throw IllegalStateException("Debes iniciar sesión para continuar.")

    suspend fun fetchExistingUserProfile(uid: String): UserAccount? {
        return try {
            val currentUid = currentUidProvider()
            val resp = if (currentUid == uid) apiProvider().getOwnProfile() else apiProvider().getUser(uid)
            if (resp.code() == 404 || resp.code() == 403) {
                if (currentUid == uid && resp.code() == 403) {
                    val err = com.example.network.BackendApiErrorParser.parse(resp)
                    if (err.errorCode != "PROFILE_NOT_FOUND") throw err
                }
                return null
            }
            BackendMappers.toUserAccount(FirestoreRepoHelpers.callApi { resp }.user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendApiException) {
            if (currentUidProvider() == uid && e.httpStatus !in setOf(404)) throw e
            null
        } catch (e: Exception) {
            if (currentUidProvider() == uid) throw e
            null
        }
    }

    suspend fun ensureAuthenticatedProfile(
        firebaseUser: FirebaseUser,
        enteredAccessCode: String? = null
    ): Result<UserAccount> = ensureAuthenticatedProfileForVerifiedSession(
        uid = firebaseUser.uid,
        email = firebaseUser.email?.trim()?.lowercase().orEmpty(),
        emailVerified = firebaseUser.isEmailVerified,
        displayName = firebaseUser.displayName.orEmpty(),
        enteredAccessCode = enteredAccessCode
    )

    internal suspend fun ensureAuthenticatedProfileForVerifiedSession(
        uid: String,
        email: String,
        emailVerified: Boolean,
        displayName: String = "",
        enteredAccessCode: String? = null
    ): Result<UserAccount> {
        if (!emailVerified) {
            return Result.failure(IllegalStateException("Debes verificar tu correo electrónico antes de continuar."))
        }
        val cleanUid = uid.trim()
        val normalizedEmail = email.trim().lowercase()
        val cleanCode = enteredAccessCode?.trim().orEmpty()

        return try {
            var session = FirestoreRepoHelpers.callApi("profile", "users") {
                apiProvider().ensureSession()
            }

            if (session.needsActivation && cleanCode.length >= 8) {
                val claimResp = apiProvider().claimInvite(
                    mapOf(
                        "code" to cleanCode,
                        "displayName" to displayName
                    )
                )
                if (claimResp.isSuccessful) {
                    com.example.network.RealtimeSyncBus.notifyChanged("profile")
                    com.example.network.RealtimeSyncBus.notifyChanged("users")
                    com.example.network.RealtimeSyncBus.notifyChanged("invites")
                    session = FirestoreRepoHelpers.callApi("profile") { apiProvider().ensureSession() }
                } else {
                    FirestoreRepoHelpers.callApi("profile", "users", "admin_codes") {
                        apiProvider().activateWithAccessCode(
                            mapOf(
                                "code" to cleanCode,
                                "displayName" to displayName
                            )
                        )
                    }
                    session = FirestoreRepoHelpers.callApi("profile") { apiProvider().ensureSession() }
                }
            } else if (
                !session.needsActivation &&
                session.mustResetAccessCode &&
                cleanCode.length >= 8 &&
                session.role !in setOf(UserRole.ADMIN.name, UserRole.SUPER_ADMIN.name)
            ) {
                FirestoreRepoHelpers.callApi("profile", "users", "admin_codes", "audit") {
                    apiProvider().verifyRecoveryCode(mapOf("code" to cleanCode))
                }
                session = FirestoreRepoHelpers.callApi("profile") { apiProvider().ensureSession() }
            }

            val (nom, ape) = BackendMappers.splitFullName(
                session.displayName.ifBlank { displayName.ifBlank { normalizedEmail.substringBefore("@") } }
            )
            Result.success(
                UserAccount(
                    id = session.uid.ifBlank { cleanUid },
                    userId = session.uid.ifBlank { cleanUid },
                    email = session.email.ifBlank { normalizedEmail },
                    nombres = nom.ifBlank { "Usuario" },
                    apellidos = ape,
                    phone = session.phone,
                    role = session.role,
                    status = if (session.needsActivation) AccountStatus.ACTIVE.name else session.status,
                    activationStatus = if (session.needsActivation) "PENDING_ACTIVATION" else "ACTIVATED",
                    mustResetAccessCode = session.mustResetAccessCode || session.needsActivation
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeUserAccount(uid: String): Flow<UserAccount?> {
        val currentUid = requireUid()
        if (currentUid != uid) throw IllegalStateException("Sesión no coincide.")
        return FirestoreRepoHelpers.observeRest("profile", "users") {
            val resp = apiProvider().getOwnProfile()
            if (resp.code() == 404 || resp.code() == 403) null
            else BackendMappers.toUserAccount(FirestoreRepoHelpers.callApi { resp }.user)
        }
    }

    fun observeAllUsers(): Flow<List<UserAccount>> =
        FirestoreRepoHelpers.observeRest("users", "profile") {
            FirestoreRepoHelpers.callApi { apiProvider().getUsers() }.items
                .map(BackendMappers::toUserAccount)
        }

    fun observeInvites(): Flow<List<MemberInvite>> =
        FirestoreRepoHelpers.observeRest("invites") {
            FirestoreRepoHelpers.callApi { apiProvider().getInvites() }.items
                .map(BackendMappers::toMemberInvite)
        }

    fun observeCreatedInvites(creatorUid: String): Flow<List<MemberInvite>> {
        val currentUid = requireUid()
        if (currentUid != creatorUid) throw IllegalStateException("Sesión no coincide.")
        return FirestoreRepoHelpers.observeRest("invites") {
            FirestoreRepoHelpers.callApi { apiProvider().getInvites() }.items
                .map(BackendMappers::toMemberInvite)
                .filter { it.createdByUid == creatorUid || it.createdByUid.isBlank() }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }
    }

    fun observeUserCreationQuota(creatorUid: String): Flow<UserCreationQuota?> {
        val currentUid = requireUid()
        if (currentUid != creatorUid) throw IllegalStateException("Sesión no coincide.")
        return FirestoreRepoHelpers.observeRest("invites", "users") {
            val resp = apiProvider().getQuotas()
            if (resp.code() == 404) null
            else {
                val map = FirestoreRepoHelpers.callApi { resp }
                BackendMappers.toUserCreationQuota(map, creatorUid)
            }
        }
    }

    fun observeAdminAccessCodes(isSuperAdmin: Boolean, callerEmail: String): Flow<List<AdminAccessCode>> =
        FirestoreRepoHelpers.observeRest("admin_codes") {
            val normalized = callerEmail.trim().lowercase()
            FirestoreRepoHelpers.callApi { apiProvider().getAdminAccessCodes() }.items
                .map(BackendMappers::toAdminAccessCode)
                .let { list ->
                    if (isSuperAdmin) list else list.filter { it.email.lowercase() == normalized }
                }
        }

    suspend fun saveAdminAccessCode(
        targetEmail: String
    ): Result<AdminAccessCodeConfigResult> {
        val normalizedEmail = targetEmail.trim().lowercase()
        val emailError = AuthSecurityHelpers.validateRequiredEmail(normalizedEmail)
        if (emailError != null) return Result.failure(IllegalArgumentException(emailError))
        return try {
            requireUid()
            val body = FirestoreRepoHelpers.callApi("admin_codes", "audit") {
                apiProvider().createAdminAccessCode(
                    mapOf(
                        "role" to "ADMIN",
                        "targetEmail" to normalizedEmail,
                        "maxUses" to 5,
                        "expiresInDays" to 30
                    )
                )
            }
            Result.success(
                AdminAccessCodeConfigResult(
                    codeId = BackendMappers.str(body, "id"),
                    email = normalizedEmail,
                    accessCode = BackendMappers.str(body, "code", default = ""),
                    requireOnLogin = true,
                    lockedBySuperAdmin = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyAdminAccessCode(
        rawCode: String,
        preliminary: Boolean = false
    ): AdminAccessCodeVerifyResult {
        val cleanCode = rawCode.trim()
        if (cleanCode.length < 8) return AdminAccessCodeVerifyResult.Invalid
        return try {
            val payload = if (preliminary) {
                mapOf<String, Any?>("code" to cleanCode, "preliminary" to true)
            } else {
                mapOf<String, Any?>("code" to cleanCode)
            }
            val body = FirestoreRepoHelpers.callApi {
                apiProvider().verifyAdminAccessCode(payload)
            }
            val verified = body["verified"] as? Boolean ?: false
            if (verified) {
                AdminAccessCodeVerifyResult.Verified(
                    codeId = BackendMappers.str(body, "codeId"),
                    role = BackendMappers.str(body, "role")
                )
            } else {
                AdminAccessCodeVerifyResult.Invalid
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendApiException) {
            when {
                e.httpStatus == 403 && e.errorCode == "SUPER_ADMIN_RECOVERY_DEDICATED_REQUIRED" ->
                    AdminAccessCodeVerifyResult.SuperAdminRecoveryRequired
                e.httpStatus == 403 && e.errorCode == "INVALID_ACCESS_CODE" -> AdminAccessCodeVerifyResult.Invalid
                e.httpStatus == 401 || e.httpStatus == 403 -> AdminAccessCodeVerifyResult.PermissionDenied
                e.httpStatus in setOf(408, 429, 502, 503, 504) -> AdminAccessCodeVerifyResult.NetworkError
                else -> AdminAccessCodeVerifyResult.UnknownError
            }
        } catch (e: java.io.IOException) {
            AdminAccessCodeVerifyResult.NetworkError
        } catch (_: Exception) {
            AdminAccessCodeVerifyResult.UnknownError
        }
    }

    suspend fun verifySuperAdminRecoveryCode(rawCode: String): SuperAdminRecoveryVerifyResult {
        val cleanCode = rawCode.trim()
        if (cleanCode.length < 8) {
            return SuperAdminRecoveryVerifyResult.Denied(
                errorCode = "VALIDATION_ERROR",
                message = "El código de recuperación debe tener al menos 8 caracteres."
            )
        }
        return try {
            val body = FirestoreRepoHelpers.callApi("profile", "users", "admin_codes", "audit") {
                apiProvider().verifySuperAdminRecoveryCode(mapOf("code" to cleanCode))
            }
            val verified = body["verified"] as? Boolean ?: false
            val role = BackendMappers.str(body, "role").trim().uppercase()
            val uid = BackendMappers.str(body, "uid").trim()
            val email = BackendMappers.str(body, "email").trim()
            val challengeId = BackendMappers.str(body, "challengeId").trim()
            if (verified && role == UserRole.SUPER_ADMIN.name && uid.isNotBlank() && email.isNotBlank()) {
                SuperAdminRecoveryVerifyResult.Verified(
                    challengeId = challengeId,
                    uid = uid,
                    email = email,
                    role = role
                )
            } else {
                SuperAdminRecoveryVerifyResult.Denied(
                    errorCode = "INVALID_SUPER_ADMIN_RECOVERY_CODE",
                    message = "El servidor no confirmó la recuperación de SUPER_ADMIN."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendApiException) {
            when {
                e.httpStatus in setOf(408, 502, 503, 504) -> SuperAdminRecoveryVerifyResult.NetworkError
                e.httpStatus in setOf(400, 401, 403, 404, 409, 429) -> SuperAdminRecoveryVerifyResult.Denied(
                    errorCode = e.errorCode,
                    message = e.serverMessage.ifBlank {
                        "No se pudo validar el código de recuperación de SUPER_ADMIN."
                    }
                )
                else -> SuperAdminRecoveryVerifyResult.UnknownError
            }
        } catch (_: java.io.IOException) {
            SuperAdminRecoveryVerifyResult.NetworkError
        } catch (_: Exception) {
            SuperAdminRecoveryVerifyResult.UnknownError
        }
    }

    suspend fun fetchAdminAccessCodeForCurrentUser(email: String): AdminAccessCodeLookupResult {
        val normalized = email.trim().lowercase()
        if (normalized.isBlank()) return AdminAccessCodeLookupResult.NotConfigured
        return try {
            val rawItems = FirestoreRepoHelpers.callApi { apiProvider().getAdminAccessCodes() }.items
            val nowMs = System.currentTimeMillis()
            val found = rawItems.firstOrNull { raw ->
                val target = BackendMappers.str(raw, "target_email", "email").trim().lowercase()
                val role = BackendMappers.str(raw, "role", default = "ADMIN").trim().uppercase()
                val status = BackendMappers.str(raw, "status", default = "ACTIVE").trim().uppercase()
                val expiresTs = BackendMappers.ts(raw, "expires_at", "expiresAt")
                val notExpired = expiresTs == null || expiresTs.toDate().time > nowMs
                target == normalized && role == UserRole.ADMIN.name && status == "ACTIVE" && notExpired
            }?.let(BackendMappers::toAdminAccessCode)
            if (found != null) AdminAccessCodeLookupResult.Found(found) else AdminAccessCodeLookupResult.NotConfigured
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AdminAccessCodeLookupResult.fromError(e)
        }
    }

    suspend fun createMemberInvite(
        email: String,
        nombres: String,
        apellidos: String,
        role: UserRole,
        groupId: String = "",
        disciplineId: String = "",
        categoryId: String = "",
        parentPortalEnabled: Boolean? = null
    ): Result<CreatedInviteResult> {
        val normalizedEmail = email.trim().lowercase()
        val cleanNombres = nombres.trim()
        val cleanApellidos = apellidos.trim()
        if (normalizedEmail.length < 5 || !normalizedEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Ingresa un correo electrónico válido."))
        }
        if (cleanNombres.isBlank() || cleanApellidos.isBlank()) {
            return Result.failure(IllegalArgumentException("Nombres y apellidos son obligatorios."))
        }
        if (role == UserRole.GUEST || role == UserRole.SUPER_ADMIN) {
            return Result.failure(IllegalArgumentException("El rol SUPER_ADMIN es exclusivo del Administrador principal. Selecciona un rol permitido."))
        }
        return try {
            requireUid()
            val body = FirestoreRepoHelpers.callApi("invites", "audit") {
                apiProvider().createInvite(
                    mapOf(
                        "email" to normalizedEmail,
                        "invitedName" to "$cleanNombres $cleanApellidos".trim(),
                        "role" to role.name,
                        "groupId" to groupId.trim(),
                        "disciplineId" to disciplineId.trim(),
                        "categoryId" to categoryId.trim()
                    )
                )
            }
            Result.success(
                CreatedInviteResult(
                    inviteId = BackendMappers.str(body, "id"),
                    oneTimeAccessCode = BackendMappers.str(body, "oneTimeAccessCode"),
                    email = normalizedEmail,
                    nombres = cleanNombres,
                    apellidos = cleanApellidos,
                    role = role
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: LocalAuthorizationException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun validateInviteBeforeRegistration(rawCode: String, email: String): Result<MemberInvite> {
        val cleanCode = rawCode.trim()
        val cleanEmail = email.trim().lowercase()
        if (cleanCode.length < 8) {
            return Result.failure(IllegalArgumentException("El código de activación debe tener al menos 8 caracteres."))
        }
        val emailErr = AuthSecurityHelpers.validateRequiredEmail(cleanEmail)
        if (emailErr != null) {
            return Result.failure(IllegalArgumentException(emailErr))
        }
        val user = auth.currentUser
        if (user == null || !user.isEmailVerified) {
            return Result.failure(SecurityException("Debes iniciar sesión con un correo verificado para validar una invitación."))
        }
        val sessionEmail = user.email?.trim()?.lowercase().orEmpty()
        if (sessionEmail != cleanEmail) {
            return Result.failure(SecurityException("El correo de la invitación debe coincidir con tu sesión verificada actual."))
        }
        return try {
            val res = FirestoreRepoHelpers.callApi {
                apiProvider().validateInvite(mapOf("code" to cleanCode))
            }
            Result.success(BackendMappers.toMemberInvite(res.item))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun registerWithInvite(
        rawCode: String,
        email: String,
        password: String
    ): Result<UserAccount> {
        val cleanCode = rawCode.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanPass = password.trim()
        if (auth.currentUser != null) {
            return Result.failure(
                IllegalStateException("Ya tienes una sesión activa. Para registrar una cuenta nueva con invitación sin cerrar tu sesión actual, comparte el código de un solo uso con el usuario invitado.")
            )
        }
        if (cleanCode.length < 8) {
            return Result.failure(IllegalArgumentException("El código de activación debe tener al menos 8 caracteres."))
        }
        val emailErr = AuthSecurityHelpers.validateRequiredEmail(cleanEmail)
        if (emailErr != null) {
            return Result.failure(IllegalArgumentException(emailErr))
        }
        if (cleanPass.length < 6) {
            return Result.failure(IllegalArgumentException("La contraseña debe tener al menos 6 caracteres."))
        }
        if (!CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES) {
            return Result.failure(InviteSelfRegistrationDisabledException(INVITE_SIGNUP_BACKEND_DISABLED_MESSAGE))
        }
        return Result.failure(InviteSelfRegistrationDisabledException(INVITE_SIGNUP_ENDPOINT_MISSING_MESSAGE))
    }

    suspend fun claimInviteWithCode(rawCode: String): Result<UserAccount> {
        val trimmedCode = rawCode.trim()
        if (trimmedCode.length < 8) {
            return Result.failure(IllegalArgumentException("El código de activación debe tener al menos 8 caracteres."))
        }
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("Inicia sesión primero.")
            if (!user.isEmailVerified) {
                return Result.failure(SecurityException("Debes verificar tu correo electrónico antes de activar una invitación."))
            }
            val wrapper = FirestoreRepoHelpers.callApi("profile", "users", "invites", "audit") {
                apiProvider().claimInvite(
                    mapOf(
                        "code" to trimmedCode,
                        "displayName" to user.displayName.orEmpty()
                    )
                )
            }
            Result.success(BackendMappers.toUserAccount(wrapper.user))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateUserDetails(
        targetUid: String,
        nombres: String,
        apellidos: String,
        phone: String,
        newRole: UserRole,
        groupId: String,
        disciplineId: String,
        categoryId: String,
        specialty: String
    ): Result<Unit> {
        val cleanNombres = nombres.trim()
        if (cleanNombres.isBlank()) {
            return Result.failure(IllegalArgumentException("El nombre es obligatorio."))
        }
        return try {
            requireUid()
            val payload = mutableMapOf<String, Any?>(
                "displayName" to "$cleanNombres ${apellidos.trim()}".trim(),
                "phone" to phone.trim().take(40),
                "groupId" to groupId.trim().take(128),
                "disciplineId" to disciplineId.trim().take(128),
                "categoryId" to categoryId.trim().take(128),
                "specialty" to specialty.trim().take(160)
            )
            if (newRole != UserRole.SUPER_ADMIN) {
                payload["role"] = newRole.name
            }
            FirestoreRepoHelpers.callApi("users", "students", "teachers", "audit") {
                apiProvider().updateUser(targetUid, payload)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleUserStatus(
        targetUid: String,
        newStatus: AccountStatus,
        reason: String = ""
    ): Result<Unit> {
        return try {
            val adminUid = requireUid()
            if (targetUid == adminUid && newStatus != AccountStatus.ACTIVE) {
                return Result.failure(IllegalArgumentException("No puedes suspender ni desactivar tu propia cuenta."))
            }
            val mappedStatus = when (newStatus) {
                AccountStatus.ACTIVE -> "ACTIVE"
                AccountStatus.SUSPENDED -> "SUSPENDED"
                AccountStatus.INACTIVE -> "DISABLED"
            }
            FirestoreRepoHelpers.callApi("users", "audit") {
                apiProvider().updateUserStatus(
                    targetUid,
                    mapOf("status" to mappedStatus)
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resetUserAccess(targetUid: String): Result<ResetAccessResult> {
        return try {
            requireUid()
            val body = FirestoreRepoHelpers.callApi("users", "admin_codes", "audit") {
                apiProvider().resetUserAccess(targetUid)
            }
            Result.success(
                ResetAccessResult(
                    userId = BackendMappers.str(body, "userId", default = targetUid),
                    email = BackendMappers.str(body, "email"),
                    fullName = BackendMappers.str(body, "fullName"),
                    temporaryAccessCode = BackendMappers.str(body, "temporaryAccessCode"),
                    role = BackendMappers.str(body, "role"),
                    codeId = BackendMappers.str(body, "codeId"),
                    expiresAt = BackendMappers.str(body, "expiresAt"),
                    revokedPreviousCodesCount = BackendMappers.lng(body, "revokedPreviousCodesCount").toInt()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun completeFirstAccessSetup(newPersonalCode: String): Result<Unit> {
        val uid = currentUidProvider() ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        val trimmed = newPersonalCode.trim()
        if (trimmed.length < 8) {
            return Result.failure(IllegalArgumentException("El código temporal debe tener al menos 8 caracteres."))
        }
        return try {
            val existingProfile = fetchExistingUserProfile(uid)
            if (existingProfile != null && existingProfile.parsedRole != UserRole.GUEST) {
                if (existingProfile.isSuperAdminAccount) {
                    return Result.failure(
                        SecurityException("La recuperación de SUPER_ADMIN requiere el flujo dedicado de recuperación.")
                    )
                } else if (existingProfile.parsedRole.isAdminAccess) {
                    when (verifyAdminAccessCode(trimmed, preliminary = false)) {
                        is AdminAccessCodeVerifyResult.Verified -> {
                            com.example.network.RealtimeSyncBus.notifyChanged("profile")
                            com.example.network.RealtimeSyncBus.notifyChanged("users")
                            com.example.network.RealtimeSyncBus.notifyChanged("admin_codes")
                            com.example.network.RealtimeSyncBus.notifyChanged("audit")
                        }
                        AdminAccessCodeVerifyResult.Invalid -> {
                            return Result.failure(IllegalArgumentException("El código de acceso administrativo no es válido o expiró."))
                        }
                        AdminAccessCodeVerifyResult.PermissionDenied -> {
                            return Result.failure(SecurityException("No cuentas con permisos administrativos vigentes para validar este código."))
                        }
                        AdminAccessCodeVerifyResult.SuperAdminRecoveryRequired -> {
                            return Result.failure(SecurityException("La recuperación de SUPER_ADMIN requiere el flujo dedicado de recuperación."))
                        }
                        AdminAccessCodeVerifyResult.NetworkError -> {
                            return Result.failure(IllegalStateException("Error de red al validar el código administrativo. Intenta nuevamente."))
                        }
                        AdminAccessCodeVerifyResult.UnknownError -> {
                            return Result.failure(IllegalStateException("No se pudo validar el código administrativo."))
                        }
                    }
                } else {
                    FirestoreRepoHelpers.callApi("profile", "users", "admin_codes", "audit") {
                        apiProvider().verifyRecoveryCode(mapOf("code" to trimmed))
                    }
                }
            } else {
                val claimResp = apiProvider().claimInvite(
                    mapOf(
                        "code" to trimmed,
                        "displayName" to currentDisplayNameProvider()
                    )
                )
                if (claimResp.isSuccessful) {
                    com.example.network.RealtimeSyncBus.notifyChanged("profile")
                    com.example.network.RealtimeSyncBus.notifyChanged("users")
                    com.example.network.RealtimeSyncBus.notifyChanged("invites")
                } else {
                    FirestoreRepoHelpers.callApi("profile", "users", "admin_codes") {
                        apiProvider().activateWithAccessCode(
                            mapOf(
                                "code" to trimmed,
                                "displayName" to currentDisplayNameProvider()
                            )
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateOwnBasicProfile(nombres: String, apellidos: String, phone: String): Result<Unit> {
        auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        if (nombres.trim().isBlank()) return Result.failure(IllegalArgumentException("El nombre es obligatorio."))
        return try {
            FirestoreRepoHelpers.callApi("profile", "users") {
                apiProvider().updateOwnProfile(
                    mapOf(
                        "displayName" to "${nombres.trim()} ${apellidos.trim()}".trim(),
                        "phone" to phone.trim().take(32)
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeInvite(inviteId: String): Result<Unit> {
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("invites", "audit") {
                apiProvider().revokeInvite(inviteId)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun regenerateInviteCode(inviteId: String): Result<CreatedInviteResult> {
        return try {
            requireUid()
            val body = FirestoreRepoHelpers.callApi("invites", "audit") {
                apiProvider().regenerateInvite(inviteId)
            }
            Result.success(
                CreatedInviteResult(
                    inviteId = BackendMappers.str(body, "id", default = inviteId),
                    oneTimeAccessCode = BackendMappers.str(body, "oneTimeAccessCode"),
                    email = BackendMappers.str(body, "email"),
                    nombres = "",
                    apellidos = "",
                    role = safeEnum(BackendMappers.str(body, "role"), UserRole.STUDENT)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun logAuditEvent(
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
        outcome: String = "SUCCESS"
    ) {
        // Authoritative audit trails are recorded server-side on backend transactions.
        runCatching {
            android.util.Log.d(
                "AuthProfileRepo",
                "Client audit marker action=$action entityType=$entityType entityId=$entityId outcome=$outcome"
            )
        }
    }

    fun observeAuditLogs(): Flow<List<AuditLogEntry>> =
        FirestoreRepoHelpers.observeRest("audit") {
            FirestoreRepoHelpers.callApi { apiProvider().getAuditLogs(limit = 200) }.items
                .map(BackendMappers::toAuditLogEntry)
        }

    companion object {
        const val SUPER_ADMIN_EMAIL = "eltails9000@gmail.com"
        const val SUPER_ADMIN_NOMBRES = "Administrador"
        const val SUPER_ADMIN_APELLIDOS = "principal"
        const val BOOTSTRAPPED_ADMIN_EMAIL = "shadowtitanx2@gmail.com"
        const val INVITE_SIGNUP_BACKEND_DISABLED_MESSAGE =
            "El registro directo con código de invitación no está disponible porque requiere validación previa en el servidor (ENABLE_BACKEND_CALLABLES=false). Si ya tienes una cuenta verificada, inicia sesión y activa tu código desde el portal, o solicita apoyo a la administración."
        const val INVITE_SIGNUP_ENDPOINT_MISSING_MESSAGE =
            "El registro directo con código de invitación requiere una función de servidor dedicada para validar invitaciones sin sesión activa. Verifica tu cuenta primero y canjea tu código al iniciar sesión."
    }
}

class InviteSelfRegistrationDisabledException(message: String) : IllegalStateException(message)
