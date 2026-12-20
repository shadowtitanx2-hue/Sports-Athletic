package com.example.ui.teacher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.LocalPreferencesStore
import com.example.data.PendingBackendVideoAnalysisAdapter
import com.example.data.VideoAnalysisAdapter
import com.example.model.AiSessionPlanDraftUiState
import com.example.model.AiTrainingPlanProposal
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.SportsAiHubUiState
import com.example.model.SportsAiTaskType
import com.example.model.SportsTvItem
import com.example.model.StudentProfile
import com.example.model.TrainingAnalysisUiState
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SalStatusPill
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.components.salDarkChipColors
import com.example.ui.components.salDarkFieldColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.AiPiiSanitizer
import com.example.util.DataInconsistencyItem
import com.example.util.ExternalIntentHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Centralized, role-gated Institutional AI Hub powered by Firebase AI Logic.
 * - TEACHER: drafting, editable session plan generator (saved only as DRAFT), real-data training analysis, video analysis guard.
 * - ADMIN: all coaching tools plus advisory inconsistency detection & executive draft tasks (never mutates roles/payments).
 * - STUDENT: strictly age-appropriate educational sports assistant (hides video analysis, plan creator, and admin tools).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SportsAiHubScreen(
    stateFlow: StateFlow<SportsAiHubUiState>,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    students: List<StudentProfile>,
    sportsTvItems: List<SportsTvItem> = emptyList(),
    videoAnalysisAdapter: VideoAnalysisAdapter = remember { PendingBackendVideoAnalysisAdapter() },
    role: UserRole = UserRole.TEACHER,
    sessions: List<ClassSession> = emptyList(),
    inconsistencies: List<DataInconsistencyItem> = emptyList(),
    sessionPlanStateFlow: StateFlow<AiSessionPlanDraftUiState> = remember { MutableStateFlow(AiSessionPlanDraftUiState.Idle) },
    trainingAnalysisStateFlow: StateFlow<TrainingAnalysisUiState> = remember { MutableStateFlow(TrainingAnalysisUiState.Idle) },
    onGenerateSessionPlan: ((disciplineName: String, durationMinutes: Int, objective: String, material: String) -> Unit)? = null,
    onSaveSessionPlanDraft: ((title: String, objective: String, instructions: String, proposal: AiTrainingPlanProposal, group: TrainingGroup?) -> Unit)? = null,
    onAnalyzeSession: ((ClassSession) -> Unit)? = null,
    onSummarizeSessionWithAi: (() -> Unit)? = null,
    onGenerateWithContext: ((SportsAiTaskType, String, String, String, String) -> Unit)? = null,
    onGenerate: (SportsAiTaskType, String, String, String) -> Unit,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { LocalPreferencesStore(context) }
    val savedProposals by prefs.videoAnalysisProposals.collectAsStateWithLifecycle(initialValue = emptyList())
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val state by stateFlow.collectAsStateWithLifecycle()
    val planState by sessionPlanStateFlow.collectAsStateWithLifecycle()
    val analysisState by trainingAnalysisStateFlow.collectAsStateWithLifecycle()

    val isStudent = role == UserRole.STUDENT
    val isAdmin = role.isAdminAccess
    val isStaff = isAdmin || role == UserRole.TEACHER

    val allowedTasks = remember(role) { SportsAiTaskType.allowedFor(role) }
    var task by remember(allowedTasks) {
        mutableStateOf(allowedTasks.firstOrNull() ?: SportsAiTaskType.APP_HELP)
    }
    var selectedGroup by remember { mutableStateOf<TrainingGroup?>(groups.firstOrNull()) }
    var promptText by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val pseudoMap = remember(students, isStudent) {
        if (isStudent) AiPiiSanitizer.buildPseudonymMap(emptyList())
        else AiPiiSanitizer.buildPseudonymMap(students.map { it.userId.ifBlank { it.id } to it.fullName })
    }
    val uidToName = remember(students, isStudent) {
        if (isStudent) emptyMap()
        else students.associate { it.userId.ifBlank { it.id } to it.fullName }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = if (isStudent) "Asistente Educativo IA" else "Centro de IA Deportivo",
                subtitle = if (isStudent) {
                    "Apoyo educativo seguro (no reemplaza a tu profesor)"
                } else {
                    "Borradores formativos con revisión humana obligatoria"
                },
                onBack = onBack,
                backTag = "sports_ai_back_button"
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
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 860.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SalInfoBanner(
                        icon = if (isStudent) Icons.Default.School else Icons.Default.Shield,
                        title = if (isStudent) "Modo educativo para estudiantes" else "Privacidad y uso responsable (no médico)",
                        body = if (isStudent) {
                            "Resuelve dudas sobre reglas, fundamentos del baloncesto y cómo leer tu plan o tus propias estadísticas. No reemplaza a tu entrenador, no da diagnósticos médicos y no muestra datos de otros compañeros."
                        } else {
                            "Los nombres de deportistas se seudonimizan localmente y se omiten correos, teléfonos y DNI antes de consultar Firebase AI Logic. No se emiten diagnósticos médicos ni se modifican registros o pagos automáticamente."
                        },
                        accent = if (isStudent) WelcomeElectricCyan else GoldAccent
                    )
                }

                item {
                    SalDarkCard {
                        Text(
                            text = if (isStudent) "¿Sobre qué quieres aprender?" else "Tipo de tarea / borrador",
                            color = WelcomeTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            allowedTasks.forEach { t ->
                                FilterChip(
                                    selected = task == t,
                                    onClick = { task = t },
                                    label = { Text(t.spanishLabel) },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("ai_task_${t.name.lowercase()}")
                                )
                            }
                        }
                        Text(task.helper, color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)

                        if (isStaff && groups.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(groups, key = { it.id }) { g ->
                                    FilterChip(
                                        selected = selectedGroup?.id == g.id,
                                        onClick = { selectedGroup = if (selectedGroup?.id == g.id) null else g },
                                        label = { Text(g.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = promptText,
                            onValueChange = { promptText = it; localError = null },
                            label = { Text(if (isStudent) "Escribe tu pregunta deportiva *" else "Contexto deportivo u objetivo *") },
                            placeholder = {
                                Text(
                                    if (isStudent) "Ej. ¿Qué es el doble dribble y cómo mejorar el pase de pecho?"
                                    else "Ej. Sesión de pases y defensa básica, 14 asistentes, mejorar comunicación."
                                )
                            },
                            minLines = 3,
                            colors = salDarkFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("sports_ai_prompt_input")
                        )

                        if (localError != null) {
                            Text(localError!!, color = SportRed, style = MaterialTheme.typography.bodySmall)
                        }

                        Button(
                            enabled = state !is SportsAiHubUiState.Loading && promptText.trim().length >= 5,
                            onClick = {
                                if (AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms(promptText)) {
                                    localError = "Bloqueado: no se permiten solicitudes médicas, dietas extremas o rasgos físicos."
                                    return@Button
                                }
                                val sanitized = if (isStudent) {
                                    AiPiiSanitizer.stripContactPii(promptText)
                                } else {
                                    pseudoMap.pseudonymize(promptText, uidToName)
                                }
                                val disc = disciplines.firstOrNull { it.id == selectedGroup?.disciplineId }?.name.orEmpty()
                                val grpName = if (isStudent) "" else selectedGroup?.name.orEmpty()
                                if (onGenerateWithContext != null) {
                                    onGenerateWithContext(task, disc, grpName, sanitized, "")
                                } else {
                                    onGenerate(task, disc, grpName, sanitized)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sports_ai_generate_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (state is SportsAiHubUiState.Loading) "Consultando IA..." else if (isStudent) "Consultar asistente" else "Generar borrador con IA")
                        }
                    }
                }

                when (val s = state) {
                    is SportsAiHubUiState.Idle -> Unit
                    is SportsAiHubUiState.Loading -> item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = WelcomeElectricCyan)
                        }
                    }
                    is SportsAiHubUiState.Error -> item {
                        SalInfoBanner(Icons.Default.Shield, "No se pudo generar la respuesta", s.message, SportRed)
                    }
                    is SportsAiHubUiState.Success -> {
                        val d = s.draft
                        val title = pseudoMap.restoreNames(d.title)
                        val summary = pseudoMap.restoreNames(d.summary)
                        val bullets = d.bulletPoints.map { pseudoMap.restoreNames(it) }
                        val cautions = pseudoMap.restoreNames(d.cautions)
                        val plainText = buildString {
                            appendLine(title)
                            appendLine()
                            appendLine(summary)
                            if (bullets.isNotEmpty()) {
                                appendLine()
                                bullets.forEach { appendLine("• $it") }
                            }
                            if (cautions.isNotBlank()) {
                                appendLine()
                                appendLine("Precauciones: $cautions")
                            }
                            appendLine()
                            appendLine("[${d.disclaimer}]")
                        }
                        item {
                            SalDarkCard(accentColor = WelcomeElectricCyan) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    SalStatusPill(if (isStudent) "EDUCATIVO" else "BORRADOR", GoldAccent)
                                }
                                Text(summary, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodyMedium)
                                bullets.forEach { Text("• $it", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall) }
                                if (cautions.isNotBlank()) {
                                    Text("Precauciones: $cautions", color = GoldAccent, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("${d.disclaimer} · Modelo: ${d.modelUsed}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                                if (isStaff) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(plainText))
                                                onFeedback("Borrador aprobado y copiado al portapapeles.")
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sports_ai_copy_button")
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeElectricCyan)
                                            Spacer(Modifier.size(4.dp))
                                            Text("Aprobar y copiar", color = WelcomeElectricCyan)
                                        }
                                        OutlinedButton(
                                            onClick = { ExternalIntentHelper.sharePlainText(context, title, plainText, onError = onFeedback) },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sports_ai_share_button")
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldAccent)
                                            Spacer(Modifier.size(4.dp))
                                            Text("Compartir", color = GoldAccent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (isStaff && onGenerateSessionPlan != null && onSaveSessionPlanDraft != null) {
                    item {
                        val disc = disciplines.firstOrNull { it.id == selectedGroup?.disciplineId }?.name ?: "Baloncesto"
                        EditableSessionPlanCard(
                            state = planState,
                            selectedGroup = selectedGroup,
                            disciplineName = disc,
                            onGenerate = { mins, obj, mat -> onGenerateSessionPlan(disc, mins, obj, mat) },
                            onSaveDraft = { t, o, i, p -> onSaveSessionPlanDraft(t, o, i, p, selectedGroup) }
                        )
                    }
                }

                if (isStaff && onAnalyzeSession != null && onSummarizeSessionWithAi != null) {
                    item {
                        TrainingIntelligenceCard(
                            sessions = sessions,
                            state = analysisState,
                            onSelectSession = onAnalyzeSession,
                            onSummarizeWithAi = onSummarizeSessionWithAi
                        )
                    }
                }

                if (isAdmin) {
                    item {
                        AdminInconsistenciesCard(
                            inconsistencies = inconsistencies,
                            onPrepareAiSummary = { items ->
                                val summaryText = items.joinToString("\n") { "- [${it.severity.labelEs}] ${it.title}: ${it.detail}" }
                                task = SportsAiTaskType.ADMIN_INCONSISTENCY_CHECK
                                val callPrompt = "Propón un plan de acción ordenado por prioridad para revisar estas inconsistencias reales (sin modificar roles ni pagos automáticamente)."
                                if (onGenerateWithContext != null) {
                                    onGenerateWithContext(SportsAiTaskType.ADMIN_INCONSISTENCY_CHECK, "Academia", "General", callPrompt, summaryText)
                                } else {
                                    onGenerate(SportsAiTaskType.ADMIN_INCONSISTENCY_CHECK, "Academia", "General", "$callPrompt\n$summaryText")
                                }
                            }
                        )
                    }
                }

                if (isStaff) {
                    item {
                        EnhancedVideoAnalysisCard(
                            selectedGroup = selectedGroup,
                            disciplines = disciplines,
                            sessions = sessions,
                            sportsTvItems = sportsTvItems,
                            savedProposals = savedProposals,
                            videoAnalysisAdapter = videoAnalysisAdapter,
                            onSaveProposal = { rec -> scope.launch { prefs.appendVideoAnalysisProposal(rec) } },
                            onFeedback = onFeedback
                        )
                    }
                }
            }
        }
    }
}
