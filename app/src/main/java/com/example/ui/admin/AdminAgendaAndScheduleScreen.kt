package com.example.ui.admin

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import com.example.model.ClassSession
import com.example.model.ScheduleTemplate
import com.example.model.SessionStatus
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.ui.components.ClassSessionCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorSection
import com.example.ui.components.LoadingSection
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.util.LimaTime
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminAgendaScreen(
    vm: AcademySessionViewModel,
    onOpenAttendanceForSession: (ClassSession) -> Unit,
    onNavigateToCancel: () -> Unit
) {
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val disciplinesState by vm.disciplinesState.collectAsStateWithLifecycle()
    val facilitiesState by vm.facilitiesState.collectAsStateWithLifecycle()
    val usersState by vm.allUsersState.collectAsStateWithLifecycle()

    var dayTab by remember { mutableIntStateOf(0) } // 0 = Hoy, 1 = Mañana
    var editingSession by remember { mutableStateOf<ClassSession?>(null) }
    var cancellingSession by remember { mutableStateOf<ClassSession?>(null) }

    val todayStr = remember { LimaTime.todayDateStr() }
    val tomorrowStr = remember { LimaTime.tomorrowDateStr() }
    val targetDate = if (dayTab == 0) todayStr else tomorrowStr

    val groups = (groupsState as? UiState.Success)?.data ?: emptyList()
    val disciplines = (disciplinesState as? UiState.Success)?.data ?: emptyList()
    val facilities = (facilitiesState as? UiState.Success)?.data ?: emptyList()
    val users = (usersState as? UiState.Success)?.data ?: emptyList()

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = NavyPrimary, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Agenda Obligatoria (${LimaTime.ZONE_ID})", style = MaterialTheme.typography.titleLarge, color = GoldAccent)
                Text(
                    "Hoy: ${LimaTime.formatSpanishShortDate(todayStr)} · Mañana: ${LimaTime.formatSpanishShortDate(tomorrowStr)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.generateUpcomingSessions() },
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep),
                        modifier = Modifier.testTag("agenda_generate_14_days")
                    ) {
                        Icon(Icons.Default.EventAvailable, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generar 14 días", fontWeight = FontWeight.Bold)
                    }
                    if (disciplines.isEmpty()) {
                        OutlinedButton(
                            onClick = { vm.initializeOfficialCatalog() },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier.testTag("agenda_init_catalog")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Inicializar Catálogo")
                        }
                    }
                }
            }
        }

        TabRow(selectedTabIndex = dayTab) {
            Tab(selected = dayTab == 0, onClick = { dayTab = 0 }, text = { Text("HOY") }, modifier = Modifier.testTag("agenda_tab_today"))
            Tab(selected = dayTab == 1, onClick = { dayTab = 1 }, text = { Text("MAÑANA") }, modifier = Modifier.testTag("agenda_tab_tomorrow"))
        }

        when (val st = sessionsState) {
            is UiState.Loading -> LoadingSection("Cargando agenda de Sports Athletic...")
            is UiState.Error -> BoxPaddingError(st.message)
            is UiState.Success -> {
                val filtered = remember(st.data, targetDate) {
                    st.data.filter { it.sessionDate == targetDate }.sortedBy { it.startMinutes }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(LimaTime.formatSpanishDate(targetDate), style = MaterialTheme.typography.titleLarge)
                            Text("${filtered.size} clase(s)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (filtered.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "Sin clases programadas para este día",
                                subtitle = "Crea horarios base o sesiones puntuales en 'Horarios' y usa 'Generar 14 días' para poblar la agenda."
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { sess ->
                            ClassSessionCard(
                                session = sess,
                                actions = {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedButton(onClick = { editingSession = sess }, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Editar")
                                        }
                                        OutlinedButton(
                                            onClick = { onOpenAttendanceForSession(sess) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Lista")
                                        }
                                        if (sess.parsedStatus != SessionStatus.CANCELLED) {
                                            OutlinedButton(
                                                onClick = { cancellingSession = sess },
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusCancelledFg),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Suspender")
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                    item {
                        OutlinedButton(onClick = onNavigateToCancel, modifier = Modifier.fillMaxWidth()) {
                            Text("Ir a Cancelación Masiva / Horarios")
                        }
                    }
                }
            }
        }
    }

    editingSession?.let { sess ->
        SessionEditorDialog(
            initial = sess,
            groups = groups,
            facilities = facilities.map { it.id to it.name },
            coaches = users.filter { it.role == "TEACHER" || it.role == "ADMIN" }.map { it.userId to it.fullName },
            onDismiss = { editingSession = null },
            onSave = { updated, override, onConflict, onSuccess ->
                vm.saveClassSession(updated, override, onConflict, onSuccess)
            }
        )
    }

    cancellingSession?.let { sess ->
        QuickCancelDialog(
            sessions = listOf(sess),
            onDismiss = { cancellingSession = null },
            onConfirm = { reason, extra, mandatory ->
                vm.cancelSessions(listOf(sess), reason, extra, mandatory)
                cancellingSession = null
            }
        )
    }
}

@Composable
fun AdminScheduleAndCancelScreen(vm: AcademySessionViewModel) {
    val templatesState by vm.templatesState.collectAsStateWithLifecycle()
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val facilitiesState by vm.facilitiesState.collectAsStateWithLifecycle()
    val usersState by vm.allUsersState.collectAsStateWithLifecycle()

    var sectionTab by remember { mutableIntStateOf(0) } // 0 = Calendario, 1 = Horarios Base, 2 = Cancelación
    var calendarMode by remember { mutableIntStateOf(0) } // 0 = Diario, 1 = Semanal, 2 = Mensual
    var selectedDate by remember { mutableStateOf(LimaTime.todayDateStr()) }
    var filterCoachUid by remember { mutableStateOf("") }
    var filterGroupId by remember { mutableStateOf("") }

    var showTemplateDialog by remember { mutableStateOf<ScheduleTemplate?>(null) }
    var showSessionDialog by remember { mutableStateOf<ClassSession?>(null) }

    val groups = (groupsState as? UiState.Success)?.data ?: emptyList()
    val facilities = (facilitiesState as? UiState.Success)?.data ?: emptyList()
    val users = (usersState as? UiState.Success)?.data ?: emptyList()
    val coaches = remember(users) { users.filter { it.role == "TEACHER" || it.role == "ADMIN" } }
    val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val templates = (templatesState as? UiState.Success)?.data ?: emptyList()

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = sectionTab) {
            Tab(selected = sectionTab == 0, onClick = { sectionTab = 0 }, text = { Text("Calendario") })
            Tab(selected = sectionTab == 1, onClick = { sectionTab = 1 }, text = { Text("Recurrentes") })
            Tab(selected = sectionTab == 2, onClick = { sectionTab = 2 }, text = { Text("Cancelar") })
        }

        when (sectionTab) {
            0 -> {
                val weekDates = remember { (0..6).map { LimaTime.dateStrOffset(it) } }
                val (curYear, curMonth) = remember { LimaTime.currentYearMonth() }
                val monthDates = remember(curYear, curMonth) { LimaTime.monthDates(curYear, curMonth) }

                val filteredSessions = remember(sessions, calendarMode, selectedDate, filterCoachUid, filterGroupId) {
                    sessions.filter { s ->
                        val dateOk = when (calendarMode) {
                            0 -> s.sessionDate == selectedDate
                            1 -> s.sessionDate in weekDates
                            else -> s.sessionDate in monthDates
                        }
                        val coachOk = filterCoachUid.isBlank() || s.coachUid == filterCoachUid
                        val groupOk = filterGroupId.isBlank() || s.groupId == filterGroupId
                        dateOk && coachOk && groupOk
                    }.sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(selected = calendarMode == 0, onClick = { calendarMode = 0 }, label = { Text("Diario") })
                                FilterChip(selected = calendarMode == 1, onClick = { calendarMode = 1 }, label = { Text("Semanal") })
                                FilterChip(selected = calendarMode == 2, onClick = { calendarMode = 2 }, label = { Text("Mensual") })
                            }
                            Button(
                                onClick = {
                                    val firstGroup = groups.firstOrNull()
                                    showSessionDialog = ClassSession(
                                        sessionDate = selectedDate,
                                        startMinutes = 1080L,
                                        endMinutes = 1140L,
                                        groupId = firstGroup?.id.orEmpty(),
                                        groupName = firstGroup?.name.orEmpty(),
                                        coachUid = firstGroup?.coachUid.orEmpty(),
                                        coachName = firstGroup?.coachName.orEmpty(),
                                        facilityId = firstGroup?.facilityId.orEmpty(),
                                        facilityName = firstGroup?.facilityName.orEmpty(),
                                        participantUids = firstGroup?.studentUids.orEmpty()
                                    )
                                },
                                enabled = groups.isNotEmpty(),
                                modifier = Modifier.testTag("add_single_session_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sesión")
                            }
                        }
                    }

                    if (calendarMode == 0) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(weekDates) { d ->
                                    FilterChip(
                                        selected = selectedDate == d,
                                        onClick = { selectedDate = d },
                                        label = { Text(LimaTime.formatSpanishShortDate(d)) }
                                    )
                                }
                            }
                        }
                    } else if (calendarMode == 2) {
                        item {
                            Text("Mes: ${LimaTime.monthLabel(curYear, curMonth)}", style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(selected = filterGroupId.isBlank(), onClick = { filterGroupId = "" }, label = { Text("Todos los grupos") })
                            }
                            items(groups, key = { it.id }) { grp ->
                                FilterChip(selected = filterGroupId == grp.id, onClick = { filterGroupId = grp.id }, label = { Text(grp.name) })
                            }
                            items(coaches, key = { it.userId }) { c ->
                                FilterChip(selected = filterCoachUid == c.userId, onClick = { filterCoachUid = if (filterCoachUid == c.userId) "" else c.userId }, label = { Text("Prof. ${c.nombres}") })
                            }
                        }
                    }

                    if (filteredSessions.isEmpty()) {
                        item {
                            EmptyStateCard("Sin sesiones en esta vista", "Agrega un horario base o una sesión puntual para visualizar el calendario.")
                        }
                    } else {
                        items(filteredSessions, key = { it.id }) { sess ->
                            ClassSessionCard(
                                session = sess,
                                actions = {
                                    TextButton(onClick = { showSessionDialog = sess }) { Text("Editar sesión") }
                                }
                            )
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Horarios Base Recurrentes", style = MaterialTheme.typography.titleLarge)
                            Button(
                                onClick = {
                                    val g = groups.firstOrNull()
                                    showTemplateDialog = ScheduleTemplate(
                                        disciplineId = g?.disciplineId.orEmpty(),
                                        categoryId = g?.categoryId.orEmpty(),
                                        groupId = g?.id.orEmpty(),
                                        groupName = g?.name.orEmpty(),
                                        coachUid = g?.coachUid.orEmpty(),
                                        coachName = g?.coachName.orEmpty(),
                                        facilityId = g?.facilityId.orEmpty(),
                                        facilityName = g?.facilityName.orEmpty(),
                                        dayOfWeek = 1L,
                                        startMinutes = 1080L,
                                        endMinutes = 1140L,
                                        capacity = g?.capacity ?: 20L
                                    )
                                },
                                enabled = groups.isNotEmpty(),
                                modifier = Modifier.testTag("add_template_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Horario Base")
                            }
                        }
                    }
                    if (groups.isEmpty()) {
                        item { EmptyStateCard("Primero crea un Grupo", "En el módulo Catálogo puedes crear disciplinas, categorías, instalaciones y grupos.") }
                    } else if (templates.isEmpty()) {
                        item { EmptyStateCard("Sin horarios base", "Crea plantillas de Lunes, Miércoles o Viernes y genera las próximas sesiones.") }
                    } else {
                        items(templates, key = { it.id }) { tpl ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${tpl.groupName} · ${LimaTime.dayOfWeekName(tpl.dayOfWeek.toInt())}", style = MaterialTheme.typography.titleMedium)
                                        Text(tpl.status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(LimaTime.formatRange12h(tpl.startMinutes.toInt(), tpl.endMinutes.toInt()), fontWeight = FontWeight.SemiBold)
                                    Text("Prof. ${tpl.coachName} · ${tpl.facilityName}", style = MaterialTheme.typography.bodyMedium)
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { showTemplateDialog = tpl }) { Text("Editar") }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> AdminCancellationWorkflow(sessions = sessions, vm = vm)
        }
    }

    showTemplateDialog?.let { tpl ->
        TemplateEditorDialog(
            initial = tpl,
            groups = groups,
            facilities = facilities.map { it.id to it.name },
            coaches = coaches.map { it.userId to it.fullName },
            onDismiss = { showTemplateDialog = null },
            onSave = { updated, override, onConflict, onSuccess ->
                vm.saveScheduleTemplate(updated, override, onConflict, onSuccess)
            }
        )
    }

    showSessionDialog?.let { sess ->
        SessionEditorDialog(
            initial = sess,
            groups = groups,
            facilities = facilities.map { it.id to it.name },
            coaches = coaches.map { it.userId to it.fullName },
            onDismiss = { showSessionDialog = null },
            onSave = { updated, override, onConflict, onSuccess ->
                vm.saveClassSession(updated, override, onConflict, onSuccess)
            }
        )
    }
}

