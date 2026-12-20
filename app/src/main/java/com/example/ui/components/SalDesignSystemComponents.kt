package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SignalCellularConnectedNoInternet0Bar
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VpnKeyOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.SportSurface
import com.example.ui.theme.SportSurfaceElevated
import com.example.ui.theme.StatusActiveBg
import com.example.ui.theme.StatusActiveBorder
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusCompletedBg
import com.example.ui.theme.StatusCompletedBorder
import com.example.ui.theme.StatusCompletedFg
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorBorder
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusInfoBg
import com.example.ui.theme.StatusInfoBorder
import com.example.ui.theme.StatusInfoFg
import com.example.ui.theme.StatusLockedBg
import com.example.ui.theme.StatusLockedBorder
import com.example.ui.theme.StatusLockedFg
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.StatusPendingBorder
import com.example.ui.theme.StatusPendingFg
import com.example.ui.theme.StatusWarningBg
import com.example.ui.theme.StatusWarningBorder
import com.example.ui.theme.StatusWarningFg
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.FriendlyErrorInfo
import com.example.util.SalErrorKind

/**
 * Semantic status vocabulary pairing distinct icons, high-contrast dark surfaces, borders, and
 * default labels so status is never communicated by color alone.
 */
enum class SalSemanticStatus(
    val icon: ImageVector,
    val bg: Color,
    val fg: Color,
    val border: Color,
    val defaultLabel: String
) {
    ACTIVE(
        icon = Icons.Default.PlayCircle,
        bg = StatusActiveBg,
        fg = StatusActiveFg,
        border = StatusActiveBorder,
        defaultLabel = "Activo"
    ),
    PENDING(
        icon = Icons.Default.Schedule,
        bg = StatusPendingBg,
        fg = StatusPendingFg,
        border = StatusPendingBorder,
        defaultLabel = "Pendiente"
    ),
    COMPLETED(
        icon = Icons.Default.TaskAlt,
        bg = StatusCompletedBg,
        fg = StatusCompletedFg,
        border = StatusCompletedBorder,
        defaultLabel = "Completado"
    ),
    LOCKED(
        icon = Icons.Default.Lock,
        bg = StatusLockedBg,
        fg = StatusLockedFg,
        border = StatusLockedBorder,
        defaultLabel = "Bloqueado"
    ),
    ERROR(
        icon = Icons.Default.ErrorOutline,
        bg = StatusErrorBg,
        fg = StatusErrorFg,
        border = StatusErrorBorder,
        defaultLabel = "Error"
    ),
    INFO(
        icon = Icons.Default.Info,
        bg = StatusInfoBg,
        fg = StatusInfoFg,
        border = StatusInfoBorder,
        defaultLabel = "Informativo"
    ),
    WARNING(
        icon = Icons.Default.WarningAmber,
        bg = StatusWarningBg,
        fg = StatusWarningFg,
        border = StatusWarningBorder,
        defaultLabel = "Atención"
    )
}

