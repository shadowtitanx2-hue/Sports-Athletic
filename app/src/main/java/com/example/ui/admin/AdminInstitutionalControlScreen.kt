package com.example.ui.admin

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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.Complaint
import com.example.model.ComplaintStatus
import com.example.model.PrivacyRequest
import com.example.model.PrivacyRequestStatus
import com.example.model.Review
import com.example.model.ReviewStatus
import com.example.model.UiState
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.components.SalEmptyStateCard
import com.example.ui.components.SalStatusPill
import com.example.ui.components.salDarkChipColors
import com.example.ui.components.salDarkFieldColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminInstitutionalControlScreen(vm: AcademySessionViewModel, onBack: () -> Unit) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Reseñas, 1=Reclamos, 2=Privacidad

    Column(modifier = Modifier.fillMaxSize()) {
        SalDarkTopBar(
            title = "Control Institucional y Moderación",
            subtitle = "Reseñas, Libro de Reclamaciones y Solicitudes de Privacidad",
            onBack = onBack,
            backTag = "admin_institutional_back_btn"
        )
        TabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Reseñas") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Reclamaciones") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Privacidad") })
        }
        when (selectedTab) {
            0 -> AdminReviewsTab(vm)
            1 -> AdminComplaintsTab(vm)
            else -> AdminPrivacyRequestsTab(vm)
        }
    }
}

