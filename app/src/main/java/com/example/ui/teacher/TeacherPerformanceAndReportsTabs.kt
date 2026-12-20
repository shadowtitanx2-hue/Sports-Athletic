package com.example.ui.teacher

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SportsAnalyticsCalculator
import com.example.model.AcademySettings
import com.example.model.AttendanceStatus
import com.example.model.IncidentSeverity
import com.example.model.IncidentStatus
import com.example.model.SportEvaluation
import com.example.model.SportIncident
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.UiState
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EvaluationEvolutionChart
import com.example.ui.components.SportsTopsSection
import com.example.ui.components.StatusBadge
import com.example.ui.components.TrainingPlanStatusBadge
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.ExportReportSpec
import com.example.util.LimaTime
import com.example.util.ReportExportHelper
import com.example.viewmodel.AcademySessionViewModel
import kotlin.math.roundToInt

@Composable
fun TeacherTrainingPlansSection(
    vm: AcademySessionViewModel,
    onOpenFullPlanner: (() -> Unit)? = null
) {
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val plans = (vm.expansion.trainingPlansState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var selectedGroupId by remember { mutableStateOf("ALL") }
    var editingPlan by remember { mutableStateOf<TrainingPlan?>(null) }
    var showCreate by remember { mutableStateOf(false) }

    val filteredPlans = remember(plans, selectedGroupId) {
        plans.filter { !it.isTemplate && (selectedGroupId == "ALL" || it.groupId == selectedGroupId) }
            .sortedByDescending { it.planDate }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Planificación de Entrenamientos", style = MaterialTheme.typography.titleLarge)
            }
            if (groups.isNotEmpty()) {
                Button(
                    onClick = { showCreate = true },
                    modifier = Modifier.height(48.dp).testTag("teacher_new_plan_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Nuevo")
                }
            }
        }

        if (onOpenFullPlanner != null) {
            OutlinedButton(
                onClick = onOpenFullPlanner,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("teacher_open_full_planner_button")
            ) {
                Icon(Icons.Default.FitnessCenter, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.training_planner_open_full))
            }
        }

        if (groups.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedGroupId == "ALL",
                    onClick = { selectedGroupId = "ALL" },
                    label = { Text("Todos") }
                )
                groups.forEach { g ->
                    FilterChip(
                        selected = selectedGroupId == g.id,
                        onClick = { selectedGroupId = g.id },
                        label = { Text(g.name) }
                    )
                }
            }
        }

        if (filteredPlans.isEmpty()) {
            EmptyStateCard(
                title = "Sin planes registrados",
                subtitle = "Crea objetivos y rutinas de entrenamiento para tus grupos asignados."
            )
        } else {
            filteredPlans.forEach { plan ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(plan.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                TrainingPlanStatusBadge(plan = plan, darkSurface = false)
                                StatusBadge("${plan.durationMinutes} min", StatusScheduledBg, StatusScheduledFg)
                            }
                        }
                        Text("${plan.planDate} · ${plan.groupName}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (plan.blocks.isNotEmpty()) {
                            StatusBadge("${plan.blocks.size} bloques", GoldContainer, NavyPrimary)
                        }
                        Text("Objetivo: ${plan.objective}", style = MaterialTheme.typography.bodyMedium)
                        if (plan.activitiesSummary.isNotBlank()) {
                            Text(plan.activitiesSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(
                                onClick = { editingPlan = plan },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Editar")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editingPlan != null) {
        TrainingPlanDialog(
            groups = groups,
            existing = editingPlan,
            coachUid = vm.currentUser.userId,
            coachName = vm.currentUser.fullName,
            onDismiss = {
                showCreate = false
                editingPlan = null
            },
            onSave = { plan ->
                vm.expansion.saveTrainingPlan(plan)
                showCreate = false
                editingPlan = null
            }
        )
    }
}

@Composable
private fun TrainingPlanDialog(
    groups: List<TrainingGroup>,
    existing: TrainingPlan?,
    coachUid: String,
    coachName: String,
    onDismiss: () -> Unit,
    onSave: (TrainingPlan) -> Unit
) {
    var selectedGroupId by remember { mutableStateOf(existing?.groupId ?: groups.firstOrNull()?.id.orEmpty()) }
    var planDate by remember { mutableStateOf(existing?.planDate?.ifBlank { LimaTime.todayDateStr() } ?: LimaTime.todayDateStr()) }
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var objective by remember { mutableStateOf(existing?.objective.orEmpty()) }
    var activities by remember { mutableStateOf(existing?.activitiesSummary.orEmpty()) }
    var durationStr by remember { mutableStateOf((existing?.durationMinutes ?: 90L).toString()) }

    val grp = groups.firstOrNull { it.id == selectedGroupId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Nuevo Plan de Entrenamiento" else "Editar Plan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    groups.forEach { g ->
                        FilterChip(
                            selected = selectedGroupId == g.id,
                            onClick = { selectedGroupId = g.id },
                            label = { Text(g.name) }
                        )
                    }
                }
                OutlinedTextField(value = planDate, onValueChange = { planDate = it }, label = { Text("Fecha YYYY-MM-DD") }, singleLine = true)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título de sesión") }, singleLine = true)
                OutlinedTextField(value = objective, onValueChange = { objective = it }, label = { Text("Objetivo técnico/táctico") }, minLines = 2)
                OutlinedTextField(value = activities, onValueChange = { activities = it }, label = { Text("Actividades / Drills") }, minLines = 3)
                OutlinedTextField(
                    value = durationStr,
                    onValueChange = { durationStr = it.filter(Char::isDigit) },
                    label = { Text("Duración (minutos)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        TrainingPlan(
                            id = existing?.id.orEmpty(),
                            groupId = selectedGroupId,
                            groupName = grp?.name ?: existing?.groupName.orEmpty(),
                            disciplineId = grp?.disciplineId ?: existing?.disciplineId.orEmpty(),
                            coachUid = coachUid,
                            coachName = coachName,
                            planDate = planDate.ifBlank { LimaTime.todayDateStr() },
                            title = title,
                            objective = objective,
                            activitiesSummary = activities.trim().ifBlank { objective.trim() },
                            durationMinutes = durationStr.toLongOrNull()?.coerceIn(15L, 360L) ?: 90L,
                            status = existing?.status?.ifBlank { "ACTIVE" } ?: "ACTIVE"
                        )
                    )
                },
                enabled = selectedGroupId.isNotBlank() && title.trim().length >= 2 && objective.trim().length >= 2,
                modifier = Modifier.testTag("confirm_save_plan_button")
            ) {
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun TeacherGroupStatsAndTopsSection(
    vm: AcademySessionViewModel,
    showTops: Boolean
) {
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val tops = (vm.expansion.sportsTopsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()

    if (showTops) {
        val allowedGroupIds = remember(groups) { groups.map { it.id }.toSet() }
        val allowedEntries = remember(tops, allowedGroupIds) {
            tops.filter { allowedGroupIds.isEmpty() || it.groupId in allowedGroupIds }
        }
        SportsTopsSection(
            entries = allowedEntries,
            groups = groups,
            disciplines = disciplines,
            categories = categories,
            role = vm.currentUser.parsedRole,
            currentUid = vm.currentUser.userId,
            topsEnabledForRole = settings.sportsTopsVisibleToTeachers,
            onGrantRecognition = { studentUid, studentName, groupId, disciplineId, title, desc, cat ->
                vm.expansion.grantAchievement(
                    studentUid = studentUid,
                    studentName = studentName,
                    groupId = groupId,
                    disciplineId = disciplineId,
                    title = title,
                    description = desc,
                    category = cat,
                    periodLabel = SportsAnalyticsCalculator.todayLimaIso().take(7)
                )
            }
        )
        return
    }

    var selectedGroupId by remember(groups) { mutableStateOf(groups.firstOrNull()?.id ?: "ALL") }
    val scopedStudents = remember(students, selectedGroupId) {
        students.filter { selectedGroupId == "ALL" || it.groupId == selectedGroupId }
    }
    val scopedAtt = remember(attendance, selectedGroupId) {
        attendance.filter { selectedGroupId == "ALL" || it.groupId == selectedGroupId }
    }
    val scopedEvals = remember(evaluations, selectedGroupId) {
        evaluations.filter { selectedGroupId == "ALL" || it.groupId == selectedGroupId }
    }

    val attended = scopedAtt.count {
        it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE || it.parsedStatus == AttendanceStatus.EXCUSED
    }
    val punctual = scopedAtt.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.EXCUSED }
    val attPct = if (scopedAtt.isEmpty()) 0 else ((attended * 100.0) / scopedAtt.size).roundToInt()
    val puncPct = if (attended == 0) 0 else ((punctual * 100.0) / attended).roundToInt()
    val avgScore = if (scopedEvals.isEmpty()) 0.0 else ((scopedEvals.map { it.overallScore }.average() * 10.0).roundToInt() / 10.0)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Assessment, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Estadísticas de Mis Grupos", style = MaterialTheme.typography.titleLarge)
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedGroupId == "ALL",
                onClick = { selectedGroupId = "ALL" },
                label = { Text("Todos") }
            )
            groups.forEach { g ->
                FilterChip(
                    selected = selectedGroupId == g.id,
                    onClick = { selectedGroupId = g.id },
                    label = { Text(g.name) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = StatusScheduledBg)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("$attPct%", style = MaterialTheme.typography.headlineSmall, color = StatusScheduledFg, fontWeight = FontWeight.Bold)
                    Text("Asistencia (${scopedAtt.size})", style = MaterialTheme.typography.labelMedium, color = StatusScheduledFg)
                }
            }
            Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = StatusInProgressBg)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("$puncPct%", style = MaterialTheme.typography.headlineSmall, color = StatusInProgressFg, fontWeight = FontWeight.Bold)
                    Text("Puntualidad", style = MaterialTheme.typography.labelMedium, color = StatusInProgressFg)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = GoldContainer)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("${scopedStudents.size}", style = MaterialTheme.typography.headlineSmall, color = NavyPrimary, fontWeight = FontWeight.Bold)
                    Text("Alumnos en grupo", style = MaterialTheme.typography.labelMedium, color = NavyPrimary)
                }
            }
            Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = StatusModifiedBg)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("$avgScore/20", style = MaterialTheme.typography.headlineSmall, color = StatusModifiedFg, fontWeight = FontWeight.Bold)
                    Text("Prom. evaluaciones", style = MaterialTheme.typography.labelMedium, color = StatusModifiedFg)
                }
            }
        }
    }
}

