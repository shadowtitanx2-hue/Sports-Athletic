package com.example.data

import android.content.Context
import com.example.model.AcademyChallenge
import com.example.model.AchievementApprovalStatus
import com.example.model.AchievementCategory
import com.example.model.BadgeTier
import com.example.model.ChallengeParticipation
import com.example.model.ChallengeStatus
import com.example.model.SportsTvItem
import com.example.model.SportsTvVisibility
import com.example.model.StudentAchievement
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.EngagementEngine
import com.example.util.LimaTime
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
 * Firestore repository for Phases 5–7:
 * - Achievements approval & Hall of Fame (extends existing `studentAchievements`)
 * - `academyChallenges` & `challengeParticipations`
 * - `sportsTvItems`
 */
class EngagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeHallOfFame(): Flow<List<StudentAchievement>> =
        FirestoreRepoHelpers.observeQuery<StudentAchievement>(
            db.collection("studentAchievements")
                .whereEqualTo("hallOfFame", true)
                .whereEqualTo("published", true)
                .whereEqualTo("approvalStatus", AchievementApprovalStatus.APPROVED.name)
        ).map { EngagementEngine.filterHallOfFame(it) }

    suspend fun proposeOrGrantAchievement(
        studentUid: String,
        studentName: String,
        groupId: String,
        disciplineId: String,
        title: String,
        description: String,
        category: AchievementCategory,
        tier: BadgeTier,
        seasonLabel: String,
        eventLabel: String,
        actorName: String,
        isAdmin: Boolean,
        hallOfFame: Boolean = false,
        criterionKey: String = ""
    ): Result<String> {
        val err = EngagementEngine.validateAchievementProposal(title, description)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        if (studentUid.isBlank() || studentName.isBlank()) {
            return Result.failure(IllegalArgumentException("Selecciona un deportista."))
        }
        val cleanCriterion = criterionKey.trim()
        val id = if (cleanCriterion.isNotBlank()) {
            FirestoreRepoHelpers.safeDocId(
                "ach",
                studentUid.trim(),
                cleanCriterion,
                seasonLabel.trim().ifBlank { LimaTime.todayDateStr().take(4) }
            )
        } else {
            FirestoreRepoHelpers.newId("ach")
        }
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val approved = isAdmin
            val payload = mapOf(
                "studentUid" to studentUid.trim(),
                "studentName" to studentName.trim().take(140),
                "groupId" to groupId.trim().take(128),
                "disciplineId" to disciplineId.trim().take(128),
                "title" to title.trim().take(160),
                "description" to description.trim().take(600),
                "category" to category.name,
                "periodLabel" to seasonLabel.trim().ifBlank { LimaTime.todayDateStr().take(7) }.take(60),
                "awardedByUid" to actorUid,
                "awardedByName" to actorName.trim().take(140),
                "awardedDate" to LimaTime.todayDateStr(),
                "badgeTier" to tier.name,
                "seasonLabel" to seasonLabel.trim().ifBlank { LimaTime.todayDateStr().take(4) }.take(24),
                "eventLabel" to eventLabel.trim().take(120),
                "approvalStatus" to if (approved) AchievementApprovalStatus.APPROVED.name else AchievementApprovalStatus.PENDING.name,
                "published" to approved,
                "hallOfFame" to (approved && hallOfFame),
                "approvedByUid" to if (approved) actorUid else "",
                "approvedByName" to if (approved) actorName.trim().take(140) else "",
                "createdAt" to FieldValue.serverTimestamp()
            )
            val achRef = db.collection("studentAchievements").document(id)
            val logRef = db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log"))
            val logData = FirestoreRepoHelpers.auditPayload(
                auth, actorUid, "GRANT_ACHIEVEMENT", "studentAchievements", id,
                "${title.trim()} -> $studentName [${if (approved) "APPROVED" else "PENDING"}]"
            )
            if (cleanCriterion.isNotBlank()) {
                db.runTransaction { tx ->
                    if (tx.get(achRef).exists()) {
                        throw com.example.util.DuplicateOperationException(
                            "Este logro ya fue registrado para $studentName en el periodo indicado."
                        )
                    }
                    tx.set(achRef, payload)
                    tx.set(logRef, logData)
                }.await()
            } else {
                val batch = db.batch()
                batch.set(achRef, payload)
                batch.set(logRef, logData)
                batch.commit().await()
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "studentAchievements/$id")
            Result.failure(e)
        }
    }

    suspend fun reviewAchievement(
        achievementId: String,
        approvalStatus: AchievementApprovalStatus,
        published: Boolean,
        hallOfFame: Boolean,
        adminName: String
    ): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("studentAchievements").document(achievementId),
            mapOf(
                "approvalStatus" to approvalStatus.name,
                "published" to (approvalStatus == AchievementApprovalStatus.APPROVED && published),
                "hallOfFame" to (approvalStatus == AchievementApprovalStatus.APPROVED && published && hallOfFame),
                "approvedByUid" to actorUid,
                "approvedByName" to adminName.trim().take(140)
            )
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(
                auth, actorUid, "REVIEW_ACHIEVEMENT", "studentAchievements", achievementId,
                "Estado: ${approvalStatus.name}, HOF=$hallOfFame"
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "studentAchievements/$achievementId")
        Result.failure(e)
    }

    fun observeChallenges(role: UserRole): Flow<List<AcademyChallenge>> {
        val query = when {
            role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT ->
                db.collection("academyChallenges")
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<AcademyChallenge>(query).map { list ->
            list.sortedByDescending { it.updatedAt?.seconds ?: 0L }
        }
    }

    fun observeParticipations(
        role: UserRole,
        uid: String,
        assignedGroupIds: List<String> = emptyList()
    ): Flow<List<ChallengeParticipation>> {
        val query = when {
            role.isAdminAccess -> db.collection("challengeParticipations")
            role == UserRole.TEACHER -> {
                // Cap at 8 groups to stay safely beneath Firestore Rules' 10-get() budget alongside isTeacher().
                val safeGroups = assignedGroupIds.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(8)
                if (safeGroups.isEmpty()) return flowOf(emptyList())
                db.collection("challengeParticipations").whereIn("groupId", safeGroups)
            }
            role == UserRole.STUDENT -> db.collection("challengeParticipations").whereEqualTo("studentUid", uid)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery(query)
    }

    suspend fun saveChallenge(c: AcademyChallenge, actorName: String): Result<String> {
        val err = EngagementEngine.validateChallenge(c)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val isCreate = c.id.isBlank()
        val id = if (isCreate) FirestoreRepoHelpers.newId("chl") else c.id.trim()
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val payload = mutableMapOf<String, Any>(
                "title" to c.title.trim().take(140),
                "description" to c.description.trim().take(600),
                "scope" to c.parsedScope.name,
                "status" to c.parsedStatus.name,
                "disciplineId" to c.disciplineId.trim().take(128),
                "disciplineName" to c.disciplineName.trim().take(120),
                "groupId" to c.groupId.trim().take(128),
                "groupName" to c.groupName.trim().take(120),
                "targetMetric" to c.targetMetric.trim().take(100),
                "targetValue" to c.targetValue.coerceAtLeast(1.0),
                "currentValue" to c.currentValue.coerceAtLeast(0.0),
                "unitLabel" to c.unitLabel.trim().take(24),
                "startDate" to c.startDate.trim().take(10),
                "endDate" to c.endDate.trim().take(10),
                "rewardTitle" to c.rewardTitle.trim().take(120),
                "coachUid" to c.coachUid.ifBlank { actorUid },
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            val ref = db.collection("academyChallenges").document(id)
            if (isCreate) {
                payload["createdByUid"] = actorUid
                payload["createdByName"] = actorName.trim().take(140)
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(ref, payload)
            } else {
                batch.update(ref, payload)
            }
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(auth, actorUid, "SAVE_CHALLENGE", "academyChallenges", id, c.title.trim())
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, "academyChallenges/$id")
            Result.failure(e)
        }
    }

    suspend fun updateChallengeProgress(challengeId: String, newValue: Double, status: ChallengeStatus): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("academyChallenges").document(challengeId),
            mapOf(
                "currentValue" to newValue.coerceAtLeast(0.0),
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(auth, actorUid, "UPDATE_CHALLENGE_PROGRESS", "academyChallenges", challengeId, "Avance: $newValue [${status.name}]")
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "academyChallenges/$challengeId")
        Result.failure(e)
    }

    fun observeSportsTv(role: UserRole): Flow<List<SportsTvItem>> {
        val query = when {
            role.isAdminAccess -> db.collection("sportsTvItems")
            role == UserRole.TEACHER || role == UserRole.STUDENT ->
                db.collection("sportsTvItems")
                    .whereEqualTo("published", true)
                    .whereIn("visibility", listOf(SportsTvVisibility.PUBLIC.name, SportsTvVisibility.MEMBERS.name))
            role == UserRole.GUEST ->
                db.collection("sportsTvItems")
                    .whereEqualTo("published", true)
                    .whereEqualTo("visibility", SportsTvVisibility.PUBLIC.name)
            else -> return flowOf(emptyList())
        }
        return FirestoreRepoHelpers.observeQuery<SportsTvItem>(query).map { list ->
            list.sortedWith(compareByDescending<SportsTvItem> { it.isLiveNow }.thenByDescending { it.eventDate })
        }
    }

    fun observePublicSportsTv(): Flow<List<SportsTvItem>> = observeSportsTv(UserRole.GUEST)

    suspend fun saveSportsTvItem(item: SportsTvItem, actorName: String, isAdmin: Boolean): Result<String> {
        if (com.example.util.SyncAndConflictPolicy.isBase64OrDataUri(item.externalUrl)) {
            return Result.failure(
                IllegalArgumentException("Por seguridad, nunca se guardan videos ni enlaces Base64/data: en Firestore.")
            )
        }
        val err = EngagementEngine.validateSportsTvItem(item, isAdmin)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val isCreate = item.id.isBlank()
        val id = if (isCreate) FirestoreRepoHelpers.newId("stv") else item.id.trim()
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val effectivePublished = if (isAdmin) item.published else false
            val cleanUrl = item.externalUrl.trim().take(500)
            val hasRemoteUrl = cleanUrl.isNotBlank()
            val resolvedProcessing = item.processingStatus.trim().ifBlank {
                if (hasRemoteUrl) "READY" else "LOCAL_ONLY"
            }
            val resolvedStorage = item.storageStatus.trim().ifBlank {
                if (hasRemoteUrl) "REMOTE_READY" else "LOCAL_ONLY"
            }
            val payload = mutableMapOf<String, Any>(
                "title" to item.title.trim().take(140),
                "summary" to item.summary.trim().take(600),
                "contentType" to item.parsedType.name,
                "visibility" to if (isAdmin) item.parsedVisibility.name else SportsTvVisibility.GROUP.name,
                "disciplineId" to item.disciplineId.trim().take(128),
                "disciplineName" to item.disciplineName.trim().take(120),
                "groupId" to item.groupId.trim().take(128),
                "groupName" to item.groupName.trim().take(120),
                "linkedSessionId" to item.linkedSessionId.trim().take(128),
                "linkedMatchId" to item.linkedMatchId.trim().take(128),
                "externalUrl" to cleanUrl,
                "eventDate" to item.eventDate.trim().ifBlank { LimaTime.todayDateStr() }.take(10),
                "isLiveNow" to (effectivePublished && item.isLiveNow),
                "published" to effectivePublished,
                "containsMinors" to item.containsMinors,
                "consentVerified" to (isAdmin && item.consentVerified),
                "minorStreamBlocked" to true,
                "processingStatus" to resolvedProcessing,
                "storageStatus" to resolvedStorage,
                "sharedAcrossDevices" to (hasRemoteUrl && effectivePublished),
                "retentionPolicyDays" to item.retentionPolicyDays.coerceIn(7L, 1825L),
                "guardianVisible" to (isAdmin && item.guardianVisible && (!item.containsMinors || item.consentVerified)),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            val ref = db.collection("sportsTvItems").document(id)
            if (isCreate) {
                payload["createdByUid"] = actorUid
                payload["createdByName"] = actorName.trim().take(140)
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(ref, payload)
            } else {
                batch.update(ref, payload)
            }
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(auth, actorUid, "SAVE_SPORTS_TV_ITEM", "sportsTvItems", id, "${item.title.trim()} [${item.parsedType.name}]")
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, "sportsTvItems/$id")
            Result.failure(e)
        }
    }
}
