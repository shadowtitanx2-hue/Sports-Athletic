package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.SportsTvItem
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportSurface
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.util.LimaTime
import kotlinx.coroutines.delay

/**
 * Adds the 6 mandatory Home showcase sections in exact order:
 * 1. Hero cinematográfico
 * 2. SPORTS NEWS carousel
 * 3. Próxima actividad + countdown
 * 4. Jugador destacado (transparent criteria, zero biometrics, no invented winners)
 * 5. SPORTS TV spotlight
 * 6. Rankings — TOP Deportivo preview
 */
fun LazyListScope.salHomeShowcaseItems(
    data: SalHomeShowcaseData,
    reducedMotion: Boolean,
    onOpenNotifications: () -> Unit,
    onOpenNewsItem: (SalNewsSlide) -> Unit,
    onOpenNextActivity: () -> Unit,
    onOpenSportsTv: (SportsTvItem?) -> Unit,
    onOpenFullRankings: () -> Unit,
    onOpenAchievements: () -> Unit
) {
    item(key = "home_section_hero", contentType = "home_hero") {
        SalHeroBannerSection(
            subtitle = data.heroSubtitle,
            seasonLabel = data.seasonLabel,
            unreadCount = data.unreadNotificationsCount,
            showBell = !data.isPublicGuestMode,
            reducedMotion = reducedMotion,
            onOpenNotifications = onOpenNotifications
        )
    }
    item(key = "home_section_sports_news", contentType = "home_sports_news") {
        SalSportsNewsCarouselSection(
            slides = data.newsSlides,
            isLoading = data.isLoading,
            reducedMotion = reducedMotion,
            onOpenNewsItem = onOpenNewsItem
        )
    }
    item(key = "home_section_next_activity", contentType = "home_next_activity") {
        SalNextActivityCardSection(
            activity = data.nextActivity,
            isLoading = data.isLoading,
            reducedMotion = reducedMotion,
            onOpenActivity = onOpenNextActivity
        )
    }
    item(key = "home_section_featured_player", contentType = "home_featured_player") {
        SalFeaturedPlayerSection(
            player = data.featuredPlayer,
            isLoading = data.isLoading,
            isPublicGuestMode = data.isPublicGuestMode,
            onOpenAchievements = onOpenAchievements
        )
    }
    item(key = "home_section_sports_tv", contentType = "home_sports_tv") {
        SalSportsTvSpotlightSection(
            items = data.sportsTvItems,
            isLoading = data.isLoading,
            isPublicGuestMode = data.isPublicGuestMode,
            onOpenItem = onOpenSportsTv
        )
    }
    item(key = "home_section_rankings", contentType = "home_rankings") {
        SalRankingsPreviewSection(
            rows = data.rankings,
            isLoading = data.isLoading,
            isPublicGuestMode = data.isPublicGuestMode,
            onOpenFullRankings = onOpenFullRankings
        )
    }
}

