package com.example.ui.teacher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.example.model.AnnouncementPriority
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.SessionStatus
import com.example.model.TargetAudience
import com.example.model.UiState
import com.example.ui.components.ClassSessionCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LoadingSection
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.components.StatusBadge
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime
import com.example.viewmodel.AcademySessionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeacherPortalScreen(
    vm: AcademySessionViewModel,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0=Inicio, 1=Horarios, 2=Grupos, 3=Asistencia, 4=Avisos/Eventos
    var attendanceSession by remember { mutableStateOf<ClassSession?>(null) }
    val feedback by vm.feedbackBanner.collectAsStateWithLifecycle()

    BackHandler(enabled = tab != 0) { tab = 0 }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyPrimary, titleContentColor = Color.White),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OfficialCrestBadge(sizeDp = 34)
                        Column {
                            Text("Panel Profesor", style = MaterialTheme.typography.titleLarge, color = GoldAccent)
                            Text("Prof. ${vm.currentUser.fullName}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenPublicSite) {
                        Icon(Icons.Default.SportsBasketball, contentDescription = "Sitio público", tint = Color.White)
                    }
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("teacher_signout_button")) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Cerrar sesión", tint = GoldAccent)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(windowInsets = WindowInsets.navigationBars) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.Home, contentDescription = "Inicio") }, label = { Text("Inicio") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Horarios") }, label = { Text("Horarios") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Groups, contentDescription = "Grupos") }, label = { Text("Grupos") })
                NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = "Asistencia") }, label = { Text("Lista") })
                NavigationBarItem(selected = tab == 4, onClick = { tab = 4 }, icon = { Icon(Icons.Default.Campaign, contentDescription = "Avisos") }, label = { Text("Avisos") })
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (!feedback.isNullOrBlank()) {
                Surface(color = StatusInProgressBg, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(feedback.orEmpty(), color = StatusInProgressFg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { vm.dismissFeedback() }) { Text("OK") }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> TeacherHomeTab(vm) { sess -> attendanceSession = sess; tab = 3 }
                    1 -> TeacherScheduleTab(vm)
                    2 -> TeacherGroupsTab(vm)
                    3 -> TeacherAttendanceTab(vm, attendanceSession)
                    4 -> TeacherNoticesAndEventsTab(vm)
                }
            }
        }
    }
}

