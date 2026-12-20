package com.example.ui.teacher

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Sports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import com.example.model.CallUpStatus
import com.example.model.Discipline
import com.example.model.LineupSlot
import com.example.model.LineupStatus
import com.example.model.StudentProfile
import com.example.model.TeamCallUp
import com.example.model.TeamLineup
import com.example.model.TrainingGroup
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.components.SalEmptyStateCard
import com.example.ui.components.SalStatusPill
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.components.salDarkChipColors
import com.example.ui.components.salDarkFieldColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.LimaTime
import com.example.util.LineupEngine

@Composable
fun TeamManagementScreen(
    callUps: List<TeamCallUp>,
    lineups: List<TeamLineup>,
    groups: List<TrainingGroup>,
    students: List<StudentProfile>,
    disciplines: List<Discipline>,
    canManage: Boolean,
    busy: Boolean,
    onSaveCallUp: (TeamCallUp, TrainingGroup?) -> Unit,
    onUpdateCallUpStatus: (TeamCallUp, CallUpStatus) -> Unit,
    onSaveLineup: (TeamLineup, TrainingGroup?) -> Unit,
    onPublishLineup: (TeamLineup) -> Unit,
    onDeleteDraft: (String, String) -> Unit,
    onBack: (() -> Unit)? = null
) {
    if (onBack != null) BackHandler(onBack = onBack)
    var tabIndex by remember { mutableIntStateOf(0) }
    var selectedGroupId by remember(groups) { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
    var showCallUpDialog by remember { mutableStateOf(false) }
    var showLineupDialog by remember { mutableStateOf(false) }
    val selectedGroup = remember(groups, selectedGroupId) { groups.firstOrNull { it.id == selectedGroupId } }
    val groupStudents = remember(students, selectedGroup) {
        if (selectedGroup == null) emptyList()
        else students.filter { it.userId in selectedGroup.studentUids && it.status == "ACTIVE" }
    }
    val disciplineName = remember(disciplines, selectedGroup) {
        disciplines.firstOrNull { it.id == selectedGroup?.disciplineId }?.name.orEmpty()
    }
    val tabs = if (canManage) listOf("Convocatorias", "Alineaciones", "Equipos internos") else listOf("Convocatorias", "Alineaciones")

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            SalDarkTopBar(
                title = "Alineaciones y Convocatorias",
                subtitle = if (canManage) "Titulares, suplentes y listas oficiales por grupo" else "Solo convocatorias y alineaciones publicadas",
                onBack = onBack,
                backTag = "team_mgmt_back_btn"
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
            Column(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
                if (canManage && groups.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        groups.forEach { g ->
                            FilterChip(
                                selected = g.id == selectedGroupId,
                                onClick = { selectedGroupId = g.id },
                                label = { Text(g.name) },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                }
                TabRow(
                    selectedTabIndex = tabIndex.coerceIn(0, tabs.lastIndex),
                    containerColor = WelcomeMidnightNavy,
                    contentColor = WelcomeElectricVioletBright
                ) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = tabIndex == idx,
                            onClick = { tabIndex = idx },
                            modifier = Modifier.testTag("team_mgmt_tab_$idx"),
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
                    0 -> CallUpsTab(
                        callUps = if (canManage && selectedGroupId.isNotBlank()) callUps.filter { it.groupId == selectedGroupId } else callUps,
                        canManage = canManage && selectedGroup != null,
                        busy = busy,
                        onCreate = { showCallUpDialog = true },
                        onPublish = { onUpdateCallUpStatus(it, CallUpStatus.PUBLISHED) },
                        onConfirm = { onUpdateCallUpStatus(it, CallUpStatus.CONFIRMED) },
                        onComplete = { onUpdateCallUpStatus(it, CallUpStatus.COMPLETED) },
                        onCancel = { onUpdateCallUpStatus(it, CallUpStatus.CANCELLED) },
                        onDelete = { onDeleteDraft("teamCallUps", it.id) }
                    )
                    1 -> LineupsTab(
                        lineups = if (canManage && selectedGroupId.isNotBlank()) lineups.filter { it.groupId == selectedGroupId } else lineups,
                        canManage = canManage && selectedGroup != null,
                        busy = busy,
                        onCreate = { showLineupDialog = true },
                        onPublish = onPublishLineup,
                        onDelete = { onDeleteDraft("teamLineups", it.id) }
                    )
                    else -> InternalSquadsTab(groupStudents = groupStudents)
                }
            }
        }
    }

    if (showCallUpDialog && selectedGroup != null && canManage) {
        CreateCallUpDialog(
            group = selectedGroup,
            students = groupStudents,
            onDismiss = { showCallUpDialog = false },
            onConfirm = { callUp ->
                onSaveCallUp(callUp, selectedGroup)
                showCallUpDialog = false
            }
        )
    }
    if (showLineupDialog && selectedGroup != null && canManage) {
        CreateLineupDialog(
            group = selectedGroup,
            students = groupStudents,
            disciplineName = disciplineName,
            onDismiss = { showLineupDialog = false },
            onConfirm = { lineup ->
                onSaveLineup(lineup, selectedGroup)
                showLineupDialog = false
            }
        )
    }
}

@Composable
private fun CallUpsTab(
    callUps: List<TeamCallUp>,
    canManage: Boolean,
    busy: Boolean,
    onCreate: () -> Unit,
    onPublish: (TeamCallUp) -> Unit,
    onConfirm: (TeamCallUp) -> Unit,
    onComplete: (TeamCallUp) -> Unit,
    onCancel: (TeamCallUp) -> Unit,
    onDelete: (TeamCallUp) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (canManage) {
            item {
                Button(
                    onClick = onCreate,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("create_callup_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text("Nueva convocatoria")
                }
            }
        }
        if (callUps.isEmpty()) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.Campaign,
                    title = "Sin convocatorias",
                    subtitle = if (canManage) "Crea una lista de convocados para tu próximo partido o amistoso."
                    else "Aún no tienes convocatorias publicadas."
                )
            }
        } else {
            items(callUps, key = { it.id }) { c ->
                SalDarkCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(c.title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        SalStatusPill(
                            c.parsedStatus.spanishLabel,
                            when (c.parsedStatus) {
                                CallUpStatus.PUBLISHED -> GoldAccent
                                CallUpStatus.CONFIRMED -> WelcomeElectricCyan
                                CallUpStatus.COMPLETED -> WelcomeElectricVioletBright
                                CallUpStatus.CANCELLED -> SportRed
                                CallUpStatus.DRAFT -> WelcomeElectricBlue
                            }
                        )
                    }
                    Text(
                        listOfNotNull(c.groupName.takeIf { it.isNotBlank() }, c.eventDate.takeIf { it.isNotBlank() }, c.eventTime.takeIf { it.isNotBlank() }, c.venue.takeIf { it.isNotBlank() }).joinToString(" · "),
                        color = WelcomeTextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Convocados (${c.participantUids.size}): ${c.participantNames.joinToString(", ")}", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                    if (canManage && c.parsedStatus == CallUpStatus.DRAFT) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onPublish(c) }, enabled = !busy, modifier = Modifier.testTag("publish_callup_${c.id}")) {
                                Icon(Icons.Default.Publish, contentDescription = null)
                                Spacer(Modifier.padding(horizontal = 2.dp))
                                Text("Publicar")
                            }
                            IconButton(onClick = { onDelete(c) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar borrador", tint = SportRed)
                            }
                        }
                    } else if (canManage && c.parsedStatus == CallUpStatus.PUBLISHED) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onConfirm(c) }, enabled = !busy) {
                                Text("Confirmar", color = WelcomeElectricCyan)
                            }
                            OutlinedButton(onClick = { onCancel(c) }, enabled = !busy) {
                                Text("Cancelar", color = SportRed)
                            }
                        }
                    } else if (canManage && c.parsedStatus == CallUpStatus.CONFIRMED) {
                        OutlinedButton(onClick = { onComplete(c) }, enabled = !busy) {
                            Text("Marcar finalizada", color = WelcomeElectricVioletBright)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LineupsTab(
    lineups: List<TeamLineup>,
    canManage: Boolean,
    busy: Boolean,
    onCreate: () -> Unit,
    onPublish: (TeamLineup) -> Unit,
    onDelete: (TeamLineup) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (canManage) {
            item {
                Button(
                    onClick = onCreate,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("create_lineup_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text("Nueva alineación")
                }
            }
        }
        if (lineups.isEmpty()) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.Sports,
                    title = "Sin alineaciones",
                    subtitle = if (canManage) "Define titulares, posiciones y suplentes sin duplicados."
                    else "Aún no hay alineaciones publicadas."
                )
            }
        } else {
            items(lineups, key = { it.id }) { l ->
                SalDarkCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(l.title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        SalStatusPill(l.parsedStatus.spanishLabel, if (l.parsedStatus == LineupStatus.PUBLISHED) GoldAccent else WelcomeElectricBlue)
                    }
                    if (l.formationLabel.isNotBlank()) {
                        Text("Formación: ${l.formationLabel} · ${l.groupName}", color = WelcomeElectricCyan, style = MaterialTheme.typography.labelMedium)
                    }
                    Text("Titulares (${l.starters.size}/${l.maxStarters})", color = GoldAccent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    l.starters.forEach { s ->
                        Text("• ${s.studentName} — ${s.position.ifBlank { "Titular" }}${if (s.jerseyNumber.isNotBlank()) " #${s.jerseyNumber}" else ""}", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                    }
                    if (l.substitutes.isNotEmpty()) {
                        Text("Suplentes (${l.substitutes.size})", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        l.substitutes.forEach { s ->
                            Text("• ${s.studentName} — ${s.position.ifBlank { "Suplente" }}", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (canManage && l.parsedStatus == LineupStatus.DRAFT) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onPublish(l) }, enabled = !busy, modifier = Modifier.testTag("publish_lineup_${l.id}")) {
                                Text("Publicar")
                            }
                            IconButton(onClick = { onDelete(l) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Eliminar borrador", tint = SportRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InternalSquadsTab(groupStudents: List<StudentProfile>) {
    val split = remember(groupStudents) { LineupEngine.splitIntoInternalSquads(groupStudents) }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (groupStudents.size < 2) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.Groups,
                    title = "Se necesitan al menos 2 alumnos",
                    subtitle = "Selecciona un grupo con deportistas activos para armar equipos internos equilibrados."
                )
            }
        } else {
            item {
                SalDarkCard(accentColor = WelcomeElectricViolet.copy(alpha = 0.5f)) {
                    Text("Equipo A — Violeta (${split.squadA.size})", color = WelcomeElectricVioletBright, fontWeight = FontWeight.Bold)
                    split.squadA.forEach { Text("• ${it.fullName}", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall) }
                }
            }
            item {
                SalDarkCard(accentColor = WelcomeElectricBlue.copy(alpha = 0.5f)) {
                    Text("Equipo B — Azul (${split.squadB.size})", color = WelcomeElectricCyan, fontWeight = FontWeight.Bold)
                    split.squadB.forEach { Text("• ${it.fullName}", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}

@Composable
private fun CreateCallUpDialog(
    group: TrainingGroup,
    students: List<StudentProfile>,
    onDismiss: () -> Unit,
    onConfirm: (TeamCallUp) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var eventDate by remember { mutableStateOf(LimaTime.todayDateStr()) }
    var eventTime by remember { mutableStateOf("16:00") }
    var venue by remember { mutableStateOf(group.facilityName) }
    var notes by remember { mutableStateOf("") }
    var selectedUids by remember { mutableStateOf(students.map { it.userId }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Nueva convocatoria", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it.take(140) }, label = { Text("Título (ej. Amistoso vs Club X)") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth().testTag("callup_title_input"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = eventDate, onValueChange = { eventDate = it.take(10) }, label = { Text("Fecha") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = eventTime, onValueChange = { eventTime = it.take(16) }, label = { Text("Hora") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = venue, onValueChange = { venue = it.take(160) }, label = { Text("Sede / Cancha") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it.take(600) }, label = { Text("Indicaciones") }, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                Text("Deportistas (${selectedUids.size}/${students.size})", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                students.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = s.userId in selectedUids,
                            onCheckedChange = { checked ->
                                selectedUids = if (checked) selectedUids + s.userId else selectedUids - s.userId
                            }
                        )
                        Text(s.fullName, color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = students.filter { it.userId in selectedUids }
                    onConfirm(
                        TeamCallUp(
                            title = title.trim(),
                            groupId = group.id,
                            groupName = group.name,
                            disciplineId = group.disciplineId,
                            coachUid = group.coachUid,
                            coachName = group.coachName,
                            eventDate = eventDate.trim(),
                            eventTime = eventTime.trim(),
                            venue = venue.trim(),
                            notes = notes.trim(),
                            participantUids = chosen.map { it.userId },
                            participantNames = chosen.map { it.fullName },
                            status = CallUpStatus.DRAFT.name
                        )
                    )
                },
                enabled = title.trim().length >= 3 && selectedUids.isNotEmpty(),
                modifier = Modifier.testTag("callup_save_btn")
            ) { Text("Guardar borrador") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}

@Composable
private fun CreateLineupDialog(
    group: TrainingGroup,
    students: List<StudentProfile>,
    disciplineName: String,
    onDismiss: () -> Unit,
    onConfirm: (TeamLineup) -> Unit
) {
    val maxStarters = remember(disciplineName) { LineupEngine.defaultMaxStarters(disciplineName) }
    val positions = remember(disciplineName) { LineupEngine.positionsForDiscipline(disciplineName) }
    var title by remember { mutableStateOf("") }
    var formation by remember { mutableStateOf("") }
    var slots by remember(students) {
        mutableStateOf(
            students.mapIndexed { idx, s ->
                LineupSlot(
                    studentUid = s.userId,
                    studentName = s.fullName,
                    position = positions.getOrElse(idx) { "Polifuncional" },
                    isStarter = idx < maxStarters.toInt()
                )
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Nueva alineación", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it.take(140) }, label = { Text("Título de alineación") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth().testTag("lineup_title_input"))
                OutlinedTextField(value = formation, onValueChange = { formation = it.take(40) }, label = { Text("Formación opcional (ej. 1-2-2)") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                Text("Titulares seleccionados: ${slots.count { it.isStarter }}/$maxStarters", color = GoldAccent, style = MaterialTheme.typography.labelMedium)
                slots.forEach { slot ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(slot.studentName, color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(slot.position, color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                        }
                        FilterChip(
                            selected = slot.isStarter,
                            onClick = { slots = LineupEngine.toggleStarter(slots, slot.studentUid, maxStarters) },
                            label = { Text(if (slot.isStarter) "Titular" else "Suplente") },
                            colors = salDarkChipColors()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        TeamLineup(
                            title = title.trim(),
                            groupId = group.id,
                            groupName = group.name,
                            disciplineId = group.disciplineId,
                            coachUid = group.coachUid,
                            coachName = group.coachName,
                            formationLabel = formation.trim(),
                            maxStarters = maxStarters,
                            slots = slots,
                            status = LineupStatus.DRAFT.name
                        )
                    )
                },
                enabled = title.trim().length >= 3 && slots.any { it.isStarter },
                modifier = Modifier.testTag("lineup_save_btn")
            ) { Text("Guardar borrador") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}
