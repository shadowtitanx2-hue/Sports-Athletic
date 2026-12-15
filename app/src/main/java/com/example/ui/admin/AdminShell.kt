package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AcademySettings
import com.example.model.ChangeRequestStatus
import com.example.model.ClassSession
import com.example.model.DeliveryStatus
import com.example.model.EnrollmentStatus
import com.example.model.UiState
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.publicsite.PublicMotionSpec
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyContainer
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportCharcoal
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel
import kotlinx.coroutines.launch

enum class AdminSection(
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
    val testTag: String
) {
    CONTROL_GENERAL("Control General", "Control", Icons.Default.Dashboard, "admin_nav_control"),
    AGENDA("Agenda Hoy/Mañana", "Agenda", Icons.Default.Today, "admin_nav_agenda"),
    SCHEDULES("Horarios y Clases", "Horarios", Icons.Default.CalendarMonth, "admin_nav_schedule"),
    CATALOG("Catálogo y Listas", "Catálogo", Icons.Default.Category, "admin_nav_catalog"),
    COMMS("Avisos y Sitio Web", "Avisos", Icons.Default.Campaign, "admin_nav_comms"),
    MANAGEMENT("Gestión y Reportes", "Gestión", Icons.Default.People, "admin_nav_users"),
    APP_STATUS("Estado de la App", "Estado", Icons.Default.Build, "admin_nav_app_status")
}

private data class AdminAlertItem(
    val title: String,
    val subtitle: String,
    val isWarning: Boolean,
    val targetSection: AdminSection,
    val openEnrollments: Boolean = false
)

