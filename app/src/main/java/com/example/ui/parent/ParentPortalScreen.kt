package com.example.ui.parent

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.security.SavedAccountRecord
import com.example.model.AcademySettings
import com.example.model.AttendanceStatus
import com.example.model.GuardianLinkStatus
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.security.FeatureFlags
import com.example.ui.components.CinematicBackdropIntensity
import com.example.ui.components.CinematicBackground
import com.example.ui.components.CinematicCrestBadge
import com.example.ui.components.CinematicDivider
import com.example.ui.components.DashboardEntranceMotion
import com.example.ui.components.LimitedCreatorQuotaSection
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.parent.ParentFeesAndPaymentsSection
import com.example.ui.components.SalEmptyStateCard
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SalMetricTile
import com.example.ui.components.SalSemanticBadge
import com.example.ui.components.SalSemanticStatus
import com.example.ui.components.SalStatusPill
import com.example.ui.components.cinematicNavBarColors
import com.example.ui.components.cinematicNavRailColors
import com.example.ui.components.salDarkChipColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.EngagementEngine
import com.example.util.ExternalIntentHelper
import com.example.util.GuardianPolicy
import com.example.util.LimaTime
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun ParentPortalDisabledScreen(
    user: UserAccount,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            SalDarkTopBar(
                title = "Portal de Padres y Tutores",
                subtitle = user.fullName
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            DashboardEntranceMotion(index = 0, modifier = Modifier.widthIn(max = 520.dp)) {
            SalDarkCard(accentColor = WelcomeElectricVioletBright.copy(alpha = 0.5f)) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CinematicCrestBadge(sizeDp = 56, glowEnabled = false)
                }
                SalSemanticBadge(status = SalSemanticStatus.LOCKED, label = "Módulo desactivado")
                Text(
                    "Portal temporalmente deshabilitado",
                    color = WelcomeTextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Por política de privacidad y protección de menores, el portal de padres y tutores permanece desactivado hasta que administración verifique el vínculo y habilite oficialmente el módulo con consentimiento.",
                    color = WelcomeTextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "Estado de bandera de compilación: PARENT_PORTAL_ENABLED=${FeatureFlags.PARENT_PORTAL_ENABLED}.",
                    color = WelcomeTextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onOpenPublicSite,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("parent_disabled_public_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White)
                ) { Text("Ver información pública de la academia", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("parent_disabled_signout_btn")
                ) { Text("Cerrar sesión", color = WelcomeTextPrimary) }
            }
            }
        }
    }
    }
}

