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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.example.model.Discipline
import com.example.model.TrainingBlock
import com.example.model.TrainingBlockType
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanApprovalStatus
import com.example.model.TrainingPlanStatus
import com.example.ui.components.AiNonMedicalDisclaimerBanner
import com.example.ui.components.DrillArtworkThumbnail
import com.example.ui.components.blockTypeAccent
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldWarm
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.LimaTime
import com.example.util.TrainingPlannerEngine

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrainingPlannerEditorView(
    initialPlan: TrainingPlan,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    busy: Boolean,
    onBack: () -> Unit,
    onSave: (draft: TrainingPlan, group: TrainingGroup?, status: TrainingPlanStatus, asTemplate: Boolean, templateName: String) -> Unit,
    onApproveSaved: (plan: TrainingPlan, group: TrainingGroup?) -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedDisciplineId by remember { mutableStateOf(initialPlan.disciplineId.ifBlank { "" }) }
    var selectedGroupId by remember {
        mutableStateOf(
            groups.firstOrNull { it.id == initialPlan.groupId }?.id ?: groups.firstOrNull()?.id.orEmpty()
        )
    }
    var title by remember { mutableStateOf(initialPlan.title) }
    var planDate by remember { mutableStateOf(initialPlan.planDate.ifBlank { LimaTime.todayDateStr() }) }
    var durationStr by remember { mutableStateOf(initialPlan.durationMinutes.toString()) }
    var objective by remember { mutableStateOf(initialPlan.objective) }
    var instructions by remember { mutableStateOf(initialPlan.instructions) }
    var blocks by remember { mutableStateOf(initialPlan.orderedBlocks) }

    var editingBlockIndex by remember { mutableStateOf<Int?>(null) }
    var addingBlockDraft by remember { mutableStateOf<TrainingBlock?>(null) }
    var showTemplateDialog by remember { mutableStateOf(false) }

    val visibleGroups = remember(groups, selectedDisciplineId) {
        if (selectedDisciplineId.isBlank()) groups else groups.filter { it.disciplineId == selectedDisciplineId }
    }
    val selectedGroup = groups.firstOrNull { it.id == selectedGroupId } ?: visibleGroups.firstOrNull()
    val disciplineName = disciplines.firstOrNull { it.id == selectedGroup?.disciplineId }?.name
        ?.ifBlank { initialPlan.disciplineName } ?: initialPlan.disciplineName
    val blocksSum = remember(blocks) { blocks.sumOf { it.durationMinutes } }
    val dateValid = initialPlan.isTemplate || TrainingPlannerEngine.isValidIsoDate(planDate)
    val durationVal = durationStr.toLongOrNull() ?: 60L
    val durationValid = durationVal in TrainingPlannerEngine.MIN_DURATION_MINUTES..TrainingPlannerEngine.MAX_DURATION_MINUTES
    val isNew = initialPlan.id.isBlank()
    val isUnsavedAi = initialPlan.aiGenerated && isNew
    val isSavedPendingAi = initialPlan.aiGenerated && !isNew &&
        initialPlan.parsedApprovalStatus != TrainingPlanApprovalStatus.APPROVED
    val fieldColors = plannerFieldColors()

    fun buildDraft(): TrainingPlan {
        val grp = selectedGroup
        return initialPlan.copy(
            groupId = grp?.id.orEmpty(),
            groupName = grp?.name.orEmpty(),
            disciplineId = grp?.disciplineId ?: selectedDisciplineId,
            disciplineName = disciplineName,
            title = title.trim(),
            planDate = planDate.trim(),
            durationMinutes = durationVal,
            objective = objective.trim(),
            instructions = instructions.trim(),
            activitiesSummary = TrainingPlannerEngine.buildActivitiesSummary(blocks, ""),
            blocks = TrainingPlannerEngine.reindexBlocks(blocks)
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
                    IconButton(onClick = onBack, modifier = Modifier.testTag("planner_editor_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = WelcomeTextPrimary)
                    }
                },
                title = {
                    Text(
                        text = when {
                            initialPlan.isTemplate -> if (isNew) "Nueva plantilla" else "Editar plantilla"
                            isNew -> "Nuevo entrenamiento"
                            else -> "Editar entrenamiento"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    if (!initialPlan.isTemplate) {
                        IconButton(
                            onClick = { showTemplateDialog = true },
                            enabled = !busy && selectedGroup != null && title.trim().length >= 2 && objective.trim().length >= 2,
                            modifier = Modifier.testTag("planner_editor_save_template_icon")
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = "Guardar como plantilla", tint = WelcomeElectricCyan)
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = WelcomeMidnightNavy,
                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.2f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val baseValid = !busy && selectedGroup != null && title.trim().length >= 2 &&
                        objective.trim().length >= 2 && durationValid && dateValid

                    if (initialPlan.isTemplate) {
                        Button(
                            onClick = {
                                onSave(buildDraft(), selectedGroup, TrainingPlanStatus.TEMPLATE, true, initialPlan.templateName.ifBlank { title })
                            },
                            enabled = baseValid,
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("planner_editor_save_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Guardar plantilla")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onSave(buildDraft(), selectedGroup, TrainingPlanStatus.DRAFT, false, "") },
                            enabled = baseValid,
                            border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("planner_editor_save_draft_button")
                        ) {
                            Text(if (isUnsavedAi) "Guardar borrador IA" else "Borrador", color = WelcomeTextPrimary)
                        }
                        if (isSavedPendingAi) {
                            Button(
                                onClick = { onApproveSaved(initialPlan, selectedGroup) },
                                enabled = !busy && selectedGroup != null,
                                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("planner_editor_approve_button")
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Aprobar")
                            }
                        } else if (!isUnsavedAi) {
                            Button(
                                onClick = { onSave(buildDraft(), selectedGroup, TrainingPlanStatus.ACTIVE, false, "") },
                                enabled = baseValid,
                                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("planner_editor_publish_button")
                            ) {
                                Text("Publicar activo")
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (initialPlan.aiGenerated) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiNonMedicalDisclaimerBanner()
                            if (isUnsavedAi || isSavedPendingAi) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = GoldWarm.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, GoldWarm.copy(alpha = 0.55f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isUnsavedAi) {
                                            "Plan generado por IA: primero guárdalo como borrador tras revisar cada bloque. Luego podrás aprobarlo y publicarlo."
                                        } else {
                                            "Este borrador IA está pendiente de tu aprobación. No es visible para alumnos hasta pulsar Aprobar."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GoldAccent,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (disciplines.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Disciplina", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = selectedDisciplineId.isBlank(),
                                    onClick = { selectedDisciplineId = "" },
                                    label = { Text("Todas") },
                                    colors = plannerChipColors()
                                )
                                disciplines.forEach { d ->
                                    FilterChip(
                                        selected = selectedDisciplineId == d.id,
                                        onClick = {
                                            selectedDisciplineId = d.id
                                            val match = groups.firstOrNull { it.disciplineId == d.id }
                                            if (match != null) selectedGroupId = match.id
                                        },
                                        label = { Text(d.name) },
                                        colors = plannerChipColors()
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Grupo asignado *", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
                        if (visibleGroups.isEmpty()) {
                            Text("No hay grupos asignados para esta disciplina.", color = SportRed, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                visibleGroups.forEach { g ->
                                    FilterChip(
                                        selected = selectedGroup?.id == g.id,
                                        onClick = { selectedGroupId = g.id },
                                        label = { Text(g.name) },
                                        colors = plannerChipColors()
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(160) },
                        label = { Text("Título de la sesión *") },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth().testTag("planner_editor_title_input")
                    )
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = planDate,
                            onValueChange = { planDate = it.take(10) },
                            label = { Text("Fecha YYYY-MM-DD") },
                            singleLine = true,
                            isError = !dateValid,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = durationStr,
                            onValueChange = { durationStr = it.filter(Char::isDigit).take(3) },
                            label = { Text("Duración (min)") },
                            singleLine = true,
                            isError = !durationValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                    if (blocksSum > 0L && blocksSum != durationVal) {
                        TextButton(
                            onClick = {
                                durationStr = TrainingPlannerEngine.computeTotalDurationMinutes(blocks, durationVal).toString()
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Usar suma de bloques ($blocksSum min)", color = WelcomeElectricCyan)
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = objective,
                        onValueChange = { objective = it.take(500) },
                        label = { Text("Objetivo principal *") },
                        minLines = 2,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth().testTag("planner_editor_objective_input")
                    )
                }

                item {
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it.take(1500) },
                        label = { Text("Indicaciones generales (hidratación, seguridad, enfoque)") },
                        minLines = 3,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Estructura ordenada (${blocks.size} bloques · $blocksSum min)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = WelcomeTextPrimary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TrainingBlockType.entries.forEach { blockType ->
                                val accent = blockTypeAccent(blockType)
                                OutlinedButton(
                                    onClick = {
                                        addingBlockDraft = TrainingPlannerEngine.defaultEmptyBlock(
                                            type = blockType,
                                            disciplineHint = disciplineName,
                                            order = blocks.size
                                        )
                                    },
                                    enabled = blocks.size < TrainingPlannerEngine.MAX_BLOCKS_PER_PLAN,
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("planner_add_block_${blockType.name.lowercase()}")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(blockType.spanishLabel, color = WelcomeTextPrimary)
                                }
                            }
                        }
                    }
                }

                if (blocks.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WelcomeSurfaceDark,
                            border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.18f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Agrega bloques de calentamiento, ejercicios y descansos para construir el flujo de la sesión.",
                                style = MaterialTheme.typography.bodySmall,
                                color = WelcomeTextMuted,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    itemsIndexed(blocks, key = { idx, b -> "${b.id}_$idx" }) { index, block ->
                        EditableBlockCard(
                            index = index,
                            total = blocks.size,
                            block = block,
                            onMoveUp = { blocks = TrainingPlannerEngine.moveBlockUp(blocks, index) },
                            onMoveDown = { blocks = TrainingPlannerEngine.moveBlockDown(blocks, index) },
                            onEdit = { editingBlockIndex = index },
                            onDelete = {
                                val next = blocks.toMutableList().apply { removeAt(index) }
                                blocks = TrainingPlannerEngine.reindexBlocks(next)
                            }
                        )
                    }
                }
            }
        }
    }

    val editIdx = editingBlockIndex
    val activeDialogBlock = addingBlockDraft ?: editIdx?.let { blocks.getOrNull(it) }
    if (activeDialogBlock != null) {
        TrainingBlockEditorDialog(
            initial = activeDialogBlock,
            isEditing = editIdx != null,
            disciplineHint = disciplineName,
            onDismiss = {
                addingBlockDraft = null
                editingBlockIndex = null
            },
            onSave = { updated ->
                val mutable = blocks.toMutableList()
                if (editIdx != null && editIdx in mutable.indices) {
                    mutable[editIdx] = updated
                } else {
                    mutable.add(updated)
                }
                blocks = TrainingPlannerEngine.reindexBlocks(mutable)
                addingBlockDraft = null
                editingBlockIndex = null
            }
        )
    }

    if (showTemplateDialog) {
        SaveAsTemplateDialog(
            defaultName = title.ifBlank { "Plantilla formativa" },
            onDismiss = { showTemplateDialog = false },
            onConfirm = { tplName ->
                showTemplateDialog = false
                onSave(buildDraft().copy(id = ""), selectedGroup, TrainingPlanStatus.TEMPLATE, true, tplName)
            }
        )
    }
}

@Composable
private fun EditableBlockCard(
    index: Int,
    total: Int,
    block: TrainingBlock,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = blockTypeAccent(block.parsedType)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WelcomeSurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                DrillArtworkThumbnail(
                    imageKey = block.imageKey,
                    imageUrl = block.imageUrl,
                    blockType = block.parsedType,
                    contentDescription = block.name,
                    modifier = Modifier.size(width = 72.dp, height = 54.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${index + 1}. ${block.parsedType.spanishLabel} · ${block.durationMinutes} min · ${block.parsedDifficulty.spanishLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    Text(
                        text = block.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = WelcomeTextPrimary
                    )
                    if (block.objective.isNotBlank()) {
                        Text(block.objective, style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
                    }
                    if (block.material.isNotBlank()) {
                        Text("Material: ${block.material}", style = MaterialTheme.typography.labelSmall, color = WelcomeTextMuted)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMoveUp, enabled = index > 0) {
                    Icon(
                        Icons.Default.ArrowUpward,
                        contentDescription = "Subir bloque",
                        tint = if (index > 0) WelcomeTextPrimary else WelcomeTextMuted.copy(alpha = 0.35f)
                    )
                }
                IconButton(onClick = onMoveDown, enabled = index < total - 1) {
                    Icon(
                        Icons.Default.ArrowDownward,
                        contentDescription = "Bajar bloque",
                        tint = if (index < total - 1) WelcomeTextPrimary else WelcomeTextMuted.copy(alpha = 0.35f)
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Editar bloque", tint = WelcomeElectricCyan)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Eliminar bloque", tint = SportRed)
                }
            }
        }
    }
}
