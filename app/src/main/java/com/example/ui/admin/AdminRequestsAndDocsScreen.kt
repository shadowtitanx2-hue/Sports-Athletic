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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FinanceCalculators
import com.example.data.SportsAnalyticsCalculator
import com.example.model.AcademySettings
import com.example.model.ChangeRequestStatus
import com.example.model.DocumentCategory
import com.example.model.IncidentStatus
import com.example.model.InstitutionalDocument
import com.example.model.SportIncident
import com.example.model.StudentRequest
import com.example.model.StudentRequestStatus
import com.example.model.TargetAudience
import com.example.model.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SportsTopsSection
import com.example.ui.components.StatusBadge
import com.example.ui.components.UnifiedCalendarSection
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
import com.example.util.LimaTime
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminRequestsAndDocsScreen(vm: AcademySessionViewModel) {
    var tab by remember { mutableIntStateOf(0) } // 0=Solicitudes, 1=Incidencias, 2=Documentos
    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Solicitudes") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Incidencias") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Documentos") })
        }
        when (tab) {
            0 -> AdminUnifiedRequestsTab(vm)
            1 -> AdminIncidentsTab(vm)
            else -> AdminDocumentsTab(vm)
        }
    }
}

@Composable
private fun AdminUnifiedRequestsTab(vm: AcademySessionViewModel) {
    val stuRequests = (vm.expansion.studentRequestsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val teacherChanges = (vm.changeRequestsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var reviewTarget by remember { mutableStateOf<Pair<StudentRequest, Boolean>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AdminSectionHeader(
                eyebrow = "Centro de Solicitudes",
                title = "Solicitudes de Alumnos y Docentes",
                subtitle = "Justificaciones, actualizaciones de datos y cambios de horario"
            )
        }
        item { Text("Solicitudes de Alumnos (${stuRequests.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        if (stuRequests.isEmpty()) {
            item { EmptyStateCard("Sin solicitudes de alumnos", "Las justificaciones y consultas enviadas desde el Portal Alumno aparecerán aquí.") }
        } else {
            items(stuRequests.sortedByDescending { it.createdAt?.seconds ?: 0L }, key = { it.id }) { req ->
                val (bg, fg) = when (req.parsedStatus) {
                    StudentRequestStatus.APPROVED -> StatusInProgressBg to StatusInProgressFg
                    StudentRequestStatus.REJECTED -> StatusCancelledBg to StatusCancelledFg
                    StudentRequestStatus.PENDING, StudentRequestStatus.IN_REVIEW -> StatusModifiedBg to StatusModifiedFg
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.studentName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${req.parsedType.spanishLabel} · ${req.relatedDate}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            StatusBadge(req.parsedStatus.spanishLabel, bg, fg)
                        }
                        Text(req.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(req.details, style = MaterialTheme.typography.bodyMedium)
                        if (req.resolutionNotes.isNotBlank()) {
                            Text("Respuesta: ${req.resolutionNotes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (req.parsedStatus == StudentRequestStatus.PENDING || req.parsedStatus == StudentRequestStatus.IN_REVIEW) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { reviewTarget = req to true },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Aprobar")
                                }
                                OutlinedButton(
                                    onClick = { reviewTarget = req to false },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rechazar")
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Text("Cambios de Horario Solicitados por Profesores (${teacherChanges.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        if (teacherChanges.isEmpty()) {
            item { Text("Sin solicitudes docentes registradas.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(teacherChanges, key = { it.id }) { req ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Prof. ${req.requestedByName}", style = MaterialTheme.typography.titleMedium)
                            StatusBadge(req.status, StatusScheduledBg, StatusScheduledFg)
                        }
                        Text("${req.proposedDate} · ${LimaTime.formatRange12h(req.proposedStartMinutes.toInt(), req.proposedEndMinutes.toInt())}")
                        Text("Motivo: ${req.reason}", style = MaterialTheme.typography.bodySmall)
                        if (req.status == ChangeRequestStatus.PENDING.name) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { vm.reviewScheduleChangeRequest(req, true) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Aprobar")
                                }
                                OutlinedButton(onClick = { vm.reviewScheduleChangeRequest(req, false) }, modifier = Modifier.weight(1f).height(48.dp)) {
                                    Text("Rechazar")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reviewTarget?.let { (req, approve) ->
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text(if (approve) "Aprobar Solicitud" else "Rechazar Solicitud") },
            text = { OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Nota de resolución para el alumno") }, minLines = 2) },
            confirmButton = {
                Button(onClick = {
                    vm.expansion.reviewStudentRequest(
                        request = req,
                        newStatus = if (approve) StudentRequestStatus.APPROVED else StudentRequestStatus.REJECTED,
                        resolutionNotes = notes
                    )
                    reviewTarget = null
                }) { Text("Confirmar") }
            },
            dismissButton = { TextButton(onClick = { reviewTarget = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun AdminIncidentsTab(vm: AcademySessionViewModel) {
    val incidents = (vm.expansion.incidentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var followTarget by remember { mutableStateOf<SportIncident?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Incidencias Reportadas (${incidents.size})", style = MaterialTheme.typography.titleLarge) }
        if (incidents.isEmpty()) {
            item { EmptyStateCard("Sin incidencias registradas", "Los reportes médicos o disciplinarios registrados por profesores aparecerán aquí.") }
        } else {
            items(incidents.sortedByDescending { it.incidentDate }, key = { it.id }) { inc ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(inc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusBadge(inc.parsedStatus.spanishLabel, StatusModifiedBg, StatusModifiedFg)
                        }
                        Text("${inc.incidentDate} · ${inc.groupName} · ${inc.parsedSeverity.spanishLabel}", style = MaterialTheme.typography.labelMedium, color = SportRed)
                        Text(inc.description, style = MaterialTheme.typography.bodyMedium)
                        if (inc.followUpNotes.isNotBlank()) {
                            Text("Seguimiento: ${inc.followUpNotes}", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(onClick = { followTarget = inc }, modifier = Modifier.height(48.dp)) {
                                Text("Gestionar estado")
                            }
                        }
                    }
                }
            }
        }
    }

    followTarget?.let { inc ->
        var st by remember { mutableStateOf(inc.parsedStatus) }
        var notes by remember { mutableStateOf(inc.followUpNotes) }
        AlertDialog(
            onDismissRequest = { followTarget = null },
            title = { Text(inc.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IncidentStatus.entries.forEach { s ->
                            FilterChip(selected = st == s, onClick = { st = s }, label = { Text(s.spanishLabel) })
                        }
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Seguimiento administrativo") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.expansion.saveIncident(inc.copy(status = st.name, followUpNotes = notes))
                    followTarget = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { followTarget = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun AdminDocumentsTab(vm: AcademySessionViewModel) {
    val docs = (vm.expansion.documentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var showCreate by remember { mutableStateOf(false) }
    var editDoc by remember { mutableStateOf<InstitutionalDocument?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Documentos (${docs.size})", style = MaterialTheme.typography.titleLarge)
                }
                Button(onClick = { showCreate = true }, modifier = Modifier.height(48.dp).testTag("admin_new_doc_button")) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Publicar")
                }
            }
        }
        if (docs.isEmpty()) {
            item { EmptyStateCard("Sin documentos publicados", "Publica reglamentos, comunicados oficiales o guías deportivas.") }
        } else {
            items(docs, key = { it.id }) { doc ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(doc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusBadge(if (doc.active) "ACTIVO" else "INACTIVO", StatusScheduledBg, StatusScheduledFg)
                        }
                        Text("${doc.parsedCategory.spanishLabel} · Público: ${doc.audience} · ${doc.versionLabel}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(doc.summary, style = MaterialTheme.typography.bodyMedium)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(onClick = { editDoc = doc }, modifier = Modifier.height(48.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Editar")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editDoc != null) {
        val existing = editDoc
        var title by remember { mutableStateOf(existing?.title.orEmpty()) }
        var summary by remember { mutableStateOf(existing?.summary.orEmpty()) }
        var body by remember { mutableStateOf(existing?.contentBody.orEmpty()) }
        var category by remember { mutableStateOf(existing?.parsedCategory ?: DocumentCategory.REGULATION) }
        var audience by remember {
            mutableStateOf(
                when (existing?.audience) {
                    "STUDENTS" -> TargetAudience.STUDENTS
                    "TEACHERS" -> TargetAudience.TEACHERS
                    else -> TargetAudience.ALL
                }
            )
        }
        var version by remember { mutableStateOf(existing?.versionLabel ?: "v1.0") }
        var externalUrl by remember { mutableStateOf(existing?.externalUrl.orEmpty()) }
        var active by remember { mutableStateOf(existing?.active ?: true) }

        AlertDialog(
            onDismissRequest = { showCreate = false; editDoc = null },
            title = { Text(if (existing == null) "Nuevo Documento Institucional" else "Editar Documento") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true)
                    OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text("Resumen") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Contenido") }, minLines = 3)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DocumentCategory.entries.forEach { c ->
                            FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c.spanishLabel) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(TargetAudience.ALL to "Todos", TargetAudience.STUDENTS to "Alumnos", TargetAudience.TEACHERS to "Profesores").forEach { (a, lbl) ->
                            FilterChip(selected = audience == a, onClick = { audience = a }, label = { Text(lbl) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = version, onValueChange = { version = it }, label = { Text("Versión") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = externalUrl, onValueChange = { externalUrl = it }, label = { Text("Enlace opcional") }, modifier = Modifier.weight(2f), singleLine = true)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = active, onCheckedChange = { active = it })
                        Text("Documento activo / visible")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.expansion.saveInstitutionalDocument(title, summary, body, category, audience, externalUrl, version, active, existing?.id.orEmpty())
                        showCreate = false
                        editDoc = null
                    },
                    enabled = title.trim().length >= 2 && summary.trim().length >= 2 && body.trim().length >= 2
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false; editDoc = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun AdminSportsTopsAndCalendarScreen(vm: AcademySessionViewModel) {
    var tab by remember { mutableIntStateOf(0) } // 0=SPORTS TOPS, 1=Calendario Unificado
    val tops = (vm.expansion.sportsTopsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val plans = (vm.expansion.trainingPlansState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val challenges = (vm.engagement.challengesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("SPORTS TOPS") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Calendario Unificado") })
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (tab == 0) {
                item {
                    SportsTopsSection(
                        entries = tops,
                        groups = groups,
                        disciplines = disciplines,
                        categories = categories,
                        role = vm.currentUser.parsedRole,
                        currentUid = vm.currentUser.userId,
                        topsEnabledForRole = true,
                        onRecomputeAsAdmin = { period ->
                            vm.expansion.recomputeSportsTops(
                                students = students,
                                groups = groups,
                                attendance = attendance,
                                periodLabel = period,
                                visibleToStudents = settings.sportsTopsVisibleToStudents,
                                visibleToTeachers = settings.sportsTopsVisibleToTeachers
                            )
                        },
                        onGrantRecognition = { stuUid, stuName, grpId, discId, title, desc, cat ->
                            vm.expansion.grantAchievement(
                                studentUid = stuUid,
                                studentName = stuName,
                                groupId = grpId,
                                disciplineId = discId,
                                title = title,
                                description = desc,
                                category = cat,
                                periodLabel = SportsAnalyticsCalculator.todayLimaIso().take(7)
                            )
                        }
                    )
                }
            } else {
                item {
                    val calendarItems = remember(sessions, events, plans, fees, tournaments, matches, callUps, evaluations, announcements, challenges) {
                        FinanceCalculators.buildUnifiedCalendar(
                            sessions = sessions,
                            events = events,
                            trainingPlans = plans,
                            fees = fees,
                            tournaments = tournaments,
                            matches = matches,
                            callUps = callUps,
                            evaluations = evaluations,
                            announcements = announcements,
                            challenges = challenges
                        )
                    }
                    UnifiedCalendarSection(
                        items = calendarItems,
                        title = "Calendario Global de la Academia",
                        groups = groups,
                        disciplines = disciplines
                    )
                }
            }
        }
    }
}
