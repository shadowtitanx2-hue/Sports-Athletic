package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.FeeStatus
import com.example.model.NotificationCategory
import com.example.model.SportEvaluation
import com.example.model.UnifiedCalendarItem
import com.example.model.UserNotification
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.mutableIntStateOf
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportSurface
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime
import kotlinx.coroutines.launch

@Composable
fun FeeStatusBadge(status: FeeStatus) {
    val semantic = when (status) {
        FeeStatus.PAGADO -> SalSemanticStatus.ACTIVE
        FeeStatus.PENDIENTE -> SalSemanticStatus.PENDING
        FeeStatus.VENCIDO -> SalSemanticStatus.ERROR
        FeeStatus.EN_REVISION -> SalSemanticStatus.INFO
        FeeStatus.RECHAZADO -> SalSemanticStatus.ERROR
    }
    SalSemanticBadge(status = semantic, label = status.spanishLabel)
}

@Composable
fun NotificationCenterSection(
    notifications: List<UserNotification>,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: (() -> Unit)? = null,
    onOpenRelatedEntity: ((UserNotification) -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val prefs = remember(context) { com.example.data.LocalPreferencesStore(context) }
    val mutedCategories by prefs.mutedNotificationCategories.collectAsStateWithLifecycle(
        initialValue = emptySet()
    )
    var selectedCategory by remember { mutableStateOf<NotificationCategory?>(null) }
    var selectedQuickFilter by remember { mutableStateOf("ALL") }
    var showMutePrefs by remember { mutableStateOf(false) }

    val sorted = remember(notifications, selectedCategory, selectedQuickFilter, mutedCategories) {
        notifications
            .distinctBy { it.dedupeKey.ifBlank { it.id } }
            .filter { selectedCategory != null || it.parsedCategory.name !in mutedCategories }
            .filter { selectedCategory == null || it.parsedCategory == selectedCategory }
            .filter { notif ->
                when (selectedQuickFilter) {
                    "UNREAD" -> !notif.isRead
                    "READ" -> notif.isRead
                    "AVISOS" -> notif.parsedCategory in setOf(NotificationCategory.EVENT, NotificationCategory.REMINDER, NotificationCategory.ADMINISTRATIVE) &&
                        (notif.relatedEntityType == "announcements" || notif.targetTab.equals("ANNOUNCEMENTS", ignoreCase = true) || notif.parsedCategory == NotificationCategory.EVENT)
                    "DEPORTES" -> notif.parsedCategory in setOf(
                        NotificationCategory.SPORTS,
                        NotificationCategory.TOURNAMENTS,
                        NotificationCategory.CALL_UPS,
                        NotificationCategory.VIDEOS,
                        NotificationCategory.EVALUATIONS,
                        NotificationCategory.ACHIEVEMENTS
                    )
                    "ENTRENAMIENTOS" -> notif.parsedCategory in setOf(
                        NotificationCategory.TRAININGS,
                        NotificationCategory.SCHEDULE_CHANGE,
                        NotificationCategory.CALENDAR,
                        NotificationCategory.ATTENDANCE
                    )
                    "ADMIN" -> notif.parsedCategory in setOf(
                        NotificationCategory.ADMINISTRATIVE,
                        NotificationCategory.FINANCIAL,
                        NotificationCategory.PAYMENT_CONFIRMATION
                    )
                    else -> true
                }
            }
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
    }
    val unreadCount = remember(notifications) {
        notifications.distinctBy { it.dedupeKey.ifBlank { it.id } }.count { !it.isRead }
    }
    var visibleCount by remember(selectedCategory, selectedQuickFilter) { mutableIntStateOf(15) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (unreadCount > 0) Icons.Default.NotificationsActive else Icons.Default.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text("Centro de Notificaciones", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            SalSemanticBadge(
                status = if (unreadCount > 0) SalSemanticStatus.WARNING else SalSemanticStatus.ACTIVE,
                label = if (unreadCount > 0) "$unreadCount sin leer" else "Al día"
            )
        }

        Text(
            "Alertas deportivas, administrativas, financieras y eventos. No es mensajería ni chat.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (unreadCount > 0 && onMarkAllRead != null) {
            OutlinedButton(
                onClick = onMarkAllRead,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("mark_all_notifications_read_button")
            ) {
                Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Marcar todas como leídas ($unreadCount)")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "ALL" to "Todas",
                "UNREAD" to "No leídas",
                "READ" to "Leídas",
                "AVISOS" to "Avisos",
                "DEPORTES" to "Deportes",
                "ENTRENAMIENTOS" to "Entrenamientos",
                "ADMIN" to "Administración"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = selectedQuickFilter == key && selectedCategory == null,
                    onClick = {
                        selectedQuickFilter = key
                        selectedCategory = null
                    },
                    label = { Text(label) },
                    modifier = Modifier.testTag("notif_filter_${key.lowercase()}")
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NotificationCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = {
                        selectedCategory = if (selectedCategory == cat) null else cat
                        if (selectedCategory != null) selectedQuickFilter = "ALL"
                    },
                    label = { Text(cat.spanishLabel) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = { showMutePrefs = !showMutePrefs },
                modifier = Modifier.heightIn(min = 48.dp).testTag("notif_mute_prefs_toggle")
            ) {
                Text(if (showMutePrefs) "Ocultar silenciadas" else "Silenciar categorías (${mutedCategories.size})")
            }
        }
        if (showMutePrefs) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                NotificationCategory.entries.forEach { cat ->
                    val isMuted = cat.name in mutedCategories
                    FilterChip(
                        selected = isMuted,
                        onClick = { scope.launch { prefs.toggleMutedNotificationCategory(cat.name) } },
                        label = { Text(if (isMuted) "Silenciada: ${cat.spanishLabel}" else cat.spanishLabel) }
                    )
                }
            }
        }

        if (sorted.isEmpty()) {
            EmptyStateCard(
                title = "Sin notificaciones",
                subtitle = "Aquí aparecerán tus avisos categorizados, recordatorios y confirmaciones.",
                icon = Icons.Default.Notifications
            )
        } else {
            val shown = remember(sorted, visibleCount) { sorted.take(visibleCount) }
            shown.forEach { notif ->
                val timestampPe = remember(notif.createdAt) {
                    notif.createdAt?.let { LimaTime.formatTimestampPe(it) } ?: ""
                }
                val canOpenEntity = onOpenRelatedEntity != null &&
                    (notif.targetTab.isNotBlank() || notif.relatedEntityType.isNotBlank())
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (notif.isRead) {
                            SportSurface
                        } else {
                            GoldAccent.copy(alpha = 0.12f)
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (notif.isRead) SportOutline else GoldAccent.copy(alpha = 0.55f)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                SalSemanticBadge(SalSemanticStatus.INFO, label = notif.parsedCategory.spanishLabel)
                                val inferredPriority = notif.priority.uppercase().takeIf { it != "NORMAL" } ?: when (notif.parsedCategory) {
                                    NotificationCategory.SCHEDULE_CHANGE -> "ALTA"
                                    NotificationCategory.PAYMENT_CONFIRMATION, NotificationCategory.CALL_UPS -> "ALTA"
                                    else -> ""
                                }
                                if (inferredPriority.isNotBlank()) {
                                    SalSemanticBadge(
                                        status = if (inferredPriority == "URGENT") SalSemanticStatus.ERROR else SalSemanticStatus.WARNING,
                                        label = inferredPriority
                                    )
                                }
                            }
                            val dateMeta = listOfNotNull(
                                notif.eventDateLabel.takeIf { it.isNotBlank() },
                                timestampPe.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (dateMeta.isNotBlank()) {
                                Text(dateMeta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(notif.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(notif.message, style = MaterialTheme.typography.bodyMedium)
                        if (!notif.isRead || canOpenEntity) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canOpenEntity) {
                                    TextButton(
                                        onClick = { onOpenRelatedEntity?.invoke(notif) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("open_notif_${notif.id}")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Abrir")
                                    }
                                }
                                if (!notif.isRead) {
                                    OutlinedButton(
                                        onClick = { onMarkRead(notif.id) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("mark_notif_read_${notif.id}")
                                    ) {
                                        Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Marcar leída")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            SalPaginatedListFooter(
                shownCount = shown.size,
                totalCount = sorted.size,
                pageSize = 15,
                itemLabel = "notificaciones",
                onLoadMore = { visibleCount += 15 }
            )
        }
    }
}

enum class CalendarViewMode(val labelEs: String) {
    MONTH("Mes"),
    WEEK("Semana"),
    DAY("Día")
}

@Composable
fun UnifiedCalendarSection(
    items: List<UnifiedCalendarItem>,
    title: String = "Calendario Institucional Unificado",
    groups: List<com.example.model.TrainingGroup> = emptyList(),
    disciplines: List<com.example.model.Discipline> = emptyList(),
    sessions: List<com.example.model.ClassSession> = emptyList()
) {
    var viewMode by remember { mutableStateOf(CalendarViewMode.MONTH) }
    var anchorDateIso by remember { mutableStateOf(LimaTime.todayDateStr()) }
    var showChangeHistory by remember { mutableStateOf(false) }
    var selectedType by remember { mutableStateOf("TODOS") }
    var selectedGroupId by remember { mutableStateOf("") }
    var selectedDisciplineId by remember { mutableStateOf("") }
    val types = remember(items) { listOf("TODOS") + items.map { it.typeLabel }.distinct() }
    val filtered = remember(items, selectedType, selectedGroupId, selectedDisciplineId, viewMode, anchorDateIso) {
        val windowStart = when (viewMode) {
            CalendarViewMode.MONTH -> "${anchorDateIso.take(7)}-01"
            CalendarViewMode.WEEK -> anchorDateIso
            CalendarViewMode.DAY -> anchorDateIso
        }
        val windowEnd = when (viewMode) {
            CalendarViewMode.MONTH -> "${anchorDateIso.take(7)}-31"
            CalendarViewMode.WEEK -> LimaTime.addDaysToDateStr(anchorDateIso, 6)
            CalendarViewMode.DAY -> anchorDateIso
        }
        items.filter {
            val inWindow = it.dateIso in windowStart..windowEnd
            inWindow &&
                (selectedType == "TODOS" || it.typeLabel == selectedType) &&
                (selectedGroupId.isBlank() || it.groupId == selectedGroupId || it.groupId.isBlank()) &&
                (selectedDisciplineId.isBlank() || it.disciplineId == selectedDisciplineId || it.disciplineId.isBlank())
        }.sortedBy { it.dateIso }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CalendarViewMode.entries.forEach { mode ->
                FilterChip(
                    selected = viewMode == mode,
                    onClick = { viewMode = mode },
                    label = { Text(mode.labelEs) },
                    modifier = Modifier.testTag("calendar_mode_${mode.name.lowercase()}")
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = {
                    val delta = when (viewMode) {
                        CalendarViewMode.MONTH -> -30
                        CalendarViewMode.WEEK -> -7
                        CalendarViewMode.DAY -> -1
                    }
                    anchorDateIso = LimaTime.addDaysToDateStr(anchorDateIso, delta)
                },
                modifier = Modifier.testTag("calendar_prev_button")
            ) { Text("Anterior") }
            Text(
                text = when (viewMode) {
                    CalendarViewMode.MONTH -> anchorDateIso.take(7)
                    CalendarViewMode.WEEK -> "Desde ${LimaTime.formatSpanishDate(anchorDateIso)}"
                    CalendarViewMode.DAY -> LimaTime.formatSpanishDate(anchorDateIso)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            TextButton(
                onClick = {
                    val delta = when (viewMode) {
                        CalendarViewMode.MONTH -> 30
                        CalendarViewMode.WEEK -> 7
                        CalendarViewMode.DAY -> 1
                    }
                    anchorDateIso = LimaTime.addDaysToDateStr(anchorDateIso, delta)
                },
                modifier = Modifier.testTag("calendar_next_button")
            ) { Text("Siguiente") }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            types.forEach { t ->
                FilterChip(
                    selected = selectedType == t,
                    onClick = { selectedType = t },
                    label = { Text(t) }
                )
            }
        }
        if (groups.size > 1 || disciplines.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (groups.size > 1) {
                    FilterChip(
                        selected = selectedGroupId.isBlank(),
                        onClick = { selectedGroupId = "" },
                        label = { Text("Todos los grupos") }
                    )
                    groups.forEach { g ->
                        FilterChip(
                            selected = selectedGroupId == g.id,
                            onClick = { selectedGroupId = if (selectedGroupId == g.id) "" else g.id },
                            label = { Text(g.name) }
                        )
                    }
                }
                if (disciplines.size > 1) {
                    disciplines.forEach { d ->
                        FilterChip(
                            selected = selectedDisciplineId == d.id,
                            onClick = { selectedDisciplineId = if (selectedDisciplineId == d.id) "" else d.id },
                            label = { Text(d.name) }
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            EmptyStateCard(
                title = "Agenda sin actividades para ${viewMode.labelEs.lowercase()}",
                subtitle = "Los entrenamientos, eventos, partidos y vencimientos aparecerán en orden cronológico."
            )
        } else {
            filtered.forEach { item ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (item.isHighlight) GoldAccent.copy(alpha = 0.12f) else SportSurface
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (item.isHighlight) GoldAccent.copy(alpha = 0.55f) else SportOutline
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                LimaTime.formatSpanishDate(item.dateIso),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            SalSemanticBadge(
                                status = if (item.isHighlight) SalSemanticStatus.WARNING else SalSemanticStatus.INFO,
                                label = item.typeLabel
                            )
                        }
                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${item.timeLabel} · ${item.subtitle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        val historyItems = remember(items, sessions) {
            val fromSessions = sessions.filter {
                it.parsedStatus == com.example.model.SessionStatus.CANCELLED || it.originalSessionId.isNotBlank()
            }.map { s ->
                val tag = if (s.parsedStatus == com.example.model.SessionStatus.CANCELLED) "CANCELADA" else "REPROGRAMADA"
                val ref = s.originalSessionId.ifBlank { s.id }
                "${s.sessionDate} · [$tag] ${s.groupName} (ID: $ref)${if (s.cancelReason.isNotBlank()) " — ${s.cancelReason}" else ""}"
            }
            val fromUnified = items.filter {
                it.typeLabel.contains("cancel", ignoreCase = true) ||
                    it.subtitle.contains("cancel", ignoreCase = true) ||
                    it.typeLabel.contains("cambio", ignoreCase = true)
            }.map { "${it.dateIso} · [${it.typeLabel}] ${it.title} (ID: ${it.id})" }
            (fromSessions + fromUnified).distinct().sortedDescending().take(20)
        }
        if (historyItems.isNotEmpty()) {
            OutlinedButton(
                onClick = { showChangeHistory = !showChangeHistory },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("calendar_history_toggle")
            ) {
                Text(if (showChangeHistory) "Ocultar historial de cambios" else "Historial de cambios / cancelaciones (${historyItems.size})")
            }
            if (showChangeHistory) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        historyItems.forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EvaluationEvolutionChart(
    evaluations: List<SportEvaluation>,
    modifier: Modifier = Modifier
) {
    val ordered = remember(evaluations) { evaluations.sortedBy { it.evaluationDate } }
    if (ordered.isEmpty()) {
        EmptyStateCard(
            title = "Sin evaluaciones registradas aún",
            subtitle = "Aquí verás la evolución de tus puntajes técnicos, tácticos, físicos y de actitud."
        )
        return
    }
    val lineColor = MaterialTheme.colorScheme.primary
    val pointColor = MaterialTheme.colorScheme.tertiary
    Card(modifier = modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Evolución de Progreso (sobre 20)", style = MaterialTheme.typography.titleMedium)
                val latest = ordered.last()
                SalSemanticBadge(SalSemanticStatus.ACTIVE, label = "Último: ${latest.overallScore}/20")
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                val pad = 16f
                val w = (size.width - pad * 2).coerceAtLeast(1f)
                val h = (size.height - pad * 2).coerceAtLeast(1f)
                // Baseline 10/20 and 20/20 guides
                drawLine(Color.Gray.copy(alpha = 0.25f), Offset(pad, pad), Offset(size.width - pad, pad), strokeWidth = 1.5f)
                drawLine(Color.Gray.copy(alpha = 0.25f), Offset(pad, pad + h * 0.5f), Offset(size.width - pad, pad + h * 0.5f), strokeWidth = 1.5f)
                drawLine(Color.Gray.copy(alpha = 0.25f), Offset(pad, size.height - pad), Offset(size.width - pad, size.height - pad), strokeWidth = 1.5f)

                if (ordered.size == 1) {
                    val y = size.height - pad - ((ordered.first().overallScore / 20.0).toFloat().coerceIn(0f, 1f) * h)
                    drawCircle(pointColor, radius = 9f, center = Offset(size.width / 2f, y))
                } else {
                    val path = Path()
                    val stepX = w / (ordered.size - 1)
                    ordered.forEachIndexed { idx, ev ->
                        val x = pad + idx * stepX
                        val y = size.height - pad - ((ev.overallScore / 20.0).toFloat().coerceIn(0f, 1f) * h)
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = lineColor, style = Stroke(width = 5f, cap = StrokeCap.Round))
                    ordered.forEachIndexed { idx, ev ->
                        val x = pad + idx * stepX
                        val y = size.height - pad - ((ev.overallScore / 20.0).toFloat().coerceIn(0f, 1f) * h)
                        drawCircle(pointColor, radius = 7f, center = Offset(x, y))
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(ordered.first().periodLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (ordered.size > 1) {
                    Text(ordered.last().periodLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
