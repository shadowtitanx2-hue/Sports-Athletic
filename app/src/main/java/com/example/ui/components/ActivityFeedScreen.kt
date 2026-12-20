package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.ActivityFeedItem
import com.example.util.ActivityFeedType

/**
 * Institutional recent activity feed (distinct from immutable `auditLogs`).
 */
@Composable
fun ActivityFeedScreen(
    items: List<ActivityFeedItem>,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var selectedType by remember { mutableStateOf<ActivityFeedType?>(null) }
    val filtered = remember(items, selectedType) {
        items.filter { selectedType == null || it.type == selectedType }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Actividad Reciente",
                subtitle = "Novedades autorizadas (separado de auditoría)",
                onBack = onBack,
                backTag = "activity_feed_back_button"
            )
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
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SalInfoBanner(
                    icon = Icons.Default.Info,
                    title = "Fuente operativa, no auditoría",
                    body = "Este feed resume comunicados, sesiones, convocatorias, resultados, vídeos y logros autorizados. La bitácora inmutable de auditoría permanece separada para administración.",
                    accent = WelcomeElectricCyan
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedType == null,
                        onClick = { selectedType = null },
                        label = { Text("Todo") },
                        colors = salDarkChipColors(),
                        modifier = Modifier.testTag("activity_filter_all")
                    )
                    ActivityFeedType.entries.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = if (selectedType == t) null else t },
                            label = { Text(t.labelEs) },
                            colors = salDarkChipColors(),
                            modifier = Modifier.testTag("activity_filter_${t.name.lowercase()}")
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            SalEmptyStateCard(
                                icon = Icons.Default.DynamicFeed,
                                title = "Sin actividad reciente",
                                subtitle = "Cuando se publiquen comunicados, sesiones o resultados aparecerán aquí."
                            )
                        }
                    } else {
                        items(filtered, key = { it.id }) { entry ->
                            SalDarkCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SalStatusPill(entry.type.labelEs, if (entry.type == ActivityFeedType.ACHIEVEMENT) GoldAccent else WelcomeElectricCyan)
                                    Text(entry.dateIso.takeIf { it != "0000-00-00" } ?: "", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                                }
                                Text(entry.title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                if (entry.subtitle.isNotBlank()) {
                                    Text(entry.subtitle, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("Ref.: ${entry.referenceId}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
