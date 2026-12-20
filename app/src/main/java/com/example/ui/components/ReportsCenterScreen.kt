package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.LocalPreferencesStore
import com.example.model.UserRole
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.InstitutionalReportType
import com.example.util.InstitutionalReportsEngine
import com.example.util.LimaTime
import com.example.util.ReportDataSnapshot
import com.example.util.ReportExportHelper
import com.example.util.ReportFilter
import com.example.util.ReportGenerationHistoryItem
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Automatic Reports Center supporting all 9 institutional report types, live preview,
 * minimal-PII protection, role gating (financial/inventory admin-only), PDF/CSV/XLSX export,
 * and local generation history.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsCenterScreen(
    role: UserRole,
    data: ReportDataSnapshot,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { LocalPreferencesStore(context) }
    val history by prefs.reportHistory.collectAsStateWithLifecycle(initialValue = emptyList())

    val availableTypes = remember(role) { InstitutionalReportsEngine.availableTypesFor(role) }
    var selectedType by remember(availableTypes) {
        mutableStateOf(availableTypes.firstOrNull() ?: InstitutionalReportType.ADMINISTRATIVE)
    }
    var selectedGroupId by remember { mutableStateOf("") }
    var selectedDisciplineId by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf("") }
    var selectedSeason by remember { mutableStateOf("") }

    val seasons = remember(data.tournaments, data.achievements) {
        (data.tournaments.map { it.seasonLabel } + data.achievements.map { it.seasonLabel } + listOf("2026"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedDescending()
    }

    val filter = remember(selectedGroupId, selectedDisciplineId, selectedCategoryId, selectedSeason) {
        ReportFilter(
            groupId = selectedGroupId,
            disciplineId = selectedDisciplineId,
            categoryId = selectedCategoryId,
            seasonLabel = selectedSeason
        )
    }

    val specResult = remember(selectedType, role, filter, data) {
        InstitutionalReportsEngine.buildReportSpec(selectedType, role, filter, data)
    }

    fun recordExport(format: String, rowCount: Int) {
        scope.launch {
            prefs.appendReportHistory(
                ReportGenerationHistoryItem(
                    id = "rep_${UUID.randomUUID().toString().take(10)}",
                    reportType = selectedType.name,
                    reportLabel = selectedType.labelEs,
                    format = format,
                    filterSummary = filter.summaryLabel(),
                    rowCount = rowCount,
                    generatedAtIso = LimaTime.todayDateStr()
                )
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Centro de Reportes",
                subtitle = "9 tipos · PDF, CSV y Excel (.xlsx)",
                onBack = onBack,
                backTag = "reports_center_back_button"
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
                    SalInfoBanner(
                        icon = Icons.Default.Shield,
                        title = "Privacidad y fuentes verificables",
                        body = "Los reportes deduplican entradas por ID y omiten datos personales sensibles (correos, teléfonos, DNI). Los reportes financieros y de inventario son exclusivos de administración.",
                        accent = WelcomeElectricCyan
                    )
                }

                item {
                    SalDarkCard {
                        Text("Tipo de reporte", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            availableTypes.forEach { type ->
                                FilterChip(
                                    selected = selectedType == type,
                                    onClick = { selectedType = type },
                                    label = { Text(type.labelEs) },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("report_type_${type.name.lowercase()}")
                                )
                            }
                        }
                        Text("Fuente: ${selectedType.sourceCollection}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)

                        if (seasons.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedSeason.isBlank(),
                                    onClick = { selectedSeason = "" },
                                    label = { Text("Todas las temp.") },
                                    colors = salDarkChipColors()
                                )
                                seasons.forEach { s ->
                                    FilterChip(
                                        selected = selectedSeason == s,
                                        onClick = { selectedSeason = if (selectedSeason == s) "" else s },
                                        label = { Text("Temp. $s") },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }

                        if (data.groups.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedGroupId.isBlank(),
                                    onClick = { selectedGroupId = "" },
                                    label = { Text("Todos los grupos") },
                                    colors = salDarkChipColors()
                                )
                                data.groups.take(20).forEach { g ->
                                    FilterChip(
                                        selected = selectedGroupId == g.id,
                                        onClick = { selectedGroupId = if (selectedGroupId == g.id) "" else g.id },
                                        label = { Text(g.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }

                        if (data.disciplines.size > 1 || data.categories.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                data.disciplines.forEach { d ->
                                    FilterChip(
                                        selected = selectedDisciplineId == d.id,
                                        onClick = { selectedDisciplineId = if (selectedDisciplineId == d.id) "" else d.id },
                                        label = { Text(d.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                                data.categories.forEach { c ->
                                    FilterChip(
                                        selected = selectedCategoryId == c.id,
                                        onClick = { selectedCategoryId = if (selectedCategoryId == c.id) "" else c.id },
                                        label = { Text(c.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                    }
                }

                val spec = specResult.getOrNull()
                if (spec != null) {
                    item {
                        SalDarkCard(accentColor = WelcomeElectricCyan.copy(alpha = 0.6f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Vista previa", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                SalStatusPill("${spec.rows.size} fila(s)", GoldAccent)
                            }
                            Text(spec.subtitle, color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    spec.headers.forEach { h ->
                                        Text(
                                            text = h,
                                            color = WelcomeElectricCyan,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.width(116.dp)
                                        )
                                    }
                                }
                                HorizontalDivider(color = WelcomeBorderSoft.copy(alpha = 0.25f))
                                if (spec.rows.isEmpty()) {
                                    Text("Sin registros para los filtros seleccionados.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                                } else {
                                    spec.rows.take(10).forEach { row ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            spec.headers.indices.forEach { idx ->
                                                Text(
                                                    text = row.getOrNull(idx).orEmpty(),
                                                    color = WelcomeTextSecondary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    modifier = Modifier.width(116.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (spec.rows.size > 10) {
                                        Text(
                                            "Mostrando 10 de ${spec.rows.size} filas. Exporta para ver el reporte completo.",
                                            color = WelcomeTextMuted,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        ReportExportHelper.exportAndSharePdf(context, spec)
                                            .onSuccess {
                                                recordExport("PDF", spec.rows.size)
                                                onFeedback("Reporte PDF generado y listo para compartir.")
                                            }
                                            .onFailure { onFeedback(it.localizedMessage ?: "Error al exportar PDF.") }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("report_export_pdf_button")
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("PDF")
                                }
                                OutlinedButton(
                                    onClick = {
                                        ReportExportHelper.exportAndShareCsv(context, spec)
                                            .onSuccess {
                                                recordExport("CSV", spec.rows.size)
                                                onFeedback("Reporte CSV generado y listo para compartir.")
                                            }
                                            .onFailure { onFeedback(it.localizedMessage ?: "Error al exportar CSV.") }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("report_export_csv_button")
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("CSV", color = WelcomeElectricCyan)
                                }
                                OutlinedButton(
                                    onClick = {
                                        ReportExportHelper.exportAndShareXlsx(context, spec)
                                            .onSuccess {
                                                recordExport("XLSX", spec.rows.size)
                                                onFeedback("Reporte Excel (.xlsx) generado y listo para compartir.")
                                            }
                                            .onFailure { onFeedback(it.localizedMessage ?: "Error al exportar Excel.") }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("report_export_xlsx_button")
                                ) {
                                    Icon(Icons.Default.TableChart, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("XLSX", color = GoldAccent)
                                }
                            }
                        }
                    }
                }

                item {
                    SalDarkCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.History, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp))
                            Text("Historial local de reportes", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        }
                        if (history.isEmpty()) {
                            Text("Aún no se han exportado reportes desde este dispositivo.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                items(history, key = { it.id }) { item ->
                    SalDarkCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(item.reportLabel, color = WelcomeTextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            SalStatusPill(item.format, WelcomeElectricCyan)
                        }
                        Text("${item.generatedAtIso} · ${item.rowCount} fila(s) · ${item.filterSummary}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
