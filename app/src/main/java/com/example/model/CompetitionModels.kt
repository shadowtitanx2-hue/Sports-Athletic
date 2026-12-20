package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class TournamentFormat(val spanishLabel: String) {
    SINGLE_ELIMINATION("Eliminación directa"),
    LEAGUE("Liga (todos contra todos)"),
    GROUPS("Fase de grupos"),
    GROUPS_KNOCKOUT("Grupos + eliminatoria"),
    POINTS_CLASSIFICATION("Clasificación por puntos")
}

enum class TournamentStatus(val spanishLabel: String) {
    DRAFT("Borrador"),
    OPEN("Inscripciones abiertas"),
    IN_PROGRESS("En curso"),
    COMPLETED("Finalizado"),
    CANCELLED("Cancelado")
}

enum class MatchStatus(val spanishLabel: String) {
    SCHEDULED("Programado"),
    IN_PROGRESS("En juego"),
    FINISHED("Finalizado"),
    CANCELLED("Cancelado")
}

enum class CallUpStatus(val spanishLabel: String) {
    DRAFT("Borrador"),
    PUBLISHED("Publicada"),
    CONFIRMED("Confirmada"),
    COMPLETED("Finalizada"),
    CANCELLED("Cancelada")
}

enum class LineupStatus(val spanishLabel: String) {
    DRAFT("Borrador"),
    PUBLISHED("Publicada")
}

@Keep
@IgnoreExtraProperties
data class Tournament(
    @DocumentId val id: String = "",
    val name: String = "",
    val disciplineId: String = "",
    val disciplineName: String = "",
    val categoryId: String = "",
    val categoryName: String = "",
    val seasonLabel: String = "2026",
    val format: String = TournamentFormat.LEAGUE.name,
    val status: String = TournamentStatus.DRAFT.name,
    val startDate: String = "",
    val endDate: String = "",
    val venue: String = "",
    val description: String = "",
    val groupCount: Long = 2L,
    val pointsWin: Long = 3L,
    val pointsDraw: Long = 1L,
    val pointsLoss: Long = 0L,
    val publicVisible: Boolean = false,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedFormat: TournamentFormat get() = safeEnum(format, TournamentFormat.LEAGUE)
    val parsedStatus: TournamentStatus get() = safeEnum(status, TournamentStatus.DRAFT)
}

@Keep
@IgnoreExtraProperties
data class TournamentTeam(
    @DocumentId val id: String = "",
    val tournamentId: String = "",
    val name: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val poolLabel: String = "",
    val seed: Long = 0L,
    val publicVisible: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TournamentMatch(
    @DocumentId val id: String = "",
    val tournamentId: String = "",
    val tournamentName: String = "",
    val disciplineId: String = "",
    val stage: String = "LEAGUE", // LEAGUE | GROUP | KNOCKOUT
    val poolLabel: String = "",
    val roundNumber: Long = 1L,
    val matchNumber: Long = 1L,
    val nextMatchId: String = "",
    val nextMatchSlot: String = "", // HOME | AWAY
    val homeTeamId: String = "",
    val homeTeamName: String = "",
    val homeGroupId: String = "",
    val awayTeamId: String = "",
    val awayTeamName: String = "",
    val awayGroupId: String = "",
    val matchDate: String = "",
    val matchTime: String = "16:00",
    val venue: String = "",
    val status: String = MatchStatus.SCHEDULED.name,
    val homeScore: Long = 0L,
    val awayScore: Long = 0L,
    val winnerTeamId: String = "",
    val notes: String = "",
    val resultVersion: Long = 0L,
    val publicVisible: Boolean = false,
    val recordedByUid: String = "",
    val recordedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: MatchStatus get() = safeEnum(status, MatchStatus.SCHEDULED)
}

data class TeamStandingRow(
    val rank: Int,
    val teamId: String,
    val teamName: String,
    val poolLabel: String,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val scored: Int,
    val conceded: Int,
    val points: Int
) {
    val diff: Int get() = scored - conceded
}

@Keep
@IgnoreExtraProperties
data class LineupSlot(
    val studentUid: String = "",
    val studentName: String = "",
    val position: String = "",
    val jerseyNumber: String = "",
    @get:PropertyName("isStarter") @field:PropertyName("isStarter") val isStarter: Boolean = true,
    val note: String = ""
)

@Keep
@IgnoreExtraProperties
data class TeamCallUp(
    @DocumentId val id: String = "",
    val title: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val disciplineId: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val tournamentId: String = "",
    val matchId: String = "",
    val eventDate: String = "",
    val eventTime: String = "",
    val venue: String = "",
    val notes: String = "",
    val participantUids: List<String> = emptyList(),
    val participantNames: List<String> = emptyList(),
    val status: String = CallUpStatus.DRAFT.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: CallUpStatus get() = safeEnum(status, CallUpStatus.DRAFT)
}

@Keep
@IgnoreExtraProperties
data class TeamLineup(
    @DocumentId val id: String = "",
    val title: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val disciplineId: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val callUpId: String = "",
    val matchId: String = "",
    val formationLabel: String = "",
    val maxStarters: Long = 5L,
    val participantUids: List<String> = emptyList(),
    val slots: List<LineupSlot> = emptyList(),
    val notes: String = "",
    val status: String = LineupStatus.DRAFT.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: LineupStatus get() = safeEnum(status, LineupStatus.DRAFT)
    val starters: List<LineupSlot> get() = slots.filter { it.isStarter }
    val substitutes: List<LineupSlot> get() = slots.filterNot { it.isStarter }
}

data class InternalSquadSplit(
    val squadA: List<StudentProfile>,
    val squadB: List<StudentProfile>
)
