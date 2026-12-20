package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.Category
import com.example.model.Discipline
import com.example.model.Tournament
import com.example.model.TournamentFormat
import com.example.model.TournamentMatch
import com.example.model.TournamentStatus
import com.example.model.TournamentTeam
import com.example.model.TrainingGroup
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.LimaTime

@Composable
fun TournamentsScreen(
    tournaments: List<Tournament>,
    selectedTournamentId: String,
    selectedTeams: List<TournamentTeam>,
    selectedMatches: List<TournamentMatch>,
    disciplines: List<Discipline>,
    categories: List<Category>,
    groups: List<TrainingGroup>,
    isAdmin: Boolean,
    coachedGroupIds: Set<String>,
    busy: Boolean,
    onSelectTournament: (String) -> Unit,
    onSaveTournament: (Tournament) -> Unit,
    onRegisterTeam: (Tournament, TournamentTeam, List<TournamentTeam>) -> Unit,
    onDeleteTeam: (String) -> Unit,
    onGenerateFixture: (Tournament, List<TournamentTeam>, List<TournamentMatch>) -> Unit,
    onRecordResult: (TournamentMatch, Long, Long, String) -> Unit,
    onBack: (() -> Unit)? = null
) {
    var editingTournament by remember { mutableStateOf<Tournament?>(null) }
    var filterStatus by remember { mutableStateOf<TournamentStatus?>(null) }
    val selected = remember(tournaments, selectedTournamentId) {
        tournaments.firstOrNull { it.id == selectedTournamentId }
    }

    if (selected != null) {
        TournamentDetailView(
            tournament = selected,
            teams = selectedTeams,
            matches = selectedMatches,
            groups = groups,
            isAdmin = isAdmin,
            coachedGroupIds = coachedGroupIds,
            busy = busy,
            onBack = { onSelectTournament("") },
            onRegisterTeam = { team -> onRegisterTeam(selected, team, selectedTeams) },
            onDeleteTeam = onDeleteTeam,
            onGenerateFixture = { onGenerateFixture(selected, selectedTeams, selectedMatches) },
            onRecordResult = onRecordResult,
            onEditTournament = if (isAdmin) { { editingTournament = selected } } else null
        )
    } else {
        if (onBack != null) BackHandler(onBack = onBack)
        val filtered = remember(tournaments, filterStatus) {
            if (filterStatus == null) tournaments else tournaments.filter { it.parsedStatus == filterStatus }
        }
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                SalDarkTopBar(
                    title = "Torneos y Competiciones",
                    subtitle = "Eliminación, liga, grupos y tablas automáticas",
                    onBack = onBack,
                    backTag = "tournaments_back_button"
                )
            },
            floatingActionButton = {
                if (isAdmin) {
                    FloatingActionButton(
                        onClick = {
                            editingTournament = Tournament(
                                seasonLabel = LimaTime.todayDateStr().take(4),
                                startDate = LimaTime.todayDateStr(),
                                disciplineId = disciplines.firstOrNull()?.id.orEmpty(),
                                disciplineName = disciplines.firstOrNull()?.name.orEmpty()
                            )
                        },
                        containerColor = WelcomeElectricViolet,
                        contentColor = WelcomeTextPrimary,
                        modifier = Modifier.testTag("tournaments_create_fab")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Crear torneo")
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(salDarkBackgroundBrush())
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = filterStatus == null,
                                onClick = { filterStatus = null },
                                label = { Text("Todos (${tournaments.size})") },
                                colors = salDarkChipColors()
                            )
                            TournamentStatus.entries.forEach { st ->
                                if (!isAdmin && st == TournamentStatus.DRAFT) return@forEach
                                FilterChip(
                                    selected = filterStatus == st,
                                    onClick = { filterStatus = if (filterStatus == st) null else st },
                                    label = { Text(st.spanishLabel) },
                                    colors = salDarkChipColors()
                                )
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            SalEmptyStateCard(
                                icon = Icons.Default.EmojiEvents,
                                title = "No hay torneos disponibles",
                                subtitle = if (isAdmin) "Pulsa + para crear el primer torneo oficial de la academia."
                                else "Cuando administración publique un torneo aparecerá aquí."
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { t ->
                            SalDarkCard(
                                modifier = Modifier
                                    .clickable { onSelectTournament(t.id) }
                                    .testTag("tournament_card_${t.id}"),
                                accentColor = GoldAccent.copy(alpha = 0.35f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        t.name,
                                        color = WelcomeTextPrimary,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    SalStatusPill(t.parsedStatus.spanishLabel, GoldAccent)
                                }
                                Text(
                                    listOfNotNull(
                                        t.disciplineName.takeIf { it.isNotBlank() },
                                        t.categoryName.takeIf { it.isNotBlank() },
                                        t.parsedFormat.spanishLabel
                                    ).joinToString(" · "),
                                    color = WelcomeTextSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (t.startDate.isNotBlank()) {
                                        SalStatusPill(
                                            if (t.endDate.isNotBlank()) "${t.startDate} → ${t.endDate}" else t.startDate,
                                            WelcomeElectricBlue
                                        )
                                    }
                                    if (t.publicVisible) {
                                        SalStatusPill("Público", WelcomeElectricCyan)
                                    }
                                }
                                if (t.venue.isNotBlank()) {
                                    Text("Sede: ${t.venue}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val draft = editingTournament
    if (draft != null && isAdmin) {
        TournamentEditorDialog(
            initial = draft,
            disciplines = disciplines,
            categories = categories,
            onDismiss = { editingTournament = null },
            onConfirm = { saved ->
                onSaveTournament(saved)
                editingTournament = null
            }
        )
    }
}

@Composable
private fun TournamentEditorDialog(
    initial: Tournament,
    disciplines: List<Discipline>,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onConfirm: (Tournament) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var season by remember { mutableStateOf(initial.seasonLabel) }
    var venue by remember { mutableStateOf(initial.venue) }
    var startDate by remember { mutableStateOf(initial.startDate) }
    var endDate by remember { mutableStateOf(initial.endDate) }
    var description by remember { mutableStateOf(initial.description) }
    var format by remember { mutableStateOf(initial.parsedFormat) }
    var status by remember { mutableStateOf(initial.parsedStatus) }
    var disciplineId by remember { mutableStateOf(initial.disciplineId.ifBlank { disciplines.firstOrNull()?.id.orEmpty() }) }
    var categoryId by remember { mutableStateOf(initial.categoryId) }
    var publicVisible by remember { mutableStateOf(initial.publicVisible) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text(if (initial.id.isBlank()) "Nuevo torneo" else "Editar torneo", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(140) },
                    label = { Text("Nombre del torneo") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("tournament_name_input")
                )
                Text("Disciplina", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    disciplines.forEach { d ->
                        FilterChip(
                            selected = disciplineId == d.id,
                            onClick = { disciplineId = d.id },
                            label = { Text(d.name) },
                            colors = salDarkChipColors()
                        )
                    }
                }
                if (categories.isNotEmpty()) {
                    Text("Categoría (opcional)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = categoryId.isBlank(), onClick = { categoryId = "" }, label = { Text("Abierta") }, colors = salDarkChipColors())
                        categories.forEach { c ->
                            FilterChip(selected = categoryId == c.id, onClick = { categoryId = c.id }, label = { Text(c.name) }, colors = salDarkChipColors())
                        }
                    }
                }
                Text("Formato", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TournamentFormat.entries.forEach { f ->
                        FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.spanishLabel) }, colors = salDarkChipColors())
                    }
                }
                Text("Estado", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TournamentStatus.entries.forEach { s ->
                        FilterChip(
                            selected = status == s,
                            onClick = {
                                status = s
                                if (s == TournamentStatus.DRAFT) publicVisible = false
                            },
                            label = { Text(s.spanishLabel) },
                            colors = salDarkChipColors()
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = startDate, onValueChange = { startDate = it.take(10) }, label = { Text("Inicio (YYYY-MM-DD)") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = endDate, onValueChange = { endDate = it.take(10) }, label = { Text("Fin (YYYY-MM-DD)") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = season, onValueChange = { season = it.take(24) }, label = { Text("Temporada") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = venue, onValueChange = { venue = it.take(160) }, label = { Text("Sede") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = description, onValueChange = { description = it.take(800) }, label = { Text("Descripción") }, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Visible en sitio público (solo no-borrador)", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(
                        checked = publicVisible && status != TournamentStatus.DRAFT,
                        enabled = status != TournamentStatus.DRAFT,
                        onCheckedChange = { publicVisible = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val discName = disciplines.firstOrNull { it.id == disciplineId }?.name.orEmpty()
                    val catName = categories.firstOrNull { it.id == categoryId }?.name.orEmpty()
                    onConfirm(
                        initial.copy(
                            name = name.trim(),
                            disciplineId = disciplineId,
                            disciplineName = discName,
                            categoryId = categoryId,
                            categoryName = catName,
                            seasonLabel = season.trim(),
                            venue = venue.trim(),
                            startDate = startDate.trim(),
                            endDate = endDate.trim(),
                            description = description.trim(),
                            format = format.name,
                            status = status.name,
                            publicVisible = publicVisible && status != TournamentStatus.DRAFT
                        )
                    )
                },
                enabled = name.trim().length >= 3 && disciplineId.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.testTag("tournament_save_confirm_btn")
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}
