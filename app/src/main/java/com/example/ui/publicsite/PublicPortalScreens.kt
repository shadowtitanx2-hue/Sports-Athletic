package com.example.ui.publicsite

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.GalleryPhoto
import com.example.model.PublicCatalog
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.components.PhotoLightboxDialog
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportRed
import com.example.util.ExternalIntentHelper
import kotlinx.coroutines.launch

@Composable
fun PublicPortalScreen(
    signedInUserEmail: String? = null,
    onOpenLogin: () -> Unit,
    onOpenPrivatePortal: () -> Unit,
    onOpenEnrollmentInPortal: () -> Unit,
    onSignOut: () -> Unit = {}
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(PublicTab.HOME.index) }
    var lightboxState by remember { mutableStateOf<Pair<List<GalleryPhoto>, Int>?>(null) }
    var entered by rememberSaveable { mutableStateOf(false) }

    val reducedMotion = rememberPrefersReducedMotion()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val homeListState = rememberLazyListState()
    val galleryListState = rememberLazyListState()
    val categoriesListState = rememberLazyListState()
    val contactListState = rememberLazyListState()

    val activeListState = when (selectedTab) {
        PublicTab.HOME.index -> homeListState
        PublicTab.GALLERY.index -> galleryListState
        PublicTab.CATEGORIES.index -> categoriesListState
        else -> contactListState
    }

    val isScrolled by remember(activeListState) {
        derivedStateOf {
            activeListState.firstVisibleItemIndex > 0 || activeListState.firstVisibleItemScrollOffset > 36
        }
    }

    LaunchedEffect(Unit) {
        entered = true
    }

    BackHandler(enabled = selectedTab != PublicTab.HOME.index) {
        selectedTab = PublicTab.HOME.index
    }

    val snackbarHostState = remember { SnackbarHostState() }

    val openWhatsApp: (String?) -> Unit = { categoryName ->
        val baseText = if (categoryName.isNullOrBlank()) {
            "Hola Sports Athletic Lambayeque, quisiera información sobre inscripciones."
        } else {
            "Hola Sports Athletic Lambayeque, quisiera consultar sobre la categoría $categoryName."
        }
        val uriString = "https://wa.me/${PublicCatalog.WHATSAPP_NUMBER_E164}?text=${Uri.encode(baseText)}"
        ExternalIntentHelper.openWhatsApp(
            context = context,
            uriString = uriString,
            onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
        )
    }
    val dialPhone: () -> Unit = {
        ExternalIntentHelper.dialPhone(
            context = context,
            phoneNumber = PublicCatalog.WHATSAPP_NUMBER_E164,
            onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
        )
    }
    val openInstagram: () -> Unit = {
        ExternalIntentHelper.openWebUrl(
            context = context,
            url = "https://www.instagram.com/sports.athleticlambayeque/",
            onError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                PublicHeader(
                    selectedTab = selectedTab,
                    isWideScreen = isWideScreen,
                    isScrolled = isScrolled,
                    entered = entered,
                    reducedMotion = reducedMotion,
                    signedInEmail = signedInUserEmail,
                    onSelectTab = { selectedTab = it },
                    onOpenWhatsApp = { openWhatsApp(null) },
                    onOpenLogin = onOpenLogin,
                    onOpenPrivatePortal = onOpenPrivatePortal,
                    onOpenEnrollment = onOpenEnrollmentInPortal,
                    onSignOut = onSignOut
                )
            },
            bottomBar = {
                if (!isWideScreen) {
                    PublicBottomNavBar(
                        selectedTab = selectedTab,
                        reducedMotion = reducedMotion,
                        onSelectTab = { selectedTab = it }
                    )
                }
            }
        ) { innerPadding ->
            val bgAlpha by animateFloatAsState(
                targetValue = if (entered || reducedMotion) 1f else 0.92f,
                animationSpec = tween(PublicMotionSpec.resolveDuration(280, reducedMotion)),
                label = "bg_fade"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .graphicsLayer { alpha = bgAlpha },
                contentAlignment = Alignment.TopCenter
            ) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val dur = PublicMotionSpec.resolveDuration(240, reducedMotion)
                        if (reducedMotion) {
                            fadeIn(tween(80)) togetherWith fadeOut(tween(80))
                        } else {
                            (fadeIn(tween(dur)) + slideInVertically(tween(dur)) { it / 28 }) togetherWith
                                fadeOut(tween(150))
                        }
                    },
                    label = "public_tab_transition"
                ) { tab ->
                    when (tab) {
                        PublicTab.HOME.index -> PublicHomeContent(
                            listState = homeListState,
                            isWideScreen = isWideScreen,
                            entered = entered,
                            reducedMotion = reducedMotion,
                            onPhotoClick = { list, index -> lightboxState = list to index },
                            onViewAllGallery = { selectedTab = PublicTab.GALLERY.index },
                            onViewAllCategories = { selectedTab = PublicTab.CATEGORIES.index },
                            onOpenLogin = onOpenLogin,
                            onOpenPrivatePortal = onOpenPrivatePortal,
                            onOpenEnrollment = onOpenEnrollmentInPortal,
                            onOpenWhatsApp = { openWhatsApp(null) },
                            onConsultCategory = { catName -> openWhatsApp(catName) },
                            onOpenInstagram = openInstagram,
                            onSelectTab = { selectedTab = it },
                            onExploreHero = {
                                scope.launch {
                                    if (reducedMotion) homeListState.scrollToItem(1)
                                    else homeListState.animateScrollToItem(1)
                                }
                            },
                            signedInEmail = signedInUserEmail
                        )
                        PublicTab.GALLERY.index -> PublicGalleryContent(
                            listState = galleryListState,
                            isWideScreen = isWideScreen,
                            reducedMotion = reducedMotion,
                            onPhotoClick = { list, index -> lightboxState = list to index },
                            onOpenLogin = onOpenLogin,
                            onOpenPrivatePortal = onOpenPrivatePortal,
                            onOpenInstagram = openInstagram,
                            onOpenWhatsApp = { openWhatsApp(null) },
                            onSelectTab = { selectedTab = it }
                        )
                        PublicTab.CATEGORIES.index -> PublicCategoriesContent(
                            listState = categoriesListState,
                            isWideScreen = isWideScreen,
                            reducedMotion = reducedMotion,
                            onOpenEnrollment = onOpenEnrollmentInPortal,
                            onConsultCategory = { catName -> openWhatsApp(catName) },
                            onPhotoClick = { photo -> lightboxState = listOf(photo) to 0 },
                            onOpenLogin = onOpenLogin,
                            onOpenPrivatePortal = onOpenPrivatePortal,
                            onOpenInstagram = openInstagram,
                            onOpenWhatsApp = { openWhatsApp(null) },
                            onSelectTab = { selectedTab = it }
                        )
                        else -> PublicContactAndInfoContent(
                            listState = contactListState,
                            isWideScreen = isWideScreen,
                            reducedMotion = reducedMotion,
                            onOpenWhatsApp = { openWhatsApp(null) },
                            onDialPhone = dialPhone,
                            onOpenEnrollment = onOpenEnrollmentInPortal,
                            onOpenLogin = onOpenLogin,
                            onOpenPrivatePortal = onOpenPrivatePortal,
                            onOpenInstagram = openInstagram,
                            onSelectTab = { selectedTab = it }
                        )
                    }
                }
            }
        }
    }

    lightboxState?.let { (photos, idx) ->
        PhotoLightboxDialog(
            photos = photos,
            initialIndex = idx,
            reducedMotion = reducedMotion,
            onDismiss = { lightboxState = null }
        )
    }
}

