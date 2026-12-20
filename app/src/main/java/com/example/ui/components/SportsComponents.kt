package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.ClassSession
import com.example.model.GalleryPhoto
import com.example.model.SessionStatus
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusFinishedBg
import com.example.ui.theme.StatusFinishedFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportSurface
import com.example.ui.theme.SportSurfaceElevated
import com.example.ui.theme.StatusActiveBg
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusCompletedBg
import com.example.ui.theme.StatusCompletedFg
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusInfoBg
import com.example.ui.theme.StatusInfoFg
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.StatusPendingFg
import com.example.util.LimaTime
import com.example.util.SalErrorClassifier

@Composable
fun OfficialCrestBadge(sizeDp: Int = 44) {
    Image(
        painter = painterResource(id = R.drawable.img_logo_official),
        contentDescription = "Escudo oficial Sports Athletic Lambayeque",
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color.White),
        contentScale = ContentScale.Fit
    )
}

fun resolveLiveSessionStatus(session: ClassSession): Pair<String, Pair<Color, Color>> {
    if (session.parsedStatus == SessionStatus.CANCELLED) {
        return "Cancelada" to (StatusErrorBg to StatusErrorFg)
    }
    if (session.parsedStatus == SessionStatus.MODIFIED) {
        return "Modificada" to (StatusPendingBg to StatusPendingFg)
    }
    val today = LimaTime.todayDateStr()
    val nowMin = LimaTime.currentMinutesInLima()
    return when {
        session.sessionDate < today || (session.sessionDate == today && nowMin >= session.endMinutes) ->
            "Finalizada" to (StatusCompletedBg to StatusCompletedFg)
        session.sessionDate == today && nowMin in session.startMinutes until session.endMinutes ->
            "En curso" to (StatusActiveBg to StatusActiveFg)
        else ->
            "Programada" to (StatusInfoBg to StatusInfoFg)
    }
}

private fun resolveSessionStatusIcon(label: String): ImageVector = when (label) {
    "Cancelada" -> Icons.Default.ErrorOutline
    "Modificada" -> Icons.Default.EditCalendar
    "Finalizada" -> Icons.Default.TaskAlt
    "En curso" -> Icons.Default.PlayCircle
    else -> Icons.Default.EventAvailable
}

@Composable
fun StatusBadge(
    label: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.45f)),
        modifier = modifier
            .padding(2.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Estado: $label"
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                color = fg,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ClassSessionCard(
    session: ClassSession,
    modifier: Modifier = Modifier,
    actions: @Composable (() -> Unit)? = null
) {
    val (label, colors) = resolveLiveSessionStatus(session)
    val accentBarColor = when (label) {
        "Cancelada" -> SportRed
        "En curso" -> StatusActiveFg
        "Modificada" -> GoldAccent
        else -> colors.second
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SportSurface),
        border = BorderStroke(1.dp, SportOutline),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(accentBarColor)
            )
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.groupName,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = LimaTime.formatSpanishDate(session.sessionDate),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusBadge(
                        label = label,
                        bg = colors.first,
                        fg = colors.second,
                        icon = resolveSessionStatusIcon(label)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = GoldAccent)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = LimaTime.formatRange12h(session.startMinutes.toInt(), session.endMinutes.toInt()),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Prof. ${session.coachName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = session.facilityName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (session.cancelReason.isNotBlank()) {
                    Surface(
                        color = StatusErrorBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SportRed.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "Motivo de cancelación: ${session.cancelReason}",
                            color = StatusErrorFg,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (session.notes.isNotBlank()) {
                    Text(
                        text = session.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = GoldAccent
                    )
                }

                if (actions != null) {
                    actions()
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.Default.EventBusy,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SportSurfaceElevated),
        border = BorderStroke(1.dp, SportOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(36.dp), tint = GoldAccent)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun LoadingSection(
    label: String = "Sincronizando datos...",
    showSkeleton: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SportSurface),
            border = BorderStroke(1.dp, SportOutline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CircularProgressIndicator(
                    color = GoldAccent,
                    strokeWidth = 2.8.dp,
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        if (showSkeleton) {
            SalSkeletonList(count = 2)
        }
    }
}

@Composable
fun ErrorSection(message: String, onRetry: (() -> Unit)? = null) {
    val classified = remember(message) {
        SalErrorClassifier.classify(rawMessage = message)
    }
    SalErrorStateCard(
        error = classified,
        onRetry = onRetry
    )
}

@Composable
fun PhotoLightboxDialog(
    photo: GalleryPhoto,
    onDismiss: () -> Unit
) {
    PhotoLightboxDialog(
        photos = listOf(photo),
        initialIndex = 0,
        reducedMotion = false,
        onDismiss = onDismiss
    )
}

@Composable
fun PhotoLightboxDialog(
    photos: List<GalleryPhoto>,
    initialIndex: Int,
    reducedMotion: Boolean = false,
    onDismiss: () -> Unit
) {
    if (photos.isEmpty()) return
    var currentIndex by remember(photos, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, photos.lastIndex))
    }
    val activePhoto = photos[currentIndex]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SportBlack.copy(alpha = 0.96f))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = SportRed, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = "${activePhoto.categoryTag.uppercase()} · ${currentIndex + 1} / ${photos.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .background(Color.White.copy(alpha = 0.12f), CircleShape)
                        .testTag("close_photo_lightbox")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar galería ampliada", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }

            AnimatedContent(
                targetState = activePhoto,
                transitionSpec = {
                    val dur = if (reducedMotion) 80 else 240
                    fadeIn(tween(dur)) togetherWith fadeOut(tween(dur / 2))
                },
                label = "lightbox_photo",
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(vertical = 56.dp)
            ) { item ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = item.drawableRes),
                        contentDescription = item.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(440.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onDismiss() },
                        contentScale = ContentScale.Fit
                    )
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
            }

            if (photos.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            currentIndex = if (currentIndex == 0) photos.lastIndex else currentIndex - 1
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .background(NavyDeep, CircleShape)
                            .testTag("lightbox_prev_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Foto anterior", tint = Color.White)
                    }
                    Text(
                        text = "Desliza o usa las flechas",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                    IconButton(
                        onClick = {
                            currentIndex = (currentIndex + 1) % photos.size
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .background(SportRed, CircleShape)
                            .testTag("lightbox_next_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Foto siguiente", tint = Color.White)
                    }
                }
            }
        }
    }
}