@Composable
private fun AdminCancellationWorkflow(sessions: List<ClassSession>, vm: AcademySessionViewModel) {
    val activeSessions = remember(sessions) {
        sessions.filter { it.parsedStatus != SessionStatus.CANCELLED && it.sessionDate >= LimaTime.todayDateStr() }
            .sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
    }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    val presets = listOf(
        "Mantenimiento de coliseo",
        "Actividad deportiva / campeonato",
        "Feriado nacional o regional",
        "Indisposición de entrenador",
        "Otro motivo institucional"
    )
    var reason by remember { mutableStateOf(presets.first()) }
    var extraInfo by remember { mutableStateOf("") }
    var mandatoryAck by remember { mutableStateOf(true) }

    val selectedSessions = activeSessions.filter { it.id in selectedIds }
    val affectedUsersCount = selectedSessions.flatMap { it.participantUids + it.coachUid }.filter { it.isNotBlank() }.distinct().size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = StatusCancelledBg)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Cancelación Puntual de Clases", style = MaterialTheme.typography.titleLarge, color = StatusCancelledFg)
                    Text(
                        "Cancela solo las fechas seleccionadas conservando intacto el horario recurrente y notifica únicamente a los afectados.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusCancelledFg
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selectedIds = activeSessions.map { it.id }.toSet() }) { Text("Seleccionar todas") }
                OutlinedButton(onClick = { selectedIds = emptySet() }) { Text("Limpiar") }
            }
        }
        if (activeSessions.isEmpty()) {
            item { EmptyStateCard("No hay sesiones futuras activas", "Cuando generes sesiones programadas podrás cancelarlas desde aquí.") }
        } else {
            items(activeSessions, key = { it.id }) { sess ->
                val checked = sess.id in selectedIds
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { c ->
                                selectedIds = if (c) selectedIds + sess.id else selectedIds - sess.id
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${sess.groupName} · ${LimaTime.formatSpanishShortDate(sess.sessionDate)}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${LimaTime.formatRange12h(sess.startMinutes.toInt(), sess.endMinutes.toInt())} · Prof. ${sess.coachName}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Motivo obligatorio y notificación", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(presets) { p ->
                            FilterChip(selected = reason == p, onClick = { reason = p }, label = { Text(p) })
                        }
                    }
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo de suspensión") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = extraInfo, onValueChange = { extraInfo = it }, label = { Text("Indicaciones de recuperación / adicionales") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Exigir confirmación obligatoria (5s)", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = mandatoryAck, onCheckedChange = { mandatoryAck = it })
                    }
                    Text(
                        "Vista previa: ${selectedSessions.size} sesión(es) · $affectedUsersCount usuario(s) afectado(s).",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Button(
                        onClick = {
                            vm.cancelSessions(selectedSessions, reason, extraInfo, mandatoryAck)
                            selectedIds = emptySet()
                            extraInfo = ""
                        },
                        enabled = selectedSessions.isNotEmpty() && reason.trim().length >= 2,
                        colors = ButtonDefaults.buttonColors(containerColor = BasketballOrange, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("execute_cancel_sessions")
                    ) {
                        Text("Confirmar Cancelación y Notificar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateEditorDialog(
    initial: ScheduleTemplate,
    groups: List<TrainingGroup>,
    facilities: List<Pair<String, String>>,
    coaches: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (ScheduleTemplate, String?, (String) -> Unit, () -> Unit) -> Unit
) {
    var selectedGroup by remember { mutableStateOf(groups.firstOrNull { it.id == initial.groupId } ?: groups.firstOrNull()) }
    var dayIso by remember { mutableIntStateOf(initial.dayOfWeek.toInt().coerceIn(1, 7)) }
    var startHour by remember { mutableIntStateOf((initial.startMinutes / 60).toInt()) }
    var startMin by remember { mutableIntStateOf((initial.startMinutes % 60).toInt()) }
    var endHour by remember { mutableIntStateOf((initial.endMinutes / 60).toInt()) }
    var endMin by remember { mutableIntStateOf((initial.endMinutes % 60).toInt()) }
    var notes by remember { mutableStateOf(initial.adminNotes) }
    var conflictText by remember { mutableStateOf<String?>(null) }
    var overrideReason by remember { mutableStateOf("") }
    var grpExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Nuevo Horario Base" else "Editar Horario Base") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExposedDropdownMenuBox(expanded = grpExpanded, onExpandedChange = { grpExpanded = !grpExpanded }) {
                    OutlinedTextField(
                        value = selectedGroup?.name ?: "Selecciona grupo",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Grupo") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = grpExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = grpExpanded, onDismissRequest = { grpExpanded = false }) {
                        groups.forEach { g ->
                            DropdownMenuItem(text = { Text("${g.name} (${g.coachName})") }, onClick = { selectedGroup = g; grpExpanded = false })
                        }
                    }
                }
                Text("Día de la semana", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items((1..7).toList()) { d ->
                        FilterChip(selected = dayIso == d, onClick = { dayIso = d }, label = { Text(LimaTime.dayOfWeekName(d).take(3)) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = "%02d:%02d".format(startHour, startMin), onValueChange = {
                        val p = it.split(":")
                        p.getOrNull(0)?.toIntOrNull()?.let { h -> startHour = h.coerceIn(0, 23) }
                        p.getOrNull(1)?.toIntOrNull()?.let { m -> startMin = m.coerceIn(0, 59) }
                    }, label = { Text("Inicio (24h HH:MM)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = "%02d:%02d".format(endHour, endMin), onValueChange = {
                        val p = it.split(":")
                        p.getOrNull(0)?.toIntOrNull()?.let { h -> endHour = h.coerceIn(0, 23) }
                        p.getOrNull(1)?.toIntOrNull()?.let { m -> endMin = m.coerceIn(0, 59) }
                    }, label = { Text("Fin (24h HH:MM)") }, modifier = Modifier.weight(1f))
                }
                Text(
                    "Vista 12h: ${LimaTime.formatRange12h(startHour * 60 + startMin, endHour * 60 + endMin)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas") }, modifier = Modifier.fillMaxWidth())

                if (!conflictText.isNullOrBlank()) {
                    Surface(color = StatusCancelledBg, shape = RoundedCornerShape(8.dp)) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = StatusCancelledFg)
                                Spacer(Modifier.width(6.dp))
                                Text("Conflicto de Horario", fontWeight = FontWeight.Bold, color = StatusCancelledFg)
                            }
                            Text(conflictText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = StatusCancelledFg)
                            OutlinedTextField(
                                value = overrideReason,
                                onValueChange = { overrideReason = it },
                                label = { Text("Justificación para forzar excepción") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val grp = selectedGroup ?: return@Button
                val tpl = initial.copy(
                    disciplineId = grp.disciplineId,
                    categoryId = grp.categoryId,
                    groupId = grp.id,
                    groupName = grp.name,
                    coachUid = grp.coachUid.ifBlank { coaches.firstOrNull()?.first.orEmpty() },
                    coachName = grp.coachName.ifBlank { coaches.firstOrNull()?.second.orEmpty() },
                    facilityId = grp.facilityId.ifBlank { facilities.firstOrNull()?.first.orEmpty() },
                    facilityName = grp.facilityName.ifBlank { facilities.firstOrNull()?.second.orEmpty() },
                    dayOfWeek = dayIso.toLong(),
                    startMinutes = (startHour * 60 + startMin).toLong(),
                    endMinutes = (endHour * 60 + endMin).toLong(),
                    capacity = grp.capacity,
                    adminNotes = notes
                )
                val justification = overrideReason.trim().takeIf { conflictText != null && it.isNotBlank() }
                onSave(tpl, justification, { msg -> conflictText = msg }, onDismiss)
            }) { Text(if (conflictText != null) "Forzar y Guardar" else "Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionEditorDialog(
    initial: ClassSession,
    groups: List<TrainingGroup>,
    facilities: List<Pair<String, String>>,
    coaches: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSave: (ClassSession, String?, (String) -> Unit, () -> Unit) -> Unit
) {
    var dateStr by remember { mutableStateOf(initial.sessionDate) }
    var selectedGroup by remember { mutableStateOf(groups.firstOrNull { it.id == initial.groupId } ?: groups.firstOrNull()) }
    var startStr by remember { mutableStateOf("%02d:%02d".format(initial.startMinutes / 60, initial.startMinutes % 60)) }
    var endStr by remember { mutableStateOf("%02d:%02d".format(initial.endMinutes / 60, initial.endMinutes % 60)) }
    var notes by remember { mutableStateOf(initial.notes) }
    var conflictText by remember { mutableStateOf<String?>(null) }
    var overrideReason by remember { mutableStateOf("") }
    var grpExpanded by remember { mutableStateOf(false) }

    fun parseHm(hm: String, fallback: Int): Int {
        val parts = hm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return fallback
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return (h.coerceIn(0, 23) * 60) + m.coerceIn(0, 59)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Nueva Sesión Puntual" else "Editar Sesión") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = dateStr, onValueChange = { dateStr = it }, label = { Text("Fecha (YYYY-MM-DD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = grpExpanded, onExpandedChange = { grpExpanded = !grpExpanded }) {
                    OutlinedTextField(
                        value = selectedGroup?.name ?: initial.groupName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Grupo") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = grpExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = grpExpanded, onDismissRequest = { grpExpanded = false }) {
                        groups.forEach { g ->
                            DropdownMenuItem(text = { Text(g.name) }, onClick = { selectedGroup = g; grpExpanded = false })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = startStr, onValueChange = { startStr = it }, label = { Text("Inicio HH:MM") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = endStr, onValueChange = { endStr = it }, label = { Text("Fin HH:MM") }, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas / motivo de modificación") }, modifier = Modifier.fillMaxWidth())

                if (!conflictText.isNullOrBlank()) {
                    Surface(color = StatusCancelledBg, shape = RoundedCornerShape(8.dp)) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(conflictText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = StatusCancelledFg)
                            OutlinedTextField(value = overrideReason, onValueChange = { overrideReason = it }, label = { Text("Justificación de excepción") })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val grp = selectedGroup
                val startM = parseHm(startStr, initial.startMinutes.toInt()).toLong()
                val endM = parseHm(endStr, initial.endMinutes.toInt()).toLong()
                val updated = initial.copy(
                    sessionDate = dateStr.trim(),
                    startMinutes = startM,
                    endMinutes = endM,
                    groupId = grp?.id ?: initial.groupId,
                    groupName = grp?.name ?: initial.groupName,
                    disciplineId = grp?.disciplineId ?: initial.disciplineId,
                    categoryId = grp?.categoryId ?: initial.categoryId,
                    coachUid = grp?.coachUid ?: initial.coachUid.ifBlank { coaches.firstOrNull()?.first.orEmpty() },
                    coachName = grp?.coachName ?: initial.coachName.ifBlank { coaches.firstOrNull()?.second.orEmpty() },
                    facilityId = grp?.facilityId ?: initial.facilityId.ifBlank { facilities.firstOrNull()?.first.orEmpty() },
                    facilityName = grp?.facilityName ?: initial.facilityName.ifBlank { facilities.firstOrNull()?.second.orEmpty() },
                    participantUids = grp?.studentUids ?: initial.participantUids,
                    status = if (initial.id.isNotBlank()) SessionStatus.MODIFIED.name else SessionStatus.SCHEDULED.name,
                    notes = notes
                )
                val justification = overrideReason.trim().takeIf { conflictText != null && it.isNotBlank() }
                onSave(updated, justification, { msg -> conflictText = msg }, onDismiss)
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun QuickCancelDialog(
    sessions: List<ClassSession>,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Boolean) -> Unit
) {
    var reason by remember { mutableStateOf("Mantenimiento de coliseo") }
    var extra by remember { mutableStateOf("") }
    var mandatory by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Suspender Clase") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Se suspenderán ${sessions.size} sesión(es) sin alterar el horario recurrente.")
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo obligatorio") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = extra, onValueChange = { extra = it }, label = { Text("Detalles adicionales") }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Confirmación obligatoria (5s)")
                    Switch(checked = mandatory, onCheckedChange = { mandatory = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason, extra, mandatory) },
                enabled = reason.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = BasketballOrange, contentColor = Color.White)
            ) { Text("Confirmar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

@Composable
private fun BoxPaddingError(msg: String) {
    Column(modifier = Modifier.padding(16.dp)) {
        ErrorSection(message = msg)
    }
}
