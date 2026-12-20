package com.example.ui.student

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AcademySettings
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.NotificationPreference
import com.example.model.SessionStatus
import com.example.model.SportsTopEntry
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
import com.example.ui.components.ProfileAccountsSection
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalErrorStateCard
import com.example.ui.components.SalMetricTile
import com.example.ui.components.SalModuleShortcut
import com.example.ui.components.SalModuleShortcutStrip
import com.example.ui.components.SalSectionTitleRow
import com.example.ui.components.SalSemanticBadge
import com.example.ui.components.SalSemanticStatus
import com.example.ui.components.SalSkeletonList
import com.example.ui.components.SalSuccessFeedbackBanner
import com.example.ui.components.StatusBadge
import com.example.ui.components.TrainingPlanBlocksReadOnlyList
import com.example.ui.components.cinematicNavBarColors
import com.example.ui.components.cinematicNavRailColors
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.SportSurface
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusInfoFg
import com.example.ui.theme.StatusPendingFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.LimaTime
import com.example.util.SalErrorClassifier
import com.example.util.TrainingPlannerEngine
import com.example.viewmodel.AcademySessionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentPortalScreen(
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
    initialMoreSubTab: Int = 0
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) } // 0=Inicio, 1=Agenda, 2=Progreso, 3=Pagos, 4=Más
    var lastAppliedInitialTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var moreInitialSubTab by rememberSaveable { mutableIntStateOf(initialMoreSubTab) }
    var lastAppliedMoreSubTab by rememberSaveable { mutableIntStateOf(initialMoreSubTab) }
    var activeModule by rememberSaveable { mutableStateOf<ExpansionModuleKey?>(null) }

    LaunchedEffect(initialTab, initialMoreSubTab) {
        if (initialTab != lastAppliedInitialTab) {
            tab = initialTab
            lastAppliedInitialTab = initialTab
        }
        if (initialMoreSubTab != lastAppliedMoreSubTab) {
            moreInitialSubTab = initialMoreSubTab
            lastAppliedMoreSubTab = initialMoreSubTab
        }
    }

    val stateHolder = rememberSaveableStateHolder()
    val reducedMotion = rememberPrefersReducedMotion()
    val feedback by vm.feedbackBanner.collectAsStateWithLifecycle()
    val notifications = (vm.expansion.userNotificationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val unreadCount = remember(notifications) { notifications.count { !it.isRead } }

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
        0 -> "Inicio · Alumno"
        1 -> "Agenda y Clases"
        2 -> "Mi Progreso"
        3 -> "Mis Pagos"
        else -> "Más y Perfil"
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
                    NavigationRailItem(selected = tab == 2, onClick = { tab = 2 }, colors = navRailColors, icon = { Icon(Icons.Default.EmojiEvents, contentDescription = "Progreso") }, label = { Text("Progreso") })
                    NavigationRailItem(selected = tab == 3, onClick = { tab = 3 }, colors = navRailColors, icon = { Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = "Pagos") }, label = { Text("Pagos") })
                    NavigationRailItem(selected = tab == 4, onClick = { tab = 4 }, colors = navRailColors, icon = { Icon(Icons.Default.Person, contentDescription = "Más") }, label = { Text(if (unreadCount > 0) "Más ($unreadCount)" else "Más") })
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
                                            text = vm.currentUser.fullName,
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
                                    onClick = {
                                        moreInitialSubTab = 0
                                        tab = 4
                                    },
                                    modifier = Modifier.testTag("student_notifications_shortcut")
                                ) {
                                    BadgedBox(
                                        badge = {
                                            if (unreadCount > 0) {
                                                Badge(containerColor = SportRed, contentColor = Color.White) {
                                                    Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Default.Campaign,
                                            contentDescription = if (unreadCount > 0) "Notificaciones ($unreadCount sin leer)" else "Notificaciones",
                                            tint = if (unreadCount > 0) GoldAccent else Color.White
                                        )
                                    }
                                }
                                IconButton(onClick = onOpenPublicSite) {
                                    Icon(Icons.Default.SportsBasketball, contentDescription = "Sitio público", tint = Color.White)
                                }
                                IconButton(onClick = onSignOut, modifier = Modifier.testTag("student_signout_button")) {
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
                                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, colors = navBarColors, icon = { Icon(Icons.Default.EmojiEvents, contentDescription = "Progreso") }, label = { Text("Progreso", maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, colors = navBarColors, icon = { Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = "Pagos") }, label = { Text("Pagos", maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                NavigationBarItem(
                                    selected = tab == 4,
                                    onClick = { tab = 4 },
                                    colors = navBarColors,
                                    icon = { Icon(Icons.Default.Person, contentDescription = "Más") },
                                    label = { Text(if (unreadCount > 0) "Más ($unreadCount)" else "Más", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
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
                        label = "student_tab_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { currentTab ->
                        stateHolder.SaveableStateProvider("student_tab_$currentTab") {
                            when (currentTab) {
                                0 -> StudentHomeTab(
                                    vm = vm,
                                    onOpenModule = { activeModule = it },
                                    onOpenNotifications = {
                                        moreInitialSubTab = 0
                                        tab = 4
                                    },
                                    onOpenAgenda = { tab = 1 },
                                    onOpenAnnouncements = {
                                        moreInitialSubTab = 3
                                        tab = 4
                                    }
                                )
                                1 -> StudentAgendaAndAttendanceTab(vm, onOpenQrCheckIn = { activeModule = ExpansionModuleKey.QR_CHECKIN })
                                2 -> StudentProgressAndTopsTab(vm, onOpenModule = { activeModule = it })
                                3 -> StudentPaymentsTab(vm)
                                4 -> StudentMorePortalTab(
                                    vm = vm,
                                    initialSubTab = moreInitialSubTab,
                                    onNavigateToPortalTab = { targetTab -> tab = targetTab },
                                    onOpenModule = { activeModule = it }
                                ) {
                                    StudentNoticesAndProfileCombined(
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
                    }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun StudentHomeTab(
    vm: AcademySessionViewModel,
    onOpenModule: (ExpansionModuleKey) -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenAgenda: () -> Unit = {},
    onOpenAnnouncements: () -> Unit = {}
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val sessionsState by vm.sessionsState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val announcementsState by vm.announcementsState.collectAsStateWithLifecycle()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val sportsTops = (vm.expansion.sportsTopsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val sportsTv = (vm.engagement.sportsTvState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val notifications = (vm.expansion.userNotificationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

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
    val feeSummary = remember(fees, today) { com.example.data.FinanceCalculators.summarize(fees, today) }
    val latestEvalLabel = remember(evaluations) {
        evaluations.maxByOrNull { it.evaluationDate }?.let { "${it.overallScore}/20" } ?: "--"
    }
    val attPct = remember(attendance) {
        if (attendance.isEmpty()) 0 else {
            val attended = attendance.count {
                it.parsedStatus == AttendanceStatus.PRESENT ||
                    it.parsedStatus == AttendanceStatus.LATE ||
                    it.parsedStatus == AttendanceStatus.EXCUSED
            }
            (attended * 100) / attendance.size
        }
    }
    val activeComps = remember(tournaments, callUps, today) {
        tournaments.count { it.status == "OPEN" || it.status == "IN_PROGRESS" } +
            callUps.count { it.eventDate >= today && it.status != "CANCELLED" }
    }
    val publishedVideos = remember(sportsTv) { sportsTv.count { it.published } }
    val pendingPenTotal = remember(feeSummary) { feeSummary.totalPendingPen + feeSummary.totalOverduePen }
    val myTopRankInfo = remember(sportsTops, vm.currentUser.userId) {
        val visible = sportsTops
            .filter { it.visibleToStudents }
            .sortedWith(
                compareByDescending<SportsTopEntry> { it.participationScore }
                    .thenByDescending { it.attendanceRate }
                    .thenBy { it.displayName }
            )
        val idx = visible.indexOfFirst { it.studentUid == vm.currentUser.userId }
        if (idx >= 0) "#${idx + 1}" to "de ${visible.size} en TOP" else "--" to "Sin posición aún"
    }
    val recentAnnouncements = remember(announcements) { announcements.take(4) }
    val unreadCount = remember(notifications) {
        notifications.distinctBy { it.dedupeKey.ifBlank { it.id } }.count { !it.isRead }
    }
    val showcaseData = remember(
        announcements, tournaments, events, callUps, achievements, sessions, sportsTv, sportsTops, unreadCount, today, sessionsState
    ) {
        com.example.ui.components.SalHomeShowcaseData(
            heroSubtitle = "Tu progreso, agenda y novedades oficiales de la academia",
            unreadNotificationsCount = unreadCount,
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
            item(key = "student_next_class_hero", contentType = "hero") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f))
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
                            Text("PRÓXIMA CLASE", style = MaterialTheme.typography.labelLarge, color = GoldAccent, fontWeight = FontWeight.Bold)
                            SalSemanticBadge(
                                status = if (nextClass != null) SalSemanticStatus.ACTIVE else SalSemanticStatus.INFO,
                                label = when {
                                    nextClass == null -> "Sin programar"
                                    nextClass.sessionDate == today -> "Hoy"
                                    nextClass.sessionDate == tomorrow -> "Mañana"
                                    else -> "Próxima"
                                }
                            )
                        }
                        if (nextClass != null) {
                            Text(nextClass.groupName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = WelcomeTextPrimary)
                            Text(
                                "${LimaTime.formatSpanishDate(nextClass.sessionDate)} · ${LimaTime.formatRange12h(nextClass.startMinutes.toInt(), nextClass.endMinutes.toInt())}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = WelcomeTextPrimary
                            )
                            Text("Prof. ${nextClass.coachName} · ${nextClass.facilityName}", style = MaterialTheme.typography.bodyMedium, color = WelcomeTextSecondary)
                        } else {
                            Text("No hay próximas sesiones programadas", style = MaterialTheme.typography.titleMedium, color = WelcomeTextPrimary)
                            groups.firstOrNull()?.let { g ->
                                Text("Tu grupo: ${g.name} · Prof. ${g.coachName}", style = MaterialTheme.typography.bodyMedium, color = GoldAccent)
                            }
                        }
                    }
                }
            }

            item(key = "student_kpi_grid", contentType = "kpis") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile(
                            label = "Últ. Eval.",
                            value = latestEvalLabel,
                            accent = GoldAccent,
                            modifier = Modifier.weight(1f)
                        )
                        SalMetricTile(
                            label = "Mi posición en TOP",
                            value = myTopRankInfo.first,
                            accent = WelcomeElectricCyan,
                            helper = myTopRankInfo.second,
                            modifier = Modifier.weight(1f).testTag("student_home_top_rank_tile")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().testTag("student_home_kpi_row_2"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SalMetricTile(
                            label = "Asistencia",
                            value = "$attPct%",
                            accent = StatusActiveFg,
                            helper = "${attendance.size} reg.",
                            modifier = Modifier.weight(1f)
                        )
                        SalMetricTile(
                            label = "Logros",
                            value = "${achievements.size}",
                            accent = GoldAccent,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile(
                            label = "Competencias",
                            value = "$activeComps",
                            accent = StatusInfoFg,
                            modifier = Modifier.weight(1f)
                        )
                        SalMetricTile(
                            label = "Pendiente",
                            value = "S/ ${"%.0f".format(pendingPenTotal)}",
                            accent = if (pendingPenTotal > 0.0) StatusPendingFg else SportOutline,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SalMetricTile(
                            label = "Avisos",
                            value = "${announcements.size}",
                            accent = WelcomeVioletGlow,
                            modifier = Modifier.weight(1f)
                        )
                        SalMetricTile(
                            label = "Vídeos",
                            value = "$publishedVideos",
                            accent = WelcomeElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item(key = "student_shortcuts", contentType = "shortcuts") {
                val shortcuts = remember {
                    listOf(
                        SalModuleShortcut(ExpansionModuleKey.QR_CHECKIN, "Asistencia QR", "Marcar ingreso", Icons.Default.QrCode2, WelcomeElectricCyan, "student_open_qr_button"),
                        SalModuleShortcut(ExpansionModuleKey.SEASON_ANALYTICS, "Mi Evolución", "Gráficos y metas", Icons.AutoMirrored.Filled.TrendingUp, WelcomeVioletGlow, "student_open_analytics_button"),
                        SalModuleShortcut(ExpansionModuleKey.ACHIEVEMENTS, "Hall of Fame", "Logros y medallas", Icons.Default.MilitaryTech, GoldAccent, "student_open_achievements_button"),
                        SalModuleShortcut(ExpansionModuleKey.CHALLENGES, "Retos", "Academy Challenge", Icons.Default.Flag, WelcomeElectricCyan, "student_open_challenges_button"),
                        SalModuleShortcut(ExpansionModuleKey.TOURNAMENTS, "Torneos", "Fixtures y tablas", Icons.Default.SportsSoccer, GoldAccent, "student_open_tournaments_button"),
                        SalModuleShortcut(ExpansionModuleKey.TEAM_MANAGEMENT, "Convocatorias", "Alineaciones", Icons.Default.Groups, WelcomeVioletGlow, "student_open_team_button"),
                        SalModuleShortcut(ExpansionModuleKey.SPORTS_TV, "SPORTS TV", "Resúmenes", Icons.Default.LiveTv, WelcomeElectricCyan, "student_open_sports_tv_button"),
                        SalModuleShortcut(ExpansionModuleKey.SPORTS_AI, "Asistente IA", "Dudas deportivas", Icons.Default.AutoAwesome, WelcomeVioletGlow, "student_open_ai_button"),
                        SalModuleShortcut(ExpansionModuleKey.INTERNAL_SEARCH, "Buscador", "Explorar", Icons.Default.Search, GoldAccent, "student_open_search_button"),
                        SalModuleShortcut(ExpansionModuleKey.ACTIVITY_FEED, "Actividad", "Reciente", Icons.Default.DynamicFeed, WelcomeElectricCyan, "student_open_activity_button")
                    )
                }
                SalModuleShortcutStrip(
                    heading = "Explorar Academia",
                    items = shortcuts,
                    onSelect = onOpenModule
                )
            }

            item(key = "student_sessions_header", contentType = "section_header") {
                SalSectionTitleRow(
                    title = "Entrenamientos de Hoy y Mañana",
                    eyebrow = "Agenda"
                )
            }
            when (val state = sessionsState) {
                is UiState.Loading -> {
                    item(key = "student_sessions_loading", contentType = "skeleton") {
                        SalSkeletonList(count = 2, reducedMotion = reducedMotion)
                    }
                }
                is UiState.Error -> {
                    item(key = "student_sessions_error", contentType = "error") {
                        SalErrorStateCard(
                            error = SalErrorClassifier.classify(state.message, subject = "tus entrenamientos")
                        )
                    }
                }
                is UiState.Success -> {
                    if (todayAndTomorrow.isEmpty()) {
                        item(key = "student_sessions_empty", contentType = "empty") {
                            EmptyStateCard(
                                "Sin entrenamientos hoy ni mañana",
                                "Consulta la pestaña Agenda para ver todas tus fechas."
                            )
                        }
                    } else {
                        items(todayAndTomorrow, key = { it.id }, contentType = { "session" }) { sess ->
                            ClassSessionCard(session = sess)
                        }
                    }
                }
            }

            item(key = "student_announcements_header", contentType = "section_header") {
                SalSectionTitleRow(
                    title = "Avisos Vigentes",
                    eyebrow = "Institucional"
                )
            }
            if (recentAnnouncements.isEmpty()) {
                item(key = "student_announcements_empty", contentType = "empty") {
                    Text("No hay avisos recientes.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                items(recentAnnouncements, key = { it.id }, contentType = { "announcement" }) { ann ->
                    SalDarkCard(accentColor = SportOutline) {
                        Text(
                            text = ann.title,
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
}

@Composable
private fun StudentAgendaAndAttendanceTab(
    vm: AcademySessionViewModel,
    onOpenQrCheckIn: () -> Unit = {}
) {
    var subTab by rememberSaveable { mutableIntStateOf(0) } // 0=Calendario unificado, 1=Sesiones, 2=Asistencia & Estadísticas
    val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val plans = (vm.expansion.trainingPlansState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val records = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val challenges = (vm.engagement.challengesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    val activePlans = remember(plans, vm.currentUser.groupId) {
        plans.filter { TrainingPlannerEngine.canStudentViewPlan(vm.currentUser.groupId, it) }
            .sortedByDescending { it.planDate }
    }
    val calendarItems = remember(sessions, events, activePlans, fees, tournaments, matches, callUps, evaluations, announcements, challenges) {
        com.example.data.FinanceCalculators.buildUnifiedCalendar(
            sessions = sessions,
            events = events,
            trainingPlans = activePlans,
            fees = fees,
            tournaments = tournaments,
            matches = matches,
            callUps = callUps,
            evaluations = evaluations,
            announcements = announcements,
            challenges = challenges
        )
    }

    val presentCount = records.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.EXCUSED }
    val lateCount = records.count { it.parsedStatus == AttendanceStatus.LATE }
    val attendedCount = presentCount + lateCount
    val attendancePct = if (records.isEmpty()) 0f else attendedCount.toFloat() / records.size.toFloat()
    val punctualityPct = if (attendedCount == 0) 0f else presentCount.toFloat() / attendedCount.toFloat()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilterChip(selected = subTab == 0, onClick = { subTab = 0 }, label = { Text("Mi Calendario") })
                androidx.compose.material3.FilterChip(selected = subTab == 1, onClick = { subTab = 1 }, label = { Text("Sesiones") })
                androidx.compose.material3.FilterChip(selected = subTab == 2, onClick = { subTab = 2 }, label = { Text("Asistencia y Stats") })
            }
        }
        item {
            Button(
                onClick = onOpenQrCheckIn,
                colors = ButtonDefaults.buttonColors(containerColor = com.example.ui.theme.WelcomeElectricViolet, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("student_agenda_qr_button")
            ) {
                Icon(Icons.Default.QrCode2, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Registrar Asistencia con QR")
            }
        }
        when (subTab) {
            0 -> item {
                com.example.ui.components.UnifiedCalendarSection(
                    items = calendarItems,
                    title = "Mi Calendario Deportivo",
                    groups = groups,
                    disciplines = disciplines
                )
            }
            1 -> {
                item { Text("Mi Horario Completo (${LimaTime.ZONE_ID})", style = MaterialTheme.typography.titleLarge) }
                if (sessions.isEmpty()) {
                    item { EmptyStateCard("Sin sesiones programadas", "Cuando Administración genere tus clases aparecerán aquí.") }
                } else {
                    items(sessions.sortedWith(compareBy<ClassSession> { it.sessionDate }.thenBy { it.startMinutes }), key = { it.id }) { sess ->
                        ClassSessionCard(session = sess)
                    }
                }
                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.training_planner_student_section_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                if (activePlans.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Sin planes activos",
                            subtitle = stringResource(R.string.training_planner_student_section_empty)
                        )
                    }
                } else {
                    items(activePlans, key = { "stu_plan_${it.id}" }) { plan ->
                        var expanded by remember(plan.id) { mutableStateOf(false) }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("student_training_plan_card_${plan.id}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = plan.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusBadge("${plan.durationMinutes} min", StatusScheduledBg, StatusScheduledFg)
                                }
                                Text(
                                    text = buildList {
                                        add(LimaTime.formatSpanishShortDate(plan.planDate))
                                        if (plan.disciplineName.isNotBlank()) add(plan.disciplineName)
                                        if (plan.groupName.isNotBlank()) add(plan.groupName)
                                    }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("Objetivo: ${plan.objective}", style = MaterialTheme.typography.bodyMedium)
                                if (plan.blocks.isNotEmpty() || plan.instructions.isNotBlank()) {
                                    TextButton(
                                        onClick = { expanded = !expanded },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (expanded) "Ocultar detalle" else "Ver actividades (${plan.blocks.size})")
                                    }
                                    if (expanded) {
                                        if (plan.instructions.isNotBlank()) {
                                            Text(plan.instructions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TrainingPlanBlocksReadOnlyList(blocks = plan.blocks, darkSurface = false)
                                    }
                                } else if (plan.activitiesSummary.isNotBlank()) {
                                    Text(plan.activitiesSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = NavyPrimary)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Mis Estadísticas Personales (Solo Lectura)", style = MaterialTheme.typography.titleMedium, color = GoldAccent)
                            Text("Asistencia: ${(attendancePct * 100).toInt()}% ($attendedCount/${records.size}) · Puntualidad: ${(punctualityPct * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            LinearProgressIndicator(progress = { attendancePct }, modifier = Modifier.fillMaxWidth(), color = GoldAccent)
                            val avgEval = if (evaluations.isEmpty()) 0.0 else evaluations.map { it.overallScore }.average()
                            Text("Promedio evaluaciones: ${"%.1f".format(avgEval)}/20 · Logros: ${achievements.size}", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.88f))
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
    }
}

@Composable
private fun StudentNoticesAndProfileCombined(
    vm: AcademySessionViewModel,
    savedAccounts: List<SavedAccountRecord>,
    onAddAccount: () -> Unit,
    onUseOtherAccount: () -> Unit,
    onSwitchAccount: (SavedAccountRecord) -> Unit,
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit,
    onClearAllSavedAccounts: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        var innerTab by remember { mutableIntStateOf(0) }
        Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.FilterChip(selected = innerTab == 0, onClick = { innerTab = 0 }, label = { Text("Mi Perfil") })
            androidx.compose.material3.FilterChip(selected = innerTab == 1, onClick = { innerTab = 1 }, label = { Text("Avisos y Eventos") })
        }
        if (innerTab == 0) {
            StudentProfileTab(
                vm = vm,
                savedAccounts = savedAccounts,
                onAddAccount = onAddAccount,
                onUseOtherAccount = onUseOtherAccount,
                onSwitchAccount = onSwitchAccount,
                onRemoveSavedAccount = onRemoveSavedAccount,
                onClearAllSavedAccounts = onClearAllSavedAccounts,
                onSignOut = onSignOut
            )
        } else {
            StudentNoticesAndEventsTab(vm)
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
private fun StudentProfileTab(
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
    val prefs = (vm.preferencesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: NotificationPreference(userId = account.userId)
    val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()
    val context = LocalContext.current

    var nombres by remember(account) { mutableStateOf(account.nombres) }
    var apellidos by remember(account) { mutableStateOf(account.apellidos) }
    var phone by remember(account) { mutableStateOf(account.phone) }
    var allowInternal by remember(prefs) { mutableStateOf(prefs.allowNormalInternal) }
    var allowPush by remember(prefs) { mutableStateOf(prefs.allowPush) }
    var allowEmail by remember(prefs) { mutableStateOf(prefs.allowEmail) }
    val pushPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        allowPush = granted
    }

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
            com.example.ui.components.NotificationPreferencesSection(
                prefs = prefs,
                settings = settings,
                onSavePreferences = { ai, ap, ae -> vm.savePreferences(ai, ap, ae) },
                pushSwitchTestTag = "student_push_opt_in_switch"
            )
        }
        item {
            com.example.ui.components.LimitedCreatorQuotaSection(
                vm = vm,
                title = "Crear e Invitar Usuarios (Alumno)"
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
