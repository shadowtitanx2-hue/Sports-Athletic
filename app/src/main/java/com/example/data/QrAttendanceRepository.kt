package com.example.data

import android.content.Context
import com.example.model.AttendanceQrToken
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.QrAttendanceEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date

/**
 * Phase 12: Temporary QR attendance repository.
 * Without Blaze Cloud Functions, expiration & group membership are enforced via Firestore Rules
 * comparing `request.time <= token.expiresAt` and checking `groups/{groupId}.studentUids`.
 * Duplicate/concurrent check-ins are blocked via deterministic `att_{sessionId}_{studentUid}` IDs.
 */
class QrAttendanceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeTokens(role: UserRole, uid: String): Flow<List<AttendanceQrToken>> {
        val query = when {
            role.isAdminAccess -> db.collection("attendanceQrTokens")
            role == UserRole.TEACHER -> db.collection("attendanceQrTokens").whereEqualTo("coachUid", uid)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<AttendanceQrToken>(query)
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(30) }
    }

    suspend fun createQrToken(
        session: ClassSession,
        coachName: String,
        ttlMinutes: Long
    ): Result<AttendanceQrToken> {
        val safeTtl = ttlMinutes.coerceIn(1L, 15L)
        val tokenId = QrAttendanceEngine.generateTokenId(10)
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val nowMs = System.currentTimeMillis()
            val expiresAt = Timestamp(Date(nowMs + safeTtl * 60_000L))
            val label = "${session.groupName} · ${session.sessionDate}"
            val payload = mapOf(
                "tokenId" to tokenId,
                "sessionId" to session.id,
                "sessionDate" to session.sessionDate.take(10),
                "sessionLabel" to label.take(140),
                "groupId" to session.groupId,
                "groupName" to session.groupName.take(120),
                "coachUid" to session.coachUid.ifBlank { actorUid },
                "coachName" to coachName.trim().take(120),
                "ttlMinutes" to safeTtl,
                "expiresAt" to expiresAt,
                "revoked" to false,
                "revokedByUid" to "",
                "lateAfterSeconds" to 0L,
                "createdAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            batch.set(db.collection("attendanceQrTokens").document(tokenId), payload)
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, actorUid, "CREATE_QR_TOKEN", "attendanceQrTokens", tokenId,
                    "QR temporal (${safeTtl} min) para $label"
                )
            )
            batch.commit().await()
            Result.success(
                AttendanceQrToken(
                    id = tokenId,
                    tokenId = tokenId,
                    sessionId = session.id,
                    sessionDate = session.sessionDate.take(10),
                    sessionLabel = label,
                    groupId = session.groupId,
                    groupName = session.groupName,
                    coachUid = session.coachUid.ifBlank { actorUid },
                    coachName = coachName,
                    ttlMinutes = safeTtl,
                    expiresAt = expiresAt,
                    revoked = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "attendanceQrTokens/$tokenId")
            Result.failure(e)
        }
    }

    suspend fun revokeQrToken(tokenId: String): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("attendanceQrTokens").document(tokenId.trim()),
            mapOf("revoked" to true, "revokedByUid" to actorUid)
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "REVOKE_QR_TOKEN", "attendanceQrTokens", tokenId, "Token QR revocado")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "attendanceQrTokens/$tokenId")
        Result.failure(e)
    }

    suspend fun checkInWithQr(rawInput: String, studentName: String): Result<String> {
        val parsed = QrAttendanceEngine.decodePayload(rawInput)
            ?: return Result.failure(IllegalArgumentException("Código QR inválido. Verifica el texto o código corto."))
        return try {
            val studentUid = FirestoreRepoHelpers.requireUid(auth)
            val snap = db.collection("attendanceQrTokens").document(parsed.tokenId).get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("El código QR no existe o no tienes acceso."))
            }
            val token = snap.toObject(AttendanceQrToken::class.java)
                ?: return Result.failure(IllegalStateException("No se pudo leer el código QR."))
            if (parsed.sessionId.isNotBlank() && parsed.sessionId != token.sessionId) {
                return Result.failure(IllegalArgumentException("El código QR no coincide con la sesión indicada."))
            }
            if (token.revoked) {
                return Result.failure(IllegalStateException("Este código QR fue revocado por el profesor."))
            }
            if (QrAttendanceEngine.isTokenExpired(token, System.currentTimeMillis())) {
                return Result.failure(IllegalStateException("Este código QR ha expirado."))
            }

            val attId = QrAttendanceEngine.deterministicAttendanceId(token.sessionId, studentUid)
            val status = AttendanceStatus.PRESENT.name
            val batch = db.batch()
            batch.set(
                db.collection("attendance").document(attId),
                mapOf(
                    "sessionId" to token.sessionId,
                    "sessionDate" to token.sessionDate,
                    "groupId" to token.groupId,
                    "studentUid" to studentUid,
                    "studentName" to studentName.trim().ifBlank { "Deportista" }.take(120),
                    "coachUid" to token.coachUid,
                    "status" to status,
                    "sportObservation" to "",
                    "recordedByUid" to studentUid,
                    "correctionReason" to "",
                    "checkInSource" to "QR",
                    "qrTokenId" to token.tokenId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, studentUid, "QR_CHECK_IN", "attendance", attId,
                    "Check-in QR en ${token.sessionLabel}"
                )
            )
            batch.commit().await()
            Result.success(token.sessionLabel.ifBlank { token.sessionDate })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "attendance/${parsed.tokenId}")
            val msg = e.localizedMessage.orEmpty()
            val friendly = if (msg.contains("PERMISSION_DENIED", ignoreCase = true)) {
                "No se pudo registrar tu asistencia: es posible que ya la hayas marcado, el QR haya expirado o no pertenezcas a este grupo."
            } else {
                msg.ifBlank { "No se pudo registrar tu asistencia QR." }
            }
            Result.failure(IllegalStateException(friendly, e))
        }
    }
}
