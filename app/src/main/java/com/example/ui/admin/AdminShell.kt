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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Videocam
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import com.example.data.AppSettingsReadState
import com.example.model.AcademySettings
import com.example.model.ChangeRequestStatus
import com.example.model.ClassSession
import com.example.model.DeliveryStatus
import com.example.model.EnrollmentStatus
import com.example.model.FeeStatus
import com.example.model.StudentRequestStatus
import com.example.model.UiState
import com.example.security.SavedAccountRecord
import com.example.ui.components.CinematicBackdropIntensity
import com.example.ui.components.CinematicBackground
import com.example.ui.components.CinematicCrestBadge
import com.example.ui.components.CinematicDivider
import com.example.ui.components.DashboardEntranceMotion
import com.example.ui.components.ExpansionModuleKey
import com.example.ui.components.ExpansionModuleOverlayHost
import com.example.ui.components.NotificationCenterSection
import com.example.ui.components.NotificationPreferencesSection
import com.example.ui.components.ProfileAccountsSection
import com.example.ui.components.SalSuccessFeedbackBanner
import com.example.ui.components.cinematicNavBarColors
import com.example.notifications.PushDeepLinkTarget
import com.example.ui.publicsite.PublicMotionSpec
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyContainer
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportCharcoal
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel
import com.example.widget.TeacherWidgetAction
import kotlinx.coroutines.launch