@Composable
fun AdminShell(
    vm: AcademySessionViewModel,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var selectedSection by remember { mutableStateOf(AdminSection.CONTROL_GENERAL) }
    var sidebarExpanded by remember { mutableStateOf(true) }
    var attendanceSession by remember { mutableStateOf<ClassSession?>(null) }
    var catalogSubTab by remember { mutableIntStateOf(0) }
    var commsSubTab by remember { mutableIntStateOf(0) }
    var managementSubTab by remember { mutableIntStateOf(0) }
    var showNotificationsModal by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val feedback by vm.feedbackBanner.collectAsStateWithLifecycle()
    val appSettingsState by vm.appSettingsState.collectAsStateWithLifecycle()
    val enrollmentsState by vm.enrollmentsState.collectAsStateWithLifecycle()
    val changeRequestsState by vm.changeRequestsState.collectAsStateWithLifecycle()
    val deliveriesState by vm.deliveriesState.collectAsStateWithLifecycle()

    val settings = (appSettingsState as? UiState.Success)?.data ?: AcademySettings()
    val enrollments = (enrollmentsState as? UiState.Success)?.data ?: emptyList()
    val changeRequests = (changeRequestsState as? UiState.Success)?.data ?: emptyList()
    val deliveries = (deliveriesState as? UiState.Success)?.data ?: emptyList()

    val newEnrollmentsCount = enrollments.count { it.parsedStatus == EnrollmentStatus.NEW }
    val pendingChangeRequests = changeRequests.count { it.status == ChangeRequestStatus.PENDING.name }
    val pendingMandatoryCount = deliveries.count { it.requiresAck && it.parsedStatus != DeliveryStatus.CONFIRMED }
    val whatsappStatus = remember(settings) { MaintenancePolicy.evaluateWhatsAppConfig(settings) }

    val alerts = remember(
        settings.maintenanceEnabled,
        whatsappStatus.isConfigured,
        newEnrollmentsCount,
        pendingChangeRequests,
        pendingMandatoryCount
    ) {
        buildList {
            if (settings.maintenanceEnabled) {
                add(
                    AdminAlertItem(
                        title = "Modo mantenimiento activo",
                        subtitle = "Visitantes y alumnos ven la pantalla de mantenimiento.",
                        isWarning = true,
                        targetSection = AdminSection.APP_STATUS
                    )
                )
            }
            if (!whatsappStatus.isConfigured) {
                add(
                    AdminAlertItem(
                        title = "WhatsApp oficial sin configurar",
                        subtitle = "Configura el número en Estado de la App para inscripciones durante mantenimiento.",
                        isWarning = true,
                        targetSection = AdminSection.APP_STATUS
                    )
                )
            }
            if (newEnrollmentsCount > 0) {
                add(
                    AdminAlertItem(
                        title = "$newEnrollmentsCount inscripción(es) nueva(s)",
                        subtitle = "Postulantes esperando revisión en Avisos e Inscripciones.",
                        isWarning = false,
                        targetSection = AdminSection.COMMS,
                        openEnrollments = true
                    )
                )
            }
            if (pendingChangeRequests > 0) {
                add(
                    AdminAlertItem(
                        title = "$pendingChangeRequests solicitud(es) de cambio de horario",
                        subtitle = "Profesores esperando aprobación administrativa.",
                        isWarning = false,
                        targetSection = AdminSection.MANAGEMENT
                    )
                )
            }
            if (pendingMandatoryCount > 0) {
                add(
                    AdminAlertItem(
                        title = "$pendingMandatoryCount lectura(s) obligatoria(s) pendiente(s)",
                        subtitle = "Seguimiento de comunicados de confirmación 5s.",
                        isWarning = false,
                        targetSection = AdminSection.COMMS
                    )
                )
            }
        }
    }

    val navigateTo: (AdminSection) -> Unit = { sec ->
        selectedSection = sec
        scope.launch {
            if (drawerState.isOpen) drawerState.close()
        }
    }

    BackHandler(enabled = selectedSection != AdminSection.CONTROL_GENERAL) {
        selectedSection = AdminSection.CONTROL_GENERAL
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp

        val mainScaffold: @Composable () -> Unit = {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    AdminTopHeader(
                        vm = vm,
                        currentSection = selectedSection,
                        maintenanceEnabled = settings.maintenanceEnabled,
                        alertCount = alerts.size,
                        showMenuButton = !isWideScreen,
                        onOpenMenu = { scope.launch { drawerState.open() } },
                        onOpenAppStatus = { navigateTo(AdminSection.APP_STATUS) },
                        onOpenNotifications = { showNotificationsModal = true },
                        onOpenPublicSite = onOpenPublicSite,
                        onSignOut = onSignOut
                    )
                },
                bottomBar = {
                    if (!isWideScreen) {
                        val compactTabs = listOf(
                            AdminSection.CONTROL_GENERAL,
                            AdminSection.AGENDA,
                            AdminSection.SCHEDULES,
                            AdminSection.MANAGEMENT,
                            AdminSection.APP_STATUS
                        )
                        NavigationBar(
                            containerColor = SportBlack,
                            contentColor = Color.White,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            compactTabs.forEach { sec ->
                                val selected = selectedSection == sec
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTo(sec) },
                                    icon = {
                                        if (sec == AdminSection.APP_STATUS && settings.maintenanceEnabled) {
                                            BadgedBox(badge = { Badge(containerColor = SportRed) }) {
                                                Icon(sec.icon, contentDescription = sec.label)
                                            }
                                        } else {
                                            Icon(sec.icon, contentDescription = sec.label)
                                        }
                                    },
                                    label = { Text(sec.shortLabel, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = GoldAccent,
                                        indicatorColor = SportRed,
                                        unselectedIconColor = Color.White.copy(alpha = 0.65f),
                                        unselectedTextColor = Color.White.copy(alpha = 0.65f)
                                    ),
                                    modifier = Modifier.testTag(sec.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    AnimatedVisibility(
                        visible = !feedback.isNullOrBlank(),
                        enter = expandVertically(tween(PublicMotionSpec.resolveDuration(220, reducedMotion))) + fadeIn(),
                        exit = shrinkVertically(tween(PublicMotionSpec.resolveDuration(160, reducedMotion))) + fadeOut()
                    ) {
                        val msg = feedback.orEmpty()
                        val isError = msg.contains("error", ignoreCase = true) ||
                            msg.contains("solo los administradores", ignoreCase = true) ||
                            msg.contains("rechaz", ignoreCase = true)
                        val isMaint = msg.contains("mantenimiento", ignoreCase = true)
                        val bg = when {
                            isError -> StatusCancelledBg
                            isMaint -> StatusModifiedBg
                            else -> StatusInProgressBg
                        }
                        val fg = when {
                            isError -> StatusCancelledFg
                            isMaint -> StatusModifiedFg
                            else -> StatusInProgressFg
                        }
                        val icon = when {
                            isError -> Icons.Default.ErrorOutline
                            isMaint -> Icons.Default.Warning
                            else -> Icons.Default.CheckCircle
                        }
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(0.dp),
                            modifier = Modifier.fillMaxWidth().testTag("admin_feedback_banner")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                                Text(msg, color = fg, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                OutlinedButton(onClick = { vm.dismissFeedback() }) { Text("OK") }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = selectedSection,
                            transitionSpec = {
                                val dur = PublicMotionSpec.resolveDuration(220, reducedMotion)
                                if (reducedMotion) {
                                    fadeIn(tween(80)) togetherWith fadeOut(tween(80))
                                } else {
                                    (fadeIn(tween(dur)) + slideInVertically(tween(dur)) { it / 32 }) togetherWith
                                        fadeOut(tween(140))
                                }
                            },
                            label = "admin_section_switch"
                        ) { section ->
                            when (section) {
                                AdminSection.CONTROL_GENERAL -> AdminControlGeneralScreen(
                                    vm = vm,
                                    onNavigateSection = { target ->
                                        if (target == AdminSection.COMMS) commsSubTab = 0
                                        navigateTo(target)
                                    },
                                    onOpenEnrollments = {
                                        commsSubTab = 2
                                        navigateTo(AdminSection.COMMS)
                                    },
                                    onOpenUsers = {
                                        managementSubTab = 1
                                        navigateTo(AdminSection.MANAGEMENT)
                                    }
                                )
                                AdminSection.AGENDA -> AdminAgendaScreen(
                                    vm = vm,
                                    onOpenAttendanceForSession = { sess ->
                                        attendanceSession = sess
                                        catalogSubTab = 2
                                        navigateTo(AdminSection.CATALOG)
                                    },
                                    onNavigateToCancel = { navigateTo(AdminSection.SCHEDULES) }
                                )
                                AdminSection.SCHEDULES -> AdminScheduleAndCancelScreen(vm = vm)
                                AdminSection.CATALOG -> AdminCatalogAndAttendanceScreen(
                                    vm = vm,
                                    preselectedSession = attendanceSession,
                                    initialTab = catalogSubTab
                                )
                                AdminSection.COMMS -> AdminCommsAndCmsScreen(
                                    vm = vm,
                                    initialTab = commsSubTab
                                )
                                AdminSection.MANAGEMENT -> AdminReportsAndUsersScreen(
                                    vm = vm,
                                    initialTab = managementSubTab
                                )
                                AdminSection.APP_STATUS -> AdminAppStatusScreen(vm = vm)
                            }
                        }
                    }
                }
            }
        }

        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                AdminSidebar(
                    vm = vm,
                    selectedSection = selectedSection,
                    expanded = sidebarExpanded,
                    maintenanceEnabled = settings.maintenanceEnabled,
                    pendingManagementCount = pendingChangeRequests,
                    pendingCommsCount = newEnrollmentsCount,
                    reducedMotion = reducedMotion,
                    onToggleExpand = { sidebarExpanded = !sidebarExpanded },
                    onSelectSection = { sec ->
                        if (sec == AdminSection.COMMS) commsSubTab = 0
                        if (sec == AdminSection.MANAGEMENT) managementSubTab = 0
                        navigateTo(sec)
                    },
                    onOpenPublicSite = onOpenPublicSite,
                    onSignOut = onSignOut
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    mainScaffold()
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = SportBlack,
                        modifier = Modifier.width(292.dp)
                    ) {
                        AdminSidebarContent(
                            vm = vm,
                            selectedSection = selectedSection,
                            expanded = true,
                            maintenanceEnabled = settings.maintenanceEnabled,
                            pendingManagementCount = pendingChangeRequests,
                            pendingCommsCount = newEnrollmentsCount,
                            onToggleExpand = null,
                            onSelectSection = { sec ->
                                if (sec == AdminSection.COMMS) commsSubTab = 0
                                if (sec == AdminSection.MANAGEMENT) managementSubTab = 0
                                navigateTo(sec)
                            },
                            onOpenPublicSite = {
                                scope.launch { drawerState.close() }
                                onOpenPublicSite()
                            },
                            onSignOut = {
                                scope.launch { drawerState.close() }
                                onSignOut()
                            }
                        )
                    }
                }
            ) {
                mainScaffold()
            }
        }
    }

    if (showNotificationsModal) {
        AdminAnimatedModal(
            onDismiss = { showNotificationsModal = false },
            reducedMotion = reducedMotion
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Notifications, contentDescription = null, tint = SportRed)
                        Text("Centro de Alertas Admin", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showNotificationsModal = false }) { Text("Cerrar") }
                }
                HorizontalDivider()
                if (alerts.isEmpty()) {
                    Text(
                        "Todo en orden. No hay alertas ni solicitudes pendientes en este momento.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        alerts.forEach { alert ->
                            Surface(
                                color = if (alert.isWarning) StatusCancelledBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (alert.isWarning) SportRed.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (alert.openEnrollments) commsSubTab = 2
                                        showNotificationsModal = false
                                        navigateTo(alert.targetSection)
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        alert.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (alert.isWarning) StatusCancelledFg else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        alert.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (alert.isWarning) StatusCancelledFg.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminTopHeader(
    vm: AcademySessionViewModel,
    currentSection: AdminSection,
    maintenanceEnabled: Boolean,
    alertCount: Int,
    showMenuButton: Boolean,
    onOpenMenu: () -> Unit,
    onOpenAppStatus: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    Surface(
        color = NavyDeep,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showMenuButton) {
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_drawer_button")
                ) {
                    Icon(Icons.Default.Menu, contentDescription = "Abrir menú lateral", tint = Color.White)
                }
            }

            OfficialCrestBadge(sizeDp = 34)

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = currentSection.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${vm.currentUser.parsedRole.spanishLabel} · ${vm.currentUser.fullName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                onClick = onOpenAppStatus,
                color = if (maintenanceEnabled) SportRed else Color(0xFF16A34A).copy(alpha = 0.22f),
                border = BorderStroke(1.dp, if (maintenanceEnabled) SportRed else Color(0xFF22C55E)),
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("admin_header_status_pill")
            ) {
                Text(
                    text = if (maintenanceEnabled) "MANTENIMIENTO" else "EN LÍNEA",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            IconButton(
                onClick = onOpenNotifications,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_notifications_button")
            ) {
                BadgedBox(
                    badge = {
                        if (alertCount > 0) {
                            Badge(containerColor = SportRed, contentColor = Color.White) {
                                Text(alertCount.toString())
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = "Alertas administrativas", tint = Color.White)
                }
            }

            IconButton(
                onClick = onOpenPublicSite,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_public_site_button")
            ) {
                Icon(Icons.Default.SportsBasketball, contentDescription = "Sitio público", tint = Color.White)
            }

            IconButton(
                onClick = onSignOut,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_signout_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Cerrar sesión", tint = GoldAccent)
            }
        }
    }
}

@Composable
private fun AdminSidebar(
    vm: AcademySessionViewModel,
    selectedSection: AdminSection,
    expanded: Boolean,
    maintenanceEnabled: Boolean,
    pendingManagementCount: Int,
    pendingCommsCount: Int,
    reducedMotion: Boolean,
    onToggleExpand: () -> Unit,
    onSelectSection: (AdminSection) -> Unit,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    val width by animateDpAsState(
        targetValue = if (expanded) 248.dp else 78.dp,
        animationSpec = tween(PublicMotionSpec.resolveDuration(240, reducedMotion)),
        label = "sidebar_width"
    )
    Surface(
        color = SportBlack,
        modifier = Modifier.width(width).fillMaxHeight()
    ) {
        AdminSidebarContent(
            vm = vm,
            selectedSection = selectedSection,
            expanded = expanded,
            maintenanceEnabled = maintenanceEnabled,
            pendingManagementCount = pendingManagementCount,
            pendingCommsCount = pendingCommsCount,
            onToggleExpand = onToggleExpand,
            onSelectSection = onSelectSection,
            onOpenPublicSite = onOpenPublicSite,
            onSignOut = onSignOut
        )
    }
}

@Composable
private fun AdminSidebarContent(
    vm: AcademySessionViewModel,
    selectedSection: AdminSection,
    expanded: Boolean,
    maintenanceEnabled: Boolean,
    pendingManagementCount: Int,
    pendingCommsCount: Int,
    onToggleExpand: (() -> Unit)?,
    onSelectSection: (AdminSection) -> Unit,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 10.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.SpaceBetween else Arrangement.Center
            ) {
                if (expanded) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OfficialCrestBadge(sizeDp = 36)
                        Column {
                            Text("SPORTS ATHLETIC", style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.ExtraBold)
                            Text("ADMIN COMMAND", style = MaterialTheme.typography.labelSmall, color = SportRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (onToggleExpand != null) {
                    IconButton(onClick = onToggleExpand, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(
                            if (expanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                            contentDescription = "Alternar barra lateral",
                            tint = GoldAccent
                        )
                    }
                }
            }

            if (expanded) {
                Surface(
                    color = NavyPrimary,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, NavyContainer),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(vm.currentUser.fullName, style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(vm.currentUser.parsedRole.spanishLabel, style = MaterialTheme.typography.labelSmall, color = GoldAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.12f), modifier = Modifier.padding(vertical = 4.dp))

            AdminSection.entries.forEach { sec ->
                val selected = selectedSection == sec
                val badgeCount = when (sec) {
                    AdminSection.COMMS -> pendingCommsCount
                    AdminSection.MANAGEMENT -> pendingManagementCount
                    else -> 0
                }
                val isMaintHighlight = sec == AdminSection.APP_STATUS && maintenanceEnabled

                Surface(
                    onClick = { onSelectSection(sec) },
                    color = when {
                        selected -> SportRed
                        isMaintHighlight -> SportCharcoal
                        else -> Color.Transparent
                    },
                    border = if (isMaintHighlight && !selected) BorderStroke(1.dp, SportRed.copy(alpha = 0.7f)) else null,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sidebar_${sec.testTag}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center
                    ) {
                        Icon(
                            sec.icon,
                            contentDescription = sec.label,
                            tint = if (selected) Color.White else if (isMaintHighlight) SportRed else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(20.dp)
                        )
                        if (expanded) {
                            Text(
                                text = sec.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (badgeCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (selected) Color.White else SportRed)
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        badgeCount.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) SportRed else Color.White
                                    )
                                }
                            } else if (isMaintHighlight) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(GoldAccent))
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            if (expanded) {
                OutlinedButton(
                    onClick = onOpenPublicSite,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.SportsBasketball, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sitio Público")
                }
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(containerColor = SportCharcoal, contentColor = GoldAccent),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Cerrar Sesión", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
