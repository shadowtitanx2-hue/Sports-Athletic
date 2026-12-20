package com.example.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Discipline
import com.example.model.LiveRankingPeriod
import com.example.model.LiveRankingStatus
import com.example.model.PlayerRankingEntry
import com.example.model.PlayerRankingReport
import com.example.model.TrainingGroup
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldWarm
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.LiveSportsEngine

/**
 * Transparent banner distinguishing real-time statistical tracking from
 * audiovisual streaming (which requires an unconnected external media server).
 */
@Composable
fun LiveTrackingModeBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_tracking_mode_banner"),
        shape = RoundedCornerShape(14.dp),
        color = WelcomeSurfaceElevated,
        border = BorderStroke(1.dp, WelcomeElectricCyan.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.VideocamOff,
                contentDescription = stringResource(R.string.live_sports_mode_banner_title),
                tint = WelcomeElectricCyan,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = stringResource(R.string.live_sports_mode_banner_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = WelcomeTextPrimary
                )
                Text(
                    text = stringResource(R.string.live_sports_mode_banner_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextSecondary
                )
            }
        }
    }
}

/**
 * Reusable TOP de Jugadores section (plain Column so it composes safely inside a LazyColumn).
 * Supports period filters (EVENT / WEEKLY / MONTHLY), discipline and group filters,
 * and teacher approval / rejection workflow when canApprove == true.
 */