enum class AdminSection(
    val label: String,
    val shortLabel: String,
    val icon: ImageVector,
    val testTag: String
) {
    CONTROL_GENERAL("Control General", "Control", Icons.Default.Dashboard, "admin_nav_control"),
    INSTITUTIONAL_DASHBOARD("Panel Ejecutivo KPI", "Ejecutivo", Icons.Default.Insights, "admin_nav_institutional"),
    AGENDA("Agenda Hoy/Mañana", "Agenda", Icons.Default.Today, "admin_nav_agenda"),
    SCHEDULES("Horarios y Clases", "Horarios", Icons.Default.CalendarMonth, "admin_nav_schedule"),
    CATALOG("Catálogo y Listas", "Catálogo", Icons.Default.Category, "admin_nav_catalog"),
    TOURNAMENTS("Torneos y Ligas", "Torneos", Icons.Default.SportsSoccer, "admin_nav_tournaments"),
    TEAM_MANAGEMENT("Alineaciones y Conv.", "Equipos", Icons.Default.Groups, "admin_nav_team_management"),
    QR_ATTENDANCE("Asistencia QR", "QR", Icons.Default.QrCode2, "admin_nav_qr"),
    FINANCE("Cuotas y Finanzas", "Finanzas", Icons.Default.Payments, "admin_nav_finance"),
    INVENTORY("Inventario Deportivo", "Inventario", Icons.Default.Inventory2, "admin_nav_inventory"),
    SPORTS_TOPS("SPORTS TOPS y Agenda", "Tops", Icons.Default.EmojiEvents, "admin_nav_tops"),
    ACHIEVEMENTS("Logros y Hall of Fame", "Logros", Icons.Default.MilitaryTech, "admin_nav_achievements"),
    CHALLENGES("Academy Challenge", "Retos", Icons.Default.Flag, "admin_nav_challenges"),
    SPORTS_TV("SPORTS TV", "TV", Icons.Default.LiveTv, "admin_nav_sports_tv"),
    QUICK_VIDEO_RECORD("Grabación rápida", "Grabar", Icons.Default.Videocam, "admin_nav_quick_record"),
    SEASON_ANALYTICS("Evolución y Temporadas", "Evolución", Icons.AutoMirrored.Filled.TrendingUp, "admin_nav_analytics"),
    SPORTS_AI("Asistente Deportivo IA", "IA", Icons.Default.AutoAwesome, "admin_nav_sports_ai"),
    GUARDIAN_LINKS("Padres y Tutores", "Tutores", Icons.Default.FamilyRestroom, "admin_nav_guardians"),
    REQUESTS_AND_DOCS("Solicitudes y Docs", "Solicitudes", Icons.Default.FolderShared, "admin_nav_requests_docs"),
    COMMS("Avisos y Sitio Web", "Avisos", Icons.Default.Campaign, "admin_nav_comms"),
    INSTITUTIONAL_CONTROL("Moderación y Reclamaciones", "Moderar", Icons.Default.Description, "admin_nav_institutional_control"),
    REPORTS_CENTER("Centro de Reportes", "Reportes", Icons.Default.Description, "admin_nav_reports_center"),
    INTERNAL_SEARCH("Buscador Interno", "Buscar", Icons.Default.Search, "admin_nav_internal_search"),
    ACTIVITY_FEED("Actividad Reciente", "Actividad", Icons.Default.DynamicFeed, "admin_nav_activity_feed"),
    MANAGEMENT("Gestión y Reportes", "Gestión", Icons.Default.People, "admin_nav_users"),
    APP_STATUS("Estado de la App", "Estado", Icons.Default.Build, "admin_nav_app_status"),
    PROFILE("Perfil y Cuentas", "Perfil", Icons.Default.AccountCircle, "admin_nav_profile")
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
    onSignOut: () -> Unit,
    savedAccounts: List<SavedAccountRecord> = emptyList(),
    onAddAccount: () -> Unit = {},
    onUseOtherAccount: () -> Unit = {},
    onSwitchAccount: (SavedAccountRecord) -> Unit = {},
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit = {},
    onClearAllSavedAccounts: () -> Unit = {},
    launchQuickRecordNonce: Int = 0,
    widgetLaunchAction: Pair<TeacherWidgetAction, Int>? = null,
    deepLinkTarget: PushDeepLinkTarget? = null,
    onConsumeDeepLink: () -> Unit = {},
    emailVerified: Boolean = false
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var selectedSection by rememberSaveable { mutableStateOf(AdminSection.CONTROL_GENERAL) }
    var lastHandledWidgetNonce by rememberSaveable { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(launchQuickRecordNonce) {
        if (launchQuickRecordNonce > 0) {
            selectedSection = AdminSection.QUICK_VIDEO_RECORD
        }
    }
    var sidebarExpanded by rememberSaveable { mutableStateOf(true) }
    var attendanceSession by remember { mutableStateOf<ClassSession?>(null) }
    var catalogSubTab by rememberSaveable { mutableIntStateOf(0) }
    var commsSubTab by rememberSaveable { mutableIntStateOf(0) }
    var managementSubTab by rememberSaveable { mutableIntStateOf(0) }
    var showNotificationsModal by rememberSaveable { mutableStateOf(false) }
    var notificationsModalTab by rememberSaveable { mutableIntStateOf(0) }

    androidx.compose.runtime.LaunchedEffect(deepLinkTarget) {
        val link = deepLinkTarget ?: return@LaunchedEffect
        when (link.targetTab.uppercase()) {
            "PAYMENTS" -> selectedSection = AdminSection.FINANCE
            "AGENDA", "TRAININGS" -> selectedSection = AdminSection.AGENDA
            "ANNOUNCEMENTS" -> {
                commsSubTab = 0
                selectedSection = AdminSection.COMMS
            }
            "TOURNAMENTS" -> selectedSection = AdminSection.TOURNAMENTS
            "CALL_UPS" -> selectedSection = AdminSection.TEAM_MANAGEMENT
            "SPORTS_TV" -> selectedSection = AdminSection.SPORTS_TV
            "ACHIEVEMENTS" -> selectedSection = AdminSection.ACHIEVEMENTS
            "RANKINGS", "PROGRESS" -> selectedSection = AdminSection.SPORTS_TOPS
            "NOTIFICATIONS" -> {
                notificationsModalTab = 0
                showNotificationsModal = true
            }
            else -> selectedSection = AdminSection.CONTROL_GENERAL
        }
        onConsumeDeepLink()
    }

    androidx.compose.runtime.LaunchedEffect(widgetLaunchAction) {
        val pending = widgetLaunchAction ?: return@LaunchedEffect
        if (pending.second <= lastHandledWidgetNonce) return@LaunchedEffect
        lastHandledWidgetNonce = pending.second
        when (pending.first) {
            TeacherWidgetAction.RECORD_VIDEO -> selectedSection = AdminSection.QUICK_VIDEO_RECORD
            TeacherWidgetAction.ATTENDANCE -> {
                catalogSubTab = 2
                selectedSection = AdminSection.CATALOG
            }
            TeacherWidgetAction.NEXT_SESSION -> selectedSection = AdminSection.AGENDA
            TeacherWidgetAction.TRAINING -> selectedSection = AdminSection.SCHEDULES
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val stateHolder = rememberSaveableStateHolder()

    val feedback by vm.feedbackBanner.collectAsStateWithLifecycle()
    val appSettingsReadState by vm.appSettingsReadState.collectAsStateWithLifecycle()
    val appSettingsState by vm.appSettingsState.collectAsStateWithLifecycle()
    val enrollmentsState by vm.enrollmentsState.collectAsStateWithLifecycle()
    val changeRequestsState by vm.changeRequestsState.collectAsStateWithLifecycle()
    val deliveriesState by vm.deliveriesState.collectAsStateWithLifecycle()
    val feesState by vm.expansion.studentFeesState.collectAsStateWithLifecycle()
    val studentRequestsState by vm.expansion.studentRequestsState.collectAsStateWithLifecycle()
    val userNotificationsState by vm.expansion.userNotificationsState.collectAsStateWithLifecycle()

    val isSettingsVerified = appSettingsReadState is AppSettingsReadState.Verified
    val isSettingsUnavailable = appSettingsReadState is AppSettingsReadState.Unavailable || appSettingsState is UiState.Error
    val settings = (appSettingsReadState as? AppSettingsReadState.Verified)?.settings
        ?: (appSettingsReadState as? AppSettingsReadState.Unavailable)?.publicConfig?.toSafePublicAcademySettings()
        ?: (appSettingsState as? UiState.Success)?.data
        ?: AcademySettings()
    val enrollments = (enrollmentsState as? UiState.Success)?.data ?: emptyList()
    val changeRequests = (changeRequestsState as? UiState.Success)?.data ?: emptyList()
    val deliveries = (deliveriesState as? UiState.Success)?.data ?: emptyList()
    val fees = (feesState as? UiState.Success)?.data ?: emptyList()
    val studentRequests = (studentRequestsState as? UiState.Success)?.data ?: emptyList()
    val userNotifications = (userNotificationsState as? UiState.Success)?.data ?: emptyList()
    val unreadNotificationsCount = remember(userNotifications) {
        userNotifications.distinctBy { it.dedupeKey.ifBlank { it.id } }.count { !it.isRead }
    }

    val newEnrollmentsCount = remember(enrollments) { enrollments.count { it.parsedStatus == EnrollmentStatus.NEW } }
    val pendingChangeRequests = remember(changeRequests) { changeRequests.count { it.status == ChangeRequestStatus.PENDING.name } }
    val pendingMandatoryCount = remember(deliveries) { deliveries.count { it.requiresAck && it.parsedStatus != DeliveryStatus.CONFIRMED } }
    val inReviewFeesCount = remember(fees) { fees.count { it.parsedStatus == FeeStatus.EN_REVISION } }
    val pendingStudentRequestsCount = remember(studentRequests) { studentRequests.count { it.parsedStatus == StudentRequestStatus.PENDING } }
    val whatsappStatus = remember(settings) { MaintenancePolicy.evaluateWhatsAppConfig(settings) }

    val alerts = remember(
        isSettingsVerified,
        isSettingsUnavailable,
        settings.maintenanceEnabled,
        whatsappStatus.isConfigured,
        newEnrollmentsCount,
        pendingChangeRequests,
        pendingMandatoryCount,
        inReviewFeesCount,
        pendingStudentRequestsCount
    ) {
        buildList {
            if (isSettingsUnavailable) {
                add(
                    AdminAlertItem(
                        title = "Configuración institucional no verificable",
                        subtitle = "appSettings/main no pudo leerse; los ajustes privados están protegidos. Reintenta en Estado de la App.",
                        isWarning = true,
                        targetSection = AdminSection.APP_STATUS
                    )
                )
            }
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
            if (!isSettingsUnavailable && isSettingsVerified && !whatsappStatus.isConfigured) {
                add(
                    AdminAlertItem(
                        title = "WhatsApp oficial sin configurar",
                        subtitle = "Configura el número en Estado de la App para inscripciones durante mantenimiento.",
                        isWarning = true,
                        targetSection = AdminSection.APP_STATUS
                    )
                )
            }
            if (inReviewFeesCount > 0) {
                add(
                    AdminAlertItem(
                        title = "$inReviewFeesCount comprobante(s) de pago en revisión",
                        subtitle = "Alumnos enviaron constancias esperando validación financiera.",
                        isWarning = false,
                        targetSection = AdminSection.FINANCE
                    )
                )
            }
            if (pendingStudentRequestsCount > 0) {
                add(
                    AdminAlertItem(
                        title = "$pendingStudentRequestsCount solicitud(es) de alumnos",
                        subtitle = "Justificaciones o consultas esperando respuesta.",
                        isWarning = false,
                        targetSection = AdminSection.REQUESTS_AND_DOCS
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
                        targetSection = AdminSection.REQUESTS_AND_DOCS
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

    BackHandler(enabled = drawerState.isOpen || selectedSection != AdminSection.CONTROL_GENERAL) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            selectedSection = AdminSection.CONTROL_GENERAL
        }
    }

    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp

        val mainScaffold: @Composable () -> Unit = {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    AdminTopHeader(
                        vm = vm,
                        currentSection = selectedSection,
                        maintenanceEnabled = settings.maintenanceEnabled,
                        alertCount = alerts.size + unreadNotificationsCount,
                        showMenuButton = !isWideScreen,
                        onOpenMenu = { scope.launch { drawerState.open() } },
                        onOpenAppStatus = { navigateTo(AdminSection.APP_STATUS) },
                        onOpenProfile = { navigateTo(AdminSection.PROFILE) },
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
                            AdminSection.FINANCE,
                            AdminSection.SPORTS_TOPS,
                            AdminSection.APP_STATUS
                        )
                        val navColors = cinematicNavBarColors()
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CinematicDivider()
                            NavigationBar(
                                containerColor = WelcomeAbyss.copy(alpha = 0.96f),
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
                                        label = { Text(sec.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        colors = navColors,
                                        modifier = Modifier.testTag(sec.testTag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding()
                ) {
                    val msg = feedback.orEmpty()
                    val isError = msg.contains("error", ignoreCase = true) ||
                        msg.contains("solo los administradores", ignoreCase = true) ||
                        msg.contains("rechaz", ignoreCase = true) ||
                        msg.contains("no autorizado", ignoreCase = true)
                    val isMaint = msg.contains("mantenimiento", ignoreCase = true) ||
                        msg.contains("sin conexión", ignoreCase = true)
                    SalSuccessFeedbackBanner(
                        message = feedback,
                        onDismiss = { vm.dismissFeedback() },
                        isError = isError,
                        isWarning = isMaint && !isError,
                        reducedMotion = reducedMotion,
                        modifier = Modifier
                            .padding(horizontal = if (feedback.isNullOrBlank()) 0.dp else 12.dp, vertical = if (feedback.isNullOrBlank()) 0.dp else 6.dp)
                            .testTag("admin_feedback_banner")
                    )

                    DashboardEntranceMotion(index = 0, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = selectedSection,
                            transitionSpec = {
                                val dur = PublicMotionSpec.resolveDuration(220, reducedMotion)
                                if (reducedMotion) {
                                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                } else {
                                    (fadeIn(tween(dur)) + slideInVertically(tween(dur)) { it / 32 }) togetherWith
                                        fadeOut(tween(140))
                                }
                            },
                            label = "admin_section_switch"
                        ) { section ->
                            stateHolder.SaveableStateProvider(key = section.name) {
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
                                    },
                                    onOpenNotifications = {
                                        notificationsModalTab = 0
                                        showNotificationsModal = true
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
                                AdminSection.FINANCE -> AdminFinanceScreen(vm = vm)
                                 AdminSection.INSTITUTIONAL_CONTROL -> AdminInstitutionalControlScreen(vm = vm, onBack = { navigateTo(AdminSection.CONTROL_GENERAL) })
                                AdminSection.SPORTS_TOPS -> AdminSportsTopsAndCalendarScreen(vm = vm)
                                AdminSection.REQUESTS_AND_DOCS -> AdminRequestsAndDocsScreen(vm = vm)
                                AdminSection.COMMS -> AdminCommsAndCmsScreen(
                                    vm = vm,
                                    initialTab = commsSubTab
                                )
                                AdminSection.MANAGEMENT -> AdminReportsAndUsersScreen(
                                    vm = vm,
                                    initialTab = managementSubTab,
                                    onOpenReportsCenter = { navigateTo(AdminSection.REPORTS_CENTER) }
                                )
                                AdminSection.APP_STATUS -> AdminAppStatusScreen(vm = vm)
                                AdminSection.PROFILE -> AdminProfileAndAccountsScreen(
                                    vm = vm,
                                    savedAccounts = savedAccounts,
                                    onAddAccount = onAddAccount,
                                    onUseOtherAccount = onUseOtherAccount,
                                    onSwitchAccount = onSwitchAccount,
                                    onRemoveSavedAccount = onRemoveSavedAccount,
                                    onClearAllSavedAccounts = onClearAllSavedAccounts,
                                    onSignOut = onSignOut,
                                    emailVerified = emailVerified
                                )
                                AdminSection.INSTITUTIONAL_DASHBOARD,
                                AdminSection.TOURNAMENTS,
                                AdminSection.TEAM_MANAGEMENT,
                                AdminSection.INVENTORY,
                                AdminSection.ACHIEVEMENTS,
                                AdminSection.CHALLENGES,
                                AdminSection.SPORTS_TV,
                                AdminSection.QUICK_VIDEO_RECORD,
                                AdminSection.SEASON_ANALYTICS,
                                AdminSection.QR_ATTENDANCE,
                                AdminSection.SPORTS_AI,
                                AdminSection.GUARDIAN_LINKS,
                                AdminSection.REPORTS_CENTER,
                                AdminSection.INTERNAL_SEARCH,
                                AdminSection.ACTIVITY_FEED -> {
                                    val key = when (section) {
                                        AdminSection.INSTITUTIONAL_DASHBOARD -> ExpansionModuleKey.INSTITUTIONAL_DASHBOARD
                                        AdminSection.TOURNAMENTS -> ExpansionModuleKey.TOURNAMENTS
                                        AdminSection.TEAM_MANAGEMENT -> ExpansionModuleKey.TEAM_MANAGEMENT
                                        AdminSection.INVENTORY -> ExpansionModuleKey.INVENTORY
                                        AdminSection.ACHIEVEMENTS -> ExpansionModuleKey.ACHIEVEMENTS
                                        AdminSection.CHALLENGES -> ExpansionModuleKey.CHALLENGES
                                        AdminSection.SPORTS_TV -> ExpansionModuleKey.SPORTS_TV
                                        AdminSection.QUICK_VIDEO_RECORD -> ExpansionModuleKey.QUICK_VIDEO_RECORD
                                        AdminSection.SEASON_ANALYTICS -> ExpansionModuleKey.SEASON_ANALYTICS
                                        AdminSection.QR_ATTENDANCE -> ExpansionModuleKey.QR_ATTENDANCE
                                        AdminSection.SPORTS_AI -> ExpansionModuleKey.SPORTS_AI
                                        AdminSection.REPORTS_CENTER -> ExpansionModuleKey.REPORTS_CENTER
                                        AdminSection.INTERNAL_SEARCH -> ExpansionModuleKey.INTERNAL_SEARCH
                                        AdminSection.ACTIVITY_FEED -> ExpansionModuleKey.ACTIVITY_FEED
                                        else -> ExpansionModuleKey.GUARDIAN_LINKS
                                    }
                                    ExpansionModuleOverlayHost(
                                        module = key,
                                        vm = vm,
                                        onNavigateModule = { next ->
                                            val target = when (next) {
                                                ExpansionModuleKey.INSTITUTIONAL_DASHBOARD -> AdminSection.INSTITUTIONAL_DASHBOARD
                                                ExpansionModuleKey.TOURNAMENTS -> AdminSection.TOURNAMENTS
                                                ExpansionModuleKey.TEAM_MANAGEMENT -> AdminSection.TEAM_MANAGEMENT
                                                ExpansionModuleKey.INVENTORY -> AdminSection.INVENTORY
                                                ExpansionModuleKey.ACHIEVEMENTS -> AdminSection.ACHIEVEMENTS
                                                ExpansionModuleKey.CHALLENGES -> AdminSection.CHALLENGES
                                                ExpansionModuleKey.SPORTS_TV -> AdminSection.SPORTS_TV
                                                ExpansionModuleKey.QUICK_VIDEO_RECORD -> AdminSection.QUICK_VIDEO_RECORD
                                                ExpansionModuleKey.SEASON_ANALYTICS -> AdminSection.SEASON_ANALYTICS
                                                ExpansionModuleKey.QR_ATTENDANCE -> AdminSection.QR_ATTENDANCE
                                                ExpansionModuleKey.SPORTS_AI -> AdminSection.SPORTS_AI
                                                ExpansionModuleKey.GUARDIAN_LINKS -> AdminSection.GUARDIAN_LINKS
                                                ExpansionModuleKey.REPORTS_CENTER -> AdminSection.REPORTS_CENTER
                                                ExpansionModuleKey.INTERNAL_SEARCH -> AdminSection.INTERNAL_SEARCH
                                                ExpansionModuleKey.ACTIVITY_FEED -> AdminSection.ACTIVITY_FEED
                                                ExpansionModuleKey.QR_CHECKIN -> AdminSection.QR_ATTENDANCE
                                            }
                                            navigateTo(target)
                                        },
                                        onBack = { navigateTo(AdminSection.CONTROL_GENERAL) }
                                    )
                                }
                            }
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
                    pendingManagementCount = pendingChangeRequests + pendingStudentRequestsCount,
                    pendingCommsCount = newEnrollmentsCount + inReviewFeesCount,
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
                        drawerContainerColor = WelcomeAbyss,
                        modifier = Modifier.width(292.dp)
                    ) {
                        AdminSidebarContent(
                            vm = vm,
                            selectedSection = selectedSection,
                            expanded = true,
                            maintenanceEnabled = settings.maintenanceEnabled,
                            pendingManagementCount = pendingChangeRequests + pendingStudentRequestsCount,
                            pendingCommsCount = newEnrollmentsCount + inReviewFeesCount,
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
                        Text("Notificaciones y Alertas", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showNotificationsModal = false }) { Text("Cerrar") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(
                        selected = notificationsModalTab == 0,
                        onClick = { notificationsModalTab = 0 },
                        label = { Text(if (unreadNotificationsCount > 0) "Bandeja ($unreadNotificationsCount)" else "Bandeja") },
                        modifier = Modifier.testTag("admin_modal_tab_inbox")
                    )
                    androidx.compose.material3.FilterChip(
                        selected = notificationsModalTab == 1,
                        onClick = { notificationsModalTab = 1 },
                        label = { Text("Alertas (${alerts.size})") },
                        modifier = Modifier.testTag("admin_modal_tab_alerts")
                    )
                }
                HorizontalDivider()
                if (notificationsModalTab == 0) {
                    NotificationCenterSection(
                        notifications = userNotifications,
                        onMarkRead = { vm.expansion.markNotificationRead(it) },
                        onMarkAllRead = { vm.expansion.markAllNotificationsRead() },
                        onOpenRelatedEntity = { notif ->
                            if (!notif.isRead) vm.expansion.markNotificationRead(notif.id)
                            showNotificationsModal = false
                            when (notif.targetTab.uppercase()) {
                                "PAYMENTS" -> navigateTo(AdminSection.FINANCE)
                                "AGENDA", "TRAININGS" -> navigateTo(AdminSection.AGENDA)
                                "TOURNAMENTS" -> navigateTo(AdminSection.TOURNAMENTS)
                                "CALL_UPS" -> navigateTo(AdminSection.TEAM_MANAGEMENT)
                                "SPORTS_TV" -> navigateTo(AdminSection.SPORTS_TV)
                                "ACHIEVEMENTS" -> navigateTo(AdminSection.ACHIEVEMENTS)
                                "RANKINGS", "PROGRESS" -> navigateTo(AdminSection.SPORTS_TOPS)
                                else -> {
                                    commsSubTab = 0
                                    navigateTo(AdminSection.COMMS)
                                }
                            }
                        }
                    )
                } else if (alerts.isEmpty()) {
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
                                color = if (alert.isWarning) StatusErrorBg else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, if (alert.isWarning) SportRed.copy(alpha = 0.65f) else SportOutline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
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
                                        color = if (alert.isWarning) StatusErrorFg else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        alert.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (alert.isWarning) StatusErrorFg.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant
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
    onOpenProfile: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    Surface(
        color = WelcomeAbyss.copy(alpha = 0.92f),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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

            CinematicCrestBadge(sizeDp = 36, glowEnabled = false)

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
                onClick = onOpenProfile,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_profile_shortcut")
            ) {
                Icon(Icons.Default.AccountCircle, contentDescription = "Perfil y cuentas", tint = GoldAccent)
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
        CinematicDivider()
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
        color = WelcomeAbyss,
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
                        CinematicCrestBadge(sizeDp = 38, glowEnabled = false)
                        Column {
                            Text("SPORTS ATHLETIC", style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.ExtraBold)
                            Text("ADMIN COMMAND", style = MaterialTheme.typography.labelSmall, color = WelcomeElectricCyan, fontWeight = FontWeight.Bold)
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
                    color = WelcomeMidnightNavy,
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
                        selected -> WelcomeElectricViolet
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

@Composable
private fun AdminProfileAndAccountsScreen(
    vm: AcademySessionViewModel,
    savedAccounts: List<SavedAccountRecord>,
    onAddAccount: () -> Unit,
    onUseOtherAccount: () -> Unit,
    onSwitchAccount: (SavedAccountRecord) -> Unit,
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit,
    onClearAllSavedAccounts: () -> Unit,
    onSignOut: () -> Unit,
    emailVerified: Boolean = false
) {
    val account = (vm.accountState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: vm.currentUser
    val prefs = (vm.preferencesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data
        ?: com.example.model.NotificationPreference(userId = account.userId)
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data
        ?: AcademySettings()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            color = NavyPrimary,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Perfil Administrativo", style = MaterialTheme.typography.titleLarge, color = GoldAccent, fontWeight = FontWeight.Bold)
                Text(account.fullName.ifBlank { account.email }, style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text("${account.email} · ${account.parsedRole.spanishLabel}", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.86f))
            }
        }

        NotificationPreferencesSection(
            prefs = prefs,
            settings = settings,
            onSavePreferences = { allowInternal, allowPush, allowEmail ->
                vm.savePreferences(allowInternal, allowPush, allowEmail)
            },
            pushSwitchTestTag = "admin_push_opt_in_switch"
        )

        ProfileAccountsSection(
            activeUser = account,
            savedAccounts = savedAccounts,
            onAddAccount = onAddAccount,
            onSwitchAccount = onSwitchAccount,
            onRemoveAccount = onRemoveSavedAccount,
            onSignOut = onSignOut,
            onClearAllAccounts = onClearAllSavedAccounts,
            onUseOtherAccount = onUseOtherAccount,
            emailVerified = emailVerified
        )
    }
}
