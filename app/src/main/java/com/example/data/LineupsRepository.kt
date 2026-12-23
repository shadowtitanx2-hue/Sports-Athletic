package com.example.data

import android.content.Context
import com.example.model.CallUpStatus
import com.example.model.TeamCallUp
import com.example.model.TeamLineup
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.network.RealtimeSyncBus
import com.example.util.LimaTime
import com.example.util.LineupEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class LineupsRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeCallUps(role: UserRole, @Suppress("unused") uid: String): Flow<List<TeamCallUp>> {
        if (!role.isAdminAccess && role != UserRole.TEACHER && role != UserRole.STUDENT) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "callups") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getTeamCallUps() }
                .items
                .map(BackendMappers::toTeamCallUp)
                .sortedByDescending { it.eventDate }
        }
    }

    fun observeLineups(role: UserRole, @Suppress("unused") uid: String): Flow<List<TeamLineup>> {
        if (!role.isAdminAccess && role != UserRole.TEACHER && role != UserRole.STUDENT) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "lineups") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getTeamLineups() }
                .items
                .map(BackendMappers::toTeamLineup)
                .sortedByDescending { it.updatedAt?.seconds ?: 0L }
        }
    }

    suspend fun saveCallUp(callUp: TeamCallUp, group: TrainingGroup?): Result<String> {
        val err = LineupEngine.validateCallUp(callUp, group)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val id = callUp.id.trim().ifBlank { FirestoreRepoHelpers.newId("cup") }
        val safeDate = callUp.eventDate.trim().let {
            if (it.length >= 10) it else LimaTime.todayDateStr()
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val body = mutableMapOf<String, Any?>(
                "id" to id,
                "groupId" to callUp.groupId.trim(),
                "title" to callUp.title.trim().take(160),
                "eventDate" to safeDate,
                "location" to callUp.venue.trim().take(160),
                "playerUids" to callUp.participantUids.distinct().take(50)
            )
            if (callUp.matchId.isNotBlank()) body["matchId"] = callUp.matchId.trim()
            FirestoreRepoHelpers.callApi("sports", "callups") {
                apiProvider().upsertTeamCallUp(body)
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateCallUpStatus(@Suppress("unused") callUpId: String, @Suppress("unused") status: CallUpStatus): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        RealtimeSyncBus.notifyChanged("callups")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun saveLineup(lineup: TeamLineup, group: TrainingGroup?): Result<String> {
        val err = LineupEngine.validateLineup(lineup, group)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val id = lineup.id.trim().ifBlank { FirestoreRepoHelpers.newId("lnp") }
        val starters = lineup.slots.filter { it.isStarter }.map { s ->
            mapOf(
                "studentUid" to s.studentUid.trim(),
                "studentName" to s.studentName.trim(),
                "position" to s.position.trim(),
                "jerseyNumber" to s.jerseyNumber.trim(),
                "note" to s.note.trim()
            )
        }
        val subs = lineup.slots.filterNot { it.isStarter }.map { s ->
            mapOf(
                "studentUid" to s.studentUid.trim(),
                "studentName" to s.studentName.trim(),
                "position" to s.position.trim(),
                "jerseyNumber" to s.jerseyNumber.trim(),
                "note" to s.note.trim()
            )
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val body = mutableMapOf<String, Any?>(
                "id" to id,
                "groupId" to lineup.groupId.trim(),
                "formation" to lineup.formationLabel.trim().ifBlank { "4-3-3" }.take(40),
                "starters" to starters,
                "substitutes" to subs,
                "notes" to lineup.notes.trim().take(500)
            )
            if (lineup.callUpId.isNotBlank()) body["callUpId"] = lineup.callUpId.trim()
            FirestoreRepoHelpers.callApi("sports", "lineups") {
                apiProvider().upsertTeamLineup(body)
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun publishLineup(@Suppress("unused") lineupId: String): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        RealtimeSyncBus.notifyChanged("lineups")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun deleteDraft(collection: String, docId: String): Result<Unit> {
        if (collection != "teamCallUps" && collection != "teamLineups") {
            return Result.failure(IllegalArgumentException("Colección no soportada."))
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            if (collection == "teamLineups") {
                FirestoreRepoHelpers.callApi("sports", "lineups") {
                    apiProvider().deleteTeamLineup(docId)
                }
            } else {
                RealtimeSyncBus.notifyChanged("callups")
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
