package com.example.data

import android.content.Context
import com.example.model.AcademyChallenge
import com.example.model.AchievementApprovalStatus
import com.example.model.AchievementCategory
import com.example.model.BadgeTier
import com.example.model.ChallengeParticipation
import com.example.model.ChallengeStatus
import com.example.model.SportsTvItem
import com.example.model.StudentAchievement
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.network.RealtimeSyncBus
import com.example.util.EngagementEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class EngagementRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeHallOfFame(): Flow<List<StudentAchievement>> {
        if (auth.currentUser == null) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "achievements") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getAchievements(null) }
                .items
                .map(BackendMappers::toStudentAchievement)
                .let(EngagementEngine::filterHallOfFame)
        }
    }

    suspend fun proposeOrGrantAchievement(
        studentUid: String,
        studentName: String,
        @Suppress("unused") groupId: String,
        @Suppress("unused") disciplineId: String,
        title: String,
        description: String,
        @Suppress("unused") category: AchievementCategory,
        tier: BadgeTier,
        @Suppress("unused") seasonLabel: String,
        @Suppress("unused") eventLabel: String,
        @Suppress("unused") actorName: String,
        @Suppress("unused") isAdmin: Boolean,
        @Suppress("unused") hallOfFame: Boolean = false,
        @Suppress("unused") criterionKey: String = ""
    ): Result<String> {
        val err = EngagementEngine.validateAchievementProposal(title, description)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        if (studentUid.isBlank() || studentName.isBlank()) {
            return Result.failure(IllegalArgumentException("Selecciona un deportista."))
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val resp = FirestoreRepoHelpers.callApi("sports", "achievements") {
                apiProvider().createAchievement(
                    mapOf(
                        "studentUid" to studentUid.trim(),
                        "title" to title.trim().take(160),
                        "description" to description.trim().take(400),
                        "badgeCode" to tier.name.take(40),
                        "points" to 10
                    )
                )
            }
            Result.success(BackendMappers.str(resp.item, "id").ifBlank { FirestoreRepoHelpers.newId("ach") })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reviewAchievement(
        @Suppress("unused") achievementId: String,
        @Suppress("unused") approvalStatus: AchievementApprovalStatus,
        @Suppress("unused") published: Boolean,
        @Suppress("unused") hallOfFame: Boolean,
        @Suppress("unused") adminName: String
    ): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        RealtimeSyncBus.notifyChanged("achievements")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun observeChallenges(role: UserRole): Flow<List<AcademyChallenge>> {
        if (!role.isAdminAccess && role != UserRole.TEACHER && role != UserRole.STUDENT) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "challenges") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getChallenges() }
                .items
                .map(BackendMappers::toChallenge)
                .sortedByDescending { it.updatedAt?.seconds ?: 0L }
        }
    }

    fun observeParticipations(
        role: UserRole,
        @Suppress("unused") uid: String,
        @Suppress("unused") assignedGroupIds: List<String> = emptyList()
    ): Flow<List<ChallengeParticipation>> {
        if (!role.isAdminAccess && role != UserRole.TEACHER && role != UserRole.STUDENT) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("sports", "challenges") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getChallengeParticipations() }
                .items
                .map(BackendMappers::toChallengeParticipation)
        }
    }

    suspend fun saveChallenge(c: AcademyChallenge, @Suppress("unused") actorName: String): Result<String> {
        val err = EngagementEngine.validateChallenge(c)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val id = c.id.trim().ifBlank { FirestoreRepoHelpers.newId("chl") }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val body = mutableMapOf<String, Any?>(
                "id" to id,
                "title" to c.title.trim().take(160),
                "description" to c.description.trim().take(500),
                "pointsReward" to 25
            )
            if (c.disciplineId.isNotBlank()) body["disciplineId"] = c.disciplineId.trim()
            FirestoreRepoHelpers.callApi("sports", "challenges") {
                apiProvider().upsertChallenge(body)
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateChallengeProgress(
        challengeId: String,
        newValue: Double,
        status: ChallengeStatus,
        studentUid: String = ""
    ): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        val mappedStatus = when (status) {
            ChallengeStatus.COMPLETED -> "VERIFIED"
            ChallengeStatus.CANCELLED -> "REJECTED"
            ChallengeStatus.ACTIVE -> "SUBMITTED"
            else -> "JOINED"
        }
        val body = mutableMapOf<String, Any?>(
            "status" to mappedStatus,
            "note" to "Avance: $newValue".take(300)
        )
        val cleanStudentUid = studentUid.trim()
        if (cleanStudentUid.isNotBlank()) body["studentUid"] = cleanStudentUid
        FirestoreRepoHelpers.callApi("sports", "challenges") {
            apiProvider().updateChallengeProgress(challengeId, body)
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun observeSportsTv(role: UserRole): Flow<List<SportsTvItem>> {
        if (role == UserRole.GUEST || auth.currentUser == null) {
            return FirestoreRepoHelpers.observeRest("public", "sports_tv") {
                runCatching {
                    FirestoreRepoHelpers.callApi { apiProvider().getPublicSportsTv() }
                        .items
                        .map(BackendMappers::toSportsTvItem)
                        .sortedWith(compareByDescending<SportsTvItem> { it.isLiveNow }.thenByDescending { it.eventDate })
                }.getOrElse { err ->
                    if (err is CancellationException) throw err
                    emptyList()
                }
            }
        }
        return if (role.isAdminAccess || role == UserRole.TEACHER || role == UserRole.STUDENT) {
            FirestoreRepoHelpers.observeRest("sports", "sports_tv") {
                FirestoreRepoHelpers.requireUid(auth)
                FirestoreRepoHelpers.callApi { apiProvider().getSportsTv() }
                    .items
                    .map(BackendMappers::toSportsTvItem)
                    .sortedWith(compareByDescending<SportsTvItem> { it.isLiveNow }.thenByDescending { it.eventDate })
            }
        } else {
            flowOf(emptyList())
        }
    }

    fun observePublicSportsTv(): Flow<List<SportsTvItem>> = observeSportsTv(UserRole.GUEST)

    suspend fun saveSportsTvItem(item: SportsTvItem, @Suppress("unused") actorName: String, isAdmin: Boolean): Result<String> {
        if (com.example.util.SyncAndConflictPolicy.isBase64OrDataUri(item.externalUrl)) {
            return Result.failure(
                IllegalArgumentException("Por seguridad, nunca se guardan videos ni enlaces Base64/data: en el servidor.")
            )
        }
        val err = EngagementEngine.validateSportsTvItem(item, isAdmin)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val cleanUrl = item.externalUrl.trim().take(400)
        if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Ingresa un enlace web válido (https://...) para Sports TV."))
        }
        val id = item.id.trim().ifBlank { FirestoreRepoHelpers.newId("stv") }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val body = mutableMapOf<String, Any?>(
                "id" to id,
                "title" to item.title.trim().take(160),
                "description" to item.summary.trim().take(500),
                "videoUrl" to cleanUrl,
                "thumbnailUrl" to item.thumbnailUrl.trim().take(400),
                "publicVisible" to (isAdmin && item.published)
            )
            if (item.disciplineId.isNotBlank()) body["disciplineId"] = item.disciplineId.trim()
            FirestoreRepoHelpers.callApi("sports", "sports_tv", "public") {
                apiProvider().upsertSportsTvItem(body)
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
