package com.example.ui.teacher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.LiveSessionStatus
import com.example.model.LiveSportsEvent
import com.example.model.LiveSportsSession
import com.example.model.UiState
import com.example.ui.components.DarkEmptyCard
import com.example.ui.components.LiveSportsRankingsView
import com.example.ui.components.LiveTrackingModeBanner
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import com.example.util.LiveSportsEngine
import com.example.viewmodel.AcademySessionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveSportsScreen(
    vm: AcademySessionViewModel,
    onClose: () -> Unit
) {
    val sessionsState by vm.liveSports.sessionsState.collectAsStateWithLifecycle()
    val rankingsState by vm.liveSports.rankingsState.collectAsStateWithLifecycle()
    val selectedSessionId by vm.liveSports.selectedSessionId.collectAsStateWithLifecycle()
    val eventsState by vm.liveSports.selectedSessionEventsState.collectAsStateWithLifecycle()
    val aiState by vm.liveSports.aiState.collectAsStateWithLifecycle()
    val busy by vm.liveSports.busy.collectAsStateWithLifecycle()
    val feedback by vm.feedbackBanner.collectAsStateWithLifecycle()

    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    val sessions = (sessionsState as? UiState.Success)?.data ?: emptyList()
    val rankings = (rankingsState as? UiState.Success)?.data ?: emptyList()
    val events = (eventsState as? UiState.Success)?.data ?: emptyList()
    val selectedSession = remember(sessions, selectedSessionId) {
        sessions.firstOrNull { it.id == selectedSessionId }
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0=Sesiones, 1=TOP Jugadores
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<LiveSportsEvent?>(null) }

    val canNavigateUpToList = activeTab == 0 && selectedSession != null
    BackHandler {
        if (canNavigateUpToList) vm.liveSports.selectSession(null) else onClose()
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = WelcomeMidnightNavy.copy(alpha = 0.90f),
                    titleContentColor = WelcomeTextPrimary,
                    navigationIconContentColor = WelcomeTextPrimary
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (canNavigateUpToList) vm.liveSports.selectSession(null) else onClose()
                        },
                        modifier = Modifier.testTag("live_sports_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (canNavigateUpToList) "Volver a sesiones LIVE" else "Volver al panel profesor"
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Sensors, contentDescription = null, tint = WelcomeElectricCyan)
                        Column {
                            Text(
                                text = stringResource(R.string.live_sports_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = WelcomeTextPrimary
                            )
                            Text(
                                text = if (selectedSession != null && activeTab == 0) selectedSession.groupName else stringResource(R.string.live_sports_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = WelcomeTextMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!feedback.isNullOrBlank()) {
                Surface(color = StatusInProgressBg, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            feedback.orEmpty(),
                            color = StatusInProgressFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { vm.dismissFeedback() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("OK")
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).widthIn(max = 720.dp).fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("live_sports_screen"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilterChip(
                                selected = activeTab == 0,
                                onClick = { activeTab = 0 },
                                leadingIcon = { Icon(Icons.Default.Sensors, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text("${stringResource(R.string.live_sports_tab_sessions)} (${sessions.size})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = WelcomeSurfaceElevated,
                                    labelColor = WelcomeTextSecondary,
                                    selectedContainerColor = WelcomeElectricViolet,
                                    selectedLabelColor = WelcomeTextPrimary
                                ),
                                modifier = Modifier.testTag("live_tab_sessions")
                            )
                            val pendingCount = rankings.count { it.status == "PENDING_APPROVAL" }
                            FilterChip(
                                selected = activeTab == 1,
                                onClick = { activeTab = 1 },
                                leadingIcon = { Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = {
                                    Text(
                                        if (pendingCount > 0) "${stringResource(R.string.live_sports_tab_rankings)} ($pendingCount)"
                                        else stringResource(R.string.live_sports_tab_rankings)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = WelcomeSurfaceElevated,
                                    labelColor = WelcomeTextSecondary,
                                    selectedContainerColor = WelcomeElectricViolet,
                                    selectedLabelColor = WelcomeTextPrimary
                                ),
                                modifier = Modifier.testTag("live_tab_rankings")
                            )
                        }
                    }

                    if (activeTab == 0) {
                        if (selectedSession != null) {
                            item {
                                ActiveLiveSessionView(
                                    session = selectedSession,
                                    events = events,
                                    aiState = aiState,
                                    busy = busy,
                                    onStart = { secs -> vm.liveSports.startSession(selectedSession, secs) },
                                    onPause = { secs -> vm.liveSports.pauseSession(selectedSession, secs) },
                                    onFinish = { secs, genTop -> vm.liveSports.finishSession(selectedSession, secs, events, genTop) },
                                    onRecordEvent = { p, m, note -> vm.liveSports.recordEvent(selectedSession, p, m, note) },
                                    onCorrectEvent = { ev -> editingEvent = ev },
                                    onAnalyzeAi = { isFinal -> vm.liveSports.runAiAnalysis(selectedSession, events, isFinal) }
                                )
                            }
                        } else {
                            item { LiveTrackingModeBanner() }
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = WelcomeSurfaceDark,
                                    border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.2f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Default.VideocamOff, contentDescription = null, tint = WelcomeTextMuted)
                                        Text(
                                            text = stringResource(R.string.live_sports_av_unavailable),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = WelcomeTextMuted,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            item {
                                Button(
                                    onClick = { showCreateDialog = true },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag("create_live_session_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.live_sports_new_session),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            when (sessionsState) {
                                UiState.Loading -> {
                                    item {
                                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(color = WelcomeElectricCyan)
                                        }
                                    }
                                }
                                is UiState.Error -> {
                                    item {
                                        DarkEmptyCard(
                                            title = "No se pudieron cargar las sesiones",
                                            subtitle = (sessionsState as UiState.Error).message
                                        )
                                    }
                                }
                                is UiState.Success -> {
                                    if (sessions.isEmpty()) {
                                        item {
                                            DarkEmptyCard(
                                                title = "Aún no tienes sesiones LIVE",
                                                subtitle = "Crea tu primera sesión para registrar estadísticas en tiempo real y generar el TOP provisional con IA para tus grupos asignados."
                                            )
                                        }
                                    } else {
                                        items(sessions, key = { it.id }) { sess ->
                                            LiveSessionSummaryCard(
                                                session = sess,
                                                onOpen = { vm.liveSports.selectSession(sess.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            LiveSportsRankingsView(
                                reports = rankings,
                                disciplines = disciplines,
                                groups = groups,
                                canApprove = true,
                                busy = busy,
                                onApprove = { rep -> vm.liveSports.approveRanking(rep) },
                                onReject = { rep, reason -> vm.liveSports.rejectRanking(rep, reason) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateLiveSessionDialog(
            role = vm.currentUser.parsedRole,
            actorUid = vm.currentUser.userId,
            disciplines = disciplines,
            groups = groups,
            students = students,
            onDismiss = { showCreateDialog = false },
            onCreate = { title, type, discId, discName, grp, participants ->
                vm.liveSports.createSession(
                    title = title,
                    activityType = type,
                    disciplineId = discId,
                    disciplineName = discName,
                    group = grp,
                    participants = participants,
                    onCreated = { showCreateDialog = false }
                )
            }
        )
    }

    editingEvent?.let { ev ->
        CorrectLiveEventDialog(
            event = ev,
            onDismiss = { editingEvent = null },
            onSave = { delta, note, voidEv, reason ->
                vm.liveSports.correctOrVoidEvent(
                    event = ev,
                    newValueDelta = delta,
                    newNote = note,
                    voidEvent = voidEv,
                    reason = reason,
                    onDone = { editingEvent = null }
                )
            }
        )
    }
}

@Composable
private fun LiveSessionSummaryCard(
    session: LiveSportsSession,
    onOpen: () -> Unit
) {
    val status = session.parsedStatus
    val border = when (status) {
        LiveSessionStatus.LIVE -> SportRed.copy(alpha = 0.85f)
        LiveSessionStatus.PAUSED -> GoldAccent.copy(alpha = 0.6f)
        LiveSessionStatus.DRAFT -> WelcomeElectricBlue.copy(alpha = 0.45f)
        LiveSessionStatus.FINISHED -> WelcomeBorderSoft.copy(alpha = 0.2f)
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark),
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("live_session_card_${session.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiveStatusPill(status = status)
                Text(
                    text = "${session.sessionDate} · ${LiveSportsEngine.formatDuration(session.elapsedSeconds)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = WelcomeTextMuted
                )
            }
            Text(
                text = session.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = WelcomeTextPrimary
            )
            Text(
                text = "${session.parsedActivityType.spanishLabel} · ${session.disciplineName.ifBlank { session.disciplineId }} · ${session.groupName}",
                style = MaterialTheme.typography.bodySmall,
                color = WelcomeTextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${session.participants.size} jugador(es) · ${session.totalEvents} evento(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = WelcomeElectricCyan
                )
                Text(
                    text = if (status == LiveSessionStatus.FINISHED) "Ver resumen →" else "Abrir sesión →",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (status == LiveSessionStatus.LIVE) WelcomeElectricVioletBright else WelcomeVioletGlow
                )
            }
        }
    }
}
