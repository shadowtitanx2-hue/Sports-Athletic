package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.MatchStatus
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TournamentTeam
import com.example.model.TrainingGroup
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.TournamentBracketEngine

@Composable
fun TournamentDetailView(
    tournament: Tournament,
    teams: List<TournamentTeam>,
    matches: List<TournamentMatch>,
    groups: List<TrainingGroup>,
    isAdmin: Boolean,
    coachedGroupIds: Set<String>,
    busy: Boolean,
    onBack: () -> Unit,
    onRegisterTeam: (TournamentTeam) -> Unit,
    onDeleteTeam: (String) -> Unit,
    onGenerateFixture: () -> Unit,
    onRecordResult: (TournamentMatch, Long, Long, String) -> Unit,
    onEditTournament: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)
    var tabIndex by remember { mutableIntStateOf(0) }
    var showAddTeam by remember { mutableStateOf(false) }
    var resultMatch by remember { mutableStateOf<TournamentMatch?>(null) }
    val tabs = listOf("Partidos (${matches.size})", "Tabla", "Equipos (${teams.size})")

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            SalDarkTopBar(
                title = tournament.name,
                subtitle = "${tournament.disciplineName} · ${tournament.parsedFormat.spanishLabel}",
                onBack = onBack,
                backTag = "tournament_detail_back",
                actions = {
                    if (isAdmin && onEditTournament != null) {
                        IconButton(
                            onClick = onEditTournament,
                            modifier = Modifier.testTag("tournament_edit_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Editar torneo", tint = WelcomeTextPrimary)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(salDarkBackgroundBrush())
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SalStatusPill(tournament.parsedStatus.spanishLabel, GoldAccent)
                    SalStatusPill(tournament.seasonLabel.ifBlank { "2026" }, WelcomeElectricBlue)
                    if (tournament.publicVisible) {
                        SalStatusPill("Público", WelcomeElectricCyan)
                    }
                }

                TabRow(
                    selectedTabIndex = tabIndex,
                    containerColor = WelcomeMidnightNavy,
                    contentColor = WelcomeElectricVioletBright
                ) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = tabIndex == idx,
                            onClick = { tabIndex = idx },
                            modifier = Modifier.testTag("tournament_tab_$idx"),
                            text = {
                                Text(
                                    label,
                                    color = if (tabIndex == idx) WelcomeTextPrimary else WelcomeTextMuted,
                                    fontWeight = if (tabIndex == idx) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }

                when (tabIndex) {
                    0 -> MatchesTabContent(
                        matches = matches,
                        teamsCount = teams.size,
                        isAdmin = isAdmin,
                        coachedGroupIds = coachedGroupIds,
                        busy = busy,
                        onGenerateFixture = onGenerateFixture,
                        onSelectMatch = { resultMatch = it }
                    )
                    1 -> StandingsTabContent(tournament = tournament, teams = teams, matches = matches)
                    2 -> TeamsTabContent(
                        teams = teams,
                        isAdmin = isAdmin,
                        busy = busy,
                        onAddTeam = { showAddTeam = true },
                        onDeleteTeam = onDeleteTeam
                    )
                }
            }
        }
    }

    if (showAddTeam && isAdmin) {
        AddTournamentTeamDialog(
            groups = groups,
            onDismiss = { showAddTeam = false },
            onConfirm = { team ->
                onRegisterTeam(team)
                showAddTeam = false
            }
        )
    }

    val activeMatch = resultMatch
    if (activeMatch != null) {
        RecordMatchResultDialog(
            match = activeMatch,
            onDismiss = { resultMatch = null },
            onConfirm = { h, a, notes ->
                onRecordResult(activeMatch, h, a, notes)
                resultMatch = null
            }
        )
    }
}

