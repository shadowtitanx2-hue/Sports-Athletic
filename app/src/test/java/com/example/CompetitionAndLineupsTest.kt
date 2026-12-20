package com.example

import com.example.model.CallUpStatus
import com.example.model.LineupSlot
import com.example.model.LineupStatus
import com.example.model.MatchStatus
import com.example.model.StudentProfile
import com.example.model.TeamCallUp
import com.example.model.TeamLineup
import com.example.model.Tournament
import com.example.model.TournamentFormat
import com.example.model.TournamentTeam
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.util.LineupEngine
import com.example.util.TournamentBracketEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompetitionAndLineupsTest {

    private fun sampleTeams(count: Int): List<TournamentTeam> =
        (1..count).map { i ->
            TournamentTeam(id = "t$i", tournamentId = "trn1", name = "Equipo $i", seed = i.toLong())
        }

    @Test
    fun roundRobin_evenAndOddTeams_noDuplicatesOrSelfMatches() {
        val t = Tournament(id = "trn1", name = "Liga", disciplineId = "d1", format = TournamentFormat.LEAGUE.name)
        val m6 = TournamentBracketEngine.generateMatches(t, sampleTeams(6))
        assertEquals(15, m6.size) // 6*5/2
        assertFalse(TournamentBracketEngine.hasDuplicatePairings(m6))

        val m5 = TournamentBracketEngine.generateMatches(t, sampleTeams(5))
        assertEquals(10, m5.size) // 5*4/2
        assertFalse(TournamentBracketEngine.hasDuplicatePairings(m5))
    }

    @Test
    fun singleElimination_nonPowerOfTwo_assignsByeAndAdvancesWinner() {
        val t = Tournament(id = "trn1", name = "Copa", disciplineId = "d1", format = TournamentFormat.SINGLE_ELIMINATION.name)
        val matches = TournamentBracketEngine.generateMatches(t, sampleTeams(3))
        assertEquals(3, matches.size) // 2 semis + 1 final
        val round1 = matches.filter { it.roundNumber == 1L }
        val byeMatch = round1.firstOrNull { it.parsedStatus == MatchStatus.FINISHED }
        assertNotNull(byeMatch)
        val finalMatch = matches.first { it.roundNumber == 2L }
        assertEquals(byeMatch!!.winnerTeamId, finalMatch.homeTeamId)
    }

    @Test
    fun groupsAndGroupsKnockout_splitPoolsAndCreateKnockoutSlots() {
        val tg = Tournament(id = "trn2", name = "Grupos", disciplineId = "d1", format = TournamentFormat.GROUPS.name, groupCount = 2L)
        val gm = TournamentBracketEngine.generateMatches(tg, sampleTeams(6))
        assertEquals(6, gm.size) // 2 pools of 3 => 3 matches each
        assertEquals(setOf("A", "B"), gm.map { it.poolLabel }.toSet())
        assertFalse(TournamentBracketEngine.hasDuplicatePairings(gm))

        val tgk = tg.copy(format = TournamentFormat.GROUPS_KNOCKOUT.name)
        val gkm = TournamentBracketEngine.generateMatches(tgk, sampleTeams(6))
        assertTrue(gkm.count { it.stage == "GROUP" } == 6)
        assertTrue(gkm.count { it.stage == "KNOCKOUT" } == 3) // top 2 per pool = 4 => 2 semis + 1 final
    }

    @Test
    fun standings_appliesPointsGoalDiffAndScoredTiebreakers() {
        val teams = sampleTeams(3)
        val t = Tournament(id = "trn1", name = "Liga", disciplineId = "d1")
        val matches = TournamentBracketEngine.generateRoundRobinMatches(t, teams).map { m ->
            when {
                m.homeTeamId == "t1" && m.awayTeamId == "t2" -> m.copy(homeScore = 3, awayScore = 0, status = MatchStatus.FINISHED.name)
                m.homeTeamId == "t2" && m.awayTeamId == "t1" -> m.copy(homeScore = 0, awayScore = 3, status = MatchStatus.FINISHED.name)
                m.homeTeamId == "t2" && m.awayTeamId == "t3" -> m.copy(homeScore = 2, awayScore = 1, status = MatchStatus.FINISHED.name)
                m.homeTeamId == "t3" && m.awayTeamId == "t2" -> m.copy(homeScore = 1, awayScore = 2, status = MatchStatus.FINISHED.name)
                else -> m
            }
        }
        val table = TournamentBracketEngine.computeStandings(teams, matches)
        assertEquals("t1", table[0].teamId)
        assertEquals(3, table[0].points)
        assertEquals(3, table[0].diff)
        assertEquals("t2", table[1].teamId)
        assertEquals(3, table[1].points)
        assertEquals(-2, table[1].diff)
        assertEquals("t3", table[2].teamId)
        assertEquals(0, table[2].points)
    }

    @Test
    fun tournamentValidation_rejectsDuplicateTeamAndKnockoutDraw() {
        val teams = sampleTeams(2)
        assertNotNull(TournamentBracketEngine.validateTeamName("equipo 1", teams))
        assertNull(TournamentBracketEngine.validateTeamName("Equipo 3", teams))

        val ko = TournamentBracketEngine.generateSingleEliminationMatches(
            Tournament(id = "trn1", name = "KO", disciplineId = "d1"),
            teams
        ).first()
        assertNotNull(TournamentBracketEngine.validateMatchResult(ko, 20, 20, allowDraw = false))
        assertNull(TournamentBracketEngine.validateMatchResult(ko, 21, 20, allowDraw = false))
    }

    @Test
    fun lineupEngine_blocksDuplicatesOverMaxStartersAndOutOfGroup() {
        val group = TrainingGroup(id = "g1", name = "G1", coachUid = "c1", studentUids = listOf("u1", "u2", "u3"))
        val dupLineup = TeamLineup(
            title = "Titular", groupId = "g1", maxStarters = 2L,
            slots = listOf(
                LineupSlot("u1", "A", "Base", isStarter = true),
                LineupSlot("u1", "A", "Escolta", isStarter = false)
            )
        )
        assertNotNull(LineupEngine.validateLineup(dupLineup, group))

        val tooManyStarters = TeamLineup(
            title = "Titular", groupId = "g1", maxStarters = 2L,
            slots = listOf(
                LineupSlot("u1", "A", isStarter = true),
                LineupSlot("u2", "B", isStarter = true),
                LineupSlot("u3", "C", isStarter = true)
            )
        )
        assertNotNull(LineupEngine.validateLineup(tooManyStarters, group))

        val outsider = TeamLineup(
            title = "Titular", groupId = "g1", maxStarters = 2L,
            slots = listOf(LineupSlot("u99", "Z", isStarter = true))
        )
        assertNotNull(LineupEngine.validateLineup(outsider, group))

        val valid = TeamLineup(
            title = "Titular", groupId = "g1", maxStarters = 2L,
            slots = listOf(
                LineupSlot("u1", "A", isStarter = true),
                LineupSlot("u2", "B", isStarter = true),
                LineupSlot("u3", "C", isStarter = false)
            )
        )
        assertNull(LineupEngine.validateLineup(valid, group))
    }

    @Test
    fun lineupEngine_internalSquadSplitAndStudentVisibility() {
        val students = (1..7).map { StudentProfile(id = "s$it", userId = "u$it", nombres = "Alumno", apellidos = "$it") }
        val split = LineupEngine.splitIntoInternalSquads(students)
        assertEquals(7, split.squadA.size + split.squadB.size)
        assertTrue(kotlin.math.abs(split.squadA.size - split.squadB.size) <= 1)

        val draftCup = TeamCallUp(id = "c1", participantUids = listOf("u1"), status = CallUpStatus.DRAFT.name)
        assertFalse(LineupEngine.canStudentViewCallUp(UserRole.STUDENT, "u1", draftCup))
        assertTrue(LineupEngine.canStudentViewCallUp(UserRole.STUDENT, "u1", draftCup.copy(status = CallUpStatus.PUBLISHED.name)))
        assertFalse(LineupEngine.canStudentViewCallUp(UserRole.STUDENT, "u2", draftCup.copy(status = CallUpStatus.PUBLISHED.name)))

        val pubLnp = TeamLineup(id = "l1", participantUids = listOf("u1"), status = LineupStatus.PUBLISHED.name)
        assertTrue(LineupEngine.canStudentViewLineup(UserRole.STUDENT, "u1", pubLnp))
        assertFalse(LineupEngine.canStudentViewLineup(UserRole.GUEST, "u1", pubLnp))
    }
}