@Composable
fun TeacherEvaluationsSection(vm: AcademySessionViewModel) {
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    var selectedGroupId by remember(groups) { mutableStateOf(groups.firstOrNull()?.id ?: "ALL") }
    var showCreate by remember { mutableStateOf(false) }
    var editEval by remember { mutableStateOf<SportEvaluation?>(null) }

    val allowedGroupIds = remember(groups) { groups.map { it.id }.toSet() }
    val groupStudents = remember(students, selectedGroupId, allowedGroupIds) {
        students.filter {
            it.userId.isNotBlank() &&
                (allowedGroupIds.isEmpty() || it.groupId in allowedGroupIds) &&
                (selectedGroupId == "ALL" || it.groupId == selectedGroupId)
        }
    }
    val filteredEvals = remember(evaluations, selectedGroupId) {
        evaluations.filter { selectedGroupId == "ALL" || it.groupId == selectedGroupId }
            .sortedByDescending { it.evaluationDate }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Evaluaciones y Progreso", style = MaterialTheme.typography.titleLarge)
            if (groupStudents.isNotEmpty()) {
                Button(
                    onClick = { showCreate = true },
                    modifier = Modifier.height(48.dp).testTag("teacher_new_evaluation_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Evaluar")
                }
            }
        }

        if (groups.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedGroupId == "ALL",
                    onClick = { selectedGroupId = "ALL" },
                    label = { Text("Todos") }
                )
                groups.forEach { g ->
                    FilterChip(
                        selected = selectedGroupId == g.id,
                        onClick = { selectedGroupId = g.id },
                        label = { Text(g.name) }
                    )
                }
            }
        }

        EvaluationEvolutionChart(evaluations = filteredEvals)

        if (filteredEvals.isEmpty()) {
            EmptyStateCard(
                title = "Sin evaluaciones registradas",
                subtitle = "Registra puntajes técnicos, tácticos, físicos y de actitud por alumno."
            )
        } else {
            filteredEvals.forEach { ev ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ev.studentName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${ev.groupName} · ${ev.periodLabel} (${ev.evaluationDate})", style = MaterialTheme.typography.bodySmall)
                            }
                            StatusBadge("Aprobada", StatusScheduledBg, StatusScheduledFg)
                            Spacer(Modifier.width(6.dp))
                            StatusBadge("${ev.overallScore}/20", StatusInProgressBg, StatusInProgressFg)
                        }
                        Text(
                            "Técnica ${ev.technicalScore} · Táctica ${ev.tacticalScore} · Físico ${ev.physicalScore} · Actitud ${ev.attitudeScore}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (ev.objectiveSummary.isNotBlank()) {
                            Text("Objetivo: ${ev.objectiveSummary}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (ev.observations.isNotBlank()) {
                            Text("Obs.: ${ev.observations}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(
                                onClick = { editEval = ev },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Editar")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editEval != null) {
        EvaluationDialog(
            students = groupStudents.ifEmpty { students },
            groups = groups,
            existing = editEval,
            coachUid = vm.currentUser.userId,
            coachName = vm.currentUser.fullName,
            onDismiss = {
                showCreate = false
                editEval = null
            },
            onSave = { eval ->
                vm.expansion.saveEvaluation(eval)
                showCreate = false
                editEval = null
            }
        )
    }
}

@Composable
private fun EvaluationDialog(
    students: List<StudentProfile>,
    groups: List<TrainingGroup>,
    existing: SportEvaluation?,
    coachUid: String,
    coachName: String,
    onDismiss: () -> Unit,
    onSave: (SportEvaluation) -> Unit
) {
    var studentUid by remember { mutableStateOf(existing?.studentUid ?: students.firstOrNull()?.userId.orEmpty()) }
    var period by remember { mutableStateOf(existing?.periodLabel ?: LimaTime.todayDateStr().take(7)) }
    var tech by remember { mutableStateOf((existing?.technicalScore ?: 15.0).toString()) }
    var tact by remember { mutableStateOf((existing?.tacticalScore ?: 15.0).toString()) }
    var phys by remember { mutableStateOf((existing?.physicalScore ?: 15.0).toString()) }
    var att by remember { mutableStateOf((existing?.attitudeScore ?: 16.0).toString()) }
    var objective by remember { mutableStateOf(existing?.objectiveSummary.orEmpty()) }
    var obs by remember { mutableStateOf(existing?.observations.orEmpty()) }
    var safetyError by remember { mutableStateOf<String?>(null) }

    val selectedStu = students.firstOrNull { it.userId == studentUid }
    val grp = groups.firstOrNull { it.id == selectedStu?.groupId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Nueva Evaluación Deportiva" else "Editar Evaluación") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (existing == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        students.forEach { stu ->
                            FilterChip(
                                selected = studentUid == stu.userId,
                                onClick = { studentUid = stu.userId },
                                label = { Text(stu.fullName) }
                            )
                        }
                    }
                } else {
                    Text(existing.studentName, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Criterios formativos (toca para agregar al objetivo):",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    com.example.model.SportEvaluationPresets.basketballCriteria.forEach { criterion ->
                        val active = objective.contains(criterion, ignoreCase = true)
                        FilterChip(
                            selected = active,
                            onClick = {
                                safetyError = null
                                objective = if (active) {
                                    objective.split("·").map { it.trim() }
                                        .filterNot { it.equals(criterion, ignoreCase = true) || it.isBlank() }
                                        .joinToString(" · ")
                                } else {
                                    if (objective.isBlank()) criterion else "${objective.trim()} · $criterion"
                                }
                            },
                            label = { Text(criterion) }
                        )
                    }
                }
                OutlinedTextField(value = period, onValueChange = { period = it }, label = { Text("Periodo (ej. 2026-12)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = tech, onValueChange = { tech = it }, label = { Text("Técnica") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = tact, onValueChange = { tact = it }, label = { Text("Táctica") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = phys, onValueChange = { phys = it }, label = { Text("Físico") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(value = att, onValueChange = { att = it }, label = { Text("Actitud") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = objective, onValueChange = { objective = it; safetyError = null }, label = { Text("Objetivo trabajado") })
                OutlinedTextField(value = obs, onValueChange = { obs = it; safetyError = null }, label = { Text("Observaciones de progreso") }, minLines = 2)
                safetyError?.let { msg ->
                    Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (com.example.util.AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("$objective $obs")) {
                        safetyError = "No se permiten diagnósticos médicos, peso, medidas ni evaluaciones de apariencia corporal."
                        return@Button
                    }
                    onSave(
                        SportEvaluation(
                            id = existing?.id.orEmpty(),
                            studentUid = studentUid,
                            studentName = selectedStu?.fullName ?: existing?.studentName.orEmpty(),
                            groupId = selectedStu?.groupId ?: existing?.groupId ?: groups.firstOrNull()?.id.orEmpty(),
                            groupName = selectedStu?.groupName ?: grp?.name ?: existing?.groupName.orEmpty(),
                            disciplineId = selectedStu?.disciplineId ?: grp?.disciplineId ?: existing?.disciplineId.orEmpty(),
                            categoryId = selectedStu?.categoryId ?: grp?.categoryId ?: existing?.categoryId.orEmpty(),
                            coachUid = coachUid,
                            coachName = coachName,
                            periodLabel = period,
                            evaluationDate = existing?.evaluationDate?.ifBlank { LimaTime.todayDateStr() } ?: LimaTime.todayDateStr(),
                            technicalScore = tech.toDoubleOrNull()?.coerceIn(0.0, 20.0) ?: 0.0,
                            tacticalScore = tact.toDoubleOrNull()?.coerceIn(0.0, 20.0) ?: 0.0,
                            physicalScore = phys.toDoubleOrNull()?.coerceIn(0.0, 20.0) ?: 0.0,
                            attitudeScore = att.toDoubleOrNull()?.coerceIn(0.0, 20.0) ?: 0.0,
                            objectiveSummary = objective,
                            observations = obs
                        )
                    )
                },
                enabled = studentUid.isNotBlank() && period.isNotBlank(),
                modifier = Modifier.testTag("confirm_save_evaluation_button")
            ) {
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun TeacherIncidentsSection(vm: AcademySessionViewModel) {
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val incidents = (vm.expansion.incidentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    var showCreate by remember { mutableStateOf(false) }
    var followUpTarget by remember { mutableStateOf<SportIncident?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ReportProblem, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Text("Incidencias Deportivas", style = MaterialTheme.typography.titleLarge)
            }
            if (groups.isNotEmpty()) {
                Button(
                    onClick = { showCreate = true },
                    modifier = Modifier.height(48.dp).testTag("teacher_new_incident_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Registrar")
                }
            }
        }

        if (incidents.isEmpty()) {
            EmptyStateCard(
                title = "Sin incidencias reportadas",
                subtitle = "Registra observaciones médicas, disciplinarias o de equipamiento en tus grupos."
            )
        } else {
            incidents.sortedByDescending { it.incidentDate }.forEach { inc ->
                val (bg, fg) = when (inc.parsedStatus) {
                    IncidentStatus.OPEN -> StatusCancelledBg to StatusCancelledFg
                    IncidentStatus.IN_FOLLOW_UP -> StatusModifiedBg to StatusModifiedFg
                    IncidentStatus.RESOLVED -> StatusInProgressBg to StatusInProgressFg
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(inc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusBadge(inc.parsedStatus.spanishLabel, bg, fg)
                        }
                        Text(
                            "${inc.incidentDate} · ${inc.groupName}${if (inc.studentName.isNotBlank()) " · ${inc.studentName}" else ""} · Severidad ${inc.parsedSeverity.spanishLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(inc.description, style = MaterialTheme.typography.bodyMedium)
                        if (inc.followUpNotes.isNotBlank()) {
                            Text("Seguimiento: ${inc.followUpNotes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(
                                onClick = { followUpTarget = inc },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Actualizar seguimiento")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var groupId by remember { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
    var studentUid by remember { mutableStateOf("") }
        var title by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var severity by remember { mutableStateOf(IncidentSeverity.LOW) }
        val grp = groups.firstOrNull { it.id == groupId }
        val grpStudents = students.filter { it.groupId == groupId }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Registrar Incidencia") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.forEach { g ->
                            FilterChip(selected = groupId == g.id, onClick = { groupId = g.id; studentUid = "" }, label = { Text(g.name) })
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = studentUid.isBlank(), onClick = { studentUid = "" }, label = { Text("Grupal") })
                        grpStudents.forEach { s ->
                            FilterChip(selected = studentUid == s.userId, onClick = { studentUid = s.userId }, label = { Text(s.fullName) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IncidentSeverity.entries.forEach { sev ->
                            FilterChip(selected = severity == sev, onClick = { severity = sev }, label = { Text(sev.spanishLabel) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título breve") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descripción") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val stuName = grpStudents.firstOrNull { it.userId == studentUid }?.fullName.orEmpty()
                        vm.expansion.saveIncident(
                            SportIncident(
                                groupId = groupId,
                                groupName = grp?.name.orEmpty(),
                                studentUid = studentUid,
                                studentName = stuName,
                                coachUid = vm.currentUser.userId,
                                incidentDate = LimaTime.todayDateStr(),
                                title = title,
                                description = desc,
                                severity = severity.name,
                                status = IncidentStatus.OPEN.name
                            )
                        )
                        showCreate = false
                    },
                    enabled = groupId.isNotBlank() && title.trim().length >= 2 && desc.trim().length >= 2
                ) { Text("Registrar") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancelar") } }
        )
    }

    followUpTarget?.let { inc ->
        var status by remember { mutableStateOf(inc.parsedStatus) }
        var notes by remember { mutableStateOf(inc.followUpNotes) }
        AlertDialog(
            onDismissRequest = { followUpTarget = null },
            title = { Text("Seguimiento · ${inc.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IncidentStatus.entries.forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.spanishLabel) })
                        }
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas de seguimiento") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.expansion.saveIncident(inc.copy(status = status.name, followUpNotes = notes))
                    followUpTarget = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { followUpTarget = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun TeacherReportsAndDocsSection(
    vm: AcademySessionViewModel,
    showDocsOnly: Boolean
) {
    val context = LocalContext.current
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val docs = (vm.expansion.documentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    if (showDocsOnly) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Documentos Institucionales", style = MaterialTheme.typography.titleLarge)
            }
            if (docs.isEmpty()) {
                EmptyStateCard(
                    title = "Sin documentos vigentes",
                    subtitle = "Los reglamentos, guías y material deportivo para entrenadores aparecerán aquí."
                )
            } else {
                docs.forEach { doc ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(doc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusBadge(doc.versionLabel, StatusScheduledBg, StatusScheduledFg)
                            }
                            Text(doc.parsedCategory.spanishLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(doc.summary, style = MaterialTheme.typography.bodyMedium)
                            if (doc.contentBody.isNotBlank()) {
                                HorizontalDivider()
                                Text(doc.contentBody, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val allowedGroupIds = remember(groups) { groups.map { it.id }.toSet() }
    val scopedAtt = remember(attendance, allowedGroupIds) {
        attendance.filter { allowedGroupIds.isEmpty() || it.groupId in allowedGroupIds }
    }
    val scopedEvals = remember(evaluations, allowedGroupIds) {
        evaluations.filter { allowedGroupIds.isEmpty() || it.groupId in allowedGroupIds }
    }
    val today = remember { LimaTime.todayDateStr() }

    fun exportAttendance(asPdf: Boolean) {
        val spec = ExportReportSpec(
            filePrefix = "asistencia_docente_$today",
            title = "Asistencia de Grupos Asignados",
            subtitle = "Prof. ${vm.currentUser.fullName} · $today",
            sheetName = "Asistencia",
            headers = listOf("Fecha", "Alumno", "Estado", "Observación"),
            rows = scopedAtt.sortedByDescending { it.sessionDate }.map {
                listOf(it.sessionDate, it.studentName, it.status, it.sportObservation.ifBlank { "-" })
            }
        )
        val res = if (asPdf) ReportExportHelper.exportAndSharePdf(context, spec)
        else ReportExportHelper.exportAndShareXlsx(context, spec)
        res.onFailure { vm.reportActionMessage(it.localizedMessage ?: "No se pudo exportar el archivo.") }
    }

    fun exportEvaluations(asPdf: Boolean) {
        val spec = ExportReportSpec(
            filePrefix = "evaluaciones_docente_$today",
            title = "Evaluaciones Deportivas",
            subtitle = "Prof. ${vm.currentUser.fullName} · $today",
            sheetName = "Evaluaciones",
            headers = listOf("Fecha", "Alumno", "Grupo", "Periodo", "Técnica", "Táctica", "Físico", "Actitud", "Promedio"),
            rows = scopedEvals.sortedByDescending { it.evaluationDate }.map {
                listOf(
                    it.evaluationDate,
                    it.studentName,
                    it.groupName,
                    it.periodLabel,
                    it.technicalScore.toString(),
                    it.tacticalScore.toString(),
                    it.physicalScore.toString(),
                    it.attitudeScore.toString(),
                    it.overallScore.toString()
                )
            }
        )
        val res = if (asPdf) ReportExportHelper.exportAndSharePdf(context, spec)
        else ReportExportHelper.exportAndShareXlsx(context, spec)
        res.onFailure { vm.reportActionMessage(it.localizedMessage ?: "No se pudo exportar el archivo.") }
    }

    fun exportGroupStats(asPdf: Boolean) {
        val rows = groups.map { grp ->
            val count = students.count { it.groupId == grp.id }
            val att = scopedAtt.filter { it.groupId == grp.id }
            val present = att.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE }
            val pct = if (att.isEmpty()) "0%" else "${((present * 100.0) / att.size).roundToInt()}%"
            val evs = scopedEvals.filter { it.groupId == grp.id }
            val avg = if (evs.isEmpty()) "-" else "${((evs.map { it.overallScore }.average() * 10.0).roundToInt() / 10.0)}"
            listOf(grp.name, grp.facilityName, count.toString(), att.size.toString(), pct, avg)
        }
        val spec = ExportReportSpec(
            filePrefix = "estadisticas_grupos_$today",
            title = "Estadísticas por Grupo",
            subtitle = "Prof. ${vm.currentUser.fullName} · $today",
            sheetName = "Estadisticas",
            headers = listOf("Grupo", "Sede", "Alumnos", "Registros", "% Asist.", "Prom. Eval"),
            rows = rows
        )
        val res = if (asPdf) ReportExportHelper.exportAndSharePdf(context, spec)
        else ReportExportHelper.exportAndShareXlsx(context, spec)
        res.onFailure { vm.reportActionMessage(it.localizedMessage ?: "No se pudo exportar el archivo.") }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Exportación de Reportes Deportivos", style = MaterialTheme.typography.titleLarge)
        Text(
            "Genera reportes reales en PDF o Excel (.xlsx) únicamente de tus grupos asignados, sin datos financieros.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        ExportTeacherCard(
            title = "Asistencia de Grupos (${scopedAtt.size} registros)",
            subtitle = "Historial de asistencias, tardanzas y observaciones deportivas.",
            onPdf = { exportAttendance(true) },
            onExcel = { exportAttendance(false) },
            pdfTag = "teacher_export_attendance_pdf",
            xlsxTag = "teacher_export_attendance_xlsx"
        )
        ExportTeacherCard(
            title = "Evaluaciones Deportivas (${scopedEvals.size})",
            subtitle = "Puntajes técnicos, tácticos, físicos, actitud y promedio.",
            onPdf = { exportEvaluations(true) },
            onExcel = { exportEvaluations(false) },
            pdfTag = "teacher_export_evals_pdf",
            xlsxTag = "teacher_export_evals_xlsx"
        )
        ExportTeacherCard(
            title = "Estadísticas de Grupos (${groups.size})",
            subtitle = "Resumen de alumnos, tasa de asistencia y promedio de evaluaciones.",
            onPdf = { exportGroupStats(true) },
            onExcel = { exportGroupStats(false) },
            pdfTag = "teacher_export_stats_pdf",
            xlsxTag = "teacher_export_stats_xlsx"
        )
    }
}

@Composable
private fun ExportTeacherCard(
    title: String,
    subtitle: String,
    onPdf: () -> Unit,
    onExcel: () -> Unit,
    pdfTag: String,
    xlsxTag: String
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onPdf,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).height(48.dp).testTag(pdfTag)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF")
                }
                OutlinedButton(
                    onClick = onExcel,
                    modifier = Modifier.weight(1f).height(48.dp).testTag(xlsxTag)
                ) {
                    Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Excel .xlsx")
                }
            }
        }
    }
}
