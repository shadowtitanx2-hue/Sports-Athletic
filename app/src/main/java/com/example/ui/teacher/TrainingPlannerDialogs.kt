package com.example.ui.teacher

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ExerciseDifficulty
import com.example.model.TrainingBlock
import com.example.model.TrainingBlockType
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.TrainingPlannerCatalog
import com.example.ui.components.DrillArtworkThumbnail
import com.example.ui.components.blockTypeAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.LimaTime
import com.example.util.TrainingPlannerEngine

@Composable
internal fun plannerFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = WelcomeTextPrimary,
    unfocusedTextColor = WelcomeTextPrimary,
    cursorColor = WelcomeElectricCyan,
    focusedBorderColor = WelcomeElectricVioletBright,
    unfocusedBorderColor = WelcomeBorderSoft.copy(alpha = 0.28f),
    focusedLabelColor = WelcomeVioletGlow,
    unfocusedLabelColor = WelcomeTextMuted,
    focusedPlaceholderColor = WelcomeTextMuted,
    unfocusedPlaceholderColor = WelcomeTextMuted,
    focusedContainerColor = WelcomeSurfaceDark,
    unfocusedContainerColor = WelcomeSurfaceDark,
    errorBorderColor = SportRed,
    errorLabelColor = SportRed
)

@Composable
internal fun plannerChipColors(selectedColor: Color = WelcomeElectricViolet): SelectableChipColors =
    FilterChipDefaults.filterChipColors(
        containerColor = WelcomeSurfaceDark,
        labelColor = WelcomeTextSecondary,
        selectedContainerColor = selectedColor.copy(alpha = 0.34f),
        selectedLabelColor = WelcomeTextPrimary,
        iconColor = WelcomeTextMuted,
        selectedLeadingIconColor = WelcomeTextPrimary
    )