@Composable
private fun PublicHomeContent(
    listState: LazyListState,
    isWideScreen: Boolean,
    entered: Boolean,
    reducedMotion: Boolean,
    onPhotoClick: (List<GalleryPhoto>, Int) -> Unit,
    onViewAllGallery: () -> Unit,
    onViewAllCategories: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenPrivatePortal: () -> Unit,
    onOpenEnrollment: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onConsultCategory: (String) -> Unit,
    onOpenInstagram: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onExploreHero: () -> Unit,
    signedInEmail: String? = null
) {
    val contentMaxWidth = if (isWideScreen) 1040.dp else 760.dp

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "home_hero") {
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()) {
                    PublicHeroSection(
                        entered = entered,
                        isWideScreen = isWideScreen,
                        reducedMotion = reducedMotion,
                        signedInEmail = signedInEmail,
                        onOpenEnrollment = onOpenEnrollment,
                        onOpenLogin = onOpenLogin,
                        onOpenPrivatePortal = onOpenPrivatePortal,
                        onOpenWhatsApp = onOpenWhatsApp,
                        onExploreClick = onExploreHero
                    )
                }
            }
        }

        // Verified institutional metrics strip
        item(key = "home_metrics") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "home_metrics",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) { revealed ->
                    val categoriesCount = rememberAnimatedCounter(PublicCatalog.categories.size, revealed, reducedMotion)
                    val daysCount = rememberAnimatedCounter(3, revealed, reducedMotion)
                    val sponsorsCount = rememberAnimatedCounter(PublicCatalog.sponsors.size, revealed, reducedMotion)

                    Surface(
                        color = NavyPrimary,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, NavyDeep),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MetricPill(value = "$categoriesCount", label = "Categorías\nOficiales", modifier = Modifier.weight(1f))
                            Box(modifier = Modifier.width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.2f)))
                            MetricPill(value = "$daysCount", label = "Días / Sem.\nLun·Mié·Vie", modifier = Modifier.weight(1f))
                            Box(modifier = Modifier.width(1.dp).height(34.dp).background(Color.White.copy(alpha = 0.2f)))
                            MetricPill(value = "$sponsorsCount", label = "Aliados\nOficiales", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Players & Achievements showcase
        item(key = "home_gallery_header") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "home_gallery_header",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) {
                    SectionHeadingRow(
                        eyebrow = "COMUNIDAD Y COMPETENCIA",
                        title = "Nuestros Jugadores y Logros",
                        subtitle = "Fotografías reales de entrenamientos y I Cuadrangular Basket Trilce 2024",
                        actionLabel = "Ver galería",
                        onAction = onViewAllGallery
                    )
                }
            }
        }

        item(key = "home_gallery_row") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "home_gallery_row",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    staggerDelayMs = 60,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(PublicCatalog.galleryPhotos, key = { _, p -> p.id }) { index, photo ->
                            GalleryShowcaseCard(
                                photo = photo,
                                reducedMotion = reducedMotion,
                                widthDp = if (isWideScreen) 275 else 242,
                                onClick = { onPhotoClick(PublicCatalog.galleryPhotos, index) },
                                modifier = Modifier.testTag("gallery_preview_${photo.id}")
                            )
                        }
                    }
                }
            }
        }

        // Categories & Discipline highlight
        item(key = "home_categories_header") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "home_categories_header",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) {
                    SectionHeadingRow(
                        eyebrow = "BÁSQUETBOL FORMATIVO",
                        title = "Categorías Oficiales",
                        subtitle = "De 6 a 23 años · Niveles Básico y Avanzado",
                        actionLabel = "Ver todas",
                        onAction = onViewAllCategories
                    )
                }
            }
        }

        item(key = "home_categories_preview") {
            val featuredCategories = remember { PublicCatalog.categories.take(4) }
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "home_categories_preview",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    staggerDelayMs = 70,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) {
                    if (isWideScreen) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            featuredCategories.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEach { cat ->
                                        AthleticCategoryCard(
                                            category = cat,
                                            reducedMotion = reducedMotion,
                                            onPhotoClick = {
                                                onPhotoClick(
                                                    listOf(
                                                        GalleryPhoto(cat.name, cat.drawableRes, "${cat.name} (${cat.ageRange})", cat.scheduleInfo, cat.name)
                                                    ),
                                                    0
                                                )
                                            },
                                            onConsult = { onConsultCategory(cat.name) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            featuredCategories.forEach { cat ->
                                AthleticCategoryCard(
                                    category = cat,
                                    reducedMotion = reducedMotion,
                                    onPhotoClick = {
                                        onPhotoClick(
                                            listOf(
                                                GalleryPhoto(cat.name, cat.drawableRes, "${cat.name} (${cat.ageRange})", cat.scheduleInfo, cat.name)
                                            ),
                                            0
                                        )
                                    },
                                    onConsult = { onConsultCategory(cat.name) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Formation Pillars + Official Venue
        item(key = "home_pillars_venue") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "home_pillars_venue",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) {
                    if (isWideScreen) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ProgramIncludesCard(modifier = Modifier.weight(1f))
                            VenueAndPortalCard(
                                onOpenEnrollment = onOpenEnrollment,
                                onOpenPrivatePortal = onOpenPrivatePortal,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            ProgramIncludesCard(modifier = Modifier.fillMaxWidth())
                            VenueAndPortalCard(
                                onOpenEnrollment = onOpenEnrollment,
                                onOpenPrivatePortal = onOpenPrivatePortal,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        item(key = "home_footer") {
            ScrollRevealSection(
                revealKey = "home_footer",
                listState = listState,
                reducedMotion = reducedMotion
            ) {
                PublicFooter(
                    onSelectTab = onSelectTab,
                    onOpenLogin = onOpenLogin,
                    onOpenPortal = onOpenPrivatePortal,
                    onOpenInstagram = onOpenInstagram,
                    onOpenWhatsApp = onOpenWhatsApp
                )
            }
        }
    }
}

@Composable
private fun MetricPill(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.displayMedium,
            color = SportRed
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.9f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun SectionHeadingRow(
    eyebrow: String,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.width(18.dp).height(2.5.dp).background(SportRed))
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelSmall,
                    color = SportRed,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(title, style = MaterialTheme.typography.headlineLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(
            onClick = onAction,
            colors = ButtonDefaults.textButtonColors(contentColor = SportRed),
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Text(actionLabel, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(3.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun GalleryShowcaseCard(
    photo: GalleryPhoto,
    reducedMotion: Boolean,
    widthDp: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val zoom by animateFloatAsState(
        targetValue = if (!reducedMotion && (hovered || pressed)) 1.045f else 1f,
        animationSpec = tween(PublicMotionSpec.resolveDuration(280, reducedMotion)),
        label = "gallery_zoom"
    )
    val elevation by animateDpAsState(
        targetValue = if (hovered || pressed) 6.dp else 2.dp,
        animationSpec = tween(PublicMotionSpec.resolveDuration(200, reducedMotion)),
        label = "gallery_elev"
    )

    Card(
        modifier = modifier
            .width(widthDp.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (hovered || pressed) SportRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
            ) {
                Image(
                    painter = painterResource(id = photo.drawableRes),
                    contentDescription = photo.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            this.scaleX = zoom
                            this.scaleY = zoom
                        },
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, SportBlack.copy(alpha = 0.65f)))
                        )
                )
                Surface(
                    color = SportRed,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                ) {
                    Text(
                        text = photo.categoryTag.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(photo.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    photo.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProgramIncludesCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.width(4.dp).height(22.dp).background(SportRed))
                Text("Formación Integral", style = MaterialTheme.typography.headlineMedium)
            }
            PublicCatalog.programIncludes.forEach { bullet ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SportRed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(bullet, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun VenueAndPortalCard(
    onOpenEnrollment: () -> Unit,
    onOpenPrivatePortal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = NavyDeep)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.width(4.dp).height(22.dp).background(GoldAccent))
                Text("Sede Oficial y Portal", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = SportRed)
                Spacer(Modifier.width(8.dp))
                Text(PublicCatalog.VENUE_NAME, style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Schedule, contentDescription = null, tint = GoldAccent)
                Spacer(Modifier.width(8.dp))
                Text(PublicCatalog.TRAINING_DAYS, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
            }
            Text(
                "Postula como nuevo jugador en Inscribirme o inicia sesión con tu cuenta institucional para acceder a tu portal.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenPrivatePortal,
                    colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Iniciar sesión", fontWeight = FontWeight.Bold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenEnrollment,
                    border = BorderStroke(1.dp, GoldAccent),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GoldAccent),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Inscribirme", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PublicGalleryContent(
    listState: LazyListState,
    isWideScreen: Boolean,
    reducedMotion: Boolean,
    onPhotoClick: (List<GalleryPhoto>, Int) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenPrivatePortal: () -> Unit,
    onOpenInstagram: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onSelectTab: (Int) -> Unit
) {
    val tags = listOf("Todos", "Torneos", "Infantiles", "Cadetes", "Equipo", "Entrenamiento", "Inscripciones")
    var selectedTag by rememberSaveable { mutableStateOf("Todos") }
    val filtered = remember(selectedTag) {
        if (selectedTag == "Todos") PublicCatalog.galleryPhotos
        else PublicCatalog.galleryPhotos.filter { it.categoryTag == selectedTag }
    }
    val contentMaxWidth = if (isWideScreen) 1040.dp else 760.dp

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "gallery_page_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.width(20.dp).height(3.dp).background(SportRed))
                        Text("JUGADORES Y LOGROS", style = MaterialTheme.typography.labelSmall, color = SportRed, fontWeight = FontWeight.Bold)
                    }
                    Text("Galería Oficial", style = MaterialTheme.typography.displayMedium)
                    Text(
                        "Imágenes reales de entrenamientos, categorías y participación destacada en el I Cuadrangular Basket Trilce 2024.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        items(tags) { tag ->
                            FilterChip(
                                selected = selectedTag == tag,
                                onClick = { selectedTag = tag },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NavyPrimary,
                                    selectedLabelColor = Color.White
                                ),
                                label = { Text(tag) }
                            )
                        }
                    }
                }
            }
        }

        if (isWideScreen) {
            itemsIndexed(filtered.chunked(2), key = { idx, pair -> "gal_row_${selectedTag}_$idx" }) { idx, pair ->
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    ScrollRevealSection(
                        revealKey = "gal_row_${selectedTag}_$idx",
                        listState = listState,
                        reducedMotion = reducedMotion,
                        staggerDelayMs = (idx % 3) * 60,
                        modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            pair.forEach { photo ->
                                val actualIdx = filtered.indexOf(photo)
                                FullGalleryPhotoCard(
                                    photo = photo,
                                    reducedMotion = reducedMotion,
                                    onClick = { onPhotoClick(filtered, actualIdx) },
                                    modifier = Modifier.weight(1f).testTag("full_gallery_${photo.id}")
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            itemsIndexed(filtered, key = { _, p -> "gal_item_${selectedTag}_${p.id}" }) { idx, photo ->
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    ScrollRevealSection(
                        revealKey = "gal_item_${selectedTag}_${photo.id}",
                        listState = listState,
                        reducedMotion = reducedMotion,
                        staggerDelayMs = (idx % 3) * 50,
                        modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                    ) {
                        FullGalleryPhotoCard(
                            photo = photo,
                            reducedMotion = reducedMotion,
                            onClick = { onPhotoClick(filtered, idx) },
                            modifier = Modifier.fillMaxWidth().testTag("full_gallery_${photo.id}")
                        )
                    }
                }
            }
        }

        item(key = "gallery_footer") {
            PublicFooter(
                onSelectTab = onSelectTab,
                onOpenLogin = onOpenLogin,
                onOpenPortal = onOpenPrivatePortal,
                onOpenInstagram = onOpenInstagram,
                onOpenWhatsApp = onOpenWhatsApp
            )
        }
    }
}

@Composable
private fun FullGalleryPhotoCard(
    photo: GalleryPhoto,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val zoom by animateFloatAsState(
        targetValue = if (!reducedMotion && (hovered || pressed)) 1.035f else 1f,
        animationSpec = tween(PublicMotionSpec.resolveDuration(280, reducedMotion)),
        label = "full_gal_zoom"
    )

    Card(
        modifier = modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (hovered || pressed) SportRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (hovered || pressed) 6.dp else 2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
            ) {
                Image(
                    painter = painterResource(id = photo.drawableRes),
                    contentDescription = photo.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            this.scaleX = zoom
                            this.scaleY = zoom
                        },
                    contentScale = ContentScale.Crop
                )
                Surface(
                    color = SportRed,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                ) {
                    Text(
                        text = photo.categoryTag.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(photo.title, style = MaterialTheme.typography.titleLarge)
                Text(photo.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PublicCategoriesContent(
    listState: LazyListState,
    isWideScreen: Boolean,
    reducedMotion: Boolean,
    onOpenEnrollment: () -> Unit,
    onConsultCategory: (String) -> Unit,
    onPhotoClick: (GalleryPhoto) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenPrivatePortal: () -> Unit,
    onOpenInstagram: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onSelectTab: (Int) -> Unit
) {
    val contentMaxWidth = if (isWideScreen) 1040.dp else 760.dp

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "cat_header") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                Column(modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.width(20.dp).height(3.dp).background(SportRed))
                        Text("PROGRAMAS DEPORTIVOS", style = MaterialTheme.typography.labelSmall, color = SportRed, fontWeight = FontWeight.Bold)
                    }
                    Text("Disciplina y Categorías", style = MaterialTheme.typography.displayMedium)
                    Text(
                        "Disciplina oficial: Básquetbol · Sede: ${PublicCatalog.VENUE_NAME}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (isWideScreen) {
            itemsIndexed(PublicCatalog.categories.chunked(2), key = { idx, _ -> "cat_grid_$idx" }) { idx, pair ->
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    ScrollRevealSection(
                        revealKey = "cat_grid_$idx",
                        listState = listState,
                        reducedMotion = reducedMotion,
                        staggerDelayMs = idx * 60,
                        modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            pair.forEach { cat ->
                                AthleticCategoryCard(
                                    category = cat,
                                    reducedMotion = reducedMotion,
                                    onPhotoClick = {
                                        onPhotoClick(GalleryPhoto(cat.name, cat.drawableRes, "${cat.name} (${cat.ageRange})", cat.scheduleInfo, cat.name))
                                    },
                                    onConsult = { onConsultCategory(cat.name) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            itemsIndexed(PublicCatalog.categories, key = { _, cat -> "cat_${cat.name}" }) { idx, cat ->
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    ScrollRevealSection(
                        revealKey = "cat_${cat.name}",
                        listState = listState,
                        reducedMotion = reducedMotion,
                        staggerDelayMs = (idx % 3) * 50,
                        modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                    ) {
                        AthleticCategoryCard(
                            category = cat,
                            reducedMotion = reducedMotion,
                            onPhotoClick = {
                                onPhotoClick(GalleryPhoto(cat.name, cat.drawableRes, "${cat.name} (${cat.ageRange})", cat.scheduleInfo, cat.name))
                            },
                            onConsult = { onConsultCategory(cat.name) }
                        )
                    }
                }
            }
        }

        item(key = "cat_cta") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                    AthleticPrimaryButton(
                        text = "Solicitar Inscripción Oficial",
                        reducedMotion = reducedMotion,
                        onClick = onOpenEnrollment,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item(key = "cat_footer") {
            PublicFooter(
                onSelectTab = onSelectTab,
                onOpenLogin = onOpenLogin,
                onOpenPortal = onOpenPrivatePortal,
                onOpenInstagram = onOpenInstagram,
                onOpenWhatsApp = onOpenWhatsApp
            )
        }
    }
}

@Composable
private fun PublicContactAndInfoContent(
    listState: LazyListState,
    isWideScreen: Boolean,
    reducedMotion: Boolean,
    onOpenWhatsApp: () -> Unit,
    onDialPhone: () -> Unit,
    onOpenEnrollment: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenPrivatePortal: () -> Unit,
    onOpenInstagram: () -> Unit,
    onSelectTab: (Int) -> Unit
) {
    val contentMaxWidth = if (isWideScreen) 1040.dp else 760.dp

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "contact_hero_card") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
                Card(
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyDeep)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OfficialCrestBadge(sizeDp = 58)
                            Column {
                                Text(PublicCatalog.SHORT_NAME.uppercase(), style = MaterialTheme.typography.headlineMedium, color = Color.White)
                                Text(
                                    "Instagram: ${PublicCatalog.INSTAGRAM_HANDLE}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = GoldAccent,
                                    modifier = Modifier.clickable { onOpenInstagram() }
                                )
                            }
                        }
                        Box(modifier = Modifier.width(40.dp).height(3.dp).background(SportRed))
                        Text(
                            "Teléfono / WhatsApp oficial: +51 ${PublicCatalog.WHATSAPP_NUMBER_DISPLAY} · ${PublicCatalog.SECONDARY_PHONE_DISPLAY}",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Text(
                            "Sede: ${PublicCatalog.VENUE_NAME} (${PublicCatalog.VENUE_CITY})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
                            Button(
                                onClick = onOpenWhatsApp,
                                colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("WhatsApp", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onDialPhone,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Llamar", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        item(key = "contact_sponsors_title") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()) {
                    Text("Auspiciadores Oficiales", style = MaterialTheme.typography.headlineMedium)
                }
            }
        }

        items(PublicCatalog.sponsors, key = { "sponsor_${it.name}" }) { sp ->
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "sponsor_${sp.name}",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = SportRed)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(sp.name, style = MaterialTheme.typography.titleMedium)
                                    Text(sp.category, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(sp.phone, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        item(key = "contact_faq_title") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()) {
                    Text("Preguntas Frecuentes", style = MaterialTheme.typography.headlineMedium)
                }
            }
        }

        items(PublicCatalog.faqs, key = { "faq_${it.question}" }) { faq ->
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                ScrollRevealSection(
                    revealKey = "faq_${faq.question}",
                    listState = listState,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.widthIn(max = contentMaxWidth).fillMaxWidth()
                ) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(faq.question, style = MaterialTheme.typography.titleMedium)
                            HorizontalDivider(color = SportRed.copy(alpha = 0.35f), modifier = Modifier.padding(vertical = 2.dp))
                            Text(faq.answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item(key = "contact_enroll_cta") {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Button(
                    onClick = onOpenEnrollment,
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White)
                ) {
                    Icon(Icons.Default.Groups, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Ir al Portal de Inscripciones", fontWeight = FontWeight.Bold)
                }
            }
        }

        item(key = "contact_footer") {
            PublicFooter(
                onSelectTab = onSelectTab,
                onOpenLogin = onOpenLogin,
                onOpenPortal = onOpenPrivatePortal,
                onOpenInstagram = onOpenInstagram,
                onOpenWhatsApp = onOpenWhatsApp
            )
        }
    }
}
