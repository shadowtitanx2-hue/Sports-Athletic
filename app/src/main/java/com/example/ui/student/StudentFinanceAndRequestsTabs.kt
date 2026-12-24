package com.example.ui.student

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FinanceCalculators
import com.example.model.AcademySettings
import com.example.model.FeeStatus
import com.example.model.PaymentMethodType
import com.example.model.StudentFee
import com.example.model.StudentRequestStatus
import com.example.model.StudentRequestType
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EvaluationEvolutionChart
import com.example.ui.components.FeeStatusBadge
import com.example.ui.components.IzipayCheckoutDialog
import com.example.ui.components.LiveSportsRankingsView
import com.example.ui.components.NotificationCenterSection
import com.example.ui.components.SportsTopsSection
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun StudentProgressAndTopsTab(
    vm: AcademySessionViewModel,
    onOpenModule: (com.example.ui.components.ExpansionModuleKey) -> Unit = {}
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=Evaluaciones, 1=Logros, 2=SPORTS TOPS
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val tops = (vm.expansion.sportsTopsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val liveRankings = (vm.liveSports.rankingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = subTab == 0,
                    onClick = { subTab = 0 },
                    label = { Text("Mi Progreso (${evaluations.size})") },
                    modifier = Modifier.testTag("student_subtab_progress")
                )
                FilterChip(
                    selected = subTab == 1,
                    onClick = { subTab = 1 },
                    label = { Text("Mis Logros (${achievements.size})") },
                    modifier = Modifier.testTag("student_subtab_achievements")
                )
                FilterChip(
                    selected = subTab == 2,
                    onClick = { subTab = 2 },
                    label = { Text("SPORTS TOPS") },
                    modifier = Modifier.testTag("student_subtab_tops")
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                androidx.compose.material3.AssistChip(
                    onClick = { onOpenModule(com.example.ui.components.ExpansionModuleKey.SEASON_ANALYTICS) },
                    label = { Text("Evolución") },
                    modifier = Modifier.testTag("student_progress_open_analytics")
                )
                androidx.compose.material3.AssistChip(
                    onClick = { onOpenModule(com.example.ui.components.ExpansionModuleKey.ACHIEVEMENTS) },
                    label = { Text("Hall of Fame") },
                    modifier = Modifier.testTag("student_progress_open_hof")
                )
                androidx.compose.material3.AssistChip(
                    onClick = { onOpenModule(com.example.ui.components.ExpansionModuleKey.CHALLENGES) },
                    label = { Text("Academy Challenge") },
                    modifier = Modifier.testTag("student_progress_open_challenges")
                )
            }
        }

        when (subTab) {
            0 -> {
                item { EvaluationEvolutionChart(evaluations = evaluations) }
                val latest = evaluations.maxByOrNull { it.evaluationDate }
                if (latest != null) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Desglose Última Evaluación (${latest.periodLabel})", style = MaterialTheme.typography.titleMedium)
                                ScoreBarRow("Técnica", latest.technicalScore)
                                ScoreBarRow("Táctica", latest.tacticalScore)
                                ScoreBarRow("Física", latest.physicalScore)
                                ScoreBarRow("Actitud", latest.attitudeScore)
                                if (latest.objectiveSummary.isNotBlank()) {
                                    Text("Objetivo: ${latest.objectiveSummary}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                }
                                if (latest.observations.isNotBlank()) {
                                    Text("Observación del profesor: ${latest.observations}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                items(evaluations.sortedByDescending { it.evaluationDate }, key = { it.id }) { ev ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${ev.periodLabel} · ${ev.evaluationDate}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                StatusBadge("${ev.overallScore}/20", StatusScheduledBg, StatusScheduledFg)
                            }
                            Text("Téc ${ev.technicalScore} · Tác ${ev.tacticalScore} · Fís ${ev.physicalScore} · Act ${ev.attitudeScore}", style = MaterialTheme.typography.bodySmall)
                            if (ev.observations.isNotBlank()) Text(ev.observations, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            1 -> {
                if (achievements.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Aún no tienes logros registrados",
                            subtitle = "Tu constancia, puntualidad y evaluaciones destacadas generarán insignias oficiales aquí.",
                            icon = Icons.Default.MilitaryTech
                        )
                    }
                } else {
                    items(achievements.sortedByDescending { it.awardedDate }, key = { it.id }) { ach ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(32.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(ach.title, style = MaterialTheme.typography.titleMedium)
                                        StatusBadge(ach.parsedCategory.spanishLabel, StatusInProgressBg, StatusInProgressFg)
                                    }
                                    if (ach.description.isNotBlank()) Text(ach.description, style = MaterialTheme.typography.bodyMedium)
                                    Text("Otorgado por ${ach.awardedByName.ifBlank { "Academia" }} · ${ach.awardedDate}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                item {
                    LiveSportsRankingsView(
                        reports = liveRankings,
                        disciplines = disciplines,
                        groups = groups,
                        canApprove = false,
                        isStudentView = true,
                        currentUid = vm.currentUser.userId
                    )
                }
                item {
                    SportsTopsSection(
                        entries = tops,
                        groups = groups,
                        disciplines = disciplines,
                        categories = categories,
                        role = UserRole.STUDENT,
                        currentUid = vm.currentUser.userId,
                        topsEnabledForRole = settings.sportsTopsVisibleToStudents
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreBarRow(label: String, score: Double) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text("${score}/20", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { (score / 20.0).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun StudentPaymentsTab(vm: AcademySessionViewModel) {
    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val settingsReadState by vm.appSettingsReadState.collectAsStateWithLifecycle()
    val settings = (settingsReadState as? com.example.data.AppSettingsReadState.Verified)?.settings ?: AcademySettings(
        izipayEnabled = false,
        parentPortalEnabled = false
    )
    val isSettingsVerified = settingsReadState is com.example.data.AppSettingsReadState.Verified
    val checkoutState by vm.expansion.izipayCheckoutState.collectAsStateWithLifecycle()
    val today = remember { FinanceCalculators.todayLimaIso() }
    val summary = remember(fees, today) { FinanceCalculators.summarize(fees, today) }
    var paymentChooserTarget by remember { mutableStateOf<StudentFee?>(null) }
    var receiptTarget by remember { mutableStateOf<StudentFee?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = NavyPrimary)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Mis mensualidades",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = GoldAccent,
                            modifier = Modifier.testTag("student_fees_header")
                        )
                        StatusBadge(
                            if (isSettingsVerified) "Ref. S/ ${"%.2f".format(settings.defaultMonthlyFeePen)}/mes" else "Tarifa ref. no verificable",
                            GoldContainer,
                            NavyPrimary
                        )
                    }
                    Text("Total pagado: S/ ${"%.2f".format(summary.totalCollectedPen)}", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text(
                        "Pendiente: S/ ${"%.2f".format(summary.totalPendingPen)} · Vencido: S/ ${"%.2f".format(summary.totalOverduePen)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Text(
                        when {
                            !isSettingsVerified -> "Pagos en línea protegidos hasta verificar configuración institucional."
                            settings.izipayEnabled -> "Izipay habilitado por Administración (verificación HMAC en servidor)."
                            else -> "Pasarela Izipay preparada (pendiente de activación comercial). Puedes registrar comprobantes para revisión."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldAccent
                    )
                }
            }
        }

        if (fees.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Sin cuotas registradas aún",
                    subtitle = "Cuando Administración genere tus mensualidades aparecerán aquí con sus fechas de vencimiento."
                )
            }
        } else {
            val ordered = fees.sortedWith(compareByDescending<StudentFee> { it.year }.thenByDescending { it.month })
            items(ordered, key = { it.id }) { fee ->
                val effectiveStatus = fee.effectiveStatus(today)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("${FinanceCalculators.monthNameEs(fee.month)} ${fee.year}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Vence: ${fee.dueDate}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FeeStatusBadge(effectiveStatus)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Monto a pagar", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (fee.isScholarshipExempt) "S/ 0.00 (Beca / Exoneración)" else "S/ ${"%.2f".format(fee.finalAmountPen)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (fee.discountAmountPen > 0.0 && !fee.isScholarshipExempt) {
                            Text("Descuento aplicado: -S/ ${"%.2f".format(fee.discountAmountPen)} (${fee.discountReason})", style = MaterialTheme.typography.bodySmall, color = StatusInProgressFg)
                        }
                        if (fee.status == FeeStatus.RECHAZADO.name && fee.rejectionReason.isNotBlank()) {
                            Surface(color = StatusCancelledBg, shape = RoundedCornerShape(8.dp)) {
                                Text("Motivo de rechazo: ${fee.rejectionReason}", color = StatusCancelledFg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                            }
                        }
                        if (fee.status == FeeStatus.EN_REVISION.name) {
                            Surface(color = StatusModifiedBg, shape = RoundedCornerShape(8.dp)) {
                                Text("Comprobante en revisión administrativa (Ref: ${fee.transactionRef.ifBlank { "Sin ref." }}). No envíes otro pago.", color = StatusModifiedFg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                            }
                        }
                        if (effectiveStatus == FeeStatus.PAGADO) {
                            Surface(color = StatusInProgressBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "Mensualidad cancelada — sin saldo pendiente",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = StatusInProgressFg
                                    )
                                    Text(
                                        "Pagado el ${fee.paidAtLabel.ifBlank { fee.dueDate }} · ${fee.parsedPaymentMethod.spanishLabel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusInProgressFg
                                    )
                                    if (fee.transactionRef.isNotBlank()) {
                                        Text(
                                            "Operación / Ref: ${fee.transactionRef}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StatusInProgressFg
                                        )
                                    }
                                    if (fee.confirmedByName.isNotBlank()) {
                                        Text(
                                            "Verificado por: ${fee.confirmedByName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StatusInProgressFg
                                        )
                                    }
                                }
                            }
                        } else if (effectiveStatus != FeeStatus.EN_REVISION) {
                            if (fee.receiptNote.isNotBlank()) {
                                Text(
                                    "Última nota de pago: ${fee.receiptNote}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { paymentChooserTarget = fee },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("pay_fee_${fee.id}"),
                                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep)
                            ) {
                                Icon(Icons.Default.CreditCard, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Pagar mensualidad", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    paymentChooserTarget?.let { target ->
        val stillPayable = target.effectiveStatus(today).let {
            it != FeeStatus.PAGADO && it != FeeStatus.EN_REVISION
        }
        AlertDialog(
            onDismissRequest = { paymentChooserTarget = null },
            title = { Text("Pagar mensualidad · ${FinanceCalculators.monthNameEs(target.month)} ${target.year}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!stillPayable) {
                        Text(
                            "Esta mensualidad ya está pagada o en revisión.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text(
                            "Monto a pagar: ${if (target.isScholarshipExempt) "S/ 0.00 (Exonerado)" else "S/ ${"%.2f".format(target.finalAmountPen)}"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Elige cómo deseas realizar tu pago:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                paymentChooserTarget = null
                                vm.expansion.initiateIzipayCheckout(target, settings.izipayEnabled)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("pay_izipay_${target.id}"),
                            colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep)
                        ) {
                            Icon(Icons.Default.CreditCard, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (settings.izipayEnabled) "Izipay (Tarjeta / Yape Web)" else "Izipay (Pasarela Web)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                paymentChooserTarget = null
                                receiptTarget = target
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("submit_receipt_${target.id}")
                        ) {
                            Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Comprobante manual (Yape/Plin/Transf.)")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { paymentChooserTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Cerrar") }
            }
        )
    }

    receiptTarget?.let { target ->
        var method by remember { mutableStateOf(PaymentMethodType.MANUAL_YAPE_PLIN) }
        var ref by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { receiptTarget = null },
            title = { Text("Enviar comprobante · ${FinanceCalculators.monthNameEs(target.month)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("El comprobante quedará EN REVISIÓN hasta ser verificado por Administración.", style = MaterialTheme.typography.bodySmall)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(PaymentMethodType.MANUAL_YAPE_PLIN, PaymentMethodType.MANUAL_TRANSFER, PaymentMethodType.MANUAL_CASH).forEach { m ->
                            FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.spanishLabel) })
                        }
                    }
                    OutlinedTextField(value = ref, onValueChange = { ref = it }, label = { Text("N° de operación / código") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Detalle o titular del pago") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.expansion.submitStudentReceipt(target, method, ref, note)
                        receiptTarget = null
                    },
                    modifier = Modifier.testTag("confirm_submit_receipt_button")
                ) { Text("Enviar a revisión") }
            },
            dismissButton = { TextButton(onClick = { receiptTarget = null }) { Text("Cancelar") } }
        )
    }

    IzipayCheckoutDialog(
        state = checkoutState,
        onVerifyReturn = { fee, orderId, ans, hash -> vm.expansion.verifyIzipayReturn(fee, orderId, ans, hash) },
        onOpenManualReceipt = { fee -> receiptTarget = fee },
        onDismiss = { vm.expansion.dismissIzipayCheckout() }
    )
}

@Composable
fun StudentMorePortalTab(
    vm: AcademySessionViewModel,
    initialSubTab: Int = 0,
    onNavigateToPortalTab: ((Int) -> Unit)? = null,
    onOpenModule: (com.example.ui.components.ExpansionModuleKey) -> Unit = {},
    profileContent: @Composable () -> Unit
) {
    var subTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab) } // 0=Notificaciones, 1=Solicitudes, 2=Documentos, 3=Perfil
    val notifications = (vm.expansion.userNotificationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val requests = (vm.expansion.studentRequestsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val documents = (vm.expansion.documentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var showNewRequest by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val unread = notifications.count { !it.isRead }
            FilterChip(selected = subTab == 0, onClick = { subTab = 0 }, label = { Text(if (unread > 0) "Notif. ($unread)" else "Notificaciones") })
            FilterChip(selected = subTab == 1, onClick = { subTab = 1 }, label = { Text("Solicitudes (${requests.size})") })
            FilterChip(selected = subTab == 2, onClick = { subTab = 2 }, label = { Text("Documentos (${documents.size})") })
            FilterChip(selected = subTab == 3, onClick = { subTab = 3 }, label = { Text("Perfil y Avisos") })
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.material3.AssistChip(
                onClick = { onOpenModule(com.example.ui.components.ExpansionModuleKey.TOURNAMENTS) },
                label = { Text("Torneos") },
                modifier = Modifier.testTag("student_more_open_tournaments")
            )
            androidx.compose.material3.AssistChip(
                onClick = { onOpenModule(com.example.ui.components.ExpansionModuleKey.TEAM_MANAGEMENT) },
                label = { Text("Alineaciones") },
                modifier = Modifier.testTag("student_more_open_team")
            )
            androidx.compose.material3.AssistChip(
                onClick = { onOpenModule(com.example.ui.components.ExpansionModuleKey.SPORTS_TV) },
                label = { Text("SPORTS TV") },
                modifier = Modifier.testTag("student_more_open_sports_tv")
            )
        }
        HorizontalDivider()

        when (subTab) {
            0 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    NotificationCenterSection(
                        notifications = notifications,
                        onMarkRead = { id -> vm.expansion.markNotificationRead(id) },
                        onMarkAllRead = { vm.expansion.markAllNotificationsRead() },
                        onOpenRelatedEntity = { notif ->
                            if (!notif.isRead) vm.expansion.markNotificationRead(notif.id)
                            when {
                                notif.targetTab.equals("PAYMENTS", ignoreCase = true) || notif.relatedEntityType == "studentFees" ->
                                    onNavigateToPortalTab?.invoke(3)
                                notif.targetTab.equals("AGENDA", ignoreCase = true) || notif.targetTab.equals("TRAININGS", ignoreCase = true) ||
                                    notif.relatedEntityType == "classSessions" || notif.relatedEntityType == "academyEvents" ->
                                    onNavigateToPortalTab?.invoke(1)
                                notif.targetTab.equals("PROGRESS", ignoreCase = true) || notif.relatedEntityType == "sportEvaluations" ->
                                    onNavigateToPortalTab?.invoke(2)
                                notif.targetTab.equals("TOURNAMENTS", ignoreCase = true) || notif.relatedEntityType == "tournaments" ->
                                    onOpenModule(com.example.ui.components.ExpansionModuleKey.TOURNAMENTS)
                                notif.targetTab.equals("CALL_UPS", ignoreCase = true) || notif.relatedEntityType == "teamCallUps" ->
                                    onOpenModule(com.example.ui.components.ExpansionModuleKey.TEAM_MANAGEMENT)
                                notif.targetTab.equals("SPORTS_TV", ignoreCase = true) || notif.relatedEntityType == "sportsTvItems" ->
                                    onOpenModule(com.example.ui.components.ExpansionModuleKey.SPORTS_TV)
                                notif.targetTab.equals("ACHIEVEMENTS", ignoreCase = true) || notif.relatedEntityType == "studentAchievements" ->
                                    onOpenModule(com.example.ui.components.ExpansionModuleKey.ACHIEVEMENTS)
                                notif.targetTab.equals("RANKINGS", ignoreCase = true) || notif.relatedEntityType == "sportsTopsEntries" ->
                                    onOpenModule(com.example.ui.components.ExpansionModuleKey.SEASON_ANALYTICS)
                                notif.targetTab.equals("ANNOUNCEMENTS", ignoreCase = true) || notif.relatedEntityType == "announcements" ->
                                    subTab = 3
                            }
                        }
                    )
                }
            }
            1 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Button(
                        onClick = { showNewRequest = true },
                        modifier = Modifier.fillMaxWidth().testTag("new_student_request_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Nueva Solicitud o Justificación")
                    }
                }
                if (requests.isEmpty()) {
                    item { EmptyStateCard("Sin solicitudes enviadas", "Puedes justificar inasistencias o pedir actualización de datos.") }
                } else {
                    items(requests.sortedByDescending { it.createdAt?.seconds ?: 0L }, key = { it.id }) { req ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(req.parsedType.spanishLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    val (bg, fg) = when (req.parsedStatus) {
                                        StudentRequestStatus.APPROVED -> StatusInProgressBg to StatusInProgressFg
                                        StudentRequestStatus.REJECTED -> StatusCancelledBg to StatusCancelledFg
                                        StudentRequestStatus.PENDING, StudentRequestStatus.IN_REVIEW -> StatusModifiedBg to StatusModifiedFg
                                    }
                                    StatusBadge(req.parsedStatus.spanishLabel, bg, fg)
                                }
                                Text(req.subject, style = MaterialTheme.typography.titleMedium)
                                Text(req.details, style = MaterialTheme.typography.bodyMedium)
                                if (req.resolutionNotes.isNotBlank()) {
                                    Text("Respuesta Admin: ${req.resolutionNotes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
            2 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (documents.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Sin documentos publicados",
                            subtitle = "Reglamentos, comunicados y material deportivo aparecerán aquí.",
                            icon = Icons.Default.Description
                        )
                    }
                } else {
                    items(documents, key = { it.id }) { doc ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(doc.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    StatusBadge(doc.parsedCategory.spanishLabel, StatusScheduledBg, StatusScheduledFg)
                                }
                                Text(doc.summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(doc.contentBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (doc.externalUrl.startsWith("https://")) {
                                    OutlinedButton(onClick = {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(doc.externalUrl)))
                                    }) { Text("Abrir enlace externo (${doc.versionLabel})") }
                                }
                            }
                        }
                    }
                }
            }
            else -> profileContent()
        }
    }

    if (showNewRequest) {
        var reqType by remember { mutableStateOf(StudentRequestType.ABSENCE_JUSTIFICATION) }
        var subject by remember { mutableStateOf("") }
        var details by remember { mutableStateOf("") }
        var relatedDate by remember { mutableStateOf(FinanceCalculators.todayLimaIso()) }
        AlertDialog(
            onDismissRequest = { showNewRequest = false },
            title = { Text("Enviar Solicitud") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StudentRequestType.entries.forEach { t ->
                            FilterChip(selected = reqType == t, onClick = { reqType = t }, label = { Text(t.spanishLabel) })
                        }
                    }
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Asunto") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = relatedDate, onValueChange = { relatedDate = it }, label = { Text("Fecha relacionada (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Detalle / Motivo") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.expansion.submitStudentRequest(reqType, subject, details, relatedDate)
                        showNewRequest = false
                    },
                    modifier = Modifier.testTag("confirm_student_request_button")
                ) { Text("Enviar") }
            },
            dismissButton = { TextButton(onClick = { showNewRequest = false }) { Text("Cancelar") } }
        )
    }
}
