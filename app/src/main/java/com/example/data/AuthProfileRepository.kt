package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AccountStatus
import com.example.model.AdminAccessCode
import com.example.model.AuditLogEntry
import com.example.model.MemberInvite
import com.example.model.UserAccount
import com.example.model.UserCreationQuota
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.CloudFunctionsConfig
import com.example.security.CryptoAccessGenerator
import com.example.security.FeatureFlags
import com.example.security.OperationType
import com.example.security.UserCreationQuotaPolicy
import com.example.security.handleFirestoreError
import com.example.util.LocalAuthorizationException
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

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
    val temporaryAccessCode: String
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

class AuthProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Debes iniciar sesión para continuar.")

    private fun normalizedCurrentEmail(): String =
        auth.currentUser?.email?.trim()?.lowercase().orEmpty()

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private suspend fun isCurrentCallerSuperAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        if (!user.isEmailVerified) return false
        val email = user.email?.trim()?.lowercase().orEmpty()
        val account = try {
            loadTargetAccount(user.uid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        if (account != null) {
            if (account.parsedStatus != AccountStatus.ACTIVE) return false
            if (account.parsedRole == UserRole.SUPER_ADMIN) return true
            if (account.role.isNotBlank() && account.parsedRole != UserRole.SUPER_ADMIN) return false
        }
        if (email == SUPER_ADMIN_EMAIL) return true
        val hasClaim = try {
            user.getIdToken(false).await().claims["role"] == UserRole.SUPER_ADMIN.name
        } catch (_: Exception) {
            false
        }
        if (hasClaim) return true
        return try {
            db.collection("superAdmins").document(user.uid).get().await().exists()
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun isCurrentCallerAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        if (!user.isEmailVerified) return false
        if (isCurrentCallerSuperAdmin()) return true
        val email = user.email?.trim()?.lowercase().orEmpty()
        val account = try {
            loadTargetAccount(user.uid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        if (account != null && (account.parsedStatus != AccountStatus.ACTIVE || !account.parsedRole.isAdminAccess)) {
            return false
        }
        if (account?.parsedRole?.isAdminAccess == true) return true
        if (email == BOOTSTRAPPED_ADMIN_EMAIL) return true
        val hasClaim = try {
            user.getIdToken(false).await().claims["role"] == UserRole.ADMIN.name
        } catch (_: Exception) {
            false
        }
        if (hasClaim) return true
        return try {
            db.collection("admins").document(user.uid).get().await().exists()
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun loadTargetAccount(targetUid: String): UserAccount? {
        val snap = db.collection("users").document(targetUid).get().await()
        return snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }

    /**
     * Resolves the caller's effective role for invite creation in a single read of users/{uid}.
     * Unlike isCurrentCallerSuperAdmin()/isCurrentCallerAdmin(), this NEVER swallows Firestore
     * or network errors from users/{uid} into `false`, preventing a real SUPER_ADMIN from being
     * silently downgraded when the profile read fails (e.g., App Check 403 or PERMISSION_DENIED).
     */
    private suspend fun resolveInviteCallerRoleStrict(user: FirebaseUser): UserRole {
        if (!user.isEmailVerified) {
            throw LocalAuthorizationException(
                "Debes verificar tu correo electrónico antes de crear invitaciones.",
                "EMAIL_NOT_VERIFIED"
            )
        }
        val account = loadTargetAccount(user.uid)
        if (account != null) {
            if (account.parsedStatus != AccountStatus.ACTIVE) {
                throw LocalAuthorizationException(
                    "Tu cuenta no está activa para crear usuarios.",
                    "PROFILE_INACTIVE"
                )
            }
            if (account.parsedRole == UserRole.SUPER_ADMIN) {
                return UserRole.SUPER_ADMIN
            }
            if (account.role.isNotBlank()) {
                return account.parsedRole
            }
        }
        val email = user.email?.trim()?.lowercase().orEmpty()
        if (email == SUPER_ADMIN_EMAIL) return UserRole.SUPER_ADMIN
        val claims = try {
            user.getIdToken(false).await().claims
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
        if (claims["role"] == UserRole.SUPER_ADMIN.name) return UserRole.SUPER_ADMIN
        val isSuperMarker = try {
            db.collection("superAdmins").document(user.uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (isSuperMarker) return UserRole.SUPER_ADMIN
        if (email == BOOTSTRAPPED_ADMIN_EMAIL) return UserRole.ADMIN
        if (claims["role"] == UserRole.ADMIN.name) return UserRole.ADMIN
        val isAdminMarker = try {
            db.collection("admins").document(user.uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (isAdminMarker) return UserRole.ADMIN
        throw LocalAuthorizationException(
            "Tu perfil institucional no tiene un rol activo habilitado para crear invitaciones.",
            "ROLE_MISSING"
        )
    }

    private suspend fun isProtectedSuperAdmin(targetUid: String, existing: UserAccount?): Boolean {
        if (existing?.isSuperAdminAccount == true) return true
        return try {
            db.collection("superAdmins").document(targetUid).get().await().exists()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchExistingUserProfile(uid: String): UserAccount? {
        return try {
            val snap = db.collection("users").document(uid).get().await()
            if (snap.exists()) {
                snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            if (auth.currentUser?.uid == uid) {
                throw e
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun ensureAuthenticatedProfile(
        firebaseUser: FirebaseUser,
        enteredAccessCode: String? = null
    ): Result<UserAccount> {
        val email = firebaseUser.email?.trim()?.lowercase().orEmpty()
        val hasSuperAdminClaim = try {
            firebaseUser.getIdToken(false).await().claims["role"] == UserRole.SUPER_ADMIN.name
        } catch (_: Exception) {
            false
        }
        if (!firebaseUser.isEmailVerified) {
            return Result.failure(IllegalStateException("Debes verificar tu correo electrónico antes de continuar."))
        }
        val isPrincipalSuperAdmin =
            email == SUPER_ADMIN_EMAIL || hasSuperAdminClaim
        val uid = firebaseUser.uid
        val displayName = firebaseUser.displayName?.trim().orEmpty()
        val parts = displayName.split(" ").filter { it.isNotBlank() }
        val nombres = parts.firstOrNull() ?: email.substringBefore("@").ifBlank { "Usuario" }
        val apellidos = parts.drop(1).joinToString(" ")
        // Legacy compatibility: kept temporarily until SUPER_ADMIN claim/backup access is verified in production.
        // Strictly capped to ADMIN (never SUPER_ADMIN) and requires emailVerified == true in both rules & client.
        val isBootstrappedAdmin =
            !isPrincipalSuperAdmin && email == BOOTSTRAPPED_ADMIN_EMAIL

        return try {
            val userRef = db.collection("users").document(uid)
            val snap = userRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null) {
                    if (isPrincipalSuperAdmin) {
                        if (existing.parsedStatus != AccountStatus.ACTIVE) {
                            return Result.success(existing)
                        }
                        val isExactPrincipalEmail = email == SUPER_ADMIN_EMAIL
                        val eligibleSuperAdmin = isExactPrincipalEmail || existing.parsedRole == UserRole.SUPER_ADMIN
                        if (eligibleSuperAdmin) {
                            if (isExactPrincipalEmail) {
                                val superRef = db.collection("superAdmins").document(uid)
                                val hadSuperGrant = superRef.get().await().exists()
                                if (!hadSuperGrant) {
                                    superRef.set(
                                        mapOf(
                                            "email" to email,
                                            "grantedByUid" to uid,
                                            "createdAt" to FieldValue.serverTimestamp()
                                        )
                                    ).await()
                                }
                            }
                            val updatedNombres = if (isExactPrincipalEmail || existing.nombres.isBlank()) SUPER_ADMIN_NOMBRES else existing.nombres
                            val updatedApellidos = if (isExactPrincipalEmail || (existing.nombres.isBlank() && existing.apellidos.isBlank())) SUPER_ADMIN_APELLIDOS else existing.apellidos
                            userRef.update(
                                mapOf(
                                    "nombres" to updatedNombres,
                                    "apellidos" to updatedApellidos,
                                    "role" to UserRole.SUPER_ADMIN.name,
                                    "activationStatus" to "ACTIVATED",
                                    "mustResetAccessCode" to false,
                                    "lastLoginAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                            return Result.success(
                                existing.copy(
                                    nombres = updatedNombres,
                                    apellidos = updatedApellidos,
                                    role = UserRole.SUPER_ADMIN.name,
                                    activationStatus = "ACTIVATED",
                                    mustResetAccessCode = false
                                )
                            )
                        }
                    }
                    if (isBootstrappedAdmin &&
                        existing.parsedStatus == AccountStatus.ACTIVE &&
                        existing.parsedRole.isAdminAccess
                    ) {
                        val adminRef = db.collection("admins").document(uid)
                        if (!adminRef.get().await().exists()) {
                            adminRef.set(
                                mapOf(
                                    "email" to email,
                                    "grantedByUid" to uid,
                                    "createdAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                    }
                    if (existing.parsedStatus == AccountStatus.ACTIVE) {
                        try {
                            userRef.update(
                                mapOf(
                                    "lastLoginAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        } catch (_: Exception) {
                            // Best-effort timestamp update; profile stays readable
                        }
                    }
                    return Result.success(existing)
                }
            }

            // Only claim a non-admin invite automatically when the user also provided the matching secure invite code
            var matchedInvite: MemberInvite? = null
            val cleanCode = enteredAccessCode?.trim().orEmpty()
            if (!isPrincipalSuperAdmin && !isBootstrappedAdmin && email.isNotBlank() && cleanCode.length >= 8) {
                val expectedHash = CryptoAccessGenerator.sha256Hex(cleanCode)
                val inviteSnap = db.collection("invites")
                    .whereEqualTo("email", email)
                    .get()
                    .await()
                matchedInvite = inviteSnap.toObjects(MemberInvite::class.java)
                    .firstOrNull {
                        it.status == "PENDING" &&
                            (it.role == UserRole.TEACHER.name || it.role == UserRole.STUDENT.name || it.role == UserRole.PARENT.name) &&
                            it.codeHash == expectedHash &&
                            (it.expiresAt == null || it.expiresAt.toDate().after(Date()))
                    }
            }

            val isExactPrincipalEmail = email == SUPER_ADMIN_EMAIL
            val assignedRole = when {
                isExactPrincipalEmail || hasSuperAdminClaim -> UserRole.SUPER_ADMIN.name
                isBootstrappedAdmin -> UserRole.ADMIN.name
                matchedInvite != null -> matchedInvite.role
                else -> UserRole.GUEST.name
            }

            val resolvedNombres = when {
                isExactPrincipalEmail -> SUPER_ADMIN_NOMBRES
                matchedInvite != null && matchedInvite.nombres.isNotBlank() -> matchedInvite.nombres
                else -> nombres
            }
            val resolvedApellidos = when {
                isExactPrincipalEmail -> SUPER_ADMIN_APELLIDOS
                matchedInvite != null && matchedInvite.apellidos.isNotBlank() -> matchedInvite.apellidos
                else -> apellidos
            }
            val pendingFirstAccess = matchedInvite != null && !isExactPrincipalEmail

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "email" to email,
                "nombres" to resolvedNombres,
                "apellidos" to resolvedApellidos,
                "role" to assignedRole,
                "status" to AccountStatus.ACTIVE.name,
                "activationStatus" to if (pendingFirstAccess) "PENDING_ACTIVATION" else "ACTIVATED",
                "mustResetAccessCode" to pendingFirstAccess,
                "lastLoginAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (matchedInvite != null) {
                payload["inviteId"] = matchedInvite.id
                payload["accessCodeHash"] = matchedInvite.codeHash
                payload["invitedByUid"] = matchedInvite.createdByUid
                if (matchedInvite.groupId.isNotBlank()) payload["groupId"] = matchedInvite.groupId
                if (matchedInvite.disciplineId.isNotBlank()) payload["disciplineId"] = matchedInvite.disciplineId
                if (matchedInvite.categoryId.isNotBlank()) payload["categoryId"] = matchedInvite.categoryId
            }

            val batch = db.batch()
            batch.set(userRef, payload)
            if (isExactPrincipalEmail) {
                batch.set(
                    db.collection("superAdmins").document(uid),
                    mapOf(
                        "email" to email,
                        "grantedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    db.collection("auditLogs").document(newId("log")),
                    mapOf(
                        "actorUid" to uid,
                        "actorEmail" to email,
                        "action" to "ACTIVATE_SUPER_ADMIN",
                        "entityType" to "superAdmins",
                        "entityId" to uid,
                        "newSummary" to "Administrador principal ($email) activado con rol SUPER_ADMIN",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            } else if (isBootstrappedAdmin) {
                batch.set(
                    db.collection("admins").document(uid),
                    mapOf(
                        "email" to email,
                        "grantedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    db.collection("auditLogs").document(newId("log")),
                    mapOf(
                        "actorUid" to uid,
                        "actorEmail" to email,
                        "action" to "ACTIVATE_LEGACY_BOOTSTRAPPED_ADMIN",
                        "entityType" to "admins",
                        "entityId" to uid,
                        "newSummary" to "Administrador legado ($email) activado con rol ADMIN bajo compatibilidad temporal",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            if (matchedInvite != null) {
                batch.update(
                    db.collection("invites").document(matchedInvite.id),
                    mapOf(
                        "status" to "CLAIMED",
                        "claimedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()

            val created = userRef.get().await()
                .toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserAccount(
                    id = uid,
                    userId = uid,
                    email = email,
                    nombres = resolvedNombres,
                    apellidos = resolvedApellidos,
                    role = assignedRole,
                    activationStatus = if (pendingFirstAccess) "PENDING_ACTIVATION" else "ACTIVATED",
                    mustResetAccessCode = pendingFirstAccess
                )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    fun observeUserAccount(uid: String): Flow<UserAccount?> = flow {
        val currentUid = requireUid()
        if (currentUid != uid) throw IllegalStateException("Sesión no coincide.")
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, "users/$uid")
                    }
                    throw error
                }
        )
    }

    fun observeAllUsers(): Flow<List<UserAccount>> = flow {
        requireUid()
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap -> snap.toObjects(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "users")
                    throw error
                }
        )
    }

    fun observeInvites(): Flow<List<MemberInvite>> = flow {
        requireUid()
        emitAll(
            db.collection("invites")
                .snapshots()
                .map { snap -> snap.toObjects(MemberInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "invites")
                    throw error
                }
        )
    }

    fun observeCreatedInvites(creatorUid: String): Flow<List<MemberInvite>> = flow {
        val currentUid = requireUid()
        if (currentUid != creatorUid) throw IllegalStateException("Sesión no coincide.")
        emitAll(
            db.collection("invites")
                .whereEqualTo("createdByUid", creatorUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(MemberInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "invites")
                    throw error
                }
        )
    }

    fun observeUserCreationQuota(creatorUid: String): Flow<UserCreationQuota?> = flow {
        val currentUid = requireUid()
        if (currentUid != creatorUid) throw IllegalStateException("Sesión no coincide.")
        emitAll(
            db.collection("userCreationQuotas").document(creatorUid)
                .snapshots()
                .map { it.toObject(UserCreationQuota::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.GET, "userCreationQuotas/$creatorUid")
                    throw error
                }
        )
    }

    fun observeAdminAccessCodes(isSuperAdmin: Boolean, callerEmail: String): Flow<List<AdminAccessCode>> = flow {
        requireUid()
        val col = db.collection("adminAccessCodes")
        val query = if (isSuperAdmin) col else col.whereEqualTo("email", callerEmail.trim().lowercase())
        emitAll(
            query
                .snapshots()
                .map { snap -> snap.toObjects(AdminAccessCode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "adminAccessCodes")
                    throw error
                }
        )
    }

    suspend fun saveAdminAccessCode(
        targetEmail: String,
        rawCode: String,
        requireOnLogin: Boolean
    ): Result<AdminAccessCodeConfigResult> {
        val normalizedEmail = targetEmail.trim().lowercase()
        val emailError = AuthSecurityHelpers.validateRequiredEmail(normalizedEmail)
        if (emailError != null) {
            return Result.failure(IllegalArgumentException(emailError))
        }
        val cleanCode = rawCode.trim()
        if (cleanCode.length < 8) {
            return Result.failure(IllegalArgumentException("El código de acceso debe tener al menos 8 caracteres."))
        }

        return try {
            val actorUid = requireUid()
            val callerEmail = auth.currentUser?.email?.trim()?.lowercase().orEmpty()
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            val callerIsBootstrappedAdmin =
                callerEmail == BOOTSTRAPPED_ADMIN_EMAIL && isCurrentCallerAdmin()

            if (!callerSuperAdmin && !(callerIsBootstrappedAdmin && (normalizedEmail == SUPER_ADMIN_EMAIL || normalizedEmail == callerEmail))) {
                return Result.failure(SecurityException("Solo el SUPER_ADMIN o el administrador inicial habilitado puede configurar códigos administrativos."))
            }

            val docId = AuthSecurityHelpers.adminAccessCodeDocId(normalizedEmail)
            val docRef = db.collection("adminAccessCodes").document(docId)
            val existingSnap = if (callerSuperAdmin) {
                docRef.get().await()
            } else if (normalizedEmail == callerEmail) {
                db.collection("adminAccessCodes")
                    .whereEqualTo("email", normalizedEmail)
                    .limit(1)
                    .get()
                    .await()
                    .documents
                    .firstOrNull { it.id == docId }
            } else {
                try {
                    docRef.get().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: FirebaseFirestoreException) {
                    if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) null else throw e
                }
            }
            val existing = existingSnap?.toObject(AdminAccessCode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            if (existing?.lockedBySuperAdmin == true && !callerSuperAdmin) {
                logAuditInternal(
                    actorUid,
                    "BLOCKED_ADMIN_ACCESS_CODE_OVERWRITE",
                    "adminAccessCodes",
                    docId,
                    existing.email,
                    "Intento bloqueado sobre código protegido del SUPER_ADMIN",
                    "DENIED"
                )
                return Result.failure(SecurityException("Este código ya fue bloqueado por el SUPER_ADMIN y solo puede ser actualizado por el Administrador principal."))
            }

            val codeHash = CryptoAccessGenerator.sha256Hex(cleanCode)
            val locked = callerSuperAdmin
            val batch = db.batch()
            if (existingSnap != null && existingSnap.exists()) {
                batch.update(
                    docRef,
                    mapOf(
                        "codeHash" to codeHash,
                        "requireOnLogin" to requireOnLogin,
                        "lockedBySuperAdmin" to locked,
                        "updatedByUid" to actorUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    docRef,
                    mapOf(
                        "email" to normalizedEmail,
                        "codeHash" to codeHash,
                        "requireOnLogin" to requireOnLogin,
                        "lockedBySuperAdmin" to locked,
                        "updatedByUid" to actorUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to actorUid,
                    "actorEmail" to callerEmail,
                    "action" to "CONFIGURE_ADMIN_ACCESS_CODE",
                    "entityType" to "adminAccessCodes",
                    "entityId" to docId,
                    "newSummary" to "Código administrativo configurado para $normalizedEmail (exigir al ingresar: $requireOnLogin)",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            Result.success(
                AdminAccessCodeConfigResult(
                    codeId = docId,
                    email = normalizedEmail,
                    accessCode = cleanCode,
                    requireOnLogin = requireOnLogin,
                    lockedBySuperAdmin = locked
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "adminAccessCodes")
            Result.failure(e)
        }
    }

    suspend fun fetchAdminAccessCodeForCurrentUser(email: String): AdminAccessCodeLookupResult {
        val normalized = email.trim().lowercase()
        if (normalized.isBlank()) return AdminAccessCodeLookupResult.NotConfigured
        return try {
            val querySnap = db.collection("adminAccessCodes")
                .whereEqualTo("email", normalized)
                .limit(1)
                .get()
                .await()
            val found = querySnap.toObjects(
                AdminAccessCode::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).firstOrNull()
            if (found != null) {
                AdminAccessCodeLookupResult.Found(found)
            } else {
                AdminAccessCodeLookupResult.NotConfigured
            }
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
        if (normalizedEmail == SUPER_ADMIN_EMAIL) {
            return Result.failure(IllegalArgumentException("La cuenta $SUPER_ADMIN_EMAIL activa directamente su rol SUPER_ADMIN al iniciar sesión con Google verificado."))
        }

        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Debes iniciar sesión para continuar."))
        val creatorUid = user.uid
        val callerEmail = user.email?.trim()?.lowercase().orEmpty()

        // Stage 1: Strict single-read caller role resolution (never swallows users/{uid} errors).
        val callerRole = try {
            resolveInviteCallerRoleStrict(user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: LocalAuthorizationException) {
            return Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.GET,
                "users/$creatorUid",
                repository = "AuthProfileRepository",
                function = "createMemberInvite"
            )
            return Result.failure(e)
        }

        if (role == UserRole.ADMIN && callerRole != UserRole.SUPER_ADMIN) {
            return Result.failure(
                LocalAuthorizationException(
                    "Solo el Administrador principal (SUPER_ADMIN) puede crear administradores adicionales.",
                    "ADMIN_REQUIRES_SUPER_ADMIN"
                )
            )
        }

        // Stage 2: Duplicate check (LIST invites) attributed explicitly to invites LIST.
        val duplicatePending = try {
            db.collection("invites")
                .whereEqualTo("createdByUid", creatorUid)
                .whereEqualTo("email", normalizedEmail)
                .get()
                .await()
                .toObjects(MemberInvite::class.java)
                .any { it.status == "PENDING" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.LIST,
                "invites",
                repository = "AuthProfileRepository",
                function = "createMemberInvite"
            )
            return Result.failure(e)
        }
        if (duplicatePending) {
            return Result.failure(IllegalStateException("Ya tienes una invitación pendiente para $normalizedEmail."))
        }

        val remoteParentEnabled = parentPortalEnabled ?: try {
            val settingsSnap = db.collection("appSettings").document("main").get().await()
            settingsSnap.exists() && settingsSnap.getBoolean("parentPortalEnabled") == true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val code = generateSequence(e as Throwable) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()?.code?.name ?: e::class.java.simpleName
            runCatching { android.util.Log.w("AppStatus", "createInvite parentPortalEnabled fallback=false code=$code") }
            false
        }
        val effectiveParentPortalEnabled = FeatureFlags.isParentPortalEffectivelyEnabled(remoteParentEnabled)

        val inviteId = newId("inv")
        val rawCode = CryptoAccessGenerator.generateSecureCode(22)
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + 7L * 24L * 3600L * 1000L))

        val userRef = db.collection("users").document(creatorUid)
        val quotaRef = db.collection("userCreationQuotas").document(creatorUid)
        val inviteRef = db.collection("invites").document(inviteId)
        val auditRef = db.collection("auditLogs").document(newId("log"))

        // Stage 3: Atomic transaction for invite (+ quota reservation for limited creators, required by rules).
        try {
            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val acct = userSnap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val userRole = if (acct != null) {
                    if (acct.parsedStatus != AccountStatus.ACTIVE) {
                        throw LocalAuthorizationException(
                            "Tu cuenta no está activa para crear usuarios.",
                            "PROFILE_INACTIVE"
                        )
                    }
                    if (acct.role.isNotBlank()) acct.parsedRole else callerRole
                } else {
                    callerRole
                }

                if (role == UserRole.ADMIN && userRole != UserRole.SUPER_ADMIN) {
                    throw LocalAuthorizationException(
                        "Solo el Administrador principal (SUPER_ADMIN) puede crear administradores adicionales.",
                        "ADMIN_REQUIRES_SUPER_ADMIN"
                    )
                }

                if (!UserCreationQuotaPolicy.canCreateRole(userRole, role, effectiveParentPortalEnabled)) {
                    val parentBlocked = (role == UserRole.PARENT || userRole == UserRole.PARENT) && !effectiveParentPortalEnabled
                    val msg = if (parentBlocked) {
                        "El portal de padres/apoderados está deshabilitado actualmente por administración."
                    } else {
                        "No tienes permisos para crear usuarios con el rol ${role.spanishLabel}."
                    }
                    throw LocalAuthorizationException(
                        msg,
                        if (parentBlocked) "PARENT_PORTAL_DISABLED" else "LOCAL_ROLE_POLICY"
                    )
                }

                if (UserCreationQuotaPolicy.isLimitedCreator(userRole)) {
                    val quotaSnap = tx.get(quotaRef)
                    val currentUsers = if (quotaSnap.exists()) {
                        (quotaSnap.getLong("currentUsers") ?: 0L).toInt()
                    } else {
                        0
                    }
                    val maxUsers = UserCreationQuotaPolicy.STANDARD_CREATOR_LIMIT
                    if (currentUsers >= maxUsers) {
                        throw IllegalStateException("Alcanzaste el límite global de $maxUsers/$maxUsers usuarios creados para tu cuenta.")
                    }
                    val nextCurrent = currentUsers + 1
                    val nextRemaining = (maxUsers - nextCurrent).coerceAtLeast(0)
                    val quotaPayload = mutableMapOf<String, Any>(
                        "creatorUid" to creatorUid,
                        "creatorRole" to userRole.name,
                        "maximumUsers" to maxUsers,
                        "currentUsers" to nextCurrent,
                        "remainingUsers" to nextRemaining,
                        "lastInviteId" to inviteId,
                        "lastOperation" to "RESERVE",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (quotaSnap.exists()) {
                        quotaPayload["createdAt"] = quotaSnap.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
                        tx.update(quotaRef, quotaPayload)
                    } else {
                        quotaPayload["createdAt"] = FieldValue.serverTimestamp()
                        tx.set(quotaRef, quotaPayload)
                    }
                }

                val payload = mutableMapOf<String, Any>(
                    "email" to normalizedEmail,
                    "nombres" to cleanNombres,
                    "apellidos" to cleanApellidos,
                    "role" to role.name,
                    "codeHash" to codeHash,
                    "status" to "PENDING",
                    "createdByUid" to creatorUid,
                    "expiresAt" to expiresAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (groupId.isNotBlank()) payload["groupId"] = groupId
                if (disciplineId.isNotBlank()) payload["disciplineId"] = disciplineId
                if (categoryId.isNotBlank()) payload["categoryId"] = categoryId

                tx.set(inviteRef, payload)
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: LocalAuthorizationException) {
            return Result.failure(e)
        } catch (e: IllegalStateException) {
            return Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.CREATE,
                "invites",
                repository = "AuthProfileRepository",
                function = "createMemberInvite"
            )
            return Result.failure(e)
        }

        // Stage 4: Decoupled audit log write so an auditLogs failure never misreports invites CREATE.
        try {
            auditRef.set(
                mapOf(
                    "actorUid" to creatorUid,
                    "actorEmail" to callerEmail,
                    "action" to "CREATE_INVITE",
                    "entityType" to "invites",
                    "entityId" to inviteId,
                    "newSummary" to "Invitación ${role.name} para $normalizedEmail",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.CREATE,
                "auditLogs",
                repository = "AuthProfileRepository",
                function = "createMemberInvite"
            )
            runCatching {
                android.util.Log.w("AppStatus", "createMemberInvite auditLogs write failed for inviteId=$inviteId")
            }
        }

        return Result.success(
            CreatedInviteResult(
                inviteId = inviteId,
                oneTimeAccessCode = rawCode,
                email = normalizedEmail,
                nombres = cleanNombres,
                apellidos = cleanApellidos,
                role = role
            )
        )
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
            return Result.failure(
                SecurityException("Debes iniciar sesión con un correo verificado para validar una invitación.")
            )
        }
        val sessionEmail = user.email?.trim()?.lowercase().orEmpty()
        if (sessionEmail != cleanEmail) {
            return Result.failure(
                SecurityException("El correo de la invitación debe coincidir con tu sesión verificada actual.")
            )
        }

        return try {
            val expectedHash = CryptoAccessGenerator.sha256Hex(cleanCode)
            val snap = db.collection("invites")
                .whereEqualTo("email", cleanEmail)
                .get()
                .await()
            val candidate = snap.toObjects(MemberInvite::class.java)
                .firstOrNull { it.codeHash == expectedHash }
                ?: return Result.failure(IllegalArgumentException("El código de invitación es inválido o no corresponde a este correo."))

            if (candidate.status != "PENDING") {
                return Result.failure(IllegalStateException("Este código de invitación ya ha sido utilizado."))
            }
            if (candidate.expiresAt != null && candidate.expiresAt.toDate().before(Date())) {
                return Result.failure(IllegalStateException("El código de invitación ha expirado. Solicita una nueva invitación a la administración."))
            }
            if (candidate.role != UserRole.TEACHER.name && candidate.role != UserRole.STUDENT.name && candidate.role != UserRole.PARENT.name) {
                return Result.failure(SecurityException("Esta invitación no permite autoregistro. Contacta a la administración."))
            }
            Result.success(candidate)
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

        // Pre-signup invite validation CANNOT query `invites` unauthenticated (Firestore rules deny
        // unauthenticated reads to protect invite metadata), and this client must never create an
        // account with an unvalidated invite or call user.delete() on transient failures.
        if (!CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES) {
            return Result.failure(
                UnsupportedOperationException(INVITE_SIGNUP_BACKEND_DISABLED_MESSAGE)
            )
        }
        return Result.failure(
            UnsupportedOperationException(INVITE_SIGNUP_ENDPOINT_MISSING_MESSAGE)
        )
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
            val email = user.email?.trim()?.lowercase().orEmpty()
            val expectedHash = CryptoAccessGenerator.sha256Hex(trimmedCode)
            val invitesSnap = db.collection("invites")
                .whereEqualTo("email", email)
                .get()
                .await()
            val invite = invitesSnap.toObjects(MemberInvite::class.java)
                .firstOrNull {
                    it.status == "PENDING" &&
                        it.role != UserRole.SUPER_ADMIN.name &&
                        it.codeHash == expectedHash &&
                        (it.expiresAt == null || it.expiresAt.toDate().after(Date()))
                } ?: return Result.failure(IllegalArgumentException("Código inválido, expirado o no corresponde a tu correo $email."))

            if (invite.role != UserRole.TEACHER.name && invite.role != UserRole.STUDENT.name && invite.role != UserRole.PARENT.name) {
                return Result.failure(SecurityException("Las invitaciones administrativas deben ser activadas por el Administrador principal o servicio backend autorizado."))
            }

            val userRef = db.collection("users").document(user.uid)
            val batch = db.batch()
            val updateMap = mutableMapOf<String, Any>(
                "role" to invite.role,
                "inviteId" to invite.id,
                "accessCodeHash" to invite.codeHash,
                "status" to AccountStatus.ACTIVE.name,
                "activationStatus" to "PENDING_ACTIVATION",
                "mustResetAccessCode" to true,
                "lastLoginAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (invite.groupId.isNotBlank()) updateMap["groupId"] = invite.groupId
            if (invite.disciplineId.isNotBlank()) updateMap["disciplineId"] = invite.disciplineId
            if (invite.categoryId.isNotBlank()) updateMap["categoryId"] = invite.categoryId

            batch.update(userRef, updateMap)
            batch.update(
                db.collection("invites").document(invite.id),
                mapOf(
                    "status" to "CLAIMED",
                    "claimedByUid" to user.uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            val updated = userRef.get().await()
                .toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: throw IllegalStateException("Perfil no encontrado después de activar.")
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "invites")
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
            val actorUid = requireUid()
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            val target = loadTargetAccount(targetUid)
                ?: return Result.failure(IllegalArgumentException("Usuario no encontrado."))
            val targetIsSuper = isProtectedSuperAdmin(targetUid, target)

            if (targetIsSuper) {
                if (!callerSuperAdmin || newRole != UserRole.SUPER_ADMIN) {
                    logAuditInternal(
                        actorUid,
                        "BLOCKED_SUPER_ADMIN_EDIT",
                        "users",
                        targetUid,
                        target.role,
                        "Intento bloqueado hacia ${newRole.name}",
                        "DENIED"
                    )
                    return Result.failure(SecurityException("El Administrador principal (SUPER_ADMIN) no puede perder sus privilegios ni ser modificado por otros administradores."))
                }
            } else {
                if (newRole == UserRole.SUPER_ADMIN) {
                    return Result.failure(SecurityException("No se puede asignar el rol SUPER_ADMIN a otra cuenta."))
                }
                if (!callerSuperAdmin && (target.parsedRole == UserRole.ADMIN || newRole == UserRole.ADMIN)) {
                    return Result.failure(SecurityException("Solo el SUPER_ADMIN puede crear o modificar cuentas ADMIN."))
                }
            }

            val batch = db.batch()
            val updates = mutableMapOf<String, Any>(
                "nombres" to cleanNombres.take(100),
                "apellidos" to apellidos.trim().take(100),
                "phone" to phone.trim().take(40),
                "role" to if (targetIsSuper) UserRole.SUPER_ADMIN.name else newRole.name,
                "groupId" to groupId.trim().take(128),
                "disciplineId" to disciplineId.trim().take(128),
                "categoryId" to categoryId.trim().take(128),
                "specialty" to specialty.trim().take(160),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.update(db.collection("users").document(targetUid), updates)

            if (callerSuperAdmin && !targetIsSuper) {
                val adminRef = db.collection("admins").document(targetUid)
                if (newRole == UserRole.ADMIN && target.parsedRole != UserRole.ADMIN) {
                    batch.set(
                        adminRef,
                        mapOf(
                            "email" to target.email,
                            "grantedByUid" to actorUid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else if (newRole != UserRole.ADMIN && target.parsedRole == UserRole.ADMIN) {
                    batch.delete(adminRef)
                }
            }

            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to actorUid,
                    "actorEmail" to normalizedCurrentEmail(),
                    "action" to "UPDATE_USER_ACCOUNT",
                    "entityType" to "users",
                    "entityId" to targetUid,
                    "previousSummary" to "${target.fullName} (${target.role})",
                    "newSummary" to "$cleanNombres ${apellidos.trim()} (${if (targetIsSuper) UserRole.SUPER_ADMIN.name else newRole.name})",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUid")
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
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            if (targetUid == adminUid && newStatus != AccountStatus.ACTIVE) {
                return Result.failure(IllegalArgumentException("No puedes suspender ni desactivar tu propia cuenta."))
            }

            val target = loadTargetAccount(targetUid)
                ?: return Result.failure(IllegalArgumentException("Usuario no encontrado."))
            if (isProtectedSuperAdmin(targetUid, target)) {
                logAuditInternal(
                    adminUid,
                    "BLOCKED_SUPER_ADMIN_STATUS_CHANGE",
                    "users",
                    targetUid,
                    target.status,
                    "Intento bloqueado -> ${newStatus.name}",
                    "DENIED"
                )
                return Result.failure(SecurityException("El Administrador principal (SUPER_ADMIN) está protegido y no puede ser suspendido ni desactivado."))
            }
            if (target.parsedRole == UserRole.ADMIN && !callerSuperAdmin) {
                return Result.failure(SecurityException("Solo el SUPER_ADMIN puede suspender o desactivar a otros administradores."))
            }

            val batch = db.batch()
            batch.update(
                db.collection("users").document(targetUid),
                mapOf(
                    "status" to newStatus.name,
                    "suspendedReason" to if (newStatus == AccountStatus.ACTIVE) "" else reason.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to normalizedCurrentEmail(),
                    "action" to "UPDATE_USER_STATUS",
                    "entityType" to "users",
                    "entityId" to targetUid,
                    "previousSummary" to "${target.email} (${target.status})",
                    "newSummary" to "Estado -> ${newStatus.name}${if (reason.isNotBlank()) " · Motivo: ${reason.trim()}" else ""}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUid")
            Result.failure(e)
        }
    }

    suspend fun resetUserAccess(targetUid: String): Result<ResetAccessResult> {
        return try {
            val adminUid = requireUid()
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            val target = loadTargetAccount(targetUid)
                ?: return Result.failure(IllegalArgumentException("Usuario no encontrado."))

            val targetIsSuper = isProtectedSuperAdmin(targetUid, target)
            if (targetIsSuper && !callerSuperAdmin) {
                logAuditInternal(
                    adminUid,
                    "BLOCKED_SUPER_ADMIN_RESET",
                    "users",
                    targetUid,
                    target.role,
                    "Intento no autorizado de restablecer acceso del SUPER_ADMIN",
                    "DENIED"
                )
                return Result.failure(SecurityException("Solo el propio SUPER_ADMIN puede restablecer su acceso."))
            }
            if (target.parsedRole == UserRole.ADMIN && !callerSuperAdmin && targetUid != adminUid) {
                return Result.failure(SecurityException("Solo el SUPER_ADMIN puede restablecer accesos de otros administradores."))
            }

            val tempCode = CryptoAccessGenerator.generateSecureCode(22)
            val codeHash = CryptoAccessGenerator.sha256Hex(tempCode)

            val batch = db.batch()
            batch.update(
                db.collection("users").document(targetUid),
                mapOf(
                    "accessCodeHash" to codeHash,
                    "mustResetAccessCode" to true,
                    "activationStatus" to "PENDING_ACTIVATION",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to normalizedCurrentEmail(),
                    "action" to "RESET_USER_ACCESS",
                    "entityType" to "users",
                    "entityId" to targetUid,
                    "newSummary" to "Restablecimiento seguro de acceso para ${target.email}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            Result.success(
                ResetAccessResult(
                    userId = targetUid,
                    email = target.email,
                    fullName = target.fullName,
                    temporaryAccessCode = tempCode
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUid")
            Result.failure(e)
        }
    }

    suspend fun completeFirstAccessSetup(newPersonalCode: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        val trimmed = newPersonalCode.trim()
        if (trimmed.length < 8) {
            return Result.failure(IllegalArgumentException("Tu clave personal de confirmación debe tener al menos 8 caracteres."))
        }
        return try {
            val hashed = CryptoAccessGenerator.sha256Hex(trimmed)
            val batch = db.batch()
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "accessCodeHash" to hashed,
                    "mustResetAccessCode" to false,
                    "activationStatus" to "ACTIVATED",
                    "lastLoginAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to normalizedCurrentEmail(),
                    "action" to "COMPLETE_FIRST_ACCESS_SETUP",
                    "entityType" to "users",
                    "entityId" to uid,
                    "newSummary" to "Usuario completó activación de primer acceso",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateOwnBasicProfile(nombres: String, apellidos: String, phone: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        if (nombres.trim().isBlank()) return Result.failure(IllegalArgumentException("El nombre es obligatorio."))
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "nombres" to nombres.trim().take(100),
                    "apellidos" to apellidos.trim().take(100),
                    "phone" to phone.trim().take(40),
                    "mustResetAccessCode" to false,
                    "activationStatus" to "ACTIVATED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun revokeInvite(inviteId: String): Result<Unit> {
        return try {
            val actorUid = requireUid()
            val callerEmail = auth.currentUser?.email?.trim()?.lowercase().orEmpty()
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            val callerIsAdmin = isCurrentCallerAdmin()

            val inviteRef = db.collection("invites").document(inviteId)
            val auditRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                val inviteSnap = tx.get(inviteRef)
                val invite = inviteSnap.toObject(MemberInvite::class.java)
                    ?: throw IllegalArgumentException("Invitación no encontrada.")
                if (!callerIsAdmin && invite.createdByUid != actorUid) {
                    throw SecurityException("No puedes revocar invitaciones creadas por otro usuario.")
                }
                if (invite.role == UserRole.ADMIN.name && !callerSuperAdmin) {
                    throw SecurityException("Solo el SUPER_ADMIN puede revocar invitaciones ADMIN.")
                }
                if (invite.status != "PENDING") {
                    throw IllegalStateException("Solo se pueden revocar invitaciones en estado pendiente.")
                }

                val ownerUid = invite.createdByUid.trim()
                val quotaRef = if (ownerUid.isNotBlank()) db.collection("userCreationQuotas").document(ownerUid) else null
                val quotaSnap = if (quotaRef != null) tx.get(quotaRef) else null

                tx.update(
                    inviteRef,
                    mapOf(
                        "status" to "REVOKED",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (quotaRef != null && quotaSnap != null && quotaSnap.exists()) {
                    val currentUsers = (quotaSnap.getLong("currentUsers") ?: 0L).toInt()
                    if (currentUsers > 0) {
                        val maxUsers = (quotaSnap.getLong("maximumUsers") ?: UserCreationQuotaPolicy.STANDARD_CREATOR_LIMIT.toLong()).toInt()
                        val nextCurrent = currentUsers - 1
                        val nextRemaining = (maxUsers - nextCurrent).coerceAtLeast(0)
                        tx.update(
                            quotaRef,
                            mapOf(
                                "currentUsers" to nextCurrent,
                                "remainingUsers" to nextRemaining,
                                "lastInviteId" to inviteId,
                                "lastOperation" to "RELEASE",
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                tx.set(
                    auditRef,
                    mapOf(
                        "actorUid" to actorUid,
                        "actorEmail" to callerEmail,
                        "action" to "REVOKE_INVITE",
                        "entityType" to "invites",
                        "entityId" to inviteId,
                        "newSummary" to "Invitación revocada",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "invites/$inviteId")
            Result.failure(e)
        }
    }

    suspend fun regenerateInviteCode(inviteId: String): Result<CreatedInviteResult> {
        return try {
            val actorUid = requireUid()
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            val callerIsAdmin = isCurrentCallerAdmin()
            val snap = db.collection("invites").document(inviteId).get().await()
            val invite = snap.toObject(MemberInvite::class.java)
                ?: return Result.failure(IllegalArgumentException("Invitación no encontrada."))
            if (!callerIsAdmin && invite.createdByUid != actorUid) {
                return Result.failure(SecurityException("No puedes regenerar invitaciones creadas por otro usuario."))
            }
            if (invite.role == UserRole.ADMIN.name && !callerSuperAdmin) {
                return Result.failure(SecurityException("Solo el SUPER_ADMIN puede restablecer invitaciones ADMIN."))
            }
            if (invite.status != "PENDING") {
                return Result.failure(IllegalStateException("Solo se puede regenerar el código de invitaciones pendientes."))
            }

            val rawCode = CryptoAccessGenerator.generateSecureCode(22)
            val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
            val expiresAt = Timestamp(Date(System.currentTimeMillis() + 7L * 24L * 3600L * 1000L))

            val batch = db.batch()
            batch.update(
                db.collection("invites").document(inviteId),
                mapOf(
                    "codeHash" to codeHash,
                    "expiresAt" to expiresAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to actorUid,
                    "actorEmail" to normalizedCurrentEmail(),
                    "action" to "REGENERATE_INVITE_CODE",
                    "entityType" to "invites",
                    "entityId" to inviteId,
                    "newSummary" to "Nuevo código temporal generado para ${invite.email}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            Result.success(
                CreatedInviteResult(
                    inviteId = inviteId,
                    oneTimeAccessCode = rawCode,
                    email = invite.email,
                    nombres = invite.nombres,
                    apellidos = invite.apellidos,
                    role = com.example.model.safeEnum(invite.role, UserRole.STUDENT)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "invites/$inviteId")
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
        val actorUid = auth.currentUser?.uid ?: return
        logAuditInternal(actorUid, action, entityType, entityId, "", summary, outcome)
    }

    private suspend fun logAuditInternal(
        actorUid: String,
        action: String,
        entityType: String,
        entityId: String,
        previousSummary: String,
        newSummary: String,
        outcome: String
    ) {
        try {
            db.collection("auditLogs").document(newId("log")).set(
                mapOf(
                    "actorUid" to actorUid,
                    "actorEmail" to normalizedCurrentEmail(),
                    "action" to action.take(120),
                    "entityType" to entityType.take(80),
                    "entityId" to entityId.take(128),
                    "previousSummary" to previousSummary.take(500),
                    "newSummary" to newSummary.take(500),
                    "outcome" to outcome.take(40),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-fatal audit best effort
        }
    }

    fun observeAuditLogs(): Flow<List<AuditLogEntry>> = flow {
        requireUid()
        emitAll(
            db.collection("auditLogs")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(250)
                .snapshots()
                .map { snap -> snap.toObjects(AuditLogEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "auditLogs")
                    throw error
                }
        )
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