@Composable
private fun TeacherHomeTab(vm: AcademySessionViewModel, onTakeAttendance: (ClassSession) -> Unit) {
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val announcementsState by vm.announcementsState.collectAsStateWithLifecycle()
    val today = remember { LimaTime.todayDateStr() }
    val tomorrow = remember { LimaTime.tomorrowDateStr() }

    val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val announcements = (announcementsState as? UiState.Success)?.data ?: emptyList()
    val upcoming = sessions.filter { it.sessionDate == today || it.sessionDate == tomorrow }
        .sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = NavyPrimary)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Entrenamientos de Hoy y Mañana", style = MaterialTheme.typography.titleLarge, color = GoldAccent)
                    Text("Hora oficial: ${LimaTime.ZONE_ID}", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
        if (sessionsState is UiState.Loading) {
            item { LoadingSection() }
        } else if (upcoming.isEmpty()) {
            item { EmptyStateCard("Sin clases asignadas hoy ni mañana", "Revisa la pestaña Horarios para ver tus próximas fechas.") }
        } else {
            items(upcoming, key = { it.id }) { sess ->
                ClassSessionCard(
                    session = sess,
                    actions = {
                        if (sess.parsedStatus != SessionStatus.CANCELLED) {
                            Button(
                                onClick = { onTakeAttendance(sess) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Tomar Asistencia")
                            }
                        }
                    }
                )
            }
        }
        item { Text("Comunicados Recientes", style = MaterialTheme.typography.titleLarge) }
        if (announcements.isEmpty()) {
            item { Text("Sin comunicados vigentes.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(announcements.take(5), key = { it.id }) { ann ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${ann.title} (v${ann.version})", style = MaterialTheme.typography.titleMedium)
                        Text(ann.body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TeacherScheduleTab(vm: AcademySessionViewModel) {
    val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val requests = (vm.changeRequestsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var requestTarget by remember { mutableStateOf<ClassSession?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Mis Sesiones Asignadas", style = MaterialTheme.typography.titleLarge) }
        if (sessions.isEmpty()) {
            item { EmptyStateCard("Sin sesiones asignadas", "Cuando Administración asigne un grupo a tu cuenta aparecerán aquí.") }
        } else {
            items(sessions.sortedBy { it.sessionDate }, key = { it.id }) { sess ->
                ClassSessionCard(
                    session = sess,
                    actions = {
                        if (sess.parsedStatus != SessionStatus.CANCELLED) {
                            OutlinedButton(onClick = { requestTarget = sess }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Solicitar Cambio de Horario")
                            }
                        }
                    }
                )
            }
        }
        if (requests.isNotEmpty()) {
            item { Text("Mis Solicitudes de Cambio", style = MaterialTheme.typography.titleLarge) }
            items(requests, key = { it.id }) { r ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${r.proposedDate} · ${LimaTime.formatRange12h(r.proposedStartMinutes.toInt(), r.proposedEndMinutes.toInt())}", fontWeight = FontWeight.Bold)
                            StatusBadge(r.status, StatusScheduledBg, StatusScheduledFg)
                        }
                        Text(r.reason, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    requestTarget?.let { sess ->
        var date by remember { mutableStateOf(sess.sessionDate) }
        var startStr by remember { mutableStateOf("%02d:%02d".format(sess.startMinutes / 60, sess.startMinutes % 60)) }
        var endStr by remember { mutableStateOf("%02d:%02d".format(sess.endMinutes / 60, sess.endMinutes % 60)) }
        var reason by remember { mutableStateOf("") }
        fun parseHm(hm: String, fb: Int): Int {
            val p = hm.split(":")
            val h = p.getOrNull(0)?.toIntOrNull() ?: return fb
            val m = p.getOrNull(1)?.toIntOrNull() ?: 0
            return h.coerceIn(0, 23) * 60 + m.coerceIn(0, 59)
        }
        AlertDialog(
            onDismissRequest = { requestTarget = null },
            title = { Text("Solicitar Cambio · ${sess.groupName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Nueva fecha YYYY-MM-DD") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = startStr, onValueChange = { startStr = it }, label = { Text("Inicio HH:MM") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endStr, onValueChange = { endStr = it }, label = { Text("Fin HH:MM") }, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo de solicitud") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.requestScheduleChange(sess, date, parseHm(startStr, 1080), parseHm(endStr, 1140), reason)
                    requestTarget = null
                }, enabled = reason.trim().length >= 3) { Text("Enviar Solicitud") }
            },
            dismissButton = { TextButton(onClick = { requestTarget = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun TeacherGroupsTab(vm: AcademySessionViewModel) {
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Mis Grupos y Alumnos", style = MaterialTheme.typography.titleLarge) }
        if (groups.isEmpty()) {
            item { EmptyStateCard("Sin grupos asignados", "Tu perfil aún no tiene grupos asignados por administración.") }
        } else {
            items(groups, key = { it.id }) { grp ->
                val grpStudents = students.filter { it.groupId == grp.id }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(grp.name, style = MaterialTheme.typography.titleLarge)
                        Text("${grp.facilityName} · ${grpStudents.size} alumno(s) inscritos", style = MaterialTheme.typography.bodyMedium)
                        HorizontalDivider()
                        if (grpStudents.isEmpty()) {
                            Text("Sin fichas de alumnos registradas en este grupo.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            grpStudents.forEach { st ->
                                Text("• ${st.fullName}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeacherAttendanceTab(vm: AcademySessionViewModel, preselected: ClassSession?) {
    val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    var currentSession by remember(preselected, sessions) {
        mutableStateOf(preselected ?: sessions.firstOrNull { it.parsedStatus != SessionStatus.CANCELLED })
    }
    var obsTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Registro de Asistencia", style = MaterialTheme.typography.titleLarge) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sessions.filter { it.parsedStatus != SessionStatus.CANCELLED }, key = { it.id }) { s ->
                    FilterChip(
                        selected = currentSession?.id == s.id,
                        onClick = { currentSession = s },
                        label = { Text("${s.groupName} (${s.sessionDate})") }
                    )
                }
            }
        }
        val sess = currentSession
        if (sess == null) {
            item { EmptyStateCard("Sin sesiones activas", "Selecciona una sesión programada para tomar asistencia.") }
        } else {
            val roster = (sess.participantUids + students.filter { it.groupId == sess.groupId }.map { it.userId }).distinct()
            if (roster.isEmpty()) {
                item { EmptyStateCard("Grupo sin alumnos", "No hay alumnos asignados a esta sesión todavía.") }
            } else {
                items(roster, key = { "${sess.id}_$it" }) { uid ->
                    val name = students.firstOrNull { it.userId == uid }?.fullName ?: "Alumno $uid"
                    val existing = attendance.firstOrNull { it.sessionId == sess.id && it.studentUid == uid }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, style = MaterialTheme.typography.titleMedium)
                                StatusBadge(existing?.status ?: "PENDIENTE", StatusScheduledBg, StatusScheduledFg)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    AttendanceStatus.PRESENT to "Presente",
                                    AttendanceStatus.ABSENT to "Ausente",
                                    AttendanceStatus.LATE to "Tardanza",
                                    AttendanceStatus.EXCUSED to "Justif."
                                ).forEach { (st, lbl) ->
                                    FilterChip(
                                        selected = existing?.parsedStatus == st,
                                        onClick = { vm.recordAttendance(sess, uid, name, st, existing?.sportObservation.orEmpty()) },
                                        label = { Text(lbl) }
                                    )
                                }
                            }
                            if (existing != null) {
                                OutlinedButton(onClick = { obsTarget = uid to name }) {
                                    Text(if (existing.sportObservation.isBlank()) "Agregar observación deportiva" else "Obs.: ${existing.sportObservation}")
                                }
                            } else {
                                OutlinedButton(onClick = { obsTarget = uid to name }) {
                                    Text("Agregar observación deportiva")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    obsTarget?.let { (stuUid, stuName) ->
        val sess = currentSession ?: return@let
        val existing = attendance.firstOrNull { it.sessionId == sess.id && it.studentUid == stuUid }
        var obs by remember { mutableStateOf(existing?.sportObservation.orEmpty()) }
        AlertDialog(
            onDismissRequest = { obsTarget = null },
            title = { Text("Observación · $stuName") },
            text = { OutlinedTextField(value = obs, onValueChange = { obs = it }, label = { Text("Nota deportiva / desempeño") }) },
            confirmButton = {
                Button(onClick = {
                    vm.recordAttendance(sess, stuUid, stuName, existing?.parsedStatus ?: AttendanceStatus.PRESENT, obs)
                    obsTarget = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { obsTarget = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun TeacherNoticesAndEventsTab(vm: AcademySessionViewModel) {
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var showCreate by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (groups.isNotEmpty()) {
            item {
                Button(
                    onClick = { showCreate = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BasketballOrange, contentColor = Color.White)
                ) {
                    Text("Enviar Aviso a Mi Grupo", fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Text("Comunicados Institucionales", style = MaterialTheme.typography.titleLarge) }
        items(announcements, key = { it.id }) { ann ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ann.title, style = MaterialTheme.typography.titleMedium)
                    Text(ann.body, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item { Text("Eventos y Torneos", style = MaterialTheme.typography.titleLarge) }
        if (events.isEmpty()) {
            item { Text("Sin eventos publicados.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(events, key = { it.id }) { ev ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(ev.title, style = MaterialTheme.typography.titleMedium)
                        Text("${ev.eventDate} · ${ev.location}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    if (showCreate) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var groupId by remember { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Aviso para Mi Grupo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") })
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Mensaje") }, minLines = 3)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(groups, key = { it.id }) { g ->
                            FilterChip(selected = groupId == g.id, onClick = { groupId = g.id }, label = { Text(g.name) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val gName = groups.firstOrNull { it.id == groupId }?.name.orEmpty()
                    vm.publishAnnouncement(
                        title, body, "", "", "", AnnouncementPriority.INFO, false,
                        TargetAudience.GROUP, groupId, LimaTime.todayDateStr(), gName
                    )
                    showCreate = false
                }) { Text("Publicar") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancelar") } }
        )
    }
}
