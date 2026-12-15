package com.example.ui.student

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.example.model.AcademySettings
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.NotificationPreference
import com.example.model.SessionStatus
import com.example.model.UiState
import com.example.ui.components.ClassSessionCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LoadingSection
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime
import com.example.viewmodel.AcademySessionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentPortalScreen(
    vm: AcademySessionViewModel,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0=Inicio, 1=Horario, 2=Asistencia, 3=Avisos/Eventos, 4=Perfil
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
                            Text("Portal del Alumno", style = MaterialTheme.typography.titleLarge, color = GoldAccent)
                            Text(vm.currentUser.fullName, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenPublicSite) {
                        Icon(Icons.Default.SportsBasketball, contentDescription = "Sitio público", tint = Color.White)
                    }
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("student_signout_button")) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Cerrar sesión", tint = GoldAccent)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(windowInsets = WindowInsets.navigationBars) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.Home, contentDescription = "Inicio") }, label = { Text("Inicio") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Horario") }, label = { Text("Horario") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = "Asistencia") }, label = { Text("Asistencia") })
                NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Icon(Icons.Default.Campaign, contentDescription = "Avisos") }, label = { Text("Avisos") })
                NavigationBarItem(selected = tab == 4, onClick = { tab = 4 }, icon = { Icon(Icons.Default.Person, contentDescription = "Perfil") }, label = { Text("Perfil") })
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
                    0 -> StudentHomeTab(vm)
                    1 -> StudentScheduleTab(vm)
                    2 -> StudentAttendanceTab(vm)
                    3 -> StudentNoticesAndEventsTab(vm)
                    4 -> StudentProfileTab(vm)
                }
            }
        }
    }
}