@Composable
fun SalSemanticBadge(
    status: SalSemanticStatus,
    modifier: Modifier = Modifier,
    label: String = status.defaultLabel
) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "Estado: $label"
        },
        shape = RoundedCornerShape(999.dp),
        color = status.bg,
        border = BorderStroke(1.dp, status.border.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = status.icon,
                contentDescription = null,
                tint = status.fg,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                color = status.fg,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SalPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    useRedAccent: Boolean = false,
    testTag: String? = null
) {
    val container = if (useRedAccent) SportRed else GoldAccent
    val content = if (useRedAccent) Color.White else SportBlack
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = SportSurfaceElevated,
            disabledContentColor = WelcomeTextMuted
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = content,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SalSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (enabled) GoldAccent.copy(alpha = 0.65f) else SportOutline),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = GoldAccent,
            disabledContentColor = WelcomeTextMuted
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SalSectionTitleRow(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTag: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!eyebrow.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(3.dp)
                            .background(SportRed, RoundedCornerShape(2.dp))
                    )
                    Text(
                        text = eyebrow.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldAccent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = WelcomeTextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = onAction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .let { if (actionTag != null) it.testTag(actionTag) else it }
            ) {
                Text(
                    text = actionLabel,
                    color = GoldAccent,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun iconForErrorKind(kind: SalErrorKind): ImageVector = when (kind) {
    SalErrorKind.OFFLINE -> Icons.Default.CloudOff
    SalErrorKind.SLOW_CONNECTION -> Icons.Default.SignalCellularConnectedNoInternet0Bar
    SalErrorKind.APP_CHECK_FAILED -> Icons.Default.WarningAmber
    SalErrorKind.AUTH_ERROR -> Icons.Default.VpnKeyOff
    SalErrorKind.EMAIL_NOT_VERIFIED -> Icons.Default.MarkEmailUnread
    SalErrorKind.PERMISSION_DENIED -> Icons.Default.Lock
    SalErrorKind.MISSING_INDEX -> Icons.Default.SyncProblem
    SalErrorKind.NOT_FOUND -> Icons.Default.SearchOff
    SalErrorKind.PENDING_SYNC -> Icons.Default.SyncProblem
    SalErrorKind.UPLOAD_INTERRUPTED -> Icons.Default.WarningAmber
    SalErrorKind.SESSION_EXPIRED -> Icons.Default.VpnKeyOff
    SalErrorKind.GENERIC -> Icons.Default.ErrorOutline
}

private fun statusForErrorKind(kind: SalErrorKind): SalSemanticStatus = when (kind) {
    SalErrorKind.OFFLINE, SalErrorKind.SLOW_CONNECTION, SalErrorKind.PENDING_SYNC,
    SalErrorKind.UPLOAD_INTERRUPTED, SalErrorKind.EMAIL_NOT_VERIFIED, SalErrorKind.MISSING_INDEX,
    SalErrorKind.APP_CHECK_FAILED ->
        SalSemanticStatus.WARNING
    SalErrorKind.PERMISSION_DENIED -> SalSemanticStatus.LOCKED
    SalErrorKind.NOT_FOUND -> SalSemanticStatus.INFO
    SalErrorKind.AUTH_ERROR, SalErrorKind.SESSION_EXPIRED, SalErrorKind.GENERIC -> SalSemanticStatus.ERROR
}

@Composable
fun SalErrorStateCard(
    error: FriendlyErrorInfo,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    retryTag: String = "sal_error_retry_button"
) {
    val semantic = statusForErrorKind(error.kind)
    val icon = iconForErrorKind(error.kind)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("sal_error_state_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = semantic.bg),
        border = BorderStroke(1.dp, semantic.border.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(semantic.border.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = semantic.fg,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = error.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = semantic.fg,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text(
                text = error.message,
                style = MaterialTheme.typography.bodyMedium,
                color = WelcomeTextPrimary
            )
            if (error.actionHint.isNotBlank()) {
                Text(
                    text = error.actionHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextSecondary
                )
            }
            val showRetry = onRetry != null && error.canRetry
            val showSecondary = !secondaryLabel.isNullOrBlank() && onSecondaryAction != null
            if (showRetry || showSecondary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showRetry && onRetry != null) {
                        SalPrimaryButton(
                            text = "Reintentar",
                            onClick = onRetry,
                            icon = Icons.Default.Refresh,
                            useRedAccent = semantic == SalSemanticStatus.ERROR,
                            testTag = retryTag,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (showSecondary && onSecondaryAction != null && !secondaryLabel.isNullOrBlank()) {
                        SalSecondaryButton(
                            text = secondaryLabel,
                            onClick = onSecondaryAction,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SalPermissionDeniedCard(
    title: String = "Acceso restringido",
    subtitle: String = "Tu perfil actual no tiene permisos habilitados para abrir este módulo.",
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sal_permission_denied_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SportSurface),
        border = BorderStroke(1.dp, StatusLockedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SalSemanticBadge(status = SalSemanticStatus.LOCKED, label = "Sin permisos")
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(StatusLockedBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Módulo restringido",
                    tint = StatusLockedFg,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = WelcomeTextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = WelcomeTextSecondary
            )
            if (onBack != null) {
                SalSecondaryButton(
                    text = "Volver al inicio",
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    testTag = "permission_denied_back_button"
                )
            }
        }
    }
}

@Composable
fun SalSuccessFeedbackBanner(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    isWarning: Boolean = false,
    reducedMotion: Boolean = rememberPrefersReducedMotion()
) {
    val visible = !message.isNullOrBlank()
    val status = when {
        isError -> SalSemanticStatus.ERROR
        isWarning -> SalSemanticStatus.WARNING
        else -> SalSemanticStatus.ACTIVE
    }
    val icon = when {
        isError -> Icons.Default.ErrorOutline
        isWarning -> Icons.Default.WarningAmber
        else -> Icons.Default.CheckCircle
    }
    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(180)) + expandVertically(tween(200)),
        exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(140)) + shrinkVertically(tween(160)),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("sal_feedback_banner"),
            shape = RoundedCornerShape(14.dp),
            color = status.bg,
            border = BorderStroke(1.dp, status.border.copy(alpha = 0.75f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = status.fg,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WelcomeTextPrimary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dismiss_feedback_banner")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cerrar aviso",
                        tint = status.fg
                    )
                }
            }
        }
    }
}

@Composable
fun SalConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancelar",
    isDestructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SportSurface,
        titleContentColor = WelcomeTextPrimary,
        textContentColor = WelcomeTextSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        },
        text = {
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            SalPrimaryButton(
                text = confirmLabel,
                onClick = onConfirm,
                useRedAccent = isDestructive,
                testTag = "sal_confirm_dialog_ok"
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("sal_confirm_dialog_cancel")
            ) {
                Text(dismissLabel, color = WelcomeTextSecondary, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun SalPaginatedListFooter(
    shownCount: Int,
    totalCount: Int,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    pageSize: Int = 15,
    itemLabel: String = "elementos"
) {
    if (totalCount <= shownCount) return
    val remaining = (totalCount - shownCount).coerceAtLeast(0)
    val nextBatch = remaining.coerceAtMost(pageSize.coerceAtLeast(1))
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Mostrando $shownCount de $totalCount $itemLabel",
            style = MaterialTheme.typography.labelSmall,
            color = WelcomeTextMuted
        )
        SalSecondaryButton(
            text = "Cargar $nextBatch más",
            onClick = onLoadMore,
            icon = Icons.Default.ExpandMore,
            testTag = "sal_paginated_load_more",
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun <T> SalFilterChipRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    labelOf: (T) -> String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(option) },
                label = {
                    Text(
                        text = labelOf(option),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = SportSurfaceElevated,
                    labelColor = WelcomeTextSecondary,
                    selectedContainerColor = SportRed,
                    selectedLabelColor = Color.White,
                    selectedLeadingIconColor = Color.White
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isSelected,
                    borderColor = SportOutline,
                    selectedBorderColor = GoldAccent.copy(alpha = 0.7f)
                )
            )
        }
    }
}
