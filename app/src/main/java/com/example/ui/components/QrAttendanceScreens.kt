package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AttendanceRecord
import com.example.model.ClassSession
import com.example.model.UiState
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.QrAttendanceEngine
import com.example.util.QrCodeMatrixEncoder
import com.example.viewmodel.QrAttendanceCoordinator
import kotlinx.coroutines.delay

@Composable
fun QrMatrixView(
    payload: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(payload) { runCatching { QrCodeMatrixEncoder.encode(payload) }.getOrNull() }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color.White
    ) {
        if (matrix == null) {
            Box(Modifier.padding(24.dp), contentAlignment = Alignment.Center) {
                Text("QR no disponible", color = Color.Black)
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .padding(16.dp)
            ) {
                val n = matrix.size
                val quiet = 2
                val total = n + quiet * 2
                val cell = minOf(size.width, size.height) / total.toFloat()
                val offsetX = (size.width - cell * total) / 2f
                val offsetY = (size.height - cell * total) / 2f
                drawRect(Color.White, Offset.Zero, size)
                for (r in 0 until n) {
                    for (c in 0 until n) {
                        if (matrix[r][c]) {
                            drawRect(
                                color = Color.Black,
                                topLeft = Offset(offsetX + (c + quiet) * cell, offsetY + (r + quiet) * cell),
                                size = Size(cell + 0.5f, cell + 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Phase 12: Teacher / Admin temporary QR attendance generator with live countdown & revocation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeacherQrAttendanceScreen(
    coordinator: QrAttendanceCoordinator,
    sessions: List<ClassSession>,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val tokensState by coordinator.tokensState.collectAsStateWithLifecycle()
    val activeToken by coordinator.activeToken.collectAsStateWithLifecycle()
    val busy by coordinator.busy.collectAsStateWithLifecycle()

    val sortedSessions = remember(sessions) {
        sessions.filter { it.status != "CANCELLED" }.sortedByDescending { it.sessionDate }
    }
    var selectedSession by remember(sortedSessions) { mutableStateOf(sortedSessions.firstOrNull()) }
    var ttlMinutes by remember { mutableLongStateOf(5L) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(activeToken?.tokenId) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Asistencia por QR Temporal",
                subtitle = "Generación con expiración corta y revocación",
                onBack = onBack,
                backTag = "teacher_qr_back_button"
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
                        icon = Icons.Default.Info,
                        title = "Validación de seguridad sin Blaze",
                        body = "La expiración corta, pertenencia al grupo y bloqueo de duplicados se validan en Firestore Rules con ID determinista att_{sesión}_{uid}. El hook HMAC de servidor (validateQrAttendanceHmac) está preparado en backend-functions/index.js para cuando se active el plan Blaze.",
                        accent = GoldAccent
                    )
                }

                item {
                    SalDarkCard {
                        Text("1. Selecciona la sesión", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        if (sortedSessions.isEmpty()) {
                            Text("No hay sesiones activas disponibles.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(sortedSessions.take(25), key = { it.id }) { s ->
                                    FilterChip(
                                        selected = selectedSession?.id == s.id,
                                        onClick = { selectedSession = s },
                                        label = { Text("${s.groupName} · ${s.sessionDate}") },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                        Text("2. Vigencia del QR", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2L, 5L, 10L).forEach { mins ->
                                FilterChip(
                                    selected = ttlMinutes == mins,
                                    onClick = { ttlMinutes = mins },
                                    label = { Text("$mins min") },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("qr_ttl_$mins")
                                )
                            }
                        }
                        Button(
                            onClick = { selectedSession?.let { coordinator.createToken(it, ttlMinutes) } },
                            enabled = !busy && selectedSession != null,
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                            modifier = Modifier.fillMaxWidth().testTag("qr_generate_button")
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Generar QR temporal")
                        }
                    }
                }

                activeToken?.let { tok ->
                    val remaining = QrAttendanceEngine.remainingSeconds(tok, nowMs)
                    val expired = remaining <= 0L || tok.revoked
                    val payload = if (tok.nonce.isNotBlank() && tok.signature.isNotBlank()) {
                        QrAttendanceEngine.encodeSignedPayload(tok.sessionId, tok.tokenId, tok.nonce, tok.signature)
                    } else {
                        QrAttendanceEngine.encodePayload(tok.sessionId, tok.tokenId)
                    }
                    item {
                        SalDarkCard(accentColor = if (expired) SportRed else WelcomeElectricCyan) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(tok.sessionLabel, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                SalStatusPill(
                                    text = when {
                                        tok.revoked -> "REVOCADO"
                                        expired -> "EXPIRADO"
                                        else -> "Vigente · ${QrAttendanceEngine.formatRemainingSeconds(remaining)}"
                                    },
                                    accent = if (expired) SportRed else Color(0xFF22C55E)
                                )
                                QrMatrixView(payload = payload, modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth())
                                Text(
                                    text = "Código corto: ${tok.tokenId}",
                                    color = WelcomeElectricCyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(tok.tokenId))
                                            onFeedback("Código ${tok.tokenId} copiado.")
                                        },
                                        modifier = Modifier.testTag("qr_copy_code_button")
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeElectricCyan)
                                        Spacer(Modifier.size(4.dp))
                                        Text("Copiar código", color = WelcomeElectricCyan)
                                    }
                                    if (!expired) {
                                        OutlinedButton(
                                            onClick = { coordinator.revokeToken(tok.tokenId) },
                                            enabled = !busy,
                                            modifier = Modifier.testTag("qr_revoke_button")
                                        ) {
                                            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp), tint = SportRed)
                                            Spacer(Modifier.size(4.dp))
                                            Text("Revocar", color = SportRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val recent = (tokensState as? UiState.Success)?.data.orEmpty()
                if (recent.isNotEmpty()) {
                    item {
                        Text("Tokens recientes", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                    }
                    items(recent.take(10), key = { it.tokenId.ifBlank { it.id } }) { tok ->
                        val rem = QrAttendanceEngine.remainingSeconds(tok, nowMs)
                        val active = !tok.revoked && rem > 0L
                        SalDarkCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(tok.sessionLabel, color = WelcomeTextPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text("Código: ${tok.tokenId}", color = WelcomeTextMuted, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                                }
                                if (active) {
                                    OutlinedButton(onClick = { coordinator.revokeToken(tok.tokenId) }) {
                                        Text("Revocar", color = SportRed)
                                    }
                                } else {
                                    SalStatusPill(if (tok.revoked) "Revocado" else "Expirado", WelcomeTextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Phase 12: Student QR / short-code check-in screen.
 * Transparently states that an embedded camera barcode scanner is an optional unbundled library
 * (no fake camera preview or dead button).
 */
@Composable
fun StudentQrCheckInScreen(
    coordinator: QrAttendanceCoordinator,
    recentAttendance: List<AttendanceRecord>,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val busy by coordinator.busy.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val qrHistory = remember(recentAttendance) {
        recentAttendance.filter { it.checkInSource == "QR" }.sortedByDescending { it.sessionDate }.take(15)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Registrar Asistencia QR",
                subtitle = "Código temporal proporcionado por tu profesor",
                onBack = onBack,
                backTag = "student_qr_back_button"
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
                modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SalInfoBanner(
                        icon = Icons.Default.Info,
                        title = "Ingreso por código o texto QR",
                        body = "Ingresa el código corto que proyecta tu profesor (ej. QR9X4K2M7P) o pega el texto completo SALQR|v1|... El lector integrado por cámara no está empaquetado en esta compilación para no añadir dependencias externas no autorizadas.",
                        accent = WelcomeElectricCyan
                    )
                }
                item {
                    SalDarkCard {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it; error = null },
                            label = { Text("Código corto o payload SALQR") },
                            placeholder = { Text("Ej. QRAB12CD34") },
                            singleLine = true,
                            colors = salDarkFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("student_qr_input")
                        )
                        if (error != null) {
                            Text(error!!, color = SportRed, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            enabled = !busy && input.isNotBlank(),
                            onClick = {
                                if (QrAttendanceEngine.decodePayload(input) == null) {
                                    error = "Formato inválido. Ingresa un código corto (mín. 6 caracteres) o payload SALQR|v1|..."
                                    return@Button
                                }
                                coordinator.submitStudentCheckIn(input) { input = "" }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                            modifier = Modifier.fillMaxWidth().testTag("student_qr_submit")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (busy) "Registrando..." else "Confirmar asistencia")
                        }
                    }
                }
                item {
                    Text("Tus asistencias QR recientes", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                }
                if (qrHistory.isEmpty()) {
                    item {
                        SalEmptyStateCard(Icons.Default.QrCode2, "Aún sin registros QR", "Tus check-ins verificados con código temporal aparecerán aquí.")
                    }
                } else {
                    items(qrHistory, key = { it.id.ifBlank { "${it.sessionId}_${it.qrTokenId}" } }) { rec ->
                        SalDarkCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(rec.sessionDate, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                SalStatusPill(rec.status, Color(0xFF22C55E))
                            }
                            Text("Token: ${rec.qrTokenId.ifBlank { "QR" }}", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
