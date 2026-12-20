package com.example.ui.teacher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.example.ui.components.salHomeShowcaseItems
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.FinanceCalculators
import com.example.model.AccountStatus
import com.example.model.AnnouncementPriority
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.SessionStatus
import com.example.model.TargetAudience
import com.example.model.TrainingPlanStatus
import com.example.model.UiState
import com.example.security.SavedAccountRecord
import com.example.ui.components.ClassSessionCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.CinematicBackdropIntensity
import com.example.ui.components.CinematicBackground
import com.example.ui.components.CinematicCrestBadge
import com.example.ui.components.CinematicDivider
import com.example.ui.components.DashboardEntranceMotion
import com.example.ui.components.ExpansionModuleKey
import com.example.ui.components.ExpansionModuleOverlayHost
import com.example.ui.components.NotificationCenterSection
import com.example.ui.components.ProfileAccountsSection
import com.example.ui.components.SalAnimatedCounterText
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalErrorStateCard
import com.example.ui.components.SalModuleShortcut
import com.example.ui.components.SalModuleShortcutStrip
import com.example.ui.components.SalPrimaryButton
import com.example.ui.components.SalSecondaryButton
import com.example.ui.components.SalSectionTitleRow
import com.example.ui.components.SalSemanticBadge
import com.example.ui.components.SalSemanticStatus
import com.example.ui.components.SalSkeletonList
import com.example.ui.components.SalSuccessFeedbackBanner
import com.example.ui.components.StatusBadge
import com.example.ui.components.UnifiedCalendarSection
import com.example.ui.components.cinematicNavBarColors
import com.example.ui.components.cinematicNavRailColors
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.SportSurface
import com.example.ui.theme.SportSurfaceElevated
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusInfoFg
import com.example.ui.theme.StatusPendingFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.LimaTime
import com.example.util.SalErrorClassifier
import com.example.viewmodel.AcademySessionViewModel
import com.example.widget.QuickRecordWidgetProvider
import com.example.widget.TeacherWidgetAction

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeacherPortalScreen(
    vm: AcademySessionViewModel,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit,
    savedAccounts: List<SavedAccountRecord> = emptyList(),
    onAddAccount: () -> Unit = {},
    onUseOtherAccount: () -> Unit = {},
    onSwitchAccount: (SavedAccountRecord) -> Unit = {},
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit = {},
    onClearAllSavedAccounts: () -> Unit = {},
    initialTab: Int = 0,
    initialReportsSubTab: Int = 0,
    launchQuickRecordNonce: Int = 0,
    widgetLaunchAction: Pair<TeacherWidgetAction, Int>? = null
) {
    // 0=Inicio, 1=Agenda(Horarios/Planificación/Calendario), 2=Grupos(Asistencia/Grupos/Stats/Tops), 3=Desempeño(Eval/Incidencias), 4=Reportes(PDF/Avisos/Notif/Docs/Perfil)
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var lastAppliedInitialTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var groupsSubTab by rememberSaveable { mutableIntStateOf(0) }
    var reportsSubTab by rememberSaveable { mutableIntStateOf(initialReportsSubTab) }
    var lastAppliedReportsSubTab by rememberSaveable { mutableIntStateOf(initialReportsSubTab) }
    var attendanceSession by remember { mutableStateOf<ClassSession?>(null) }
    var showLiveSports by rememberSaveable { mutableStateOf(false) }
    var showTrainingPlanner by rememberSaveable { mutableStateOf(false) }
    var activeModule by rememberSaveable { mutableStateOf<ExpansionModuleKey?>(null) }
    var lastHandledQuickRecordNonce by rememberSaveable { mutableIntStateOf(0) }
    var lastHandledWidgetNonce by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(initialTab, initialReportsSubTab) {
        if (initialTab != lastAppliedInitialTab) {
            tab = initialTab
            lastAppliedInitialTab = initialTab
        }
        if (initialReportsSubTab != lastAppliedReportsSubTab) {
            reportsSubTab = initialReportsSubTab
            lastAppliedReportsSubTab = initialReportsSubTab
        }
    }
    LaunchedEffect(launchQuickRecordNonce) {
        if (launchQuickRecordNonce > 0 && launchQuickRecordNonce != lastHandledQuickRecordNonce) {
            lastHandledQuickRecordNonce = launchQuickRecordNonce
            showLiveSports = false
            showTrainingPlanner = false
            activeModule = ExpansionModuleKey.QUICK_VIDEO_RECORD
        }
    }
    LaunchedEffect(widgetLaunchAction) {
        val pending = widgetLaunchAction ?: return@LaunchedEffect
        val (action, nonce) = pending
        if (nonce <= 0 || nonce == lastHandledWidgetNonce) return@LaunchedEffect
        lastHandledWidgetNonce = nonce
        when (action) {
            TeacherWidgetAction.RECORD_VIDEO -> {
                showLiveSports = false
                showTrainingPlanner = false
                activeModule = ExpansionModuleKey.QUICK_VIDEO_RECORD
            }
            TeacherWidgetAction.ATTENDANCE -> {
                activeModule = null
                showLiveSports = false
                showTrainingPlanner = false
                groupsSubTab = 0
                tab = 2
            }
            TeacherWidgetAction.NEXT_SESSION -> {
                activeModule = null
                showLiveSports = false
                showTrainingPlanner = false
                tab = 1
            }
            TeacherWidgetAction.TRAINING -> {
                activeModule = null
                showLiveSports = false
                showTrainingPlanner = true
            }
        }
    }

    val stateHolder = rememberSaveableStateHolder()
    val reducedMotion = rememberPrefersReducedMotion()
    val feedback by vm.feedbackBanner.collectAsStateWithLifecycle()
    val notifications = (vm.expansion.userNotificationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val unreadNotifs = remember(notifications) { notifications.count { !it.isRead } }

    if (showLiveSports) {
        CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
            LiveSportsScreen(vm = vm, onClose = { showLiveSports = false })
        }
        return
    }
    if (showTrainingPlanner) {
        CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
            TrainingPlannerScreen(vm = vm, onClose = { showTrainingPlanner = false })
        }
        return
    }
    activeModule?.let { mod ->
        CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
            ExpansionModuleOverlayHost(
                module = mod,
                vm = vm,
                onNavigateModule = { activeModule = it },
                onBack = { activeModule = null }
            )
        }
        return
    }

    BackHandler(enabled = tab != 0) { tab = 0 }

    val activeTitle = when (tab) {
        0 -> "Inicio · Profesor"
        1 -> "Agenda y Horarios"
        2 -> "Grupos y Asistencia"
        3 -> "Progreso y Eval."
        else -> "Reportes y Avisos"
    }
    val navBarColors = cinematicNavBarColors()
    val navRailColors = cinematicNavRailColors()

    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 720.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (isWide) {
                NavigationRail(
                    containerColor = WelcomeAbyss.copy(alpha = 0.94f),
                    contentColor = Color.White,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    NavigationRailItem(selected = tab == 0, onClick = { tab = 0 }, colors = navRailColors, icon = { Icon(Icons.Default.Home, contentDescription = "Inicio") }, label = { Text("Inicio") })
                    NavigationRailItem(selected = tab == 1, onClick = { tab = 1 }, colors = navRailColors, icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Agenda") }, label = { Text("Agenda") })
                    NavigationRailItem(selected = tab == 2, onClick = { tab = 2 }, colors = navRailColors, icon = { Icon(Icons.Default.Groups, contentDescription = "Grupos") }, label = { Text("Grupos") })
                    NavigationRailItem(selected = tab == 3, onClick = { tab = 3 }, colors = navRailColors, icon = { Icon(Icons.Default.Assessment, contentDescription = "Desempeño") }, label = { Text("Progreso") })
                    NavigationRailItem(selected = tab == 4, onClick = { tab = 4 }, colors = navRailColors, icon = { Icon(Icons.Default.Campaign, contentDescription = "Reportes y Avisos") }, label = { Text("Reportes") })
                }
                Box(modifier = Modifier.fillMaxHeight().width(1.dp).background(SportOutline.copy(alpha = 0.55f)))
            }
            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = Color.Transparent,
                topBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = WelcomeAbyss.copy(alpha = 0.92f), titleContentColor = Color.White),
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CinematicCrestBadge(sizeDp = 36, glowEnabled = false)
                                    Column {
                                        Text(
                                            text = activeTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = GoldAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Prof. ${vm.currentUser.fullName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = WelcomeTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { showLiveSports = true },
                                    modifier = Modifier.testTag("teacher_live_sports_shortcut")
                                ) {
                                    Icon(Icons.Default.Sensors, contentDescription = "LIVE SPORTS", tint = WelcomeElectricCyan)
                                }
                                IconButton(
                                    onClick = { reportsSubTab = 2; tab = 4 },
                                    modifier = Modifier.testTag("teacher_notifications_button")
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (unreadNotifs > 0) {
                                                Badge(containerColor = SportRed, contentColor = Color.White) {
                                                    Text(if (unreadNotifs > 99) "99+" else unreadNotifs.toString())
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Notifications, contentDescription = "Notificaciones", tint = Color.White)
                                    }
                                }
                                IconButton(
                                    onClick = { reportsSubTab = 4; tab = 4 },
                                    modifier = Modifier.testTag("teacher_profile_shortcut")
                                ) {
                                    Icon(Icons.Default.AccountCircle, contentDescription = "Perfil y cuentas", tint = GoldAccent)
                                }
                                IconButton(onClick = onOpenPublicSite) {
                                    Icon(Icons.Default.SportsBasketball, contentDescription = "Sitio público", tint = Color.White)
                                }
                                IconButton(onClick = onSignOut, modifier = Modifier.testTag("teacher_signout_button")) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Cerrar sesión", tint = GoldAccent)
                                }
                            }
                        )
                        CinematicDivider()
                    }
                },
                bottomBar = {
                    if (!isWide) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CinematicDivider()
                            NavigationBar(
                                containerColor = WelcomeAbyss.copy(alpha = 0.96f),
                                contentColor = Color.White,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, colors = navBarColors, icon = { Icon(Icons.Default.Home, contentDescription = "Inicio") }, label = { Text("Inicio", maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, colors = navBarColors, icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Agenda") }, label = { Text("Agenda", maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, colors = navBarColors, icon = { Icon(Icons.Default.Groups, contentDescription = "Grupos") }, label = { Text("Grupos", maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, colors = navBarColors, icon = { Icon(Icons.Default.Assessment, contentDescription = "Desempeño") }, label = { Text("Progreso", maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                NavigationBarItem(selected = tab == 4, onClick = { tab = 4 }, colors = navBarColors, icon = { Icon(Icons.Default.Campaign, contentDescription = "Reportes y Avisos") }, label = { Text("Reportes", maxLines = 1, overflow = TextOverflow.Ellipsis) })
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
                    SalSuccessFeedbackBanner(
                        message = feedback,
                        onDismiss = { vm.dismissFeedback() },
                        reducedMotion = reducedMotion,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    DashboardEntranceMotion(index = 0, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            } else {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(130))
                            }
                        },
                        label = "teacher_tab_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { currentTab ->
                        stateHolder.SaveableStateProvider("teacher_tab_$currentTab") {
                            when (currentTab) {
                                0 -> TeacherHomeTab(
                                    vm = vm,
                                    onOpenLiveSports = { showLiveSports = true },
                                    onOpenTrainingPlanner = { showTrainingPlanner = true },
                                    onOpenModule = { activeModule = it },
                                    onOpenAgenda = { tab = 1 },
                                    onOpenAttendanceTab = {
                                        groupsSubTab = 0
                                        tab = 2
                                    },
                                    onTakeAttendance = { sess ->
                                        attendanceSession = sess
                                        groupsSubTab = 0
                                        tab = 2
                                    },
                                    onOpenNotifications = {
                                        reportsSubTab = 2
                                        tab = 4
                                    },
                                    onOpenAnnouncements = {
                                        reportsSubTab = 1
                                        tab = 4
                                    }
                                )
                                1 -> TeacherAgendaHubTab(vm, onOpenTrainingPlanner = { showTrainingPlanner = true })
                                2 -> TeacherGroupsHubTab(vm, attendanceSession, groupsSubTab) { groupsSubTab = it }
                                3 -> TeacherPerformanceHubTab(vm)
                                4 -> TeacherReportsHubTab(
                                    vm = vm,
                                    subTab = reportsSubTab,
                                    onSelectSubTab = { reportsSubTab = it },
                                    savedAccounts = savedAccounts,
                                    onAddAccount = onAddAccount,
                                    onUseOtherAccount = onUseOtherAccount,
                                    onSwitchAccount = onSwitchAccount,
                                    onRemoveSavedAccount = onRemoveSavedAccount,
                                    onClearAllSavedAccounts = onClearAllSavedAccounts,
                                    onSignOut = onSignOut,
                                    onOpenModule = { activeModule = it }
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
}

@Composable
private fun TeacherHomeTab(
    vm: AcademySessionViewModel,
    onOpenLiveSports: () -> Unit,
    onOpenTrainingPlanner: () -> Unit,
    onOpenModule: (ExpansionModuleKey) -> Unit = {},
    onOpenAgenda: () -> Unit = {},
    onOpenAttendanceTab: () -> Unit = {},
    onTakeAttendance: (ClassSession) -> Unit,
    onOpenNotifications: () -> Unit = {},
    onOpenAnnouncements: () -> Unit = {}
) {
    val context = LocalContext.current
    val reducedMotion = rememberPrefersReducedMotion()
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val announcementsState by vm.announcementsState.collectAsStateWithLifecycle()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val studentsState by vm.studentsState.collectAsStateWithLifecycle()
    val attendanceState by vm.attendanceState.collectAsStateWithLifecycle()
    val plansState by vm.expansion.trainingPlansState.collectAsStateWithLifecycle()
    val evalsState by vm.expansion.evaluationsState.collectAsStateWithLifecycle()
    val callUpsState by vm.competition.callUpsState.collectAsStateWithLifecycle()
    val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val sportsTvState by vm.engagement.sportsTvState.collectAsStateWithLifecycle()
    val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val sportsTops = (vm.expansion.sportsTopsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val notifications = (vm.expansion.userNotificationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var runnerSession by remember { mutableStateOf<ClassSession?>(null) }
    val today = remember { LimaTime.todayDateStr() }
    val tomorrow = remember { LimaTime.tomorrowDateStr() }

    val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val announcements = (announcementsState as? UiState.Success)?.data ?: emptyList()
    val groups = (groupsState as? UiState.Success)?.data ?: emptyList()
    val students = (studentsState as? UiState.Success)?.data ?: emptyList()
    val attendance = (attendanceState as? UiState.Success)?.data ?: emptyList()
    val plans = (plansState as? UiState.Success)?.data ?: emptyList()
    val evals = (evalsState as? UiState.Success)?.data ?: emptyList()
    val callUps = (callUpsState as? UiState.Success)?.data ?: emptyList()
    val sportsTv = (sportsTvState as? UiState.Success)?.data ?: emptyList()

    val upcoming = remember(sessions, today, tomorrow) {
        sessions.filter { it.sessionDate == today || it.sessionDate == tomorrow }
            .sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
    }
    val nextUpcoming = remember(sessions, today) {
        sessions.filter {
            it.sessionDate >= today &&
                it.parsedStatus != SessionStatus.CANCELLED &&
                it.parsedStatus != SessionStatus.FINISHED
        }.sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes })
            .firstOrNull()
    }
    // Privacy-safe time-only hint (zero student/group/venue names) pushed to the Android widget.
    val nextWidgetHint = remember(nextUpcoming, today, tomorrow) {
        val sess = nextUpcoming ?: return@remember ""
        val range = LimaTime.formatRange12h(sess.startMinutes.toInt(), sess.endMinutes.toInt())
        when (sess.sessionDate) {
            today -> "Hoy · $range"
            tomorrow -> "Mañana · $range"
            else -> "Próx. · ${LimaTime.formatSpanishShortDate(sess.sessionDate)} ${LimaTime.formatMinutes12h(sess.startMinutes.toInt())}"
        }
    }
    LaunchedEffect(nextWidgetHint) {
        QuickRecordWidgetProvider.updateNextSessionHint(context, nextWidgetHint)
    }

    val activePlansCount = remember(plans) {
        plans.count { !it.isTemplate && it.parsedStatus == TrainingPlanStatus.ACTIVE }
    }
    val activeStudentsCount = remember(students) {
        students.count { it.status == AccountStatus.ACTIVE.name }
    }
    val pendingSessionsCount = remember(sessions, today) {
        sessions.count {
            it.sessionDate >= today &&
                it.parsedStatus != SessionStatus.CANCELLED &&
                it.parsedStatus != SessionStatus.FINISHED
        }
    }
    val attendancePct = remember(attendance) {
        if (attendance.isEmpty()) 0 else {
            val attended = attendance.count {
                it.parsedStatus == AttendanceStatus.PRESENT ||
                    it.parsedStatus == AttendanceStatus.LATE ||
                    it.parsedStatus == AttendanceStatus.EXCUSED
            }
            (attended * 100) / attendance.size
        }
    }
    val activeCallUpsCount = remember(callUps) {
        callUps.count { it.parsedStatus != com.example.model.CallUpStatus.CANCELLED }
    }
    val pendingEvalsCount = remember(evals, students, today) {
        val currentMonthPrefix = today.take(7)
        val evaluatedUidsThisMonth = evals
            .filter { it.evaluationDate.startsWith(currentMonthPrefix) }
            .map { it.studentUid }
            .toSet()
        students.count {
            it.status == AccountStatus.ACTIVE.name &&
                it.userId.isNotBlank() &&
                it.userId !in evaluatedUidsThisMonth
        }
    }
    val recentAnnouncements = remember(announcements) { announcements.take(5) }
    val unreadNotifCount = remember(notifications) {
        notifications.distinctBy { it.dedupeKey.ifBlank { it.id } }.count { !it.isRead }
    }
    val showcaseData = remember(
        announcements, tournaments, events, callUps, achievements, sessions, sportsTv, sportsTops, unreadNotifCount, today, sessionsState
    ) {
        com.example.ui.components.SalHomeShowcaseData(
            heroSubtitle = "Panel docente: planificación, convocatorias y seguimiento deportivo",
            unreadNotificationsCount = unreadNotifCount,
            isLoading = sessionsState is UiState.Loading && announcementsState is UiState.Loading,
            newsSlides = com.example.ui.components.buildSportsNewsSlides(
                announcements = announcements,
                tournaments = tournaments,
                events = events,
                callUps = callUps,
                achievements = achievements
            ),
            nextActivity = com.example.ui.components.selectNextActivitySummary(sessions, events, today),
            featuredPlayer = com.example.ui.components.selectFeaturedPlayerSummary(sportsTops, achievements),
            sportsTvItems = sportsTv,
            rankings = com.example.ui.components.buildRankingsPreview(sportsTops)
        )
    }

    Box(
        modifier = Modifier.fillMaxSize().background(salDarkBackgroundBrush()),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxHeight().fillMaxWidth().widthIn(max = 1040.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            salHomeShowcaseItems(
                data = showcaseData,
                reducedMotion = reducedMotion,
                onOpenNotifications = onOpenNotifications,
                onOpenNewsItem = { slide ->
                    when (slide.targetTab) {
                        "TOURNAMENTS" -> onOpenModule(ExpansionModuleKey.TOURNAMENTS)
                        "CALL_UPS" -> onOpenModule(ExpansionModuleKey.TEAM_MANAGEMENT)
                        "ACHIEVEMENTS" -> onOpenModule(ExpansionModuleKey.ACHIEVEMENTS)
                        "AGENDA" -> onOpenAgenda()
                        else -> onOpenAnnouncements()
                    }
                },
                onOpenNextActivity = onOpenAgenda,
                onOpenSportsTv = { onOpenModule(ExpansionModuleKey.SPORTS_TV) },
                onOpenFullRankings = { onOpenModule(ExpansionModuleKey.SEASON_ANALYTICS) },
                onOpenAchievements = { onOpenModule(ExpansionModuleKey.ACHIEVEMENTS) }
            )
            item(key = "teacher_hero", contentType = "hero") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(listOf(NavyDeep, SportSurface)))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "JORNADA DOCENTE",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                            SalSemanticBadge(
                                status = if (nextUpcoming != null) SalSemanticStatus.ACTIVE else SalSemanticStatus.INFO,
                                label = if (nextUpcoming != null) {
                                    nextWidgetHint.ifBlank { "Sesión activa" }
                                } else {
                                    "Sin sesiones pendientes"
                                }
                            )
                        }
                        Text(
                            text = "Entrenamientos de Hoy y Mañana",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = WelcomeTextPrimary
                        )
                        Text(
                            text = "Hora oficial: ${LimaTime.ZONE_ID} · ${groups.size} grupo(s) asignados · ${upcoming.size} sesión(es) en agenda",
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextSecondary
                        )
                    }
                }
            }
            item(key = "teacher_court_actions", contentType = "quick_actions") {
                SalDarkCard(
                    modifier = Modifier.testTag("teacher_quick_court_actions"),
                    accentColor = SportRed.copy(alpha = 0.55f),
                    containerColor = SportSurface
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Accesos rápidos de cancha",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = WelcomeTextPrimary
                            )
                            Text(
                                text = "Atajos directos en la app (también disponibles en el widget docente).",
                                style = MaterialTheme.typography.bodySmall,
                                color = WelcomeTextSecondary
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SalPrimaryButton(
                            text = "Grabar vídeo",
                            onClick = { onOpenModule(ExpansionModuleKey.QUICK_VIDEO_RECORD) },
                            icon = Icons.Default.Videocam,
                            useRedAccent = true,
                            testTag = "teacher_court_record_btn",
                            modifier = Modifier.weight(1f)
                        )
                        SalSecondaryButton(
                            text = "Asistencia",
                            onClick = onOpenAttendanceTab,
                            icon = Icons.AutoMirrored.Filled.FactCheck,
                            testTag = "teacher_court_attendance_btn",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SalSecondaryButton(
                            text = "Próx. sesión",
                            onClick = onOpenAgenda,
                            icon = Icons.Default.Schedule,
                            testTag = "teacher_court_next_session_btn",
                            modifier = Modifier.weight(1f)
                        )
                        SalSecondaryButton(
                            text = "Planificador",
                            onClick = onOpenTrainingPlanner,
                            icon = Icons.Default.FitnessCenter,
                            testTag = "teacher_court_planner_btn",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    TextButton(
                        onClick = {
                            val requested = QuickRecordWidgetProvider.requestPinWidget(context)
                            if (requested) {
                                vm.reportActionMessage("Solicitud enviada. Confirma en tu pantalla de inicio para fijar el widget docente.")
                            } else {
                                vm.reportActionMessage("Tu lanzador o versión de Android no admite fijar el widget automáticamente. Usa estos accesos rápidos o agrégalo desde el menú de widgets.")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("teacher_pin_widget_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddToHomeScreen,
                            contentDescription = null,
                            tint = GoldAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Fijar widget en inicio",
                            color = GoldAccent,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            item(key = "teacher_live_sports", contentType = "feature_card") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SportSurface),
                    border = BorderStroke(1.dp, WelcomeElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("teacher_home_live_sports_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = WelcomeElectricCyan.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                Icons.Default.Sensors,
                                contentDescription = null,
                                tint = WelcomeElectricCyan,
                                modifier = Modifier.padding(10.dp).size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("LIVE SPORTS · IA", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = WelcomeTextPrimary)
                            Text(
                                "Estadísticas en vivo y TOP provisional con aprobación del profesor.",
                                style = MaterialTheme.typography.bodySmall,
                                color = WelcomeTextSecondary
                            )
                        }
                        Button(
                            onClick = onOpenLiveSports,
                            colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("teacher_open_live_sports_button")
                        ) {
                            Text("Abrir", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            item(key = "teacher_shortcuts", contentType = "shortcuts") {
                val shortcuts = remember {
                    listOf(
                        SalModuleShortcut(ExpansionModuleKey.QR_ATTENDANCE, "Asistencia QR", "Código temporal", Icons.Default.QrCode2, WelcomeElectricCyan, "teacher_open_qr_button"),
                        SalModuleShortcut(ExpansionModuleKey.SPORTS_AI, "Asistente IA", "Borradores docentes", Icons.Default.AutoAwesome, com.example.ui.theme.WelcomeVioletGlow, "teacher_open_ai_button"),
                        SalModuleShortcut(ExpansionModuleKey.TEAM_MANAGEMENT, "Alineaciones", "Convocatorias", Icons.Default.Groups, GoldAccent, "teacher_open_team_button"),
                        SalModuleShortcut(ExpansionModuleKey.TOURNAMENTS, "Torneos", "Fixtures y actas", Icons.Default.SportsSoccer, WelcomeElectricCyan, "teacher_open_tournaments_button"),
                        SalModuleShortcut(ExpansionModuleKey.SEASON_ANALYTICS, "Evolución", "Temporadas", Icons.AutoMirrored.Filled.TrendingUp, com.example.ui.theme.WelcomeVioletGlow, "teacher_open_analytics_button"),
                        SalModuleShortcut(ExpansionModuleKey.ACHIEVEMENTS, "Logros / HOF", "Proponer medallas", Icons.Default.MilitaryTech, GoldAccent, "teacher_open_achievements_button"),
                        SalModuleShortcut(ExpansionModuleKey.CHALLENGES, "Retos", "Academy Challenge", Icons.Default.Flag, WelcomeElectricCyan, "teacher_open_challenges_button"),
                        SalModuleShortcut(ExpansionModuleKey.SPORTS_TV, "SPORTS TV", "Resúmenes", Icons.Default.LiveTv, com.example.ui.theme.WelcomeVioletGlow, "teacher_open_sports_tv_button"),
                        SalModuleShortcut(ExpansionModuleKey.QUICK_VIDEO_RECORD, "Grabar vídeo", "Clip rápido local", Icons.Default.Videocam, GoldAccent, "teacher_open_quick_record_button"),
                        SalModuleShortcut(ExpansionModuleKey.REPORTS_CENTER, "Reportes", "PDF, CSV y XLSX", Icons.Default.Description, WelcomeElectricCyan, "teacher_open_reports_button"),
                        SalModuleShortcut(ExpansionModuleKey.INTERNAL_SEARCH, "Buscador", "Búsqueda interna", Icons.Default.Search, com.example.ui.theme.WelcomeVioletGlow, "teacher_open_search_button"),
                        SalModuleShortcut(ExpansionModuleKey.ACTIVITY_FEED, "Actividad", "Novedades", Icons.Default.DynamicFeed, GoldAccent, "teacher_open_activity_button")
                    )
                }
                SalModuleShortcutStrip(
                    heading = "Módulos Deportivos",
                    items = shortcuts,
                    onSelect = onOpenModule
                )
            }
            item(key = "teacher_training_planner", contentType = "feature_card") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SportSurface),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("teacher_home_training_planner_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = GoldAccent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                Icons.Default.FitnessCenter,
                                contentDescription = null,
                                tint = GoldAccent,
                                modifier = Modifier.padding(10.dp).size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.training_planner_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = WelcomeTextPrimary
                            )
                            Text(
                                stringResource(R.string.training_planner_home_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = WelcomeTextSecondary
                            )
                        }
                        Button(
                            onClick = onOpenTrainingPlanner,
                            colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = SportBlack),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("teacher_open_training_planner_button")
                        ) {
                            Text("Abrir", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            item(key = "teacher_kpi_grid", contentType = "kpis") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().testTag("teacher_home_kpi_grid")
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TeacherQuickKpiTile("Grupos asignados", groups.size, GoldAccent, reducedMotion, Modifier.weight(1f))
                        TeacherQuickKpiTile("Estudiantes", activeStudentsCount, StatusActiveFg, reducedMotion, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TeacherQuickKpiTile(
                            label = "Asistencia (${attendance.size})",
                            value = attendancePct,
                            accent = WelcomeElectricCyan,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f),
                            suffix = "%"
                        )
                        TeacherQuickKpiTile("Próx. sesiones", pendingSessionsCount, StatusInfoFg, reducedMotion, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TeacherQuickKpiTile("Convocatorias", activeCallUpsCount, GoldAccent, reducedMotion, Modifier.weight(1f))
                        TeacherQuickKpiTile("Vídeos / TV", sportsTv.size, WelcomeElectricCyan, reducedMotion, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TeacherQuickKpiTile("Planes activos", activePlansCount, StatusActiveFg, reducedMotion, Modifier.weight(1f))
                        TeacherQuickKpiTile(
                            label = "Eval. pend. mes",
                            value = pendingEvalsCount,
                            accent = if (pendingEvalsCount > 0) StatusPendingFg else SportOutline,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            when (val state = sessionsState) {
                is UiState.Loading -> {
                    item(key = "teacher_sessions_loading", contentType = "skeleton") {
                        SalSkeletonList(count = 3, reducedMotion = reducedMotion)
                    }
                }
                is UiState.Error -> {
                    item(key = "teacher_sessions_error", contentType = "error") {
                        SalErrorStateCard(
                            error = SalErrorClassifier.classify(state.message, subject = "tus sesiones")
                        )
                    }
                }
                is UiState.Success -> {
                    if (upcoming.isEmpty()) {
                        item(key = "teacher_sessions_empty", contentType = "empty") {
                            EmptyStateCard(
                                "Sin clases asignadas hoy ni mañana",
                                "Revisa la pestaña Agenda para ver tus próximas fechas."
                            )
                        }
                    } else {
                        items(upcoming, key = { it.id }, contentType = { "session" }) { sess ->
                            ClassSessionCard(
                                session = sess,
                                actions = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        SalSecondaryButton(
                                            text = "Gestionar",
                                            onClick = { runnerSession = sess },
                                            testTag = "teacher_manage_session_${sess.id}",
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (sess.parsedStatus != SessionStatus.CANCELLED) {
                                            SalPrimaryButton(
                                                text = "Asistencia",
                                                onClick = { onTakeAttendance(sess) },
                                                useRedAccent = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
            item(key = "teacher_announcements_header", contentType = "section_header") {
                SalSectionTitleRow(
                    title = "Comunicados Recientes",
                    eyebrow = "Institucional"
                )
            }
            if (recentAnnouncements.isEmpty()) {
                item(key = "teacher_announcements_empty", contentType = "empty") {
                    Text("Sin comunicados vigentes.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                items(recentAnnouncements, key = { it.id }, contentType = { "announcement" }) { ann ->
                    SalDarkCard(accentColor = SportOutline) {
                        Text(
                            text = "${ann.title} (v${ann.version})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = WelcomeTextPrimary
                        )
                        Text(
                            text = ann.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = WelcomeTextSecondary
                        )
                    }
                }
            }
        }
    }

    runnerSession?.let { activeSess ->
        val matchingPlan = remember(plans, activeSess.groupId, activeSess.sessionDate) {
            plans.firstOrNull { !it.isTemplate && it.groupId == activeSess.groupId && it.planDate == activeSess.sessionDate }
                ?: plans.filter { !it.isTemplate && it.groupId == activeSess.groupId && it.parsedStatus == TrainingPlanStatus.ACTIVE }
                    .maxByOrNull { it.planDate }
        }
        TeacherSessionRunnerDialog(
            session = activeSess,
            students = students,
            matchingPlan = matchingPlan,
            isAdmin = vm.currentUser.parsedRole.isAdminAccess,
            onDismiss = { runnerSession = null },
            onOpenAttendance = { onTakeAttendance(activeSess) },
            onUpdateStatus = { newStatus, updatedNotes, cancelReason ->
                vm.updateSessionStatus(activeSess, newStatus, updatedNotes, cancelReason) {
                    runnerSession = null
                }
            },
            onReschedule = { newDate, startMin, endMin, reason ->
                vm.rescheduleSession(activeSess, newDate, startMin, endMin, reason) {
                    runnerSession = null
                }
            }
        )
    }
}

@Composable
private fun TeacherQuickKpiTile(
    label: String,
    value: Int,
    accent: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    suffix: String = ""
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SportSurfaceElevated),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 3.dp)
                    .background(accent, RoundedCornerShape(2.dp))
            )
            SalAnimatedCounterText(
                targetValue = value,
                style = MaterialTheme.typography.titleLarge,
                color = WelcomeTextPrimary,
                fontWeight = FontWeight.ExtraBold,
                suffix = suffix,
                reducedMotion = reducedMotion
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = WelcomeTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TeacherAgendaHubTab(
    vm: AcademySessionViewModel,
    onOpenTrainingPlanner: () -> Unit = {}
) {
    var subTab by rememberSaveable { mutableIntStateOf(0) } // 0=Horarios, 1=Planificación, 2=Calendario Unificado
    val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val plans = (vm.expansion.trainingPlansState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val challenges = (vm.engagement.challengesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val activeCalendarPlans = remember(plans) {
        plans.filter { !it.isTemplate && it.parsedStatus == TrainingPlanStatus.ACTIVE }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = subTab == 0, onClick = { subTab = 0 }, label = { Text("Horarios y Cambios") })
            FilterChip(selected = subTab == 1, onClick = { subTab = 1 }, label = { Text("Planificación") })
            FilterChip(selected = subTab == 2, onClick = { subTab = 2 }, label = { Text("Calendario Unificado") })
        }
        when (subTab) {
            0 -> TeacherScheduleTab(vm)
            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { TeacherTrainingPlansSection(vm, onOpenFullPlanner = onOpenTrainingPlanner) }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    val items = remember(sessions, events, activeCalendarPlans, tournaments, matches, callUps, evaluations, announcements, challenges) {
                        FinanceCalculators.buildUnifiedCalendar(
                            sessions = sessions,
                            events = events,
                            trainingPlans = activeCalendarPlans,
                            fees = emptyList(),
                            tournaments = tournaments,
                            matches = matches,
                            callUps = callUps,
                            evaluations = evaluations,
                            announcements = announcements,
                            challenges = challenges
                        )
                    }
                    UnifiedCalendarSection(
                        items = items,
                        title = "Calendario Deportivo Docente",
                        groups = groups,
                        disciplines = disciplines
                    )
                }
            }
        }
    }
}

@Composable
private fun TeacherGroupsHubTab(
    vm: AcademySessionViewModel,
    preselected: ClassSession?,
    subTab: Int,
    onSelectSubTab: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = subTab == 0, onClick = { onSelectSubTab(0) }, label = { Text("Asistencia") })
            FilterChip(selected = subTab == 1, onClick = { onSelectSubTab(1) }, label = { Text("Mis Grupos") })
            FilterChip(selected = subTab == 2, onClick = { onSelectSubTab(2) }, label = { Text("Estadísticas") })
            FilterChip(selected = subTab == 3, onClick = { onSelectSubTab(3) }, label = { Text("SPORTS TOPS") })
        }
        when (subTab) {
            0 -> TeacherAttendanceTab(vm, preselected)
            1 -> TeacherGroupsTab(vm)
            2 -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item { TeacherGroupStatsAndTopsSection(vm, showTops = false) }
            }
            else -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item { TeacherGroupStatsAndTopsSection(vm, showTops = true) }
            }
        }
    }
}

@Composable
private fun TeacherPerformanceHubTab(vm: AcademySessionViewModel) {
    var subTab by remember { mutableIntStateOf(0) } // 0=Evaluaciones, 1=Incidencias
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = subTab == 0, onClick = { subTab = 0 }, label = { Text("Evaluaciones y Progreso") })
            FilterChip(selected = subTab == 1, onClick = { subTab = 1 }, label = { Text("Incidencias") })
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                if (subTab == 0) TeacherEvaluationsSection(vm)
                else TeacherIncidentsSection(vm)
            }
        }
    }
}

@Composable
private fun TeacherReportsHubTab(
    vm: AcademySessionViewModel,
    subTab: Int,
    onSelectSubTab: (Int) -> Unit,
    savedAccounts: List<SavedAccountRecord>,
    onAddAccount: () -> Unit,
    onUseOtherAccount: () -> Unit,
    onSwitchAccount: (SavedAccountRecord) -> Unit,
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit,
    onClearAllSavedAccounts: () -> Unit,
    onSignOut: () -> Unit,
    onOpenModule: (ExpansionModuleKey) -> Unit = {}
) {
    val notifications = (vm.expansion.userNotificationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = subTab == 0, onClick = { onSelectSubTab(0) }, label = { Text("Exportar PDF/Excel") })
            FilterChip(selected = subTab == 1, onClick = { onSelectSubTab(1) }, label = { Text("Avisos") })
            FilterChip(selected = subTab == 2, onClick = { onSelectSubTab(2) }, label = { Text("Notificaciones") })
            FilterChip(selected = subTab == 3, onClick = { onSelectSubTab(3) }, label = { Text("Documentos") })
            FilterChip(
                selected = subTab == 4,
                onClick = { onSelectSubTab(4) },
                label = { Text("Perfil y Cuentas") },
                modifier = Modifier.testTag("teacher_profile_subtab")
            )
        }
        when (subTab) {
            0 -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item { TeacherReportsAndDocsSection(vm, showDocsOnly = false) }
            }
            1 -> TeacherNoticesAndEventsTab(vm)
            2 -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item {
                    NotificationCenterSection(
                        notifications = notifications,
                        onMarkRead = { vm.expansion.markNotificationRead(it) },
                        onMarkAllRead = { vm.expansion.markAllNotificationsRead() },
                        onOpenRelatedEntity = { notif ->
                            if (!notif.isRead) vm.expansion.markNotificationRead(notif.id)
                            when (notif.targetTab.uppercase()) {
                                "ANNOUNCEMENTS" -> onSelectSubTab(1)
                                "TOURNAMENTS" -> onOpenModule(ExpansionModuleKey.TOURNAMENTS)
                                "CALL_UPS" -> onOpenModule(ExpansionModuleKey.TEAM_MANAGEMENT)
                                "SPORTS_TV" -> onOpenModule(ExpansionModuleKey.SPORTS_TV)
                                "ACHIEVEMENTS" -> onOpenModule(ExpansionModuleKey.ACHIEVEMENTS)
                                "RANKINGS" -> onOpenModule(ExpansionModuleKey.SEASON_ANALYTICS)
                                else -> onSelectSubTab(1)
                            }
                        }
                    )
                }
            }
            3 -> LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item { TeacherReportsAndDocsSection(vm, showDocsOnly = true) }
            }
            else -> TeacherProfileAndAccountsSubTab(
                vm = vm,
                savedAccounts = savedAccounts,
                onAddAccount = onAddAccount,
                onUseOtherAccount = onUseOtherAccount,
                onSwitchAccount = onSwitchAccount,
                onRemoveSavedAccount = onRemoveSavedAccount,
                onClearAllSavedAccounts = onClearAllSavedAccounts,
                onSignOut = onSignOut
            )
        }
    }
}

@Composable
private fun TeacherProfileAndAccountsSubTab(
    vm: AcademySessionViewModel,
    savedAccounts: List<SavedAccountRecord>,
    onAddAccount: () -> Unit,
    onUseOtherAccount: () -> Unit,
    onSwitchAccount: (SavedAccountRecord) -> Unit,
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit,
    onClearAllSavedAccounts: () -> Unit,
    onSignOut: () -> Unit
) {
    val account = (vm.accountState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: vm.currentUser
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val prefs = (vm.preferencesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data
        ?: com.example.model.NotificationPreference(userId = account.userId)
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data
        ?: com.example.model.AcademySettings()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = NavyPrimary)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Perfil del Profesor", style = MaterialTheme.typography.titleLarge, color = GoldAccent, fontWeight = FontWeight.Bold)
                    Text(account.fullName.ifBlank { account.email }, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("${account.email} · ${groups.size} grupo(s) asignados", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.86f))
                }
            }
        }
        item {
            com.example.ui.components.NotificationPreferencesSection(
                prefs = prefs,
                settings = settings,
                onSavePreferences = { allowInternal, allowPush, allowEmail ->
                    vm.savePreferences(allowInternal, allowPush, allowEmail)
                },
                pushSwitchTestTag = "teacher_push_opt_in_switch"
            )
        }
        item {
            com.example.ui.components.LimitedCreatorQuotaSection(
                vm = vm,
                title = "Crear e Invitar Usuarios (Profesor)"
            )
        }
        item {
            ProfileAccountsSection(
                activeUser = account,
                savedAccounts = savedAccounts,
                onAddAccount = onAddAccount,
                onSwitchAccount = onSwitchAccount,
                onRemoveAccount = onRemoveSavedAccount,
                onSignOut = onSignOut,
                onClearAllAccounts = onClearAllSavedAccounts,
                onUseOtherAccount = onUseOtherAccount
            )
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
                            OutlinedButton(onClick = { requestTarget = sess }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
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
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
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
                            OutlinedButton(
                                onClick = { obsTarget = uid to name },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(
                                    if (existing?.sportObservation.isNullOrBlank()) "Agregar observación deportiva"
                                    else "Obs.: ${existing?.sportObservation}"
                                )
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
