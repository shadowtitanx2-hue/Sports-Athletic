package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.FinanceCalculators
import com.example.model.StudentFee
import com.example.security.IzipayWebCheckoutSecurity
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.viewmodel.IzipayCheckoutUiState

@Composable
fun IzipayCheckoutDialog(
    state: IzipayCheckoutUiState,
    onVerifyReturn: (fee: StudentFee, orderId: String, krAnswer: String, krHash: String) -> Unit,
    onOpenManualReceipt: (StudentFee) -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        IzipayCheckoutUiState.Idle -> return
        is IzipayCheckoutUiState.CreatingSession -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Conectando con Izipay") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("Solicitando formToken seguro al servidor para ${FinanceCalculators.monthNameEs(state.fee.month)} ${state.fee.year}...")
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
            )
        }
        is IzipayCheckoutUiState.VerifyingPayment -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Verificando firma HMAC-SHA-256") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("Validando respuesta cr-answer / kr-hash en el servidor...")
                    }
                },
                confirmButton = {}
            )
        }
        is IzipayCheckoutUiState.VerifiedResult -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Verified, contentDescription = null, tint = StatusInProgressFg)
                        Text("Estado de Operación Izipay")
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.result.message, style = MaterialTheme.typography.bodyLarge)
                        Text("Estado orden: ${state.result.orderStatus}", style = MaterialTheme.typography.bodyMedium)
                        Text("Transacción: ${state.result.transactionId}", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    Button(onClick = onDismiss, modifier = Modifier.testTag("izipay_verified_close_button")) {
                        Text("Entendido")
                    }
                }
            )
        }
        is IzipayCheckoutUiState.PendingConfigurationOrError -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = NavyPrimary)
                        Text(if (state.isPendingConfig) "Pasarela Izipay preparada" else "No se pudo iniciar Izipay")
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = if (state.isPendingConfig) StatusModifiedBg else GoldContainer,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (state.isPendingConfig) {
                                    "ESTADO: PREPARADA, PENDIENTE DE CONFIGURACIÓN"
                                } else {
                                    "VALIDACIÓN DE SEGURIDAD REQUERIDA"
                                },
                                color = if (state.isPendingConfig) StatusModifiedFg else NavyPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Text(state.message, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Cuota: ${FinanceCalculators.monthNameEs(state.fee.month)} ${state.fee.year} · S/ ${"%.2f".format(state.fee.finalAmountPen)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Por seguridad, la app nunca aprueba pagos sin validación HMAC-SHA-256 en el servidor. Puedes enviar tu comprobante para revisión administrativa.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val f = state.fee
                            onDismiss()
                            onOpenManualReceipt(f)
                        },
                        modifier = Modifier.testTag("izipay_fallback_receipt_button")
                    ) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Enviar comprobante")
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = onDismiss) { Text("Cerrar") }
                }
            )
        }
        is IzipayCheckoutUiState.ReadyForWebCheckout -> {
            IzipayKryptonWebCheckoutDialog(
                state = state,
                onVerifyReturn = onVerifyReturn,
                onDismiss = onDismiss
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun IzipayKryptonWebCheckoutDialog(
    state: IzipayCheckoutUiState.ReadyForWebCheckout,
    onVerifyReturn: (fee: StudentFee, orderId: String, krAnswer: String, krHash: String) -> Unit,
    onDismiss: () -> Unit
) {
    val s = state.session
    val isTrustedCheckoutUrl = IzipayWebCheckoutSecurity.isAllowedCheckoutUrl(s.checkoutUrl)
    if (!isTrustedCheckoutUrl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Checkout Izipay bloqueado por seguridad") },
            text = {
                Text("La URL de checkout recibida no pertenece a un dominio oficial HTTPS (*.micuentaweb.pe). Contacta a la administración.")
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        )
        return
    }
    val safeCheckoutUrl = IzipayWebCheckoutSecurity.escapeHtmlAttribute(s.checkoutUrl)
    val safePublicKey = IzipayWebCheckoutSecurity.escapeHtmlAttribute(s.publicKey)
    val safeFormToken = IzipayWebCheckoutSecurity.escapeHtmlAttribute(s.formToken)
    val html = """
        <!DOCTYPE html>
        <html lang="es">
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <meta http-equiv="Content-Security-Policy" content="default-src 'self' https://*.micuentaweb.pe; script-src 'self' 'unsafe-inline' https://*.micuentaweb.pe; style-src 'self' 'unsafe-inline' https://*.micuentaweb.pe; connect-src https://*.micuentaweb.pe; frame-src https://*.micuentaweb.pe; img-src https://*.micuentaweb.pe data:;">
          <script src="$safeCheckoutUrl" kr-public-key="$safePublicKey"></script>
          <link rel="stylesheet" href="https://static.micuentaweb.pe/static/js/krypton-client/V4.0/ext/classic-reset.css">
          <script src="https://static.micuentaweb.pe/static/js/krypton-client/V4.0/ext/classic.js"></script>
        </head>
        <body style="font-family:sans-serif;padding:12px;">
          <h3>Pago seguro Izipay · S/ ${"%.2f".format(s.amountPen)}</h3>
          <div class="kr-embedded" kr-form-token="$safeFormToken">
            <div class="kr-pan"></div>
            <div class="kr-expiry"></div>
            <div class="kr-security-code"></div>
            <button class="kr-payment-button"></button>
            <div class="kr-form-error"></div>
          </div>
          <script>
            KR.onSubmit(function(paymentData) {
              if (window.IzipayBridge && paymentData && paymentData.rawClientAnswer && paymentData.hash) {
                window.IzipayBridge.onPaymentResponse(paymentData.rawClientAnswer, paymentData.hash);
              }
              return false;
            });
          </script>
        </body>
        </html>
    """.trimIndent()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Checkout Oficial Izipay (${s.environment})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Orden: ${s.orderId} · S/ ${"%.2f".format(s.amountPen)}", style = MaterialTheme.typography.labelMedium)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.setSupportMultipleWindows(false)
                                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: android.webkit.WebResourceRequest?
                                    ): Boolean {
                                        val targetUrl = request?.url?.toString().orEmpty()
                                        return !IzipayWebCheckoutSecurity.isAllowedNavigationUrl(targetUrl)
                                    }
                                }
                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun onPaymentResponse(krAnswer: String, krHash: String) {
                                            if (!IzipayWebCheckoutSecurity.isValidBridgePayload(krAnswer, krHash)) {
                                                return
                                            }
                                            post {
                                                onVerifyReturn(state.fee, s.orderId, krAnswer, krHash)
                                            }
                                        }
                                    },
                                    "IzipayBridge"
                                )
                                loadDataWithBaseURL("https://api.micuentaweb.pe", html, "text/html", "UTF-8", null)
                            }
                        }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