@Composable
private fun StudentHomeTab(vm: AcademySessionViewModel) {
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val announcementsState by vm.announcementsState.collectAsStateWithLifecycle()

    val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val groups = (groupsState as? UiState.Success)?.data ?: emptyList()
    val announcements = (announcementsState as? UiState.Success)?.data ?: emptyList()

    val today = remember { LimaTime.todayDateStr() }
    val tomorrow = remember { LimaTime.tomorrowDateStr() }
    val nextClass = remember(sessions, today) {
        sessions.filter { it.sessionDate >= today && it.parsedStatus != SessionStatus.CANCELLED }
            .sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
            .firstOrNull()
    }
    val todayAndTomorrow = remember(sessions, today, tomorrow) {
        sessions.filter { it.sessionDate == today || it.sessionDate == tomorrow }
            .sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = NavyPrimary)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("PRÓXIMA CLASE", style = MaterialTheme.typography.labelLarge, color = GoldAccent)
                    if (nextClass != null) {
                        Text(nextClass.groupName, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Text(
                            "${LimaTime.formatSpanishDate(nextClass.sessionDate)} · ${LimaTime.formatRange12h(nextClass.startMinutes.toInt(), nextClass.endMinutes.toInt())}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White
                        )
                        Text("Prof. ${nextClass.coachName} · ${nextClass.facilityName}", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.88f))
                    } else {
                        Text("No hay próximas sesiones programadas", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        groups.firstOrNull()?.let { g ->
                            Text("Tu grupo: ${g.name} · Prof. ${g.coachName}", style = MaterialTheme.typography.bodyMedium, color = GoldAccent)
                        }
                    }
                }
            }
        }

        item { Text("Entrenamientos de Hoy y Mañana", style = MaterialTheme.typography.titleLarge) }
        if (sessionsState is UiState.Loading) {
            item { LoadingSection() }
        } else if (todayAndTomorrow.isEmpty()) {
            item { EmptyStateCard("Sin entrenamientos hoy ni mañana", "Consulta la pestaña Horario para ver todas tus fechas.") }
        } else {
            items(todayAndTomorrow, key = { it.id }) { sess -> ClassSessionCard(session = sess) }
        }

        item { Text("Avisos Vigentes", style = MaterialTheme.typography.titleLarge) }
        if (announcements.isEmpty()) {
            item { Text("No hay avisos recientes.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(announcements.take(4), key = { it.id }) { ann ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(ann.title, style = MaterialTheme.typography.titleMedium)
                        Text(ann.body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentScheduleTab(vm: AcademySessionViewModel) {
    val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Mi Horario Completo (${LimaTime.ZONE_ID})", style = MaterialTheme.typography.titleLarge) }
        if (sessions.isEmpty()) {
            item { EmptyStateCard("Sin sesiones programadas", "Cuando Administración genere tus clases aparecerán aquí.") }
        } else {
            items(sessions.sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes }), key = { it.id }) { sess ->
                ClassSessionCard(session = sess)
            }
        }
    }
}

@Composable
private fun StudentAttendanceTab(vm: AcademySessionViewModel) {
    val records = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val presentCount = records.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE }
    val pct = if (records.isEmpty()) 0f else presentCount.toFloat() / records.size.toFloat()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = NavyPrimary)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Resumen de Asistencia (Solo Lectura)", style = MaterialTheme.typography.titleMedium, color = GoldAccent)
                    Text("${(pct * 100).toInt()}% ($presentCount de ${records.size} clases)", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth(), color = GoldAccent)
                }
            }
        }
        if (records.isEmpty()) {
            item { EmptyStateCard("Sin registros de asistencia aún", "Tu asistencia registrada por tu entrenador aparecerá aquí.") }
        } else {
            items(records.sortedByDescending { it.sessionDate }, key = { it.id }) { rec ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(LimaTime.formatSpanishShortDate(rec.sessionDate), style = MaterialTheme.typography.titleMedium)
                            StatusBadge(rec.status, StatusScheduledBg, StatusScheduledFg)
                        }
                        if (rec.sportObservation.isNotBlank()) {
                            Text("Observación del profesor: ${rec.sportObservation}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentNoticesAndEventsTab(vm: AcademySessionViewModel) {
    val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val acks = (vm.acknowledgementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Comunicados Institucionales", style = MaterialTheme.typography.titleLarge) }
        if (announcements.isEmpty()) {
            item { EmptyStateCard("Sin comunicados", "Aquí se mostrarán los avisos oficiales de la escuela.") }
        } else {
            items(announcements, key = { it.id }) { ann ->
                val confirmed = acks.any { it.announcementId == ann.id && it.version == ann.version && it.declaredRead }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${ann.title} (v${ann.version})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (confirmed) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Confirmado", tint = Color(0xFF16A34A))
                            }
                        }
                        Text(ann.body, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item { Text("Eventos y Campeonatos", style = MaterialTheme.typography.titleLarge) }
        if (events.isEmpty()) {
            item { Text("Sin eventos próximos.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(events, key = { it.id }) { ev ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldAccent)
                            Spacer(Modifier.width(6.dp))
                            Text(ev.title, style = MaterialTheme.typography.titleMedium)
                        }
                        Text("${ev.eventDate} · ${ev.location}", style = MaterialTheme.typography.bodySmall)
                        if (ev.description.isNotBlank()) Text(ev.description, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentProfileTab(vm: AcademySessionViewModel) {
    val account = (vm.accountState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: vm.currentUser
    val prefs = (vm.preferencesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: NotificationPreference(userId = account.userId)
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()

    var nombres by remember(account) { mutableStateOf(account.nombres) }
    var apellidos by remember(account) { mutableStateOf(account.apellidos) }
    var phone by remember(account) { mutableStateOf(account.phone) }
    var allowInternal by remember(prefs) { mutableStateOf(prefs.allowNormalInternal) }
    var allowPush by remember(prefs) { mutableStateOf(prefs.allowPush) }
    var allowEmail by remember(prefs) { mutableStateOf(prefs.allowEmail) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Mi Perfil Deportivo", style = MaterialTheme.typography.titleLarge)
                    Text("Correo: ${account.email} · Rol: ${account.role}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = nombres, onValueChange = { nombres = it }, label = { Text("Nombres") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = apellidos, onValueChange = { apellidos = it }, label = { Text("Apellidos") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Teléfono / Apoderado") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { vm.updateOwnProfile(nombres, apellidos, phone) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Guardar Perfil") }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Preferencias de Notificación", style = MaterialTheme.typography.titleLarge)
                    Text("Nota: los comunicados obligatorios siempre se muestran dentro de la app por seguridad.", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Avisos internos normales")
                        Switch(checked = allowInternal, onCheckedChange = { allowInternal = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notificaciones Push (FCM)")
                            if (!settings.pushConfigured) Text("Requiere configuración FCM en servidor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = allowPush, enabled = settings.pushConfigured, onCheckedChange = { allowPush = it })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Avisos por correo electrónico")
                            if (!settings.emailConfigured) Text("Requiere servicio SMTP/Cloud Functions", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = allowEmail, enabled = settings.emailConfigured, onCheckedChange = { allowEmail = it })
                    }
                    Button(
                        onClick = { vm.savePreferences(allowInternal, allowPush, allowEmail) },
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Guardar Preferencias", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
