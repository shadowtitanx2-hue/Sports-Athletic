package com.example.ui.admin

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AcademyEvent
import com.example.model.AcademySettings
import com.example.model.Announcement
import com.example.model.AnnouncementPriority
import com.example.model.AnnouncementVersion
import com.example.model.DeliveryStatus
import com.example.model.EnrollmentStatus
import com.example.model.EventStatus
import com.example.model.TargetAudience
import com.example.model.UiState
import com.example.model.WebsiteContent
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel
import com.example.viewmodel.AiDraftUiState

@Composable
fun AdminCommsAndCmsScreen(
    vm: AcademySessionViewModel,
    initialTab: Int = 0
) {
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
    // 0 = Comunicados & Lecturas, 1 = Eventos, 2 = Inscripciones, 3 = Web/Config/Auditoría, 4 = Asistente IA
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Avisos") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Eventos") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Inscrip.") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Sitio/Cfg") })
            Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("IA") })
        }
        when (tab) {
            0 -> AdminAnnouncementsAndTrackingTab(vm)
            1 -> AdminEventsTab(vm)
            2 -> AdminEnrollmentsTab(vm)
            3 -> AdminCmsSettingsAuditTab(vm)
            4 -> AdminGeminiDraftTab(vm)
        }
    }
}

@Composable
private fun AdminAnnouncementsAndTrackingTab(vm: AcademySessionViewModel) {
    val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val deliveries = (vm.deliveriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()
    val allUsers = (vm.allUsersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val dispatchLogs = (vm.expansion.notificationDispatchLogsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var showDiagnostics by remember { mutableStateOf(false) }

    var showCreate by remember { mutableStateOf(false) }
    var editingVersionTarget by remember { mutableStateOf<Announcement?>(null) }
    var trackingTarget by remember { mutableStateOf<Announcement?>(null) }
    var historyVersions by remember { mutableStateOf<Pair<Announcement, List<AnnouncementVersion>>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Button(
                onClick = { showCreate = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("admin_new_announcement_button"),
                colors = ButtonDefaults.buttonColors(containerColor = BasketballOrange, contentColor = Color.White)
            ) {
                Icon(Icons.Default.Campaign, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Publicar Comunicado Oficial", fontWeight = FontWeight.Bold)
            }
        }
        item {
            OutlinedButton(
                onClick = { showDiagnostics = !showDiagnostics },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("toggle_push_diagnostics_button")
            ) {
                Text(if (showDiagnostics) "Ocultar diagnóstico push (FCM)" else "Ver diagnóstico push nativo (FCM)")
            }
            if (showDiagnostics) {
                Spacer(Modifier.height(8.dp))
                com.example.ui.components.AdminPushDiagnosticsSection(
                    users = allUsers,
                    dispatchLogs = dispatchLogs
                )
            }
        }
        if (announcements.isEmpty()) {
            item { EmptyStateCard("Sin comunicados publicados", "Publica avisos normales, urgentes u obligatorios con seguimiento de lectura.") }
        } else {
            items(announcements, key = { it.id }) { ann ->
                val annDeliveries = deliveries.filter { it.announcementId == ann.id && it.version == ann.version }
                val confirmedCount = annDeliveries.count { it.parsedStatus == DeliveryStatus.CONFIRMED }
                val totalCount = annDeliveries.size

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${ann.title} (v${ann.version})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusBadge(
                                if (ann.requiresAck) "OBLIGATORIO" else ann.priority,
                                if (ann.requiresAck) StatusModifiedBg else StatusScheduledBg,
                                if (ann.requiresAck) StatusModifiedFg else StatusScheduledFg
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusBadge(ann.targetAudience, StatusScheduledBg, StatusScheduledFg)
                            if (ann.sendPushNotification) {
                                StatusBadge("Push FCM", StatusInProgressBg, StatusInProgressFg)
                            }
                            if (ann.publishStatus == "SCHEDULED") {
                                StatusBadge("Programado: ${ann.scheduledAtIso}", StatusModifiedBg, StatusModifiedFg)
                            }
                        }
                        Text(ann.body, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                        if (ann.expiresAtIso.isNotBlank()) {
                            Text("Expira: ${ann.expiresAtIso}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (totalCount > 0) {
                            val pct = confirmedCount.toFloat() / totalCount.toFloat()
                            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth(), color = GoldAccent)
                            Text("Lecturas confirmadas: $confirmedCount / $totalCount (${(pct * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { trackingTarget = ann }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text("Lecturas")
                            }
                            OutlinedButton(onClick = { editingVersionTarget = ann }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nueva v.")
                            }
                            OutlinedButton(
                                onClick = {
                                    vm.loadAnnouncementVersions(ann.id) { vers ->
                                        historyVersions = ann to vers
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.History, contentDescription = "Historial", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("") }
        var instructions by remember { mutableStateOf("") }
        var priority by remember { mutableStateOf(AnnouncementPriority.IMPORTANT) }
        var requiresAck by remember { mutableStateOf(true) }
        var sendPushNotification by remember { mutableStateOf(settings.announcementPushDefaultEnabled) }
        var isScheduled by remember { mutableStateOf(false) }
        var scheduledAtIso by remember { mutableStateOf("${LimaTime.tomorrowDateStr()}T08:00") }
        var expiresAtIso by remember { mutableStateOf("") }
        var audience by remember { mutableStateOf(TargetAudience.ALL) }
        var groupId by remember { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
        var categoryId by remember { mutableStateOf(categories.firstOrNull()?.id.orEmpty()) }
        var disciplineId by remember { mutableStateOf(disciplines.firstOrNull()?.id.orEmpty()) }
        var affectedDate by remember { mutableStateOf(LimaTime.todayDateStr()) }
        var selectedTemplate by remember { mutableStateOf<com.example.util.AnnouncementTemplateType?>(null) }

        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Publicar Comunicado") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Plantillas rápidas (revisar antes de publicar):", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(com.example.util.AnnouncementTemplateType.entries) { tpl ->
                            FilterChip(
                                selected = selectedTemplate == tpl,
                                onClick = {
                                    selectedTemplate = tpl
                                    val grpName = groups.firstOrNull { it.id == groupId }?.name.orEmpty()
                                    val discName = disciplines.firstOrNull { it.id == disciplineId }?.name ?: "Baloncesto"
                                    val rendered = com.example.util.AnnouncementTemplates.render(
                                        template = tpl,
                                        input = com.example.util.AnnouncementTemplateInput(
                                            groupName = grpName,
                                            disciplineName = discName,
                                            exactDateIso = affectedDate,
                                            reason = reason,
                                            targetAudience = audience
                                        )
                                    )
                                    title = rendered.title
                                    body = rendered.body
                                    instructions = rendered.instructions
                                    priority = rendered.priority
                                    requiresAck = rendered.requiresAck
                                },
                                label = { Text(tpl.labelEs) },
                                modifier = Modifier.testTag("ann_template_${tpl.name.lowercase()}")
                            )
                        }
                    }
                    OutlinedTextField(
                        value = affectedDate,
                        onValueChange = { affectedDate = it },
                        label = { Text("Fecha exacta afectada (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ann_affected_date_input")
                    )
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, modifier = Modifier.fillMaxWidth().testTag("ann_title_input"))
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Contenido oficial") }, minLines = 3, modifier = Modifier.fillMaxWidth().testTag("ann_body_input"))
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo (opcional)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = instructions, onValueChange = { instructions = it }, label = { Text("Instrucciones (opcional)") }, modifier = Modifier.fillMaxWidth())
                    Text("Prioridad:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(AnnouncementPriority.entries) { p ->
                            FilterChip(selected = priority == p, onClick = {
                                priority = p
                                if (p == AnnouncementPriority.MANDATORY) requiresAck = true
                            }, label = { Text(p.name) })
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Exigir confirmación 5s")
                        Switch(checked = requiresAck || priority == AnnouncementPriority.MANDATORY, onCheckedChange = { requiresAck = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enviar notificación push")
                            Text("Notifica vía FCM a destinatarios suscritos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = sendPushNotification,
                            onCheckedChange = { sendPushNotification = it },
                            modifier = Modifier.testTag("ann_send_push_switch")
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Programar fecha de envío")
                        Switch(
                            checked = isScheduled,
                            onCheckedChange = { isScheduled = it },
                            modifier = Modifier.testTag("ann_schedule_switch")
                        )
                    }
                    if (isScheduled) {
                        OutlinedTextField(
                            value = scheduledAtIso,
                            onValueChange = { scheduledAtIso = it },
                            label = { Text("Fecha/hora programada (YYYY-MM-DDTHH:mm)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("ann_scheduled_at_input")
                        )
                    }
                    OutlinedTextField(
                        value = expiresAtIso,
                        onValueChange = { expiresAtIso = it },
                        label = { Text("Fecha expiración opcional (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ann_expires_at_input")
                    )
                    Text("Audiencia:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(TargetAudience.entries) { a ->
                            FilterChip(
                                selected = audience == a,
                                onClick = { audience = a },
                                label = { Text(a.name) },
                                modifier = Modifier.testTag("ann_audience_${a.name}")
                            )
                        }
                    }
                    if (audience == TargetAudience.GROUP && groups.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(groups, key = { it.id }) { g ->
                                FilterChip(selected = groupId == g.id, onClick = { groupId = g.id }, label = { Text(g.name) })
                            }
                        }
                    }
                    if (audience == TargetAudience.CATEGORY && categories.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(categories, key = { it.id }) { c ->
                                FilterChip(selected = categoryId == c.id, onClick = { categoryId = c.id }, label = { Text(c.name) })
                            }
                        }
                    }
                    if (audience == TargetAudience.DISCIPLINE && disciplines.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(disciplines, key = { it.id }) { d ->
                                FilterChip(selected = disciplineId == d.id, onClick = { disciplineId = d.id }, label = { Text(d.name) })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val grpName = when (audience) {
                            TargetAudience.GROUP -> groups.firstOrNull { it.id == groupId }?.name.orEmpty()
                            TargetAudience.CATEGORY -> categories.firstOrNull { it.id == categoryId }?.name.orEmpty()
                            TargetAudience.DISCIPLINE -> disciplines.firstOrNull { it.id == disciplineId }?.name.orEmpty()
                            else -> audience.name
                        }
                        vm.publishAnnouncement(
                            title = title,
                            body = body,
                            reason = reason,
                            instructions = instructions,
                            additionalInfo = "",
                            priority = priority,
                            requiresAck = requiresAck,
                            audience = audience,
                            targetGroupId = if (audience == TargetAudience.GROUP) groupId else "",
                            affectedDate = affectedDate.trim().ifBlank { LimaTime.todayDateStr() },
                            affectedGroupsLabel = grpName,
                            targetDisciplineId = if (audience == TargetAudience.DISCIPLINE) disciplineId else "",
                            targetCategoryId = if (audience == TargetAudience.CATEGORY) categoryId else "",
                            sendPushNotification = sendPushNotification,
                            publishStatus = if (isScheduled) "SCHEDULED" else "PUBLISHED",
                            scheduledAtIso = if (isScheduled) scheduledAtIso else "",
                            expiresAtIso = expiresAtIso
                        )
                        showCreate = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("ann_publish_confirm_button")
                ) { Text(if (isScheduled) "Programar" else "Publicar") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") } }
        )
    }

    editingVersionTarget?.let { existing ->
        var newTitle by remember { mutableStateOf(existing.title) }
        var newBody by remember { mutableStateOf(existing.body) }
        var editReason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editingVersionTarget = null },
            title = { Text("Publicar Nueva Versión (v${existing.version + 1})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, label = { Text("Título") })
                    OutlinedTextField(value = newBody, onValueChange = { newBody = it }, label = { Text("Mensaje actualizado") }, minLines = 3)
                    OutlinedTextField(value = editReason, onValueChange = { editReason = it }, label = { Text("Motivo obligatorio de modificación") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.publishNewAnnouncementVersion(existing, newTitle, newBody, editReason)
                        editingVersionTarget = null
                    },
                    enabled = editReason.trim().length >= 2
                ) { Text("Publicar v${existing.version + 1}") }
            },
            dismissButton = { TextButton(onClick = { editingVersionTarget = null }) { Text("Cancelar") } }
        )
    }

    trackingTarget?.let { ann ->
        val annDeliveries = deliveries.filter { it.announcementId == ann.id && it.version == ann.version }
        var filterStatus by remember { mutableStateOf<DeliveryStatus?>(null) }
        val shown = annDeliveries.filter { filterStatus == null || it.parsedStatus == filterStatus }
        AlertDialog(
            onDismissRequest = { trackingTarget = null },
            title = { Text("Seguimiento · ${ann.title} (v${ann.version})") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        item { FilterChip(selected = filterStatus == null, onClick = { filterStatus = null }, label = { Text("Todos (${annDeliveries.size})") }) }
                        items(listOf(DeliveryStatus.CONFIRMED, DeliveryStatus.OPENED, DeliveryStatus.DELIVERED)) { st ->
                            FilterChip(selected = filterStatus == st, onClick = { filterStatus = st }, label = { Text(st.name) })
                        }
                    }
                    if (shown.isEmpty()) {
                        Text("Sin destinatarios en este filtro.")
                    } else {
                        shown.forEach { d ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("${d.userName} (${d.userRole})", fontWeight = FontWeight.Bold)
                                    Text("Estado: ${d.status} · Confirmado: ${LimaTime.formatTimestampPe(d.confirmedAt)}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { trackingTarget = null }) { Text("Cerrar") } }
        )
    }

    historyVersions?.let { (ann, vers) ->
        AlertDialog(
            onDismissRequest = { historyVersions = null },
            title = { Text("Historial · ${ann.title}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    vers.sortedByDescending { it.version }.forEach { v ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("v${v.version} · ${v.title}", fontWeight = FontWeight.Bold)
                                Text("Motivo: ${v.editReason}", style = MaterialTheme.typography.bodySmall)
                                Text(v.body, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyVersions = null }) { Text("Cerrar") } }
        )
    }
}

@Composable
private fun AdminEventsTab(vm: AcademySessionViewModel) {
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var editing by remember { mutableStateOf<AcademyEvent?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Eventos y Torneos (${events.size})", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { editing = AcademyEvent(eventDate = LimaTime.todayDateStr(), location = "Coliseo I.E. N° 10104 Juan Fanning García") }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Evento")
                }
            }
        }
        if (events.isEmpty()) {
            item { EmptyStateCard("Sin eventos registrados", "Crea campeonatos, cuadrangulares o actividades de integración.") }
        } else {
            items(events, key = { it.id }) { ev ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(ev.title, style = MaterialTheme.typography.titleMedium)
                            StatusBadge(ev.status, StatusScheduledBg, StatusScheduledFg)
                        }
                        Text("${ev.eventDate} · ${ev.location}", style = MaterialTheme.typography.bodyMedium)
                        if (ev.authorizedResults.isNotBlank()) Text("Resultados oficiales: ${ev.authorizedResults}", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { editing = ev }) { Text("Editar") }
                    }
                }
            }
        }
    }

    editing?.let { initial ->
        var title by remember { mutableStateOf(initial.title) }
        var desc by remember { mutableStateOf(initial.description) }
        var date by remember { mutableStateOf(initial.eventDate) }
        var loc by remember { mutableStateOf(initial.location) }
        var res by remember { mutableStateOf(initial.authorizedResults) }
        var pub by remember { mutableStateOf(initial.publicVisible) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (initial.id.isBlank()) "Nuevo Evento" else "Editar Evento") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") })
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Fecha (YYYY-MM-DD)") })
                    OutlinedTextField(value = loc, onValueChange = { loc = it }, label = { Text("Sede / Lugar") })
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descripción") })
                    OutlinedTextField(value = res, onValueChange = { res = it }, label = { Text("Resultados autorizados (opcional)") })
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Visible en portal")
                        Switch(checked = pub, onCheckedChange = { pub = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveEvent(title, desc, date, loc, res, EventStatus.PUBLISHED, pub, initial.id)
                    editing = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun AdminEnrollmentsTab(vm: AcademySessionViewModel) {
    val requests = (vm.enrollmentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<EnrollmentStatus?>(null) }
    var page by remember { mutableIntStateOf(0) }

    val filtered = remember(requests, query, statusFilter) {
        val q = query.trim().lowercase()
        requests.filter { req ->
            val matchesQuery = q.isBlank() ||
                "${req.nombres} ${req.apellidos}".lowercase().contains(q) ||
                req.contactEmail.lowercase().contains(q) ||
                req.categoryName.lowercase().contains(q) ||
                req.contactPhone.lowercase().contains(q)
            val matchesStatus = statusFilter == null || req.parsedStatus == statusFilter
            matchesQuery && matchesStatus
        }.sortedByDescending { it.createdAt?.seconds ?: 0L }
    }
    val paginated = remember(filtered, page) { MaintenancePolicy.paginate(filtered, page, pageSize = 8) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Solicitudes de Inscripción (${filtered.size})", style = MaterialTheme.typography.titleLarge) }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            page = 0
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        label = { Text("Buscar postulante, categoría o teléfono") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("enrollments_search_input")
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = statusFilter == null,
                                onClick = {
                                    statusFilter = null
                                    page = 0
                                },
                                label = { Text("Todos (${requests.size})") }
                            )
                        }
                        items(EnrollmentStatus.entries) { st ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = {
                                    statusFilter = if (statusFilter == st) null else st
                                    page = 0
                                },
                                label = { Text(st.name) }
                            )
                        }
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard("Sin solicitudes coincidentes", "Las solicitudes enviadas por postulantes aparecerán aquí para seguimiento.") }
        } else {
            items(paginated.items, key = { it.id }) { req ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${req.nombres} ${req.apellidos}", style = MaterialTheme.typography.titleMedium)
                            StatusBadge(req.status, StatusInProgressBg, StatusInProgressFg)
                        }
                        Text("${req.categoryName} · Tel: ${req.contactPhone} · ${req.contactEmail}", style = MaterialTheme.typography.bodySmall)
                        if (req.minorApplicant) Text("Menor de edad · Apoderado: ${req.guardianName}", style = MaterialTheme.typography.bodySmall)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(EnrollmentStatus.entries) { st ->
                                FilterChip(selected = req.parsedStatus == st, onClick = { vm.updateEnrollmentStatus(req.id, st) }, label = { Text(st.name) })
                            }
                        }
                    }
                }
            }
            item {
                AdminPaginationBar(
                    slice = paginated,
                    onPageChange = { page = it },
                    itemLabel = "solicitudes"
                )
            }
        }
    }
}

@Composable
private fun AdminCmsSettingsAuditTab(vm: AcademySessionViewModel) {
    val draft by vm.websiteCmsDraft.collectAsStateWithLifecycle()
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()
    val logs = (vm.auditLogsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val dispatchLogs = (vm.expansion.notificationDispatchLogsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    var auditQuery by remember { mutableStateOf("") }
    var auditPage by remember { mutableIntStateOf(0) }
    var feeRemindersEnabled by remember(settings.feeRemindersEnabled) { mutableStateOf(settings.feeRemindersEnabled) }
    var reminderDaysBeforeDue by remember(settings.reminderDaysBeforeDue) { mutableStateOf(settings.reminderDaysBeforeDue.coerceIn(1L, 15L)) }
    var overdueRemindersEnabled by remember(settings.overdueRemindersEnabled) { mutableStateOf(settings.overdueRemindersEnabled) }
    var announcementPushDefault by remember(settings.announcementPushDefaultEnabled) { mutableStateOf(settings.announcementPushDefaultEnabled) }

    val phoneValidation = remember(draft.contactPhone) {
        MaintenancePolicy.validateWhatsAppInput(draft.contactPhone)
    }
    val hasInvalidPhone = !phoneValidation.isEmpty && !phoneValidation.isValid

    val filteredLogs = remember(logs, auditQuery) {
        val q = auditQuery.trim().lowercase()
        logs.sortedByDescending { it.createdAt?.seconds ?: 0L }.filter { log ->
            q.isBlank() ||
                log.action.lowercase().contains(q) ||
                log.entityType.lowercase().contains(q) ||
                log.actorEmail.lowercase().contains(q) ||
                log.newSummary.lowercase().contains(q)
        }
    }
    val paginatedLogs = remember(filteredLogs, auditPage) {
        MaintenancePolicy.paginate(filteredLogs, auditPage, pageSize = 10)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("CMS Sitio Público", style = MaterialTheme.typography.titleLarge)
                        if (draft.dirty) {
                            TextButton(
                                onClick = { vm.discardWebsiteCmsDraft() },
                                modifier = Modifier.testTag("discard_cms_draft_button")
                            ) {
                                Text("Descartar cambios")
                            }
                        }
                    }
                    if (draft.dirty) {
                        Text(
                            "Borrador con cambios sin guardar.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusInProgressFg,
                            modifier = Modifier.testTag("cms_unsaved_indicator")
                        )
                    }
                    OutlinedTextField(
                        value = draft.motto,
                        onValueChange = { v -> vm.updateWebsiteCmsDraft { it.applyUserEdit(motto = v) } },
                        label = { Text("Lema institucional") },
                        modifier = Modifier.fillMaxWidth().testTag("cms_motto_input")
                    )
                    OutlinedTextField(
                        value = draft.contactPhone,
                        onValueChange = { v -> vm.updateWebsiteCmsDraft { it.applyUserEdit(contactPhone = v) } },
                        label = { Text("WhatsApp / Teléfono") },
                        isError = hasInvalidPhone,
                        modifier = Modifier.fillMaxWidth().testTag("cms_phone_input")
                    )
                    if (hasInvalidPhone) {
                        Text(
                            phoneValidation.errorMessage ?: "Número de teléfono/WhatsApp inválido.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("cms_phone_error")
                        )
                    }
                    OutlinedTextField(
                        value = draft.scheduleSummary,
                        onValueChange = { v -> vm.updateWebsiteCmsDraft { it.applyUserEdit(scheduleSummary = v) } },
                        label = { Text("Resumen horarios") },
                        modifier = Modifier.fillMaxWidth().testTag("cms_schedule_input")
                    )
                    OutlinedTextField(
                        value = draft.newsSummary,
                        onValueChange = { v -> vm.updateWebsiteCmsDraft { it.applyUserEdit(newsSummary = v) } },
                        label = { Text("Novedades destacadas") },
                        modifier = Modifier.fillMaxWidth().testTag("cms_news_input")
                    )
                    Button(
                        onClick = { vm.saveWebsiteCmsDraft() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_cms_button")
                    ) { Text("Guardar Contenido Web") }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Configuración General", style = MaterialTheme.typography.titleLarge)
                    Text("Zona horaria oficial: ${settings.timezone} (Fija)", style = MaterialTheme.typography.bodyMedium)
                    Text("Estado de mantenimiento: ${if (settings.maintenanceEnabled) "ACTIVO" else "En línea"}", style = MaterialTheme.typography.bodyMedium)
                    Text("Notificaciones internas: Activas en tiempo real (Firestore)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Push externo (FCM): ${if (settings.pushConfigured) "Configurado" else "Pendiente de despliegue Cloud Functions / Blaze"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Correo saliente (SMTP/Cloud Functions): ${if (settings.emailConfigured) "Configurado" else "Pendiente de proveedor externo"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth().testTag("admin_notification_config_card")) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Configuración de Recordatorios y Push", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Controla los avisos automáticos de mensualidades y el envío push predeterminado de comunicados.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Recordatorio antes del vencimiento")
                        Switch(
                            checked = feeRemindersEnabled,
                            onCheckedChange = { feeRemindersEnabled = it },
                            modifier = Modifier.testTag("fee_reminders_switch")
                        )
                    }
                    Text("Días previos al vencimiento: $reminderDaysBeforeDue día(s)", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(1L, 3L, 5L, 7L)) { d ->
                            FilterChip(
                                selected = reminderDaysBeforeDue == d,
                                onClick = { reminderDaysBeforeDue = d },
                                label = { Text("$d d") }
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Recordatorios de cuotas vencidas")
                        Switch(
                            checked = overdueRemindersEnabled,
                            onCheckedChange = { overdueRemindersEnabled = it },
                            modifier = Modifier.testTag("overdue_reminders_switch")
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Push activo por defecto en comunicados")
                        Switch(
                            checked = announcementPushDefault,
                            onCheckedChange = { announcementPushDefault = it },
                            modifier = Modifier.testTag("announcement_push_default_switch")
                        )
                    }
                    Button(
                        onClick = {
                            vm.expansion.saveNotificationReminderSettings(
                                feeRemindersEnabled = feeRemindersEnabled,
                                reminderDaysBeforeDue = reminderDaysBeforeDue,
                                overdueRemindersEnabled = overdueRemindersEnabled,
                                announcementPushDefaultEnabled = announcementPushDefault
                            )
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_reminder_config_button")
                    ) { Text("Guardar Configuración de Notificaciones") }
                }
            }
        }
        item {
            Text(
                "Historial de Envíos Push (${dispatchLogs.size})",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.testTag("dispatch_logs_section")
            )
        }
        if (dispatchLogs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Sin envíos push registrados",
                    subtitle = "Los recordatorios automáticos y comunicados push deduplicados aparecerán aquí (solo lectura)."
                )
            }
        } else {
            items(dispatchLogs.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(15), key = { it.id }) { dl ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(dl.type.ifBlank { dl.category }.ifBlank { "PUSH" }, fontWeight = FontWeight.Bold)
                            StatusBadge(dl.status, StatusScheduledBg, StatusScheduledFg)
                        }
                        if (dl.title.isNotBlank()) {
                            Text(dl.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        }
                        Text("Clave dedup: ${dl.dedupeKey}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Canal: ${dl.channel} · Destino: ${dl.recipientUid.ifBlank { dl.targetEntityId }} · ${LimaTime.formatTimestampPe(dl.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item { Text("Auditoría Inmutable (${filteredLogs.size})", style = MaterialTheme.typography.titleLarge) }
        item {
            OutlinedTextField(
                value = auditQuery,
                onValueChange = {
                    auditQuery = it
                    auditPage = 0
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                label = { Text("Filtrar auditoría por acción, entidad o actor") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("audit_search_input")
            )
        }
        if (filteredLogs.isEmpty()) {
            item { EmptyStateCard("Sin registros de auditoría", "No se encontraron eventos con el filtro actual.") }
        } else {
            items(paginatedLogs.items, key = { it.id }) { log ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("${log.action} · ${log.entityType}", fontWeight = FontWeight.Bold)
                        Text(log.newSummary, style = MaterialTheme.typography.bodySmall)
                        Text("${log.actorEmail} · ${LimaTime.formatTimestampPe(log.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                AdminPaginationBar(
                    slice = paginatedLogs,
                    onPageChange = { auditPage = it },
                    itemLabel = "eventos"
                )
            }
        }
    }
}

@Composable
private fun AdminGeminiDraftTab(vm: AcademySessionViewModel) {
    val aiState by vm.aiState.collectAsStateWithLifecycle()
    var prompt by remember { mutableStateOf("") }
    val presets = listOf(
        "Redacta un comunicado formal de suspensión de entrenamiento de hoy en Coliseo Juan Fanning por mantenimiento.",
        "Redacta un aviso de bienvenida e inicio de semana de entrenamientos lunes, miércoles y viernes para apoderados.",
        "Redacta una nota breve celebrando la participación Sub 14 de Sports Athletic Lambayeque en torneo regional."
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = NavyPrimary)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = GoldAccent)
                        Spacer(Modifier.width(8.dp))
                        Text("Asistente IA de Redacción (Solo Borradores)", style = MaterialTheme.typography.titleLarge, color = GoldAccent)
                    }
                    Text(
                        "Genera borradores de comunicados o resúmenes para revisión del Administrador. Nunca publica ni modifica horarios ni genera códigos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(presets) { p ->
                    FilterChip(selected = prompt == p, onClick = { prompt = p }, label = { Text(p.take(32) + "...") })
                }
            }
        }
        item {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Describe qué comunicado deseas redactar") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input")
            )
        }
        item {
            Button(
                onClick = { vm.generateAdminDraft(prompt) },
                enabled = prompt.isNotBlank() && aiState !is AiDraftUiState.Loading,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai_generate_button"),
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep)
            ) {
                Text("Generar Borrador", fontWeight = FontWeight.Bold)
            }
        }
        item {
            when (val st = aiState) {
                is AiDraftUiState.Idle -> Unit
                is AiDraftUiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Redactando borrador...")
                }
                is AiDraftUiState.Streaming -> Card(modifier = Modifier.fillMaxWidth()) {
                    Text(st.text, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                }
                is AiDraftUiState.Success -> Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Borrador generado:", fontWeight = FontWeight.Bold)
                        HorizontalDivider()
                        Text(st.text, style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = { vm.resetAiDraft() }) { Text("Limpiar borrador") }
                    }
                }
                is AiDraftUiState.Error -> Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(10.dp)) {
                    Text(st.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }
        }
    }
}
