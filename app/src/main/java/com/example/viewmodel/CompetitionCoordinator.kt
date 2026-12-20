package com.example.viewmodel

import android.util.Log
import com.example.data.LineupsRepository
import com.example.data.TournamentsRepository
import com.example.model.CallUpStatus
import com.example.model.TeamCallUp
import com.example.model.TeamLineup
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TournamentTeam
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.util.TournamentBracketEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

/**
 * Coordinates Phase 2 (TOURNAMENTS) and Phase 3 (TEAM MANAGEMENT) state and write actions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CompetitionCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val tournamentsRepo: TournamentsRepository,
    private val lineupsRepo: LineupsRepository,
    private val onFeedback: (String) -> Unit,
    private val eventDispatcher: com.example.data.CrossModuleEventDispatcher? = null,
    private val allMemberUidsProvider: () -> List<String> = { emptyList() },
    private val guardianUidsForStudents: (Collection<String>) -> List<String> = { emptyList() }
) {
    private val uid: String = currentUser.userId
    private val role: UserRole = currentUser.parsedRole
    private val isAdmin: Boolean = role.isAdminAccess
    private val actorName: String = currentUser.fullName.ifBlank { currentUser.email.ifBlank { "Usuario" } }

    private fun <T> Flow<T>.toSafe(label: String): StateFlow<UiState<T>> =
        toSafeSessionState(scope, uid, "CompetitionCoord", label)

    val tournamentsState: StateFlow<UiState<List<Tournament>>> =
        tournamentsRepo.observeTournaments(role).toSafe("torneos")

    val allMatchesState: StateFlow<UiState<List<TournamentMatch>>> =
        tournamentsRepo.observeAllMatchesForCalendar(role).toSafe("partidos")

    val callUpsState: StateFlow<UiState<List<TeamCallUp>>> =
        lineupsRepo.observeCallUps(role, uid).toSafe("convocatorias")

    val lineupsState: StateFlow<UiState<List<TeamLineup>>> =
        lineupsRepo.observeLineups(role, uid).toSafe("alineaciones")

    private val _selectedTournamentId = MutableStateFlow("")
    val selectedTournamentId: StateFlow<String> = _selectedTournamentId.asStateFlow()

    val selectedTeamsState: StateFlow<UiState<List<TournamentTeam>>> =
        _selectedTournamentId.flatMapLatest { id ->
            if (id.isBlank()) flowOf(emptyList()) else tournamentsRepo.observeTeams(id, role)
        }.toSafe("equipos del torneo")

    val selectedMatchesState: StateFlow<UiState<List<TournamentMatch>>> =
        _selectedTournamentId.flatMapLatest { id ->
            if (id.isBlank()) flowOf(emptyList()) else tournamentsRepo.observeMatches(id, role)
        }.toSafe("cruces del torneo")

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun selectTournament(tournamentId: String) {
        _selectedTournamentId.value = tournamentId
    }

    fun saveTournament(tournament: Tournament, onSaved: (String) -> Unit = {}) {
        if (!isAdmin) {
            onFeedback("Solo administración puede crear o editar torneos.")
            return
        }
        scope.launch {
            _busy.value = true
            tournamentsRepo.saveTournament(tournament)
                .onSuccess { id ->
                    if (tournament.status in setOf("OPEN", "IN_PROGRESS")) {
                        val targets = allMemberUidsProvider().distinct().filter { it.isNotBlank() && it != uid }
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.TOURNAMENT_CREATED,
                            entityId = id,
                            entityTitle = tournament.name.trim(),
                            eventDateIso = tournament.startDate.ifBlank { com.example.util.LimaTime.todayDateStr() },
                            actorUid = uid,
                            affectedUids = targets,
                            disciplineId = tournament.disciplineId,
                            versionTag = tournament.status
                        )
                    }
                    onFeedback("Torneo guardado correctamente.")
                    onSaved(id)
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo guardar el torneo.") }
            _busy.value = false
        }
    }

    fun registerTeam(tournament: Tournament, team: TournamentTeam, existingTeams: List<TournamentTeam>, onDone: () -> Unit = {}) {
        if (!isAdmin) {
            onFeedback("Solo administración puede inscribir equipos.")
            return
        }
        scope.launch {
            _busy.value = true
            tournamentsRepo.registerTeam(tournament, team, existingTeams)
                .onSuccess {
                    onFeedback("Equipo inscrito.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo inscribir el equipo.") }
            _busy.value = false
        }
    }

    fun deleteTeam(teamId: String) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            tournamentsRepo.deleteTeam(teamId)
                .onSuccess { onFeedback("Equipo eliminado.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo eliminar el equipo.") }
            _busy.value = false
        }
    }

    fun generateFixture(tournament: Tournament, teams: List<TournamentTeam>, existingMatches: List<TournamentMatch>) {
        if (!isAdmin) {
            onFeedback("Solo administración puede generar cruces.")
            return
        }
        val generated = TournamentBracketEngine.generateMatches(tournament, teams)
        if (generated.isEmpty()) {
            onFeedback("Inscribe al menos 2 equipos antes de generar el fixture.")
            return
        }
        scope.launch {
            _busy.value = true
            tournamentsRepo.saveGeneratedMatches(
                tournament = tournament,
                matches = generated,
                existingMatchIdsToReplace = existingMatches.map { it.id }
            )
                .onSuccess { count -> onFeedback("Fixture generado: $count partidos programados.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo generar el fixture.") }
            _busy.value = false
        }
    }

    fun canRecordMatchResult(match: TournamentMatch, coachedGroupIds: Set<String>): Boolean {
        if (isAdmin) return true
        if (role != UserRole.TEACHER) return false
        return (match.homeGroupId.isNotBlank() && match.homeGroupId in coachedGroupIds) ||
            (match.awayGroupId.isNotBlank() && match.awayGroupId in coachedGroupIds)
    }

    fun recordMatchResult(
        match: TournamentMatch,
        homeScore: Long,
        awayScore: Long,
        notes: String,
        coachedGroupIds: Set<String>,
        onDone: () -> Unit = {}
    ) {
        if (!canRecordMatchResult(match, coachedGroupIds)) {
            onFeedback("No tienes permiso para registrar el resultado de este partido.")
            return
        }
        scope.launch {
            _busy.value = true
            tournamentsRepo.recordMatchResultAtomic(match, homeScore, awayScore, notes, actorName, isAdmin)
                .onSuccess { msg ->
                    onFeedback(msg)
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo registrar el resultado.") }
            _busy.value = false
        }
    }

    fun saveCallUp(callUp: TeamCallUp, group: TrainingGroup?, onDone: () -> Unit = {}) {
        if (!isAdmin && !(role == UserRole.TEACHER && group?.coachUid == uid)) {
            onFeedback("Solo el profesor del grupo o administración puede gestionar convocatorias.")
            return
        }
        scope.launch {
            _busy.value = true
            lineupsRepo.saveCallUp(callUp.copy(coachName = callUp.coachName.ifBlank { actorName }), group)
                .onSuccess { savedId ->
                    if (callUp.parsedStatus == CallUpStatus.PUBLISHED) {
                        val coachTarget = callUp.coachUid.ifBlank { group?.coachUid.orEmpty() }
                        val targets = (listOf(coachTarget) + callUp.participantUids + guardianUidsForStudents(callUp.participantUids))
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.CALL_UP_PUBLISHED,
                            entityId = savedId,
                            entityTitle = callUp.title.trim(),
                            eventDateIso = callUp.eventDate.ifBlank { com.example.util.LimaTime.todayDateStr() },
                            actorUid = uid,
                            affectedUids = targets,
                            groupId = callUp.groupId,
                            groupName = callUp.groupName,
                            disciplineId = callUp.disciplineId,
                            versionTag = "PUBLISHED"
                        )
                    }
                    onFeedback(if (callUp.parsedStatus == CallUpStatus.PUBLISHED) "Convocatoria publicada." else "Convocatoria guardada.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo guardar la convocatoria.") }
            _busy.value = false
        }
    }

    fun updateCallUpStatus(callUp: TeamCallUp, status: CallUpStatus) {
        if (!isAdmin && !(role == UserRole.TEACHER && callUp.coachUid == uid)) return
        scope.launch {
            _busy.value = true
            lineupsRepo.updateCallUpStatus(callUp.id, status)
                .onSuccess {
                    if (status == CallUpStatus.PUBLISHED) {
                        val targets = (listOf(callUp.coachUid) + callUp.participantUids + guardianUidsForStudents(callUp.participantUids))
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.CALL_UP_PUBLISHED,
                            entityId = callUp.id,
                            entityTitle = callUp.title.trim(),
                            eventDateIso = callUp.eventDate.ifBlank { com.example.util.LimaTime.todayDateStr() },
                            actorUid = uid,
                            affectedUids = targets,
                            groupId = callUp.groupId,
                            groupName = callUp.groupName,
                            disciplineId = callUp.disciplineId,
                            versionTag = "PUBLISHED"
                        )
                    }
                    onFeedback("Convocatoria actualizada: ${status.spanishLabel}.")
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo actualizar la convocatoria.") }
            _busy.value = false
        }
    }

    fun saveLineup(lineup: TeamLineup, group: TrainingGroup?, onDone: () -> Unit = {}) {
        if (!isAdmin && !(role == UserRole.TEACHER && group?.coachUid == uid)) {
            onFeedback("Solo el profesor del grupo o administración puede gestionar alineaciones.")
            return
        }
        scope.launch {
            _busy.value = true
            lineupsRepo.saveLineup(lineup.copy(coachName = lineup.coachName.ifBlank { actorName }), group)
                .onSuccess {
                    onFeedback("Alineación guardada.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo guardar la alineación.") }
            _busy.value = false
        }
    }

    fun publishLineup(lineup: TeamLineup) {
        if (!isAdmin && !(role == UserRole.TEACHER && lineup.coachUid == uid)) return
        scope.launch {
            _busy.value = true
            lineupsRepo.publishLineup(lineup.id)
                .onSuccess { onFeedback("Alineación publicada para el grupo.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo publicar la alineación.") }
            _busy.value = false
        }
    }

    fun deleteDraft(collection: String, docId: String) {
        if (!isAdmin && role != UserRole.TEACHER) return
        scope.launch {
            _busy.value = true
            lineupsRepo.deleteDraft(collection, docId)
                .onSuccess { onFeedback("Borrador eliminado.") }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo eliminar el borrador.") }
            _busy.value = false
        }
    }
}
