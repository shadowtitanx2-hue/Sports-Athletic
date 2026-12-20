package com.example.ui.teacher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanStatus
import com.example.model.UiState
import com.example.ui.components.LoadingSection
import com.example.ui.components.TrainingPlanBlocksReadOnlyList
import com.example.ui.components.TrainingPlanStatusBadge
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.LimaTime
import com.example.util.TrainingPlannerEngine
import com.example.viewmodel.AcademySessionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainingPlannerScreen(
    vm: AcademySessionViewModel,
    onClose: () -> Unit
) {
    val planner = vm.trainingPlanner
    val plansState by planner.plansState.collectAsStateWithLifecycle()
    val aiState by planner.aiState.collectAsStateWithLifecycle()
    val busy by planner.busy.collectAsStateWithLifecycle()
    val feedback by vm.feedbackBanner.collectAsStateWithLifecycle()
    val allGroups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    val manageableGroups = remember(allGroups, vm.currentUser) {
        allGroups.filter { TrainingPlannerEngine.canManageGroup(vm.currentUser.parsedRole, vm.currentUser.userId, it) }
    }
    val groupMap = remember(allGroups) { allGroups.associateBy { it.id } }
    val disciplineMap = remember(disciplines) { disciplines.associateBy { it.id } }

    var activeTab by remember { mutableIntStateOf(0) } // 0=Sesiones, 1=Plantillas, 2=Historial
    var searchQuery by remember { mutableStateOf("") }
    var filterDisciplineId by remember { mutableStateOf("") }
    var filterGroupId by remember { mutableStateOf("") }
    var filterStatus by remember { mutableStateOf<TrainingPlanStatus?>(null) }

    var editorPlan by remember { mutableStateOf<TrainingPlan?>(null) }
    var showAiDialog by remember { mutableStateOf(false) }
    var cancelTarget by remember { mutableStateOf<TrainingPlan?>(null) }
    var useTemplateTarget by remember { mutableStateOf<TrainingPlan?>(null) }
    var saveTemplateTarget by remember { mutableStateOf<TrainingPlan?>(null) }
    var deleteTarget by remember { mutableStateOf<TrainingPlan?>(null) }

    val openDraft = editorPlan
    if (openDraft != null) {
        TrainingPlannerEditorView(
            initialPlan = openDraft,
            groups = manageableGroups,
            disciplines = disciplines,
            busy = busy,
            onBack = { editorPlan = null },
            onSave = { draft, group, status, asTemplate, templateName ->
                planner.savePlan(
                    draft = draft,
                    group = group,
                    requestedStatus = status,
                    asTemplate = asTemplate,
                    templateName = templateName,
                    onSaved = { saved ->
                        editorPlan = if (saved.isPendingTeacherApproval && !saved.isTemplate) saved else null
                    }
                )
            },
            onApproveSaved = { plan, group ->
                planner.approveAndPublishPlan(plan, group, publishActive = true) {
                    editorPlan = null
                }
            }
        )
        return
    }

    BackHandler(onBack = onClose)

    val allPlans = (plansState as? UiState.Success)?.data ?: emptyList()
    val filteredPlans = remember(allPlans, activeTab, filterStatus, filterDisciplineId, filterGroupId, searchQuery) {
        TrainingPlannerEngine.filterPlans(
            plans = allPlans,
            tab = activeTab,
            statusFilter = filterStatus,
            disciplineId = filterDisciplineId,
            groupId = filterGroupId,
            query = searchQuery
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = WelcomeMidnightNavy.copy(alpha = 0.90f),
                    titleContentColor = WelcomeTextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("training_planner_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = WelcomeTextPrimary)
                    }
                },
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.training_planner_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = WelcomeTextPrimary
                        )
                        Text(
                            text = stringResource(R.string.training_planner_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = WelcomeTextMuted
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            planner.clearAiProposal()
                            showAiDialog = true
                        },
                        enabled = manageableGroups.isNotEmpty(),
                        modifier = Modifier.testTag("training_planner_ai_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "Proponer plan con IA", tint = WelcomeElectricCyan)
                    }
                    IconButton(
                        onClick = {
                            val first = manageableGroups.firstOrNull()
                            editorPlan = TrainingPlan(
                                groupId = first?.id.orEmpty(),
                                groupName = first?.name.orEmpty(),
                                disciplineId = first?.disciplineId.orEmpty(),
                                disciplineName = disciplineMap[first?.disciplineId]?.name.orEmpty(),
                                coachUid = vm.currentUser.userId,
                                coachName = vm.currentUser.fullName,
                                planDate = LimaTime.todayDateStr(),
                                durationMinutes = 60L,
                                isTemplate = activeTab == 1,
                                status = if (activeTab == 1) TrainingPlanStatus.TEMPLATE.name else TrainingPlanStatus.DRAFT.name
                            )
                        },
                        enabled = manageableGroups.isNotEmpty(),
                        modifier = Modifier.testTag("training_planner_new_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Nuevo plan", tint = GoldAccent)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (!feedback.isNullOrBlank()) {
                Surface(color = StatusInProgressBg, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(feedback.orEmpty(), color = StatusInProgressFg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.dismissFeedback() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("OK", color = StatusInProgressFg, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            SecondaryTabRow(
                selectedTabIndex = activeTab,
                containerColor = WelcomeMidnightNavy,
                contentColor = WelcomeTextPrimary,
                indicator = {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(activeTab),
                        color = WelcomeElectricVioletBright
                    )
                }
            ) {
                listOf(
                    stringResource(R.string.training_planner_tab_sessions),
                    stringResource(R.string.training_planner_tab_templates),
                    stringResource(R.string.training_planner_tab_history)
                ).forEachIndexed { idx, label ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = {
                            activeTab = idx
                            filterStatus = null
                        },
                        text = {
                            Text(
                                text = label,
                                fontWeight = if (activeTab == idx) FontWeight.Bold else FontWeight.Medium,
                                color = if (activeTab == idx) WelcomeTextPrimary else WelcomeTextMuted
                            )
                        }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Buscar por título, objetivo o ejercicio...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = WelcomeTextMuted) },
                            singleLine = true,
                            colors = plannerFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (activeTab == 0) {
                                FilterChip(selected = filterStatus == null, onClick = { filterStatus = null }, label = { Text("Todas") }, colors = plannerChipColors())
                                FilterChip(selected = filterStatus == TrainingPlanStatus.ACTIVE, onClick = { filterStatus = TrainingPlanStatus.ACTIVE }, label = { Text("Activas") }, colors = plannerChipColors(WelcomeElectricBlue))
                                FilterChip(selected = filterStatus == TrainingPlanStatus.DRAFT, onClick = { filterStatus = TrainingPlanStatus.DRAFT }, label = { Text("Borradores") }, colors = plannerChipColors())
                            } else if (activeTab == 2) {
                                FilterChip(selected = filterStatus == null, onClick = { filterStatus = null }, label = { Text("Todo historial") }, colors = plannerChipColors())
                                FilterChip(selected = filterStatus == TrainingPlanStatus.COMPLETED, onClick = { filterStatus = TrainingPlanStatus.COMPLETED }, label = { Text("Completadas") }, colors = plannerChipColors(WelcomeElectricBlue))
                                FilterChip(selected = filterStatus == TrainingPlanStatus.CANCELLED, onClick = { filterStatus = TrainingPlanStatus.CANCELLED }, label = { Text("Canceladas") }, colors = plannerChipColors(SportRed))
                            }
                            if (disciplines.size > 1) {
                                disciplines.forEach { d ->
                                    FilterChip(
                                        selected = filterDisciplineId == d.id,
                                        onClick = { filterDisciplineId = if (filterDisciplineId == d.id) "" else d.id },
                                        label = { Text(d.name) },
                                        colors = plannerChipColors(WelcomeVioletGlow)
                                    )
                                }
                            }
                            if (manageableGroups.size > 1) {
                                manageableGroups.forEach { g ->
                                    FilterChip(
                                        selected = filterGroupId == g.id,
                                        onClick = { filterGroupId = if (filterGroupId == g.id) "" else g.id },
                                        label = { Text(g.name) },
                                        colors = plannerChipColors(WelcomeElectricCyan)
                                    )
                                }
                            }
                        }
                    }

                    if (plansState is UiState.Loading) {
                        item { LoadingSection() }
                    } else if (plansState is UiState.Error) {
                        item {
                            PlannerEmptyCard(
                                title = "No se pudieron cargar los planes",
                                subtitle = (plansState as UiState.Error).message
                            )
                        }
                    } else if (filteredPlans.isEmpty()) {
                        item {
                            PlannerEmptyCard(
                                title = when (activeTab) {
                                    1 -> "Sin plantillas guardadas"
                                    2 -> "Historial vacío"
                                    else -> "Sin sesiones programadas"
                                },
                                subtitle = if (manageableGroups.isEmpty()) {
                                    "Aún no tienes grupos asignados para planificar entrenamientos."
                                } else {
                                    "Pulsa + para crear una sesión manual o el icono IA para generar un borrador revisable."
                                }
                            )
                        }
                    } else {
                        items(filteredPlans, key = { it.id }) { plan ->
                            val grp = groupMap[plan.groupId]
                            val canEdit = TrainingPlannerEngine.canEditPlan(vm.currentUser.parsedRole, vm.currentUser.userId, plan, grp)
                            val discLabel = plan.disciplineName.ifBlank { disciplineMap[plan.disciplineId]?.name.orEmpty() }
                            TrainingPlanCard(
                                plan = plan,
                                disciplineLabel = discLabel,
                                canEdit = canEdit,
                                busy = busy,
                                onEdit = { editorPlan = plan },
                                onDuplicate = { planner.duplicatePlan(plan, grp) },
                                onApprove = { planner.approveAndPublishPlan(plan, grp, publishActive = !plan.isTemplate) },
                                onSaveAsTemplate = { saveTemplateTarget = plan },
                                onUseTemplate = { useTemplateTarget = plan },
                                onComplete = { planner.markCompleted(plan, grp) },
                                onCancel = { cancelTarget = plan },
                                onDelete = { deleteTarget = plan }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAiDialog) {
        AiTrainingPlanDialog(
            groups = manageableGroups,
            disciplines = disciplines,
            categories = categories,
            aiState = aiState,
            onDismiss = {
                showAiDialog = false
                planner.clearAiProposal()
            },
            onGenerate = { req -> planner.requestAiProposal(req) },
            onResetProposal = { planner.clearAiProposal() },
            onLoadDraft = { proposal, group, disciplineName, duration ->
                val draft = TrainingPlannerEngine.buildPlanFromAiProposal(
                    proposal = proposal,
                    group = group,
                    disciplineName = disciplineName,
                    planDateIso = LimaTime.todayDateStr(),
                    requestedDurationMinutes = duration,
                    actorUid = vm.currentUser.userId,
                    actorName = vm.currentUser.fullName
                )
                showAiDialog = false
                planner.clearAiProposal()
                editorPlan = draft
            }
        )
    }

    cancelTarget?.let { target ->
        CancelTrainingPlanDialog(
            planTitle = target.title,
            onDismiss = { cancelTarget = null },
            onConfirm = { reason ->
                planner.cancelPlan(target, reason, groupMap[target.groupId]) { cancelTarget = null }
            }
        )
    }

    saveTemplateTarget?.let { target ->
        SaveAsTemplateDialog(
            defaultName = target.title,
            onDismiss = { saveTemplateTarget = null },
            onConfirm = { name ->
                planner.saveAsTemplate(target, groupMap[target.groupId], name) { saveTemplateTarget = null }
            }
        )
    }

    useTemplateTarget?.let { target ->
        UseTemplateDialog(
            template = target,
            groups = manageableGroups,
            onDismiss = { useTemplateTarget = null },
            onConfirm = { grp, date ->
                val disc = disciplineMap[grp.disciplineId]?.name.orEmpty()
                planner.createFromTemplate(target, grp, disc, date) { useTemplateTarget = null }
            }
        )
    }

    deleteTarget?.let { target ->
        DeleteTrainingPlanDialog(
            plan = target,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                planner.deletePlan(target, groupMap[target.groupId]) { deleteTarget = null }
            }
        )
    }
}

@Composable
private fun PlannerEmptyCard(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = WelcomeSurfaceDark,
        border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.2f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = WelcomeVioletGlow, modifier = Modifier.size(34.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = WelcomeTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = WelcomeTextMuted)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainingPlanCard(
    plan: TrainingPlan,
    disciplineLabel: String,
    canEdit: Boolean,
    busy: Boolean,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onApprove: () -> Unit,
    onSaveAsTemplate: () -> Unit,
    onUseTemplate: () -> Unit,
    onComplete: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember(plan.id) { mutableStateOf(false) }
    val (warmups, drills, rests) = remember(plan.blocks) { TrainingPlannerEngine.countBlocksByType(plan.blocks) }
    val status = plan.parsedStatus
    val canDelete = plan.isTemplate || status in setOf(TrainingPlanStatus.DRAFT, TrainingPlanStatus.CANCELLED, TrainingPlanStatus.TEMPLATE)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = WelcomeSurfaceElevated,
        border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (plan.isTemplate) plan.templateName.ifBlank { plan.title } else plan.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = WelcomeTextPrimary
                    )
                    val meta = buildList {
                        if (!plan.isTemplate) add(plan.planDate)
                        if (plan.groupName.isNotBlank()) add(plan.groupName)
                        if (disciplineLabel.isNotBlank()) add(disciplineLabel)
                        add("${plan.durationMinutes} min")
                    }.joinToString(" · ")
                    Text(meta, style = MaterialTheme.typography.labelMedium, color = WelcomeElectricCyan)
                }
                TrainingPlanStatusBadge(plan = plan, darkSurface = true)
            }

            Text(plan.objective, style = MaterialTheme.typography.bodyMedium, color = WelcomeTextSecondary)

            if (plan.blocks.isNotEmpty()) {
                Text(
                    text = "$warmups calent. · $drills ejerc. · $rests descanso(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = WelcomeVioletGlow
                )
            } else if (plan.activitiesSummary.isNotBlank()) {
                Text(plan.activitiesSummary, style = MaterialTheme.typography.bodySmall, color = WelcomeTextMuted)
            }

            if (status == TrainingPlanStatus.CANCELLED && plan.cancelReason.isNotBlank()) {
                Text("Motivo: ${plan.cancelReason}", style = MaterialTheme.typography.bodySmall, color = StatusCancelledBg)
            }

            if (plan.aiGenerated && plan.approvedByName.isNotBlank() && !plan.isPendingTeacherApproval) {
                Text("Asistido por IA · Aprobado por ${plan.approvedByName}", style = MaterialTheme.typography.labelSmall, color = WelcomeTextMuted)
            }

            if (plan.blocks.isNotEmpty() || plan.instructions.isNotBlank()) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = WelcomeElectricCyan
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (expanded) "Ocultar bloques" else "Ver bloques (${plan.blocks.size})",
                        color = WelcomeElectricCyan
                    )
                }
                if (expanded) {
                    if (plan.instructions.isNotBlank()) {
                        Text(plan.instructions, style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
                    }
                    TrainingPlanBlocksReadOnlyList(blocks = plan.blocks, darkSurface = true)
                }
            }

            if (canEdit) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (plan.isPendingTeacherApproval) {
                        Button(
                            onClick = onApprove,
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (plan.isTemplate) "Aprobar" else "Aprobar y publicar")
                        }
                    }
                    if (plan.isTemplate) {
                        Button(
                            onClick = onUseTemplate,
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Usar plantilla")
                        }
                    }
                    OutlinedButton(onClick = onEdit, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeTextPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Editar", color = WelcomeTextPrimary)
                    }
                    if (!plan.isTemplate) {
                        OutlinedButton(onClick = onDuplicate, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeTextPrimary)
                            Spacer(Modifier.width(4.dp))
                            Text("Duplicar", color = WelcomeTextPrimary)
                        }
                        OutlinedButton(onClick = onSaveAsTemplate, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeElectricCyan)
                            Spacer(Modifier.width(4.dp))
                            Text("Plantilla", color = WelcomeTextPrimary)
                        }
                    }
                    if (status == TrainingPlanStatus.ACTIVE) {
                        OutlinedButton(onClick = onComplete, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeElectricCyan)
                            Spacer(Modifier.width(4.dp))
                            Text("Completar", color = WelcomeTextPrimary)
                        }
                        OutlinedButton(onClick = onCancel, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp), tint = SportRed)
                            Spacer(Modifier.width(4.dp))
                            Text("Cancelar", color = StatusCancelledBg)
                        }
                    }
                    if (canDelete) {
                        IconButton(onClick = onDelete, enabled = !busy) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar plan", tint = SportRed)
                        }
                    }
                }
            }
        }
    }
}
