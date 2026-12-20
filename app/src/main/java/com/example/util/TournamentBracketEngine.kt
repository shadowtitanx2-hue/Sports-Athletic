package com.example.util

import com.example.model.MatchStatus
import com.example.model.TeamStandingRow
import com.example.model.Tournament
import com.example.model.TournamentFormat
import com.example.model.TournamentMatch
import com.example.model.TournamentTeam
import java.util.Locale

/**
 * Pure, deterministic engine for tournament validation, fixture/bracket generation across all 4
 * supported formats, standings calculation with tiebreakers, and knockout winner advancement.
 * Compatible with minSdk 24 (no java.time).
 */
object TournamentBracketEngine {
    private val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun validateTournament(t: Tournament): String? {
        if (t.name.trim().length < 3) return "El nombre del torneo debe tener al menos 3 caracteres."
        if (t.disciplineId.isBlank()) return "Selecciona una disciplina."
        if (t.startDate.isNotBlank() && !isoDateRegex.matches(t.startDate.trim())) {
            return "Fecha de inicio inválida (usa YYYY-MM-DD)."
        }
        if (t.endDate.isNotBlank() && !isoDateRegex.matches(t.endDate.trim())) {
            return "Fecha de cierre inválida (usa YYYY-MM-DD)."
        }
        if (t.startDate.isNotBlank() && t.endDate.isNotBlank() && t.endDate.trim() < t.startDate.trim()) {
            return "La fecha de cierre no puede ser anterior al inicio."
        }
        if (t.pointsWin < 0 || t.pointsDraw < 0 || t.pointsLoss < 0) {
            return "Los puntos de puntuación no pueden ser negativos."
        }
        return null
    }

    fun validateTeamName(name: String, existingTeams: List<TournamentTeam>): String? {
        val clean = name.trim()
        if (clean.length < 2) return "El nombre del equipo debe tener al menos 2 caracteres."
        val duplicate = existingTeams.any { it.name.trim().equals(clean, ignoreCase = true) }
        if (duplicate) return "Ya existe un equipo con ese nombre en el torneo."
        return null
    }

    fun validateMatchResult(
        match: TournamentMatch,
        homeScore: Long,
        awayScore: Long,
        allowDraw: Boolean
    ): String? {
        if (match.homeTeamId.isBlank() || match.awayTeamId.isBlank()) {
            return "Ambos equipos deben estar definidos antes de registrar el resultado."
        }
        if (homeScore < 0 || awayScore < 0 || homeScore > 500 || awayScore > 500) {
            return "Marcador fuera de rango permitido (0 a 500)."
        }
        if (!allowDraw && homeScore == awayScore) {
            return "En eliminación directa no se permite empate; indica el ganador definitivo."
        }
        return null
    }

    fun resolveWinnerId(match: TournamentMatch, homeScore: Long, awayScore: Long): String = when {
        homeScore > awayScore -> match.homeTeamId
        awayScore > homeScore -> match.awayTeamId
        else -> ""
    }

    fun generateMatches(
        tournament: Tournament,
        teams: List<TournamentTeam>,
        baseDateIso: String = tournament.startDate.ifBlank { LimaTime.todayDateStr() }
    ): List<TournamentMatch> {
        val distinct = teams.distinctBy { it.id.ifBlank { it.name.trim().lowercase(Locale.ROOT) } }
            .sortedWith(compareBy<TournamentTeam> { if (it.seed <= 0) Long.MAX_VALUE else it.seed }.thenBy { it.name.lowercase(Locale.ROOT) })
        if (distinct.size < 2) return emptyList()
        return when (tournament.parsedFormat) {
            TournamentFormat.LEAGUE,
            TournamentFormat.POINTS_CLASSIFICATION -> generateRoundRobinMatches(tournament, distinct, stage = "LEAGUE", poolLabel = "", baseDateIso = baseDateIso)
            TournamentFormat.SINGLE_ELIMINATION -> generateSingleEliminationMatches(tournament, distinct, baseDateIso = baseDateIso)
            TournamentFormat.GROUPS -> generateGroupStageMatches(tournament, distinct, baseDateIso = baseDateIso)
            TournamentFormat.GROUPS_KNOCKOUT -> generateGroupsKnockoutMatches(tournament, distinct, baseDateIso = baseDateIso)
        }
    }

