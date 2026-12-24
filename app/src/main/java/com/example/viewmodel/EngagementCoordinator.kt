package com.example.viewmodel

import android.util.Log
import com.example.data.EngagementRepository
import com.example.model.AcademyChallenge
import com.example.model.AchievementApprovalStatus
import com.example.model.AchievementCategory
import com.example.model.BadgeTier
import com.example.model.ChallengeParticipation
import com.example.model.ChallengeStatus
import com.example.model.SportsTvItem
import com.example.model.StudentAchievement
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Coordinates Phases 5–7: Achievements & Hall of Fame, Academy Challenge, and SPORTS TV.
 */
class EngagementCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val repo: EngagementRepository,
    private val onFeedback: (String) -> Unit,
    private val eventDispatcher: com.example.data.CrossModuleEventDispatcher? = null,
    private val groupMemberUidsProvider: (String) -> List<String> = { emptyList() },
    private val guardianUidsForStudents: (Collection<String>) -> List<String> = { emptyList() }
) {
    private val role: UserRole = currentUser.parsedRole
    private val isAdmin: Boolean = role.isAdminAccess
    private val actorName: String = currentUser.fullName.ifBlank { currentUser.email.ifBlank { "Usuario" } }

    private fun <T> Flow<T>.toSafe(label: String): StateFlow<UiState<T>> =
        toSafeSessionState(scope, currentUser.userId, "EngagementCoord", label)

    val hallOfFameState: StateFlow<UiState<List<StudentAchievement>>> =
        if (role != UserRole.GUEST) repo.observeHallOfFame().toSafe("Hall of Fame")
        else MutableStateFlow<UiState<List<StudentAchievement>>>(UiState.Success(emptyList())).asStateFlow()

    val challengesState: StateFlow<UiState<List<AcademyChallenge>>> =
        repo.observeChallenges(role).toSafe("retos")

    val participationsState: StateFlow<UiState<List<ChallengeParticipation>>> =
        repo.observeParticipations(role, currentUser.userId).toSafe("participaciones")

    val sportsTvState: StateFlow<UiState<List<SportsTvItem>>> =
        repo.observeSportsTv(role).toSafe("SPORTS TV")

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun proposeOrGrantAchievement(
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
        hallOfFame: Boolean = false,
        onDone: () -> Unit = {}
    ) {
        if (!isAdmin && role != UserRole.TEACHER) return
        scope.launch {
            _busy.value = true
            repo.proposeOrGrantAchievement(
                studentUid, studentName, groupId, disciplineId, title, description,
                category, tier, seasonLabel, eventLabel, actorName, isAdmin, hallOfFame
            )
                .onSuccess { achId ->
                    if (isAdmin) {
                        val recipients = (listOf(studentUid) + guardianUidsForStudents(listOf(studentUid)))
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != currentUser.userId }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.ACHIEVEMENT_EARNED,
                            entityId = achId,
                            entityTitle = title.trim(),
                            eventDateIso = com.example.util.LimaTime.todayDateStr(),
                            actorUid = currentUser.userId,
                            affectedUids = recipients,
                            groupId = groupId,
                            disciplineId = disciplineId
                        )
                    }
                    onFeedback(if (isAdmin) "Logro otorgado y publicado." else "Propuesta de logro enviada a aprobación de administración.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo registrar el logro.") }
            _busy.value = false
        }
    }

    fun reviewAchievement(
        achievementId: String,
        status: AchievementApprovalStatus,
        published: Boolean,
        hallOfFame: Boolean
    ) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            repo.reviewAchievement(achievementId, status, published, hallOfFame, actorName)
                .onSuccess { onFeedback("Logro actualizado.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo actualizar el logro.") }
            _busy.value = false
        }
    }

    fun saveChallenge(c: AcademyChallenge, onDone: () -> Unit = {}) {
        if (!isAdmin && role != UserRole.TEACHER) return
        scope.launch {
            _busy.value = true
            repo.saveChallenge(c, actorName)
                .onSuccess {
                    onFeedback("Reto guardado correctamente.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo guardar el reto.") }
            _busy.value = false
        }
    }

    fun updateChallengeProgress(
        challengeId: String,
        studentUid: String,
        newValue: Double,
        status: ChallengeStatus
    ) {
        if (!isAdmin && role != UserRole.TEACHER) return
        val cleanStudentUid = studentUid.trim()
        if (cleanStudentUid.isBlank()) {
            onFeedback("Selecciona un alumno participante antes de registrar la revisión.")
            return
        }
        scope.launch {
            _busy.value = true
            repo.updateChallengeProgress(challengeId, newValue, status, cleanStudentUid)
                .onSuccess { onFeedback("Avance del reto actualizado.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo actualizar el avance.") }
            _busy.value = false
        }
    }

    fun saveSportsTvItem(item: SportsTvItem, onDone: () -> Unit = {}) {
        if (!isAdmin && role != UserRole.TEACHER) return
        scope.launch {
            _busy.value = true
            repo.saveSportsTvItem(item, actorName, isAdmin)
                .onSuccess { savedId ->
                    if (isAdmin && item.published) {
                        val students = if (item.groupId.isNotBlank()) groupMemberUidsProvider(item.groupId) else emptyList()
                        val guardians = if (item.guardianVisible && (!item.containsMinors || item.consentVerified)) {
                            guardianUidsForStudents(students)
                        } else {
                            emptyList()
                        }
                        val recipients = (students + guardians)
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != currentUser.userId }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.VIDEO_PUBLISHED,
                            entityId = savedId,
                            entityTitle = item.title.trim(),
                            eventDateIso = item.eventDate.ifBlank { com.example.util.LimaTime.todayDateStr() },
                            actorUid = currentUser.userId,
                            affectedUids = recipients,
                            groupId = item.groupId,
                            groupName = item.groupName,
                            disciplineId = item.disciplineId,
                            versionTag = "PUBLISHED"
                        )
                    }
                    onFeedback(if (isAdmin) "Elemento de SPORTS TV guardado." else "Resumen propuesto (pendiente de publicación por administración).")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo guardar en SPORTS TV.") }
            _busy.value = false
        }
    }
}
