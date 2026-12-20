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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.LocalPreferencesStore
import com.example.model.Discipline
import com.example.model.SportsTvCategory
import com.example.model.SportsTvContentType
import com.example.model.SportsTvItem
import com.example.model.SportsTvLifecycleStatus
import com.example.model.SportsTvVisibility
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserRole
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.EngagementEngine
import com.example.util.ExternalIntentHelper
import com.example.util.LimaTime
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Phase 7: SPORTS TV hub.
 * Clearly separates statistical live tracking, external audiovisual streams (strictly blocked for
 * minors and unverified consent; no embedded fake player or dead buttons), and recaps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SportsTvScreen(
    role: UserRole,
    userGroupId: String,
    itemsState: StateFlow<UiState<List<SportsTvItem>>>,
    busy: Boolean = false,
    groups: List<TrainingGroup> = emptyList(),
    disciplines: List<Discipline> = emptyList(),
    onSaveItem: ((SportsTvItem, () -> Unit) -> Unit)? = null,
    onOpenQuickRecorder: (() -> Unit)? = null,
    onFeedback: (String) -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsStore = remember(context) { LocalPreferencesStore(context) }
    val favoriteIds by prefsStore.sportsTvFavoriteIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val historyIds by prefsStore.sportsTvHistoryIds.collectAsStateWithLifecycle(initialValue = emptyList())
    val isAdmin = role.isAdminAccess
    val canCreate = (isAdmin || role == UserRole.TEACHER) && onSaveItem != null
    val state by itemsState.collectAsStateWithLifecycle()

    val tabs = remember {
        listOf(
            SportsTvContentType.STATISTICAL_LIVE to "En vivo estadístico",
            SportsTvContentType.REAL_STREAM to "Transmisión audiovisual",
            SportsTvContentType.RECAP_RECORDED to "Resúmenes"
        )
    }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(SportsTvCategory.ALL.name) }
    var selectedDisciplineId by rememberSaveable { mutableStateOf("ALL") }
    var selectedGroupId by rememberSaveable { mutableStateOf("ALL") }
    var sortByRecent by rememberSaveable { mutableStateOf(false) }
    var showOnlyFavorites by rememberSaveable { mutableStateOf(false) }
    var showOnlyHistory by rememberSaveable { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    val groupDisciplineMap = remember(groups) { groups.associate { it.id to it.disciplineId } }
    val parsedCategory = remember(selectedCategory) {
        SportsTvCategory.entries.firstOrNull { it.name == selectedCategory } ?: SportsTvCategory.ALL
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "SPORTS TV",
                subtitle = if (role == UserRole.GUEST) "Canal público institucional" else "Cobertura estadística y biblioteca deportiva",
                onBack = onBack,
                backTag = "sportstv_back_button",
                actions = {
                    if ((isAdmin || role == UserRole.TEACHER) && onOpenQuickRecorder != null) {
                        IconButton(
                            onClick = onOpenQuickRecorder,
                            modifier = Modifier.testTag("sportstv_quick_record_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = "Grabación rápida de sesión",
                                tint = GoldAccent
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (canCreate) {
                FloatingActionButton(
                    onClick = { showCreate = true },
                    containerColor = WelcomeElectricViolet,
                    contentColor = WelcomeTextPrimary,
                    modifier = Modifier.testTag("sportstv_add_fab")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = if (isAdmin) "Publicar en SPORTS TV" else "Proponer resumen"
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
                    contentColor = WelcomeElectricCyan
                ) {
                    tabs.forEachIndexed { idx, (_, label) ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            modifier = Modifier.testTag("sportstv_tab_$idx"),
                            text = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (selectedTab == idx) WelcomeTextPrimary else WelcomeTextMuted
                                )
                            }
                        )
                    }
                }

                val currentType = tabs[selectedTab.coerceIn(0, tabs.lastIndex)].first

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Buscar por título, grupo o tema") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = WelcomeElectricCyan) },
                            singleLine = true,
                            colors = salDarkFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("sportstv_search_input")
                        )
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(SportsTvCategory.entries, key = { it.name }) { cat ->
                                FilterChip(
                                    selected = parsedCategory == cat,
                                    onClick = { selectedCategory = cat.name },
                                    label = { Text(cat.spanishLabel) },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("sportstv_cat_${cat.name.lowercase()}")
                                )
                            }
                        }
                    }
                    if (disciplines.isNotEmpty() || groups.isNotEmpty()) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (disciplines.isNotEmpty()) {
                                    item {
                                        FilterChip(
                                            selected = selectedDisciplineId == "ALL",
                                            onClick = { selectedDisciplineId = "ALL" },
                                            label = { Text("Todas disciplinas") },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                    items(disciplines, key = { "disc_${it.id}" }) { d ->
                                        FilterChip(
                                            selected = selectedDisciplineId == d.id,
                                            onClick = { selectedDisciplineId = if (selectedDisciplineId == d.id) "ALL" else d.id },
                                            label = { Text(d.name) },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                }
                                if (groups.isNotEmpty()) {
                                    item {
                                        FilterChip(
                                            selected = selectedGroupId == "ALL",
                                            onClick = { selectedGroupId = "ALL" },
                                            label = { Text("Todos grupos") },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                    items(groups, key = { "grp_${it.id}" }) { g ->
                                        FilterChip(
                                            selected = selectedGroupId == g.id,
                                            onClick = { selectedGroupId = if (selectedGroupId == g.id) "ALL" else g.id },
                                            label = { Text(g.name) },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = showOnlyFavorites,
                                    onClick = {
                                        showOnlyFavorites = !showOnlyFavorites
                                        if (showOnlyFavorites) showOnlyHistory = false
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (showOnlyFavorites) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Favoritos (${favoriteIds.size})") },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("sportstv_filter_favorites")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = showOnlyHistory,
                                    onClick = {
                                        showOnlyHistory = !showOnlyHistory
                                        if (showOnlyHistory) showOnlyFavorites = false
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Historial (${historyIds.size})") },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("sportstv_filter_history")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = sortByRecent,
                                    onClick = { sortByRecent = !sortByRecent },
                                    leadingIcon = {
                                        Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Recientes") },
                                    colors = salDarkChipColors(),
                                    modifier = Modifier.testTag("sportstv_sort_recent")
                                )
                            }
                        }
                    }
                    if (currentType == SportsTvContentType.REAL_STREAM) {
                        item {
                            SalInfoBanner(
                                icon = Icons.Default.Security,
                                title = "Política de transmisión audiovisual",
                                body = "La app no realiza streaming directo de menores ni usa reproductores simulados. Las transmisiones audiovisuales requieren proveedor externo autorizado (LiveKit, Mux, Agora o Amazon IVS), ausencia de menores o consentimiento legal verificado y publicación explícita de administración.",
                                accent = GoldAccent
                            )
                        }
                    }

                    when (val s = state) {
                        is UiState.Loading -> item {
                            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = WelcomeElectricCyan)
                            }
                        }
                        is UiState.Error -> item {
                            SalEmptyStateCard(Icons.Default.LiveTv, "No se pudo cargar SPORTS TV", s.message)
                        }
                        is UiState.Success -> {
                            val cleanQuery = searchQuery.trim().lowercase()
                            val baseList = s.data.filter { item ->
                                val matchesTab = item.parsedType == currentType
                                val visible = EngagementEngine.canUserViewSportsTvItem(role, userGroupId, item)
                                val matchesCategory = parsedCategory == SportsTvCategory.ALL || item.resolvedCategory == parsedCategory
                                val itemDisciplineId = item.disciplineId.ifBlank { groupDisciplineMap[item.groupId].orEmpty() }
                                val matchesDiscipline = selectedDisciplineId == "ALL" || itemDisciplineId == selectedDisciplineId
                                val matchesGroup = selectedGroupId == "ALL" || item.groupId == selectedGroupId
                                val matchesSearch = cleanQuery.isBlank() ||
                                    item.title.lowercase().contains(cleanQuery) ||
                                    item.summary.lowercase().contains(cleanQuery) ||
                                    item.groupName.lowercase().contains(cleanQuery) ||
                                    item.resolvedCategory.spanishLabel.lowercase().contains(cleanQuery)
                                val matchesFav = !showOnlyFavorites || item.id in favoriteIds
                                val matchesHist = !showOnlyHistory || item.id in historyIds
                                matchesTab && visible && matchesCategory && matchesDiscipline && matchesGroup && matchesSearch && matchesFav && matchesHist
                            }
                            val list = if (sortByRecent) baseList.sortedByDescending { it.eventDate } else baseList
                            if (list.isEmpty()) {
                                item {
                                    SalEmptyStateCard(
                                        icon = when (currentType) {
                                            SportsTvContentType.STATISTICAL_LIVE -> Icons.Default.QueryStats
                                            SportsTvContentType.REAL_STREAM -> Icons.Default.VideocamOff
                                            SportsTvContentType.RECAP_RECORDED -> Icons.Default.PlayCircle
                                        },
                                        title = "Sin contenido para este filtro",
                                        subtitle = when (currentType) {
                                            SportsTvContentType.REAL_STREAM -> "No hay transmisiones audiovisuales externas autorizadas actualmente."
                                            SportsTvContentType.STATISTICAL_LIVE -> "Cuando exista seguimiento estadístico publicado aparecerá aquí."
                                            SportsTvContentType.RECAP_RECORDED -> "Ajusta la búsqueda/categoría o espera nuevos resúmenes autorizados."
                                        }
                                    )
                                }
                            } else {
                                items(list, key = { it.id }) { item ->
                                    val isFavorite = item.id in favoriteIds
                                    val accent = when {
                                        item.isLiveNow -> SportRed
                                        item.parsedType == SportsTvContentType.STATISTICAL_LIVE -> WelcomeElectricCyan
                                        item.parsedType == SportsTvContentType.REAL_STREAM -> GoldAccent
                                        else -> WelcomeElectricBlue
                                    }
                                    SalDarkCard(accentColor = accent.copy(alpha = 0.5f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.title,
                                                color = WelcomeTextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleSmall,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (item.isLiveNow) {
                                                    SalStatusPill(text = "EN VIVO", accent = SportRed)
                                                }
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            val added = prefsStore.toggleSportsTvFavorite(item.id)
                                                            onFeedback(if (added) "Guardado en favoritos locales." else "Quitado de favoritos locales.")
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("sportstv_fav_${item.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (isFavorite) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                                        contentDescription = if (isFavorite) "Quitar de favoritos" else "Guardar en favoritos",
                                                        tint = if (isFavorite) GoldAccent else WelcomeTextMuted
                                                    )
                                                }
                                            }
                                        }
                                        if (item.summary.isNotBlank()) {
                                            Text(item.summary, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (item.createdByName.isNotBlank()) {
                                            Text(
                                                text = "Responsable: ${item.createdByName}",
                                                color = WelcomeTextMuted,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        val lifecycle = item.resolvedLifecycleStatus
                                        val lifecycleAccent = when (lifecycle) {
                                            SportsTvLifecycleStatus.PUBLISHED,
                                            SportsTvLifecycleStatus.APPROVED -> WelcomeElectricCyan
                                            SportsTvLifecycleStatus.REJECTED -> SportRed
                                            SportsTvLifecycleStatus.ARCHIVED -> WelcomeTextMuted
                                            else -> GoldAccent
                                        }
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            SalStatusPill(text = item.resolvedCategory.spanishLabel, accent = WelcomeElectricCyan)
                                            SalStatusPill(text = item.parsedVisibility.spanishLabel, accent = WelcomeElectricViolet)
                                            SalStatusPill(text = lifecycle.spanishLabel, accent = lifecycleAccent)
                                            if (item.durationLabel.isNotBlank()) SalStatusPill(text = item.durationLabel, accent = GoldAccent)
                                            if (item.eventDate.isNotBlank()) SalStatusPill(text = item.eventDate, accent = WelcomeElectricBlue)
                                        }
                                        val hasValidUrl = item.externalUrl.isNotBlank() && EngagementEngine.isSafeHttpsUrl(item.externalUrl)
                                        val hasValidThumb = item.thumbnailUrl.isNotBlank() && EngagementEngine.isSafeHttpsUrl(item.thumbnailUrl)
                                        if (hasValidThumb) {
                                            Text(
                                                text = "Miniatura HTTPS validada",
                                                color = WelcomeTextMuted,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        if (hasValidUrl) {
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch { prefsStore.recordSportsTvView(item.id) }
                                                    ExternalIntentHelper.openWebUrl(context, item.externalUrl, onError = onFeedback)
                                                },
                                                modifier = Modifier.testTag("sportstv_open_${item.id}")
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp), tint = WelcomeElectricCyan)
                                                Spacer(Modifier.size(6.dp))
                                                Text("Abrir enlace externo HTTPS", color = WelcomeElectricCyan)
                                            }
                                        } else {
                                            Text(
                                                text = "Registro informativo sin enlace audiovisual externo adjunto.",
                                                color = WelcomeTextMuted,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        if (isAdmin && onSaveItem != null) {
                                            OutlinedButton(
                                                enabled = !busy,
                                                onClick = {
                                                    val updated = item.copy(
                                                        published = !item.published,
                                                        isLiveNow = if (item.published) false else item.isLiveNow
                                                    )
                                                    onSaveItem(updated) {
                                                        onFeedback(if (updated.published) "Elemento publicado en SPORTS TV." else "Elemento ocultado / archivado.")
                                                    }
                                                },
                                                modifier = Modifier.testTag("sportstv_toggle_publish_${item.id}")
                                            ) {
                                                Text(
                                                    text = if (item.published) "Archivar / Ocultar" else "Publicar",
                                                    color = if (item.published) GoldAccent else WelcomeElectricCyan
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

    if (showCreate && onSaveItem != null) {
        SaveSportsTvDialog(
            isAdmin = isAdmin,
            groups = groups,
            disciplines = disciplines,
            busy = busy,
            onDismiss = { showCreate = false },
            onSave = { item ->
                onSaveItem(item) { showCreate = false }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SaveSportsTvDialog(
    isAdmin: Boolean,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (SportsTvItem) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(SportsTvContentType.RECAP_RECORDED) }
    var visibility by remember { mutableStateOf(if (isAdmin) SportsTvVisibility.MEMBERS else SportsTvVisibility.GROUP) }
    var selectedDiscipline by remember { mutableStateOf<Discipline?>(null) }
    var selectedGroup by remember { mutableStateOf(if (isAdmin) null else groups.firstOrNull()) }
    var externalUrl by remember { mutableStateOf("") }
    var eventDate by remember { mutableStateOf(LimaTime.todayDateStr()) }
    var isLiveNow by remember { mutableStateOf(false) }
    var published by remember { mutableStateOf(isAdmin) }
    var containsMinors by remember { mutableStateOf(true) }
    var consentVerified by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = {
            Text(
                text = if (isAdmin) "Registrar en SPORTS TV" else "Proponer resumen (pendiente)",
                color = WelcomeTextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("Título *") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("sportstv_title_input")
                )
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Resumen / descripción") },
                    minLines = 2,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (isAdmin) {
                    Text("Tipo de contenido", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SportsTvContentType.entries.forEach { t ->
                            FilterChip(
                                selected = type == t,
                                onClick = { type = t; error = null },
                                label = { Text(t.spanishLabel) },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                    Text("Visibilidad", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SportsTvVisibility.entries.forEach { v ->
                            FilterChip(
                                selected = visibility == v,
                                onClick = { visibility = v },
                                label = { Text(v.spanishLabel) },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                    if (disciplines.isNotEmpty()) {
                        Text("Disciplina (opcional)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedDiscipline == null,
                                    onClick = { selectedDiscipline = null },
                                    label = { Text("General") },
                                    colors = salDarkChipColors()
                                )
                            }
                            items(disciplines, key = { it.id }) { d ->
                                FilterChip(
                                    selected = selectedDiscipline?.id == d.id,
                                    onClick = { selectedDiscipline = if (selectedDiscipline?.id == d.id) null else d },
                                    label = { Text(d.name) },
                                    colors = salDarkChipColors()
                                )
                            }
                        }
                    }
                    if (groups.isNotEmpty()) {
                        Text("Grupo (opcional)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = selectedGroup == null,
                                    onClick = { selectedGroup = null },
                                    label = { Text("Todos") },
                                    colors = salDarkChipColors()
                                )
                            }
                            items(groups, key = { it.id }) { g ->
                                FilterChip(
                                    selected = selectedGroup?.id == g.id,
                                    onClick = { selectedGroup = if (selectedGroup?.id == g.id) null else g },
                                    label = { Text(g.name) },
                                    colors = salDarkChipColors()
                                )
                            }
                        }
                    }
                } else {
                    Text("Grupo (obligatorio para propuesta docente)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(groups, key = { it.id }) { g ->
                            FilterChip(
                                selected = selectedGroup?.id == g.id,
                                onClick = { selectedGroup = g },
                                label = { Text(g.name) },
                                colors = salDarkChipColors()
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = externalUrl,
                    onValueChange = { externalUrl = it; error = null },
                    label = { Text("URL externa HTTPS (opcional)") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = eventDate,
                    onValueChange = { eventDate = it },
                    label = { Text("Fecha (YYYY-MM-DD)") },
                    singleLine = true,
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (isAdmin && type == SportsTvContentType.REAL_STREAM) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("¿Incluye menores de edad?", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                        Switch(checked = containsMinors, onCheckedChange = { containsMinors = it; error = null })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Consentimiento legal verificado", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                        Switch(checked = consentVerified, onCheckedChange = { consentVerified = it; error = null })
                    }
                }
                if (isAdmin) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Marcar EN VIVO", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                        Switch(checked = isLiveNow, onCheckedChange = { isLiveNow = it })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Publicar inmediatamente", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                        Switch(checked = published, onCheckedChange = { published = it })
                    }
                }
                if (error != null) Text(error!!, color = SportRed, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    val grp = selectedGroup
                    if (!isAdmin && grp == null) {
                        error = "Selecciona uno de tus grupos asignados."
                        return@Button
                    }
                    val resolvedDiscipline = selectedDiscipline
                        ?: disciplines.firstOrNull { it.id == grp?.disciplineId }
                    val candidate = SportsTvItem(
                        title = title.trim(),
                        summary = summary.trim(),
                        contentType = if (isAdmin) type.name else SportsTvContentType.RECAP_RECORDED.name,
                        visibility = if (isAdmin) visibility.name else SportsTvVisibility.GROUP.name,
                        disciplineId = resolvedDiscipline?.id.orEmpty(),
                        disciplineName = resolvedDiscipline?.name.orEmpty(),
                        groupId = grp?.id.orEmpty(),
                        groupName = grp?.name.orEmpty(),
                        externalUrl = externalUrl.trim(),
                        eventDate = eventDate.trim().ifBlank { LimaTime.todayDateStr() },
                        isLiveNow = isAdmin && isLiveNow,
                        published = isAdmin && published,
                        containsMinors = containsMinors,
                        consentVerified = isAdmin && consentVerified
                    )
                    val err = EngagementEngine.validateSportsTvItem(candidate, isAdmin)
                    if (err != null) {
                        error = err
                        return@Button
                    }
                    onSave(candidate)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.testTag("sportstv_save_button")
            ) {
                Text(if (isAdmin) "Guardar" else "Proponer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) }
        }
    )
}
