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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AttendanceRecord
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.SportEvaluation
import com.example.model.StudentAchievement
import com.example.model.StudentProfile
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TrainingGroup
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.AnalyticsGranularity
import com.example.util.LimaTime
import com.example.util.ReportExportHelper
import com.example.util.SeasonAnalyticsEngine

/**
 * Phase 8: Sports Evolution & Season Comparison screen with native Compose Canvas charts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeasonAnalyticsScreen(
    title: String = "Evolución y Temporadas",
    attendance: List<AttendanceRecord>,
    evaluations: List<SportEvaluation>,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    studentUidFilter: String = "",
    students: List<StudentProfile> = emptyList(),
    tournaments: List<Tournament> = emptyList(),
    matches: List<TournamentMatch> = emptyList(),
    sessions: List<ClassSession> = emptyList(),
    achievements: List<StudentAchievement> = emptyList(),
    canExport: Boolean = false,
    onFeedback: (String) -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var granularity by remember { mutableStateOf(AnalyticsGranularity.MONTHLY) }
    var selectedDisciplineId by remember { mutableStateOf("") }
    var selectedGroupId by remember { mutableStateOf("") }
    var selectedStudentUid by remember { mutableStateOf("") }
    var selectedTournamentId by remember { mutableStateOf("") }
    val availableSeasons = remember { listOf("2024", "2025", "2026", "2027") }
    var seasonA by remember { mutableStateOf("2025") }
    var seasonB by remember { mutableStateOf("2026") }

    val effectiveStudentUid = studentUidFilter.ifBlank { selectedStudentUid }
    val groupDisciplineMap = remember(groups) { groups.associate { it.id to it.disciplineId } }
    val filteredGroups = remember(groups, selectedDisciplineId) {
        if (selectedDisciplineId.isBlank()) groups else groups.filter { it.disciplineId == selectedDisciplineId }
    }
    val filteredTournaments = remember(tournaments, selectedDisciplineId) {
        if (selectedDisciplineId.isBlank()) tournaments else tournaments.filter { it.disciplineId == selectedDisciplineId }
    }
    val scopedAttendance = remember(attendance, selectedDisciplineId, groupDisciplineMap) {
        if (selectedDisciplineId.isBlank()) attendance
        else attendance.filter { groupDisciplineMap[it.groupId] == selectedDisciplineId }
    }
    val scopedEvaluations = remember(evaluations, selectedDisciplineId, groupDisciplineMap) {
        if (selectedDisciplineId.isBlank()) evaluations
        else evaluations.filter { (it.disciplineId.ifBlank { groupDisciplineMap[it.groupId].orEmpty() }) == selectedDisciplineId }
    }
    val scopedEvalCount = remember(scopedEvaluations, selectedGroupId, effectiveStudentUid) {
        scopedEvaluations.count { ev ->
            (selectedGroupId.isBlank() || ev.groupId == selectedGroupId) &&
                (effectiveStudentUid.isBlank() || ev.studentUid == effectiveStudentUid)
        }
    }
    val scopedCompletedSessions = remember(sessions, selectedDisciplineId, selectedGroupId, groupDisciplineMap) {
        sessions.count { s ->
            s.status == "FINISHED" &&
                (selectedDisciplineId.isBlank() || (s.disciplineId.ifBlank { groupDisciplineMap[s.groupId].orEmpty() }) == selectedDisciplineId) &&
                (selectedGroupId.isBlank() || s.groupId == selectedGroupId)
        }
    }
    val scopedAchievementsCount = remember(achievements, selectedDisciplineId, selectedGroupId, effectiveStudentUid, groupDisciplineMap) {
        achievements.count { a ->
            (selectedDisciplineId.isBlank() || (a.disciplineId.ifBlank { groupDisciplineMap[a.groupId].orEmpty() }) == selectedDisciplineId) &&
                (selectedGroupId.isBlank() || a.groupId == selectedGroupId) &&
                (effectiveStudentUid.isBlank() || a.studentUid == effectiveStudentUid)
        }
    }
    val scopedFinishedMatches = remember(matches, selectedDisciplineId, selectedTournamentId, selectedGroupId) {
        matches.count { m ->
            m.status == "FINISHED" &&
                (selectedDisciplineId.isBlank() || m.disciplineId == selectedDisciplineId) &&
                (selectedTournamentId.isBlank() || m.tournamentId == selectedTournamentId) &&
                (selectedGroupId.isBlank() || m.homeGroupId == selectedGroupId || m.awayGroupId == selectedGroupId)
        }
    }

    val series = remember(scopedAttendance, scopedEvaluations, granularity, selectedGroupId, effectiveStudentUid) {
        SeasonAnalyticsEngine.buildSeries(
            attendance = scopedAttendance,
            evaluations = scopedEvaluations,
            granularity = granularity,
            groupIdFilter = selectedGroupId,
            studentUidFilter = effectiveStudentUid
        )
    }
    val comparison = remember(scopedAttendance, scopedEvaluations, seasonA, seasonB, selectedGroupId, effectiveStudentUid) {
        SeasonAnalyticsEngine.compareSeasons(
            attendance = scopedAttendance,
            evaluations = scopedEvaluations,
            seasonA = seasonA,
            seasonB = seasonB,
            groupIdFilter = selectedGroupId,
            studentUidFilter = effectiveStudentUid
        )
    }
    val groupRows = remember(filteredGroups, scopedAttendance, scopedEvaluations, seasonB, effectiveStudentUid) {
        if (effectiveStudentUid.isNotBlank()) emptyList()
        else SeasonAnalyticsEngine.compareGroups(filteredGroups, scopedAttendance, scopedEvaluations, seasonPrefix = seasonB)
    }
    val disciplineDist = remember(disciplines, groups, effectiveStudentUid) {
        if (effectiveStudentUid.isNotBlank()) emptyList()
        else SeasonAnalyticsEngine.disciplineDistribution(disciplines, groups)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = title,
                subtitle = "Seguimiento semanal/mensual y comparación $seasonA vs $seasonB",
                onBack = onBack,
                backTag = "analytics_back_button"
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
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 900.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SalDarkCard {
                        Text("Filtros de análisis", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AnalyticsGranularity.entries.forEach { g ->
                                FilterChip(
                                    selected = granularity == g,
                                    onClick = { granularity = g },
                                    label = { Text(g.spanishLabel) },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("analytics_gran_${g.name.lowercase()}")
                                )
                            }
                        }
                        Text("Temporada base (A)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            availableSeasons.forEach { yr ->
                                FilterChip(
                                    selected = seasonA == yr,
                                    onClick = { seasonA = yr },
                                    label = { Text(yr) },
                                    colors = salDarkChipColors()
                                )
                            }
                        }
                        Text("Temporada comparada (B)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            availableSeasons.forEach { yr ->
                                FilterChip(
                                    selected = seasonB == yr,
                                    onClick = { seasonB = yr },
                                    label = { Text(yr) },
                                    colors = salDarkChipColors()
                                )
                            }
                        }
                        if (studentUidFilter.isBlank() && disciplines.isNotEmpty()) {
                            Text("Disciplina", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedDisciplineId.isBlank(),
                                        onClick = { selectedDisciplineId = ""; selectedGroupId = ""; selectedTournamentId = "" },
                                        label = { Text("Todas") },
                                        colors = salDarkChipColors(),
                                        modifier = Modifier.testTag("analytics_disc_all")
                                    )
                                }
                                items(disciplines, key = { it.id }) { d ->
                                    FilterChip(
                                        selected = selectedDisciplineId == d.id,
                                        onClick = {
                                            selectedDisciplineId = if (selectedDisciplineId == d.id) "" else d.id
                                            selectedGroupId = ""
                                            selectedTournamentId = ""
                                        },
                                        label = { Text(d.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                        if (studentUidFilter.isBlank() && filteredGroups.isNotEmpty()) {
                            Text("Grupo", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedGroupId.isBlank(),
                                        onClick = { selectedGroupId = "" },
                                        label = { Text("Todos") },
                                        colors = salDarkChipColors()
                                    )
                                }
                                items(filteredGroups, key = { it.id }) { g ->
                                    FilterChip(
                                        selected = selectedGroupId == g.id,
                                        onClick = { selectedGroupId = if (selectedGroupId == g.id) "" else g.id },
                                        label = { Text(g.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                        if (studentUidFilter.isBlank() && students.isNotEmpty()) {
                            val visibleStudents = remember(students, selectedGroupId) {
                                (if (selectedGroupId.isBlank()) students else students.filter { it.groupId == selectedGroupId })
                                    .sortedBy { it.fullName.lowercase() }
                                    .take(25)
                            }
                            if (visibleStudents.isNotEmpty()) {
                                Text("Estudiante", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item {
                                        FilterChip(
                                            selected = selectedStudentUid.isBlank(),
                                            onClick = { selectedStudentUid = "" },
                                            label = { Text("Todos") },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                    items(visibleStudents, key = { it.userId.ifBlank { it.id } }) { st ->
                                        val stUid = st.userId.ifBlank { st.id }
                                        FilterChip(
                                            selected = selectedStudentUid == stUid,
                                            onClick = { selectedStudentUid = if (selectedStudentUid == stUid) "" else stUid },
                                            label = { Text(st.fullName) },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                }
                            }
                        }
                        if (filteredTournaments.isNotEmpty()) {
                            Text("Torneo", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedTournamentId.isBlank(),
                                        onClick = { selectedTournamentId = "" },
                                        label = { Text("Todos") },
                                        colors = salDarkChipColors()
                                    )
                                }
                                items(filteredTournaments, key = { it.id }) { t ->
                                    FilterChip(
                                        selected = selectedTournamentId == t.id,
                                        onClick = { selectedTournamentId = if (selectedTournamentId == t.id) "" else t.id },
                                        label = { Text(t.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SalMetricTile(
                                label = "Asistencia $seasonB",
                                value = "${comparison.attendancePctB}%",
                                helper = "Δ ${if (comparison.attendanceDelta >= 0) "+" else ""}${comparison.attendanceDelta}% vs $seasonA",
                                accent = WelcomeElectricCyan,
                                modifier = Modifier.weight(1f)
                            )
                            SalMetricTile(
                                label = "Promedio eval. $seasonB",
                                value = "${comparison.avgEvalB}",
                                helper = "Δ ${if (comparison.evalDelta >= 0) "+" else ""}${comparison.evalDelta} vs $seasonA",
                                accent = GoldAccent,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SalMetricTile(
                                label = "Sesiones comp.",
                                value = scopedCompletedSessions.toString(),
                                helper = "Estado FINISHED",
                                accent = WelcomeElectricBlue,
                                modifier = Modifier.weight(1f)
                            )
                            SalMetricTile(
                                label = "Eval. reg.",
                                value = scopedEvalCount.toString(),
                                helper = "Evaluaciones reales",
                                accent = WelcomeElectricVioletBright,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SalMetricTile(
                                label = "Logros",
                                value = scopedAchievementsCount.toString(),
                                helper = "Reconocimientos",
                                accent = GoldAccent,
                                modifier = Modifier.weight(1f)
                            )
                            SalMetricTile(
                                label = "Partidos fin.",
                                value = scopedFinishedMatches.toString(),
                                helper = "Torneos oficiales",
                                accent = WelcomeElectricCyan,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    SalDarkCard(
                        accentColor = WelcomeElectricCyan.copy(alpha = 0.55f),
                        modifier = Modifier.testTag("analytics_provenance_card")
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Verified, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(18.dp))
                                Text("Origen y trazabilidad de datos", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            }
                            SalStatusPill("100% Oficial — Sin mezcla de IA", WelcomeElectricCyan)
                        }
                        Text(
                            "Fuente: Firestore (attendance, sportEvaluations, classSessions, studentAchievements, tournamentMatches)",
                            color = WelcomeTextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Periodo: $seasonA vs $seasonB · ${granularity.spanishLabel}",
                            color = WelcomeTextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Método: Porcentaje real de asistencia y promedio aritmético",
                            color = WelcomeTextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Actualización: ${LimaTime.todayDateStr()} (${LimaTime.ZONE_ID})",
                            color = WelcomeTextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                item {
                    SportLineChart(
                        title = "Evolución de asistencia (${granularity.spanishLabel})",
                        points = series.map { it.label to it.attendanceRatePct },
                        maxValue = 100.0,
                        lineColor = WelcomeElectricCyan,
                        unitSuffix = "%"
                    )
                }

                item {
                    SportLineChart(
                        title = "Evolución de evaluaciones (${granularity.spanishLabel})",
                        points = series.map { it.label to it.avgEvaluation },
                        maxValue = 20.0,
                        lineColor = WelcomeElectricVioletBright
                    )
                }

                item {
                    SportBarChart(
                        title = "Comparación por dimensión ($seasonA vs $seasonB)",
                        items = listOf(
                            BarSeriesItem("Técnica", comparison.avgTechA, comparison.avgTechB),
                            BarSeriesItem("Táctica", comparison.avgTactA, comparison.avgTactB),
                            BarSeriesItem("Física", comparison.avgPhysA, comparison.avgPhysB),
                            BarSeriesItem("Actitud", comparison.avgAttA, comparison.avgAttB)
                        ),
                        primaryLabel = seasonA,
                        secondaryLabel = seasonB,
                        primaryColor = WelcomeElectricBlue,
                        secondaryColor = GoldAccent
                    )
                }

                if (groupRows.isNotEmpty()) {
                    item {
                        SportHorizontalBars(
                            title = "Comparación entre grupos ($seasonB · promedio)",
                            items = groupRows.map { "${it.groupName} (${it.attendancePct}%)" to it.avgEval },
                            accent = WelcomeElectricVioletBright,
                            valueFormatter = { "%.1f".format(it) }
                        )
                    }
                }

                if (disciplineDist.isNotEmpty()) {
                    item {
                        SportHorizontalBars(
                            title = "Distribución de deportistas por disciplina",
                            items = disciplineDist,
                            accent = WelcomeElectricCyan,
                            valueFormatter = { "${it.toInt()} dep." }
                        )
                    }
                }

                if (canExport) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val spec = SeasonAnalyticsEngine.buildExportSpec(title, series, comparison)
                                    ReportExportHelper.exportAndSharePdf(context, spec)
                                        .onSuccess { onFeedback("PDF de evolución generado.") }
                                        .onFailure { onFeedback(it.localizedMessage ?: "No se pudo exportar PDF.") }
                                },
                                modifier = Modifier.weight(1f).testTag("analytics_export_pdf")
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeElectricCyan)
                                Spacer(Modifier.size(4.dp))
                                Text("Exportar PDF", color = WelcomeElectricCyan)
                            }
                            OutlinedButton(
                                onClick = {
                                    val spec = SeasonAnalyticsEngine.buildExportSpec(title, series, comparison)
                                    ReportExportHelper.exportAndShareXlsx(context, spec)
                                        .onSuccess { onFeedback("Excel de evolución generado.") }
                                        .onFailure { onFeedback(it.localizedMessage ?: "No se pudo exportar Excel.") }
                                },
                                modifier = Modifier.weight(1f).testTag("analytics_export_xlsx")
                            ) {
                                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldAccent)
                                Spacer(Modifier.size(4.dp))
                                Text("Exportar XLSX", color = GoldAccent)
                            }
                        }
                    }
                }
            }
        }
    }
}