    /**
     * Standard circle-method round-robin: every team meets every other team exactly once,
     * zero self-matches, zero duplicate pairings.
     */
    fun generateRoundRobinMatches(
        tournament: Tournament,
        teams: List<TournamentTeam>,
        stage: String = "LEAGUE",
        poolLabel: String = "",
        baseDateIso: String = tournament.startDate.ifBlank { LimaTime.todayDateStr() }
    ): List<TournamentMatch> {
        if (teams.size < 2) return emptyList()
        val slots = teams.map<TournamentTeam, TournamentTeam?> { it }.toMutableList()
        if (slots.size % 2 != 0) slots.add(null) // bye slot
        val n = slots.size
        val rounds = n - 1
        val half = n / 2
        val result = mutableListOf<TournamentMatch>()
        var matchSeq = 1L

        for (round in 0 until rounds) {
            for (i in 0 until half) {
                val t1 = slots[i]
                val t2 = slots[n - 1 - i]
                if (t1 == null || t2 == null) continue
                val home = if (round % 2 == 0) t1 else t2
                val away = if (round % 2 == 0) t2 else t1
                val poolTag = poolLabel.ifBlank { "L" }.lowercase(Locale.ROOT)
                val id = "tm_${tournament.id.ifBlank { "t" }}_${stage.lowercase(Locale.ROOT)}_${poolTag}_r${round + 1}_m$matchSeq"
                    .replace(Regex("[^a-zA-Z0-9_-]"), "")
                    .take(120)
                result.add(
                    TournamentMatch(
                        id = id,
                        tournamentId = tournament.id,
                        tournamentName = tournament.name,
                        disciplineId = tournament.disciplineId,
                        stage = stage,
                        poolLabel = poolLabel,
                        roundNumber = (round + 1).toLong(),
                        matchNumber = matchSeq++,
                        homeTeamId = home.id,
                        homeTeamName = home.name,
                        homeGroupId = home.groupId,
                        awayTeamId = away.id,
                        awayTeamName = away.name,
                        awayGroupId = away.groupId,
                        matchDate = baseDateIso,
                        matchTime = "16:00",
                        venue = tournament.venue,
                        status = MatchStatus.SCHEDULED.name,
                        publicVisible = tournament.publicVisible
                    )
                )
            }
            val fixed = slots.first()
            val rotating = slots.drop(1).toMutableList()
            val last = rotating.removeAt(rotating.lastIndex)
            rotating.add(0, last)
            slots.clear()
            slots.add(fixed)
            slots.addAll(rotating)
        }
        return result
    }

    /**
     * Single-elimination bracket with power-of-two sizing and automatic BYE advancement.
     */
    fun generateSingleEliminationMatches(
        tournament: Tournament,
        teams: List<TournamentTeam>,
        baseDateIso: String = tournament.startDate.ifBlank { LimaTime.todayDateStr() },
        idPrefix: String = "ko"
    ): List<TournamentMatch> {
        if (teams.size < 2) return emptyList()
        var bracketSize = 2
        var totalRounds = 1
        while (bracketSize < teams.size) {
            bracketSize *= 2
            totalRounds++
        }
        val tKey = tournament.id.ifBlank { "t" }.replace(Regex("[^a-zA-Z0-9_-]"), "").take(48)
        fun matchId(round: Int, idx: Int): String = "tm_${tKey}_${idPrefix}_r${round}_m${idx + 1}"

        val byRound = MutableList(totalRounds) { mutableListOf<TournamentMatch>() }
        var seq = 1L
        for (r in 1..totalRounds) {
            val count = bracketSize / (1 shl r)
            for (i in 0 until count) {
                val nextId = if (r < totalRounds) matchId(r + 1, i / 2) else ""
                val nextSlot = if (r < totalRounds) {
                    if (i % 2 == 0) "HOME" else "AWAY"
                } else ""
                byRound[r - 1].add(
                    TournamentMatch(
                        id = matchId(r, i),
                        tournamentId = tournament.id,
                        tournamentName = tournament.name,
                        disciplineId = tournament.disciplineId,
                        stage = "KNOCKOUT",
                        roundNumber = r.toLong(),
                        matchNumber = seq++,
                        nextMatchId = nextId,
                        nextMatchSlot = nextSlot,
                        matchDate = baseDateIso,
                        matchTime = "16:00",
                        venue = tournament.venue,
                        status = MatchStatus.SCHEDULED.name,
                        publicVisible = tournament.publicVisible
                    )
                )
            }
        }

        // Pair seeds sequentially (1 vs N, 2 vs N-1); missing slots become BYEs and advance cleanly.
        val seeded: List<TournamentTeam?> = (0 until bracketSize).map { teams.getOrNull(it) }
        val round1Count = bracketSize / 2
        val map = byRound.flatten().associateBy { it.id }.toMutableMap()
        for (i in 0 until round1Count) {
            val m = byRound[0][i]
            val home = seeded[i]
            val away = seeded[bracketSize - 1 - i]
            val updated = when {
                home != null && away != null -> m.copy(
                    homeTeamId = home.id, homeTeamName = home.name, homeGroupId = home.groupId,
                    awayTeamId = away.id, awayTeamName = away.name, awayGroupId = away.groupId
                )
                home != null -> m.copy(
                    homeTeamId = home.id, homeTeamName = home.name, homeGroupId = home.groupId,
                    awayTeamName = "BYE",
                    status = MatchStatus.FINISHED.name,
                    winnerTeamId = home.id,
                    notes = "Avance automático (BYE)"
                )
                away != null -> m.copy(
                    homeTeamName = "BYE",
                    awayTeamId = away.id, awayTeamName = away.name, awayGroupId = away.groupId,
                    status = MatchStatus.FINISHED.name,
                    winnerTeamId = away.id,
                    notes = "Avance automático (BYE)"
                )
                else -> m
            }
            map[updated.id] = updated
            if (updated.winnerTeamId.isNotBlank() && updated.nextMatchId.isNotBlank()) {
                val winner = home ?: away
                val next = map[updated.nextMatchId]
                if (winner != null && next != null) {
                    map[next.id] = assignSlot(next, updated.nextMatchSlot, winner.id, winner.name, winner.groupId)
                }
            }
        }
        return map.values.sortedWith(compareBy<TournamentMatch> { it.roundNumber }.thenBy { it.matchNumber })
    }

