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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.model.AcademyEvent
import com.example.model.Announcement
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.SportsTvItem
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.Tournament
import com.example.model.TrainingGroup
import com.example.model.UserRole
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.InternalSearchAndActivityEngine
import com.example.util.SearchEntityType

@Composable
fun InternalSearchScreen(
    role: UserRole,
    currentUid: String,
    currentGroupId: String,
    students: List<StudentProfile>,
    groups: List<TrainingGroup>,
    teachers: List<TeacherProfile>,
    disciplines: List<Discipline>,
    tournaments: List<Tournament>,
    announcements: List<Announcement>,
    sessions: List<ClassSession>,
    videos: List<SportsTvItem>,
    events: List<AcademyEvent>,
    onNavigateModule: (ExpansionModuleKey) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<SearchEntityType?>(null) }

    val results = remember(
        role, currentUid, currentGroupId, query, selectedType,
        students, groups, teachers, disciplines, tournaments, announcements, sessions, videos, events
    ) {
        InternalSearchAndActivityEngine.searchAuthorized(
            role = role,
            currentUid = currentUid,
            currentGroupId = currentGroupId,
            query = query,
            typeFilter = selectedType,
            students = students,
            groups = groups,
            teachers = teachers,
            disciplines = disciplines,
            tournaments = tournaments,
            announcements = announcements,
            sessions = sessions,
            videos = videos,
            events = events
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Buscador Interno",
                subtitle = "Resultados filtrados según tu rol autorizado",
                onBack = onBack,
                backTag = "internal_search_back_button"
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
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Buscar grupos, torneos, avisos, vídeos...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = WelcomeElectricCyan) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Limpiar búsqueda", tint = WelcomeTextMuted)
                            }
                        }
                    },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("internal_search_input")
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
                        modifier = Modifier.testTag("search_filter_all")
                    )
                    SearchEntityType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = if (selectedType == type) null else type },
                            label = { Text(type.labelEs) },
                            colors = salDarkChipColors(),
                            modifier = Modifier.testTag("search_filter_${type.name.lowercase()}")
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        query.trim().length < 2 -> item {
                            SalEmptyStateCard(
                                icon = Icons.Default.Search,
                                title = "Escribe al menos 2 caracteres",
                                subtitle = "Solo se muestran registros autorizados para tu rol. Nunca se exponen datos privados de otros deportistas."
                            )
                        }
                        results.isEmpty() -> item {
                            SalEmptyStateCard(
                                icon = Icons.Default.Search,
                                title = "Sin coincidencias",
                                subtitle = "Prueba con otro término o cambia el filtro de categoría."
                            )
                        }
                        else -> items(results, key = { it.id }) { item ->
                            SalDarkCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SalStatusPill(item.type.labelEs, WelcomeElectricCyan)
                                    if (item.dateLabel.isNotBlank()) {
                                        Text(item.dateLabel, color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                                    } else if (item.badge.isNotBlank()) {
                                        SalStatusPill(item.badge, GoldAccent)
                                    }
                                }
                                Text(item.title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                if (item.subtitle.isNotBlank()) {
                                    Text(item.subtitle, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                                item.targetModuleKey?.let { target ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(
                                            onClick = { onNavigateModule(target) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Abrir módulo", color = WelcomeElectricCyan)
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
