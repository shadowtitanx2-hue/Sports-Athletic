package com.example.data

import android.content.Context
import com.example.model.AttendanceQrToken
import com.example.model.ClassSession
import com.example.model.UserRole
import com.example.network.ApiQrTokenResponse
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.util.QrAttendanceEngine
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

class QrAttendanceRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeTokens(role: UserRole, uid: String): Flow<List<AttendanceQrToken>> {
        if (!role.isAdminAccess && role != UserRole.TEACHER) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("qr_tokens", "attendance") {
            val items = FirestoreRepoHelpers.callApi { apiProvider().getQrTokens() }.items
                .map { BackendMappers.toAttendanceQrToken(it) }
                .onEach { tok ->
                    if (tok.nonce.isNotBlank() && tok.signature.isNotBlank()) {
                        signedTokenCache[tok.tokenId.uppercase()] = ApiQrTokenResponse(
                            tokenId = tok.tokenId,
                            sessionId = tok.sessionId,
                            groupId = tok.groupId,
                            nonce = tok.nonce,
                            signature = tok.signature,
                            expiresAt = ""
                        )
                    }
                }
            if (role == UserRole.TEACHER) {
                items.filter { it.coachUid.isBlank() || it.coachUid == uid }.take(30)
            } else {
                items.take(30)
            }
        }
    }

    suspend fun createQrToken(
        session: ClassSession,
        coachName: String,
        ttlMinutes: Long
    ): Result<AttendanceQrToken> {
        val safeTtl = ttlMinutes.coerceIn(1L, 180L)
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val resp = FirestoreRepoHelpers.callApi("qr_tokens") {
                apiProvider().issueQrToken(
                    mapOf(
                        "sessionId" to session.id,
                        "ttlMinutes" to safeTtl
                    )
                )
            }
            signedTokenCache[resp.tokenId.uppercase()] = resp
            val label = "${session.groupName} · ${session.sessionDate}"
            val expTs = BackendMappers.ts(mapOf("expiresAt" to resp.expiresAt), "expiresAt")
                ?: Timestamp(Date(System.currentTimeMillis() + safeTtl * 60_000L))
            Result.success(
                AttendanceQrToken(
                    id = resp.tokenId,
                    tokenId = resp.tokenId,
                    sessionId = resp.sessionId.ifBlank { session.id },
                    sessionDate = session.sessionDate.take(10),
                    sessionLabel = label,
                    groupId = resp.groupId.ifBlank { session.groupId },
                    groupName = session.groupName,
                    coachUid = session.coachUid.ifBlank { actorUid },
                    coachName = coachName,
                    ttlMinutes = safeTtl,
                    expiresAt = expTs,
                    revoked = false,
                    nonce = resp.nonce,
                    signature = resp.signature
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeQrToken(tokenId: String): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        val cleanId = tokenId.trim()
        FirestoreRepoHelpers.callApi("qr_tokens") {
            apiProvider().revokeQrToken(cleanId)
        }
        signedTokenCache.remove(cleanId.uppercase())
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun checkInWithQr(rawInput: String, @Suppress("UNUSED_PARAMETER") studentName: String): Result<String> {
        val parsed = QrAttendanceEngine.decodePayload(rawInput)
            ?: return Result.failure(IllegalArgumentException("Código QR inválido. Verifica el texto o escanea el código nuevamente."))
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val cached = signedTokenCache[parsed.tokenId.uppercase()]
            val resolvedSessionId = parsed.sessionId.ifBlank { cached?.sessionId.orEmpty() }
            val resolvedNonce = parsed.nonce.ifBlank { cached?.nonce.orEmpty() }
            val resolvedSignature = parsed.signature.ifBlank { cached?.signature.orEmpty() }
            val resolvedTokenId = cached?.tokenId ?: parsed.tokenId

            if (resolvedSessionId.isBlank() || resolvedNonce.isBlank() || resolvedSignature.isBlank()) {
                return Result.failure(
                    IllegalArgumentException(
                        "Escanea el código QR firmado del entrenador para registrar tu asistencia."
                    )
                )
            }

            FirestoreRepoHelpers.callApi("attendance") {
                apiProvider().checkInWithQr(
                    mapOf(
                        "tokenId" to resolvedTokenId,
                        "sessionId" to resolvedSessionId,
                        "nonce" to resolvedNonce,
                        "signature" to resolvedSignature
                    )
                )
            }
            Result.success("Asistencia registrada ($resolvedSessionId)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "No se pudo registrar tu asistencia QR.", e))
        }
    }

    companion object {
        private val signedTokenCache = ConcurrentHashMap<String, ApiQrTokenResponse>()
    }
}
