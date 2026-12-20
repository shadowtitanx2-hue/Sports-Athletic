package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AchievementCategory
import com.example.model.Category
import com.example.model.Discipline
import com.example.model.SportsTopCategory
import com.example.model.SportsTopEntry
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime

@Composable
fun SportsTopsSection(
    entries: List<SportsTopEntry>,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    categories: List<Category>,
    role: UserRole,
    currentUid: String,
    topsEnabledForRole: Boolean,
    onRecomputeAsAdmin: ((String) -> Unit)? = null,
    onGrantRecognition: ((studentUid: String, studentName: String, groupId: String, disciplineId: String, title: String, desc: String, cat: AchievementCategory) -> Unit)? = null
) {
    var selectedTab by remember { mutableStateOf(SportsTopCategory.GENERAL) }
    var selectedGroupId by remember { mutableStateOf("ALL") }
    var selectedDisciplineId by remember { mutableStateOf("ALL") }
    var selectedCategoryId by remember { mutableStateOf("ALL") }
    var selectedPeriod by remember { mutableStateOf("ALL") }
    var periodInput by remember { mutableStateOf("2026-Q4") }
    var awardTarget by remember { mutableStateOf<SportsTopEntry?>(null) }
    val availablePeriods = remember(entries) {
        entries.map { it.periodLabel.trim() }.filter { it.isNotBlank() }.distinct().sortedDescending()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = NavyPrimary),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldAccent)
                        Text("SPORTS TOPS", style = MaterialTheme.typography.titleLarge, color = GoldAccent, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge("Métricas Reales", GoldContainer, NavyPrimary)
                        val adv = com.example.security.FeatureFlags.ADVANCED_RANKINGS_ENABLED
                        StatusBadge(
                            if (adv) "Avanzado ON" else "Avanzado OFF",
                            if (adv) StatusInProgressBg else StatusModifiedBg,
                            if (adv) StatusInProgressFg else StatusModifiedFg
                        )
                    }
                }
                Text(
                    "Rankings deduplicados de desempeño deportivo sin exposición de datos sensibles. Las observaciones de IA nunca alteran puntajes oficiales ni el historial.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
        }

        if (!topsEnabledForRole && !role.isAdminAccess) {
            EmptyStateCard(
                title = "Rankings ocultos temporalmente",
                subtitle = "La administración ha restringido la visibilidad pública de SPORTS TOPS en este momento."
            )
            return
        }

        if (role.isAdminAccess && onRecomputeAsAdmin != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Control de cálculo y publicación", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = periodInput,
                            onValueChange = { periodInput = it },
                            label = { Text("Periodo") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onRecomputeAsAdmin(periodInput.ifBlank { "Periodo Actual" }) },
                            modifier = Modifier.testTag("recompute_sports_tops_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Recalcular")
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SportsTopCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedTab == cat,
                    onClick = { selectedTab = cat },
                    label = { Text(cat.spanishLabel) },
                    modifier = Modifier.testTag("tops_tab_${cat.name.lowercase()}")
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedGroupId == "ALL",
                onClick = { selectedGroupId = "ALL" },
                label = { Text("Todos los grupos") }
            )
            groups.forEach { grp ->
                FilterChip(
                    selected = selectedGroupId == grp.id,
                    onClick = { selectedGroupId = grp.id },
                    label = { Text(grp.name) }
                )
            }
        }

        if (disciplines.isNotEmpty() || categories.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedDisciplineId == "ALL",
                    onClick = { selectedDisciplineId = "ALL" },
                    label = { Text("Todas disciplinas") }
                )
                disciplines.forEach { d ->
                    FilterChip(
                        selected = selectedDisciplineId == d.id,
                        onClick = { selectedDisciplineId = d.id },
                        label = { Text(d.name) }
                    )
                }
                categories.forEach { c ->
                    FilterChip(
                        selected = selectedCategoryId == c.id,
                        onClick = { selectedCategoryId = if (selectedCategoryId == c.id) "ALL" else c.id },
                        label = { Text(c.name) }
                    )
                }
            }
        }

        if (availablePeriods.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedPeriod == "ALL",
                    onClick = { selectedPeriod = "ALL" },
                    label = { Text("Todos periodos") },
                    modifier = Modifier.testTag("tops_period_all")
                )
                availablePeriods.forEach { period ->
                    FilterChip(
                        selected = selectedPeriod == period,
                        onClick = { selectedPeriod = period },
                        label = { Text(period) },
                        modifier = Modifier.testTag("tops_period_${period.lowercase()}")
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().testTag("tops_methodology_card")
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Text("Metodología y criterios oficiales", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                    StatusBadge(
                        if (selectedPeriod == "ALL") "Todos" else selectedPeriod,
                        StatusScheduledBg,
                        StatusScheduledFg
                    )
                }
                Text(
                    "Asistencia 45% · Puntualidad 25% · Progreso 20% · Reconocimientos 10%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Última actualización: ${LimaTime.todayDateStr()} · Las propuestas de IA no se incorporan automáticamente.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (selectedDisciplineId == "ALL" && disciplines.size > 1) {
            Surface(
                color = StatusModifiedBg,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("tops_cross_discipline_warning")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = StatusModifiedFg, modifier = Modifier.size(18.dp))
                    Text(
                        "Aviso metodológico: no se mezclan puntuaciones de distintas disciplinas sin metodología aprobada. Selecciona una disciplina específica.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusModifiedFg
                    )
                }
            }
        }

        val filtered = remember(entries, selectedGroupId, selectedDisciplineId, selectedCategoryId, selectedPeriod, selectedTab) {
            entries.filter { e ->
                (selectedGroupId == "ALL" || e.groupId == selectedGroupId) &&
                    (selectedDisciplineId == "ALL" || e.disciplineId == selectedDisciplineId) &&
                    (selectedCategoryId == "ALL" || e.categoryId == selectedCategoryId) &&
                    (selectedPeriod == "ALL" || e.periodLabel.trim() == selectedPeriod)
            }.sortedByDescending { entry ->
                metricValue(entry, selectedTab)
            }
        }

        val ownRankIdx = filtered.indexOfFirst { it.studentUid == currentUid }
        if (role == UserRole.STUDENT && ownRankIdx >= 0) {
            val me = filtered[ownRankIdx]
            Card(colors = CardDefaults.cardColors(containerColor = StatusScheduledBg)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Tu posición actual: #${ownRankIdx + 1}", style = MaterialTheme.typography.titleMedium, color = StatusScheduledFg, fontWeight = FontWeight.Bold)
                        Text("${selectedTab.spanishLabel}: ${metricLabel(me, selectedTab)}", style = MaterialTheme.typography.bodyMedium, color = StatusScheduledFg)
                    }
                    StatusBadge(me.groupName, Color.White, NavyPrimary)
                }
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateCard(
                title = "Sin registros de ranking aún",
                subtitle = "Cuando se publiquen asistencias, evaluaciones y logros, Administración podrá generar los rankings del periodo."
            )
        } else {
            val topMax = filtered.maxOf { metricValue(it, selectedTab) }.coerceAtLeast(1.0)
            filtered.forEachIndexed { index, entry ->
                val isSelf = entry.studentUid == currentUid
                val rank = index + 1
                val medalColor = when (rank) {
                    1 -> GoldAccent
                    2 -> Color(0xFFB0BEC5)
                    3 -> BasketballOrange
                    else -> MaterialTheme.colorScheme.primary
                }
                val value = metricValue(entry, selectedTab)
                val barColor = MaterialTheme.colorScheme.primary
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelf) StatusInProgressBg else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(color = medalColor, shape = RoundedCornerShape(10.dp)) {
                                    Text(
                                        "#$rank",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (rank == 1) NavyPrimary else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        if (isSelf) "${entry.displayName} (Tú)" else entry.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isSelf) StatusInProgressFg else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "${entry.groupName} · ${entry.periodLabel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                metricLabel(entry, selectedTab),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                        ) {
                            drawRoundRect(
                                color = barColor.copy(alpha = 0.14f),
                                cornerRadius = CornerRadius(6f, 6f),
                                size = Size(size.width, size.height)
                            )
                            val fraction = (value / topMax).toFloat().coerceIn(0.05f, 1f)
                            drawRoundRect(
                                color = if (rank <= 3) medalColor else barColor,
                                cornerRadius = CornerRadius(6f, 6f),
                                size = Size(size.width * fraction, size.height)
                            )
                        }

                        if ((role.isAdminAccess || role == UserRole.TEACHER) && onGrantRecognition != null) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                OutlinedButton(
                                    onClick = { awardTarget = entry },
                                    modifier = Modifier.testTag("grant_recognition_${entry.studentUid}")
                                ) {
                                    Icon(Icons.Default.MilitaryTech, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Otorgar reconocimiento")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    awardTarget?.let { target ->
        GrantRecognitionDialog(
            studentName = target.displayName,
            onDismiss = { awardTarget = null },
            onConfirm = { title, desc, category ->
                onGrantRecognition?.invoke(
                    target.studentUid,
                    target.displayName,
                    target.groupId,
                    target.disciplineId,
                    title,
                    desc,
                    category
                )
                awardTarget = null
            }
        )
    }
}

private fun metricValue(entry: SportsTopEntry, category: SportsTopCategory): Double = when (category) {
    SportsTopCategory.GENERAL -> entry.participationScore
    SportsTopCategory.ATTENDANCE -> entry.attendanceRate
    SportsTopCategory.CONSTANCY -> entry.constancyStreak.toDouble()
    SportsTopCategory.PUNCTUALITY -> entry.punctualityRate
    SportsTopCategory.PARTICIPATION -> entry.participationScore
    SportsTopCategory.PROGRESS -> entry.progressScore
    SportsTopCategory.RECOGNITIONS -> entry.recognitionsCount.toDouble()
}

private fun metricLabel(entry: SportsTopEntry, category: SportsTopCategory): String = when (category) {
    SportsTopCategory.GENERAL -> "${entry.participationScore} pts"
    SportsTopCategory.ATTENDANCE -> "${entry.attendanceRate}%"
    SportsTopCategory.CONSTANCY -> "${entry.constancyStreak} ses."
    SportsTopCategory.PUNCTUALITY -> "${entry.punctualityRate}%"
    SportsTopCategory.PARTICIPATION -> "${entry.participationScore} pts"
    SportsTopCategory.PROGRESS -> "${entry.progressScore}/20"
    SportsTopCategory.RECOGNITIONS -> "${entry.recognitionsCount} logros"
}

@Composable
fun GrantRecognitionDialog(
    studentName: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, desc: String, category: AchievementCategory) -> Unit
) {
    var title by remember { mutableStateOf("Deportista Destacado") }
    var desc by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AchievementCategory.SPORT_MERIT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Star, contentDescription = null, tint = GoldAccent)
                Text("Reconocer a $studentName")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título del logro") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Motivo o mérito deportivo") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AchievementCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.spanishLabel) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, desc, category) },
                modifier = Modifier.testTag("confirm_grant_recognition_button")
            ) {
                Text("Otorgar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
