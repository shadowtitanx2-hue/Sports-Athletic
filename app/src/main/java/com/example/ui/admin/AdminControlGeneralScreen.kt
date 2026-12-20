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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.Payments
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
import com.example.data.AppSettingsReadState
import com.example.data.FinanceCalculators
import com.example.model.AcademySettings
import com.example.model.AccountStatus
import com.example.model.AttendanceStatus
import com.example.model.ChangeRequestStatus
import com.example.model.ClassSession
import com.example.model.EnrollmentStatus
import com.example.model.SessionStatus
import com.example.model.StudentRequestStatus
import com.example.model.UiState
import com.example.model.UserRole
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.VerifiedUser
import com.example.security.FeatureFlags
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LoadingSection
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalMetricTile
import com.example.ui.components.SalSemanticBadge
import com.example.ui.components.SalSemanticStatus
import com.example.ui.components.SalSkeletonList
import com.example.ui.components.StatusBadge
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.components.salHomeShowcaseItems
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportCharcoal
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.SportSurface
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusFinishedFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.LimaTime
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminControlGeneralScreen(
    vm: AcademySessionViewModel,
    onNavigateSection: (AdminSection) -> Unit,
    onOpenEnrollments: () -> Unit,
    onOpenUsers: () -> Unit,
    onOpenNotifications: () -> Unit = {}
) {
    val reducedMotion = rememberPrefersReducedMotion()

    val appSettingsReadState by vm.appSettingsReadState.collectAsStateWithLifecycle()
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
    val feesState by vm.expansion.studentFeesState.collectAsStateWithLifecycle()
    val studentRequestsState by vm.expansion.studentRequestsState.collectAsStateWithLifecycle()
    val topsState by vm.expansion.sportsTopsState.collectAsStateWithLifecycle()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val sportsTv = (vm.engagement.sportsTvState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val userNotifs = (vm.expansion.userNotificationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    val isSettingsUnavailable = appSettingsReadState is AppSettingsReadState.Unavailable || appSettingsState is UiState.Error
    val unavailableBannerDetail = (appSettingsReadState as? AppSettingsReadState.Unavailable)?.userMessage
        ?: (appSettingsState as? UiState.Error)?.message
    val settings = (appSettingsReadState as? AppSettingsReadState.Verified)?.settings
        ?: (appSettingsReadState as? AppSettingsReadState.Unavailable)?.publicConfig?.toSafePublicAcademySettings()
        ?: (appSettingsState as? UiState.Success)?.data
        ?: AcademySettings()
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
    val fees = (feesState as? UiState.Success)?.data ?: emptyList()
    val studentRequests = (studentRequestsState as? UiState.Success)?.data ?: emptyList()
    val tops = (topsState as? UiState.Success)?.data ?: emptyList()

    val today = remember { LimaTime.todayDateStr() }
    val financeMetrics = remember(fees, today) { FinanceCalculators.summarize(fees, today) }
    val pendingStudentReqsCount = remember(studentRequests) { studentRequests.count { it.parsedStatus == StudentRequestStatus.PENDING } }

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
    val pendingEnrollmentsCount = remember(enrollments) {
        enrollments.count {
            it.parsedStatus == EnrollmentStatus.NEW || it.parsedStatus == EnrollmentStatus.IN_REVIEW
        }
    }
    val pendingChangeRequestsCount = remember(changeRequests) {
        changeRequests.count { it.status == ChangeRequestStatus.PENDING.name }
    }
    val activeStudentsCount = remember(users) {
        users.count { it.parsedRole == UserRole.STUDENT && it.parsedStatus == AccountStatus.ACTIVE }
    }
    val adminsCount = remember(users) {
        users.count { it.parsedRole.isAdminAccess }
    }
    val todayAttendanceSummary = remember(attendance, today) {
        val todayRecords = attendance.filter { it.sessionDate == today }
        val present = todayRecords.count {
            it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE || it.parsedStatus == AttendanceStatus.EXCUSED
        }
        val pct = if (todayRecords.isEmpty()) 0 else (present * 100) / todayRecords.size
        Triple(todayRecords.size, present, pct)
    }
    val flagSnapshot = remember(settings.parentPortalEnabled) {
        FeatureFlags.snapshot(remoteParentPortalEnabled = settings.parentPortalEnabled)
    }
    val sortedRecentEnrollments = remember(enrollments) {
        enrollments.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(3)
    }
    val whatsappStatus = remember(settings) { MaintenancePolicy.evaluateWhatsAppConfig(settings) }

    val sessionStatusSlices = remember(sessions) {
        listOf(
            AdminChartSlice("Programadas", sessions.count { it.parsedStatus == SessionStatus.SCHEDULED }, Color(0xFF38BDF8)),
            AdminChartSlice("En curso", sessions.count { it.parsedStatus == SessionStatus.IN_PROGRESS }, Color(0xFF10B981)),
            AdminChartSlice("Modificadas", sessions.count { it.parsedStatus == SessionStatus.MODIFIED }, GoldAccent),
            AdminChartSlice("Canceladas", sessions.count { it.parsedStatus == SessionStatus.CANCELLED }, SportRed),
            AdminChartSlice("Finalizadas", sessions.count { it.parsedStatus == SessionStatus.FINISHED }, StatusFinishedFg)
        )
    }

    val attendanceBars = remember(attendance) {
        listOf(
            AdminChartSlice("Presentes", attendance.count { it.parsedStatus == AttendanceStatus.PRESENT }, Color(0xFF10B981)),
            AdminChartSlice("Tardanzas", attendance.count { it.parsedStatus == AttendanceStatus.LATE }, GoldAccent),
            AdminChartSlice("Justificados", attendance.count { it.parsedStatus == AttendanceStatus.EXCUSED }, Color(0xFF38BDF8)),
            AdminChartSlice("Ausentes", attendance.count { it.parsedStatus == AttendanceStatus.ABSENT }, SportRed)
        )
    }

    val isInitialLoading = appSettingsState is UiState.Loading && usersState is UiState.Loading && sessionsState is UiState.Loading
    val unreadNotifCount = remember(userNotifs) {
        userNotifs.distinctBy { it.dedupeKey.ifBlank { it.id } }.count { !it.isRead }
    }
    val adminShowcaseData = remember(
        announcements, tournaments, events, callUps, achievements, sessions, sportsTv, tops, unreadNotifCount, today, isInitialLoading
    ) {
        com.example.ui.components.SalHomeShowcaseData(
            heroSubtitle = "Centro de control institucional y panorama deportivo en tiempo real",
            unreadNotificationsCount = unreadNotifCount,
            isLoading = isInitialLoading,
            newsSlides = com.example.ui.components.buildSportsNewsSlides(
                announcements = announcements,
                tournaments = tournaments,
                events = events,
                callUps = callUps,
                achievements = achievements
            ),
            nextActivity = com.example.ui.components.selectNextActivitySummary(sessions, events, today),
            featuredPlayer = com.example.ui.components.selectFeaturedPlayerSummary(tops, achievements),
            sportsTvItems = sportsTv,
            rankings = com.example.ui.components.buildRankingsPreview(tops)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(salDarkBackgroundBrush()),
        contentAlignment = Alignment.TopCenter
    ) {
    LazyColumn(
        modifier = Modifier
            .fillMaxHeight()
            .widthIn(max = 1120.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        salHomeShowcaseItems(
            data = adminShowcaseData,
            reducedMotion = reducedMotion,
            onOpenNotifications = onOpenNotifications,
            onOpenNewsItem = { slide ->
                when (slide.targetTab) {
                    "TOURNAMENTS" -> onNavigateSection(AdminSection.TOURNAMENTS)
                    "CALL_UPS" -> onNavigateSection(AdminSection.TEAM_MANAGEMENT)
                    "ACHIEVEMENTS" -> onNavigateSection(AdminSection.ACHIEVEMENTS)
                    "AGENDA" -> onNavigateSection(AdminSection.AGENDA)
                    else -> onNavigateSection(AdminSection.COMMS)
                }
            },
            onOpenNextActivity = { onNavigateSection(AdminSection.AGENDA) },
            onOpenSportsTv = { onNavigateSection(AdminSection.SPORTS_TV) },
            onOpenFullRankings = { onNavigateSection(AdminSection.SPORTS_TOPS) },
            onOpenAchievements = { onNavigateSection(AdminSection.ACHIEVEMENTS) }
        )
        item(key = "app_status_card", contentType = "status_hero") {
            AppStatusControlCard(
                settings = settings,
                whatsappConfigured = whatsappStatus.isConfigured,
                isSettingsUnavailable = isSettingsUnavailable,
                unavailableMessage = unavailableBannerDetail,
                onRetrySettings = { vm.retryAppSettings() },
                onManageStatus = { onNavigateSection(AdminSection.APP_STATUS) }
            )
        }

        if (vm.isSuperAdmin) {
            item(key = "super_admin_governance", contentType = "role_card") {
                val enabledFlags = flagSnapshot.count { it.effectiveEnabled }
                SalDarkCard(
                    accentColor = GoldAccent.copy(alpha = 0.55f),
                    modifier = Modifier.testTag("super_admin_governance_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldAccent)
                            Text(
                                "Gobernanza Institucional",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = WelcomeTextPrimary
                            )
                        }
                        SalSemanticBadge(SalSemanticStatus.ACTIVE, label = "SUPER_ADMIN")
                    }
                    Text(
                        "Vista global de cuentas por rol, módulos activos y banderas experimentales bloqueadas por seguridad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WelcomeTextSecondary
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile("Admins", "$adminsCount", SportRed, Modifier.weight(1f), "${users.size} totales")
                        SalMetricTile("Banderas", "$enabledFlags/${flagSnapshot.size}", GoldAccent, Modifier.weight(1f), "Activas")
                        SalMetricTile("Asist. hoy", "${todayAttendanceSummary.third}%", StatusActiveFg, Modifier.weight(1f), "${todayAttendanceSummary.first} reg.")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        flagSnapshot.forEach { flag ->
                            SalSemanticBadge(
                                status = if (flag.effectiveEnabled) SalSemanticStatus.ACTIVE else SalSemanticStatus.LOCKED,
                                label = "${flag.labelEs}: ${if (flag.effectiveEnabled) "ON" else "OFF"}"
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = { onNavigateSection(AdminSection.INSTITUTIONAL_DASHBOARD) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Panel Ejecutivo")
                        }
                        OutlinedButton(onClick = onOpenUsers, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Usuarios y Roles")
                        }
                        OutlinedButton(onClick = { onNavigateSection(AdminSection.ACTIVITY_FEED) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Auditoría")
                        }
                    }
                }
            }
        } else {
            item(key = "admin_operational_focus", contentType = "role_card") {
                SalDarkCard(
                    accentColor = WelcomeElectricCyan.copy(alpha = 0.45f),
                    modifier = Modifier.testTag("admin_operational_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Operación Diaria",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = WelcomeTextPrimary
                        )
                        SalSemanticBadge(SalSemanticStatus.INFO, label = "Asist. hoy ${todayAttendanceSummary.third}%")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(onClick = { onNavigateSection(AdminSection.CATALOG) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.Category, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Grupos")
                        }
                        FilledTonalButton(onClick = { onNavigateSection(AdminSection.TOURNAMENTS) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.SportsSoccer, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Torneos")
                        }
                        FilledTonalButton(onClick = { onNavigateSection(AdminSection.INVENTORY) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Inventario")
                        }
                        FilledTonalButton(onClick = { onNavigateSection(AdminSection.QR_ATTENDANCE) }, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Asistencia QR")
                        }
                    }
                }
            }
        }

        if (isInitialLoading) {
            item(key = "initial_skeleton", contentType = "skeleton") {
                SalSkeletonList(count = 3, reducedMotion = reducedMotion)
            }
        }

        item(key = "section_header", contentType = "header") {
            AdminSectionHeader(
                eyebrow = if (vm.isSuperAdmin) "Centro Institucional · Firebase" else "Panel en tiempo real · Firebase",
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
                            subtitle = "$activeStudentsCount activos",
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
                                onClick = { onNavigateSection(AdminSection.REQUESTS_AND_DOCS) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        AdminStatCard(
                            title = "Cuotas Pagadas",
                            value = financeMetrics.paidCount,
                            subtitle = "S/ ${"%.2f".format(financeMetrics.totalCollectedPen)} recaudados",
                            icon = Icons.Default.Payments,
                            accentColor = Color(0xFF22C55E),
                            staggerIndex = 6,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f).testTag("kpi_finance_paid"),
                            onClick = { onNavigateSection(AdminSection.FINANCE) }
                        )
                        AdminStatCard(
                            title = "Pendientes / Venc.",
                            value = financeMetrics.pendingCount + financeMetrics.overdueCount + financeMetrics.inReviewCount,
                            subtitle = "${financeMetrics.inReviewCount} en revisión",
                            icon = Icons.Default.Warning,
                            accentColor = GoldAccent,
                            staggerIndex = 7,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f).testTag("kpi_finance_pending"),
                            onClick = { onNavigateSection(AdminSection.FINANCE) }
                        )
                        if (wide) {
                            AdminStatCard(
                                title = "Solicitudes y Tops",
                                value = pendingStudentReqsCount + pendingChangeRequestsCount,
                                subtitle = "${tops.size} atletas en TOPS",
                                icon = Icons.Default.EmojiEvents,
                                accentColor = Color(0xFF38BDF8),
                                staggerIndex = 8,
                                reducedMotion = reducedMotion,
                                modifier = Modifier.weight(1f).testTag("kpi_tops_requests"),
                                onClick = { onNavigateSection(AdminSection.SPORTS_TOPS) }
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
                            onClick = { onNavigateSection(AdminSection.FINANCE) },
                            modifier = Modifier.height(48.dp).testTag("quick_finance")
                        ) {
                            Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Finanzas")
                        }
                        OutlinedButton(
                            onClick = { onNavigateSection(AdminSection.SPORTS_TOPS) },
                            modifier = Modifier.height(48.dp).testTag("quick_sports_tops")
                        ) {
                            Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("SPORTS TOPS")
                        }
                        OutlinedButton(
                            onClick = { onNavigateSection(AdminSection.REQUESTS_AND_DOCS) },
                            modifier = Modifier.height(48.dp).testTag("quick_requests_docs")
                        ) {
                            Icon(Icons.Default.FolderShared, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Solicitudes/Docs")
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
                        SalSemanticBadge(SalSemanticStatus.INFO, label = sess.status)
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
                                SalSemanticBadge(
                                    status = if (ann.requiresAck) SalSemanticStatus.WARNING else SalSemanticStatus.INFO,
                                    label = if (ann.requiresAck) "OBLIGATORIO" else ann.priority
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
                        sortedRecentEnrollments.forEachIndexed { idx, req ->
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
                                SalSemanticBadge(SalSemanticStatus.ACTIVE, label = req.status)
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
                                    SalSemanticBadge(SalSemanticStatus.PENDING, label = cr.status)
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
                        SalSemanticBadge(
                            status = if (log.outcome.equals("ERROR", ignoreCase = true) || log.outcome.equals("DENIED", ignoreCase = true)) {
                                SalSemanticStatus.ERROR
                            } else {
                                SalSemanticStatus.COMPLETED
                            },
                            label = log.outcome
                        )
                    }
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
    isSettingsUnavailable: Boolean = false,
    unavailableMessage: String? = null,
    onRetrySettings: () -> Unit = {},
    onManageStatus: () -> Unit
) {
    val active = !isSettingsUnavailable && settings.maintenanceEnabled
    Surface(
        color = if (active || isSettingsUnavailable) SportCharcoal else NavyDeep,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.5.dp,
            when {
                isSettingsUnavailable -> GoldAccent.copy(alpha = 0.75f)
                active -> SportRed
                else -> GoldAccent.copy(alpha = 0.55f)
            }
        ),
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
                        imageVector = if (active || isSettingsUnavailable) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = when {
                            isSettingsUnavailable -> GoldAccent
                            active -> SportRed
                            else -> Color(0xFF22C55E)
                        },
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            text = when {
                                isSettingsUnavailable -> "CONFIGURACIÓN NO VERIFICABLE"
                                active -> "MODO MANTENIMIENTO ACTIVO"
                                else -> "APLICACIÓN EN LÍNEA (OPERATIVA)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = when {
                                isSettingsUnavailable -> unavailableMessage
                                    ?: "No se pudo confirmar appSettings/main desde Firestore. Los ajustes privados permanecen protegidos."
                                active ->
                                    "Visitantes y alumnos ven la pantalla de mantenimiento; inscripciones en línea bloqueadas."
                                else ->
                                    "Portal público, alumnos, profesores e inscripciones operando normalmente."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = when {
                        isSettingsUnavailable -> Color(0xFFD97706)
                        active -> SportRed
                        else -> Color(0xFF16A34A)
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = when {
                            isSettingsUnavailable -> "NO VERIFICABLE"
                            active -> "MANTENIMIENTO"
                            else -> "ACTIVA"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (!isSettingsUnavailable && active && !whatsappConfigured) {
                Surface(
                    color = StatusErrorBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SportRed.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Aviso: El mantenimiento está activo pero aún no configuraste un número oficial de WhatsApp.",
                        color = StatusErrorFg,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        isSettingsUnavailable -> "No se simula configuración ni se habilitan funciones protegidas."
                        settings.maintenanceUpdatedAt != null ->
                            "Último cambio: ${LimaTime.formatTimestampPe(settings.maintenanceUpdatedAt)} · ${settings.maintenanceUpdatedByName.ifBlank { "Admin" }}"
                        else -> "Sin historial previo de cambios de mantenimiento"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.weight(1f)
                )
                if (isSettingsUnavailable) {
                    OutlinedButton(
                        onClick = onRetrySettings,
                        modifier = Modifier.height(48.dp).testTag("control_retry_app_status_button")
                    ) {
                        Text("Reintentar", color = GoldAccent, fontWeight = FontWeight.Bold)
                    }
                }
                Button(
                    onClick = onManageStatus,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) Color(0xFF16A34A) else SportRed,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(48.dp).testTag("control_manage_app_status_button")
                ) {
                    Text(
                        when {
                            isSettingsUnavailable -> "Ver Diagnóstico"
                            active -> "Gestionar / Desactivar"
                            else -> "Configurar Estado"
                        },
                        fontWeight = FontWeight.Bold
                    )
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
        colors = CardDefaults.cardColors(containerColor = SportSurface),
        border = BorderStroke(1.dp, SportOutline),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onAction, modifier = Modifier.height(48.dp)) {
                    Text(actionLabel, fontWeight = FontWeight.Bold, color = GoldAccent)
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
