package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AchievementApprovalStatus
import com.example.model.AchievementCategory
import com.example.model.BadgeTier
import com.example.model.StudentAchievement
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.EngagementEngine
import com.example.viewmodel.EngagementCoordinator

/**
 * Phase 5: Achievements, Medals & Hall of Fame screen.
 * Teachers propose achievements in PENDING state; admins approve, publish, and promote to Hall of Fame.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AchievementsHallOfFameScreen(
    role: UserRole,
    currentUid: String,
    coordinator: EngagementCoordinator,
    achievements: List<StudentAchievement>,
    students: List<StudentProfile>,
    groups: List<TrainingGroup>,
    attendance: List<com.example.model.AttendanceRecord> = emptyList(),
    evaluations: List<com.example.model.SportEvaluation> = emptyList(),
    matches: List<com.example.model.TournamentMatch> = emptyList(),
    callUps: List<com.example.model.TeamCallUp> = emptyList(),
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val isAdmin = role.isAdminAccess
    val canPropose = isAdmin || role == UserRole.TEACHER
    val hofState by coordinator.hallOfFameState.collectAsStateWithLifecycle()
    val busy by coordinator.busy.collectAsStateWithLifecycle()

    val tabs = remember(isAdmin) {
        if (isAdmin) listOf("Hall of Fame", "Logros", "Pendientes")
        else listOf("Hall of Fame", "Mis logros")
    }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedCategory by remember { mutableStateOf<AchievementCategory?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val hofList = (hofState as? UiState.Success)?.data.orEmpty()
    val visibleAchievements = remember(achievements, role, currentUid, selectedCategory) {
        achievements.filter { a ->
            val roleOk = when {
                isAdmin -> true
                role == UserRole.TEACHER -> true
                else -> EngagementEngine.canStudentSeeAchievement(currentUid, a)
            }
            val catOk = selectedCategory == null || a.parsedCategory == selectedCategory
            roleOk && catOk
        }.sortedByDescending { it.awardedDate }
    }
    val pendingList = remember(achievements) {
        achievements.filter { it.parsedApprovalStatus == AchievementApprovalStatus.PENDING }
            .sortedByDescending { it.awardedDate }
    }
    val filteredHof = remember(hofList, selectedCategory) {
        hofList.filter { selectedCategory == null || it.parsedCategory == selectedCategory }
    }
    val suggestedProposals = remember(canPropose, students, attendance, evaluations, matches, callUps, achievements) {
        if (!canPropose || (attendance.isEmpty() && evaluations.isEmpty() && matches.isEmpty() && callUps.isEmpty())) {
            emptyList()
        } else {
            com.example.util.RankingAndAchievementEngine.detectAchievementProposals(
                students = students,
                attendance = attendance,
                evaluations = evaluations,
                matches = matches,
                callUps = callUps,
                existingAchievements = achievements
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Logros y Hall of Fame",
                subtitle = "Medallas, constancia y mérito deportivo",
                onBack = onBack,
                backTag = "achievements_back_button"
            )
        },
        floatingActionButton = {
            if (canPropose) {
                FloatingActionButton(
                    onClick = { showCreateDialog = true },
                    containerColor = WelcomeElectricViolet,
                    contentColor = WelcomeTextPrimary,
                    modifier = Modifier.testTag("achievements_add_fab")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = if (isAdmin) "Otorgar logro" else "Proponer logro"
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(salDarkBackgroundBrush())
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 860.dp)
            ) {
                TabRow(
                    selectedTabIndex = selectedTab.coerceIn(0, tabs.lastIndex),
                    containerColor = WelcomeMidnightNavy,
                    contentColor = WelcomeElectricVioletBright
                ) {
                    tabs.forEachIndexed { idx, label ->
                        val badgeSuffix = if (idx == 2 && pendingList.isNotEmpty()) " (${pendingList.size})" else ""
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            modifier = Modifier.testTag("achievements_tab_$idx"),
                            text = {
                                Text(
                                    text = "$label$badgeSuffix",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (selectedTab == idx) WelcomeTextPrimary else WelcomeTextMuted
                                )
                            }
                        )
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("Todas") },
                            colors = salDarkChipColors(),
                            modifier = Modifier.testTag("achievements_cat_all")
                        )
                    }
                    items(AchievementCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat.spanishLabel) },
                            colors = salDarkChipColors(),
                            modifier = Modifier.testTag("achievements_cat_${cat.name.lowercase()}")
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        SalInfoBanner(
                            icon = Icons.Default.Info,
                            title = "Criterios éticos de reconocimiento",
                            body = "Los logros reconocen exclusivamente mérito deportivo, asistencia, puntualidad, constancia y objetivos formativos. Se bloquean menciones físicas o médicas.",
                            accent = WelcomeElectricCyan
                        )
                    }

                    if (canPropose && suggestedProposals.isNotEmpty() && selectedTab != 0) {
                        item {
                            SalDarkCard(accentColor = GoldAccent.copy(alpha = 0.65f)) {
                                Text(
                                    "Propuestas sugeridas automáticamente (${suggestedProposals.size})",
                                    color = WelcomeTextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Detectadas desde registros reales. Ningún logro se publica sin aprobación explícita.",
                                    color = WelcomeTextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                suggestedProposals.take(5).forEach { prop ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${prop.studentName} — ${prop.title}", color = WelcomeTextPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                            Text("${prop.evidenceLabel} · ${prop.category.spanishLabel}", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(
                                            enabled = !busy,
                                            onClick = {
                                                coordinator.proposeOrGrantAchievement(
                                                    studentUid = prop.studentUid,
                                                    studentName = prop.studentName,
                                                    groupId = prop.groupId,
                                                    disciplineId = prop.disciplineId,
                                                    title = prop.title,
                                                    description = prop.description,
                                                    category = prop.category,
                                                    tier = prop.tier,
                                                    seasonLabel = prop.seasonLabel,
                                                    eventLabel = "Detección automática revisada"
                                                )
                                            },
                                            modifier = Modifier.testTag("approve_suggested_${prop.id}")
                                        ) {
                                            Text(if (isAdmin) "Aprobar" else "Proponer", color = GoldAccent)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    when (selectedTab) {
                        0 -> {
                            when (hofState) {
                                is UiState.Loading -> item {
                                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = GoldAccent)
                                    }
                                }
                                is UiState.Error -> item {
                                    SalEmptyStateCard(
                                        icon = Icons.Default.EmojiEvents,
                                        title = "No se pudo cargar el Hall of Fame",
                                        subtitle = (hofState as UiState.Error).message
                                    )
                                }
                                is UiState.Success -> {
                                    if (filteredHof.isEmpty()) {
                                        item {
                                            SalEmptyStateCard(
                                                icon = Icons.Default.EmojiEvents,
                                                title = "Hall of Fame vacío",
                                                subtitle = "Aún no hay reconocimientos destacados publicados en esta categoría."
                                            )
                                        }
                                    } else {
                                        items(filteredHof, key = { "hof_${it.id}" }) { item ->
                                            AchievementCard(
                                                item = item,
                                                isAdmin = isAdmin,
                                                busy = busy,
                                                onReview = { st, pub, hof ->
                                                    coordinator.reviewAchievement(item.id, st, pub, hof)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (visibleAchievements.isEmpty()) {
                                item {
                                    SalEmptyStateCard(
                                        icon = Icons.Default.MilitaryTech,
                                        title = "Sin logros registrados",
                                        subtitle = "Los reconocimientos aprobados y publicados aparecerán aquí."
                                    )
                                }
                            } else {
                                items(visibleAchievements, key = { "ach_${it.id}" }) { item ->
                                    AchievementCard(
                                        item = item,
                                        isAdmin = isAdmin,
                                        busy = busy,
                                        onReview = { st, pub, hof ->
                                            coordinator.reviewAchievement(item.id, st, pub, hof)
                                        }
                                    )
                                }
                            }
                        }

                        2 -> {
                            if (pendingList.isEmpty()) {
                                item {
                                    SalEmptyStateCard(
                                        icon = Icons.Default.CheckCircle,
                                        title = "Sin propuestas pendientes",
                                        subtitle = "Todas las propuestas docentes han sido revisadas."
                                    )
                                }
                            } else {
                                items(pendingList, key = { "pend_${it.id}" }) { item ->
                                    AchievementCard(
                                        item = item,
                                        isAdmin = isAdmin,
                                        busy = busy,
                                        onReview = { st, pub, hof ->
                                            coordinator.reviewAchievement(item.id, st, pub, hof)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        ProposeAchievementDialog(
            isAdmin = isAdmin,
            students = students,
            groups = groups,
            busy = busy,
            onDismiss = { showCreateDialog = false },
            onSubmit = { stu, grpId, title, desc, cat, tier, season, event, hof ->
                coordinator.proposeOrGrantAchievement(
                    studentUid = stu.userId,
                    studentName = stu.fullName.ifBlank { stu.userId },
                    groupId = grpId,
                    disciplineId = stu.disciplineId,
                    title = title,
                    description = desc,
                    category = cat,
                    tier = tier,
                    seasonLabel = season,
                    eventLabel = event,
                    hallOfFame = hof,
                    onDone = { showCreateDialog = false }
                )
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AchievementCard(
    item: StudentAchievement,
    isAdmin: Boolean,
    busy: Boolean,
    onReview: (AchievementApprovalStatus, Boolean, Boolean) -> Unit
) {
    val tierColor = when (item.parsedTier) {
        BadgeTier.BRONZE -> Color(0xFFCD7F32)
        BadgeTier.SILVER -> Color(0xFFC0C8D8)
        BadgeTier.GOLD -> GoldAccent
        BadgeTier.PLATINUM -> WelcomeElectricCyan
    }
    val statusColor = when (item.parsedApprovalStatus) {
        AchievementApprovalStatus.APPROVED -> Color(0xFF22C55E)
        AchievementApprovalStatus.PENDING -> GoldAccent
        AchievementApprovalStatus.REJECTED -> SportRed
    }

    SalDarkCard(accentColor = if (item.hallOfFame) GoldAccent.copy(alpha = 0.7f) else tierColor.copy(alpha = 0.45f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (item.hallOfFame) Icons.Default.EmojiEvents else Icons.Default.MilitaryTech,
                contentDescription = null,
                tint = tierColor,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = WelcomeTextPrimary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "${item.studentName} · ${item.seasonLabel.ifBlank { item.periodLabel }}",
                    color = WelcomeTextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            SalStatusPill(text = item.parsedTier.spanishLabel, accent = tierColor)
        }

        if (item.description.isNotBlank()) {
            Text(text = item.description, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SalStatusPill(text = item.parsedCategory.spanishLabel, accent = WelcomeElectricBlue)
            SalStatusPill(text = item.parsedApprovalStatus.spanishLabel, accent = statusColor)
            if (item.hallOfFame) {
                SalStatusPill(text = "Hall of Fame", accent = GoldAccent)
            }
            if (item.eventLabel.isNotBlank()) {
                SalStatusPill(text = item.eventLabel, accent = WelcomeElectricVioletBright)
            }
        }

        Text(
            text = "Fecha: ${item.awardedDate} · Registrado por: ${item.awardedByName.ifBlank { "Academia" }}",
            color = WelcomeTextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        if (isAdmin && item.id.isNotBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (item.parsedApprovalStatus != AchievementApprovalStatus.APPROVED) {
                    Button(
                        onClick = { onReview(AchievementApprovalStatus.APPROVED, true, false) },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusInProgressFg),
                        modifier = Modifier.testTag("achievement_approve_${item.id}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Aprobar")
                    }
                    OutlinedButton(
                        onClick = { onReview(AchievementApprovalStatus.REJECTED, false, false) },
                        enabled = !busy,
                        modifier = Modifier.testTag("achievement_reject_${item.id}")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = SportRed)
                        Spacer(Modifier.size(4.dp))
                        Text("Rechazar", color = SportRed)
                    }
                } else {
                    OutlinedButton(
                        onClick = { onReview(AchievementApprovalStatus.APPROVED, true, !item.hallOfFame) },
                        enabled = !busy,
                        modifier = Modifier.testTag("achievement_hof_${item.id}")
                    ) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldAccent)
                        Spacer(Modifier.size(4.dp))
                        Text(
                            if (item.hallOfFame) "Quitar de Hall of Fame" else "Destacar en Hall of Fame",
                            color = GoldAccent
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProposeAchievementDialog(
    isAdmin: Boolean,
    students: List<StudentProfile>,
    groups: List<TrainingGroup>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        student: StudentProfile,
        groupId: String,
        title: String,
        description: String,
        category: AchievementCategory,
        tier: BadgeTier,
        season: String,
        event: String,
        hallOfFame: Boolean
    ) -> Unit
) {
    var selectedStudent by remember { mutableStateOf(students.firstOrNull()) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AchievementCategory.SPORT_MERIT) }
    var tier by remember { mutableStateOf(BadgeTier.GOLD) }
    var season by remember { mutableStateOf("2026") }
    var eventLabel by remember { mutableStateOf("") }
    var hallOfFame by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = {
            Text(
                text = if (isAdmin) "Otorgar reconocimiento" else "Proponer logro (requiere aprobación)",
                color = WelcomeTextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Selecciona deportista",
                    color = WelcomeTextSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
                if (students.isEmpty()) {
                    Text(
                        text = "No hay deportistas disponibles en tu alcance.",
                        color = SportRed,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(students.take(40), key = { it.userId.ifBlank { it.id } }) { stu ->
                            FilterChip(
                                selected = selectedStudent?.userId == stu.userId,
                                onClick = { selectedStudent = stu },
                                label = { Text(stu.fullName.ifBlank { stu.userId }, maxLines = 1) },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; validationError = null },
                    label = { Text("Título del logro *") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("achievement_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it; validationError = null },
                    label = { Text("Motivo deportivo / descripción") },
                    minLines = 2,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Categoría", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AchievementCategory.entries.forEach { c ->
                        FilterChip(
                            selected = category == c,
                            onClick = { category = c },
                            label = { Text(c.spanishLabel) },
                            colors = salDarkChipColors()
                        )
                    }
                }
                Text("Nivel de medalla", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BadgeTier.entries.forEach { t ->
                        FilterChip(
                            selected = tier == t,
                            onClick = { tier = t },
                            label = { Text(t.spanishLabel) },
                            colors = salDarkChipColors()
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = season,
                        onValueChange = { season = it },
                        label = { Text("Temporada") },
                        singleLine = true,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = eventLabel,
                        onValueChange = { eventLabel = it },
                        label = { Text("Evento (opc.)") },
                        singleLine = true,
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (isAdmin) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Publicar en Hall of Fame", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                        Switch(checked = hallOfFame, onCheckedChange = { hallOfFame = it })
                    }
                } else {
                    Text(
                        text = "Las propuestas docentes se guardan como pendientes hasta ser aprobadas por administración.",
                        color = WelcomeBorderSoft,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (validationError != null) {
                    Text(validationError!!, color = SportRed, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && selectedStudent != null,
                onClick = {
                    val err = EngagementEngine.validateAchievementProposal(title, description)
                    if (err != null) {
                        validationError = err
                        return@Button
                    }
                    val stu = selectedStudent ?: return@Button
                    val grpId = stu.groupId.ifBlank {
                        groups.firstOrNull { stu.userId in it.studentUids }?.id.orEmpty()
                    }
                    if (!isAdmin && grpId.isBlank()) {
                        validationError = "El deportista debe pertenecer a uno de tus grupos asignados."
                        return@Button
                    }
                    onSubmit(stu, grpId, title, description, category, tier, season, eventLabel, hallOfFame)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.testTag("achievement_save_button")
            ) {
                Text(if (isAdmin) "Otorgar" else "Enviar propuesta")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = WelcomeTextSecondary)
            }
        }
    )
}
