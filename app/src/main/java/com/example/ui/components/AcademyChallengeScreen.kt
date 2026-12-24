package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AcademyChallenge
import com.example.model.ChallengeParticipation
import com.example.model.ChallengeScope
import com.example.model.ChallengeStatus
import com.example.model.Discipline
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.EngagementEngine
import com.example.util.LimaTime
import com.example.viewmodel.EngagementCoordinator

/**
 * Phase 6: Academy Challenge screen — safe, constructive individual/group formative goals.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AcademyChallengeScreen(
    role: UserRole,
    coordinator: EngagementCoordinator,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    students: List<StudentProfile> = emptyList(),
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val canManage = role.isAdminAccess || role == UserRole.TEACHER
    val state by coordinator.challengesState.collectAsStateWithLifecycle()
    val participationsState by coordinator.participationsState.collectAsStateWithLifecycle()
    val participations = (participationsState as? UiState.Success)?.data.orEmpty()
    val busy by coordinator.busy.collectAsStateWithLifecycle()

    var statusFilter by remember { mutableStateOf<ChallengeStatus?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var editingProgress by remember { mutableStateOf<AcademyChallenge?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Academy Challenge",
                subtitle = "Retos formativos individuales y grupales",
                onBack = onBack,
                backTag = "challenges_back_button"
            )
        },
        floatingActionButton = {
            if (canManage) {
                FloatingActionButton(
                    onClick = { showCreate = true },
                    containerColor = WelcomeElectricViolet,
                    contentColor = WelcomeTextPrimary,
                    modifier = Modifier.testTag("challenges_add_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Crear reto")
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 860.dp)
            ) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = statusFilter == null,
                            onClick = { statusFilter = null },
                            label = { Text("Todos") },
                            colors = salDarkChipColors(),
                            modifier = Modifier.testTag("challenges_filter_all")
                        )
                    }
                    items(ChallengeStatus.entries) { st ->
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = if (statusFilter == st) null else st },
                            label = { Text(st.spanishLabel) },
                            colors = salDarkChipColors(),
                            modifier = Modifier.testTag("challenges_filter_${st.name.lowercase()}")
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        SalInfoBanner(
                            icon = Icons.Default.Shield,
                            title = "Entorno formativo seguro para menores",
                            body = "Solo se permiten metas saludables de asistencia, constancia y técnica. Se prohíben retos de dieta extrema, pérdida de peso o privación de descanso.",
                            accent = Color(0xFF22C55E)
                        )
                    }

                    when (val s = state) {
                        is UiState.Loading -> item {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = WelcomeElectricCyan)
                            }
                        }
                        is UiState.Error -> item {
                            SalEmptyStateCard(Icons.Default.Flag, "Error al cargar retos", s.message)
                        }
                        is UiState.Success -> {
                            val itemsList = s.data.filter { statusFilter == null || it.parsedStatus == statusFilter }
                            if (itemsList.isEmpty()) {
                                item {
                                    SalEmptyStateCard(
                                        icon = Icons.Default.Flag,
                                        title = "Sin retos en esta vista",
                                        subtitle = if (canManage) "Crea un nuevo reto formativo con el botón +." else "Cuando la academia publique retos aparecerán aquí."
                                    )
                                }
                            } else {
                                items(itemsList, key = { it.id }) { ch ->
                                    val accent = when (ch.parsedStatus) {
                                        ChallengeStatus.ACTIVE -> WelcomeElectricCyan
                                        ChallengeStatus.COMPLETED -> Color(0xFF22C55E)
                                        ChallengeStatus.CANCELLED -> SportRed
                                    }
                                    SalDarkCard(accentColor = accent.copy(alpha = 0.5f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = ch.title,
                                                color = WelcomeTextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleSmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            SalStatusPill(text = ch.parsedStatus.spanishLabel, accent = accent)
                                        }
                                        if (ch.description.isNotBlank()) {
                                            Text(ch.description, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                        }
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            SalStatusPill(text = ch.parsedScope.spanishLabel, accent = WelcomeElectricBlue)
                                            if (ch.groupName.isNotBlank()) SalStatusPill(text = ch.groupName, accent = WelcomeElectricViolet)
                                            if (ch.rewardTitle.isNotBlank()) SalStatusPill(text = "Premio: ${ch.rewardTitle}", accent = GoldAccent)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(ch.targetMetric, color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                                            Text(
                                                text = "${"%.0f".format(ch.currentValue)} / ${"%.0f".format(ch.targetValue)} ${ch.unitLabel} (${(ch.progressFraction * 100).toInt()}%)",
                                                color = WelcomeTextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { ch.progressFraction },
                                            modifier = Modifier.fillMaxWidth().height(10.dp),
                                            color = accent,
                                            trackColor = WelcomeSurfaceElevated
                                        )
                                        Text(
                                            text = "Vigencia: ${ch.startDate.ifBlank { "—" }} a ${ch.endDate.ifBlank { "—" }}",
                                            color = WelcomeTextMuted,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        if (canManage) {
                                            OutlinedButton(
                                                onClick = { editingProgress = ch },
                                                enabled = !busy,
                                                modifier = Modifier.testTag("challenge_update_${ch.id}")
                                            ) {
                                                Text("Actualizar avance / estado", color = WelcomeElectricCyan)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateChallengeDialog(
            groups = groups,
            disciplines = disciplines,
            isAdmin = role.isAdminAccess,
            busy = busy,
            onDismiss = { showCreate = false },
            onSave = { challenge ->
                coordinator.saveChallenge(challenge) { showCreate = false }
            }
        )
    }

    editingProgress?.let { target ->
        val challengeParticipations = participations.filter { it.challengeId == target.id }
        val groupStudents = if (target.groupId.isNotBlank()) {
            students.filter { it.groupId == target.groupId }
        } else {
            students
        }
        UpdateChallengeProgressDialog(
            challenge = target,
            participations = challengeParticipations,
            students = groupStudents,
            busy = busy,
            onDismiss = { editingProgress = null },
            onSave = { studentUid, newVal, newStatus ->
                coordinator.updateChallengeProgress(target.id, studentUid, newVal, newStatus)
                editingProgress = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateChallengeDialog(
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    isAdmin: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (AcademyChallenge) -> Unit
) {
    val today = remember { LimaTime.todayDateStr() }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf(ChallengeScope.GROUP) }
    var selectedGroup by remember { mutableStateOf(if (isAdmin) null else groups.firstOrNull()) }
    var metric by remember { mutableStateOf("Sesiones asistidas") }
    var targetValue by remember { mutableStateOf("12") }
    var unitLabel by remember { mutableStateOf("sesiones") }
    var reward by remember { mutableStateOf("Insignia de constancia") }
    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Nuevo reto Academy Challenge", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("Título del reto *") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("challenge_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it; error = null },
                    label = { Text("Descripción") },
                    minLines = 2,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Alcance", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChallengeScope.entries.forEach { s ->
                        FilterChip(
                            selected = scope == s,
                            onClick = { scope = s },
                            label = { Text(s.spanishLabel) },
                            colors = salDarkChipColors()
                        )
                    }
                }
                Text("Grupo", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isAdmin) {
                        item {
                            FilterChip(
                                selected = selectedGroup == null,
                                onClick = { selectedGroup = null },
                                label = { Text("Toda la academia") },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                    items(groups, key = { it.id }) { g ->
                        FilterChip(
                            selected = selectedGroup?.id == g.id,
                            onClick = { selectedGroup = g },
                            label = { Text(g.name) },
                            colors = salDarkChipColors()
                        )
                    }
                }
                OutlinedTextField(
                    value = metric,
                    onValueChange = { metric = it; error = null },
                    label = { Text("Métrica objetivo *") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetValue,
                        onValueChange = { targetValue = it; error = null },
                        label = { Text("Meta *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unitLabel,
                        onValueChange = { unitLabel = it },
                        label = { Text("Unidad") },
                        singleLine = true,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = reward,
                    onValueChange = { reward = it; error = null },
                    label = { Text("Reconocimiento simbólico") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = { startDate = it },
                        label = { Text("Inicio (YYYY-MM-DD)") },
                        singleLine = true,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endDate,
                        onValueChange = { endDate = it },
                        label = { Text("Fin (YYYY-MM-DD)") },
                        singleLine = true,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (error != null) Text(error!!, color = SportRed, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    val parsedTarget = targetValue.trim().toDoubleOrNull() ?: 0.0
                    val grp = selectedGroup
                    if (!isAdmin && grp == null) {
                        error = "Debes asignar el reto a uno de tus grupos."
                        return@Button
                    }
                    val disc = disciplines.firstOrNull { it.id == grp?.disciplineId }
                    val candidate = AcademyChallenge(
                        title = title.trim(),
                        description = description.trim(),
                        scope = scope.name,
                        status = ChallengeStatus.ACTIVE.name,
                        disciplineId = disc?.id.orEmpty(),
                        disciplineName = disc?.name.orEmpty(),
                        groupId = grp?.id.orEmpty(),
                        groupName = grp?.name.orEmpty(),
                        targetMetric = metric.trim().ifBlank { "Sesiones asistidas" },
                        targetValue = parsedTarget,
                        currentValue = 0.0,
                        unitLabel = unitLabel.trim().ifBlank { "uds" },
                        startDate = startDate.trim(),
                        endDate = endDate.trim(),
                        rewardTitle = reward.trim(),
                        coachUid = grp?.coachUid.orEmpty()
                    )
                    val err = EngagementEngine.validateChallenge(candidate)
                    if (err != null) {
                        error = err
                        return@Button
                    }
                    onSave(candidate)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.testTag("challenge_save_button")
            ) {
                Text("Guardar reto")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateChallengeProgressDialog(
    challenge: AcademyChallenge,
    participations: List<ChallengeParticipation>,
    students: List<StudentProfile>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (studentUid: String, newVal: Double, status: ChallengeStatus) -> Unit
) {
    val studentNameByUid = remember(students) {
        students.associate { it.userId to it.fullName.ifBlank { it.userId } }
    }
    val participantOptions = remember(participations, studentNameByUid) {
        participations.distinctBy { it.studentUid }.map { part ->
            val label = studentNameByUid[part.studentUid].orEmpty().ifBlank { part.studentUid }
            val stateLabel = if (part.completed) "Verificado" else "${part.progressValue.toInt()}%"
            part.studentUid to "$label ($stateLabel)"
        }
    }
    var selectedStudentUid by remember(challenge.id, participantOptions) {
        mutableStateOf(participantOptions.firstOrNull()?.first.orEmpty())
    }
    var valueText by remember { mutableStateOf(challenge.currentValue.toInt().toString()) }
    var status by remember { mutableStateOf(challenge.parsedStatus) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Actualizar avance", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(challenge.title, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = "Alumno participante a revisar *",
                    color = WelcomeTextSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
                if (participantOptions.isEmpty()) {
                    Text(
                        text = "Ningún alumno ha registrado participación en este reto todavía.",
                        color = SportRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("challenge_no_participants_notice")
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        participantOptions.forEach { (uidOpt, label) ->
                            FilterChip(
                                selected = selectedStudentUid == uidOpt,
                                onClick = { selectedStudentUid = uidOpt },
                                label = { Text(label) },
                                colors = salDarkChipColors(),
                                modifier = Modifier.testTag("challenge_participant_$uidOpt")
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text("Valor actual (${challenge.unitLabel})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("challenge_progress_input")
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChallengeStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st.spanishLabel) },
                            colors = salDarkChipColors()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && selectedStudentUid.isNotBlank(),
                onClick = {
                    val v = valueText.trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: challenge.currentValue
                    val autoStatus = if (status == ChallengeStatus.ACTIVE && v >= challenge.targetValue) {
                        ChallengeStatus.COMPLETED
                    } else status
                    onSave(selectedStudentUid, v, autoStatus)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.testTag("challenge_progress_save")
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) }
        }
    )
}
