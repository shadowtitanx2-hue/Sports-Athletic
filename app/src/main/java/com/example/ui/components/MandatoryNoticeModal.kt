package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.Announcement
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.util.LimaTime
import kotlinx.coroutines.delay

/**
 * Blocking mandatory announcement confirmation modal:
 * - Cannot be dismissed via back press, outside tap, or close X.
 * - Records server openedAt timestamp via [onRegisterOpened].
 * - Enforces >= 5-second countdown AND scroll-to-bottom when content overflows.
 * - Submits server-validated confirmation via [onConfirm].
 */
@Composable
fun MandatoryNoticeBlockingModal(
    announcement: Announcement,
    onRegisterOpened: (Announcement, onReady: (String) -> Unit, onError: (String) -> Unit) -> Unit,
    onConfirm: (Announcement, deliveryId: String, onDone: (Boolean, String?) -> Unit) -> Unit
) {
    // Block system back press while mandatory notice is pending
    BackHandler(enabled = true) {}

    val scrollState = rememberScrollState()
    var secondsLeft by remember(announcement.id, announcement.version) { mutableIntStateOf(5) }
    var deliveryId by remember(announcement.id, announcement.version) { mutableStateOf<String?>(null) }
    var errorMsg by remember(announcement.id, announcement.version) { mutableStateOf<String?>(null) }
    var submitting by remember(announcement.id, announcement.version) { mutableStateOf(false) }

    val reachedBottom by remember {
        derivedStateOf {
            scrollState.maxValue == 0 || scrollState.value >= (scrollState.maxValue - 24)
        }
    }

    LaunchedEffect(announcement.id, announcement.version) {
        onRegisterOpened(
            announcement,
            { id -> deliveryId = id },
            { err -> errorMsg = err }
        )
        for (sec in 5 downTo 1) {
            secondsLeft = sec
            delay(1000L)
        }
        secondsLeft = 0
    }

    val canConfirm = secondsLeft == 0 && reachedBottom && deliveryId != null && !submitting

    Dialog(
        onDismissRequest = { /* Intentionally blocked */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NavyDeep.copy(alpha = 0.88f))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Official Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(NavyPrimary)
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OfficialCrestBadge(sizeDp = 46)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "COMUNICADO OBLIGATORIO · v${announcement.version}",
                                style = MaterialTheme.typography.labelLarge,
                                color = GoldAccent
                            )
                            Text(
                                text = "Sports Athletic Lambayeque",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }
                        Surface(color = BasketballOrange, shape = RoundedCornerShape(8.dp)) {
                            Icon(
                                Icons.Default.PriorityHigh,
                                contentDescription = "Aviso obligatorio",
                                tint = Color.White,
                                modifier = Modifier.padding(6.dp)
                            )
                        }
                    }

                    // Scrollable Content
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 380.dp)
                            .verticalScroll(scrollState)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = announcement.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = "Publicado: ${LimaTime.formatTimestampPe(announcement.createdAt)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (announcement.reason.isNotBlank()) {
                            InfoField("Motivo", announcement.reason)
                        }
                        if (announcement.affectedDate.isNotBlank()) {
                            InfoField("Fecha(s) afectada(s)", announcement.affectedDate)
                        }
                        if (announcement.affectedGroupsLabel.isNotBlank()) {
                            InfoField("Grupos afectados", announcement.affectedGroupsLabel)
                        }

                        HorizontalDivider()

                        Text(
                            text = announcement.body,
                            style = MaterialTheme.typography.bodyLarge
                        )

                        if (announcement.instructions.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("Instrucciones", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(4.dp))
                                    Text(announcement.instructions, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        if (announcement.additionalInfo.isNotBlank()) {
                            InfoField("Información adicional", announcement.additionalInfo)
                        }

                        Text(
                            text = "La confirmación declara que has leído este comunicado institucional.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider()

                    // Footer with 5s server-backed timer + scroll check + confirm button
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (secondsLeft > 0) {
                            LinearProgressIndicator(
                                progress = { (5 - secondsLeft) / 5f },
                                modifier = Modifier.fillMaxWidth(),
                                color = GoldAccent
                            )
                            Text(
                                text = "Lectura obligatoria en curso... disponible en $secondsLeft s",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        } else if (!reachedBottom) {
                            Text(
                                text = "Desplázate hasta el final del comunicado para habilitar la confirmación.",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF16A34A))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Lectura lista para confirmar.",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF16A34A)
                                )
                            }
                        }

                        if (!errorMsg.isNullOrBlank()) {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Button(
                            onClick = {
                                val dId = deliveryId ?: return@Button
                                submitting = true
                                errorMsg = null
                                onConfirm(announcement, dId) { ok, err ->
                                    submitting = false
                                    if (!ok) errorMsg = err
                                }
                            },
                            enabled = canConfirm,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("confirm_mandatory_notice_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NavyPrimary,
                                contentColor = Color.White
                            )
                        ) {
                            if (submitting) {
                                CircularProgressIndicator(modifier = Modifier.height(20.dp).width(20.dp), color = GoldAccent, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.MarkEmailRead, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (secondsLeft > 0) "ACEPTAR Y CONFIRMAR LECTURA (${secondsLeft}s)" else "ACEPTAR Y CONFIRMAR LECTURA",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoField(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