@Composable
fun SalHeroBannerSection(
    subtitle: String,
    seasonLabel: String,
    unreadCount: Int,
    showBell: Boolean = true,
    reducedMotion: Boolean = rememberPrefersReducedMotion(),
    onOpenNotifications: () -> Unit = {}
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(
            1.dp,
            Brush.horizontalGradient(
                listOf(WelcomeElectricCyan.copy(alpha = 0.65f), GoldAccent.copy(alpha = 0.65f), WelcomeElectricViolet.copy(alpha = 0.65f))
            )
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 196.dp)
            .testTag("home_section_hero")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_welcome_stadium_1797523971026),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                alpha = 0.42f
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                WelcomeAbyss.copy(alpha = 0.68f),
                                NavyDeep.copy(alpha = 0.88f),
                                WelcomeAbyss.copy(alpha = 0.94f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                        CinematicCrestBadge(sizeDp = 54, glowEnabled = !reducedMotion)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                seasonLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = WelcomeElectricCyan,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "SPORTS ATHLETIC",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "LAMBAYEQUE",
                                style = MaterialTheme.typography.titleSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (showBell) {
                        IconButton(
                            onClick = onOpenNotifications,
                            modifier = Modifier.testTag("home_hero_notifications_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (unreadCount > 0) {
                                        Badge { Text(if (unreadCount > 99) "99+" else "$unreadCount") }
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = "Abrir notificaciones",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.90f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SalSportsNewsCarouselSection(
    slides: List<SalNewsSlide>,
    isLoading: Boolean,
    reducedMotion: Boolean = rememberPrefersReducedMotion(),
    onOpenNewsItem: (SalNewsSlide) -> Unit = {}
) {
    val isLifecycleActive = rememberIsLifecycleResumed()
    val rowState = rememberLazyListState()
    val isDragged by rowState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(slides.size, reducedMotion, isLifecycleActive, isDragged) {
        if (slides.size <= 1 || reducedMotion || !isLifecycleActive || isDragged) return@LaunchedEffect
        var idx = 0
        while (true) {
            delay(5000L)
            idx = (idx + 1) % slides.size
            runCatching { rowState.animateScrollToItem(idx) }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("home_section_sports_news"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeSectionHeader(
            icon = Icons.Default.Newspaper,
            title = "SPORTS NEWS",
            subtitle = "Comunicados, torneos, convocatorias y logros"
        )
        when {
            isLoading && slides.isEmpty() -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SalSkeletonBox(modifier = Modifier.width(260.dp).height(132.dp))
                    SalSkeletonBox(modifier = Modifier.width(220.dp).height(132.dp))
                }
            }
            slides.isEmpty() -> {
                HomeElegantEmptyCard(
                    title = "Sin novedades publicadas aún",
                    subtitle = "Aquí aparecerán automáticamente comunicados oficiales, torneos, eventos y logros aprobados."
                )
            }
            else -> {
                LazyRow(
                    state = rowState,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(slides, key = { it.id }) { slide ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = WelcomeSurfaceElevated.copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, WelcomeElectricBlue.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .width(272.dp)
                                .heightIn(min = 130.dp)
                                .clickable { onOpenNewsItem(slide) }
                                .testTag("home_news_card_${slide.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = GoldAccent.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            slide.category.label.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = GoldAccent,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        slide.dateLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                }
                                Text(
                                    slide.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    slide.subtitle.ifBlank { "Toca para ver más detalles." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SalNextActivityCardSection(
    activity: SalNextActivitySummary?,
    isLoading: Boolean,
    reducedMotion: Boolean = rememberPrefersReducedMotion(),
    onOpenActivity: () -> Unit = {}
) {
    val isLifecycleActive = rememberIsLifecycleResumed()
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(activity?.id, reducedMotion, isLifecycleActive) {
        if (activity == null || reducedMotion || !isLifecycleActive) return@LaunchedEffect
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("home_section_next_activity"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeSectionHeader(
            icon = Icons.Default.Schedule,
            title = "PRÓXIMA ACTIVIDAD",
            subtitle = "Tu siguiente entrenamiento o evento oficial"
        )
        when {
            isLoading && activity == null -> SalSkeletonBox(modifier = Modifier.fillMaxWidth().height(124.dp))
            activity == null -> {
                HomeElegantEmptyCard(
                    title = "No hay actividades programadas por ahora",
                    subtitle = "Cuando se publique el próximo entrenamiento o evento institucional aparecerá aquí con cuenta regresiva."
                )
            }
            else -> {
                val countdown = formatCountdownLabel(activity.dateIso, activity.startMinutes, nowMillis)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SportSurface,
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenActivity() }
                        .testTag("home_next_activity_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(NavyDeep.copy(alpha = 0.92f), SportSurface)
                                )
                            )
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Event, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp))
                                Text(
                                    if (activity.isEvent) "EVENTO" else "ENTRENAMIENTO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldAccent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Surface(color = WelcomeElectricCyan.copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp)) {
                                Text(
                                    countdown,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = WelcomeElectricCyan,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            activity.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "${LimaTime.formatSpanishShortDate(activity.dateIso)} · ${activity.timeLabel}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                        Text(
                            "${activity.groupLabel} · ${activity.disciplineLabel} · ${activity.venueLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.76f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SalFeaturedPlayerSection(
    player: SalFeaturedPlayerSummary?,
    isLoading: Boolean,
    isPublicGuestMode: Boolean = false,
    onOpenAchievements: () -> Unit = {}
) {
    Column(
        modifier = Modifier.fillMaxWidth().testTag("home_section_featured_player"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeSectionHeader(
            icon = Icons.Default.Star,
            title = "JUGADOR DESTACADO",
            subtitle = "Reconocimiento basado en criterios deportivos verificados"
        )
        when {
            isLoading && player == null -> SalSkeletonBox(modifier = Modifier.fillMaxWidth().height(118.dp))
            isPublicGuestMode -> {
                HomeElegantEmptyCard(
                    title = "Espacio reservado para miembros verificados",
                    subtitle = "Inicia sesión con una cuenta autorizada para consultar los reconocimientos aprobados de la academia."
                )
            }
            player == null -> {
                HomeElegantEmptyCard(
                    title = "Sin candidato destacado aprobado todavía",
                    subtitle = "Este espacio se completa únicamente con asistencia, constancia y reconocimientos verificados. No se generan ganadores automáticos."
                )
            }
            else -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = WelcomeSurfaceElevated.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAchievements() }
                        .testTag("home_featured_player_card")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Privacy-safe monogram emblem (no unconsented minor photos or biometrics)
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(GoldAccent, WelcomeElectricViolet))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MilitaryTech, contentDescription = null, tint = NavyDeep, modifier = Modifier.size(30.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                player.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "${player.groupLabel} · ${player.disciplineLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = GoldAccent
                            )
                            Text(
                                "Asistencia ${player.attendancePct}% · Racha ${player.constancyStreak} · ${player.recognitionsCount} recon.",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.86f)
                            )
                            if (player.achievementTitles.isNotEmpty()) {
                                Text(
                                    player.achievementTitles.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WelcomeElectricCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                player.criteriaReason,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.68f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SalSportsTvSpotlightSection(
    items: List<SportsTvItem>,
    isLoading: Boolean,
    isPublicGuestMode: Boolean = false,
    onOpenItem: (SportsTvItem?) -> Unit = {}
) {
    val visibleItems = remember(items, isPublicGuestMode) {
        items.filter { it.published }
            .filter { !isPublicGuestMode || (!it.containsMinors || it.consentVerified) }
            .take(6)
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("home_section_sports_tv"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeSectionHeader(
            icon = Icons.Default.LiveTv,
            title = "SPORTS TV",
            subtitle = "Cápsulas, resúmenes y contenido formativo autorizado",
            actionLabel = if (visibleItems.isNotEmpty()) "Ver todo" else null,
            onAction = { onOpenItem(null) }
        )
        when {
            isLoading && visibleItems.isEmpty() -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SalSkeletonBox(modifier = Modifier.width(230.dp).height(148.dp))
                    SalSkeletonBox(modifier = Modifier.width(230.dp).height(148.dp))
                }
            }
            visibleItems.isEmpty() -> {
                HomeElegantEmptyCard(
                    title = "Aún no hay vídeos publicados en SPORTS TV",
                    subtitle = "Cuando el cuerpo técnico publique material audiovisual autorizado aparecerá aquí."
                )
            }
            else -> {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(visibleItems, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = WelcomeSurfaceElevated.copy(alpha = 0.95f),
                            border = BorderStroke(1.dp, SportOutline),
                            modifier = Modifier
                                .width(244.dp)
                                .clickable { onOpenItem(item) }
                                .testTag("home_sportstv_card_${item.id}")
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(110.dp)
                                        .background(Brush.linearGradient(listOf(NavyDeep, WelcomeElectricViolet.copy(alpha = 0.45f)))),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.thumbnailUrl.startsWith("https://")) {
                                        AsyncImage(
                                            model = item.thumbnailUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(NavyDeep.copy(alpha = 0.78f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir", tint = GoldAccent)
                                    }
                                }
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        item.title.ifBlank { "Vídeo deportivo" },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        listOf(item.category.ifBlank { item.disciplineName }, item.eventDate)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · ")
                                            .ifBlank { "SPORTS TV" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WelcomeElectricCyan
                                    )
                                    if (item.createdByName.isNotBlank()) {
                                        Text(
                                            "Por ${item.createdByName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.70f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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

@Composable
fun SalRankingsPreviewSection(
    rows: List<SalRankingRowSummary>,
    isLoading: Boolean,
    isPublicGuestMode: Boolean = false,
    onOpenFullRankings: () -> Unit = {}
) {
    val distinctGroups = remember(rows) { rows.map { it.groupLabel }.distinct().filter { it.isNotBlank() } }
    var selectedGroup by remember { mutableStateOf("ALL") }
    val filteredRows = remember(rows, selectedGroup) {
        if (selectedGroup == "ALL") rows else rows.filter { it.groupLabel == selectedGroup }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("home_section_rankings"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeSectionHeader(
            icon = Icons.Default.EmojiEvents,
            title = "RANKINGS · TOP DEPORTIVO",
            subtitle = "Tabla verificada de constancia, asistencia y reconocimientos",
            actionLabel = if (!isPublicGuestMode && rows.isNotEmpty()) "Ver ranking completo" else null,
            onAction = onOpenFullRankings
        )
        when {
            isLoading && rows.isEmpty() -> SalSkeletonBox(modifier = Modifier.fillMaxWidth().height(150.dp))
            isPublicGuestMode -> {
                HomeElegantEmptyCard(
                    title = "Ranking interno para miembros",
                    subtitle = "El TOP Deportivo se muestra únicamente a integrantes autenticados y autorizados de la academia."
                )
            }
            rows.isEmpty() -> {
                HomeElegantEmptyCard(
                    title = "Sin clasificaciones verificadas aún",
                    subtitle = "Cuando se publiquen registros de asistencia y participación verificados aparecerán en esta tabla."
                )
            }
            else -> {
                if (distinctGroups.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedGroup == "ALL",
                                onClick = { selectedGroup = "ALL" },
                                label = { Text("Todos") }
                            )
                        }
                        items(distinctGroups) { grp ->
                            FilterChip(
                                selected = selectedGroup == grp,
                                onClick = { selectedGroup = grp },
                                label = { Text(grp) }
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = WelcomeSurfaceElevated.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, SportOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        filteredRows.forEachIndexed { idx, row ->
                            AnimatedVisibility(
                                visible = true,
                                enter = fadeIn() + slideInVertically { it / 4 }
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                color = if (idx == 0) GoldAccent else NavyDeep,
                                                shape = CircleShape,
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        "${row.rank}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (idx == 0) NavyDeep else Color.White,
                                                        fontWeight = FontWeight.ExtraBold
                                                    )
                                                }
                                            }
                                            Column {
                                                Text(
                                                    row.displayName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = Color.White,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    "${row.groupLabel} · Asist. ${row.attendancePct}% · ${row.recognitionsCount} recon.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White.copy(alpha = 0.72f)
                                                )
                                            }
                                        }
                                        Text(
                                            "${row.score.toInt()} pts",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = GoldAccent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { row.progressFraction },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                        color = if (idx == 0) GoldAccent else WelcomeElectricCyan,
                                        trackColor = Color.White.copy(alpha = 0.12f)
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

@Composable
private fun HomeSectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(icon, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(20.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(actionLabel, color = WelcomeElectricCyan, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun HomeElegantEmptyCard(
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = WelcomeSurfaceElevated.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, SportOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.74f))
        }
    }
}
