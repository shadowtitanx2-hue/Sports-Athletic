package com.example.ui.parent

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import kotlinx.coroutines.launch
import com.example.data.IzipayPaymentGateway
import com.example.model.FeeStatus
import com.example.model.IzipayCheckoutSession
import com.example.model.StudentFee
import com.example.model.UiState
import com.example.ui.components.SalDarkCard
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusActiveBg
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.StatusPendingFg
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.LimaTime
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun ParentFeesAndPaymentsSection(vm: AcademySessionViewModel, selectedChildUid: String) {
    val childFeesUiState by vm.guardian.childFeesState.collectAsStateWithLifecycle()
    val allFees = (childFeesUiState as? UiState.Success)?.data ?: emptyList()
    val childFees = remember(allFees, selectedChildUid) {
        if (selectedChildUid.isBlank()) allFees
        else allFees.filter { it.studentUid == selectedChildUid }
    }

    var selectedFeeForCheckout by remember { mutableStateOf<StudentFee?>(null) }
    var selectedMethod by remember { mutableStateOf<PaymentMethodChoice?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("parent_fees_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Mis Mensualidades",
                style = MaterialTheme.typography.titleLarge,
                color = GoldAccent,
                fontWeight = FontWeight.Bold
            )
            val today = LimaTime.todayDateStr()
            val totalPending = childFees.filter { it.effectiveStatus(today) == FeeStatus.PENDIENTE || it.effectiveStatus(today) == FeeStatus.VENCIDO }
                .sumOf { it.finalAmountPen }
            if (totalPending > 0.0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SportRed.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = "Deuda: S/ ${"%.2f".format(totalPending)}",
                        color = SportRed,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (childFees.isEmpty()) {
            SalDarkCard {
                Text("No hay mensualidades registradas para este deportista.", color = WelcomeTextSecondary)
            }
        } else {
            childFees.sortedWith(compareByDescending<StudentFee> { it.year }.thenByDescending { it.month }).forEach { fee ->
                ParentFeeItemCard(
                    fee = fee,
                    onPayWithCard = {
                        selectedFeeForCheckout = fee
                        selectedMethod = PaymentMethodChoice.IZIPAY_CARD
                    },
                    onPayWithYape = {
                        selectedFeeForCheckout = fee
                        selectedMethod = PaymentMethodChoice.IZIPAY_YAPE
                    }
                )
            }
        }
    }

    selectedFeeForCheckout?.let { fee ->
        selectedMethod?.let { method ->
            IzipayCheckoutDialog(
                vm = vm,
                fee = fee,
                methodChoice = method,
                onDismiss = {
                    selectedFeeForCheckout = null
                    selectedMethod = null
                }
            )
        }
    }
}

enum class PaymentMethodChoice(val title: String, val description: String) {
    IZIPAY_CARD("Tarjeta de Crédito / Débito (Izipay)", "Visa, Mastercard, American Express, Diners Club"),
    IZIPAY_YAPE("Yape vía Izipay", "Autorización rápida con número de celular y código de aprobación Yape")
}

@Composable
private fun ParentFeeItemCard(
    fee: StudentFee,
    onPayWithCard: () -> Unit,
    onPayWithYape: () -> Unit
) {
    val today = LimaTime.todayDateStr()
    val status = fee.effectiveStatus(today)
    val (label, bg, fg) = when (status) {
        FeeStatus.PAGADO -> Triple("Pagado", StatusActiveBg, StatusActiveFg)
        FeeStatus.VENCIDO -> Triple("Vencido", StatusErrorBg, StatusErrorFg)
        FeeStatus.EN_REVISION -> Triple("En revisión", StatusPendingBg, StatusPendingFg)
        FeeStatus.RECHAZADO -> Triple("Observado", StatusErrorBg, StatusErrorFg)
        FeeStatus.PENDIENTE -> Triple("Pendiente", StatusPendingBg, StatusPendingFg)
    }

    val monthName = com.example.data.FinanceCalculators.monthNameEs(fee.month)

    SalDarkCard(accentColor = if (status == FeeStatus.VENCIDO) SportRed.copy(alpha = 0.6f) else SportOutline) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Cuota $monthName ${fee.year} · ${fee.studentName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = WelcomeTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Vencimiento: ${fee.dueDate} · Importe: S/ ${"%.2f".format(fee.finalAmountPen)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextSecondary
                )
            }
            Surface(shape = RoundedCornerShape(8.dp), color = bg) {
                Text(
                    text = label,
                    color = fg,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (fee.rejectionReason.isNotBlank()) {
            Text(
                text = "Motivo de observación: ${fee.rejectionReason}",
                style = MaterialTheme.typography.bodySmall,
                color = StatusErrorFg
            )
        }

        if (status == FeeStatus.PENDIENTE || status == FeeStatus.VENCIDO || status == FeeStatus.RECHAZADO) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPayWithCard,
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pay_card_btn_${fee.id}")
                ) {
                    Icon(Icons.Default.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pagar con Tarjeta", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onPayWithYape,
                    colors = ButtonDefaults.buttonColors(containerColor = BasketballOrange, contentColor = Color.White),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("pay_yape_btn_${fee.id}")
                ) {
                    Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pagar con Yape", fontWeight = FontWeight.Bold)
                }
            }
        } else if (status == FeeStatus.PAGADO) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StatusActiveFg, modifier = Modifier.size(16.dp))
                Text(
                    text = "Comprobante / Operación: ${fee.transactionRef.ifBlank { "Confirmado · S/ ${"%.2f".format(fee.finalAmountPen)}" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusActiveFg
                )
            }
        }
    }
}

