package com.example.ui.teacher

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Discipline
import com.example.model.LiveActivityType
import com.example.model.LiveAiAnalysisUiState
import com.example.model.LiveDisciplineMetric
import com.example.model.LiveParticipantRef
import com.example.model.LiveSessionStatus
import com.example.model.LiveSportsCatalog
import com.example.model.LiveSportsEvent
import com.example.model.LiveSportsSession
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.ui.components.LiveTrackingModeBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusFinishedBg
import com.example.ui.theme.StatusFinishedFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.LiveSportsEngine
import kotlinx.coroutines.delay

@Composable
internal fun ActiveLiveSessionView(
    session: LiveSportsSession,
    events: List<LiveSportsEvent>,
    aiState: LiveAiAnalysisUiState,
    busy: Boolean,
    onStart: (Long) -> Unit,
    onPause: (Long) -> Unit,
    onFinish: (Long, Boolean) -> Unit,
    onRecordEvent: (LiveParticipantRef, LiveDisciplineMetric, String) -> Unit,
    onCorrectEvent: (LiveSportsEvent) -> Unit,
    onAnalyzeAi: (Boolean) -> Unit
) {
    val status = session.parsedStatus
    val isLive = status == LiveSessionStatus.LIVE
    val isFinished = status == LiveSessionStatus.FINISHED
    var displaySeconds by remember(session.id, session.elapsedSeconds, session.status) {
        mutableLongStateOf(session.elapsedSeconds)
    }
    LaunchedEffect(session.id, session.status, session.elapsedSeconds) {
        displaySeconds = session.elapsedSeconds
        while (session.parsedStatus == LiveSessionStatus.LIVE) {
            delay(1000L)
            displaySeconds += 1L
        }
    }

    var selectedParticipantUid by remember(session.id) {
        mutableStateOf(session.participants.firstOrNull()?.studentUid.orEmpty())
    }
    var quickNote by remember { mutableStateOf("") }
    var showFinishDialog by remember { mutableStateOf(false) }
    var generateTopOnFinish by remember { mutableStateOf(true) }

    val selectedParticipant = session.participants.firstOrNull { it.studentUid == selectedParticipantUid }
        ?: session.participants.firstOrNull()
    val discHint = session.disciplineName.ifBlank { session.disciplineId }
    val metrics = remember(discHint) { LiveSportsCatalog.metricsForDiscipline(discHint) }
    val computedStats = remember(session, events) { LiveSportsEngine.computeSessionStats(session, events) }
    val activeEventsCount = remember(events) { events.count { !it.voided } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_live_session_view"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(WelcomeIndigoDeep, WelcomeSurfaceDark)
                    )
                )
        ) {
            Surface(
                color = Color.Transparent,
                border = BorderStroke(
                    1.dp,
                    if (isLive) SportRed.copy(alpha = 0.85f) else WelcomeElectricVioletBright.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiveStatusPill(status = status)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Default.Timer, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(18.dp))
                            Text(
                                text = LiveSportsEngine.formatDuration(displaySeconds),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = WelcomeTextPrimary,
                                modifier = Modifier.testTag("live_session_timer")
                            )
                        }
                    }
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = WelcomeTextPrimary
                    )
                    Text(
                        text = "${session.parsedActivityType.spanishLabel} · ${session.disciplineName.ifBlank { session.disciplineId }} · ${session.groupName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = WelcomeTextSecondary
                    )
                    Text(
                        text = "${session.participants.size} participante(s) · $activeEventsCount estadística(s) vigentes",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeTextMuted
                    )

                    // Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (status) {
                            LiveSessionStatus.DRAFT -> {
                                Button(
                                    onClick = { onStart(displaySeconds) },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = SportRed),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_start_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.live_sports_start), fontWeight = FontWeight.Bold)
                                }
                            }
                            LiveSessionStatus.LIVE -> {
                                OutlinedButton(
                                    onClick = { onPause(displaySeconds) },
                                    enabled = !busy,
                                    border = BorderStroke(1.dp, GoldAccent),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_pause_button")
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null, tint = GoldAccent)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.live_sports_pause), color = GoldAccent)
                                }
                                Button(
                                    onClick = { showFinishDialog = true },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_finish_button")
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.live_sports_finish))
                                }
                            }
                            LiveSessionStatus.PAUSED -> {
                                Button(
                                    onClick = { onStart(displaySeconds) },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = SportRed),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_resume_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.live_sports_resume))
                                }
                                Button(
                                    onClick = { showFinishDialog = true },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_finish_button")
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.live_sports_finish))
                                }
                            }
                            LiveSessionStatus.FINISHED -> {
                                Button(
                                    onClick = { onAnalyzeAi(true) },
                                    enabled = !busy && aiState !is LiveAiAnalysisUiState.Loading && activeEventsCount > 0,
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("live_generate_top_button")
                                ) {
                                    Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldAccent)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.live_sports_generate_top_ai))
                                }
                            }
                        }
                    }
                }
            }
        }

        LiveTrackingModeBanner()

        // Fast event logging pad (when not finished)
        if (!isFinished) {
            Card(
                colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark),
                border = BorderStroke(1.dp, WelcomeElectricBlue.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Registro rápido de estadísticas",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = WelcomeTextPrimary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        session.participants.forEach { p ->
                            FilterChip(
                                selected = selectedParticipant?.studentUid == p.studentUid,
                                onClick = { selectedParticipantUid = p.studentUid },
                                label = { Text(p.labelWithJersey) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = WelcomeSurfaceElevated,
                                    labelColor = WelcomeTextSecondary,
                                    selectedContainerColor = WelcomeElectricBlue,
                                    selectedLabelColor = WelcomeTextPrimary
                                ),
                                modifier = Modifier.testTag("live_participant_${p.studentUid}")
                            )
                        }
                    }
                    OutlinedTextField(
                        value = quickNote,
                        onValueChange = { quickNote = it.take(240) },
                        label = { Text("Nota breve opcional (ej. jugada en transición)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    metrics.chunked(3).forEach { rowMetrics ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowMetrics.forEach { metric ->
                                val tint = if (metric.positiveAction) WelcomeElectricViolet else Color(0xFF991B1B)
                                Button(
                                    onClick = {
                                        selectedParticipant?.let { p ->
                                            onRecordEvent(p, metric, quickNote)
                                            quickNote = ""
                                        }
                                    },
                                    enabled = selectedParticipant != null && !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = tint.copy(alpha = 0.88f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .testTag("live_metric_${metric.key}")
                                ) {
                                    Text(
                                        text = metric.shortLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(3 - rowMetrics.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // AI Analysis panel
        Card(
            colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark),
            border = BorderStroke(1.dp, WelcomeVioletGlow.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = WelcomeVioletGlow)
                        Text(
                            text = "Análisis deportivo con IA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = WelcomeTextPrimary
                        )
                    }
                }
                Text(
                    text = "Procesa exclusivamente las estadísticas reales registradas. Nunca inventa métricas ni analiza video o rasgos físicos.",
                    style = MaterialTheme.typography.labelSmall,
                    color = WelcomeTextMuted
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onAnalyzeAi(false) },
                        enabled = !busy && aiState !is LiveAiAnalysisUiState.Loading && activeEventsCount > 0,
                        border = BorderStroke(1.dp, WelcomeVioletGlow),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("live_analyze_ai_button")
                    ) {
                        Text(stringResource(R.string.live_sports_analyze_ai), color = WelcomeTextPrimary)
                    }
                    if (!isFinished) {
                        Button(
                            onClick = { onAnalyzeAi(true) },
                            enabled = !busy && aiState !is LiveAiAnalysisUiState.Loading && activeEventsCount > 0,
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("live_top_provisional_button")
                        ) {
                            Text("TOP provisional")
                        }
                    }
                }
                when (aiState) {
                    LiveAiAnalysisUiState.Idle -> Unit
                    LiveAiAnalysisUiState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = WelcomeElectricCyan)
                            Text("Consultando Firebase AI Logic...", style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
                        }
                    }
                    is LiveAiAnalysisUiState.Success -> {
                        Text(aiState.message, style = MaterialTheme.typography.bodySmall, color = Color(0xFF86EFAC))
                    }
                    is LiveAiAnalysisUiState.Error -> {
                        Text(aiState.message, style = MaterialTheme.typography.bodySmall, color = Color(0xFFFCA5A5))
                    }
                }
                if (session.aiSummary.isNotBlank()) {
                    HorizontalDivider(color = WelcomeBorderSoft.copy(alpha = 0.16f))
                    Text(
                        text = "Último resumen (${session.aiModelUsed.ifBlank { "IA" }})",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeVioletGlow,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(session.aiSummary, style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
                    session.aiTrends.forEach { trend ->
                        Text("• $trend", style = MaterialTheme.typography.labelSmall, color = WelcomeElectricCyan)
                    }
                }
            }
        }

        // General live standings table
        Card(
            colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark),
            border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.2f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Marcador estadístico en vivo",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WelcomeTextPrimary
                )
                computedStats.forEachIndexed { idx, st ->
                    Surface(
                        color = WelcomeSurfaceElevated.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${idx + 1} ${st.participant.labelWithJersey}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = WelcomeTextPrimary
                                )
                                Text(
                                    text = "Índ. ${st.objectiveScore} · ${st.effectivenessPct}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = WelcomeElectricCyan,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            val metricsLine = st.indicators.entries
                                .filter { it.value != 0L }
                                .joinToString(" · ") { (k, v) -> "${LiveSportsEngine.formatMetricLabel(discHint, k)} $v" }
                                .ifBlank { "Sin registros aún" }
                            Text(metricsLine, style = MaterialTheme.typography.labelSmall, color = WelcomeTextMuted)
                        }
                    }
                }
            }
        }

        // Recent events log with correction
        Card(
            colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark),
            border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.2f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Historial de registros (${events.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WelcomeTextPrimary
                )
                if (events.isEmpty()) {
                    Text("Aún no se han registrado acciones deportivas.", style = MaterialTheme.typography.bodySmall, color = WelcomeTextMuted)
                } else {
                    events.take(40).forEach { ev ->
                        Surface(
                            color = WelcomeSurfaceElevated.copy(alpha = if (ev.voided) 0.35f else 0.75f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    val dorsal = if (ev.jerseyNumber.isNotBlank()) "#${ev.jerseyNumber} " else ""
                                    Text(
                                        text = "$dorsal${ev.participantName} · ${ev.metricLabel} (${if (ev.valueDelta > 0) "+" else ""}${ev.valueDelta})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (ev.voided) WelcomeTextMuted else WelcomeTextPrimary,
                                        textDecoration = if (ev.voided) TextDecoration.LineThrough else TextDecoration.None
                                    )
                                    if (ev.note.isNotBlank()) {
                                        Text(ev.note, style = MaterialTheme.typography.labelSmall, color = WelcomeTextSecondary)
                                    }
                                    if (ev.corrected) {
                                        Text(
                                            text = if (ev.voided) "Anulado: ${ev.correctionReason}" else "Corregido: ${ev.correctionReason}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GoldAccent
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onCorrectEvent(ev) },
                                    modifier = Modifier.testTag("correct_event_${ev.id}")
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.live_sports_correct_event),
                                        tint = WelcomeElectricCyan
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text("Finalizar sesión LIVE") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Se detendrá el cronómetro en ${LiveSportsEngine.formatDuration(displaySeconds)} y se cerrará el registro rápido (siempre podrás corregir eventos con motivo).")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = generateTopOnFinish && activeEventsCount > 0,
                            enabled = activeEventsCount > 0,
                            onCheckedChange = { generateTopOnFinish = it }
                        )
                        Text(
                            text = if (activeEventsCount > 0) {
                                "Generar TOP provisional con IA al finalizar (quedará pendiente de tu aprobación)."
                            } else {
                                "Registra al menos una estadística para generar TOP con IA."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onFinish(displaySeconds, generateTopOnFinish && activeEventsCount > 0)
                        showFinishDialog = false
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_finish_live_button")
                ) { Text("Finalizar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showFinishDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancelar") }
            }
        )
    }
}

@Composable
internal fun LiveStatusPill(status: LiveSessionStatus) {
    when (status) {
        LiveSessionStatus.LIVE -> {
            Surface(
                color = SportRed,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("live_status_badge_live")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color.White))
                    Text(status.spanishLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
        }
        LiveSessionStatus.PAUSED -> StatusBadge(status.spanishLabel, StatusModifiedBg, StatusModifiedFg)
        LiveSessionStatus.DRAFT -> StatusBadge(status.spanishLabel, WelcomeSurfaceElevated, WelcomeTextSecondary)
        LiveSessionStatus.FINISHED -> StatusBadge(status.spanishLabel, StatusFinishedBg, StatusFinishedFg)
    }
}

@Composable
internal fun CreateLiveSessionDialog(
    role: UserRole,
    actorUid: String,
    disciplines: List<Discipline>,
    groups: List<TrainingGroup>,
    students: List<StudentProfile>,
    onDismiss: () -> Unit,
    onCreate: (String, LiveActivityType, String, String, TrainingGroup, List<LiveParticipantRef>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var activityType by remember { mutableStateOf(LiveActivityType.TRAINING) }
    val ownGroups = remember(role, actorUid, groups) {
        LiveSportsEngine.filterGroupsForLiveTeacher(role, actorUid, groups)
    }
    var selectedDisciplineId by remember { mutableStateOf(ownGroups.firstOrNull()?.disciplineId ?: disciplines.firstOrNull()?.id.orEmpty()) }
    val filteredGroups = remember(ownGroups, selectedDisciplineId) {
        val byDisc = if (selectedDisciplineId.isBlank()) ownGroups else ownGroups.filter { it.disciplineId == selectedDisciplineId }
        byDisc.ifEmpty { ownGroups }
    }
    var selectedGroupId by remember(filteredGroups) {
        mutableStateOf(filteredGroups.firstOrNull()?.id.orEmpty())
    }
    val selectedGroup = filteredGroups.firstOrNull { it.id == selectedGroupId }
    val groupCandidates = remember(selectedGroup, students) {
        if (selectedGroup == null) emptyList()
        else {
            val map = linkedMapOf<String, LiveParticipantRef>()
            students.filter {
                it.status == "ACTIVE" && (it.groupId == selectedGroup.id || it.userId in selectedGroup.studentUids)
            }.forEach { st ->
                val pUid = st.userId.ifBlank { st.id }
                if (pUid.isNotBlank()) {
                    map[pUid] = LiveParticipantRef(studentUid = pUid, studentId = st.id, displayName = st.fullName.ifBlank { "Alumno" })
                }
            }
            selectedGroup.studentUids.filter { it.isNotBlank() }.forEach { suid ->
                map.putIfAbsent(suid, LiveParticipantRef(studentUid = suid, studentId = "", displayName = "Alumno ${suid.take(6)}"))
            }
            map.values.sortedBy { it.displayName.lowercase() }
        }
    }
    val selectedUids = remember(selectedGroup?.id) {
        mutableStateMapOf<String, Boolean>().apply {
            groupCandidates.forEach { put(it.studentUid, true) }
        }
    }
    val jerseyMap = remember(selectedGroup?.id) { mutableStateMapOf<String, String>() }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.live_sports_new_session)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(140); errorMsg = null },
                    label = { Text("Nombre del evento") },
                    placeholder = { Text("Ej. Práctica Sub-14 · Tiro y transición") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_live_title_input")
                )
                Text("Tipo de actividad", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LiveActivityType.entries.forEach { type ->
                        FilterChip(
                            selected = activityType == type,
                            onClick = { activityType = type },
                            label = { Text(type.spanishLabel) },
                            modifier = Modifier.testTag("create_live_type_${type.name.lowercase()}")
                        )
                    }
                }
                if (disciplines.isNotEmpty()) {
                    Text("Disciplina", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        disciplines.forEach { disc ->
                            FilterChip(
                                selected = selectedDisciplineId == disc.id,
                                onClick = { selectedDisciplineId = disc.id },
                                label = { Text(disc.name) }
                            )
                        }
                    }
                }
                Text("Grupo asignado", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                if (ownGroups.isEmpty()) {
                    Text(
                        "No tienes grupos activos asignados. Solicita a administración que te asigne un grupo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusCancelledFg
                    )
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filteredGroups.forEach { grp ->
                            FilterChip(
                                selected = selectedGroupId == grp.id,
                                onClick = { selectedGroupId = grp.id; selectedDisciplineId = grp.disciplineId },
                                label = { Text(grp.name) },
                                modifier = Modifier.testTag("create_live_group_${grp.id}")
                            )
                        }
                    }
                }
                if (groupCandidates.isNotEmpty()) {
                    Text(
                        "Participantes y dorsal opcional (sin reconocimiento facial)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    groupCandidates.forEach { cand ->
                        val checked = selectedUids[cand.studentUid] == true
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selectedUids[cand.studentUid] = it }
                            )
                            Text(
                                cand.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (checked) {
                                OutlinedTextField(
                                    value = jerseyMap[cand.studentUid].orEmpty(),
                                    onValueChange = { raw -> jerseyMap[cand.studentUid] = raw.filter { it.isLetterOrDigit() }.take(4) },
                                    label = { Text("#") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(68.dp)
                                )
                            }
                        }
                    }
                } else if (selectedGroup != null) {
                    Text(
                        "Este grupo aún no tiene alumnos asignados.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusCancelledFg
                    )
                }
                if (!errorMsg.isNullOrBlank()) {
                    Surface(color = StatusCancelledBg, shape = RoundedCornerShape(8.dp)) {
                        Text(errorMsg.orEmpty(), color = StatusCancelledFg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val grp = selectedGroup
                    val chosen = groupCandidates
                        .filter { selectedUids[it.studentUid] == true }
                        .map { it.copy(jerseyNumber = jerseyMap[it.studentUid].orEmpty().trim()) }
                    when {
                        title.trim().length < 3 -> errorMsg = "Ingresa un nombre de al menos 3 caracteres."
                        grp == null -> errorMsg = "Selecciona un grupo asignado."
                        chosen.isEmpty() -> errorMsg = "Selecciona al menos un participante."
                        else -> {
                            val discId = selectedDisciplineId.ifBlank { grp.disciplineId }
                            val discName = disciplines.firstOrNull { it.id == discId }?.name ?: discId
                            onCreate(title.trim(), activityType, discId, discName, grp, chosen)
                        }
                    }
                },
                enabled = ownGroups.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_create_live_button")
            ) { Text("Crear sesión") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") }
        }
    )
}

