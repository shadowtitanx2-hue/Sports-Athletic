package com.example.ui.teacher

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AiTrainingPlanProposal
import com.example.model.AiTrainingPlanRequest
import com.example.model.Category
import com.example.model.Discipline
import com.example.model.ExerciseDifficulty
import com.example.model.TrainingGroup
import com.example.model.TrainingPlannerAiUiState
import com.example.ui.components.AiNonMedicalDisclaimerBanner
import com.example.ui.components.TrainingPlanBlocksReadOnlyList
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.TrainingPlannerEngine

@Composable
fun AiTrainingPlanDialog(
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    categories: List<Category>,
    aiState: TrainingPlannerAiUiState,
    onDismiss: () -> Unit,
    onGenerate: (AiTrainingPlanRequest) -> Unit,
    onResetProposal: () -> Unit,
    onLoadDraft: (proposal: AiTrainingPlanProposal, group: TrainingGroup, disciplineName: String, durationMinutes: Long) -> Unit
) {
    var selectedGroupId by remember { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
    var durationStr by remember { mutableStateOf("60") }
    var focusObjective by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf(ExerciseDifficulty.INTERMEDIATE) }
    var material by remember { mutableStateOf("Balones, conos, petos") }
    var extraNotes by remember { mutableStateOf("") }

    val selectedGroup = groups.firstOrNull { it.id == selectedGroupId }
    val disciplineName = disciplines.firstOrNull { it.id == selectedGroup?.disciplineId }?.name
        ?.ifBlank { "Deporte formativo" } ?: "Deporte formativo"
    val category = categories.firstOrNull { it.id == selectedGroup?.categoryId }
    val categoryLabel = category?.name?.ifBlank { "Formativa" } ?: "Formativa"
    val ageRangeLabel = category?.ageRangeLabel?.ifBlank { "Edad formativa" } ?: "Edad formativa"
    val durationVal = durationStr.toLongOrNull() ?: 60L
    val durationValid = durationVal in TrainingPlannerEngine.MIN_DURATION_MINUTES..TrainingPlannerEngine.MAX_DURATION_MINUTES
    val fieldColors = plannerFieldColors()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeMidnightNavy,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = WelcomeElectricCyan)
                Text(stringResource(R.string.training_planner_ai_dialog_title), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AiNonMedicalDisclaimerBanner()

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WelcomeSurfaceDark,
                    border = BorderStroke(1.dp, WelcomeElectricCyan.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(16.dp))
                        Text(
                            text = stringResource(R.string.training_planner_ai_privacy_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = WelcomeTextSecondary
                        )
                    }
                }

                when (aiState) {
                    TrainingPlannerAiUiState.Loading -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = WelcomeElectricCyan)
                            Text("Diseñando propuesta formativa con IA...", color = WelcomeTextPrimary)
                            Text("Se cargará únicamente como borrador para tu revisión.", style = MaterialTheme.typography.bodySmall, color = WelcomeTextMuted)
                        }
                    }

                    is TrainingPlannerAiUiState.Success -> {
                        val proposal = aiState.proposal
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = WelcomeSurfaceElevated,
                            border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Vista previa (borrador pendiente de revisión)", style = MaterialTheme.typography.labelSmall, color = WelcomeElectricCyan, fontWeight = FontWeight.Bold)
                                Text(proposal.title.ifBlank { "Sesión propuesta" }, style = MaterialTheme.typography.titleMedium, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                if (proposal.objective.isNotBlank()) {
                                    Text("Objetivo: ${proposal.objective}", style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
                                }
                                if (proposal.instructions.isNotBlank()) {
                                    Text(proposal.instructions, style = MaterialTheme.typography.bodySmall, color = WelcomeTextMuted)
                                }
                                Text("Modelo: ${proposal.modelUsed}", style = MaterialTheme.typography.labelSmall, color = WelcomeTextMuted)
                            }
                        }
                        TrainingPlanBlocksReadOnlyList(blocks = proposal.blocks, darkSurface = true)
                    }

                    is TrainingPlannerAiUiState.Error, TrainingPlannerAiUiState.Idle -> {
                        if (aiState is TrainingPlannerAiUiState.Error) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SportRed.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, SportRed.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = aiState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WelcomeTextPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        Text("Grupo destino", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
                        if (groups.isEmpty()) {
                            Text("Necesitas al menos un grupo asignado para generar un plan.", color = SportRed)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                groups.forEach { g ->
                                    FilterChip(
                                        selected = selectedGroupId == g.id,
                                        onClick = { selectedGroupId = g.id },
                                        label = { Text(g.name) },
                                        colors = plannerChipColors()
                                    )
                                }
                            }
                            Text(
                                text = "Contexto enviado: $disciplineName · $categoryLabel ($ageRangeLabel) · ~${selectedGroup?.studentUids?.size?.coerceAtLeast(1) ?: 10} deportistas",
                                style = MaterialTheme.typography.labelSmall,
                                color = WelcomeTextMuted
                            )
                        }

                        OutlinedTextField(
                            value = durationStr,
                            onValueChange = { durationStr = it.filter(Char::isDigit).take(3) },
                            label = { Text("Duración total en minutos (15-360) *") },
                            singleLine = true,
                            isError = !durationValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = focusObjective,
                            onValueChange = { focusObjective = it.take(260) },
                            label = { Text("Enfoque / objetivo principal *") },
                            placeholder = { Text("Ej. Pase de pecho en movimiento y transición defensiva") },
                            minLines = 2,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth().testTag("ai_planner_objective_input")
                        )

                        Text("Nivel de dificultad", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExerciseDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = difficulty == diff,
                                    onClick = { difficulty = diff },
                                    label = { Text(diff.spanishLabel) },
                                    colors = plannerChipColors()
                                )
                            }
                        }

                        OutlinedTextField(
                            value = material,
                            onValueChange = { material = it.take(220) },
                            label = { Text("Material disponible") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = extraNotes,
                            onValueChange = { extraNotes = it.take(240) },
                            label = { Text("Notas opcionales (sin datos personales)") },
                            minLines = 2,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (aiState) {
                is TrainingPlannerAiUiState.Success -> {
                    Button(
                        onClick = {
                            if (selectedGroup != null) {
                                onLoadDraft(aiState.proposal, selectedGroup, disciplineName, durationVal)
                            }
                        },
                        enabled = selectedGroup != null,
                        colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("ai_planner_load_draft_button")
                    ) {
                        Text("Cargar borrador")
                    }
                }

                TrainingPlannerAiUiState.Loading -> {}

                else -> {
                    Button(
                        onClick = {
                            onGenerate(
                                AiTrainingPlanRequest(
                                    disciplineName = disciplineName,
                                    categoryLabel = categoryLabel,
                                    ageRangeLabel = ageRangeLabel,
                                    durationMinutes = durationVal,
                                    focusObjective = focusObjective,
                                    difficulty = difficulty,
                                    availableMaterial = material,
                                    groupSizeApprox = selectedGroup?.studentUids?.size?.coerceAtLeast(1) ?: 10,
                                    extraNotes = extraNotes
                                )
                            )
                        },
                        enabled = selectedGroup != null && durationValid && focusObjective.trim().length >= 3,
                        colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("ai_planner_generate_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Proponer")
                    }
                }
            }
        },
        dismissButton = {
            if (aiState is TrainingPlannerAiUiState.Success) {
                TextButton(onClick = onResetProposal, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Nueva consulta", color = WelcomeTextSecondary)
                }
            } else {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cerrar", color = WelcomeTextSecondary)
                }
            }
        }
    )
}