    fun assignPools(teams: List<TournamentTeam>, groupCount: Int): Map<String, List<TournamentTeam>> {
        val count = groupCount.coerceIn(1, (teams.size / 2).coerceAtLeast(1))
        val buckets = LinkedHashMap<String, MutableList<TournamentTeam>>()
        for (i in 0 until count) {
            buckets[('A' + i).toString()] = mutableListOf()
        }
        val labels = buckets.keys.toList()
        teams.forEachIndexed { idx, team ->
            val explicit = team.poolLabel.trim().uppercase(Locale.ROOT)
            val label = if (explicit in buckets) explicit else labels[idx % labels.size]
            buckets[label]?.add(team.copy(poolLabel = label))
        }
        return buckets
    }

    fun generateGroupStageMatches(
        tournament: Tournament,
        teams: List<TournamentTeam>,
        baseDateIso: String = tournament.startDate.ifBlank { LimaTime.todayDateStr() }
    ): List<TournamentMatch> {
        val pools = assignPools(teams, tournament.groupCount.toInt())
        val all = mutableListOf<TournamentMatch>()
        pools.forEach { (label, poolTeams) ->
            all.addAll(
                generateRoundRobinMatches(
                    tournament = tournament,
                    teams = poolTeams,
                    stage = "GROUP",
                    poolLabel = label,
                    baseDateIso = baseDateIso
                )
            )
        }
        return all.mapIndexed { idx, m -> m.copy(matchNumber = (idx + 1).toLong()) }
    }

    fun generateGroupsKnockoutMatches(
        tournament: Tournament,
        teams: List<TournamentTeam>,
        baseDateIso: String = tournament.startDate.ifBlank { LimaTime.todayDateStr() }
    ): List<TournamentMatch> {
        val groupMatches = generateGroupStageMatches(tournament, teams, baseDateIso)
        val pools = assignPools(teams, tournament.groupCount.toInt()).keys.toList()
        val maxGroupRound = groupMatches.maxOfOrNull { it.roundNumber } ?: 1L
        val qualifiersCount = (pools.size * 2).coerceAtLeast(2)
        val placeholders = (1..qualifiersCount).map { idx ->
            TournamentTeam(id = "", name = "Por definir #$idx")
        }
        val koTemplate = generateSingleEliminationMatches(
            tournament = tournament,
            teams = placeholders.mapIndexed { i, t -> t.copy(id = "tbd_$i") },
            baseDateIso = baseDateIso,
            idPrefix = "gko"
        ).map { m ->
            m.copy(
                roundNumber = m.roundNumber + maxGroupRound,
                homeTeamId = if (m.homeTeamId.startsWith("tbd_")) "" else m.homeTeamId,
                awayTeamId = if (m.awayTeamId.startsWith("tbd_")) "" else m.awayTeamId
            )
        }
        return (groupMatches + koTemplate).mapIndexed { idx, m -> m.copy(matchNumber = (idx + 1).toLong()) }
    }