@Composable
internal fun CorrectLiveEventDialog(
    event: LiveSportsEvent,
    onDismiss: () -> Unit,
    onSave: (Long, String, Boolean, String) -> Unit
) {
    var deltaText by remember(event.id) { mutableStateOf(event.valueDelta.toString()) }
    var note by remember(event.id) { mutableStateOf(event.note) }
    var voidEvent by remember(event.id) { mutableStateOf(event.voided) }
    var reason by remember(event.id) { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.live_sports_correct_event)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${event.participantName} · ${event.metricLabel}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Anular este registro")
                    Switch(checked = voidEvent, onCheckedChange = { voidEvent = it })
                }
                if (!voidEvent) {
                    OutlinedTextField(
                        value = deltaText,
                        onValueChange = { deltaText = it.take(4); errorMsg = null },
                        label = { Text("Nuevo valor (-50 a 50, distinto de 0)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(240) },
                    label = { Text("Nota") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(300); errorMsg = null },
                    label = { Text("Motivo obligatorio de corrección") },
                    placeholder = { Text("Ej. Punto asignado a dorsal equivocado") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("correct_event_reason_input")
                )
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg.orEmpty(), color = StatusCancelledFg, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = deltaText.trim().toLongOrNull()
                    when {
                        reason.trim().length < 3 -> errorMsg = "Indica un motivo de al menos 3 caracteres."
                        !voidEvent && (parsed == null || parsed == 0L || parsed < -50L || parsed > 50L) ->
                            errorMsg = "Ingresa un número entero entre -50 y 50 (distinto de 0)."
                        else -> onSave(parsed ?: event.valueDelta, note, voidEvent, reason.trim())
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_correct_event_button")
            ) { Text("Guardar cambio") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") }
        }
    )
}
