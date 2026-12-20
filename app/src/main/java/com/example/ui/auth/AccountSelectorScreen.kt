package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.UserRole
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.SavedAccountRecord
import com.example.ui.components.AccountAvatar
import com.example.ui.components.ClearAllRememberedAccountsDialog
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.theme.BarlowCondensedFontFamily
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.SportRedGlow
import com.example.ui.theme.StatusActiveBg
import com.example.ui.theme.StatusActiveBorder
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusInfoBg
import com.example.ui.theme.StatusInfoBorder
import com.example.ui.theme.StatusInfoFg
import com.example.ui.theme.StatusLockedBg
import com.example.ui.theme.StatusLockedFg
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.StatusPendingBorder
import com.example.ui.theme.StatusPendingFg
import com.example.ui.theme.TabularNumericStyle
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary

/**
 * Remembered account selector displayed after sign-out or when the user is signed out with
 * at least 1 remembered account on this device (max 3), as well as on cold start when signed in
 * with 2+ remembered accounts.
 *
 * Security invariants:
 * - Metadata-only (name, normalized email, informational role, HTTPS photo URL, last active epoch).
 * - NEVER displays or stores passwords, hashes, ID tokens, refresh tokens, or private records.
 * - Selecting an inactive account ALWAYS requires fresh authentication against Firebase Auth
 *   and re-fetches the authoritative role and account status from Firestore/token claims.
 */
