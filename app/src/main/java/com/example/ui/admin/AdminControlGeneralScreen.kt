package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AcademySettings
import com.example.model.AccountStatus
import com.example.model.AttendanceStatus
import com.example.model.ChangeRequestStatus
import com.example.model.ClassSession
import com.example.model.EnrollmentStatus
import com.example.model.SessionStatus
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LoadingSection
import com.example.ui.components.StatusBadge
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportCharcoal
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusFinishedFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminControlGeneralScreen(
    vm: AcademySessionViewModel,
    onNavigateSection: (AdminSection) -> Unit,
    onOpenEnrollments: () -> Unit,
    onOpenUsers: () -> Unit
) {
    val reducedMotion = rememberPrefersReducedMotion()

    val appSettingsState by vm.appSettingsState.collectAsStateWithLifecycle()
    val usersState by vm.allUsersState.collectAsStateWithLifecycle()
    val studentsState by vm.studentsState.collectAsStateWithLifecycle()
    val teachersState by vm.teachersState.collectAsStateWithLifecycle()
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val announcementsState by vm.announcementsState.collectAsStateWithLifecycle()
    val enrollmentsState by vm.enrollmentsState.collectAsStateWithLifecycle()
    val changeRequestsState by vm.changeRequestsState.collectAsStateWithLifecycle()
    val auditLogsState by vm.auditLogsState.collectAsStateWithLifecycle()
    val attendanceState by vm.attendanceState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()

    val settings = (appSettingsState as? UiState.Success)?.data ?: AcademySettings()
    val users = (usersState as? UiState.Success)?.data ?: emptyList()
    val students = (studentsState as? UiState.Success)?.data ?: emptyList()
    val teachers = (teachersState as? UiState.Success)?.data ?: emptyList()
    val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val announcements = (announcementsState as? UiState.Success)?.data ?: emptyList()
    val enrollments = (enrollmentsState as? UiState.Success)?.data ?: emptyList()
    val changeRequests = (changeRequestsState as? UiState.Success)?.data ?: emptyList()
    val auditLogs = (auditLogsState as? UiState.Success)?.data ?: emptyList()
    val attendance = (attendanceState as? UiState.Success)?.data ?: emptyList()
    val groups = (groupsState as? UiState.Success)?.data ?: emptyList()

    val today = remember { LimaTime.todayDateStr() }

    val registeredStudentsCount = remember(students, users) {
        val studentUserIds = users.filter { it.parsedRole == UserRole.STUDENT }.map { it.userId }.toSet()
        val profileIds = students.map { it.userId.ifBlank { it.id } }.toSet()
        (studentUserIds + profileIds).size
    }
    val registeredTeachersCount = remember(teachers, users) {
        val teacherUserIds = users.filter { it.parsedRole == UserRole.TEACHER }.map { it.userId }.toSet()
        val profileIds = teachers.map { it.userId.ifBlank { it.id } }.toSet()
        (teacherUserIds + profileIds).size
    }
    val upcomingClasses = remember(sessions, today) {
        sessions.filter { it.sessionDate >= today && it.parsedStatus != SessionStatus.CANCELLED }
            .sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
    }
    val publishedAnnouncements = remember(announcements) {
        announcements.filter { it.active }.sortedByDescending { it.createdAt?.seconds ?: 0L }
    }
    val recentAuditLogs = remember(auditLogs) {
        auditLogs.sortedByDescending { it.createdAt?.seconds ?: 0L }
    }
    val pendingEnrollmentsCount = enrollments.count {
        it.parsedStatus == EnrollmentStatus.NEW || it.parsedStatus == EnrollmentStatus.IN_REVIEW
    }
    val pendingChangeRequestsCount = changeRequests.count { it.status == ChangeRequestStatus.PENDING.name }
    val whatsappStatus = remember(settings) { MaintenancePolicy.evaluateWhatsAppConfig(settings) }

    val sessionStatusSlices = remember(sessions) {
        listOf(
            AdminChartSlice("Programadas", sessions.count { it.parsedStatus == SessionStatus.SCHEDULED }, Color(0xFF2563EB)),
            AdminChartSlice("En curso", sessions.count { it.parsedStatus == SessionStatus.IN_PROGRESS }, Color(0xFF16A34A)),
            AdminChartSlice("Modificadas", sessions.count { it.parsedStatus == SessionStatus.MODIFIED }, GoldAccent),
            AdminChartSlice("Canceladas", sessions.count { it.parsedStatus == SessionStatus.CANCELLED }, SportRed),
            AdminChartSlice("Finalizadas", sessions.count { it.parsedStatus == SessionStatus.FINISHED }, StatusFinishedFg)
        )
    }

    val attendanceBars = remember(attendance) {
        listOf(
            AdminChartSlice("Presentes", attendance.count { it.parsedStatus == AttendanceStatus.PRESENT }, Color(0xFF16A34A)),
            AdminChartSlice("Tardanzas", attendance.count { it.parsedStatus == AttendanceStatus.LATE }, GoldAccent),
            AdminChartSlice("Justificados", attendance.count { it.parsedStatus == AttendanceStatus.EXCUSED }, Color(0xFF2563EB)),
            AdminChartSlice("Ausentes", attendance.count { it.parsedStatus == AttendanceStatus.ABSENT }, SportRed)
        )
    }

    val isInitialLoading = appSettingsState is UiState.Loading && usersState is UiState.Loading && sessionsState is UiState.Loading

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            AppStatusControlCard(
                settings = settings,
                whatsappConfigured = whatsappStatus.isConfigured,
                onManageStatus = { onNavigateSection(AdminSection.APP_STATUS) }
            )
        }

        if (isInitialLoading) {
            item { LoadingSection("Cargando indicadores en tiempo real...") }
        }

        item {
            AdminSectionHeader(
                eyebrow = "Panel en tiempo real · Firebase",
                title = "Control General de la Academia",
                subtitle = "Métricas reales sincronizadas para ${LimaTime.formatSpanishDate(today)}"
            )
        }

        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 680.dp
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        AdminStatCard(
                            title = "Alumnos Registrados",
                            value = registeredStudentsCount,
                            subtitle = "${users.count { it.parsedRole == UserRole.STUDENT && it.parsedStatus == AccountStatus.ACTIVE }} activos",
                            icon = Icons.Default.School,
                            accentColor = GoldAccent,
                            staggerIndex = 0,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f).testTag("kpi_students"),
                            onClick = onOpenUsers
                        )
                        AdminStatCard(
                            title = "Profesores",
                            value = registeredTeachersCount,
                            subtitle = "${groups.size} grupo(s) activos",
                            icon = Icons.Default.People,
                            accentColor = Color(0xFF38BDF8),
                            staggerIndex = 1,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f).testTag("kpi_teachers"),
                            onClick = onOpenUsers
                        )
                        if (wide) {
                            AdminStatCard(
                                title = "Próximas Clases",
                                value = upcomingClasses.size,
                                subtitle = "Desde hoy en agenda",
                                icon = Icons.Default.Today,
                                accentColor = Color(0xFF22C55E),
                                staggerIndex = 2,
                                reducedMotion = reducedMotion,
                                modifier = Modifier.weight(1f).testTag("kpi_upcoming_classes"),
                                onClick = { onNavigateSection(AdminSection.AGENDA) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (!wide) {
                            AdminStatCard(
                                title = "Próximas Clases",
                                value = upcomingClasses.size,
                                subtitle = "Desde hoy en agenda",
                                icon = Icons.Default.Today,
                                accentColor = Color(0xFF22C55E),
                                staggerIndex = 2,
                                reducedMotion = reducedMotion,
                                modifier = Modifier.weight(1f).testTag("kpi_upcoming_classes"),
                                onClick = { onNavigateSection(AdminSection.AGENDA) }
                            )
                        }
                        AdminStatCard(
                            title = "Anuncios Activos",
                            value = publishedAnnouncements.size,
                            subtitle = "${publishedAnnouncements.count { it.requiresAck }} obligatorios",
                            icon = Icons.Default.Campaign,
                            accentColor = BasketballOrange,
                            staggerIndex = 3,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f).testTag("kpi_announcements"),
                            onClick = { onNavigateSection(AdminSection.COMMS) }
                        )
                        AdminStatCard(
                            title = "Inscripciones",
                            value = enrollments.size,
                            subtitle = "$pendingEnrollmentsCount por revisar",
                            icon = Icons.Default.HowToReg,
                            accentColor = SportRed,
                            staggerIndex = 4,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f).testTag("kpi_enrollments"),
                            onClick = onOpenEnrollments
                        )
                        if (wide) {
                            AdminStatCard(
                                title = "Solicitudes Cambio",
                                value = pendingChangeRequestsCount,
                                subtitle = "${changeRequests.size} totales",
                                icon = Icons.Default.CalendarMonth,
                                accentColor = Color(0xFFA855F7),
                                staggerIndex = 5,
                                reducedMotion = reducedMotion,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenUsers
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions Strip
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Accesos Rápidos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onNavigateSection(AdminSection.APP_STATUS) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (settings.maintenanceEnabled) SportRed else NavyPrimary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.height(48.dp).testTag("quick_app_status")
                        ) {
                            Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Estado App")
                        }
                        FilledTonalButton(
                            onClick = { onNavigateSection(AdminSection.AGENDA) },
                            modifier = Modifier.height(48.dp).testTag("quick_agenda")
                        ) {
                            Icon(Icons.Default.Today, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Agenda Hoy")
                        }
                        FilledTonalButton(
                            onClick = { vm.generateUpcomingSessions() },
                            modifier = Modifier.height(48.dp).testTag("quick_generate_sessions")
                        ) {
                            Icon(Icons.Default.EventAvailable, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generar 14 días")
                        }
                        FilledTonalButton(
                            onClick = { onNavigateSection(AdminSection.COMMS) },
                            modifier = Modifier.height(48.dp).testTag("quick_comms")
                        ) {
                            Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Comunicados")
                        }
                        OutlinedButton(
                            onClick = onOpenUsers,
                            modifier = Modifier.height(48.dp).testTag("quick_users")
                        ) {
                            Icon(Icons.Default.People, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Usuarios")
                        }
                        OutlinedButton(
                            onClick = onOpenEnrollments,
                            modifier = Modifier.height(48.dp).testTag("quick_enrollments")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Inscripciones")
                        }
                    }
                }
            }
        }

        // Animated Real-Data Charts
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 760.dp
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        AdminAnimatedDonutChart(
                            title = "Sesiones en Calendario",
                            subtitle = "Distribución real por estado (${sessions.size} sesiones)",
                            slices = sessionStatusSlices,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f)
                        )
                        AdminAnimatedBarChart(
                            title = "Registro de Asistencia",
                            subtitle = "Conteo histórico real (${attendance.size} registros)",
                            bars = attendanceBars,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AdminAnimatedDonutChart(
                            title = "Sesiones en Calendario",
                            subtitle = "Distribución real por estado (${sessions.size} sesiones)",
                            slices = sessionStatusSlices,
                            reducedMotion = reducedMotion
                        )
                        AdminAnimatedBarChart(
                            title = "Registro de Asistencia",
                            subtitle = "Conteo histórico real (${attendance.size} registros)",
                            bars = attendanceBars,
                            reducedMotion = reducedMotion
                        )
                    }
                }
            }
        }

        // Próximas Clases
        item {
            DashboardFeedCard(
                title = "Próximas Clases (${upcomingClasses.size})",
                actionLabel = "Ver agenda",
                onAction = { onNavigateSection(AdminSection.AGENDA) },
                emptyTitle = "Sin próximas clases programadas",
                emptySubtitle = "Usa 'Generar 14 días' o programa sesiones en Horarios.",
                isEmpty = upcomingClasses.isEmpty()
            ) {
                upcomingClasses.take(4).forEachIndexed { idx, sess ->
                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sess.groupName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${LimaTime.formatSpanishShortDate(sess.sessionDate)} · ${LimaTime.formatRange12h(sess.startMinutes.toInt(), sess.endMinutes.toInt())}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Prof. ${sess.coachName} · ${sess.facilityName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusBadge(sess.status, StatusScheduledBg, StatusScheduledFg)
                    }
                }
            }
        }

        // Últimos Anuncios Publicados & Inscripciones / Solicitudes
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 760.dp
                val announcementsFeed: @Composable (Modifier) -> Unit = { mod ->
                    DashboardFeedCard(
                        title = "Últimos Anuncios Publicados (${publishedAnnouncements.size})",
                        actionLabel = "Gestionar",
                        onAction = { onNavigateSection(AdminSection.COMMS) },
                        emptyTitle = "Sin anuncios publicados",
                        emptySubtitle = "Publica comunicados desde el módulo Avisos y Web.",
                        isEmpty = publishedAnnouncements.isEmpty(),
                        modifier = mod
                    ) {
                        publishedAnnouncements.take(3).forEachIndexed { idx, ann ->
                            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${ann.title} (v${ann.version})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(ann.body, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusBadge(
                                    if (ann.requiresAck) "OBLIGATORIO" else ann.priority,
                                    if (ann.requiresAck) StatusModifiedBg else StatusScheduledBg,
                                    if (ann.requiresAck) StatusModifiedFg else StatusScheduledFg
                                )
                            }
                        }
                    }
                }

                val requestsFeed: @Composable (Modifier) -> Unit = { mod ->
                    DashboardFeedCard(
                        title = "Inscripciones y Solicitudes (${enrollments.size + changeRequests.size})",
                        actionLabel = "Revisar",
                        onAction = onOpenEnrollments,
                        emptyTitle = "Sin inscripciones ni solicitudes",
                        emptySubtitle = "Las postulaciones y solicitudes docentes aparecerán aquí.",
                        isEmpty = enrollments.isEmpty() && changeRequests.isEmpty(),
                        modifier = mod
                    ) {
                        enrollments.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(3).forEachIndexed { idx, req ->
                            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Inscripción: ${req.nombres} ${req.apellidos}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${req.categoryName} · Tel: ${req.contactPhone}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusBadge(req.status, StatusInProgressBg, StatusInProgressFg)
                            }
                        }
                        if (changeRequests.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            changeRequests.take(2).forEach { cr ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Cambio Prof. ${cr.requestedByName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                        Text("${cr.proposedDate} · ${cr.reason}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    StatusBadge(cr.status, StatusModifiedBg, StatusModifiedFg)
                                }
                            }
                        }
                    }
                }

                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        announcementsFeed(Modifier.weight(1f))
                        requestsFeed(Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        announcementsFeed(Modifier.fillMaxWidth())
                        requestsFeed(Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // Últimas Actividades Administrativas (Auditoría real)
        item {
            DashboardFeedCard(
                title = "Últimas Actividades Administrativas",
                actionLabel = "Ver auditoría",
                onAction = { onNavigateSection(AdminSection.COMMS) },
                emptyTitle = "Sin movimientos en auditoría",
                emptySubtitle = "Cada cambio administrativo queda registrado con actor y fecha.",
                isEmpty = recentAuditLogs.isEmpty()
            ) {
                recentAuditLogs.take(5).forEachIndexed { idx, log ->
                    if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.History, contentDescription = null, tint = SportRed, modifier = Modifier.size(18.dp))
                            Column {
                                Text("${log.action} · ${log.entityType}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                if (log.newSummary.isNotBlank()) {
                                    Text(log.newSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    "${log.actorEmail.ifBlank { log.actorUid }} · ${LimaTime.formatTimestampPe(log.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        StatusBadge(log.outcome, StatusScheduledBg, StatusScheduledFg)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppStatusControlCard(
    settings: AcademySettings,
    whatsappConfigured: Boolean,
    onManageStatus: () -> Unit
) {
    val active = settings.maintenanceEnabled
    Surface(
        color = if (active) SportCharcoal else NavyDeep,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.5.dp, if (active) SportRed else GoldAccent.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (active) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (active) SportRed else Color(0xFF22C55E),
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            text = if (active) "MODO MANTENIMIENTO ACTIVO" else "APLICACIÓN EN LÍNEA (OPERATIVA)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = if (active) {
                                "Visitantes y alumnos ven la pantalla de mantenimiento; inscripciones en línea bloqueadas."
                            } else {
                                "Portal público, alumnos, profesores e inscripciones operando normalmente."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = if (active) SportRed else Color(0xFF16A34A),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (active) "MANTENIMIENTO" else "ACTIVA",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (active && !whatsappConfigured) {
                Surface(
                    color = StatusCancelledBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Aviso: El mantenimiento está activo pero aún no configuraste un número oficial de WhatsApp.",
                        color = StatusCancelledFg,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (settings.maintenanceUpdatedAt != null) {
                        "Último cambio: ${LimaTime.formatTimestampPe(settings.maintenanceUpdatedAt)} · ${settings.maintenanceUpdatedByName.ifBlank { "Admin" }}"
                    } else {
                        "Sin historial previo de cambios de mantenimiento"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onManageStatus,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) Color(0xFF16A34A) else SportRed,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(48.dp).testTag("control_manage_app_status_button")
                ) {
                    Text(if (active) "Gestionar / Desactivar" else "Configurar Estado", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DashboardFeedCard(
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
    emptyTitle: String,
    emptySubtitle: String,
    isEmpty: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onAction) {
                    Text(actionLabel, fontWeight = FontWeight.Bold, color = SportRed)
                }
            }
            if (isEmpty) {
                EmptyStateCard(title = emptyTitle, subtitle = emptySubtitle)
            } else {
                content()
            }
        }
    }
}