@Composable
fun LiveSportsRankingsView(
    reports: List<PlayerRankingReport>,
    disciplines: List<Discipline>,
    groups: List<TrainingGroup>,
    canApprove: Boolean,
    modifier: Modifier = Modifier,
    isStudentView: Boolean = false,
    currentUid: String = "",
    busy: Boolean = false,
    onApprove: (PlayerRankingReport) -> Unit = {},
    onReject: (PlayerRankingReport, String) -> Unit = { _, _ -> }
) {
    var selectedPeriod by remember { mutableStateOf(LiveRankingPeriod.EVENT) }
    var selectedDisciplineId by remember { mutableStateOf("") }
    var selectedGroupId by remember { mutableStateOf("") }
    var pendingApprove by remember { mutableStateOf<PlayerRankingReport?>(null) }
    var pendingReject by remember { mutableStateOf<PlayerRankingReport?>(null) }
    var rejectReason by remember { mutableStateOf("") }

    val disciplineOptions = remember(disciplines, reports) {
        val map = linkedMapOf<String, String>()
        disciplines.filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .forEach { map[it.id] = it.name }
        reports.filter { it.disciplineId.isNotBlank() }
            .forEach { map.putIfAbsent(it.disciplineId, it.disciplineName.ifBlank { it.disciplineId }) }
        map.entries.toList()
    }

    val groupOptions = remember(groups, reports, selectedDisciplineId) {
        val map = linkedMapOf<String, String>()
        groups.filter {
            it.id.isNotBlank() && (selectedDisciplineId.isBlank() || it.disciplineId == selectedDisciplineId)
        }.forEach { map[it.id] = it.name }
        reports.filter {
            it.groupId.isNotBlank() && (selectedDisciplineId.isBlank() || it.disciplineId == selectedDisciplineId)
        }.forEach { map.putIfAbsent(it.groupId, it.groupName.ifBlank { it.groupId }) }
        map.entries.toList()
    }

    val visibleReports = remember(reports, isStudentView, currentUid) {
        if (isStudentView) {
            reports.filter {
                it.parsedStatus == LiveRankingStatus.APPROVED_PUBLISHED &&
                    (currentUid.isBlank() || currentUid in it.participantUids)
            }
        } else {
            reports
        }
    }

    val filteredEventReports = remember(visibleReports, selectedDisciplineId, selectedGroupId) {
        visibleReports.filter { rep ->
            (selectedDisciplineId.isBlank() || rep.disciplineId == selectedDisciplineId) &&
                (selectedGroupId.isBlank() || rep.groupId == selectedGroupId)
        }
    }

    val rollupSource = remember(visibleReports, isStudentView) {
        if (isStudentView) visibleReports
        else {
            val approved = visibleReports.filter { it.parsedStatus == LiveRankingStatus.APPROVED_PUBLISHED }
            if (approved.isNotEmpty()) approved else visibleReports.filter { it.parsedStatus != LiveRankingStatus.REJECTED }
        }
    }

    val aggregatedEntries = remember(rollupSource, selectedPeriod, selectedDisciplineId, selectedGroupId) {
        if (selectedPeriod == LiveRankingPeriod.EVENT) emptyList()
        else LiveSportsEngine.aggregateReportsByPeriod(
            reports = rollupSource,
            period = selectedPeriod,
            disciplineId = selectedDisciplineId,
            groupId = selectedGroupId
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_sports_rankings_view"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isStudentView) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = WelcomeSurfaceDark,
                border = BorderStroke(1.dp, WelcomeElectricVioletBright.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = GoldAccent,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.live_sports_student_tops_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = WelcomeTextPrimary
                        )
                        Text(
                            text = stringResource(R.string.live_sports_student_tops_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextSecondary
                        )
                    }
                }
            }
        }

        // Period selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LiveRankingPeriod.entries.forEach { period ->
                val selected = selectedPeriod == period
                FilterChip(
                    selected = selected,
                    onClick = { selectedPeriod = period },
                    label = { Text(period.spanishLabel) },
                    colors = darkChipColors(),
                    modifier = Modifier.testTag("ranking_period_${period.name.lowercase()}")
                )
            }
        }

        // Discipline filter
        if (disciplineOptions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedDisciplineId.isBlank(),
                    onClick = { selectedDisciplineId = ""; selectedGroupId = "" },
                    label = { Text("Todas las disciplinas") },
                    colors = darkChipColors()
                )
                disciplineOptions.forEach { (id, name) ->
                    FilterChip(
                        selected = selectedDisciplineId == id,
                        onClick = { selectedDisciplineId = id; selectedGroupId = "" },
                        label = { Text(name) },
                        colors = darkChipColors()
                    )
                }
            }
        }

        // Group filter
        if (groupOptions.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedGroupId.isBlank(),
                    onClick = { selectedGroupId = "" },
                    label = { Text("Todos los grupos") },
                    colors = darkChipColors()
                )
                groupOptions.forEach { (id, name) ->
                    FilterChip(
                        selected = selectedGroupId == id,
                        onClick = { selectedGroupId = id },
                        label = { Text(name) },
                        colors = darkChipColors()
                    )
                }
            }
        }

        if (selectedPeriod == LiveRankingPeriod.EVENT) {
            if (filteredEventReports.isEmpty()) {
                DarkEmptyCard(
                    title = if (isStudentView) "Sin TOPs aprobados aún" else "Aún no hay TOPs de jugadores",
                    subtitle = if (isStudentView) {
                        "Cuando tu profesor apruebe y publique el TOP de una sesión LIVE en la que participaste, aparecerá aquí."
                    } else {
                        "Finaliza una sesión LIVE con estadísticas reales y pulsa \"Generar TOP provisional con IA\" para revisarlo antes de publicar."
                    }
                )
            } else {
                filteredEventReports.forEach { report ->
                    PlayerRankingReportCard(
                        report = report,
                        canApprove = canApprove && report.parsedStatus != LiveRankingStatus.APPROVED_PUBLISHED,
                        busy = busy,
                        currentUid = currentUid,
                        onRequestApprove = { pendingApprove = report },
                        onRequestReject = { rejectReason = ""; pendingReject = report }
                    )
                }
            }
        } else {
            val periodKey = LiveSportsEngine.currentPeriodKey(selectedPeriod)
            if (aggregatedEntries.isEmpty()) {
                DarkEmptyCard(
                    title = "Sin acumulado ${selectedPeriod.spanishLabel.lowercase()} ($periodKey)",
                    subtitle = "No hay reportes disponibles para los filtros seleccionados en este periodo."
                )
            } else {
                val includesProvisional = !isStudentView && rollupSource.any { it.parsedStatus != LiveRankingStatus.APPROVED_PUBLISHED }
                Card(
                    colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark),
                    border = BorderStroke(1.dp, WelcomeElectricBlue.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldAccent)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "TOP ${selectedPeriod.spanishLabel} · $periodKey",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = WelcomeTextPrimary
                                )
                                Text(
                                    text = if (includesProvisional) {
                                        "Vista acumulada de referencia (incluye borradores provisionales aún no publicados)."
                                    } else {
                                        "Acumulado objetivo con rankings oficiales aprobados por el profesor."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WelcomeTextMuted
                                )
                            }
                        }
                        aggregatedEntries.forEach { entry ->
                            RankingEntryRow(
                                entry = entry,
                                disciplineHint = selectedDisciplineId,
                                highlighted = currentUid.isNotBlank() && entry.studentUid == currentUid
                            )
                        }
                    }
                }
            }
        }
    }

    pendingApprove?.let { rep ->
        AlertDialog(
            onDismissRequest = { pendingApprove = null },
            title = { Text("Aprobar y publicar TOP") },
            text = {
                Text(
                    "Confirma que revisaste las posiciones e indicadores de \"${rep.sessionTitle}\". " +
                        "Al aprobar, solo los alumnos participantes del grupo ${rep.groupName} podrán consultarlo (nunca es público para invitados)."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApprove(rep)
                        pendingApprove = null
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_approve_ranking_button")
                ) { Text("Confirmar publicación") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingApprove = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancelar") }
            }
        )
    }

    pendingReject?.let { rep ->
        AlertDialog(
            onDismissRequest = { pendingReject = null },
            title = { Text("Rechazar TOP provisional") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("El reporte permanecerá oculto para alumnos y podrás corregir registros o generar uno nuevo.")
                    OutlinedTextField(
                        value = rejectReason,
                        onValueChange = { rejectReason = it.take(300) },
                        label = { Text("Motivo (opcional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReject(rep, rejectReason)
                        pendingReject = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusCancelledFg),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_reject_ranking_button")
                ) { Text("Rechazar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingReject = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun PlayerRankingReportCard(
    report: PlayerRankingReport,
    canApprove: Boolean,
    busy: Boolean,
    currentUid: String,
    onRequestApprove: () -> Unit,
    onRequestReject: () -> Unit
) {
    val status = report.parsedStatus
    val borderColor = when (status) {
        LiveRankingStatus.PENDING_APPROVAL -> GoldWarm.copy(alpha = 0.7f)
        LiveRankingStatus.APPROVED_PUBLISHED -> StatusInProgressFg.copy(alpha = 0.7f)
        LiveRankingStatus.REJECTED -> StatusCancelledFg.copy(alpha = 0.65f)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark),
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ranking_card_${report.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = report.sessionTitle.ifBlank { "Sesión LIVE" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = WelcomeTextPrimary
                    )
                    Text(
                        text = "${report.disciplineName.ifBlank { report.disciplineId }} · ${report.groupName} · ${report.periodKey}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeTextMuted
                    )
                }
                Spacer(Modifier.width(8.dp))
                when (status) {
                    LiveRankingStatus.PENDING_APPROVAL -> StatusBadge(status.spanishLabel, StatusModifiedBg, StatusModifiedFg)
                    LiveRankingStatus.APPROVED_PUBLISHED -> StatusBadge("Aprobado", StatusInProgressBg, StatusInProgressFg)
                    LiveRankingStatus.REJECTED -> StatusBadge(status.spanishLabel, StatusCancelledBg, StatusCancelledFg)
                }
            }

            if (status == LiveRankingStatus.PENDING_APPROVAL) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StatusModifiedBg.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, GoldWarm.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_sports_pending_approval_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.live_sports_pending_approval_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextPrimary
                        )
                    }
                }
            } else if (status == LiveRankingStatus.APPROVED_PUBLISHED && report.approvedByName.isNotBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF4ADE80), modifier = Modifier.size(16.dp))
                    Text(
                        text = "Validado por ${report.approvedByName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF86EFAC)
                    )
                }
            } else if (status == LiveRankingStatus.REJECTED && report.rejectionReason.isNotBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Cancel, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(16.dp))
                    Text(
                        text = "Motivo: ${report.rejectionReason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFCA5A5)
                    )
                }
            }

            if (report.overallSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WelcomeSurfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (report.generatedByAi) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = WelcomeVioletGlow, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Análisis asistido por IA (${report.aiModelUsed.ifBlank { "Firebase AI" }})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WelcomeVioletGlow,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Text(report.overallSummary, style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
                        report.trends.forEach { t ->
                            Text("• Tendencia: $t", style = MaterialTheme.typography.labelSmall, color = WelcomeElectricCyan)
                        }
                        report.improvements.forEach { imp ->
                            Text("• Mejora: $imp", style = MaterialTheme.typography.labelSmall, color = WelcomeTextMuted)
                        }
                    }
                }
            }

            HorizontalDivider(color = WelcomeBorderSoft.copy(alpha = 0.16f))

            val discHint = report.disciplineName.ifBlank { report.disciplineId }
            report.entries.sortedBy { it.position }.forEach { entry ->
                RankingEntryRow(
                    entry = entry,
                    disciplineHint = discHint,
                    highlighted = currentUid.isNotBlank() && entry.studentUid == currentUid
                )
            }

            if (canApprove) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRequestApprove,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("approve_ranking_${report.id}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.live_sports_approve_publish))
                    }
                    OutlinedButton(
                        onClick = onRequestReject,
                        enabled = !busy,
                        border = BorderStroke(1.dp, Color(0xFFF87171)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reject_ranking_${report.id}")
                    ) {
                        Text(stringResource(R.string.live_sports_reject_ranking), color = Color(0xFFFCA5A5))
                    }
                }
            }
        }
    }
}

