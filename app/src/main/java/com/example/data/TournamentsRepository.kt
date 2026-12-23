package com.example.data

import android.content.Context
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TournamentStatus
import com.example.model.TournamentTeam
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.util.LimaTime
import com.example.util.TournamentBracketEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class TournamentsRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeTournaments(role: UserRole): Flow<List<Tournament>> {
        if (role == UserRole.GUEST || auth.currentUser == null) {
            return FirestoreRepoHelpers.observeRest("public", "tournaments") {
                runCatching {
                    FirestoreRepoHelpers.callApi { apiProvider().getPublicTournaments() }
                        .items
                        .map(BackendMappers::toTournament)
                        .sortedWith(compareByDescending<Tournament> { it.startDate }.thenBy { it.name })
                }.getOrElse { err ->
                    if (err is CancellationException) throw err
                    emptyList()
                }
            }
        }
        return if (role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            FirestoreRepoHelpers.observeRest("sports", "tournaments") {
                FirestoreRepoHelpers.requireUid(auth)
                FirestoreRepoHelpers.callApi { apiProvider().getTournaments() }
                    .items
                    .map(BackendMappers::toTournament)
                    .sortedWith(compareByDescending<Tournament> { it.startDate }.thenBy { it.name })
            }
        } else {
            flowOf(emptyList())
        }
    }

    fun observePublicTournaments(): Flow<List<Tournament>> = observeTournaments(UserRole.GUEST)

    fun observeTeams(tournamentId: String, role: UserRole): Flow<List<TournamentTeam>> {
        val cleanId = tournamentId.trim()
        if (cleanId.isBlank() || role == UserRole.GUEST || auth.currentUser == null) return flowOf(emptyList())
        return if (role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            FirestoreRepoHelpers.observeRest("sports", "tournaments") {
                FirestoreRepoHelpers.requireUid(auth)
                FirestoreRepoHelpers.callApi { apiProvider().getTournamentTeams(cleanId) }
                    .items
                    .map(BackendMappers::toTournamentTeam)
                    .sortedWith(compareBy<TournamentTeam> { it.poolLabel }.thenBy { if (it.seed <= 0) Long.MAX_VALUE else it.seed }.thenBy { it.name })
            }
        } else {
            flowOf(emptyList())
        }
    }

    fun observeMatches(tournamentId: String, role: UserRole): Flow<List<TournamentMatch>> {
        val cleanId = tournamentId.trim()
        if (cleanId.isBlank() || role == UserRole.GUEST || auth.currentUser == null) return flowOf(emptyList())
        return if (role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            FirestoreRepoHelpers.observeRest("sports", "tournaments", "matches") {
                FirestoreRepoHelpers.requireUid(auth)
                FirestoreRepoHelpers.callApi { apiProvider().getTournamentMatches(cleanId) }
                    .items
                    .map(BackendMappers::toTournamentMatch)
                    .sortedWith(compareBy<TournamentMatch> { it.roundNumber }.thenBy { it.matchNumber })
            }
        } else {
            flowOf(emptyList())
        }
    }

    fun observeAllMatchesForCalendar(role: UserRole): Flow<List<TournamentMatch>> {
        if (role == UserRole.GUEST || auth.currentUser == null) return flowOf(emptyList())
        return if (role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            FirestoreRepoHelpers.observeRest("sports", "tournaments", "matches") {
                FirestoreRepoHelpers.requireUid(auth)
                FirestoreRepoHelpers.callApi { apiProvider().getTournamentMatches(null) }
                    .items
                    .map(BackendMappers::toTournamentMatch)
                    .sortedWith(compareBy<TournamentMatch> { it.matchDate }.thenBy { it.matchTime })
            }
        } else {
            flowOf(emptyList())
        }
    }

    suspend fun saveTournament(tournament: Tournament): Result<String> {
        val err = TournamentBracketEngine.validateTournament(tournament)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val id = tournament.id.trim().ifBlank { FirestoreRepoHelpers.newId("trn") }
        val effectivePublic = if (tournament.parsedStatus == TournamentStatus.DRAFT) false else tournament.publicVisible
        val apiStatus = when (tournament.parsedStatus) {
            TournamentStatus.DRAFT, TournamentStatus.OPEN -> "UPCOMING"
            TournamentStatus.IN_PROGRESS -> "ACTIVE"
            TournamentStatus.COMPLETED -> "FINISHED"
            TournamentStatus.CANCELLED -> "CANCELLED"
        }
        val safeStartDate = tournament.startDate.trim().take(10).let {
            if (Regex("""\d{4}-\d{2}-\d{2}""").matches(it)) it else LimaTime.todayDateStr()
        }
        val safeEndDate = tournament.endDate.trim().take(10).takeIf {
            Regex("""\d{4}-\d{2}-\d{2}""").matches(it)
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val body = mutableMapOf<String, Any?>(
                "id" to id,
                "name" to tournament.name.trim().take(160),
                "startDate" to safeStartDate,
                "endDate" to safeEndDate,
                "location" to tournament.venue.trim().take(160),
                "status" to apiStatus,
                "publicVisible" to effectivePublic
            )
            if (tournament.disciplineId.isNotBlank()) body["disciplineId"] = tournament.disciplineId.trim()
            if (tournament.categoryId.isNotBlank()) body["categoryId"] = tournament.categoryId.trim()
            FirestoreRepoHelpers.callApi("sports", "tournaments", "public") {
                apiProvider().upsertTournament(body)
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val body = mutableMapOf<String, Any?>(
                "name" to team.name.trim().take(120),
                "coachName" to team.coachName.trim().take(120)
            )
            if (team.groupId.isNotBlank()) body["groupId"] = team.groupId.trim()
            val resp = FirestoreRepoHelpers.callApi("sports", "tournaments") {
                apiProvider().createTournamentTeam(tournament.id, body)
            }
            Result.success(BackendMappers.str(resp.item, "id").ifBlank { FirestoreRepoHelpers.newId("tt") })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteTeam(teamId: String): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        FirestoreRepoHelpers.callApi("sports", "tournaments") {
            apiProvider().deleteTournamentTeam(teamId)
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun saveGeneratedMatches(
        tournament: Tournament,
        matches: List<TournamentMatch>,
        @Suppress("unused") existingMatchIdsToReplace: List<String> = emptyList()
    ): Result<Int> {
        if (matches.isEmpty()) return Result.failure(IllegalArgumentException("No hay suficientes equipos para generar cruces."))
        if (TournamentBracketEngine.hasDuplicatePairings(matches)) {
            return Result.failure(IllegalStateException("Se detectaron cruces duplicados o inválidos."))
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            var totalCreated = 0
            matches.chunked(200).forEach { chunk ->
                val payload = chunk.map { m ->
                    val safeDate = m.matchDate.trim().take(10).let {
                        if (it.length >= 10) it else LimaTime.todayDateStr()
                    }
                    mapOf(
                        "tournamentId" to tournament.id,
                        "homeTeamId" to m.homeTeamId.ifBlank { "tbd_home" },
                        "awayTeamId" to m.awayTeamId.ifBlank { "tbd_away" },
                        "matchDate" to safeDate,
                        "venue" to m.venue.trim().take(160)
                    )
                }
                val resp = FirestoreRepoHelpers.callApi("sports", "tournaments", "matches") {
                    apiProvider().createTournamentMatchesBatch(mapOf("matches" to payload))
                }
                totalCreated += BackendMappers.lng(resp, "created", default = payload.size.toLong()).toInt()
            }
            Result.success(totalCreated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordMatchResultAtomic(
        match: TournamentMatch,
        homeScore: Long,
        awayScore: Long,
        @Suppress("unused") notes: String,
        @Suppress("unused") actorName: String,
        @Suppress("unused") isAdmin: Boolean,
        expectedResultVersion: Long? = null,
        @Suppress("unused") idempotencyKey: String = ""
    ): Result<String> {
        val allowDraw = match.stage != "KNOCKOUT"
        val err = TournamentBracketEngine.validateMatchResult(match, homeScore, awayScore, allowDraw)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val expectedVer = (expectedResultVersion ?: match.resultVersion).coerceAtLeast(1L).toInt()
            FirestoreRepoHelpers.callApi("sports", "tournaments", "matches") {
                apiProvider().updateMatchScore(
                    match.id,
                    mapOf(
                        "homeScore" to homeScore.toInt().coerceIn(0, 99),
                        "awayScore" to awayScore.toInt().coerceIn(0, 99),
                        "status" to "FINISHED",
                        "expectedVersion" to expectedVer
                    )
                )
            }
            Result.success("Resultado registrado correctamente.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