    fun computeStandings(
        teams: List<TournamentTeam>,
        matches: List<TournamentMatch>,
        pointsWin: Int = 3,
        pointsDraw: Int = 1,
        pointsLoss: Int = 0,
        poolFilter: String? = null
    ): List<TeamStandingRow> {
        data class Acc(
            val team: TournamentTeam,
            var played: Int = 0,
            var won: Int = 0,
            var drawn: Int = 0,
            var lost: Int = 0,
            var scored: Int = 0,
            var conceded: Int = 0,
            var points: Int = 0
        )
        val filteredTeams = if (poolFilter.isNullOrBlank()) teams
        else teams.filter { it.poolLabel.equals(poolFilter, ignoreCase = true) }
        val acc = filteredTeams.associate { it.id to Acc(it) }
        matches.filter {
            it.parsedStatus == MatchStatus.FINISHED &&
                it.stage != "KNOCKOUT" &&
                it.homeTeamId.isNotBlank() &&
                it.awayTeamId.isNotBlank() &&
                (poolFilter.isNullOrBlank() || it.poolLabel.equals(poolFilter, ignoreCase = true))
        }.forEach { m ->
            val h = acc[m.homeTeamId] ?: return@forEach
            val a = acc[m.awayTeamId] ?: return@forEach
            h.played++; a.played++
            h.scored += m.homeScore.toInt(); h.conceded += m.awayScore.toInt()
            a.scored += m.awayScore.toInt(); a.conceded += m.homeScore.toInt()
            when {
                m.homeScore > m.awayScore -> {
                    h.won++; h.points += pointsWin
                    a.lost++; a.points += pointsLoss
                }
                m.awayScore > m.homeScore -> {
                    a.won++; a.points += pointsWin
                    h.lost++; h.points += pointsLoss
                }
                else -> {
                    h.drawn++; h.points += pointsDraw
                    a.drawn++; a.points += pointsDraw
                }
            }
        }
        return acc.values
            .sortedWith(
                compareByDescending<Acc> { it.points }
                    .thenByDescending { it.scored - it.conceded }
                    .thenByDescending { it.scored }
                    .thenBy { it.team.name.lowercase(Locale.ROOT) }
            )
            .mapIndexed { idx, it ->
                TeamStandingRow(
                    rank = idx + 1,
                    teamId = it.team.id,
                    teamName = it.team.name,
                    poolLabel = it.team.poolLabel,
                    played = it.played,
                    won = it.won,
                    drawn = it.drawn,
                    lost = it.lost,
                    scored = it.scored,
                    conceded = it.conceded,
                    points = it.points
                )
            }
    }

    fun advanceEliminationWinner(
        finishedMatch: TournamentMatch,
        nextMatch: TournamentMatch,
        winnerTeamId: String,
        winnerTeamName: String,
        winnerGroupId: String
    ): TournamentMatch = assignSlot(nextMatch, finishedMatch.nextMatchSlot, winnerTeamId, winnerTeamName, winnerGroupId)

    private fun assignSlot(
        match: TournamentMatch,
        slot: String,
        teamId: String,
        teamName: String,
        groupId: String
    ): TournamentMatch = if (slot.equals("AWAY", ignoreCase = true)) {
        match.copy(awayTeamId = teamId, awayTeamName = teamName, awayGroupId = groupId)
    } else {
        match.copy(homeTeamId = teamId, homeTeamName = teamName, homeGroupId = groupId)
    }

    fun hasDuplicatePairings(matches: List<TournamentMatch>): Boolean {
        val seen = HashSet<String>()
        for (m in matches) {
            if (m.homeTeamId.isBlank() || m.awayTeamId.isBlank()) continue
            if (m.homeTeamId == m.awayTeamId) return true
            val pair = listOf(m.homeTeamId, m.awayTeamId).sorted().joinToString("|") + "|" + m.stage + "|" + m.poolLabel
            if (!seen.add(pair)) return true
        }
        return false
    }
}