@Composable
private fun MatchesTabContent(
    matches: List<TournamentMatch>,
    teamsCount: Int,
    isAdmin: Boolean,
    coachedGroupIds: Set<String>,
    busy: Boolean,
    onGenerateFixture: () -> Unit,
    onSelectMatch: (TournamentMatch) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (isAdmin) {
            item {
                Button(
                    onClick = onGenerateFixture,
                    enabled = !busy && teamsCount >= 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tournament_generate_fixture_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text(if (matches.isEmpty()) "Generar fixture automático" else "Regenerar fixture")
                }
            }
        }
        if (matches.isEmpty()) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.SportsScore,
                    title = "Sin partidos programados",
                    subtitle = if (isAdmin) "Inscribe al menos 2 equipos y genera el fixture automático."
                    else "Aún no se han publicado cruces para este torneo."
                )
            }
        } else {
            items(matches, key = { it.id }) { m ->
                val canEdit = isAdmin || (
                    m.parsedStatus != MatchStatus.FINISHED && (
                        (m.homeGroupId.isNotBlank() && m.homeGroupId in coachedGroupIds) ||
                            (m.awayGroupId.isNotBlank() && m.awayGroupId in coachedGroupIds)
                        )
                    )
                val ready = m.homeTeamId.isNotBlank() && m.awayTeamId.isNotBlank()
                SalDarkCard(
                    accentColor = if (m.parsedStatus == MatchStatus.FINISHED) GoldAccent.copy(alpha = 0.45f)
                    else WelcomeBorderSoft.copy(alpha = 0.22f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                append("Ronda ${m.roundNumber}")
                                if (m.poolLabel.isNotBlank()) append(" · Grupo ${m.poolLabel}")
                                if (m.stage == "KNOCKOUT") append(" · Llave")
                            },
                            color = WelcomeElectricCyan,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        SalStatusPill(
                            text = m.parsedStatus.spanishLabel,
                            accent = when (m.parsedStatus) {
                                MatchStatus.FINISHED -> GoldAccent
                                MatchStatus.IN_PROGRESS -> StatusInProgressFg
                                MatchStatus.CANCELLED -> SportRed
                                MatchStatus.SCHEDULED -> WelcomeElectricBlue
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            m.homeTeamName.ifBlank { "Por definir" },
                            color = WelcomeTextPrimary,
                            fontWeight = if (m.winnerTeamId.isNotBlank() && m.winnerTeamId == m.homeTeamId) FontWeight.ExtraBold else FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (m.parsedStatus == MatchStatus.FINISHED || m.parsedStatus == MatchStatus.IN_PROGRESS)
                                "${m.homeScore}  -  ${m.awayScore}" else "vs",
                            color = GoldAccent,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        Text(
                            m.awayTeamName.ifBlank { "Por definir" },
                            color = WelcomeTextPrimary,
                            fontWeight = if (m.winnerTeamId.isNotBlank() && m.winnerTeamId == m.awayTeamId) FontWeight.ExtraBold else FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (m.matchDate.isNotBlank() || m.venue.isNotBlank()) {
                        Text(
                            listOfNotNull(
                                m.matchDate.takeIf { it.isNotBlank() },
                                m.matchTime.takeIf { it.isNotBlank() },
                                m.venue.takeIf { it.isNotBlank() }
                            ).joinToString(" · "),
                            color = WelcomeTextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (m.notes.isNotBlank()) {
                        Text(m.notes, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    if (canEdit && ready) {
                        OutlinedButton(
                            onClick = { onSelectMatch(m) },
                            modifier = Modifier.testTag("record_match_${m.id}")
                        ) {
                            Text(
                                if (m.parsedStatus == MatchStatus.FINISHED) "Corregir resultado" else "Registrar resultado",
                                color = WelcomeTextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StandingsTabContent(
    tournament: Tournament,
    teams: List<TournamentTeam>,
    matches: List<TournamentMatch>
) {
    val pools = remember(teams, matches) {
        (teams.map { it.poolLabel } + matches.map { it.poolLabel })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (teams.isEmpty()) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.EmojiEvents,
                    title = "Sin posiciones todavía",
                    subtitle = "Las tablas se calculan automáticamente al registrar partidos."
                )
            }
        } else if (pools.isEmpty()) {
            item {
                val rows = remember(teams, matches, tournament) {
                    TournamentBracketEngine.computeStandings(
                        teams, matches,
                        tournament.pointsWin.toInt(), tournament.pointsDraw.toInt(), tournament.pointsLoss.toInt()
                    )
                }
                StandingsTableCard("Tabla general", rows)
            }
        } else {
            pools.forEach { pool ->
                item(key = "pool_$pool") {
                    val rows = remember(teams, matches, tournament, pool) {
                        TournamentBracketEngine.computeStandings(
                            teams, matches,
                            tournament.pointsWin.toInt(), tournament.pointsDraw.toInt(), tournament.pointsLoss.toInt(),
                            poolFilter = pool
                        )
                    }
                    StandingsTableCard("Grupo $pool", rows)
                }
            }
        }
    }
}

@Composable
private fun StandingsTableCard(title: String, rows: List<com.example.model.TeamStandingRow>) {
    SalDarkCard {
        Text(title, color = GoldAccent, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("#", color = WelcomeTextMuted, modifier = Modifier.weight(0.4f), style = MaterialTheme.typography.labelSmall)
            Text("Equipo", color = WelcomeTextMuted, modifier = Modifier.weight(2.2f), style = MaterialTheme.typography.labelSmall)
            Text("PJ", color = WelcomeTextMuted, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.labelSmall)
            Text("G", color = WelcomeTextMuted, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.labelSmall)
            Text("E", color = WelcomeTextMuted, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.labelSmall)
            Text("P", color = WelcomeTextMuted, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.labelSmall)
            Text("DIF", color = WelcomeTextMuted, modifier = Modifier.weight(0.6f), style = MaterialTheme.typography.labelSmall)
            Text("PTS", color = GoldAccent, modifier = Modifier.weight(0.6f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = WelcomeBorderSoft.copy(alpha = 0.2f))
        rows.forEach { r ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text("${r.rank}", color = if (r.rank == 1) GoldAccent else WelcomeTextSecondary, modifier = Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall)
                Text(r.teamName, color = WelcomeTextPrimary, modifier = Modifier.weight(2.2f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                Text("${r.played}", color = WelcomeTextSecondary, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.bodySmall)
                Text("${r.won}", color = WelcomeTextSecondary, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.bodySmall)
                Text("${r.drawn}", color = WelcomeTextSecondary, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.bodySmall)
                Text("${r.lost}", color = WelcomeTextSecondary, modifier = Modifier.weight(0.5f), style = MaterialTheme.typography.bodySmall)
                Text("${r.diff}", color = WelcomeTextSecondary, modifier = Modifier.weight(0.6f), style = MaterialTheme.typography.bodySmall)
                Text("${r.points}", color = GoldAccent, modifier = Modifier.weight(0.6f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TeamsTabContent(
    teams: List<TournamentTeam>,
    isAdmin: Boolean,
    busy: Boolean,
    onAddTeam: () -> Unit,
    onDeleteTeam: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (isAdmin) {
            item {
                Button(
                    onClick = onAddTeam,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("tournament_add_team_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text("Inscribir equipo")
                }
            }
        }
        if (teams.isEmpty()) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.Groups,
                    title = "Sin equipos inscritos",
                    subtitle = "Agrega equipos internos de la academia o invitados."
                )
            }
        } else {
            items(teams, key = { it.id }) { team ->
                SalDarkCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(team.name, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                            val meta = listOfNotNull(
                                team.groupName.takeIf { it.isNotBlank() }?.let { "Grupo: $it" },
                                team.poolLabel.takeIf { it.isNotBlank() }?.let { "Serie $it" },
                                team.coachName.takeIf { it.isNotBlank() }?.let { "DT: $it" }
                            ).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(meta, color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (isAdmin) {
                            IconButton(
                                onClick = { onDeleteTeam(team.id) },
                                modifier = Modifier.testTag("delete_team_${team.id}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar equipo", tint = SportRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddTournamentTeamDialog(
    groups: List<TrainingGroup>,
    onDismiss: () -> Unit,
    onConfirm: (TournamentTeam) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var pool by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf<TrainingGroup?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Inscribir equipo", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre del equipo") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("team_name_input")
                )
                OutlinedTextField(
                    value = pool,
                    onValueChange = { pool = it.uppercase().take(2) },
                    label = { Text("Serie / Grupo opcional (ej. A, B)") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (groups.isNotEmpty()) {
                    Text("Vincular a grupo interno (opcional)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedGroup == null,
                            onClick = { selectedGroup = null },
                            label = { Text("Externo") },
                            colors = salDarkChipColors()
                        )
                        groups.forEach { g ->
                            FilterChip(
                                selected = selectedGroup?.id == g.id,
                                onClick = {
                                    selectedGroup = g
                                    if (name.isBlank()) name = g.name
                                },
                                label = { Text(g.name) },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val g = selectedGroup
                    onConfirm(
                        TournamentTeam(
                            name = name.trim(),
                            poolLabel = pool.trim(),
                            groupId = g?.id.orEmpty(),
                            groupName = g?.name.orEmpty(),
                            coachUid = g?.coachUid.orEmpty(),
                            coachName = g?.coachName.orEmpty()
                        )
                    )
                },
                enabled = name.trim().length >= 2,
                modifier = Modifier.testTag("team_confirm_btn")
            ) { Text("Inscribir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}

@Composable
private fun RecordMatchResultDialog(
    match: TournamentMatch,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long, String) -> Unit
) {
    var homeText by remember { mutableStateOf(match.homeScore.toString()) }
    var awayText by remember { mutableStateOf(match.awayScore.toString()) }
    var notes by remember { mutableStateOf(match.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Registrar resultado", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${match.homeTeamName} vs ${match.awayTeamName}", color = GoldAccent, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = homeText,
                        onValueChange = { homeText = it.filter(Char::isDigit).take(3) },
                        label = { Text(match.homeTeamName.take(12)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f).testTag("match_home_score_input")
                    )
                    OutlinedTextField(
                        value = awayText,
                        onValueChange = { awayText = it.filter(Char::isDigit).take(3) },
                        label = { Text(match.awayTeamName.take(12)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f).testTag("match_away_score_input")
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(400) },
                    label = { Text("Observaciones (opcional)") },
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Los resultados se guardan de forma atómica con control de concurrencia y auditoría.",
                    color = WelcomeTextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val h = homeText.toLongOrNull() ?: 0L
                    val a = awayText.toLongOrNull() ?: 0L
                    onConfirm(h, a, notes)
                },
                modifier = Modifier.testTag("match_result_confirm_btn")
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}
