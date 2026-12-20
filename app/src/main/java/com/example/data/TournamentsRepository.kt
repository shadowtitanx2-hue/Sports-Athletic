package com.example.data

import android.content.Context
import com.example.model.MatchStatus
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TournamentStatus
import com.example.model.TournamentTeam
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.TournamentBracketEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Firestore repository for Phase 2 TOURNAMENTS (`tournaments`, `tournamentTeams`,
 * `tournamentMatches`). Always targets the named database and records results atomically via
 * `runTransaction()` with optimistic `resultVersion` checks.
 */
class TournamentsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeTournaments(role: UserRole): Flow<List<Tournament>> {
        val query = when {
            role.isAdminAccess -> db.collection("tournaments")
            role == UserRole.TEACHER || role == UserRole.STUDENT ->
                db.collection("tournaments").whereIn(
                    "status",
                    listOf(
                        TournamentStatus.OPEN.name,
                        TournamentStatus.IN_PROGRESS.name,
                        TournamentStatus.COMPLETED.name,
                        TournamentStatus.CANCELLED.name
                    )
                )
            role == UserRole.GUEST ->
                db.collection("tournaments").whereEqualTo("publicVisible", true)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<Tournament>(query).map { list ->
            list.filter { role.isAdminAccess || it.parsedStatus != TournamentStatus.DRAFT }
                .sortedWith(compareByDescending<Tournament> { it.startDate }.thenBy { it.name })
        }
    }

    fun observePublicTournaments(): Flow<List<Tournament>> = observeTournaments(UserRole.GUEST)

