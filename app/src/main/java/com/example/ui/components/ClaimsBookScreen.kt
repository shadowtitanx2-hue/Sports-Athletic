package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import com.example.model.Complaint
import com.example.model.ComplaintStatus
import com.example.model.ComplaintType
import com.example.model.UiState
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun ClaimsBookScreen(vm: AcademySessionViewModel, onBack: () -> Unit) {
    val userComplaintsState by vm.institutional.userComplaintsState.collectAsStateWithLifecycle()
    val complaints = (userComplaintsState as? UiState.Success)?.data ?: emptyList()

    var showForm by remember { mutableStateOf(false) }
    var lastSubmittedCode by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            SalDarkTopBar(
                title = "Libro de Reclamaciones",
                subtitle = "Conforme a normatividad institucional",
                onBack = onBack,
                backTag = "claims_book_back_btn"
            )
        }
        item {
            SalInfoBanner(
                icon = Icons.Default.Assignment,
                title = "Canal oficial de Reclamos y Quejas",
                body = "Conforme a las disposiciones institucionales de Sports Athletic Lambayeque, este libro digital permite registrar disconformidades sobre los servicios deportivos. Plazo estimado de atención: 5 a 10 días hábiles.",
                accent = GoldAccent
            )
        }
        item {
            Button(
                onClick = { showForm = true },
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_complaint_form_btn")
            ) {
                Text("Registrar Nuevo Reclamo o Queja", fontWeight = FontWeight.Bold)
            }
        }

        if (lastSubmittedCode != null) {
            item {
                SalDarkCard(accentColor = WelcomeElectricCyan) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = WelcomeElectricCyan)
                        Text("¡Reclamación registrada exitosamente!", color = WelcomeElectricCyan, fontWeight = FontWeight.Bold)
                    }
                    Text("Código de seguimiento único: $lastSubmittedCode", color = WelcomeTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Puedes consultar el estado de tu trámite en este mismo panel.", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Text(
                text = "Mis Reclamaciones Registradas (${complaints.size})",
                style = MaterialTheme.typography.titleMedium,
                color = GoldAccent,
                fontWeight = FontWeight.Bold
            )
        }

        if (complaints.isEmpty()) {
            item {
                SalEmptyStateCard(
                    icon = Icons.Default.Assignment,
                    title = "Sin reclamaciones registradas",
                    subtitle = "No has presentado ningún reclamo o queja desde esta cuenta."
                )
            }
        } else {
            items(complaints, key = { it.id }) { complaint ->
                ComplaintCard(complaint = complaint)
            }
        }
    }

    if (showForm) {
        ComplaintFormDialog(
            vm = vm,
            onDismiss = { showForm = false },
            onSubmitted = { code ->
                lastSubmittedCode = code
                showForm = false
            }
        )
    }
}

@Composable
private fun ComplaintCard(complaint: Complaint) {
    SalDarkCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Código: ${complaint.trackingCode}",
                style = MaterialTheme.typography.titleSmall,
                color = GoldAccent,
                fontWeight = FontWeight.Bold
            )
            SalStatusPill(complaint.parsedStatus.spanishLabel, WelcomeElectricCyan)
        }
        Text(
            text = "${complaint.parsedType.spanishLabel} · ${complaint.incidentDate}",
            style = MaterialTheme.typography.bodyMedium,
            color = WelcomeTextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Servicio: ${complaint.relatedService}",
            style = MaterialTheme.typography.bodySmall,
            color = WelcomeTextSecondary
        )
        Text(
            text = "Descripción: ${complaint.problemDescription}",
            style = MaterialTheme.typography.bodySmall,
            color = WelcomeTextSecondary
        )
        if (complaint.officialResponse.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            SalDarkCard(accentColor = WelcomeElectricCyan.copy(alpha = 0.4f)) {
                Text(
                    text = "Respuesta oficial de administración:",
                    style = MaterialTheme.typography.labelSmall,
                    color = WelcomeElectricCyan,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = complaint.officialResponse,
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextPrimary
                )
            }
        }
    }
}

@Composable
private fun ComplaintFormDialog(vm: AcademySessionViewModel, onDismiss: () -> Unit, onSubmitted: (String) -> Unit) {
    var authorName by remember { mutableStateOf("") }
    var contactMedium by remember { mutableStateOf("") }
    var complaintType by remember { mutableStateOf(ComplaintType.CLAIM) }
    var incidentDate by remember { mutableStateOf(com.example.util.LimaTime.todayDateStr()) }
    var relatedService by remember { mutableStateOf("Entrenamientos / Cuotas") }
    var problemDescription by remember { mutableStateOf("") }
    var requestedSolution by remember { mutableStateOf("") }
    val busy by vm.institutional.busy.collectAsStateWithLifecycle()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Libro de Reclamaciones", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComplaintType.entries.forEach { t ->
                        FilterChip(
                            selected = complaintType == t,
                            onClick = { complaintType = t },
                            label = { Text(if (t == ComplaintType.CLAIM) "Reclamo" else "Queja") },
                            colors = salDarkChipColors()
                        )
                    }
                }
                OutlinedTextField(
                    value = authorName,
                    onValueChange = { authorName = it.take(140) },
                    label = { Text("Nombre del consumidor / tutor") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = contactMedium,
                    onValueChange = { contactMedium = it.take(160) },
                    label = { Text("Correo o Teléfono de contacto") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = incidentDate,
                    onValueChange = { incidentDate = it.take(32) },
                    label = { Text("Fecha del incidente (YYYY-MM-DD)") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = relatedService,
                    onValueChange = { relatedService = it.take(120) },
                    label = { Text("Servicio relacionado") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = problemDescription,
                    onValueChange = { problemDescription = it.take(800) },
                    label = { Text("Detalle de lo sucedido (motivo)") },
                    minLines = 3,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = requestedSolution,
                    onValueChange = { requestedSolution = it.take(500) },
                    label = { Text("Solución que solicita") },
                    minLines = 2,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    vm.institutional.submitComplaint(
                        authorName = authorName,
                        contactMedium = contactMedium,
                        complaintType = complaintType,
                        incidentDate = incidentDate,
                        relatedService = relatedService,
                        problemDescription = problemDescription,
                        requestedSolution = requestedSolution
                    ) { code ->
                        onSubmitted(code)
                    }
                },
                enabled = !busy && authorName.isNotBlank() && contactMedium.isNotBlank() && problemDescription.length >= 10,
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black),
                modifier = Modifier.testTag("submit_complaint_btn")
            ) {
                Text("Presentar Reclamación", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}
