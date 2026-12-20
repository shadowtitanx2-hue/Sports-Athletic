package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.PrivacyRequest
import com.example.model.PrivacyRequestType
import com.example.model.UiState
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun PrivacySecurityCenterScreen(vm: AcademySessionViewModel, onBack: () -> Unit) {
    val requestsState by vm.institutional.userPrivacyRequestsState.collectAsStateWithLifecycle()
    val requests = (requestsState as? UiState.Success)?.data ?: emptyList()

    var activeDialogType by remember { mutableStateOf<PrivacyRequestType?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            SalDarkTopBar(
                title = "Privacidad y Seguridad",
                subtitle = "Gestión de tus datos y estado de cuenta",
                onBack = onBack,
                backTag = "privacy_center_back_btn"
            )
        }
        item {
            SalInfoBanner(
                icon = Icons.Default.Security,
                title = "Centro de Autogestión de Privacidad",
                body = "De conformidad con los estándares de protección de datos, puedes solicitar la eliminación de datos personales, suspensión temporal voluntaria o baja definitiva de tu cuenta de forma autónoma.",
                accent = GoldAccent
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { activeDialogType = PrivacyRequestType.DELETE_DATA },
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricCyan, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("req_delete_data_btn")
                ) {
                    Icon(Icons.Default.Security, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Borrar mis datos personales", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { activeDialogType = PrivacyRequestType.SUSPEND_ACCOUNT },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("req_suspend_account_btn")
                ) {
                    Icon(Icons.Default.PauseCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Suspender mi cuenta temporalmente", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { activeDialogType = PrivacyRequestType.DELETE_ACCOUNT },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SportRed),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("req_delete_account_btn")
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, tint = SportRed)
                    Spacer(Modifier.width(8.dp))
                    Text("Eliminar mi cuenta definitivamente", fontWeight = FontWeight.Bold, color = SportRed)
                }
            }
        }

        item {
            Text(
                text = "Mis Solicitudes de Privacidad (${requests.size})",
                style = MaterialTheme.typography.titleMedium,
                color = GoldAccent,
                fontWeight = FontWeight.Bold
            )
        }

        if (requests.isEmpty()) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.Security,
                    title = "Sin solicitudes registradas",
                    subtitle = "No has enviado ninguna petición de privacidad o control de cuenta."
                )
            }
        } else {
            items(requests, key = { it.id }) { req ->
                SalDarkCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Código: ${req.trackingCode}",
                            style = MaterialTheme.typography.titleSmall,
                            color = GoldAccent,
                            fontWeight = FontWeight.Bold
                        )
                        SalStatusPill(req.parsedStatus.spanishLabel, WelcomeElectricCyan)
                    }
                    Text(
                        text = req.parsedType.spanishLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = WelcomeTextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Detalle: ${req.details.ifBlank { "Sin detalles adicionales." }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = WelcomeTextSecondary
                    )
                    if (req.adminNotes.isNotBlank()) {
                        Text(
                            text = "Nota administrativa: ${req.adminNotes}",
                            style = MaterialTheme.typography.labelSmall,
                            color = WelcomeElectricCyan
                        )
                    }
                }
            }
        }
    }

    activeDialogType?.let { type ->
        PrivacyRequestDialog(
            type = type,
            vm = vm,
            onDismiss = { activeDialogType = null }
        )
    }
}

@Composable
private fun PrivacyRequestDialog(type: PrivacyRequestType, vm: AcademySessionViewModel, onDismiss: () -> Unit) {
    var details by remember { mutableStateOf("") }
    val busy by vm.institutional.busy.collectAsStateWithLifecycle()

    val (title, warning) = when (type) {
        PrivacyRequestType.DELETE_DATA -> "Borrar Datos Personales" to "Se eliminarán los datos que no estén sujetos a obligaciones legales o contables de retención institucional."
        PrivacyRequestType.DELETE_ACCOUNT -> "Eliminar Cuenta Definitivamente" to "Esta acción es irreversible y revoca todos tus accesos. Ciertos registros de pagos y auditoría podrían conservarse por ley."
        PrivacyRequestType.SUSPEND_ACCOUNT -> "Suspender Cuenta Temporalmente" to "Se pausará tu acceso activo hasta que solicites la reactivación a administración."
        else -> "Solicitud de Privacidad" to "Envía tu requerimiento de privacidad a administración."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = SportRed)
                    Text(warning, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(600) },
                    label = { Text("Motivo o aclaración (opcional)") },
                    minLines = 3,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    vm.institutional.submitPrivacyRequest(type, details) {
                        onDismiss()
                    }
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = if (type == PrivacyRequestType.DELETE_ACCOUNT) SportRed else GoldAccent, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_privacy_request_btn")
            ) {
                Text("Confirmar Solicitud", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}
