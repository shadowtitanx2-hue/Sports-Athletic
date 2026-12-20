package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FinanceCalculators
import com.example.model.AcademySettings
import com.example.model.FeeStatus
import com.example.model.PaymentMethodType
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FeeStatusBadge
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.ui.components.BarSeriesItem
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SportBarChart
import com.example.ui.theme.GoldAccent
import com.example.util.ExportReportSpec
import com.example.util.LimaTime
import com.example.util.ReportExportHelper
import com.example.viewmodel.AcademySessionViewModel
import androidx.compose.material.icons.filled.Security
import java.util.Calendar

@Composable
fun AdminFinanceScreen(vm: AcademySessionViewModel) {
    var tab by remember { mutableIntStateOf(0) } // 0=Resumen y Config, 1=Cuotas, 2=Izipay y Exportar
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Resumen/Config") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Cuotas") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Izipay/Export") })
        }
        when (tab) {
            0 -> AdminFinanceConfigTab(vm)
            1 -> AdminFeesManagementTab(vm)
            else -> AdminIzipayAndExportTab(vm)
        }
    }
}

@Composable
private fun AdminFinanceConfigTab(vm: AcademySessionViewModel) {
    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()
    val today = remember { FinanceCalculators.todayLimaIso() }
    val metrics = remember(fees, today) { FinanceCalculators.summarize(fees, today) }

    var monthlyFeeStr by remember(settings.defaultMonthlyFeePen) { mutableStateOf(settings.defaultMonthlyFeePen.toString()) }
    var dueDayStr by remember(settings.defaultFeeDueDay) { mutableStateOf(settings.defaultFeeDueDay.toString()) }
    var topsStudents by remember(settings.sportsTopsVisibleToStudents) { mutableStateOf(settings.sportsTopsVisibleToStudents) }
    var topsTeachers by remember(settings.sportsTopsVisibleToTeachers) { mutableStateOf(settings.sportsTopsVisibleToTeachers) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AdminSectionHeader(
                eyebrow = "Módulo Financiero",
                title = "Cuotas, Becas e Izipay",
                subtitle = "Control financiero exclusivo de Administración y Super Admin"
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = StatusInProgressBg)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("S/ ${"%.2f".format(metrics.totalCollectedPen)}", style = MaterialTheme.typography.titleLarge, color = StatusInProgressFg, fontWeight = FontWeight.Bold)
                        Text("Recaudado (${metrics.paidCount})", style = MaterialTheme.typography.labelSmall, color = StatusInProgressFg)
                    }
                }
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = GoldContainer)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("S/ ${"%.2f".format(metrics.totalPendingPen)}", style = MaterialTheme.typography.titleLarge, color = NavyPrimary, fontWeight = FontWeight.Bold)
                        Text("Pendiente (${metrics.pendingCount + metrics.inReviewCount})", style = MaterialTheme.typography.labelSmall, color = NavyPrimary)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = StatusCancelledBg)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("S/ ${"%.2f".format(metrics.totalOverduePen)}", style = MaterialTheme.typography.titleLarge, color = StatusCancelledFg, fontWeight = FontWeight.Bold)
                        Text("Vencido (${metrics.overdueCount})", style = MaterialTheme.typography.labelSmall, color = StatusCancelledFg)
                    }
                }
                Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = StatusModifiedBg)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("${metrics.inReviewCount} rev. · ${metrics.scholarshipCount} beca", style = MaterialTheme.typography.titleMedium, color = StatusModifiedFg, fontWeight = FontWeight.Bold)
                        Text("Comprobantes / Exonerados", style = MaterialTheme.typography.labelSmall, color = StatusModifiedFg)
                    }
                }
            }
        }
        item {
            SalInfoBanner(
                icon = Icons.Default.Security,
                title = "Modo seguro de cobros (${settings.izipayEnvironment.ifBlank { "TEST" }})",
                body = "Esta versión no ejecuta cobros reales desde el cliente. Los comprobantes cargados por alumnos quedan EN REVISIÓN y solo administración o webhook HMAC en backend puede confirmar PAGADO.",
                accent = GoldAccent
            )
        }
        item {
            val monthlyBars = remember(fees, today) {
                fees.groupBy { "%04d-%02d".format(it.year, it.month) }
                    .toSortedMap().entries.toList().takeLast(6)
                    .map { (ym, list) ->
                        val paid = list.filter { it.effectiveStatus(today) == FeeStatus.PAGADO }.sumOf { it.finalAmountPen }
                        val due = list.filter { it.effectiveStatus(today) != FeeStatus.PAGADO }.sumOf { it.finalAmountPen }
                        BarSeriesItem(ym.takeLast(5), paid, due)
                    }
            }
            if (monthlyBars.isNotEmpty()) {
                SportBarChart(
                    title = "Resumen mensual (Recaudado vs Pend./Venc.)",
                    items = monthlyBars,
                    primaryLabel = "Recaudado",
                    secondaryLabel = "Pend./Venc.",
                    primaryColor = Color(0xFF22C55E),
                    secondaryColor = GoldAccent
                )
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tarifa Base y Visibilidad SPORTS TOPS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = monthlyFeeStr,
                            onValueChange = { monthlyFeeStr = it },
                            label = { Text("Cuota mensual base (S/)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = dueDayStr,
                            onValueChange = { dueDayStr = it.filter(Char::isDigit) },
                            label = { Text("Día vencimiento") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Mostrar SPORTS TOPS a Alumnos", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = topsStudents, onCheckedChange = { topsStudents = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Mostrar SPORTS TOPS a Profesores", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = topsTeachers, onCheckedChange = { topsTeachers = it })
                    }
                    Button(
                        onClick = {
                            vm.expansion.saveFinancialAndTopsConfig(
                                defaultMonthlyFeePen = monthlyFeeStr.toDoubleOrNull()?.coerceIn(0.0, 10000.0) ?: 70.0,
                                defaultFeeDueDay = dueDayStr.toLongOrNull()?.coerceIn(1L, 28L) ?: 10L,
                                sportsTopsVisibleToStudents = topsStudents,
                                sportsTopsVisibleToTeachers = topsTeachers,
                                izipayEnabled = settings.izipayEnabled,
                                izipayEnvironment = settings.izipayEnvironment,
                                izipayMerchantId = settings.izipayMerchantId,
                                izipayPublicKey = settings.izipayPublicKey,
                                izipayEndpoint = settings.izipayEndpoint
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_finance_config_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guardar Tarifa Base y Sports Tops")
                    }
                }
            }
        }

        item {
            AdminIzipayBackOfficeSection(vm = vm, settings = settings)
        }
    }
}