@Composable
private fun RankingEntryRow(
    entry: PlayerRankingEntry,
    disciplineHint: String,
    highlighted: Boolean
) {
    val badgeBg = when (entry.position) {
        1L -> GoldAccent
        2L -> Color(0xFFCBD5E1)
        3L -> Color(0xFFD97706)
        else -> WelcomeSurfaceElevated
    }
    val badgeFg = if (entry.position <= 3L) Color(0xFF091029) else WelcomeTextPrimary
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) WelcomeElectricViolet.copy(alpha = 0.22f) else WelcomeSurfaceElevated.copy(alpha = 0.72f),
        border = BorderStroke(
            1.dp,
            if (highlighted) WelcomeElectricVioletBright else WelcomeBorderSoft.copy(alpha = 0.14f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "#${entry.position}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = badgeFg
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    val dorsal = if (entry.jerseyNumber.isNotBlank()) "#${entry.jerseyNumber} " else ""
                    Text(
                        text = "$dorsal${entry.participantName}${if (highlighted) " (Tú)" else ""}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = WelcomeTextPrimary
                    )
                    Text(
                        text = "Índice: ${entry.score} · Efectividad: ${entry.effectivenessPct}% · Acciones: ${entry.participationCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeElectricCyan
                    )
                }
            }
            if (entry.indicators.isNotEmpty()) {
                val summaryLine = entry.indicators.entries
                    .filter { it.value != 0L }
                    .joinToString("  ·  ") { (k, v) ->
                        "${LiveSportsEngine.formatMetricLabel(disciplineHint, k)}: $v"
                    }
                if (summaryLine.isNotBlank()) {
                    Text(summaryLine, style = MaterialTheme.typography.labelSmall, color = WelcomeTextSecondary)
                }
            }
            if (entry.performanceSummary.isNotBlank()) {
                Text(entry.performanceSummary, style = MaterialTheme.typography.bodySmall, color = WelcomeTextPrimary)
            }
            if (entry.positionExplanation.isNotBlank()) {
                Text(entry.positionExplanation, style = MaterialTheme.typography.labelSmall, color = WelcomeTextMuted)
            }
        }
    }
}

@Composable
internal fun DarkEmptyCard(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = WelcomeSurfaceDark,
        border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = WelcomeVioletGlow, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(2.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = WelcomeTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
        }
    }
}

@Composable
private fun darkChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = WelcomeSurfaceElevated,
    labelColor = WelcomeTextSecondary,
    selectedContainerColor = WelcomeElectricViolet,
    selectedLabelColor = WelcomeTextPrimary
)
