package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AccountStatus
import com.example.model.AdminAccessCode
import com.example.model.AuditLogEntry
import com.example.model.MemberInvite
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.CryptoAccessGenerator
import com.example.security.OperationType
import com.example.security.handleFirestoreError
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
        auth.currentUser?.uid ?: throw IllegalStateException("Debes iniciar sesión con Google.")

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private suspend fun isCurrentCallerSuperAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        val email = user.email?.trim()?.lowercase().orEmpty()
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

    private suspend fun loadTargetAccount(targetUid: String): UserAccount? {
        val snap = db.collection("users").document(targetUid).get().await()
        return snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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
        val isPrincipalSuperAdmin =
            email == SUPER_ADMIN_EMAIL || hasSuperAdminClaim

        if (!firebaseUser.isEmailVerified && !isPrincipalSuperAdmin) {
            return Result.failure(IllegalStateException("Debes verificar tu correo electrónico antes de continuar."))
        }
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
                        val superRef = db.collection("superAdmins").document(uid)
                        val hadSuperGrant = superRef.get().await().exists()
                        if (!hadSuperGrant) {
                            superRef.set(
                                mapOf(
                                    "email" to SUPER_ADMIN_EMAIL,
                                    "grantedByUid" to uid,
                                    "createdAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                        }
                        userRef.update(
                            mapOf(
                                "nombres" to SUPER_ADMIN_NOMBRES,
                                "apellidos" to SUPER_ADMIN_APELLIDOS,
                                "role" to UserRole.SUPER_ADMIN.name,
                                "status" to AccountStatus.ACTIVE.name,
                                "activationStatus" to "ACTIVATED",
                                "mustResetAccessCode" to false,
                                "lastLoginAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                        return Result.success(
                            existing.copy(
                                nombres = SUPER_ADMIN_NOMBRES,
                                apellidos = SUPER_ADMIN_APELLIDOS,
                                role = UserRole.SUPER_ADMIN.name,
                                status = AccountStatus.ACTIVE.name,
                                activationStatus = "ACTIVATED",
                                mustResetAccessCode = false
                            )
                        )
                    }
                    if (isBootstrappedAdmin && existing.parsedRole != UserRole.ADMIN && existing.parsedRole != UserRole.SUPER_ADMIN) {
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
                        userRef.update(
                            mapOf(
                                "role" to UserRole.ADMIN.name,
                                "status" to AccountStatus.ACTIVE.name,
                                "activationStatus" to "ACTIVATED",
                                "lastLoginAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                        return Result.success(
                            existing.copy(
                                role = UserRole.ADMIN.name,
                                status = AccountStatus.ACTIVE.name,
                                activationStatus = "ACTIVATED"
                            )
                        )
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
            if (!isPrincipalSuperAdmin && !isBootstrappedAdmin && email.isNotBlank() && cleanCode.length >= 20) {
                val expectedHash = CryptoAccessGenerator.sha256Hex(cleanCode)
                val inviteSnap = db.collection("invites")
                    .whereEqualTo("email", email)
                    .get()
                    .await()
                matchedInvite = inviteSnap.toObjects(MemberInvite::class.java)
                    .firstOrNull {
                        it.status == "PENDING" &&
                            (it.role == UserRole.TEACHER.name || it.role == UserRole.STUDENT.name) &&
                            it.codeHash == expectedHash &&
                            (it.expiresAt == null || it.expiresAt.toDate().after(Date()))
                    }
            }

            val assignedRole = when {
                isPrincipalSuperAdmin -> UserRole.SUPER_ADMIN.name
                isBootstrappedAdmin -> UserRole.ADMIN.name
                matchedInvite != null -> matchedInvite.role
                else -> UserRole.GUEST.name
            }

            val resolvedNombres = when {
                isPrincipalSuperAdmin -> SUPER_ADMIN_NOMBRES
                matchedInvite != null && matchedInvite.nombres.isNotBlank() -> matchedInvite.nombres
                else -> nombres
            }
            val resolvedApellidos = when {
                isPrincipalSuperAdmin -> SUPER_ADMIN_APELLIDOS
                matchedInvite != null && matchedInvite.apellidos.isNotBlank() -> matchedInvite.apellidos
                else -> apellidos
            }
            val pendingFirstAccess = matchedInvite != null && !isPrincipalSuperAdmin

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
            if (isPrincipalSuperAdmin) {
                batch.set(
                    db.collection("superAdmins").document(uid),
                    mapOf(
                        "email" to SUPER_ADMIN_EMAIL,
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
                callerEmail == BOOTSTRAPPED_ADMIN_EMAIL

            if (!callerSuperAdmin && !(callerIsBootstrappedAdmin && (normalizedEmail == SUPER_ADMIN_EMAIL || normalizedEmail == callerEmail))) {
                return Result.failure(SecurityException("Solo el SUPER_ADMIN o el administrador inicial habilitado puede configurar códigos administrativos."))
            }

            val docId = AuthSecurityHelpers.adminAccessCodeDocId(normalizedEmail)
            val docRef = db.collection("adminAccessCodes").document(docId)
            val existingSnap = try {
                docRef.get().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && !callerSuperAdmin && normalizedEmail != callerEmail) {
                    null
                } else {
                    throw e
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

    suspend fun fetchAdminAccessCodeForCurrentUser(email: String): AdminAccessCode? {
        val normalized = email.trim().lowercase()
        if (normalized.isBlank()) return null
        val docId = AuthSecurityHelpers.adminAccessCodeDocId(normalized)
        try {
            val snap = db.collection("adminAccessCodes").document(docId).get().await()
            if (snap.exists()) {
                return snap.toObject(AdminAccessCode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall through to filtered query scoped by verified token email
        }
        return try {
            val querySnap = db.collection("adminAccessCodes")
                .whereEqualTo("email", normalized)
                .limit(1)
                .get()
                .await()
            querySnap.toObjects(AdminAccessCode::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun createMemberInvite(
        email: String,
        nombres: String,
        apellidos: String,
        role: UserRole,
        groupId: String = "",
        disciplineId: String = "",
        categoryId: String = ""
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
            return Result.failure(IllegalArgumentException("El rol SUPER_ADMIN es exclusivo del Administrador principal. Selecciona ADMIN, PROFESOR o ALUMNO."))
        }
        if (normalizedEmail == SUPER_ADMIN_EMAIL) {
            return Result.failure(IllegalArgumentException("La cuenta $SUPER_ADMIN_EMAIL activa directamente su rol SUPER_ADMIN al iniciar sesión con Google verificado."))
        }

        return try {
            val adminUid = requireUid()
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            if (role == UserRole.ADMIN && !callerSuperAdmin) {
                return Result.failure(SecurityException("Solo el Administrador principal (SUPER_ADMIN) puede crear administradores adicionales."))
            }

            val inviteId = newId("inv")
            val rawCode = CryptoAccessGenerator.generateSecureCode(22)
            val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
            val expiresAt = Timestamp(Date(System.currentTimeMillis() + 7L * 24L * 3600L * 1000L))

            val payload = mutableMapOf<String, Any>(
                "email" to normalizedEmail,
                "nombres" to cleanNombres,
                "apellidos" to cleanApellidos,
                "role" to role.name,
                "codeHash" to codeHash,
                "status" to "PENDING",
                "createdByUid" to adminUid,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (groupId.isNotBlank()) payload["groupId"] = groupId
            if (disciplineId.isNotBlank()) payload["disciplineId"] = disciplineId
            if (categoryId.isNotBlank()) payload["categoryId"] = categoryId

            val batch = db.batch()
            batch.set(db.collection("invites").document(inviteId), payload)
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
                    "action" to "CREATE_INVITE",
                    "entityType" to "invites",
                    "entityId" to inviteId,
                    "newSummary" to "Invitación ${role.name} para $normalizedEmail",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            Result.success(
                CreatedInviteResult(
                    inviteId = inviteId,
                    oneTimeAccessCode = rawCode,
                    email = normalizedEmail,
                    nombres = cleanNombres,
                    apellidos = cleanApellidos,
                    role = role
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "invites")
            Result.failure(e)
        }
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

            if (invite.role != UserRole.TEACHER.name && invite.role != UserRole.STUDENT.name) {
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
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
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
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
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
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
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
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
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
            val adminUid = requireUid()
            val batch = db.batch()
            batch.update(
                db.collection("invites").document(inviteId),
                mapOf(
                    "status" to "REVOKED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
                    "action" to "REVOKE_INVITE",
                    "entityType" to "invites",
                    "entityId" to inviteId,
                    "newSummary" to "Invitación revocada",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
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
            val adminUid = requireUid()
            val snap = db.collection("invites").document(inviteId).get().await()
            val invite = snap.toObject(MemberInvite::class.java)
                ?: return Result.failure(IllegalArgumentException("Invitación no encontrada."))
            val callerSuperAdmin = isCurrentCallerSuperAdmin()
            if (invite.role == UserRole.ADMIN.name && !callerSuperAdmin) {
                return Result.failure(SecurityException("Solo el SUPER_ADMIN puede restablecer invitaciones ADMIN."))
            }

            val rawCode = CryptoAccessGenerator.generateSecureCode(22)
            val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
            val expiresAt = Timestamp(Date(System.currentTimeMillis() + 7L * 24L * 3600L * 1000L))

            val batch = db.batch()
            batch.update(
                db.collection("invites").document(inviteId),
                mapOf(
                    "codeHash" to codeHash,
                    "status" to "PENDING",
                    "expiresAt" to expiresAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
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
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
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
    }
}