@Composable
private fun AdminFeesManagementTab(vm: AcademySessionViewModel) {
    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()

    val today = remember { FinanceCalculators.todayLimaIso() }
    var filterStatus by remember { mutableStateOf("TODOS") }
    var filterGroupId by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var showGenerateDialog by remember { mutableStateOf(false) }
    var editTermsTarget by remember { mutableStateOf<StudentFee?>(null) }
    var approveTarget by remember { mutableStateOf<StudentFee?>(null) }
    var rejectTarget by remember { mutableStateOf<StudentFee?>(null) }

    val filtered = remember(fees, filterStatus, filterGroupId, query, today) {
        fees.filter { fee ->
            val effective = fee.effectiveStatus(today).name
            val matchesStatus = filterStatus == "TODOS" || effective == filterStatus
            val matchesGroup = filterGroupId.isBlank() || fee.groupId == filterGroupId
            val q = query.trim().lowercase()
            val matchesQuery = q.isBlank() || fee.studentName.lowercase().contains(q) || fee.groupName.lowercase().contains(q)
            matchesStatus && matchesGroup && matchesQuery
        }.sortedWith(compareByDescending<StudentFee> { it.year }.thenByDescending { it.month }.thenBy { it.studentName })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Gestión de Cuotas (${filtered.size})", style = MaterialTheme.typography.titleLarge)
                Button(
                    onClick = { showGenerateDialog = true },
                    modifier = Modifier.height(48.dp).testTag("admin_generate_fees_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Generar")
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Buscar por alumno o grupo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("TODOS", "PENDIENTE", "VENCIDO", "EN_REVISION", "PAGADO", "RECHAZADO").forEach { st ->
                    FilterChip(selected = filterStatus == st, onClick = { filterStatus = st }, label = { Text(st) })
                }
            }
        }
        if (groups.isNotEmpty()) {
            item {
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = filterGroupId.isBlank(), onClick = { filterGroupId = "" }, label = { Text("Todos los grupos") })
                    groups.forEach { g ->
                        FilterChip(selected = filterGroupId == g.id, onClick = { filterGroupId = if (filterGroupId == g.id) "" else g.id }, label = { Text(g.name) })
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Sin cuotas para este filtro",
                    subtitle = "Usa 'Generar' para emitir cuotas mensuales individuales, por selección o por grupo.",
                    icon = Icons.Default.Payments
                )
            }
        } else {
            items(filtered, key = { it.id }) { fee ->
                val eff = fee.effectiveStatus(today)
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(fee.studentName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${FinanceCalculators.monthNameEs(fee.month)} ${fee.year} · ${fee.groupName.ifBlank { "Sin grupo" }}", style = MaterialTheme.typography.bodySmall)
                            }
                            FeeStatusBadge(eff)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Monto final: S/ ${"%.2f".format(fee.finalAmountPen)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Text("Vence: ${fee.dueDate}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (fee.discountAmountPen > 0 || fee.isScholarshipExempt) {
                            Text(
                                if (fee.isScholarshipExempt) "Beca / Exoneración total (${fee.discountReason})"
                                else "Base S/ ${"%.2f".format(fee.originalAmountPen)} · Desc. S/ ${"%.2f".format(fee.discountAmountPen)} (${fee.discountReason})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        if (fee.transactionRef.isNotBlank() || fee.receiptNote.isNotBlank()) {
                            Text(
                                "Op.: ${fee.transactionRef.ifBlank { "-" }} · ${fee.receiptNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (fee.rejectionReason.isNotBlank() && eff == FeeStatus.RECHAZADO) {
                            Text("Observación: ${fee.rejectionReason}", style = MaterialTheme.typography.bodySmall, color = SportRed)
                        }
                        HorizontalDivider()
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (eff == FeeStatus.EN_REVISION) {
                                Button(
                                    onClick = { approveTarget = fee },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Aprobar")
                                }
                                OutlinedButton(
                                    onClick = { rejectTarget = fee },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rechazar")
                                }
                            } else if (eff != FeeStatus.PAGADO) {
                                Button(
                                    onClick = { approveTarget = fee },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text("Registrar Pago")
                                }
                            }
                            OutlinedButton(
                                onClick = { editTermsTarget = fee },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Beca/Monto")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGenerateDialog) {
        GenerateFeesDialog(
            students = students,
            groups = groups,
            defaultAmount = settings.defaultMonthlyFeePen,
            defaultDueDay = settings.defaultFeeDueDay.toInt(),
            onDismiss = { showGenerateDialog = false },
            onConfirm = { targetStudents, month, year, amount, discount, reason, isBeca, dueDay ->
                vm.expansion.generateMonthlyFees(targetStudents, month, year, amount, discount, reason, isBeca, dueDay)
                showGenerateDialog = false
            }
        )
    }

    approveTarget?.let { fee ->
        var method by remember {
            mutableStateOf(
                if (fee.parsedPaymentMethod == PaymentMethodType.NONE) PaymentMethodType.MANUAL_YAPE_PLIN else fee.parsedPaymentMethod
            )
        }
        var txRef by remember { mutableStateOf(fee.transactionRef) }
        AlertDialog(
            onDismissRequest = { approveTarget = null },
            title = { Text("Confirmar Pago · ${fee.studentName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cuota: ${FinanceCalculators.monthNameEs(fee.month)} ${fee.year} · S/ ${"%.2f".format(fee.finalAmountPen)}")
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            PaymentMethodType.MANUAL_CASH,
                            PaymentMethodType.MANUAL_TRANSFER,
                            PaymentMethodType.MANUAL_YAPE_PLIN,
                            PaymentMethodType.SCHOLARSHIP_EXEMPT
                        ).forEach { m ->
                            FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.spanishLabel) })
                        }
                    }
                    OutlinedTextField(value = txRef, onValueChange = { txRef = it }, label = { Text("N° operación / recibo") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.expansion.recordAdminFeeDecision(fee, approveAsPaid = true, paymentMethod = method, transactionRef = txRef)
                    approveTarget = null
                }) { Text("Confirmar PAGADO") }
            },
            dismissButton = { TextButton(onClick = { approveTarget = null }) { Text("Cancelar") } }
        )
    }

    rejectTarget?.let { fee ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejectTarget = null },
            title = { Text("Rechazar Comprobante") },
            text = { OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo de rechazo") }, minLines = 2) },
            confirmButton = {
                Button(
                    onClick = {
                        vm.expansion.recordAdminFeeDecision(fee, approveAsPaid = false, paymentMethod = fee.parsedPaymentMethod, transactionRef = fee.transactionRef, rejectionReason = reason)
                        rejectTarget = null
                    },
                    enabled = reason.trim().length >= 3,
                    colors = ButtonDefaults.buttonColors(containerColor = SportRed)
                ) { Text("Rechazar") }
            },
            dismissButton = { TextButton(onClick = { rejectTarget = null }) { Text("Cancelar") } }
        )
    }

    editTermsTarget?.let { fee ->
        var amountStr by remember { mutableStateOf(fee.originalAmountPen.toString()) }
        var discountStr by remember { mutableStateOf(fee.discountAmountPen.toString()) }
        var reason by remember { mutableStateOf(fee.discountReason) }
        var beca by remember { mutableStateOf(fee.isScholarshipExempt) }
        var due by remember { mutableStateOf(fee.dueDate) }
        AlertDialog(
            onDismissRequest = { editTermsTarget = null },
            title = { Text("Ajustar Cuota · ${fee.studentName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Monto base S/") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = discountStr, onValueChange = { discountStr = it }, label = { Text("Descuento S/") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo descuento / beca") })
                    OutlinedTextField(value = due, onValueChange = { due = it }, label = { Text("Vencimiento YYYY-MM-DD") })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = beca, onCheckedChange = { beca = it })
                        Text("Exonerado por Beca Completa (S/ 0.00)")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.expansion.updateFeeTerms(
                        fee = fee,
                        originalAmountPen = amountStr.toDoubleOrNull() ?: fee.originalAmountPen,
                        discountAmountPen = discountStr.toDoubleOrNull() ?: 0.0,
                        discountReason = reason,
                        isScholarshipExempt = beca,
                        dueDate = due
                    )
                    editTermsTarget = null
                }) { Text("Guardar Cambios") }
            },
            dismissButton = { TextButton(onClick = { editTermsTarget = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun GenerateFeesDialog(
    students: List<StudentProfile>,
    groups: List<TrainingGroup>,
    defaultAmount: Double,
    defaultDueDay: Int,
    onDismiss: () -> Unit,
    onConfirm: (List<StudentProfile>, Int, Int, Double, Double, String, Boolean, Int) -> Unit
) {
    val activeStudents = remember(students) { students.filter { it.status == "ACTIVE" && it.userId.isNotBlank() } }
    val nowCal = remember { LimaTime.parseYmd(LimaTime.todayDateStr()) ?: Calendar.getInstance() }
    var scopeMode by remember { mutableIntStateOf(0) } // 0=Todos, 1=Por Grupo, 2=Individuales
    var selectedGroupId by remember { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
    var selectedUids by remember { mutableStateOf(emptySet<String>()) }
    var monthStr by remember { mutableStateOf((nowCal.get(Calendar.MONTH) + 1).toString()) }
    var yearStr by remember { mutableStateOf(nowCal.get(Calendar.YEAR).toString()) }
    var amountStr by remember { mutableStateOf(defaultAmount.toString()) }
    var discountStr by remember { mutableStateOf("0") }
    var reason by remember { mutableStateOf("") }
    var dueDayStr by remember { mutableStateOf(defaultDueDay.toString()) }
    var isBeca by remember { mutableStateOf(false) }

    val targetStudents = when (scopeMode) {
        0 -> activeStudents
        1 -> activeStudents.filter { it.groupId == selectedGroupId }
        else -> activeStudents.filter { it.userId in selectedUids }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Generar Cuotas Mensuales") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = scopeMode == 0, onClick = { scopeMode = 0 }, label = { Text("Todos (${activeStudents.size})") })
                    FilterChip(selected = scopeMode == 1, onClick = { scopeMode = 1 }, label = { Text("Grupo") })
                    FilterChip(selected = scopeMode == 2, onClick = { scopeMode = 2 }, label = { Text("Selección") })
                }
                if (scopeMode == 1) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.forEach { g ->
                            FilterChip(selected = selectedGroupId == g.id, onClick = { selectedGroupId = g.id }, label = { Text(g.name) })
                        }
                    }
                } else if (scopeMode == 2) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        activeStudents.forEach { stu ->
                            FilterChip(
                                selected = stu.userId in selectedUids,
                                onClick = {
                                    selectedUids = if (stu.userId in selectedUids) selectedUids - stu.userId else selectedUids + stu.userId
                                },
                                label = { Text(stu.fullName) }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = monthStr, onValueChange = { monthStr = it.filter(Char::isDigit) }, label = { Text("Mes (1-12)") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = yearStr, onValueChange = { yearStr = it.filter(Char::isDigit) }, label = { Text("Año") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = dueDayStr, onValueChange = { dueDayStr = it.filter(Char::isDigit) }, label = { Text("Día vto") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Monto S/") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = discountStr, onValueChange = { discountStr = it }, label = { Text("Desc. S/") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo descuento/beca (opcional)") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isBeca, onCheckedChange = { isBeca = it })
                    Text("Beca / Exoneración")
                }
                Text("Se aplicará a ${targetStudents.size} alumno(s).", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        targetStudents,
                        monthStr.toIntOrNull()?.coerceIn(1, 12) ?: (nowCal.get(Calendar.MONTH) + 1),
                        yearStr.toIntOrNull()?.coerceIn(2024, 2050) ?: nowCal.get(Calendar.YEAR),
                        amountStr.toDoubleOrNull() ?: defaultAmount,
                        discountStr.toDoubleOrNull() ?: 0.0,
                        reason,
                        isBeca,
                        dueDayStr.toIntOrNull()?.coerceIn(1, 28) ?: defaultDueDay
                    )
                },
                enabled = targetStudents.isNotEmpty()
            ) { Text("Emitir Cuotas") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun AdminIzipayAndExportTab(vm: AcademySessionViewModel) {
    val context = LocalContext.current
    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val txs = (vm.expansion.izipayTransactionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val today = remember { LimaTime.todayDateStr() }

    fun exportFinance(asPdf: Boolean) {
        val spec = ExportReportSpec(
            filePrefix = "reporte_financiero_$today",
            title = "Reporte Financiero de Cuotas",
            subtitle = "Generado por ${vm.currentUser.fullName} · $today",
            sheetName = "Finanzas",
            headers = listOf("Alumno", "Grupo", "Periodo", "Base S/", "Desc. S/", "Final S/", "Vence", "Estado", "Método", "Op."),
            rows = fees.map {
                listOf(
                    it.studentName,
                    it.groupName,
                    "${it.month}/${it.year}",
                    "%.2f".format(it.originalAmountPen),
                    "%.2f".format(it.discountAmountPen),
                    "%.2f".format(it.finalAmountPen),
                    it.dueDate,
                    it.effectiveStatus(today).spanishLabel,
                    it.parsedPaymentMethod.spanishLabel,
                    it.transactionRef.ifBlank { "-" }
                )
            }
        )
        val res = if (asPdf) ReportExportHelper.exportAndSharePdf(context, spec)
        else ReportExportHelper.exportAndShareXlsx(context, spec)
        res.onFailure { vm.reportActionMessage(it.localizedMessage ?: "No se pudo exportar reporte financiero.") }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Exportar Reporte Financiero (${fees.size} cuotas)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { exportFinance(true) }, modifier = Modifier.weight(1f).height(48.dp).testTag("admin_export_finance_pdf")) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PDF")
                        }
                        OutlinedButton(onClick = { exportFinance(false) }, modifier = Modifier.weight(1f).height(48.dp).testTag("admin_export_finance_xlsx")) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Excel .xlsx")
                        }
                    }
                }
            }
        }
        item { Text("Auditoría de Transacciones Izipay (${txs.size})", style = MaterialTheme.typography.titleLarge) }
        if (txs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Sin transacciones Izipay registradas",
                    subtitle = "Las transacciones verificadas mediante HMAC-SHA-256 e IPN del servidor aparecerán aquí.",
                    icon = Icons.Default.CreditCard
                )
            }
        } else {
            items(txs, key = { it.id }) { tx ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(tx.studentName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            StatusBadge(tx.parsedStatus.spanishLabel, StatusScheduledBg, StatusScheduledFg)
                        }
                        Text("Order: ${tx.orderId} · S/ ${"%.2f".format(tx.amountPen)} ${tx.currency}", style = MaterialTheme.typography.bodySmall)
                        Text("HMAC verificado: ${if (tx.krHashVerified) "SÍ" else "NO"} · Fuente: ${tx.confirmationSource}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
