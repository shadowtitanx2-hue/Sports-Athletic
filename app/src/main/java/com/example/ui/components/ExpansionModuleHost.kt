package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.EngagementRepository
import com.example.data.TournamentsRepository
import com.example.model.AcademySettings
import com.example.model.AchievementApprovalStatus
import com.example.model.GuardianLinkStatus
import com.example.model.SportsTvItem
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TournamentTeam
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.admin.AdminGuardianLinksScreen
import com.example.ui.admin.AdminInstitutionalDashboardScreen
import com.example.ui.admin.AdminInventoryScreen
import com.example.ui.teacher.QuickVideoRecorderScreen
import com.example.ui.teacher.SportsAiHubScreen
import com.example.ui.teacher.TeamManagementScreen
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportSurfaceElevated
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.InternalSearchAndActivityEngine
import com.example.util.ReportDataSnapshot
import com.example.util.TrainingAndAdminIntelligenceEngine
import com.example.viewmodel.AcademySessionViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch

enum class ExpansionModuleKey {
    INSTITUTIONAL_DASHBOARD,
    TOURNAMENTS,
    TEAM_MANAGEMENT,
    INVENTORY,
    ACHIEVEMENTS,
    CHALLENGES,
    SPORTS_TV,
    QUICK_VIDEO_RECORD,
    SEASON_ANALYTICS,
    QR_ATTENDANCE,
    QR_CHECKIN,
    SPORTS_AI,
    GUARDIAN_LINKS,
    REPORTS_CENTER,
    INTERNAL_SEARCH,
    ACTIVITY_FEED
}

data class SalModuleShortcut(
    val key: ExpansionModuleKey,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color = WelcomeElectricCyan,
    val testTag: String
)

/**
 * Compact 2-column shortcut grid designed to sit cleanly inside a parent LazyColumn
 * without nested scrolling. Every tile meets the >= 48.dp minimum touch target.
 */
@Composable
fun SalModuleShortcutStrip(
    heading: String,
    items: List<SalModuleShortcut>,
    onSelect: (ExpansionModuleKey) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = heading,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { item ->
                    Surface(
                        onClick = { onSelect(item.key) },
                        color = SportSurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, SportOutline),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 68.dp)
                            .testTag(item.testTag)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = item.accent.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = item.accent,
                                    modifier = Modifier.padding(7.dp).size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = WelcomeTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WelcomeTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun UnauthorizedModuleFallback(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(salDarkBackgroundBrush())) {
        SalDarkTopBar(title = "Acceso restringido", onBack = onBack)
        Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            SalAdaptiveContainer(maxWidth = 480.dp) {
                SalPermissionDeniedCard(
                    title = "Sin permisos para este módulo",
                    subtitle = "Tu rol actual no tiene autorización para acceder a esta sección.",
                    onBack = onBack
                )
            }
        }
    }
}

/**
 * Unified, role-gated host for Phases 2–13 expansion screens.
 * Collects StateFlows lazily per active module to keep Firestore listeners minimal.
 */
