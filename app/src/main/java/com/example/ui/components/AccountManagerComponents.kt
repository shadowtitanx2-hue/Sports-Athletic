package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.SavedAccountRecord
import com.example.security.initialsForName
import com.example.security.isAuthorizedSuperAdminSession
import com.example.security.isValidHttpsPhotoUrl
import com.example.security.maskEmail
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricViolet

@Composable
fun AccountAvatar(
    displayName: String,
    email: String,
    role: String,
    photoUrl: String = "",
    sizeDp: Int = 40,
    modifier: Modifier = Modifier
) {
    val parsedRole = UserRole.fromRaw(role)
    val bgColor = when (parsedRole) {
        UserRole.SUPER_ADMIN, UserRole.ADMIN -> GoldAccent
        UserRole.TEACHER -> WelcomeElectricViolet
        UserRole.STUDENT -> WelcomeElectricBlue
        UserRole.PARENT -> com.example.ui.theme.WelcomeElectricCyan
        UserRole.GUEST -> NavyDeep
    }
    val fgColor = if (parsedRole.isAdminAccess) NavyDeep else Color.White
    val initials = remember(displayName, email) { initialsForName(displayName, email) }
    var loadFailed by remember(photoUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = fgColor
        )
        if (isValidHttpsPhotoUrl(photoUrl) && !loadFailed) {
            AsyncImage(
                model = photoUrl,
                contentDescription = "Avatar de ${displayName.ifBlank { maskEmail(email) }}",
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun ProfileAccountsSection(
    activeUser: UserAccount,
    savedAccounts: List<SavedAccountRecord>,
    onAddAccount: () -> Unit,
    onSwitchAccount: (SavedAccountRecord) -> Unit,
    onRemoveAccount: (SavedAccountRecord) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    onClearAllAccounts: (() -> Unit)? = null,
    onUseOtherAccount: (() -> Unit)? = null,
    emailVerified: Boolean = false
) {
    val activeEmailLower = activeUser.email.trim().lowercase()
    val isSuper = remember(activeUser, emailVerified) {
        isAuthorizedSuperAdminSession(
            isSignedIn = true,
            email = activeUser.email,
            emailVerified = emailVerified,
            status = activeUser.parsedStatus,
            role = activeUser.parsedRole
        )
    }
    val effectiveAccounts = remember(savedAccounts, isSuper) {
        if (isSuper) savedAccounts else savedAccounts.take(MAX_SAVED_ACCOUNTS)
    }
    val canAddMore = isSuper || effectiveAccounts.size < MAX_SAVED_ACCOUNTS
    var showClearAllDialog by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("profile_accounts_manager_card"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Icon(Icons.Default.AccountCircle, contentDescription = null, tint = NavyPrimary)
                    Column {
                        Text(
                            text = "Cuentas · Administrar cuentas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isSuper) "${effectiveAccounts.size} cuentas guardadas (sin contraseñas en dispositivo)" else "${effectiveAccounts.size} de $MAX_SAVED_ACCOUNTS cuentas guardadas (sin contraseñas en dispositivo)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusBadge(
                    label = if (isSuper) "${effectiveAccounts.size}" else "${effectiveAccounts.size}/$MAX_SAVED_ACCOUNTS",
                    bg = if (canAddMore) StatusInProgressBg else StatusModifiedBg,
                    fg = if (canAddMore) StatusInProgressFg else StatusModifiedFg
                )
            }

            // Active Account Highlight
            Surface(
                color = NavyPrimary,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("active_account_card")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AccountAvatar(
                        displayName = activeUser.fullName,
                        email = activeUser.email,
                        role = activeUser.role,
                        sizeDp = 42
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SESIÓN ACTIVA",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                            StatusBadge(
                                label = activeUser.parsedRole.spanishLabel,
                                bg = GoldAccent,
                                fg = NavyDeep
                            )
                        }
                        Text(
                            text = activeUser.fullName.ifBlank { activeUser.email.trim().lowercase() },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeUser.email.trim().lowercase(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider()

            Text(
                text = "Cuentas guardadas en este dispositivo",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )

            effectiveAccounts.forEach { acc ->
                val isCurrent = acc.uid == activeUser.userId || acc.normalizedEmail == activeEmailLower
                val roleLabel = UserRole.fromRaw(acc.role).spanishLabel
                Surface(
                    color = if (isCurrent) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isCurrent) NavyPrimary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saved_account_row_${acc.normalizedEmail}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AccountAvatar(
                            displayName = acc.displayName,
                            email = acc.email,
                            role = acc.role,
                            photoUrl = acc.photoUrl,
                            sizeDp = 38
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = acc.effectiveTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isCurrent) {
                                    StatusBadge("Activa", StatusInProgressBg, StatusInProgressFg)
                                } else {
                                    StatusBadge("Recordada", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                            }
                            Text(
                                text = "${acc.normalizedEmail} · $roleLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!isCurrent) {
                                OutlinedButton(
                                    onClick = { onSwitchAccount(acc) },
                                    modifier = Modifier.testTag("switch_account_${acc.uid}")
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cambiar", maxLines = 1)
                                }
                            }
                            IconButton(
                                onClick = { onRemoveAccount(acc) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("remove_account_${acc.uid}")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Quitar cuenta guardada ${acc.maskedEmail}",
                                    tint = SportRed
                                )
                            }
                        }
                    }
                }
            }

            if (!canAddMore && !isSuper) {
                Surface(
                    color = StatusModifiedBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("max_accounts_limit_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = StatusModifiedFg, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Límite máximo de $MAX_SAVED_ACCOUNTS cuentas alcanzado. Quita una cuenta guardada para agregar otra.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusModifiedFg
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAddAccount,
                    enabled = canAddMore,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_account_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Agregar cuenta", maxLines = 1)
                }

                OutlinedButton(
                    onClick = onSignOut,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SportRed),
                    border = BorderStroke(1.dp, SportRed.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("account_manager_signout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cerrar sesión", maxLines = 1)
                }
            }

            if (onUseOtherAccount != null) {
                OutlinedButton(
                    onClick = onUseOtherAccount,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("profile_use_other_account_button")
                ) {
                    Icon(Icons.Default.SwitchAccount, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.account_selector_use_other_button), maxLines = 1)
                }
            }

            if (onClearAllAccounts != null && effectiveAccounts.isNotEmpty()) {
                TextButton(
                    onClick = { showClearAllDialog = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = SportRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("profile_clear_all_accounts_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.account_selector_clear_all_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showClearAllDialog && onClearAllAccounts != null) {
        ClearAllRememberedAccountsDialog(
            onConfirm = {
                showClearAllDialog = false
                onClearAllAccounts()
            },
            onDismiss = { showClearAllDialog = false }
        )
    }
}

@Composable
fun ClearAllRememberedAccountsDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = SportRed) },
        title = {
            Text(
                text = stringResource(R.string.account_clear_all_title),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(text = stringResource(R.string.account_clear_all_body))
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_clear_all_accounts_button")
            ) {
                Text(stringResource(R.string.account_clear_all_confirm), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("cancel_clear_all_accounts_button")
            ) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun SwitchAccountReauthDialog(
    targetAccount: SavedAccountRecord,
    busy: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onConfirmPasswordSwitch: (password: String, accessCode: String) -> Unit,
    isSignedIn: Boolean = true,
    infoText: String? = null,
    suggestRemoveFromDevice: Boolean = false,
    onForgotPassword: (() -> Unit)? = null,
    onUseOtherAccount: (() -> Unit)? = null,
    onRemoveFromDevice: (() -> Unit)? = null
) {
    var password by remember(targetAccount.uid) { mutableStateOf("") }
    var accessCode by remember(targetAccount.uid) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    val parsedRole = UserRole.fromRaw(targetAccount.role)
    val roleLabel = parsedRole.spanishLabel
    val isAdminRole = parsedRole.isAdminAccess
    val canSubmit = !busy && password.trim().length >= 6

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !busy,
            dismissOnClickOutside = !busy,
            usePlatformDefaultWidth = false
        ),
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .widthIn(max = 440.dp)
            .fillMaxWidth(),
        icon = {
            Icon(
                imageVector = if (isSignedIn) Icons.Default.Security else Icons.AutoMirrored.Filled.Login,
                contentDescription = null,
                tint = NavyPrimary
            )
        },
        title = {
            Text(
                text = if (isSignedIn) {
                    stringResource(R.string.account_reauth_title_switch)
                } else {
                    stringResource(R.string.account_reauth_title_signin)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AccountAvatar(
                            displayName = targetAccount.displayName,
                            email = targetAccount.email,
                            role = targetAccount.role,
                            photoUrl = targetAccount.photoUrl,
                            sizeDp = 42
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = targetAccount.effectiveTitle,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = targetAccount.normalizedEmail,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$roleLabel · ${stringResource(R.string.account_reauth_role_note)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    text = if (isSignedIn) {
                        stringResource(R.string.account_reauth_body_switch)
                    } else {
                        stringResource(R.string.account_reauth_body_signin)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña") },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "Ocultar" else "Mostrar"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (isAdminRole) ImeAction.Next else ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (canSubmit && !isAdminRole) {
                                onConfirmPasswordSwitch(password.trim(), accessCode.trim())
                            }
                        }
                    ),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("switch_account_password_input")
                )
                if (isAdminRole) {
                    OutlinedTextField(
                        value = accessCode,
                        onValueChange = { accessCode = it },
                        label = { Text("Código de acceso admin (si aplica)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (canSubmit) {
                                    onConfirmPasswordSwitch(password.trim(), accessCode.trim())
                                }
                            }
                        ),
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().testTag("switch_account_code_input")
                    )
                }
                if (!infoText.isNullOrBlank()) {
                    Surface(
                        color = StatusInProgressBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("switch_account_info_banner")
                    ) {
                        Text(
                            text = infoText,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusInProgressFg,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                if (!errorText.isNullOrBlank()) {
                    Surface(
                        color = StatusCancelledBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("switch_account_error_banner")
                    ) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusCancelledFg,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                if (suggestRemoveFromDevice && onRemoveFromDevice != null) {
                    OutlinedButton(
                        onClick = onRemoveFromDevice,
                        enabled = !busy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SportRed),
                        border = BorderStroke(1.dp, SportRed.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("switch_account_remove_device_button")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.account_selector_action_remove))
                    }
                }
                if (onForgotPassword != null || onUseOtherAccount != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onForgotPassword != null) {
                            TextButton(
                                onClick = onForgotPassword,
                                enabled = !busy,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("switch_account_forgot_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.account_reauth_forgot_password),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        if (onUseOtherAccount != null) {
                            TextButton(
                                onClick = onUseOtherAccount,
                                enabled = !busy,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("switch_account_use_other_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.account_selector_use_other_button),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmPasswordSwitch(password.trim(), accessCode.trim()) },
                enabled = canSubmit,
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                modifier = Modifier.height(48.dp).testTag("confirm_switch_account_button")
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text(
                        text = if (isSignedIn) {
                            stringResource(R.string.account_reauth_confirm_switch)
                        } else {
                            stringResource(R.string.account_reauth_confirm_signin)
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun UnsavedDraftsConfirmDialog(
    onConfirmDiscard: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = SportRed) },
        title = { Text("Cambios sin guardar", fontWeight = FontWeight.Bold) },
        text = {
            Text("Tienes cambios pendientes sin guardar en esta sesión. Si cambias de cuenta o cierras sesión, esos borradores se descartarán.")
        },
        confirmButton = {
            Button(
                onClick = onConfirmDiscard,
                colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White),
                modifier = Modifier.height(48.dp).testTag("discard_drafts_confirm_button")
            ) {
                Text("Descartar y continuar")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Seguir editando")
            }
        }
    )
}