@Composable
fun AccountSelectorScreen(
    savedAccounts: List<SavedAccountRecord>,
    isSignedIn: Boolean,
    activeUid: String?,
    activeEmail: String?,
    onContinueActive: () -> Unit,
    onSelectInactiveAccount: (SavedAccountRecord) -> Unit,
    onRemoveAccount: (SavedAccountRecord) -> Unit,
    onAddAccount: () -> Unit,
    onGoToWelcome: () -> Unit,
    modifier: Modifier = Modifier,
    onUseOtherAccount: () -> Unit = onAddAccount,
    onClearAllAccounts: () -> Unit = {},
    isSuperAdminAuthorized: Boolean = false
) {
    val activeEmailLower = activeEmail?.trim()?.lowercase().orEmpty()
    val isSuper = isSignedIn && isSuperAdminAuthorized
    val visibleAccounts = remember(savedAccounts, isSuper) {
        if (isSuper) savedAccounts else savedAccounts.take(MAX_SAVED_ACCOUNTS)
    }
    val canAddMore = isSuper || visibleAccounts.size < MAX_SAVED_ACCOUNTS
    var manageMode by remember { mutableStateOf(false) }
    var showClearAllDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WelcomeAbyss)
            .testTag("account_selector_screen")
    ) {
        // Subtle stadium backdrop aligned with WelcomeScreen visual identity
        Image(
            painter = painterResource(id = R.drawable.img_welcome_stadium_1797523971026),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.24f,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            WelcomeAbyss.copy(alpha = 0.86f),
                            WelcomeIndigoDeep.copy(alpha = 0.90f),
                            WelcomeMidnightNavy.copy(alpha = 0.96f),
                            WelcomeAbyss
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            WelcomeElectricViolet.copy(alpha = 0.22f),
                            Color.Transparent
                        ),
                        radius = 780f
                    )
                )
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter
        ) {
            val isWide = maxWidth >= 600.dp
            val isCompactHeight = maxHeight < 640.dp
            val isDenseList = visibleAccounts.size >= MAX_SAVED_ACCOUNTS
            val contentMaxWidth = if (isWide) 560.dp else 520.dp
            val horizontalPad = if (isWide) 28.dp else 20.dp
            val verticalPad = when {
                isCompactHeight -> 12.dp
                isDenseList -> 16.dp
                else -> 24.dp
            }

            Column(
                modifier = Modifier
                    .widthIn(max = contentMaxWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = horizontalPad, vertical = verticalPad),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(
                        when {
                            isCompactHeight -> 10.dp
                            isDenseList -> 10.dp
                            else -> 16.dp
                        }
                    )
                ) {
                    // Header: Crest + Brand + Display prompt
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isCompactHeight || isDenseList) 5.dp else 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(
                                    when {
                                        isCompactHeight -> 58.dp
                                        isDenseList -> 66.dp
                                        else -> 82.dp
                                    }
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            GoldAccent.copy(alpha = 0.26f),
                                            WelcomeElectricViolet.copy(alpha = 0.14f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .border(
                                    width = 1.5.dp,
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            GoldAccent.copy(alpha = 0.75f),
                                            WelcomeElectricVioletBright.copy(alpha = 0.65f)
                                        )
                                    ),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            OfficialCrestBadge(
                                sizeDp = when {
                                    isCompactHeight -> 48
                                    isDenseList -> 54
                                    else -> 68
                                }
                            )
                        }

                        Text(
                            text = stringResource(R.string.welcome_academy_title),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = BarlowCondensedFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 2.sp,
                                fontSize = 13.sp
                            ),
                            color = GoldAccent,
                            textAlign = TextAlign.Center
                        )

                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(SportRed, GoldAccent, WelcomeElectricCyan)
                                    )
                                )
                        )

                        Text(
                            text = stringResource(R.string.account_selector_title),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFamily = BarlowCondensedFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isCompactHeight || isDenseList) 26.sp else 30.sp,
                                lineHeight = if (isCompactHeight || isDenseList) 29.sp else 34.sp
                            ),
                            color = WelcomeTextPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("account_selector_heading")
                        )

                        Text(
                            text = if (visibleAccounts.size == 1) {
                                stringResource(R.string.account_selector_subtitle_single)
                            } else {
                                stringResource(R.string.account_selector_subtitle_multiple)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = WelcomeTextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 420.dp)
                        )
                    }

                    // Section header: counter + Manage accounts toggle
                    if (visibleAccounts.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = stringResource(R.string.account_selector_section_label).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp
                                    ),
                                    color = WelcomeTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (canAddMore) StatusInfoBg else StatusPendingBg,
                                    border = BorderStroke(
                                        1.dp,
                                        if (canAddMore) StatusInfoBorder.copy(alpha = 0.55f) else StatusPendingBorder.copy(alpha = 0.65f)
                                    ),
                                    modifier = Modifier.testTag("selector_account_count_badge")
                                ) {
                                    Text(
                                        text = if (isSuper) "${visibleAccounts.size}" else "${visibleAccounts.size}/$MAX_SAVED_ACCOUNTS",
                                        style = MaterialTheme.typography.labelSmall.merge(TabularNumericStyle).copy(
                                            fontWeight = FontWeight.ExtraBold
                                        ),
                                        color = if (canAddMore) StatusInfoFg else StatusPendingFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            TextButton(
                                onClick = { manageMode = !manageMode },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("selector_manage_accounts_button")
                            ) {
                                Icon(
                                    imageVector = if (manageMode) Icons.Default.Check else Icons.Default.ManageAccounts,
                                    contentDescription = null,
                                    tint = if (manageMode) GoldAccent else WelcomeElectricCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (manageMode) {
                                        stringResource(R.string.account_selector_manage_done)
                                    } else {
                                        stringResource(R.string.account_selector_manage_button)
                                    },
                                    color = if (manageMode) GoldAccent else WelcomeElectricCyan,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        // Remembered account cards (1 to 3)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            visibleAccounts.forEach { acc ->
                                val isActive = isSignedIn && (
                                    (!activeUid.isNullOrBlank() && acc.uid == activeUid) ||
                                        (activeEmailLower.isNotBlank() && acc.normalizedEmail == activeEmailLower)
                                    )
                                RememberedAccountCard(
                                    account = acc,
                                    isActive = isActive,
                                    manageMode = manageMode,
                                    onSelect = {
                                        if (isActive) onContinueActive() else onSelectInactiveAccount(acc)
                                    },
                                    onRemove = { onRemoveAccount(acc) },
                                    onUseOtherAccount = onUseOtherAccount
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = WelcomeSurfaceDark,
                            border = BorderStroke(1.dp, SportOutline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("selector_empty_state")
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwitchAccount,
                                    contentDescription = null,
                                    tint = WelcomeTextMuted,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = stringResource(R.string.account_selector_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = WelcomeTextPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = stringResource(R.string.account_selector_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WelcomeTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // 3-account device cap banner
                    if (!canAddMore && !isSuper) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusPendingBg,
                            border = BorderStroke(1.dp, StatusPendingBorder.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("selector_limit_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = StatusPendingFg,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.account_selector_limit_reached),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusPendingFg
                                )
                            }
                        }
                    }

                    // Action buttons
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onAddAccount,
                            enabled = canAddMore,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WelcomeElectricViolet,
                                contentColor = Color.White,
                                disabledContainerColor = WelcomeSurfaceElevated,
                                disabledContentColor = WelcomeTextMuted
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("selector_add_account_button")
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isSuper) stringResource(R.string.account_selector_add_button) else "${stringResource(R.string.account_selector_add_button)} (${visibleAccounts.size}/$MAX_SAVED_ACCOUNTS)",
                                style = MaterialTheme.typography.titleSmall.merge(TabularNumericStyle),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onUseOtherAccount,
                            border = BorderStroke(1.dp, WelcomeElectricCyan.copy(alpha = 0.65f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = WelcomeSurfaceDark.copy(alpha = 0.72f),
                                contentColor = WelcomeTextPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("selector_use_other_account_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Login,
                                contentDescription = null,
                                tint = WelcomeElectricCyan,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.account_selector_use_other_button),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isSignedIn) {
                            OutlinedButton(
                                onClick = onGoToWelcome,
                                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.35f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = WelcomeTextSecondary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("selector_welcome_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.account_selector_welcome_button),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (visibleAccounts.isNotEmpty()) {
                            TextButton(
                                onClick = { showClearAllDialog = true },
                                colors = ButtonDefaults.textButtonColors(contentColor = SportRedGlow),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("selector_clear_all_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.account_selector_clear_all_button),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Security & authoritative verification footer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = WelcomeSurfaceDark.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, SportOutline.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = WelcomeElectricCyan.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.account_selector_security_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = WelcomeTextMuted
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearAllDialog) {
        ClearAllRememberedAccountsDialog(
            onConfirm = {
                showClearAllDialog = false
                manageMode = false
                onClearAllAccounts()
            },
            onDismiss = { showClearAllDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RememberedAccountCard(
    account: SavedAccountRecord,
    isActive: Boolean,
    manageMode: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
    onUseOtherAccount: () -> Unit
) {
    val parsedRole = UserRole.fromRaw(account.role)
    val roleLabel = parsedRole.spanishLabel
    val (roleBg, roleFg) = when (parsedRole) {
        UserRole.SUPER_ADMIN, UserRole.ADMIN -> GoldAccent to NavyDeep
        UserRole.TEACHER -> WelcomeElectricViolet.copy(alpha = 0.28f) to WelcomeBorderSoft
        UserRole.STUDENT -> WelcomeElectricBlue.copy(alpha = 0.26f) to StatusInfoFg
        UserRole.PARENT -> WelcomeElectricCyan.copy(alpha = 0.22f) to WelcomeElectricCyan
        UserRole.GUEST -> StatusLockedBg to StatusLockedFg
    }
    var menuExpanded by remember(account.uid) { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) WelcomeSurfaceElevated else WelcomeSurfaceDark.copy(alpha = 0.94f)
        ),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = when {
                isActive -> WelcomeElectricVioletBright
                manageMode -> SportRedGlow.copy(alpha = 0.45f)
                else -> SportOutline
            }
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clickable(role = Role.Button, onClick = onSelect)
            .testTag("selector_account_${account.uid}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .border(
                        width = if (isActive) 2.dp else 1.dp,
                        color = if (isActive) GoldAccent else SportOutline,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                AccountAvatar(
                    displayName = account.displayName,
                    email = account.email,
                    role = account.role,
                    photoUrl = account.photoUrl,
                    sizeDp = 42
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = account.effectiveTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WelcomeTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = account.normalizedEmail,
                    style = MaterialTheme.typography.bodySmall,
                    color = WelcomeTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SelectorPill(
                        label = roleLabel,
                        bg = roleBg,
                        fg = roleFg
                    )
                    if (isActive) {
                        SelectorPill(
                            label = stringResource(R.string.account_selector_active_badge),
                            bg = StatusActiveBg,
                            fg = StatusActiveFg,
                            borderColor = StatusActiveBorder.copy(alpha = 0.65f)
                        )
                    } else {
                        SelectorPill(
                            label = stringResource(R.string.account_selector_remembered_badge),
                            bg = StatusInfoBg,
                            fg = StatusInfoFg,
                            borderColor = StatusInfoBorder.copy(alpha = 0.45f)
                        )
                    }
                }

                Text(
                    text = if (isActive) {
                        stringResource(R.string.account_selector_continue_active)
                    } else {
                        stringResource(R.string.account_selector_reauth_hint)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) WelcomeElectricCyan else WelcomeTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (manageMode) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("selector_remove_${account.uid}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "${stringResource(R.string.account_selector_remove_cd)} ${account.normalizedEmail}",
                        tint = SportRedGlow
                    )
                }
            } else {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("selector_menu_${account.uid}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "${stringResource(R.string.account_selector_menu_cd)} ${account.effectiveTitle}",
                            tint = WelcomeTextSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = WelcomeSurfaceElevated
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.account_selector_action_select),
                                    color = WelcomeTextPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Login,
                                    contentDescription = null,
                                    tint = WelcomeElectricCyan
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onSelect()
                            },
                            modifier = Modifier.testTag("selector_menu_select_${account.uid}")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.account_selector_action_remove),
                                    color = SportRedGlow
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = SportRedGlow
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRemove()
                            },
                            modifier = Modifier.testTag("selector_menu_remove_${account.uid}")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.account_selector_action_use_other),
                                    color = WelcomeTextPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.SwitchAccount,
                                    contentDescription = null,
                                    tint = GoldAccent
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onUseOtherAccount()
                            },
                            modifier = Modifier.testTag("selector_menu_use_other_${account.uid}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectorPill(
    label: String,
    bg: Color,
    fg: Color,
    borderColor: Color? = null
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = borderColor?.let { BorderStroke(0.75.dp, it) }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 10.5.sp
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
