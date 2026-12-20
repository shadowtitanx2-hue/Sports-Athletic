package com.example.data

import android.content.Context
import com.example.model.CallUpStatus
import com.example.model.LineupStatus
import com.example.model.TeamCallUp
import com.example.model.TeamLineup
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.LineupEngine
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
 * Firestore repository for Phase 3 TEAM MANAGEMENT (`teamCallUps`, `teamLineups`).
 * Uses strict role-scoped queries with zero fallback to broader collections.
 */
class LineupsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeCallUps(role: UserRole, uid: String): Flow<List<TeamCallUp>> {
        val query = when {
            role.isAdminAccess -> db.collection("teamCallUps")
            role == UserRole.TEACHER -> db.collection("teamCallUps").whereEqualTo("coachUid", uid)
            role == UserRole.STUDENT -> db.collection("teamCallUps")
                .whereIn("status", listOf(CallUpStatus.PUBLISHED.name, CallUpStatus.CONFIRMED.name, CallUpStatus.COMPLETED.name))
                .whereArrayContains("participantUids", uid)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<TeamCallUp>(query).map { list ->
            list.sortedByDescending { it.eventDate }
        }
    }

    fun observeLineups(role: UserRole, uid: String): Flow<List<TeamLineup>> {
        val query = when {
            role.isAdminAccess -> db.collection("teamLineups")
            role == UserRole.TEACHER -> db.collection("teamLineups").whereEqualTo("coachUid", uid)
            role == UserRole.STUDENT -> db.collection("teamLineups")
                .whereEqualTo("status", LineupStatus.PUBLISHED.name)
                .whereArrayContains("participantUids", uid)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<TeamLineup>(query).map { list ->
            list.sortedByDescending { it.updatedAt?.seconds ?: 0L }
        }
    }

    suspend fun saveCallUp(callUp: TeamCallUp, group: TrainingGroup?): Result<String> {
        val err = LineupEngine.validateCallUp(callUp, group)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val isCreate = callUp.id.isBlank()
        val id = if (isCreate) FirestoreRepoHelpers.newId("cup") else callUp.id.trim()
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val coachUid = callUp.coachUid.ifBlank { group?.coachUid.orEmpty().ifBlank { actorUid } }
            val payload = mutableMapOf<String, Any>(
                "title" to callUp.title.trim().take(140),
                "groupId" to callUp.groupId.trim().take(128),
                "groupName" to callUp.groupName.trim().take(120),
                "disciplineId" to callUp.disciplineId.trim().take(128),
                "coachUid" to coachUid,
                "coachName" to callUp.coachName.trim().take(140),
                "tournamentId" to callUp.tournamentId.trim().take(128),
                "matchId" to callUp.matchId.trim().take(128),
                "eventDate" to callUp.eventDate.trim().take(10),
                "eventTime" to callUp.eventTime.trim().take(16),
                "venue" to callUp.venue.trim().take(160),
                "notes" to callUp.notes.trim().take(600),
                "participantUids" to callUp.participantUids.distinct().take(40),
                "participantNames" to callUp.participantNames.take(40),
                "status" to callUp.parsedStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            val ref = db.collection("teamCallUps").document(id)
            if (isCreate) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(ref, payload)
            } else {
                batch.update(ref, payload)
            }
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, actorUid, "SAVE_CALL_UP", "teamCallUps", id,
                    "${callUp.title.trim()} (${callUp.participantUids.size} convocados)"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, "teamCallUps/$id")
            Result.failure(e)
        }
    }

    suspend fun updateCallUpStatus(callUpId: String, status: CallUpStatus): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("teamCallUps").document(callUpId),
            mapOf("status" to status.name, "updatedAt" to FieldValue.serverTimestamp())
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "UPDATE_CALL_UP_STATUS", "teamCallUps", callUpId, "Estado: ${status.name}")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "teamCallUps/$callUpId")
        Result.failure(e)
    }

    suspend fun saveLineup(lineup: TeamLineup, group: TrainingGroup?): Result<String> {
        val err = LineupEngine.validateLineup(lineup, group)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val isCreate = lineup.id.isBlank()
        val id = if (isCreate) FirestoreRepoHelpers.newId("lnp") else lineup.id.trim()
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val coachUid = lineup.coachUid.ifBlank { group?.coachUid.orEmpty().ifBlank { actorUid } }
            val slotMaps = lineup.slots.take(40).map { s ->
                mapOf(
                    "studentUid" to s.studentUid.trim().take(128),
                    "studentName" to s.studentName.trim().take(140),
                    "position" to s.position.trim().take(60),
                    "jerseyNumber" to s.jerseyNumber.trim().take(8),
                    "isStarter" to s.isStarter,
                    "note" to s.note.trim().take(160)
                )
            }
            val uids = lineup.slots.map { it.studentUid.trim() }.distinct().take(40)
            val payload = mutableMapOf<String, Any>(
                "title" to lineup.title.trim().take(140),
                "groupId" to lineup.groupId.trim().take(128),
                "groupName" to lineup.groupName.trim().take(120),
                "disciplineId" to lineup.disciplineId.trim().take(128),
                "coachUid" to coachUid,
                "coachName" to lineup.coachName.trim().take(140),
                "callUpId" to lineup.callUpId.trim().take(128),
                "matchId" to lineup.matchId.trim().take(128),
                "formationLabel" to lineup.formationLabel.trim().take(40),
                "maxStarters" to lineup.maxStarters.coerceIn(1L, 15L),
                "participantUids" to uids,
                "slots" to slotMaps,
                "notes" to lineup.notes.trim().take(600),
                "status" to lineup.parsedStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            val ref = db.collection("teamLineups").document(id)
            if (isCreate) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(ref, payload)
            } else {
                batch.update(ref, payload)
            }
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, actorUid, "SAVE_LINEUP", "teamLineups", id,
                    "${lineup.title.trim()} (${lineup.starters.size} titulares)"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, "teamLineups/$id")
            Result.failure(e)
        }
    }

    suspend fun publishLineup(lineupId: String): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("teamLineups").document(lineupId),
            mapOf("status" to LineupStatus.PUBLISHED.name, "updatedAt" to FieldValue.serverTimestamp())
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "PUBLISH_LINEUP", "teamLineups", lineupId, "Alineación publicada")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "teamLineups/$lineupId")
        Result.failure(e)
    }

    suspend fun deleteDraft(collection: String, docId: String): Result<Unit> {
        if (collection != "teamCallUps" && collection != "teamLineups") {
            return Result.failure(IllegalArgumentException("Colección no soportada."))
        }
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val batch = db.batch()
            batch.delete(db.collection(collection).document(docId))
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(auth, actorUid, "DELETE_TEAM_DRAFT", collection, docId, "Borrador eliminado")
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "$collection/$docId")
            Result.failure(e)
        }
    }
}