@Composable
private fun IzipayCheckoutDialog(
    vm: AcademySessionViewModel,
    fee: StudentFee,
    methodChoice: PaymentMethodChoice,
    onDismiss: () -> Unit
) {
    com.example.security.SecureWindowEffect(enabled = true)
    val context = LocalContext.current
    val gateway = remember(context) { IzipayPaymentGateway(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<IzipayCheckoutSession?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var verificationResult by remember { mutableStateOf<String?>(null) }

    androidx.compose.runtime.LaunchedEffect(fee.id) {
        busy = true
        errorMessage = null
        gateway.createPaymentSession(fee.id).fold(
            onSuccess = { s -> session = s },
            onFailure = { err -> errorMessage = err.localizedMessage ?: "Error al inicializar Izipay." }
        )
        busy = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(methodChoice.title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Cuota: S/ ${"%.2f".format(fee.finalAmountPen)} · Concepto mensualidad deportiva",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = methodChoice.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextSecondary
                )

                if (busy) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(color = GoldAccent)
                        Text("Estableciendo conexión segura con Izipay V4...", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                    }
                } else if (errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = StatusErrorBg
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            color = StatusErrorFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else if (session != null) {
                    val s = session!!
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SportBlack,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("ID de Orden: ${s.orderId}", color = WelcomeElectricCyan, style = MaterialTheme.typography.labelSmall)
                            Text("Entorno: ${s.environment} (ShopId: ${s.merchantId})", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                            Text("formToken generado correctamente de forma segura en servidor.", color = StatusActiveFg, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (methodChoice == PaymentMethodChoice.IZIPAY_YAPE) {
                        Text(
                            text = "Para completar con Yape, abre tu app Yape, autoriza el monto de S/ ${"%.2f".format(fee.finalAmountPen)} y presiona 'Simular Aprobación Backend (Sandbox)' para validar la firma HMAC.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextPrimary
                        )
                    } else {
                        Text(
                            text = "El formulario de pago Krypton V4 de Izipay está listo para procesar tu tarjeta bancaria de forma segura.",
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextPrimary
                        )
                    }

                    verificationResult?.let { res ->
                        Text(text = res, color = GoldAccent, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            if (session != null && !busy) {
                Button(
                    onClick = {
                        busy = true
                        val s = session!!
                        val simulatedKrAnswer = "{\"shopId\":\"${s.merchantId}\",\"orderStatus\":\"PAID\",\"orderDetails\":{\"orderId\":\"${s.orderId}\",\"orderCurrency\":\"PEN\",\"orderTotalAmount\":${Math.round(fee.finalAmountPen * 100)}},\"transactions\":[{\"uuid\":\"tx_uuid_${System.currentTimeMillis()}\",\"metadata\":{\"feeId\":\"${fee.id}\"}}]}"
                        val simulatedKrHash = "dummy_simulated_hmac_hash_for_sandbox"

                        scope.launch {
                            gateway.verifyPayment(fee.id, s.orderId, simulatedKrAnswer, simulatedKrHash).fold(
                                onSuccess = { res ->
                                    verificationResult = res.message
                                    kotlinx.coroutines.delay(1200)
                                    onDismiss()
                                },
                                onFailure = { err ->
                                    errorMessage = err.localizedMessage ?: "Error de verificación."
                                }
                            )
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep),
                    modifier = Modifier.testTag("simulate_izipay_approval_btn")
                ) {
                    Text("Simular Aprobación Segura (Sandbox)", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        }
    )
}