@Composable
fun TrainingBlockEditorDialog(
    initial: TrainingBlock,
    isEditing: Boolean,
    disciplineHint: String,
    onDismiss: () -> Unit,
    onSave: (TrainingBlock) -> Unit
) {
    var type by remember { mutableStateOf(initial.parsedType) }
    var name by remember { mutableStateOf(initial.name) }
    var durationStr by remember { mutableStateOf(initial.durationMinutes.toString()) }
    var difficulty by remember { mutableStateOf(initial.parsedDifficulty) }
    var description by remember { mutableStateOf(initial.description) }
    var objective by remember { mutableStateOf(initial.objective) }
    var material by remember { mutableStateOf(initial.material) }
    var instructions by remember { mutableStateOf(initial.instructions) }
    var imageKey by remember { mutableStateOf(initial.imageKey) }
    var imageUrl by remember { mutableStateOf(initial.imageUrl) }

    val urlInvalid = imageUrl.isNotBlank() && !TrainingPlannerEngine.isValidHttpsImageUrl(imageUrl)
    val durationVal = durationStr.toLongOrNull() ?: 0L
    val canSave = name.trim().length >= 2 && durationVal in 1L..180L && !urlInvalid
    val fieldColors = plannerFieldColors()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeMidnightNavy,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        title = {
            Text(
                text = if (isEditing) stringResource(R.string.training_planner_edit_block_title)
                else stringResource(R.string.training_planner_new_block_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Tipo de bloque", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TrainingBlockType.entries.forEach { entry ->
                        FilterChip(
                            selected = type == entry,
                            onClick = {
                                type = entry
                                if (imageKey.isNotBlank()) {
                                    imageKey = TrainingPlannerCatalog.defaultKeyFor(entry, disciplineHint)
                                }
                            },
                            label = { Text(entry.spanishLabel) },
                            colors = plannerChipColors(blockTypeAccent(entry))
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(120) },
                    label = { Text("Nombre de la actividad *") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("block_editor_name_input")
                )

                OutlinedTextField(
                    value = durationStr,
                    onValueChange = { durationStr = it.filter(Char::isDigit).take(3) },
                    label = { Text("Duración en minutos (1-180) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Dificultad", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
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
                    value = objective,
                    onValueChange = { objective = it.take(300) },
                    label = { Text("Objetivo técnico o formativo") },
                    minLines = 2,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(500) },
                    label = { Text("Descripción de la dinámica") },
                    minLines = 2,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = material,
                    onValueChange = { material = it.take(240) },
                    label = { Text("Material necesario (ej. conos, balones)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it.take(500) },
                    label = { Text("Indicaciones de ejecución") },
                    minLines = 2,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Ilustración local opcional", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ArtworkOptionTile(
                        label = "Sin imagen",
                        selected = imageKey.isBlank(),
                        imageKey = "",
                        blockType = type,
                        onClick = { imageKey = "" }
                    )
                    TrainingPlannerCatalog.LOCAL_ARTWORKS.forEach { art ->
                        ArtworkOptionTile(
                            label = art.label,
                            selected = imageKey == art.key,
                            imageKey = art.key,
                            blockType = type,
                            onClick = { imageKey = art.key }
                        )
                    }
                }

                OutlinedTextField(
                    value = imageUrl,
                    onValueChange = { imageUrl = it.take(TrainingPlannerEngine.MAX_IMAGE_URL_LENGTH) },
                    label = { Text("URL HTTPS opcional de imagen") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    isError = urlInvalid,
                    supportingText = if (urlInvalid) {
                        { Text("Debe iniciar con https:// y tener un dominio válido.", color = SportRed) }
                    } else null,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            type = type.name,
                            name = name.trim(),
                            durationMinutes = durationVal.coerceIn(1L, 180L),
                            difficulty = difficulty.name,
                            description = description.trim(),
                            objective = objective.trim(),
                            material = material.trim(),
                            instructions = instructions.trim(),
                            imageKey = imageKey,
                            imageUrl = imageUrl.trim()
                        )
                    )
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.heightIn(min = 48.dp).testTag("block_editor_save_button")
            ) {
                Text(stringResource(R.string.training_planner_save_block))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}

@Composable
private fun ArtworkOptionTile(
    label: String,
    selected: Boolean,
    imageKey: String,
    blockType: TrainingBlockType,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        modifier = Modifier
            .width(84.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (selected) WelcomeIndigoDeep else WelcomeSurfaceDark,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) WelcomeElectricCyan else WelcomeBorderSoft.copy(alpha = 0.2f)
        )
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (imageKey.isNotBlank()) {
                DrillArtworkThumbnail(
                    imageKey = imageKey,
                    imageUrl = "",
                    blockType = blockType,
                    contentDescription = label,
                    modifier = Modifier.size(width = 70.dp, height = 48.dp)
                )
            } else {
                Surface(
                    modifier = Modifier
                        .size(width = 70.dp, height = 48.dp)
                        .background(WelcomeSurfaceElevated, RoundedCornerShape(8.dp)),
                    shape = RoundedCornerShape(8.dp),
                    color = WelcomeSurfaceElevated
                ) {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("—", color = WelcomeTextMuted, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) WelcomeTextPrimary else WelcomeTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CancelTrainingPlanDialog(
    planTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeMidnightNavy,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        title = { Text("Cancelar sesión", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Indica el motivo de cancelación para \"$planTitle\". Quedará registrada en el historial.")
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(300) },
                    label = { Text("Motivo (mínimo 3 caracteres) *") },
                    minLines = 2,
                    colors = plannerFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.trim()) },
                enabled = reason.trim().length >= 3,
                colors = ButtonDefaults.buttonColors(containerColor = SportRed),
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_cancel_plan_button")
            ) {
                Text("Confirmar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Volver", color = WelcomeTextSecondary)
            }
        }
    )
}

@Composable
fun SaveAsTemplateDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(defaultName.take(120)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeMidnightNavy,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        title = { Text("Guardar como plantilla", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Podrás reutilizar esta estructura y sus bloques en futuras sesiones. Las plantillas no son visibles para los alumnos.")
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(120) },
                    label = { Text("Nombre de la plantilla *") },
                    singleLine = true,
                    colors = plannerFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Guardar plantilla")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}

@Composable
fun UseTemplateDialog(
    template: TrainingPlan,
    groups: List<TrainingGroup>,
    onDismiss: () -> Unit,
    onConfirm: (TrainingGroup, String) -> Unit
) {
    var selectedGroupId by remember {
        mutableStateOf(
            groups.firstOrNull { it.id == template.groupId }?.id ?: groups.firstOrNull()?.id.orEmpty()
        )
    }
    var dateIso by remember { mutableStateOf(LimaTime.todayDateStr()) }
    val selectedGroup = groups.firstOrNull { it.id == selectedGroupId }
    val dateValid = TrainingPlannerEngine.isValidIsoDate(dateIso)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeMidnightNavy,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        title = { Text("Crear sesión desde plantilla", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Plantilla: ${template.templateName.ifBlank { template.title }} (${template.blocks.size} bloques)")
                Text("Grupo destino", style = MaterialTheme.typography.labelMedium, color = WelcomeVioletGlow)
                if (groups.isEmpty()) {
                    Text("No tienes grupos asignados para aplicar esta plantilla.", color = SportRed)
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
                }
                OutlinedTextField(
                    value = dateIso,
                    onValueChange = { dateIso = it.take(10) },
                    label = { Text("Fecha (YYYY-MM-DD) *") },
                    singleLine = true,
                    isError = !dateValid,
                    supportingText = if (!dateValid) {
                        { Text("Formato esperado: YYYY-MM-DD", color = SportRed) }
                    } else null,
                    colors = plannerFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (selectedGroup != null) onConfirm(selectedGroup, dateIso.trim()) },
                enabled = selectedGroup != null && dateValid,
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Crear borrador")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}

@Composable
fun DeleteTrainingPlanDialog(
    plan: TrainingPlan,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeMidnightNavy,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        title = { Text(if (plan.isTemplate) "Eliminar plantilla" else "Eliminar plan", fontWeight = FontWeight.Bold) },
        text = { Text("¿Seguro que deseas eliminar \"${plan.templateName.ifBlank { plan.title }}\"? Esta acción no se puede deshacer.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = SportRed),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Eliminar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}
