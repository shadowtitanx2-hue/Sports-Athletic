package com.example.ui.teacher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.VideoAnalysisAdapter
import com.example.model.AiSessionPlanDraftUiState
import com.example.model.AiTrainingPlanProposal
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.SportsTvItem
import com.example.model.TrainingAnalysisUiState
import com.example.model.TrainingGroup
import com.example.model.VideoAnalysisPipelineStep
import com.example.model.VideoAnalysisProposalRecord
import com.example.model.VideoAnalysisRequest
import com.example.model.VideoAnalysisResult
import com.example.model.VideoAnalysisReviewStatus
import com.example.model.VideoAnalysisSafetyGuard
import com.example.security.FeatureFlags
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SalStatusPill
import com.example.ui.components.salDarkChipColors
import com.example.ui.components.salDarkFieldColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.DataInconsistencyItem
import com.example.util.InconsistencySeverity
import com.example.util.LimaTime
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
internal fun EditableSessionPlanCard(
    state: AiSessionPlanDraftUiState,
    selectedGroup: TrainingGroup?,
    disciplineName: String,
    onGenerate: (durationMinutes: Int, objective: String, material: String) -> Unit,
    onSaveDraft: (title: String, objective: String, instructions: String, proposal: AiTrainingPlanProposal) -> Unit
) {
    var durationText by remember { mutableStateOf("60") }
    var objectiveInput by remember { mutableStateOf("") }
    var materialInput by remember { mutableStateOf("Balones, conos") }

    SalDarkCard(
        accentColor = WelcomeElectricViolet.copy(alpha = 0.65f),
        modifier = Modifier.testTag("ai_session_plan_card")
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Plan de sesión editable (IA)", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            SalStatusPill("SOLO BORRADOR", GoldAccent)
        }
        Text(
            "Genera una estructura con calentamiento, ejercicios y descansos. Nunca se publica automáticamente.",
            color = WelcomeTextMuted,
            style = MaterialTheme.typography.labelSmall
        )
        OutlinedTextField(
            value = durationText,
            onValueChange = { durationText = it.filter(Char::isDigit).take(3) },
            label = { Text("Duración (minutos)") },
            singleLine = true,
            colors = salDarkFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("ai_plan_duration_input")
        )
        OutlinedTextField(
            value = objectiveInput,
            onValueChange = { objectiveInput = it },
            label = { Text("Objetivo de la sesión *") },
            placeholder = { Text("Ej. Sesión de baloncesto: pases y tiro en bandeja") },
            singleLine = true,
            colors = salDarkFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("ai_plan_objective_input")
        )
        OutlinedTextField(
            value = materialInput,
            onValueChange = { materialInput = it },
            label = { Text("Material disponible") },
            singleLine = true,
            colors = salDarkFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            enabled = state !is AiSessionPlanDraftUiState.Loading && objectiveInput.trim().length >= 3,
            onClick = {
                val mins = durationText.toIntOrNull()?.coerceIn(15, 180) ?: 60
                onGenerate(mins, objectiveInput.trim(), materialInput.trim())
            },
            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_plan_generate_button")
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(if (state is AiSessionPlanDraftUiState.Loading) "Proponiendo plan..." else "Proponer estructura con IA")
        }

        when (state) {
            is AiSessionPlanDraftUiState.Idle -> Unit
            is AiSessionPlanDraftUiState.Loading -> CircularProgressIndicator(color = WelcomeElectricCyan, modifier = Modifier.size(24.dp))
            is AiSessionPlanDraftUiState.Error -> Text(state.message, color = SportRed, style = MaterialTheme.typography.bodySmall)
            is AiSessionPlanDraftUiState.Ready -> {
                val p = state.proposal
                var editTitle by remember(p) { mutableStateOf(p.title) }
                var editObjective by remember(p) { mutableStateOf(p.objective) }
                var editInstructions by remember(p) { mutableStateOf(p.instructions) }

                OutlinedTextField(
                    value = editTitle,
                    onValueChange = { editTitle = it },
                    label = { Text("Título editable") },
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = editObjective,
                    onValueChange = { editObjective = it },
                    label = { Text("Objetivo editable") },
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = editInstructions,
                    onValueChange = { editInstructions = it },
                    label = { Text("Indicaciones de seguridad") },
                    minLines = 2,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                p.blocks.forEachIndexed { idx, blk ->
                    Text(
                        "${idx + 1}. [${blk.type}] ${blk.name} — ${blk.durationMinutes} min (${blk.material.ifBlank { "sin material" }})",
                        color = WelcomeTextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(p.disclaimer, color = GoldAccent, style = MaterialTheme.typography.labelSmall)
                OutlinedButton(
                    enabled = selectedGroup != null,
                    onClick = { onSaveDraft(editTitle, editObjective, editInstructions, p) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_plan_save_draft_button")
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(
                        if (selectedGroup != null) "Guardar como borrador (${selectedGroup.name})"
                        else "Selecciona un grupo arriba para guardar",
                        color = WelcomeElectricCyan
                    )
                }
            }
        }
    }
}

@Composable
internal fun TrainingIntelligenceCard(
    sessions: List<ClassSession>,
    state: TrainingAnalysisUiState,
    onSelectSession: (ClassSession) -> Unit,
    onSummarizeWithAi: () -> Unit
) {
    SalDarkCard(
        accentColor = WelcomeElectricCyan.copy(alpha = 0.55f),
        modifier = Modifier.testTag("ai_training_analysis_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Analytics, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(18.dp))
            Text("Análisis de entrenamiento (datos reales)", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
        }
        Text(
            "Usa únicamente registros reales de asistencia, plan, evaluaciones y SPORTS TV. Señala explícitamente cualquier dato faltante.",
            color = WelcomeTextMuted,
            style = MaterialTheme.typography.labelSmall
        )
        if (sessions.isEmpty()) {
            Text("No hay sesiones disponibles para analizar.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
        } else {
            val selectedId = (state as? TrainingAnalysisUiState.Computed)?.summary?.sessionId
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sessions.sortedByDescending { it.sessionDate }.take(12), key = { it.id }) { s ->
                    FilterChip(
                        selected = selectedId == s.id,
                        onClick = { onSelectSession(s) },
                        label = { Text("${s.sessionDate} · ${s.groupName.take(16)}") },
                        colors = salDarkChipColors(),
                        modifier = Modifier.testTag("ai_analyze_session_${s.id}")
                    )
                }
            }
        }
        if (state is TrainingAnalysisUiState.Computed) {
            val sum = state.summary
            val attText = sum.attendanceRatePct?.let { "$it% (${sum.presentCount} P, ${sum.lateCount} T, ${sum.excusedCount} J, ${sum.absentCount} F)" }
                ?: "Sin datos"
            val evalText = sum.averageEvaluationScore?.let { "$it/20 (${sum.evaluationCount} reg.)" } ?: "Sin datos"
            Text("${sum.groupName} · ${sum.sessionDate} · ${sum.durationMinutes} min", color = WelcomeTextPrimary, fontWeight = FontWeight.SemiBold)
            Text("Asistencia: $attText", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
            Text("Evaluaciones: $evalText · Vídeos vinculados: ${sum.linkedVideoCount}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
            if (sum.planTitle.isNotBlank()) {
                Text("Plan: ${sum.planTitle}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (sum.missingDataNotes.isNotEmpty()) {
                Text("Datos faltantes detectados:", color = GoldAccent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                sum.missingDataNotes.forEach { note ->
                    Text("• $note", color = GoldAccent, style = MaterialTheme.typography.labelSmall)
                }
            }
            OutlinedButton(
                enabled = !state.aiLoading,
                onClick = onSummarizeWithAi,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_training_summarize_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (state.aiLoading) "Redactando resumen..." else "Redactar resumen con IA", color = WelcomeElectricCyan)
            }
            state.aiError?.let { Text(it, color = SportRed, style = MaterialTheme.typography.bodySmall) }
            state.aiDraft?.let { draft ->
                Text(draft.title, color = WelcomeElectricCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                Text(draft.summary, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                draft.bulletPoints.forEach { Text("• $it", color = WelcomeTextPrimary, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

@Composable
internal fun AdminInconsistenciesCard(
    inconsistencies: List<DataInconsistencyItem>,
    onPrepareAiSummary: (List<DataInconsistencyItem>) -> Unit
) {
    SalDarkCard(
        accentColor = if (inconsistencies.any { it.severity == InconsistencySeverity.HIGH }) SportRed.copy(alpha = 0.7f) else GoldAccent.copy(alpha = 0.55f),
        modifier = Modifier.testTag("ai_admin_inconsistencies_card")
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp))
                Text("Inconsistencias detectadas", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
            }
            SalStatusPill("${inconsistencies.size} hallazgo(s)", if (inconsistencies.isEmpty()) WelcomeElectricCyan else GoldAccent)
        }
        Text(
            "Solo lectura consultiva. La IA nunca modifica roles, permisos ni pagos.",
            color = WelcomeTextMuted,
            style = MaterialTheme.typography.labelSmall
        )
        if (inconsistencies.isEmpty()) {
            Text("No se detectaron registros incompletos ni inconsistencias críticas.", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
        } else {
            inconsistencies.take(8).forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("[${item.severity.labelEs}] ${item.title}", color = if (item.severity == InconsistencySeverity.HIGH) SportRed else GoldAccent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(item.detail, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("Acción sugerida: ${item.recommendedAction}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
            OutlinedButton(
                onClick = { onPrepareAiSummary(inconsistencies) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_inconsistencies_summary_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Preparar resumen con IA", color = GoldAccent)
            }
        }
    }
}

@Composable
internal fun EnhancedVideoAnalysisCard(
    selectedGroup: TrainingGroup?,
    disciplines: List<Discipline>,
    sessions: List<ClassSession>,
    sportsTvItems: List<SportsTvItem>,
    savedProposals: List<VideoAnalysisProposalRecord>,
    videoAnalysisAdapter: VideoAnalysisAdapter,
    onSaveProposal: (VideoAnalysisProposalRecord) -> Unit,
    onFeedback: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var videoDraftId by remember { mutableStateOf("") }
    var videoFocus by remember { mutableStateOf("") }
    var videoNotes by remember { mutableStateOf("") }
    var seasonLabel by remember { mutableStateOf("2026") }
    var exerciseType by remember { mutableStateOf("") }
    var selectedSessionId by remember { mutableStateOf("") }
    var selectedDisciplineId by remember(selectedGroup) { mutableStateOf(selectedGroup?.disciplineId.orEmpty()) }
    var videoContainsMinors by remember { mutableStateOf(true) }
    var videoConsentVerified by remember { mutableStateOf(false) }
    var videoSubmitting by remember { mutableStateOf(false) }
    var videoSafetyError by remember { mutableStateOf<String?>(null) }
    var videoInfraMessage by remember { mutableStateOf<String?>(null) }
    var videoResult by remember { mutableStateOf<VideoAnalysisResult?>(null) }
    var showPipeline by remember { mutableStateOf(false) }

    SalDarkCard(
        accentColor = GoldAccent.copy(alpha = 0.55f),
        modifier = Modifier.testTag("sports_ai_video_card")
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Análisis de vídeo con IA", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            SalStatusPill(
                text = when {
                    videoAnalysisAdapter.isVideoAnalysisBackendConfigured() -> "ACTIVO"
                    !FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED -> "FLAG DESACTIVADA"
                    else -> "PENDIENTE"
                },
                accent = if (videoAnalysisAdapter.isVideoAnalysisBackendConfigured()) WelcomeElectricCyan else GoldAccent
            )
        }
        Text(
            "AI_VIDEO_ANALYSIS_ENABLED=${FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED}. Flujo obligatorio: AI_GENERATED → PENDING_REVIEW → TEACHER_APPROVED / REJECTED. Nunca altera rankings oficiales.",
            color = WelcomeTextMuted,
            style = MaterialTheme.typography.labelSmall
        )
        OutlinedButton(
            onClick = { showPipeline = !showPipeline },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(if (showPipeline) "Ocultar pipeline (9 pasos)" else "Ver pipeline operativo (9 pasos)", color = WelcomeElectricCyan)
        }
        if (showPipeline) {
            VideoAnalysisPipelineStep.entries.forEach { step ->
                val tag = if (step.requiresBackend) "[Requiere backend]" else "[Local]"
                Text("${step.stepNumber}. ${step.labelEs} $tag", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (sportsTvItems.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sportsTvItems.take(10), key = { it.id }) { item ->
                    FilterChip(
                        selected = videoDraftId == item.id,
                        onClick = {
                            videoDraftId = item.id
                            videoContainsMinors = item.containsMinors
                            videoConsentVerified = item.consentVerified
                            if (item.disciplineId.isNotBlank()) selectedDisciplineId = item.disciplineId
                            if (item.linkedSessionId.isNotBlank()) selectedSessionId = item.linkedSessionId
                            videoSafetyError = null
                            videoInfraMessage = null
                        },
                        label = { Text(item.title.take(24)) },
                        colors = salDarkChipColors()
                    )
                }
            }
        }
        OutlinedTextField(
            value = videoDraftId,
            onValueChange = { videoDraftId = it; videoSafetyError = null; videoInfraMessage = null },
            label = { Text("ID de vídeo o borrador local *") },
            singleLine = true,
            colors = salDarkFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("ai_video_draft_id_input")
        )
        if (disciplines.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(disciplines, key = { it.id }) { d ->
                    FilterChip(
                        selected = selectedDisciplineId == d.id,
                        onClick = { selectedDisciplineId = d.id },
                        label = { Text(d.name) },
                        colors = salDarkChipColors()
                    )
                }
            }
        }
        if (sessions.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sessions.sortedByDescending { it.sessionDate }.take(8), key = { it.id }) { s ->
                    FilterChip(
                        selected = selectedSessionId == s.id,
                        onClick = { selectedSessionId = if (selectedSessionId == s.id) "" else s.id },
                        label = { Text("${s.sessionDate} · ${s.groupName.take(12)}") },
                        colors = salDarkChipColors()
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = seasonLabel,
                onValueChange = { seasonLabel = it.take(16) },
                label = { Text("Temporada") },
                singleLine = true,
                colors = salDarkFieldColors(),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = exerciseType,
                onValueChange = { exerciseType = it.take(60) },
                label = { Text("Tipo de ejercicio") },
                singleLine = true,
                colors = salDarkFieldColors(),
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = videoFocus,
            onValueChange = { videoFocus = it; videoSafetyError = null; videoInfraMessage = null },
            label = { Text("Foco técnico del análisis *") },
            placeholder = { Text("Ej. Mecánica de tiro libre y espaciado ofensivo") },
            singleLine = true,
            colors = salDarkFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("ai_video_focus_input")
        )
        OutlinedTextField(
            value = videoNotes,
            onValueChange = { videoNotes = it; videoSafetyError = null },
            label = { Text("Notas adicionales (opcional)") },
            minLines = 2,
            colors = salDarkFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Incluye menores", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
            Switch(checked = videoContainsMinors, onCheckedChange = { videoContainsMinors = it; videoSafetyError = null })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Consentimiento verificado", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
            Switch(checked = videoConsentVerified, onCheckedChange = { videoConsentVerified = it; videoSafetyError = null })
        }
        Button(
            enabled = !videoSubmitting,
            onClick = {
                scope.launch {
                    videoSubmitting = true
                    videoSafetyError = null
                    videoInfraMessage = null
                    val today = LimaTime.todayDateStr()
                    val req = VideoAnalysisRequest(
                        videoDraftId = videoDraftId.trim(),
                        groupId = selectedGroup?.id.orEmpty(),
                        focusArea = videoFocus.trim(),
                        promptNotes = videoNotes.trim(),
                        containsMinors = videoContainsMinors,
                        consentVerified = videoConsentVerified,
                        disciplineId = selectedDisciplineId,
                        sessionId = selectedSessionId,
                        seasonLabel = seasonLabel.trim().ifBlank { "2026" },
                        exerciseType = exerciseType.trim(),
                        createdAtIso = today
                    )
                    videoAnalysisAdapter.submitAnalysis(req).fold(
                        onSuccess = { res ->
                            videoResult = res
                            onSaveProposal(
                                VideoAnalysisProposalRecord(
                                    id = "vprop_${UUID.randomUUID().toString().take(8)}",
                                    videoDraftId = req.videoDraftId,
                                    groupId = req.groupId,
                                    disciplineId = req.disciplineId,
                                    sessionId = req.sessionId,
                                    seasonLabel = req.seasonLabel,
                                    exerciseType = req.exerciseType,
                                    focusArea = req.focusArea,
                                    sourceOrigin = res.sourceOrigin,
                                    statusLabel = res.status.labelEs,
                                    createdAtIso = today
                                )
                            )
                            onFeedback("Análisis recibido en estado ${res.status.labelEs}.")
                        },
                        onFailure = { err ->
                            if (err is SecurityException || err is IllegalArgumentException) {
                                videoSafetyError = err.localizedMessage ?: "Solicitud bloqueada por política de seguridad."
                            } else {
                                videoInfraMessage = err.localizedMessage
                                    ?: "PENDIENTE DE INFRAESTRUCTURA: backend de análisis de vídeo no conectado."
                                onSaveProposal(
                                    VideoAnalysisProposalRecord(
                                        id = "vprop_${UUID.randomUUID().toString().take(8)}",
                                        videoDraftId = req.videoDraftId,
                                        groupId = req.groupId,
                                        disciplineId = req.disciplineId,
                                        sessionId = req.sessionId,
                                        seasonLabel = req.seasonLabel,
                                        exerciseType = req.exerciseType,
                                        focusArea = req.focusArea,
                                        sourceOrigin = req.sourceOrigin,
                                        statusLabel = "Borrador local (sin backend)",
                                        createdAtIso = today
                                    )
                                )
                            }
                        }
                    )
                    videoSubmitting = false
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_video_submit_button")
        ) {
            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text(if (videoSubmitting) "Validando solicitud..." else "Solicitar análisis de vídeo")
        }
        videoSafetyError?.let { Text(it, color = SportRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("ai_video_safety_error")) }
        videoInfraMessage?.let { SalInfoBanner(Icons.Default.Shield, "PENDIENTE DE INFRAESTRUCTURA", it, GoldAccent) }
        videoResult?.let { res ->
            SalDarkCard(accentColor = WelcomeElectricCyan.copy(alpha = 0.7f)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Resultado para revisión docente", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    SalStatusPill(res.status.labelEs, if (res.status == VideoAnalysisReviewStatus.TEACHER_APPROVED) WelcomeElectricCyan else GoldAccent)
                }
                if (res.sessionSummary.isNotBlank()) Text(res.sessionSummary, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                res.technicalObservations.forEach { Text("• $it", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall) }
                Text("Origen: ${res.sourceOrigin} · ${res.disclaimer}", color = GoldAccent, style = MaterialTheme.typography.labelSmall)
                val canApprove = VideoAnalysisSafetyGuard.canTransitionReviewStatus(res.status, VideoAnalysisReviewStatus.TEACHER_APPROVED)
                val canReject = VideoAnalysisSafetyGuard.canTransitionReviewStatus(res.status, VideoAnalysisReviewStatus.REJECTED)
                if (canApprove || canReject) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            enabled = canApprove,
                            onClick = {
                                videoResult = res.copy(status = VideoAnalysisReviewStatus.TEACHER_APPROVED)
                                onFeedback("Análisis marcado como aprobado por profesor (sin modificar estadísticas oficiales).")
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ai_video_approve_button")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Aprobar", color = WelcomeElectricCyan)
                        }
                        OutlinedButton(
                            enabled = canReject,
                            onClick = {
                                videoResult = res.copy(status = VideoAnalysisReviewStatus.REJECTED)
                                onFeedback("Análisis marcado como rechazado.")
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("ai_video_reject_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = SportRed, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Rechazar", color = SportRed)
                        }
                    }
                }
            }
        }
        if (savedProposals.isNotEmpty()) {
            Text("Propuestas registradas localmente (${savedProposals.size})", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            savedProposals.take(5).forEach { p ->
                Text("• ${p.createdAtIso} · ${p.videoDraftId} (${p.seasonLabel}) — ${p.statusLabel}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
