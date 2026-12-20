package com.example.ui.admin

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.model.Discipline
import com.example.model.InventoryItem
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.Tournament
import com.example.model.TrainingGroup
import com.example.ui.components.BarSeriesItem
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SalMetricTile
import com.example.ui.components.SportBarChart
import com.example.ui.components.SportHorizontalBars
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.components.salDarkChipColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeTextPrimary
import com.example.util.DashboardTimeRange
import com.example.util.InstitutionalDashboardEngine
import com.example.util.ReportExportHelper

/**
 * Phase 11: Executive Institutional Dashboard (strictly aggregate KPIs, zero student PII).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminInstitutionalDashboardScreen(
    students: List<StudentProfile>,
    teachers: List<TeacherProfile>,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    attendance: List<AttendanceRecord>,
    fees: List<StudentFee>,
    tournaments: List<Tournament>,
    inventory: List<InventoryItem>,
    pendingAchievements: Int,
    activeGuardianLinks: Int,
    sessions: List<com.example.model.ClassSession> = emptyList(),
    announcements: List<com.example.model.Announcement> = emptyList(),
    auditLogs: List<com.example.model.AuditLogEntry> = emptyList(),
    categories: List<com.example.model.Category> = emptyList(),
    evaluations: List<com.example.model.SportEvaluation> = emptyList(),
    matches: List<com.example.model.TournamentMatch> = emptyList(),
    callUps: List<com.example.model.TeamCallUp> = emptyList(),
    sportsTvItems: List<com.example.model.SportsTvItem> = emptyList(),
    onOpenInventory: () -> Unit,
    onOpenAchievements: () -> Unit,
    onOpenGuardians: () -> Unit,
    onOpenTournaments: () -> Unit,
    onOpenReportsCenter: (() -> Unit)? = null,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var range by remember { mutableStateOf(DashboardTimeRange.DAYS_90) }
    var filterGroupId by remember { mutableStateOf("") }
    var filterDisciplineId by remember { mutableStateOf("") }
    var filterCategoryId by remember { mutableStateOf("") }
    var filterSeason by remember { mutableStateOf("") }
    val kpis = remember(range, students, teachers, groups, disciplines, attendance, fees, tournaments, inventory, pendingAchievements, activeGuardianLinks) {
        InstitutionalDashboardEngine.compute(
            range, students, teachers, groups, disciplines, attendance, fees,
            tournaments, inventory, pendingAchievements, activeGuardianLinks
        )
    }
    val dedupStats = remember(
        filterGroupId, filterDisciplineId, filterCategoryId, filterSeason,
        students, teachers, groups, disciplines, categories, sessions, attendance,
        evaluations, tournaments, matches, callUps, fees, inventory, announcements, sportsTvItems
    ) {
        com.example.util.InstitutionalReportsEngine.computeDeduplicatedInstitutionalStats(
            filter = com.example.util.ReportFilter(
                groupId = filterGroupId,
                disciplineId = filterDisciplineId,
                categoryId = filterCategoryId,
                seasonLabel = filterSeason
            ),
            data = com.example.util.ReportDataSnapshot(
                students = students,
                teachers = teachers,
                groups = groups,
                disciplines = disciplines,
                categories = categories,
                sessions = sessions,
                attendance = attendance,
                evaluations = evaluations,
                tournaments = tournaments,
                matches = matches,
                callUps = callUps,
                fees = fees,
                inventory = inventory,
                announcements = announcements,
                sportsTvItems = sportsTvItems
            )
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Dashboard Institucional",
                subtitle = "KPIs agregados sin PII individual",
                onBack = onBack,
                backTag = "inst_dashboard_back_button",
                actions = {
                    IconButton(
                        onClick = {
                            ReportExportHelper.exportAndSharePdf(context, InstitutionalDashboardEngine.buildExecutiveExportSpec(range, kpis))
                                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo exportar PDF.") }
                        },
                        modifier = Modifier.testTag("inst_dashboard_export_pdf")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Exportar resumen PDF", tint = WelcomeElectricCyan)
                    }
                    IconButton(
                        onClick = {
                            ReportExportHelper.exportAndShareXlsx(context, InstitutionalDashboardEngine.buildExecutiveExportSpec(range, kpis))
                                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo exportar Excel.") }
                        },
                        modifier = Modifier.testTag("inst_dashboard_export_xlsx")
                    ) {
                        Icon(Icons.Default.TableChart, contentDescription = "Exportar resumen Excel", tint = GoldAccent)
                    }
                }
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
                modifier = Modifier.fillMaxSize().widthIn(max = 920.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DashboardTimeRange.entries.forEach { r ->
                            FilterChip(
                                selected = range == r,
                                onClick = { range = r },
                                label = { Text(r.spanishLabel) },
                                colors = salDarkChipColors(),
                                modifier = Modifier.testTag("inst_range_${r.name.lowercase()}")
                            )
                        }
                        FilterChip(
                            selected = filterSeason == "2026",
                            onClick = { filterSeason = if (filterSeason == "2026") "" else "2026" },
                            label = { Text("Temp. 2026") },
                            colors = salDarkChipColors()
                        )
                        groups.take(6).forEach { g ->
                            FilterChip(
                                selected = filterGroupId == g.id,
                                onClick = { filterGroupId = if (filterGroupId == g.id) "" else g.id },
                                label = { Text(g.name) },
                                colors = salDarkChipColors()
                            )
                        }
                        disciplines.take(4).forEach { d ->
                            FilterChip(
                                selected = filterDisciplineId == d.id,
                                onClick = { filterDisciplineId = if (filterDisciplineId == d.id) "" else d.id },
                                label = { Text(d.name) },
                                colors = salDarkChipColors()
                            )
                        }
                        categories.take(4).forEach { c ->
                            FilterChip(
                                selected = filterCategoryId == c.id,
                                onClick = { filterCategoryId = if (filterCategoryId == c.id) "" else c.id },
                                label = { Text(c.name) },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                }

                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile("Deportistas", kpis.activeStudents.toString(), WelcomeElectricCyan, Modifier.weight(1f))
                        SalMetricTile("Profesores", kpis.activeTeachers.toString(), WelcomeElectricVioletBright, Modifier.weight(1f))
                        SalMetricTile("Grupos", kpis.activeGroups.toString(), WelcomeElectricBlue, Modifier.weight(1f))
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile("Asistencia", "${kpis.attendanceRatePct}%", Color(0xFF22C55E), Modifier.weight(1f), "${kpis.attendanceTotalRecords} reg.")
                        SalMetricTile("Recaudado", "S/ ${"%.0f".format(kpis.collectedPen)}", Color(0xFF22C55E), Modifier.weight(1f))
                        SalMetricTile("Vencido", "S/ ${"%.0f".format(kpis.overduePen)}", if (kpis.overduePen > 0) SportRed else WelcomeElectricBlue, Modifier.weight(1f))
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile("Pendiente", "S/ ${"%.0f".format(kpis.pendingPen)}", GoldAccent, Modifier.weight(1f))
                        SalMetricTile("Torneos activos", kpis.activeTournaments.toString(), WelcomeElectricCyan, Modifier.weight(1f))
                        SalMetricTile("Tutores activos", kpis.activeGuardianLinks.toString(), WelcomeElectricVioletBright, Modifier.weight(1f))
                    }
                }
                item {
                    val todayIso = remember { com.example.util.LimaTime.todayDateStr() }
                    val scheduledSessionsCount = remember(sessions, todayIso) {
                        sessions.count {
                            it.sessionDate >= todayIso &&
                                it.parsedStatus != com.example.model.SessionStatus.CANCELLED &&
                                it.parsedStatus != com.example.model.SessionStatus.FINISHED
                        }
                    }
                    val activeAnnouncements = remember(announcements) { announcements.filter { it.active } }
                    val ackAnnouncements = remember(activeAnnouncements) { activeAnnouncements.count { it.requiresAck } }
                    val availableUnits = remember(inventory) { inventory.filter { it.active }.sumOf { it.availableQuantity } }
                    val loanedUnits = remember(inventory) { inventory.filter { it.active }.sumOf { it.loanedQuantity } }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile("Sesiones prog.", scheduledSessionsCount.toString(), WelcomeElectricBlue, Modifier.weight(1f))
                        SalMetricTile("Comunicados", activeAnnouncements.size.toString(), GoldAccent, Modifier.weight(1f), "$ackAnnouncements con acuse")
                        SalMetricTile("Unid. disp.", availableUnits.toString(), WelcomeElectricCyan, Modifier.weight(1f), "$loanedUnits en uso")
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile("Entr. fin.", dedupStats.completedTrainings.toString(), WelcomeElectricCyan, Modifier.weight(1f), "Cancel.: ${dedupStats.cancelledSessions}")
                        SalMetricTile("Part. torneo", dedupStats.tournamentParticipants.toString(), WelcomeElectricVioletBright, Modifier.weight(1f), "${dedupStats.finishedMatches} part. fin.")
                        SalMetricTile("SPORTS TV", dedupStats.sportsTvPublishedCount.toString(), GoldAccent, Modifier.weight(1f), "Prom. ${dedupStats.seasonEvalAvg}/20")
                    }
                }

                if (kpis.lowStockItems > 0 || kpis.pendingAchievements > 0) {
                    item {
                        SalInfoBanner(
                            icon = Icons.Default.Warning,
                            title = "Alertas operativas",
                            body = buildString {
                                if (kpis.lowStockItems > 0) append("${kpis.lowStockItems} artículo(s) de inventario en stock bajo. ")
                                if (kpis.pendingAchievements > 0) append("${kpis.pendingAchievements} propuesta(s) de logro pendientes de aprobación.")
                            }.trim(),
                            accent = GoldAccent
                        )
                    }
                }

                item {
                    SportBarChart(
                        title = "Evolución financiera mensual (S/)",
                        items = kpis.monthlyFinance.map { BarSeriesItem(it.first, it.second, it.third) },
                        primaryLabel = "Recaudado",
                        secondaryLabel = "Pend./Venc.",
                        primaryColor = Color(0xFF22C55E),
                        secondaryColor = GoldAccent
                    )
                }

                item {
                    SportHorizontalBars(
                        title = "Deportistas por disciplina",
                        items = kpis.disciplineCounts,
                        accent = WelcomeElectricCyan,
                        valueFormatter = { "${it.toInt()}" }
                    )
                }

                item {
                    SalDarkCard {
                        Text("Accesos rápidos de gestión", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.size(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenTournaments, modifier = Modifier.testTag("inst_quick_tournaments")) {
                                Text("Torneos", color = WelcomeElectricCyan)
                            }
                            OutlinedButton(onClick = onOpenInventory, modifier = Modifier.testTag("inst_quick_inventory")) {
                                Text("Inventario", color = GoldAccent)
                            }
                            OutlinedButton(onClick = onOpenAchievements, modifier = Modifier.testTag("inst_quick_achievements")) {
                                Text("Logros", color = WelcomeElectricVioletBright)
                            }
                            OutlinedButton(onClick = onOpenGuardians, modifier = Modifier.testTag("inst_quick_guardians")) {
                                Text("Tutores", color = WelcomeTextPrimary)
                            }
                            if (onOpenReportsCenter != null) {
                                OutlinedButton(onClick = onOpenReportsCenter, modifier = Modifier.testTag("inst_quick_reports_center")) {
                                    Text("Reportes (9)", color = WelcomeElectricCyan)
                                }
                            }
                        }
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = "Fuentes deduplicadas: students, teachers, trainingGroups, classSessions, attendanceRecords, sportEvaluations, tournamentMatches, teamCallUps, sportsTvItems.",
                            color = com.example.ui.theme.WelcomeTextMuted,
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall
                        )
                    }
                }

                item {
                    val recentLogs = remember(auditLogs) {
                        auditLogs.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(6)
                    }
                    SalDarkCard {
                        Text("Actividad reciente (auditoría)", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.size(4.dp))
                        if (recentLogs.isEmpty()) {
                            Text(
                                "Sin registros recientes de actividad.",
                                color = com.example.ui.theme.WelcomeTextMuted,
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                            )
                        } else {
                            recentLogs.forEach { log ->
                                androidx.compose.foundation.layout.Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = log.action.replace("_", " "),
                                        color = WelcomeElectricCyan,
                                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (log.newSummary.isNotBlank()) {
                                        Text(
                                            text = log.newSummary,
                                            color = com.example.ui.theme.WelcomeTextSecondary,
                                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Text(
                                        text = "${log.entityType} · ${com.example.util.LimaTime.formatTimestampPe(log.createdAt)}",
                                        color = com.example.ui.theme.WelcomeTextMuted,
                                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
