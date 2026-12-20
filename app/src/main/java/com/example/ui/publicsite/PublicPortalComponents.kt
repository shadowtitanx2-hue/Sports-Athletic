package com.example.ui.publicsite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PublicCatalog
import com.example.model.PublicCategoryInfo
import com.example.ui.components.CinematicCrestBadge
import com.example.ui.components.CinematicDivider
import com.example.ui.components.cinematicNavBarColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportOutline
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeElectricVioletPressed
import com.example.ui.theme.WelcomeIndigoAccent
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.ui.theme.WelcomeVioletGlow
import kotlinx.coroutines.delay

enum class PublicTab(val index: Int, val label: String) {
    HOME(0, "Inicio"),
    GALLERY(1, "Jugadores"),
    CATEGORIES(2, "Categorías"),
    CONTACT(3, "Contacto")
}

@Composable
fun PublicHeader(
    selectedTab: Int,
    isWideScreen: Boolean,
    isScrolled: Boolean,
    entered: Boolean,
    reducedMotion: Boolean,
    onSelectTab: (Int) -> Unit,
    onOpenWhatsApp: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenPrivatePortal: () -> Unit,
    onOpenEnrollment: () -> Unit,
    signedInEmail: String? = null,
    onSignOut: (() -> Unit)? = null
) {
    var mobileMenuOpen by remember { mutableStateOf(false) }

    val verticalPad by animateDpAsState(
        targetValue = if (isScrolled && isWideScreen) 6.dp else 10.dp,
        animationSpec = tween(PublicMotionSpec.resolveDuration(240, reducedMotion)),
        label = "header_pad"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isScrolled) WelcomeAbyss.copy(alpha = 0.96f) else WelcomeMidnightNavy.copy(alpha = 0.88f),
        animationSpec = tween(PublicMotionSpec.resolveDuration(260, reducedMotion)),
        label = "header_bg"
    )

    Surface(
        color = bgColor,
        shadowElevation = if (isScrolled) 8.dp else 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = verticalPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelectTab(PublicTab.HOME.index) }
                ) {
                    StaggeredEntrance(
                        visible = entered,
                        delayMs = 40,
                        durationMs = 340,
                        reducedMotion = reducedMotion,
                        offsetY = 0.dp,
                        initialScale = 0.86f
                    ) {
                        CinematicCrestBadge(
                            sizeDp = if (isScrolled && isWideScreen) 36 else 40,
                            glowEnabled = false
                        )
                    }
                    StaggeredEntrance(
                        visible = entered,
                        delayMs = 90,
                        durationMs = 360,
                        reducedMotion = reducedMotion,
                        offsetY = 8.dp
                    ) {
                        Column {
                            Text(
                                text = "SPORTS ATHLETIC",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "LAMBAYEQUE · BÁSQUETBOL",
                                style = MaterialTheme.typography.labelSmall,
                                color = WelcomeElectricCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (isWideScreen) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PublicTab.entries.forEach { tab ->
                            HeaderNavLink(
                                label = tab.label,
                                selected = selectedTab == tab.index,
                                reducedMotion = reducedMotion,
                                onClick = { onSelectTab(tab.index) },
                                modifier = Modifier.testTag("desktop_nav_${tab.label.lowercase()}")
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        if (signedInEmail != null) {
                            Surface(
                                color = WelcomeSurfaceElevated.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.AccountCircle, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = signedInEmail,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 160.dp)
                                    )
                                }
                            }
                            Button(
                                onClick = onOpenPrivatePortal,
                                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.4f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("header_panel_button")
                            ) {
                                Icon(Icons.Default.Dashboard, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Mi Panel", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            IconButton(
                                onClick = { onSignOut?.invoke() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("header_signout_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Cerrar sesión", tint = WelcomeTextSecondary)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onOpenPrivatePortal,
                                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = WelcomeTextPrimary),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_private_portal_button")
                            ) {
                                Text("Portal", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Button(
                                onClick = onOpenLogin,
                                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.4f)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("header_login_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Iniciar sesión", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (signedInEmail != null) {
                            Button(
                                onClick = onOpenPrivatePortal,
                                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.4f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("header_panel_button")
                            ) {
                                Icon(Icons.Default.Dashboard, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Mi Panel", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        } else {
                            Button(
                                onClick = onOpenLogin,
                                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.4f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("header_login_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Iniciar sesión", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                        IconButton(
                            onClick = { mobileMenuOpen = !mobileMenuOpen },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("mobile_header_menu_button")
                        ) {
                            Icon(
                                imageVector = if (mobileMenuOpen) Icons.Default.Close else Icons.Default.Menu,
                                contentDescription = if (mobileMenuOpen) "Cerrar menú" else "Abrir menú",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            if (!isWideScreen) {
                AnimatedVisibility(
                    visible = mobileMenuOpen,
                    enter = expandVertically(tween(PublicMotionSpec.resolveDuration(260, reducedMotion))) +
                        fadeIn(tween(PublicMotionSpec.resolveDuration(220, reducedMotion))),
                    exit = shrinkVertically(tween(PublicMotionSpec.resolveDuration(200, reducedMotion))) +
                        fadeOut(tween(PublicMotionSpec.resolveDuration(160, reducedMotion)))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(WelcomeSurfaceDark.copy(alpha = 0.98f))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PublicTab.entries.forEach { tab ->
                            val isSelected = selectedTab == tab.index
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) WelcomeElectricViolet.copy(alpha = 0.24f) else Color.Transparent)
                                    .clickable {
                                        onSelectTab(tab.index)
                                        mobileMenuOpen = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isSelected) Color.White else WelcomeTextSecondary,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(WelcomeElectricCyan)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = SportOutline.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 4.dp))
                        if (signedInEmail != null) {
                            Surface(
                                color = WelcomeSurfaceElevated.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SportOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.AccountCircle, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(24.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Sesión activa", style = MaterialTheme.typography.labelSmall, color = WelcomeElectricCyan)
                                        Text(signedInEmail, style = MaterialTheme.typography.bodySmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        mobileMenuOpen = false
                                        onOpenPrivatePortal()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("open_private_portal_button")
                                ) {
                                    Icon(Icons.Default.Dashboard, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Mi Panel", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        mobileMenuOpen = false
                                        onSignOut?.invoke()
                                    },
                                    border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.55f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("header_signout_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Cerrar sesión", fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        mobileMenuOpen = false
                                        onOpenEnrollment()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("mobile_drawer_enroll_button")
                                ) {
                                    Text("Inscribirme", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        mobileMenuOpen = false
                                        onOpenLogin()
                                    },
                                    border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.65f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = WelcomeTextPrimary),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("open_private_portal_button")
                                ) {
                                    Text("Iniciar sesión", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                mobileMenuOpen = false
                                onOpenWhatsApp()
                            },
                            border = BorderStroke(1.dp, SportOutline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp), tint = WelcomeElectricCyan)
                            Spacer(Modifier.width(8.dp))
                            Text("Contactar (${PublicCatalog.WHATSAPP_NUMBER_DISPLAY})", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            CinematicDivider()
        }
    }
}

@Composable
private fun HeaderNavLink(
    label: String,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val textColor by animateColorAsState(
        targetValue = when {
            selected -> Color.White
            hovered -> WelcomeElectricCyan
            else -> WelcomeTextSecondary
        },
        animationSpec = tween(PublicMotionSpec.resolveDuration(200, reducedMotion)),
        label = "nav_link_color"
    )
    val indicatorWidth by animateDpAsState(
        targetValue = when {
            selected -> 28.dp
            hovered -> 16.dp
            else -> 0.dp
        },
        animationSpec = tween(PublicMotionSpec.resolveDuration(220, reducedMotion)),
        label = "nav_link_underline"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .width(indicatorWidth)
                .height(2.5.dp)
                .background(
                    Brush.horizontalGradient(listOf(WelcomeElectricBlue, WelcomeElectricCyan, WelcomeElectricVioletBright)),
                    RoundedCornerShape(2.dp)
                )
        )
    }
}

@Composable
fun PublicBottomNavBar(
    selectedTab: Int,
    reducedMotion: Boolean,
    onSelectTab: (Int) -> Unit
) {
    Surface(
        color = WelcomeAbyss.copy(alpha = 0.96f),
        shadowElevation = 10.dp
    ) {
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
            CinematicDivider()
            NavigationBar(
                containerColor = Color.Transparent,
                contentColor = Color.White,
                windowInsets = WindowInsets(0, 0, 0, 0)
            ) {
                val icons = listOf(
                    Icons.Default.Home,
                    Icons.Default.PhotoLibrary,
                    Icons.Default.SportsBasketball,
                    Icons.Default.Info
                )
                val navColors = cinematicNavBarColors()
                PublicTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab.index
                    val pillWidth by animateDpAsState(
                        targetValue = if (isSelected) 28.dp else 0.dp,
                        animationSpec = tween(PublicMotionSpec.resolveDuration(240, reducedMotion)),
                        label = "bottom_pill_${tab.index}"
                    )
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { onSelectTab(tab.index) },
                        colors = navColors,
                        icon = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .width(pillWidth)
                                        .height(2.dp)
                                        .background(WelcomeElectricCyan, RoundedCornerShape(2.dp))
                                )
                                Spacer(Modifier.height(3.dp))
                                Icon(icons[tab.index], contentDescription = tab.label)
                            }
                        },
                        label = {
                            Text(
                                text = tab.label,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag("bottom_nav_${tab.label.lowercase()}")
                    )
                }
            }
        }
    }
}

@Composable
fun PublicHeroSection(
    entered: Boolean,
    isWideScreen: Boolean,
    reducedMotion: Boolean,
    onOpenEnrollment: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onExploreClick: () -> Unit,
    signedInEmail: String? = null,
    onOpenPrivatePortal: () -> Unit = onOpenLogin
) {
    val heroSlides = remember {
        listOf(
            R.drawable.img_flyer_equipo_grupal to "Plantel oficial en cancha · Lambayeque",
            R.drawable.img_categoria_infantiles to "Entrenamiento formativo · Infantiles",
            R.drawable.img_categoria_cadetes to "Competencia y carácter · Cadetes"
        )
    }
    var slideIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            while (true) {
                delay(5600L)
                slideIndex = (slideIndex + 1) % heroSlides.size
            }
        }
    }

    val heroHeight = if (isWideScreen) 470.dp else 430.dp
    // One-shot calm arrival zoom (zero infinite loop overhead on large photo)
    val heroScale by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1.0f else 1.06f,
        animationSpec = tween(
            durationMillis = PublicMotionSpec.resolveDuration(950, reducedMotion),
            easing = FastOutSlowInEasing
        ),
        label = "hero_arrival_zoom"
    )
    val heroPhotoAlpha by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1f else 0.15f,
        animationSpec = tween(
            durationMillis = PublicMotionSpec.resolveDuration(PublicMotionSpec.HERO_IMAGE_DURATION_MS, reducedMotion),
            easing = FastOutSlowInEasing
        ),
        label = "hero_photo_alpha"
    )

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = WelcomeAbyss),
        border = BorderStroke(
            width = 1.25.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    WelcomeElectricBlue.copy(alpha = 0.65f),
                    WelcomeElectricVioletBright.copy(alpha = 0.8f),
                    WelcomeElectricCyan.copy(alpha = 0.45f)
                )
            )
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(heroHeight)) {
            Crossfade(
                targetState = heroSlides[slideIndex],
                animationSpec = tween(PublicMotionSpec.resolveDuration(650, reducedMotion)),
                label = "hero_crossfade",
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        this.scaleX = heroScale
                        this.scaleY = heroScale
                        this.alpha = heroPhotoAlpha
                    }
            ) { (resId, caption) ->
                Image(
                    painter = painterResource(id = resId),
                    contentDescription = caption,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }

            // Deep midnight-navy scrim + electric blue/violet stadium corner glow (draw phase, cached)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val verticalScrim = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to WelcomeAbyss.copy(alpha = 0.36f),
                                0.42f to WelcomeIndigoDeep.copy(alpha = 0.62f),
                                0.78f to WelcomeMidnightNavy.copy(alpha = 0.88f),
                                1.00f to WelcomeAbyss.copy(alpha = 0.97f)
                            )
                        )
                        val blueGlow = Brush.radialGradient(
                            colors = listOf(WelcomeElectricBlue.copy(alpha = 0.32f), Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.18f),
                            radius = (size.width * 0.68f).coerceAtLeast(1f)
                        )
                        val violetGlow = Brush.radialGradient(
                            colors = listOf(WelcomeElectricVioletBright.copy(alpha = 0.30f), Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.80f),
                            radius = (size.width * 0.72f).coerceAtLeast(1f)
                        )
                        onDrawBehind {
                            drawRect(verticalScrim)
                            drawRect(blueGlow)
                            drawRect(violetGlow)
                        }
                    }
            )

            // Prominent official transparent crest with luminous halo (no white box or circle)
            StaggeredEntrance(
                visible = entered,
                delayMs = 70,
                durationMs = 420,
                reducedMotion = reducedMotion,
                offsetY = (-6).dp,
                initialScale = 0.9f,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp)
            ) {
                CinematicCrestBadge(
                    sizeDp = if (isWideScreen) 78 else 64,
                    glowEnabled = true
                )
            }

            // Accessible slide selector indicators (each reserves a full 48.dp x 48.dp touch target)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                heroSlides.indices.forEach { idx ->
                    val active = idx == slideIndex
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { slideIndex = idx }
                            .semantics {
                                contentDescription = "Mostrar fotografía ${idx + 1} de ${heroSlides.size}"
                            }
                            .testTag("hero_slide_dot_$idx")
                    ) {
                        Box(
                            modifier = Modifier
                                .width(if (active) 24.dp else 8.dp)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (active) {
                                        Brush.horizontalGradient(listOf(WelcomeElectricCyan, WelcomeElectricVioletBright))
                                    } else {
                                        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.45f)))
                                    }
                                )
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(if (isWideScreen) 24.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StaggeredEntrance(
                    visible = entered,
                    delayMs = 110,
                    durationMs = 360,
                    reducedMotion = reducedMotion,
                    offsetY = 12.dp
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .width(26.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Brush.horizontalGradient(listOf(WelcomeElectricCyan, WelcomeElectricVioletBright)))
                        )
                        Surface(
                            color = WelcomeIndigoDeep.copy(alpha = 0.90f),
                            border = BorderStroke(1.dp, WelcomeElectricCyan.copy(alpha = 0.60f)),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "ESCUELA DE BÁSQUETBOL · LAMBAYEQUE",
                                style = MaterialTheme.typography.labelSmall,
                                color = WelcomeTextPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                StaggeredEntrance(
                    visible = entered,
                    delayMs = 170,
                    durationMs = PublicMotionSpec.TITLE_DURATION_MS,
                    reducedMotion = reducedMotion,
                    offsetY = 18.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = PublicCatalog.MOTTO,
                            style = (if (isWideScreen) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displayMedium).copy(
                                shadow = Shadow(
                                    color = WelcomeElectricViolet.copy(alpha = 0.55f),
                                    offset = Offset(0f, 3f),
                                    blurRadius = 14f
                                )
                            ),
                            color = Color.White
                        )
                        Text(
                            text = PublicCatalog.SUB_MOTTO,
                            style = MaterialTheme.typography.bodyLarge,
                            color = WelcomeTextSecondary
                        )
                    }
                }

                StaggeredEntrance(
                    visible = entered,
                    delayMs = 260,
                    durationMs = 380,
                    reducedMotion = reducedMotion,
                    offsetY = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AthleticPrimaryButton(
                            text = "Inscribirme",
                            reducedMotion = reducedMotion,
                            onClick = onOpenEnrollment,
                            modifier = Modifier.weight(1f).testTag("public_enroll_cta")
                        )
                        OutlinedButton(
                            onClick = if (signedInEmail != null) onOpenPrivatePortal else onOpenLogin,
                            border = BorderStroke(1.25.dp, WelcomeBorderSoft.copy(alpha = 0.78f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = WelcomeMidnightNavy.copy(alpha = 0.74f),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("hero_login_button")
                        ) {
                            Icon(
                                if (signedInEmail != null) Icons.Default.Dashboard else Icons.AutoMirrored.Filled.Login,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                                tint = WelcomeElectricCyan
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (signedInEmail != null) "Mi Panel" else "Iniciar sesión",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                StaggeredEntrance(
                    visible = entered,
                    delayMs = 340,
                    durationMs = 320,
                    reducedMotion = reducedMotion,
                    offsetY = 8.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onExploreClick)
                                .padding(vertical = 4.dp)
                                .testTag("hero_explore_indicator")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Descubrir más",
                                tint = WelcomeElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Explorar disciplinas y logros",
                                style = MaterialTheme.typography.labelSmall,
                                color = WelcomeTextSecondary
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenWhatsApp)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("public_whatsapp_cta")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "WhatsApp",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AthleticPrimaryButton(
    text: String,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()

    val scale by animateFloatAsState(
        targetValue = when {
            reducedMotion -> 1f
            pressed -> 0.97f
            hovered -> 1.02f
            else -> 1f
        },
        animationSpec = tween(PublicMotionSpec.resolveDuration(160, reducedMotion)),
        label = "btn_scale"
    )
    val startColor by animateColorAsState(
        targetValue = if (pressed) WelcomeElectricVioletPressed else WelcomeElectricViolet,
        animationSpec = tween(PublicMotionSpec.resolveDuration(180, reducedMotion)),
        label = "btn_grad_start"
    )
    val endColor by animateColorAsState(
        targetValue = if (pressed) WelcomeIndigoAccent else WelcomeElectricBlue,
        animationSpec = tween(PublicMotionSpec.resolveDuration(180, reducedMotion)),
        label = "btn_grad_end"
    )
    val shape = RoundedCornerShape(12.dp)

    Button(
        onClick = onClick,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
        border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.45f)),
        shape = shape,
        contentPadding = PaddingValues(0.dp),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 4.dp,
            hoveredElevation = 8.dp,
            pressedElevation = 1.dp
        ),
        modifier = modifier
            .height(48.dp)
            .graphicsLayer {
                this.scaleX = scale
                this.scaleY = scale
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(listOf(startColor, WelcomeIndigoAccent, endColor)), shape)
                .padding(horizontal = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun AthleticCategoryCard(
    category: PublicCategoryInfo,
    reducedMotion: Boolean,
    onPhotoClick: () -> Unit,
    onConsult: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()

    val imageZoom by animateFloatAsState(
        targetValue = if (!reducedMotion && (hovered || pressed)) 1.045f else 1f,
        animationSpec = tween(PublicMotionSpec.resolveDuration(300, reducedMotion)),
        label = "cat_img_zoom"
    )
    val elevation by animateDpAsState(
        targetValue = if (hovered || pressed) 6.dp else 2.dp,
        animationSpec = tween(PublicMotionSpec.resolveDuration(220, reducedMotion)),
        label = "cat_card_elev"
    )
    val borderColor by animateColorAsState(
        targetValue = if (hovered || pressed) WelcomeElectricVioletBright else SportOutline.copy(alpha = 0.72f),
        animationSpec = tween(PublicMotionSpec.resolveDuration(220, reducedMotion)),
        label = "cat_border"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        border = BorderStroke(if (hovered || pressed) 1.5.dp else 1.dp, borderColor),
        colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark.copy(alpha = 0.92f))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .clickable(interactionSource = interaction, indication = null, onClick = onPhotoClick)
            ) {
                Image(
                    painter = painterResource(id = category.drawableRes),
                    contentDescription = "${category.name} - Básquetbol",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            this.scaleX = imageZoom
                            this.scaleY = imageZoom
                        }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, WelcomeAbyss.copy(alpha = if (hovered) 0.58f else 0.78f))
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = category.name.uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = WelcomeElectricViolet,
                        border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = category.ageRange,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(132.dp)
                        .background(Brush.verticalGradient(listOf(WelcomeElectricCyan, WelcomeElectricVioletBright)))
                )
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Disciplina: Básquetbol Formativo",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeElectricCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = category.highlight,
                        style = MaterialTheme.typography.bodyMedium,
                        color = WelcomeTextPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(15.dp), tint = WelcomeVioletGlow)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = category.scheduleInfo,
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeTextSecondary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onConsult,
                            colors = ButtonDefaults.textButtonColors(contentColor = WelcomeElectricCyan),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("consult_cat_${category.name}")
                        ) {
                            Text("Consultar categoría", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PublicFooter(
    onSelectTab: (Int) -> Unit,
    onOpenLogin: () -> Unit,
    onOpenPortal: () -> Unit,
    onOpenInstagram: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    signedInEmail: String? = null,
    onSignOut: (() -> Unit)? = null
) {
    Surface(
        color = WelcomeAbyss.copy(alpha = 0.96f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CinematicDivider()
            Column(
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CinematicCrestBadge(sizeDp = 52, glowEnabled = false)
                    Column {
                        Text(
                            text = PublicCatalog.SHORT_NAME.uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Text(
                            text = "Escuela de Básquetbol · Formación y Valores",
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeElectricCyan
                        )
                    }
                }

                Text(
                    text = PublicCatalog.SUB_MOTTO,
                    style = MaterialTheme.typography.bodyMedium,
                    color = WelcomeTextSecondary
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("${PublicCatalog.VENUE_NAME} · ${PublicCatalog.VENUE_CITY}", style = MaterialTheme.typography.bodySmall, color = WelcomeTextSecondary)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onOpenWhatsApp() }
                            .padding(vertical = 2.dp)
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, tint = WelcomeVioletGlow, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "WhatsApp: +51 ${PublicCatalog.WHATSAPP_NUMBER_DISPLAY} · Alt: ${PublicCatalog.SECONDARY_PHONE_DISPLAY}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onOpenInstagram() }
                            .padding(vertical = 2.dp)
                    ) {
                        Icon(Icons.Default.SportsBasketball, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Instagram: ${PublicCatalog.INSTAGRAM_HANDLE}",
                            style = MaterialTheme.typography.bodySmall,
                            color = WelcomeElectricCyan,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PublicTab.entries.forEach { tab ->
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onSelectTab(tab.index) }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = WelcomeTextSecondary
                            )
                        }
                    }
                    if (signedInEmail != null) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onOpenPortal() }
                                .padding(vertical = 6.dp)
                                .testTag("footer_panel_link")
                        ) {
                            Text(
                                text = "Mi Panel",
                                style = MaterialTheme.typography.labelLarge,
                                color = WelcomeElectricCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (onSignOut != null) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onSignOut() }
                                    .padding(vertical = 6.dp)
                                    .testTag("footer_signout_link")
                            ) {
                                Text(
                                    text = "Cerrar sesión",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = WelcomeVioletGlow,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onOpenLogin() }
                                .padding(vertical = 6.dp)
                                .testTag("footer_login_link")
                        ) {
                            Text(
                                text = "Iniciar sesión",
                                style = MaterialTheme.typography.labelLarge,
                                color = WelcomeElectricCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onOpenPortal() }
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = "Portal",
                                style = MaterialTheme.typography.labelLarge,
                                color = WelcomeVioletGlow,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                HorizontalDivider(color = SportOutline.copy(alpha = 0.6f))

                Text(
                    text = "© 2026 Sports Athletic Lambayeque. Todos los derechos reservados.",
                    style = MaterialTheme.typography.labelSmall,
                    color = WelcomeTextSecondary.copy(alpha = 0.72f)
                )
            }
        }
    }
}