@Composable
fun ExpansionModuleOverlayHost(
    module: ExpansionModuleKey,
    vm: AcademySessionViewModel,
    onNavigateModule: (ExpansionModuleKey) -> Unit = {},
    onBack: () -> Unit
) {
    val role = vm.currentUser.parsedRole
    val isAdmin = role.isAdminAccess
    val isTeacher = role == UserRole.TEACHER
    val isStudent = role == UserRole.STUDENT
    val uid = vm.currentUser.userId

    when (module) {
        ExpansionModuleKey.INSTITUTIONAL_DASHBOARD -> {
            if (!isAdmin) { UnauthorizedModuleFallback(onBack); return }
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val teachers = (vm.teachersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val inventory = (vm.inventory.itemsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val links = (vm.guardian.allLinksState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val auditLogs = (vm.auditLogsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sportsTvItems = (vm.engagement.sportsTvState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            AdminInstitutionalDashboardScreen(
                students = students,
                teachers = teachers,
                groups = groups,
                disciplines = disciplines,
                attendance = attendance,
                fees = fees,
                tournaments = tournaments,
                inventory = inventory,
                pendingAchievements = achievements.count { it.parsedApprovalStatus == AchievementApprovalStatus.PENDING },
                activeGuardianLinks = links.count { it.status == GuardianLinkStatus.ACTIVE.name },
                sessions = sessions,
                announcements = announcements,
                auditLogs = auditLogs,
                categories = categories,
                evaluations = evaluations,
                matches = matches,
                callUps = callUps,
                sportsTvItems = sportsTvItems,
                onOpenInventory = { onNavigateModule(ExpansionModuleKey.INVENTORY) },
                onOpenAchievements = { onNavigateModule(ExpansionModuleKey.ACHIEVEMENTS) },
                onOpenGuardians = { onNavigateModule(ExpansionModuleKey.GUARDIAN_LINKS) },
                onOpenTournaments = { onNavigateModule(ExpansionModuleKey.TOURNAMENTS) },
                onOpenReportsCenter = { onNavigateModule(ExpansionModuleKey.REPORTS_CENTER) },
                onFeedback = vm::reportActionMessage,
                onBack = onBack
            )
        }

        ExpansionModuleKey.TOURNAMENTS -> {
            val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val selectedId by vm.competition.selectedTournamentId.collectAsStateWithLifecycle()
            val teams = (vm.competition.selectedTeamsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val matches = (vm.competition.selectedMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val busy by vm.competition.busy.collectAsStateWithLifecycle()
            val coachedGroupIds = remember(groups, uid) {
                groups.filter { it.coachUid == uid }.map { it.id }.toSet()
            }
            TournamentsScreen(
                tournaments = tournaments,
                selectedTournamentId = selectedId,
                selectedTeams = teams,
                selectedMatches = matches,
                disciplines = disciplines,
                categories = categories,
                groups = groups,
                isAdmin = isAdmin,
                coachedGroupIds = coachedGroupIds,
                busy = busy,
                onSelectTournament = vm.competition::selectTournament,
                onSaveTournament = { t -> vm.competition.saveTournament(t) },
                onRegisterTeam = { t, team, existing -> vm.competition.registerTeam(t, team, existing) },
                onDeleteTeam = vm.competition::deleteTeam,
                onGenerateFixture = vm.competition::generateFixture,
                onRecordResult = { m, h, a, notes -> vm.competition.recordMatchResult(m, h, a, notes, coachedGroupIds) },
                onBack = onBack
            )
        }

        ExpansionModuleKey.TEAM_MANAGEMENT -> {
            val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val lineups = (vm.competition.lineupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val busy by vm.competition.busy.collectAsStateWithLifecycle()
            TeamManagementScreen(
                callUps = callUps,
                lineups = lineups,
                groups = groups,
                students = students,
                disciplines = disciplines,
                canManage = isAdmin || isTeacher,
                busy = busy,
                onSaveCallUp = { c, g -> vm.competition.saveCallUp(c, g) },
                onUpdateCallUpStatus = vm.competition::updateCallUpStatus,
                onSaveLineup = { l, g -> vm.competition.saveLineup(l, g) },
                onPublishLineup = vm.competition::publishLineup,
                onDeleteDraft = vm.competition::deleteDraft,
                onBack = onBack
            )
        }

        ExpansionModuleKey.INVENTORY -> {
            if (!isAdmin) { UnauthorizedModuleFallback(onBack); return }
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            AdminInventoryScreen(
                coordinator = vm.inventory,
                groups = groups,
                onFeedback = vm::reportActionMessage,
                onBack = onBack
            )
        }

        ExpansionModuleKey.ACHIEVEMENTS -> {
            val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            AchievementsHallOfFameScreen(
                role = role,
                currentUid = uid,
                coordinator = vm.engagement,
                achievements = achievements,
                students = students,
                groups = groups,
                attendance = attendance,
                evaluations = evaluations,
                matches = matches,
                callUps = callUps,
                onBack = onBack
            )
        }

        ExpansionModuleKey.CHALLENGES -> {
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            AcademyChallengeScreen(
                role = role,
                coordinator = vm.engagement,
                groups = groups,
                disciplines = disciplines,
                students = students,
                onBack = onBack
            )
        }

        ExpansionModuleKey.SPORTS_TV -> {
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val busy by vm.engagement.busy.collectAsStateWithLifecycle()
            SportsTvScreen(
                role = role,
                userGroupId = vm.currentUser.groupId,
                itemsState = vm.engagement.sportsTvState,
                busy = busy,
                groups = groups,
                disciplines = disciplines,
                onSaveItem = if (isAdmin || isTeacher) { item, done -> vm.engagement.saveSportsTvItem(item, done) } else null,
                onOpenQuickRecorder = if (isAdmin || isTeacher) { { onNavigateModule(ExpansionModuleKey.QUICK_VIDEO_RECORD) } } else null,
                onFeedback = vm::reportActionMessage,
                onBack = onBack
            )
        }

        ExpansionModuleKey.QUICK_VIDEO_RECORD -> {
            if (!isAdmin && !isTeacher) { UnauthorizedModuleFallback(onBack); return }
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            QuickVideoRecorderScreen(
                groups = groups,
                sessions = sessions,
                onFeedback = vm::reportActionMessage,
                onBack = onBack
            )
        }

        ExpansionModuleKey.SEASON_ANALYTICS -> {
            val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            SeasonAnalyticsScreen(
                title = if (isStudent) "Mi Evolución Deportiva" else "Evolución y Temporadas",
                attendance = attendance,
                evaluations = evaluations,
                groups = groups,
                disciplines = disciplines,
                studentUidFilter = if (isStudent) uid else "",
                students = students,
                tournaments = tournaments,
                matches = matches,
                sessions = sessions,
                achievements = achievements,
                canExport = isAdmin || isTeacher,
                onFeedback = vm::reportActionMessage,
                onBack = onBack
            )
        }

        ExpansionModuleKey.QR_ATTENDANCE -> {
            if (!isAdmin && !isTeacher) { UnauthorizedModuleFallback(onBack); return }
            val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            TeacherQrAttendanceScreen(
                coordinator = vm.qrAttendance,
                sessions = sessions,
                onFeedback = vm::reportActionMessage,
                onBack = onBack
            )
        }

        ExpansionModuleKey.QR_CHECKIN -> {
            if (!isStudent) { UnauthorizedModuleFallback(onBack); return }
            val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            StudentQrCheckInScreen(
                coordinator = vm.qrAttendance,
                recentAttendance = attendance,
                onBack = onBack
            )
        }

        ExpansionModuleKey.SPORTS_AI -> {
            if (!isAdmin && !isTeacher && !isStudent) { UnauthorizedModuleFallback(onBack); return }
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            if (isStudent) {
                SportsAiHubScreen(
                    stateFlow = vm.sportsAiState,
                    groups = emptyList(),
                    disciplines = disciplines,
                    students = emptyList(),
                    sportsTvItems = emptyList(),
                    role = role,
                    sessions = emptyList(),
                    inconsistencies = emptyList(),
                    onGenerateWithContext = { task, disc, grp, prompt, ctx ->
                        vm.generateSportsAiDraft(task, disc, grp, prompt, ctx)
                    },
                    onGenerate = { task, disc, grp, prompt ->
                        vm.generateSportsAiDraft(task, disc, grp, prompt)
                    },
                    onFeedback = vm::reportActionMessage,
                    onBack = onBack
                )
            } else {
                val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                val sportsTvItems = (vm.engagement.sportsTvState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                val inconsistencies = if (isAdmin) {
                    val teachers = (vm.teachersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                    val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                    val fees = (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                    val allUsers = (vm.allUsersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
                    remember(students, teachers, groups, sessions, attendance, fees, allUsers) {
                        TrainingAndAdminIntelligenceEngine.detectInstitutionalInconsistencies(
                            students = students,
                            teachers = teachers,
                            groups = groups,
                            sessions = sessions,
                            attendance = attendance,
                            fees = fees,
                            users = allUsers
                        )
                    }
                } else {
                    emptyList()
                }
                SportsAiHubScreen(
                    stateFlow = vm.sportsAiState,
                    groups = groups,
                    disciplines = disciplines,
                    students = students,
                    sportsTvItems = sportsTvItems,
                    role = role,
                    sessions = sessions,
                    inconsistencies = inconsistencies,
                    sessionPlanStateFlow = vm.sessionPlanDraftState,
                    trainingAnalysisStateFlow = vm.trainingAnalysisState,
                    onGenerateSessionPlan = { discName, durationMin, objective, material ->
                        vm.generateEditableSessionPlan(
                            disciplineName = discName,
                            categoryLabel = "",
                            durationMinutes = durationMin,
                            focusObjective = objective,
                            availableMaterial = material
                        )
                    },
                    onSaveSessionPlanDraft = vm::saveGeneratedSessionPlanAsDraft,
                    onAnalyzeSession = vm::analyzeTrainingSession,
                    onSummarizeSessionWithAi = vm::summarizeTrainingAnalysisWithAi,
                    onGenerateWithContext = { task, disc, grp, prompt, ctx ->
                        vm.generateSportsAiDraft(task, disc, grp, prompt, ctx)
                    },
                    onGenerate = { task, disc, grp, prompt ->
                        vm.generateSportsAiDraft(task, disc, grp, prompt)
                    },
                    onFeedback = vm::reportActionMessage,
                    onBack = onBack
                )
            }
        }

        ExpansionModuleKey.GUARDIAN_LINKS -> {
            if (!isAdmin) { UnauthorizedModuleFallback(onBack); return }
            val links = (vm.guardian.allLinksState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val users = (vm.allUsersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val settings = (vm.appSettingsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: AcademySettings()
            val busy by vm.guardian.busy.collectAsStateWithLifecycle()
            AdminGuardianLinksScreen(
                links = links,
                users = users,
                students = students,
                remotePortalEnabled = settings.parentPortalEnabled,
                busy = busy,
                onCreateLink = { g, s, rel, notes, verify ->
                    vm.guardian.createOrVerifyLink(g, s, rel, notes, verify)
                },
                onSetStatus = vm.guardian::setLinkStatus,
                onToggleRemoteFlag = vm.guardian::toggleRemotePortalFlag,
                onBack = onBack
            )
        }

        ExpansionModuleKey.REPORTS_CENTER -> {
            if (!isAdmin && !isTeacher) { UnauthorizedModuleFallback(onBack); return }
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val teachers = (vm.teachersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val evaluations = (vm.expansion.evaluationsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val fees = if (isAdmin) {
                (vm.expansion.studentFeesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            } else emptyList()
            val inventory = if (isAdmin) {
                (vm.inventory.itemsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            } else emptyList()
            val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sportsTvItems = (vm.engagement.sportsTvState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val snapshot = remember(
                students, teachers, groups, disciplines, categories, sessions,
                attendance, evaluations, achievements, tournaments, matches,
                callUps, fees, inventory, announcements, sportsTvItems
            ) {
                ReportDataSnapshot(
                    students = students,
                    teachers = teachers,
                    groups = groups,
                    disciplines = disciplines,
                    categories = categories,
                    sessions = sessions,
                    attendance = attendance,
                    evaluations = evaluations,
                    achievements = achievements,
                    tournaments = tournaments,
                    matches = matches,
                    callUps = callUps,
                    fees = fees,
                    inventory = inventory,
                    announcements = announcements,
                    sportsTvItems = sportsTvItems,
                    auditLogs = emptyList()
                )
            }
            ReportsCenterScreen(
                role = role,
                data = snapshot,
                onFeedback = vm::reportActionMessage,
                onBack = onBack
            )
        }

        ExpansionModuleKey.INTERNAL_SEARCH -> {
            if (!isAdmin && !isTeacher && !isStudent) { UnauthorizedModuleFallback(onBack); return }
            val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val teachers = (vm.teachersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val tournaments = (vm.competition.tournamentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val videos = (vm.engagement.sportsTvState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val events = (vm.eventsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            InternalSearchScreen(
                role = role,
                currentUid = uid,
                currentGroupId = vm.currentUser.groupId,
                students = students,
                groups = groups,
                teachers = teachers,
                disciplines = disciplines,
                tournaments = tournaments,
                announcements = announcements,
                sessions = sessions,
                videos = videos,
                events = events,
                onNavigateModule = onNavigateModule,
                onBack = onBack
            )
        }

        ExpansionModuleKey.ACTIVITY_FEED -> {
            if (!isAdmin && !isTeacher && !isStudent) { UnauthorizedModuleFallback(onBack); return }
            val announcements = (vm.announcementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val callUps = (vm.competition.callUpsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val matches = (vm.competition.allMatchesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val sportsTv = (vm.engagement.sportsTvState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val achievements = (vm.expansion.achievementsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
            val feedItems = remember(role, uid, vm.currentUser.groupId, announcements, sessions, callUps, matches, sportsTv, achievements) {
                InternalSearchAndActivityEngine.buildRecentActivityFeed(
                    role = role,
                    currentUid = uid,
                    announcements = announcements,
                    sessions = sessions,
                    callUps = callUps,
                    matches = matches,
                    sportsTv = sportsTv,
                    achievements = achievements,
                    currentGroupId = vm.currentUser.groupId
                )
            }
            ActivityFeedScreen(
                items = feedItems,
                onBack = onBack
            )
        }
    }
}

/**
 * Read-only public guest overlay for Torneos Públicos and SPORTS TV Público.
 * Instantiates Firestore repositories strictly on demand so uninitialized test trees stay safe.
 */
@Composable
fun PublicExpansionOverlay(
    showTournaments: Boolean,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    if (showTournaments) {
        val repo = remember(context) { runCatching { TournamentsRepository(context) }.getOrNull() }
        var tournaments by remember { mutableStateOf<List<Tournament>>(emptyList()) }
        var selectedId by remember { mutableStateOf("") }
        var teams by remember { mutableStateOf<List<TournamentTeam>>(emptyList()) }
        var matches by remember { mutableStateOf<List<TournamentMatch>>(emptyList()) }

        LaunchedEffect(repo) {
            if (repo == null) return@LaunchedEffect
            repo.observePublicTournaments()
                .catch { e -> if (e is CancellationException) throw e }
                .collect { tournaments = it }
        }
        LaunchedEffect(repo, selectedId) {
            if (repo == null || selectedId.isBlank()) {
                teams = emptyList()
                return@LaunchedEffect
            }
            repo.observeTeams(selectedId, UserRole.GUEST)
                .catch { e -> if (e is CancellationException) throw e; emit(emptyList()) }
                .collect { teams = it }
        }
        LaunchedEffect(repo, selectedId) {
            if (repo == null || selectedId.isBlank()) {
                matches = emptyList()
                return@LaunchedEffect
            }
            repo.observeMatches(selectedId, UserRole.GUEST)
                .catch { e -> if (e is CancellationException) throw e; emit(emptyList()) }
                .collect { matches = it }
        }

        TournamentsScreen(
            tournaments = tournaments,
            selectedTournamentId = selectedId,
            selectedTeams = teams,
            selectedMatches = matches,
            disciplines = emptyList(),
            categories = emptyList(),
            groups = emptyList(),
            isAdmin = false,
            coachedGroupIds = emptySet(),
            busy = false,
            onSelectTournament = { selectedId = it },
            onSaveTournament = {},
            onRegisterTeam = { _, _, _ -> },
            onDeleteTeam = {},
            onGenerateFixture = { _, _, _ -> },
            onRecordResult = { _, _, _, _ -> },
            onBack = onBack
        )
    } else {
        val repo = remember(context) { runCatching { EngagementRepository(context) }.getOrNull() }
        val tvStateFlow = remember { MutableStateFlow<UiState<List<SportsTvItem>>>(UiState.Loading) }
        LaunchedEffect(repo) {
            if (repo == null) {
                tvStateFlow.value = UiState.Success(emptyList())
                return@LaunchedEffect
            }
            repo.observePublicSportsTv()
                .catch { e ->
                    if (e is CancellationException) throw e
                    tvStateFlow.value = UiState.Success(emptyList())
                }
                .collect { tvStateFlow.value = UiState.Success(it) }
        }
        SportsTvScreen(
            role = UserRole.GUEST,
            userGroupId = "",
            itemsState = tvStateFlow,
            busy = false,
            groups = emptyList(),
            onSaveItem = null,
            onFeedback = onFeedback,
            onBack = onBack
        )
    }
    }
}