@Composable
fun ParentPortalScreen(
    vm: AcademySessionViewModel,
    settings: AcademySettings?,
    savedAccounts: List<SavedAccountRecord>,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit,
    onAddAccount: () -> Unit = {},
    onUseOtherAccount: () -> Unit = {},
    onSwitchAccount: (SavedAccountRecord) -> Unit = {},
    onRemoveSavedAccount: (SavedAccountRecord) -> Unit = {},
    onClearAllSavedAccounts: () -> Unit = {}
) {
    val user = vm.currentUser
    val remoteEnabled = settings?.parentPortalEnabled == true
    val consentVersion = settings?.parentConsentVersion?.ifBlank { FeatureFlags.PARENT_CONSENT_VERSION }
        ?: FeatureFlags.PARENT_CONSENT_VERSION
    val consentSummary = settings?.parentConsentSummary?.ifBlank {
        "Acceso de solo lectura exclusivamente a la información del menor expresamente vinculado y verificado por administración."
    } ?: "Acceso de solo lectura exclusivamente a la información del menor expresamente vinculado."

    LaunchedEffect(remoteEnabled) {
        vm.guardian.setPortalEnabled(remoteEnabled)
    }

    val linksState by vm.guardian.ownLinksState.collectAsStateWithLifecycle()
    val consentsState by vm.guardian.ownConsentsState.collectAsStateWithLifecycle()
    val selectedChildUid by vm.guardian.selectedChildUid.collectAsStateWithLifecycle()
    val attendanceState by vm.guardian.childAttendanceState.collectAsStateWithLifecycle()
    val evaluationsState by vm.guardian.childEvaluationsState.collectAsStateWithLifecycle()
    val achievementsState by vm.guardian.childAchievementsState.collectAsStateWithLifecycle()
    val feesState by vm.guardian.childFeesState.collectAsStateWithLifecycle()
    val sessionsState by vm.guardian.childSessionsState.collectAsStateWithLifecycle()
    val busy by vm.guardian.busy.collectAsStateWithLifecycle()

    val links = (linksState as? UiState.Success)?.data ?: emptyList()
    val activeLinks = remember(links) { links.filter { it.parsedStatus == GuardianLinkStatus.ACTIVE } }
    val consents = (consentsState as? UiState.Success)?.data ?: emptyList()

    LaunchedEffect(activeLinks) {
        if (selectedChildUid.isBlank() || activeLinks.none { it.studentUid == selectedChildUid }) {
            vm.guardian.selectChild(activeLinks.firstOrNull()?.studentUid.orEmpty())
        }
    }

    val selectedLink = activeLinks.firstOrNull { it.studentUid == selectedChildUid }
    val hasConsent = selectedLink != null && GuardianPolicy.hasAcceptedCurrentConsent(
        guardianUid = user.userId,
        studentUid = selectedLink.studentUid,
        consents = consents,
        requiredVersion = consentVersion
    )

    val sportsTvState by vm.engagement.sportsTvState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()
    BackHandler(enabled = tabIndex != 0) { tabIndex = 0 }
    val navItems = listOf(
        Triple("Inicio", Icons.Default.Home, 0),
        Triple("Agenda", Icons.Default.CalendarMonth, 1),
        Triple("Progreso", Icons.Default.EmojiEvents, 2),
        Triple("Pagos", Icons.Default.Payments, 3),
        Triple("Vídeos", Icons.Default.PlayCircle, 4)
    )
    val navColors = cinematicNavBarColors()
    val railColors = cinematicNavRailColors()

    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                SalDarkTopBar(
                    title = "Portal de Tutores · ${navItems.getOrNull(tabIndex)?.first.orEmpty()}",
                    subtitle = "Solo lectura · ${selectedLink?.studentName ?: "Sin menor activo"}",
                    actions = {
                        IconButton(onClick = onSignOut, modifier = Modifier.testTag("parent_signout_btn")) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Cerrar sesión", tint = WelcomeTextPrimary)
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CinematicDivider()
                        NavigationBar(
                            containerColor = WelcomeAbyss.copy(alpha = 0.96f),
                            contentColor = Color.White,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            navItems.forEach { (label, icon, idx) ->
                                NavigationBarItem(
                                    selected = tabIndex == idx,
                                    onClick = { tabIndex = idx },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label) },
                                    colors = navColors
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                if (useRail) {
                    NavigationRail(containerColor = WelcomeAbyss.copy(alpha = 0.94f), modifier = Modifier.fillMaxHeight()) {
                        navItems.forEach { (label, icon, idx) ->
                            NavigationRailItem(
                                selected = tabIndex == idx,
                                onClick = { tabIndex = idx },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                                colors = railColors
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxHeight().width(1.dp).background(SportOutline.copy(alpha = 0.55f)))
                }
                DashboardEntranceMotion(index = 0, modifier = Modifier.weight(1f).fillMaxHeight()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                stateHolder.SaveableStateProvider(key = "parent_tab_$tabIndex") {
                LazyColumn(
                    modifier = Modifier.fillMaxHeight().widthIn(max = 760.dp),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (activeLinks.size > 1) {
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activeLinks.forEach { link ->
                                    FilterChip(
                                        selected = link.studentUid == selectedChildUid,
                                        onClick = { vm.guardian.selectChild(link.studentUid) },
                                        label = { Text(link.studentName) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                    }

                    if (selectedLink == null) {
                        item {
                            SalEmptyStateCard(
                                icon = Icons.Default.VerifiedUser,
                                title = "Vínculo pendiente de verificación",
                                subtitle = "Administración debe vincular y verificar tu cuenta con el deportista antes de mostrar información."
                            )
                        }
                    } else if (!hasConsent) {
                        item {
                            SalDarkCard(accentColor = GoldAccent.copy(alpha = 0.55f)) {
                                Text("Consentimiento requerido (v$consentVersion)", color = GoldAccent, fontWeight = FontWeight.Bold)
                                Text("Menor vinculado: ${selectedLink.studentName} (${selectedLink.relationship})", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodyMedium)
                                Text(consentSummary, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = { vm.guardian.acceptConsent(selectedLink.studentUid, consentVersion, consentSummary) },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("parent_accept_consent_btn"),
                                    colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White)
                                ) { Text("Aceptar consentimiento y continuar", fontWeight = FontWeight.Bold) }
                            }
                        }
                    } else {
                        val attendance = (attendanceState as? UiState.Success)?.data ?: emptyList()
                        val evaluations = (evaluationsState as? UiState.Success)?.data ?: emptyList()
                        val achievements = (achievementsState as? UiState.Success)?.data ?: emptyList()
                        val fees = (feesState as? UiState.Success)?.data ?: emptyList()
                        val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()

                        when (tabIndex) {
                            0 -> {
                                item {
                                    SalInfoBanner(
                                        icon = Icons.Default.VerifiedUser,
                                        title = "Acceso verificado (solo lectura)",
                                        body = "Estás consultando únicamente a ${selectedLink.studentName}. No puedes editar registros ni ver otros deportistas.",
                                        accent = WelcomeElectricCyan
                                    )
                                }
                                item {
                                    val todayIso = remember { LimaTime.todayDateStr() }
                                    val present = attendance.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE }
                                    val pct = if (attendance.isEmpty()) 0 else (present * 100 / attendance.size)
                                    val upcomingSessions = sessions.count {
                                        it.sessionDate >= todayIso && it.parsedStatus != com.example.model.SessionStatus.CANCELLED
                                    }
                                    val groupIds = sessions.map { it.groupId }.filter { it.isNotBlank() }.toSet()
                                    val authVideosCount = ((sportsTvState as? UiState.Success)?.data ?: emptyList()).count { item ->
                                        item.published &&
                                            (item.parsedVisibility != com.example.model.SportsTvVisibility.GROUP || item.groupId in groupIds) &&
                                            (item.parsedType != com.example.model.SportsTvContentType.REAL_STREAM || (!item.containsMinors && item.consentVerified))
                                    }
                                    val latestEval = evaluations.maxByOrNull { it.evaluationDate }
                                    val overdueCount = fees.count { it.effectiveStatus(todayIso) == com.example.model.FeeStatus.VENCIDO }
                                    val pendingCount = fees.count { it.effectiveStatus(todayIso) == com.example.model.FeeStatus.PENDIENTE }
                                    val adminStatus = when {
                                        overdueCount > 0 -> "$overdueCount venc."
                                        pendingCount > 0 -> "$pendingCount pend."
                                        else -> "Al día"
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            SalMetricTile("Asistencia", "$pct%", WelcomeElectricCyan, Modifier.weight(1f), "${attendance.size} reg.")
                                            SalMetricTile("Logros", "${achievements.size}", GoldAccent, Modifier.weight(1f))
                                            SalMetricTile("Cuotas", "${fees.size}", WelcomeElectricBlue, Modifier.weight(1f))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            SalMetricTile("Próx. sesiones", "$upcomingSessions", WelcomeElectricBlue, Modifier.weight(1f))
                                            SalMetricTile("Vídeos aut.", "$authVideosCount", WelcomeElectricCyan, Modifier.weight(1f))
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            SalMetricTile("Últ. eval.", latestEval?.let { "${"%.1f".format(it.overallScore)}/20" } ?: "--", GoldAccent, Modifier.weight(1f))
                                            SalMetricTile("Estado adm.", adminStatus, if (overdueCount > 0) com.example.ui.theme.SportRed else WelcomeElectricViolet, Modifier.weight(1f))
                                        }
                                    }
                                }
                                item {
                                    LimitedCreatorQuotaSection(
                                        vm = vm,
                                        title = "Crear e Invitar Usuarios (Apoderado)"
                                    )
                                }
                                item {
                                    ParentFeesAndPaymentsSection(
                                        vm = vm,
                                        selectedChildUid = selectedLink.studentUid
                                    )
                                }
                                item {
                                    com.example.ui.components.ProfileAccountsSection(
                                        activeUser = user,
                                        savedAccounts = savedAccounts,
                                        onAddAccount = onAddAccount,
                                        onSwitchAccount = onSwitchAccount,
                                        onRemoveAccount = onRemoveSavedAccount,
                                        onSignOut = onSignOut,
                                        onClearAllAccounts = onClearAllSavedAccounts,
                                        onUseOtherAccount = onUseOtherAccount
                                    )
                                }
                                item {
                                    OutlinedButton(onClick = onOpenPublicSite, modifier = Modifier.fillMaxWidth()) {
                                        Text("Ir al sitio público", color = WelcomeTextPrimary)
                                    }
                                }
                            }
                            1 -> {
                                item { Text("Próximas sesiones (${sessions.size})", color = GoldAccent, fontWeight = FontWeight.Bold) }
                                items(sessions.sortedBy { it.sessionDate }.take(20), key = { it.id }) { s ->
                                    SalDarkCard {
                                        Text("${s.groupName} · ${s.sessionDate}", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                        Text("${LimaTime.formatRange12h(s.startMinutes.toInt(), s.endMinutes.toInt())} · ${s.facilityName}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                item { Text("Asistencia reciente (${attendance.size})", color = GoldAccent, fontWeight = FontWeight.Bold) }
                                items(attendance.sortedByDescending { it.sessionDate }.take(25), key = { it.id }) { a ->
                                    SalDarkCard {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(a.sessionDate, color = WelcomeTextPrimary, fontWeight = FontWeight.SemiBold)
                                            SalStatusPill(a.status, WelcomeElectricBlue)
                                        }
                                        if (a.sportObservation.isNotBlank()) {
                                            Text(a.sportObservation, color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                            2 -> {
                                item { Text("Evaluaciones (${evaluations.size})", color = GoldAccent, fontWeight = FontWeight.Bold) }
                                items(evaluations.sortedByDescending { it.evaluationDate }, key = { it.id }) { e ->
                                    SalDarkCard {
                                        Text("${e.periodLabel} · Promedio ${"%.1f".format(e.overallScore)}", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                        Text("Téc ${e.technicalScore} · Tác ${e.tacticalScore} · Fís ${e.physicalScore} · Act ${e.attitudeScore}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                        if (e.objectiveSummary.isNotBlank()) Text(e.objectiveSummary, color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                item { Text("Logros (${achievements.size})", color = GoldAccent, fontWeight = FontWeight.Bold) }
                                items(achievements, key = { it.id }) { a ->
                                    SalDarkCard(accentColor = GoldAccent.copy(alpha = 0.4f)) {
                                        Text(a.title, color = GoldAccent, fontWeight = FontWeight.Bold)
                                        Text(a.description, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            3 -> {
                                item {
                                    Text(
                                        "Mensualidades de ${selectedLink.studentName} (solo consulta)",
                                        color = GoldAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                items(fees.sortedWith(compareByDescending<com.example.model.StudentFee> { it.year }.thenByDescending { it.month }), key = { it.id }) { f ->
                                    val eff = f.effectiveStatus(LimaTime.todayDateStr())
                                    SalDarkCard {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${f.month}/${f.year} · S/ ${"%.2f".format(f.finalAmountPen)}", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                            SalStatusPill(eff.spanishLabel, GoldAccent)
                                        }
                                        Text("Vence: ${f.dueDate}", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            else -> {
                                val authorizedVideos = ((sportsTvState as? UiState.Success)?.data ?: emptyList())
                                    .filter { item ->
                                        item.published &&
                                            item.parsedVisibility != com.example.model.SportsTvVisibility.GROUP ||
                                            (item.published && item.groupId.isNotBlank() && item.groupId in sessions.map { it.groupId })
                                    }
                                    .filter { item ->
                                        item.parsedType != com.example.model.SportsTvContentType.REAL_STREAM ||
                                            (!item.containsMinors && item.consentVerified)
                                    }
                                item {
                                    SalInfoBanner(
                                        icon = Icons.Default.PlayCircle,
                                        title = "Vídeos autorizados (solo lectura)",
                                        body = "Solo se muestran resúmenes o contenidos aprobados para el grupo de ${selectedLink.studentName}. No se publican transmisiones de menores sin consentimiento verificado.",
                                        accent = WelcomeElectricCyan
                                    )
                                }
                                if (authorizedVideos.isEmpty()) {
                                    item {
                                        SalEmptyStateCard(
                                            icon = Icons.Default.PlayCircle,
                                            title = "Sin vídeos autorizados",
                                            subtitle = "Cuando administración publique material autorizado para el grupo del deportista aparecerá aquí."
                                        )
                                    }
                                } else {
                                    items(authorizedVideos, key = { it.id }) { video ->
                                        SalDarkCard(accentColor = WelcomeElectricBlue.copy(alpha = 0.45f)) {
                                            Text(video.title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                            if (video.summary.isNotBlank()) {
                                                Text(video.summary, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                SalStatusPill(video.parsedType.spanishLabel, WelcomeElectricCyan)
                                                if (video.eventDate.isNotBlank()) SalStatusPill(video.eventDate, GoldAccent)
                                            }
                                            if (video.externalUrl.isNotBlank() && EngagementEngine.isSafeHttpsUrl(video.externalUrl)) {
                                                OutlinedButton(
                                                    onClick = { ExternalIntentHelper.openWebUrl(context, video.externalUrl) },
                                                    modifier = Modifier.testTag("parent_video_open_${video.id}")
                                                ) {
                                                    Text("Ver enlace externo HTTPS", color = WelcomeElectricCyan)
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
                }
            }
        }
    }
    }
}