@Composable
private fun AdminReviewsTab(vm: AcademySessionViewModel) {
    val reviewsState by vm.institutional.allReviewsState.collectAsStateWithLifecycle()
    val reviews = (reviewsState as? UiState.Success)?.data ?: emptyList()
    var moderatingReview by remember { mutableStateOf<Review?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Moderación de Reseñas (${reviews.size})", style = MaterialTheme.typography.titleMedium, color = GoldAccent, fontWeight = FontWeight.Bold)
        }
        if (reviews.isEmpty()) {
            item { SalEmptyStateCard(icon = Icons.Default.Star, title = "Sin reseñas registradas", subtitle = "Las opiniones enviadas por la comunidad aparecerán aquí para moderación.") }
        } else {
            items(reviews, key = { it.id }) { review ->
                SalDarkCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(review.authorName, style = MaterialTheme.typography.titleSmall, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        SalStatusPill(review.parsedStatus.spanishLabel, GoldAccent)
                    }
                    Text("${review.rating} ⭐ · ${review.title}", color = GoldAccent, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(review.comment, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.institutional.setReviewStatus(review.id, ReviewStatus.APPROVED, "") },
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricCyan, contentColor = Color.Black)
                        ) {
                            Text("Aprobar")
                        }
                        OutlinedButton(onClick = { moderatingReview = review }) {
                            Text("Rechazar / Ocultar", color = SportRed)
                        }
                    }
                }
            }
        }
    }

    moderatingReview?.let { rev ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { moderatingReview = null },
            title = { Text("Moderar Reseña") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Indica el motivo de rechazo u ocultamiento:")
                    OutlinedTextField(value = reason, onValueChange = { reason = it.take(300) }, label = { Text("Motivo") }, minLines = 2, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.institutional.setReviewStatus(rev.id, ReviewStatus.REJECTED, reason)
                    moderatingReview = null
                }) { Text("Confirmar Rechazo") }
            },
            dismissButton = { TextButton(onClick = { moderatingReview = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun AdminComplaintsTab(vm: AcademySessionViewModel) {
    val complaintsState by vm.institutional.allComplaintsState.collectAsStateWithLifecycle()
    val complaints = (complaintsState as? UiState.Success)?.data ?: emptyList()
    var attendingComplaint by remember { mutableStateOf<Complaint?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Libro de Reclamaciones - Gestión (${complaints.size})", style = MaterialTheme.typography.titleMedium, color = GoldAccent, fontWeight = FontWeight.Bold)
        }
        if (complaints.isEmpty()) {
            item { SalEmptyStateCard(icon = Icons.Default.Assignment, title = "Sin reclamaciones", subtitle = "No se han registrado reclamos ni quejas.") }
        } else {
            items(complaints, key = { it.id }) { comp ->
                SalDarkCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(comp.trackingCode, style = MaterialTheme.typography.titleSmall, color = GoldAccent, fontWeight = FontWeight.Bold)
                        SalStatusPill(comp.parsedStatus.spanishLabel, WelcomeElectricCyan)
                    }
                    Text("${comp.parsedType.spanishLabel} · ${comp.authorName}", color = WelcomeTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Servicio: ${comp.relatedService}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("Problema: ${comp.problemDescription}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { attendingComplaint = comp },
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                    ) {
                        Text("Atender Reclamación", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    attendingComplaint?.let { comp ->
        var status by remember { mutableStateOf(comp.parsedStatus) }
        var internalNotes by remember { mutableStateOf(comp.internalNotes) }
        var officialResponse by remember { mutableStateOf(comp.officialResponse) }

        AlertDialog(
            onDismissRequest = { attendingComplaint = null },
            title = { Text("Atender Reclamo: ${comp.trackingCode}") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Estado actual", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ComplaintStatus.entries.forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.spanishLabel) }, colors = salDarkChipColors())
                        }
                    }
                    OutlinedTextField(
                        value = internalNotes,
                        onValueChange = { internalNotes = it.take(600) },
                        label = { Text("Notas internas (privadas, nunca se muestran al usuario)") },
                        minLines = 2,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = officialResponse,
                        onValueChange = { officialResponse = it.take(800) },
                        label = { Text("Respuesta oficial al usuario") },
                        minLines = 3,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.institutional.updateComplaintAdmin(comp.id, status, internalNotes, officialResponse)
                        attendingComplaint = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                ) {
                    Text("Guardar y Responder", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { attendingComplaint = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun AdminPrivacyRequestsTab(vm: AcademySessionViewModel) {
    val requestsState by vm.institutional.allPrivacyRequestsState.collectAsStateWithLifecycle()
    val requests = (requestsState as? UiState.Success)?.data ?: emptyList()
    var attendingRequest by remember { mutableStateOf<PrivacyRequest?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Solicitudes de Privacidad y Cuenta (${requests.size})", style = MaterialTheme.typography.titleMedium, color = GoldAccent, fontWeight = FontWeight.Bold)
        }
        if (requests.isEmpty()) {
            item { SalEmptyStateCard(icon = Icons.Default.Security, title = "Sin solicitudes de privacidad", subtitle = "No hay peticiones pendientes de borrado, suspensión o eliminación de cuenta.") }
        } else {
            items(requests, key = { it.id }) { req ->
                SalDarkCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(req.trackingCode, style = MaterialTheme.typography.titleSmall, color = GoldAccent, fontWeight = FontWeight.Bold)
                        SalStatusPill(req.parsedStatus.spanishLabel, WelcomeElectricCyan)
                    }
                    Text("${req.parsedType.spanishLabel} · ${req.userName} (${req.userEmail})", color = WelcomeTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Detalles: ${req.details.ifBlank { "Sin detalles" }}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { attendingRequest = req },
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                    ) {
                        Text("Gestionar Solicitud", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    attendingRequest?.let { req ->
        var status by remember { mutableStateOf(req.parsedStatus) }
        var adminNotes by remember { mutableStateOf(req.adminNotes) }

        AlertDialog(
            onDismissRequest = { attendingRequest = null },
            title = { Text("Gestionar Petición: ${req.trackingCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Usuario: ${req.userName} - ${req.parsedType.spanishLabel}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PrivacyRequestStatus.entries.forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.spanishLabel) }, colors = salDarkChipColors())
                        }
                    }
                    OutlinedTextField(
                        value = adminNotes,
                        onValueChange = { adminNotes = it.take(600) },
                        label = { Text("Notas de resolución / auditoría") },
                        minLines = 3,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.institutional.updatePrivacyRequestStatus(req.id, status, adminNotes)
                        attendingRequest = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = Color.Black)
                ) {
                    Text("Actualizar Estado", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { attendingRequest = null }) { Text("Cancelar") } }
        )
    }
}