    fun observeTeams(tournamentId: String, role: UserRole): Flow<List<TournamentTeam>> {
        val cleanId = tournamentId.trim()
        if (cleanId.isBlank()) return flowOf(emptyList())
        val query = when {
            role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT ->
                db.collection("tournamentTeams").whereEqualTo("tournamentId", cleanId)
            role == UserRole.GUEST ->
                db.collection("tournamentTeams")
                    .whereEqualTo("tournamentId", cleanId)
                    .whereEqualTo("publicVisible", true)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<TournamentTeam>(query).map { list ->
            list.sortedWith(compareBy<TournamentTeam> { it.poolLabel }.thenBy { if (it.seed <= 0) Long.MAX_VALUE else it.seed }.thenBy { it.name })
        }
    }

    fun observeMatches(tournamentId: String, role: UserRole): Flow<List<TournamentMatch>> {
        val cleanId = tournamentId.trim()
        if (cleanId.isBlank()) return flowOf(emptyList())
        val query = when {
            role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT ->
                db.collection("tournamentMatches").whereEqualTo("tournamentId", cleanId)
            role == UserRole.GUEST ->
                db.collection("tournamentMatches")
                    .whereEqualTo("tournamentId", cleanId)
                    .whereEqualTo("publicVisible", true)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<TournamentMatch>(query).map { list ->
            list.sortedWith(compareBy<TournamentMatch> { it.roundNumber }.thenBy { it.matchNumber })
        }
    }

    fun observeAllMatchesForCalendar(role: UserRole): Flow<List<TournamentMatch>> {
        val query = when {
            role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT ->
                db.collection("tournamentMatches").limit(200)
            role == UserRole.GUEST ->
                db.collection("tournamentMatches").whereEqualTo("publicVisible", true).limit(100)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<TournamentMatch>(query).map { list ->
            list.sortedWith(compareBy<TournamentMatch> { it.matchDate }.thenBy { it.matchTime })
        }
    }

    suspend fun saveTournament(tournament: Tournament): Result<String> {
        val err = TournamentBracketEngine.validateTournament(tournament)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val isCreate = tournament.id.isBlank()
        val id = if (isCreate) FirestoreRepoHelpers.newId("trn") else tournament.id.trim()
        val status = tournament.parsedStatus.name
        val effectivePublic = if (status == TournamentStatus.DRAFT.name) false else tournament.publicVisible
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val payload = mutableMapOf<String, Any>(
                "name" to tournament.name.trim().take(140),
                "disciplineId" to tournament.disciplineId.trim().take(128),
                "disciplineName" to tournament.disciplineName.trim().take(120),
                "categoryId" to tournament.categoryId.trim().take(128),
                "categoryName" to tournament.categoryName.trim().take(120),
                "seasonLabel" to tournament.seasonLabel.trim().ifBlank { "2026" }.take(24),
                "format" to tournament.parsedFormat.name,
                "status" to status,
                "startDate" to tournament.startDate.trim().take(10),
                "endDate" to tournament.endDate.trim().take(10),
                "venue" to tournament.venue.trim().take(160),
                "description" to tournament.description.trim().take(800),
                "groupCount" to tournament.groupCount.coerceIn(1L, 8L),
                "pointsWin" to tournament.pointsWin.coerceIn(0L, 10L),
                "pointsDraw" to tournament.pointsDraw.coerceIn(0L, 10L),
                "pointsLoss" to tournament.pointsLoss.coerceIn(0L, 10L),
                "publicVisible" to effectivePublic,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            val ref = db.collection("tournaments").document(id)
            if (isCreate) {
                payload["createdByUid"] = actorUid
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(ref, payload)
            } else {
                batch.update(ref, payload)
            }
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, actorUid, "SAVE_TOURNAMENT", "tournaments", id,
                    "${tournament.name.trim()} [$status · ${tournament.parsedFormat.name}]"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, "tournaments/$id")
            Result.failure(e)
        }
    }

    suspend fun registerTeam(
        tournament: Tournament,
        team: TournamentTeam,
        existingTeams: List<TournamentTeam>
    ): Result<String> {
        val err = TournamentBracketEngine.validateTeamName(team.name, existingTeams)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val id = FirestoreRepoHelpers.newId("tt")
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val payload = mapOf(
                "tournamentId" to tournament.id,
                "name" to team.name.trim().take(120),
                "groupId" to team.groupId.trim().take(128),
                "groupName" to team.groupName.trim().take(120),
                "coachUid" to team.coachUid.trim().take(128),
                "coachName" to team.coachName.trim().take(140),
                "poolLabel" to team.poolLabel.trim().uppercase().take(8),
                "seed" to team.seed.coerceIn(0L, 128L),
                "publicVisible" to (tournament.publicVisible && tournament.parsedStatus != TournamentStatus.DRAFT),
                "createdAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            batch.set(db.collection("tournamentTeams").document(id), payload)
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, actorUid, "REGISTER_TOURNAMENT_TEAM", "tournamentTeams", id,
                    "Equipo ${team.name.trim()} en ${tournament.name}"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "tournamentTeams/$id")
            Result.failure(e)
        }
    }

    suspend fun deleteTeam(teamId: String): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.delete(db.collection("tournamentTeams").document(teamId))
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "DELETE_TOURNAMENT_TEAM", "tournamentTeams", teamId, "Equipo eliminado")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, "tournamentTeams/$teamId")
        Result.failure(e)
    }

    suspend fun saveGeneratedMatches(
        tournament: Tournament,
        matches: List<TournamentMatch>,
        existingMatchIdsToReplace: List<String> = emptyList()
    ): Result<Int> {
        if (matches.isEmpty()) return Result.failure(IllegalArgumentException("No hay suficientes equipos para generar cruces."))
        if (TournamentBracketEngine.hasDuplicatePairings(matches)) {
            return Result.failure(IllegalStateException("Se detectaron cruces duplicados o inválidos."))
        }
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val isPublic = tournament.publicVisible && tournament.parsedStatus != TournamentStatus.DRAFT
            val ops = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()
            existingMatchIdsToReplace.forEach { oldId ->
                ops += { b -> b.delete(db.collection("tournamentMatches").document(oldId)) }
            }
            matches.forEach { m ->
                val docId = m.id.ifBlank { FirestoreRepoHelpers.newId("tm") }
                val payload = mapOf(
                    "tournamentId" to tournament.id,
                    "tournamentName" to tournament.name.take(140),
                    "disciplineId" to tournament.disciplineId.take(128),
                    "stage" to m.stage,
                    "poolLabel" to m.poolLabel.take(8),
                    "roundNumber" to m.roundNumber,
                    "matchNumber" to m.matchNumber,
                    "nextMatchId" to m.nextMatchId.take(128),
                    "nextMatchSlot" to m.nextMatchSlot.take(8),
                    "homeTeamId" to m.homeTeamId.take(128),
                    "homeTeamName" to m.homeTeamName.take(120),
                    "homeGroupId" to m.homeGroupId.take(128),
                    "awayTeamId" to m.awayTeamId.take(128),
                    "awayTeamName" to m.awayTeamName.take(120),
                    "awayGroupId" to m.awayGroupId.take(128),
                    "matchDate" to m.matchDate.take(10),
                    "matchTime" to m.matchTime.take(16),
                    "venue" to m.venue.take(160),
                    "status" to m.parsedStatus.name,
                    "homeScore" to m.homeScore,
                    "awayScore" to m.awayScore,
                    "winnerTeamId" to m.winnerTeamId.take(128),
                    "notes" to m.notes.take(400),
                    "resultVersion" to 0L,
                    "publicVisible" to isPublic,
                    "recordedByUid" to "",
                    "recordedByName" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ops += { b -> b.set(db.collection("tournamentMatches").document(docId), payload) }
            }
            if (tournament.parsedStatus == TournamentStatus.OPEN) {
                ops += { b ->
                    b.update(
                        db.collection("tournaments").document(tournament.id),
                        mapOf("status" to TournamentStatus.IN_PROGRESS.name, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            ops += { b ->
                b.set(
                    db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                    FirestoreRepoHelpers.auditPayload(
                        auth, actorUid, "GENERATE_TOURNAMENT_FIXTURE", "tournaments", tournament.id,
                        "${matches.size} partidos generados (${tournament.parsedFormat.name})"
                    )
                )
            }
            ops.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { it(batch) }
                batch.commit().await()
            }
            Result.success(matches.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "tournamentMatches")
            Result.failure(e)
        }
    }

    /**
     * Atomically records a match result with `resultVersion` increment. When an admin records a
     * knockout result and `nextMatchId` exists, automatically advances the winner into the next
     * bracket slot inside the same transaction.
     */
    suspend fun recordMatchResultAtomic(
        match: TournamentMatch,
        homeScore: Long,
        awayScore: Long,
        notes: String,
        actorName: String,
        isAdmin: Boolean,
        expectedResultVersion: Long? = null,
        idempotencyKey: String = ""
    ): Result<String> {
        val allowDraw = match.stage != "KNOCKOUT"
        val err = TournamentBracketEngine.validateMatchResult(match, homeScore, awayScore, allowDraw)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val winnerId = TournamentBracketEngine.resolveWinnerId(match, homeScore, awayScore)
        val winnerName = when (winnerId) {
            match.homeTeamId -> match.homeTeamName
            match.awayTeamId -> match.awayTeamName
            else -> ""
        }
        val winnerGroupId = when (winnerId) {
            match.homeTeamId -> match.homeGroupId
            match.awayTeamId -> match.awayGroupId
            else -> ""
        }
        val cleanIdemKey = idempotencyKey.trim().take(64)
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val matchRef = db.collection("tournamentMatches").document(match.id)
            val nextRef = if (isAdmin && match.nextMatchId.isNotBlank() && winnerId.isNotBlank()) {
                db.collection("tournamentMatches").document(match.nextMatchId)
            } else null
            val logRef = db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log"))
            var advanced = false

            db.runTransaction { tx ->
                val snap = tx.get(matchRef)
                if (!snap.exists()) throw IllegalStateException("El partido ya no existe.")
                val storedTournamentId = snap.getString("tournamentId").orEmpty()
                val storedHomeTeamId = snap.getString("homeTeamId").orEmpty()
                val storedAwayTeamId = snap.getString("awayTeamId").orEmpty()
                if (storedTournamentId != match.tournamentId ||
                    storedHomeTeamId != match.homeTeamId ||
                    storedAwayTeamId != match.awayTeamId
                ) {
                    throw IllegalStateException("El partido o sus equipos no coinciden con la llave registrada.")
                }
                if (cleanIdemKey.isNotBlank() && snap.getString("lastResultIdempotencyKey") == cleanIdemKey) {
                    throw com.example.util.DuplicateOperationException(
                        "Este resultado ya fue registrado (operación duplicada)."
                    )
                }
                val currentStatus = snap.getString("status").orEmpty()
                if (currentStatus == MatchStatus.FINISHED.name && !isAdmin) {
                    throw IllegalStateException("Este partido ya tiene resultado registrado. Solo administración puede corregirlo.")
                }
                val currentVersion = snap.getLong("resultVersion") ?: 0L
                if (com.example.util.SyncAndConflictPolicy.hasVersionConflict(expectedResultVersion, currentVersion)) {
                    throw com.example.util.OptimisticConflictException(
                        "El resultado del partido fue actualizado por otro usuario (v$currentVersion). Recarga antes de corregir."
                    )
                }
                val oldHome = snap.getLong("homeScore") ?: 0L
                val oldAway = snap.getLong("awayScore") ?: 0L
                val nextSnap = nextRef?.let { tx.get(it) }

                val matchUpdates = mutableMapOf<String, Any>(
                    "homeScore" to homeScore,
                    "awayScore" to awayScore,
                    "winnerTeamId" to winnerId,
                    "status" to MatchStatus.FINISHED.name,
                    "notes" to notes.trim().take(400),
                    "resultVersion" to (currentVersion + 1L),
                    "recordedByUid" to actorUid,
                    "recordedByName" to actorName.trim().take(140),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanIdemKey.isNotBlank()) {
                    matchUpdates["lastResultIdempotencyKey"] = cleanIdemKey
                }
                tx.update(matchRef, matchUpdates)
                if (nextRef != null && nextSnap != null && nextSnap.exists()) {
                    val slotUpdate = if (match.nextMatchSlot.equals("AWAY", ignoreCase = true)) {
                        mapOf(
                            "awayTeamId" to winnerId,
                            "awayTeamName" to winnerName,
                            "awayGroupId" to winnerGroupId,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    } else {
                        mapOf(
                            "homeTeamId" to winnerId,
                            "homeTeamName" to winnerName,
                            "homeGroupId" to winnerGroupId,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    }
                    tx.update(nextRef, slotUpdate)
                    advanced = true
                }
                tx.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = actorUid,
                        action = "RECORD_MATCH_RESULT",
                        entityType = "tournamentMatches",
                        entityId = match.id,
                        previousSummary = "$oldHome-$oldAway ($currentStatus, v$currentVersion)",
                        newSummary = "${match.homeTeamName} $homeScore - $awayScore ${match.awayTeamName} (v${currentVersion + 1})"
                    )
                )
            }.await()

            val msg = when {
                advanced -> "Resultado guardado y ganador avanzado a la siguiente ronda."
                match.nextMatchId.isNotBlank() && winnerId.isNotBlank() && !isAdmin ->
                    "Resultado guardado. Administración confirmará el avance a la siguiente llave."
                else -> "Resultado registrado correctamente."
            }
            Result.success(msg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "tournamentMatches/${match.id}")
            Result.failure(e)
        }
    }
}
