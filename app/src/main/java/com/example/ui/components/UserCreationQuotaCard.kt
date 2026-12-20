package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CreatedInviteResult
import com.example.model.MemberInvite
import com.example.model.UiState
import com.example.model.UserRole
import com.example.model.safeEnum
import com.example.security.UserCreationQuotaSummary
import com.example.ui.admin.copyToClipboard
import com.example.ui.admin.launchInviteEmail
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportOutline
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusActiveBg
import com.example.ui.theme.StatusActiveFg
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.StatusPendingFg
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.ExternalIntentResult
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun UserCreationQuotaBanner(
    summary: UserCreationQuotaSummary,
    modifier: Modifier = Modifier
) {
    val accent = when {
        summary.isUnlimited -> GoldAccent
        summary.canCreateMore -> WelcomeElectricCyan
        else -> SportRed
    }
    SalDarkCard(
        modifier = modifier.testTag("user_quota_card"),
        accentColor = accent.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (summary.isUnlimited) "Capacidad de creación de usuarios" else "Cuota global de creación",
                    style = MaterialTheme.typography.titleSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (summary.isUnlimited) {
                        "Rol ${summary.creatorRole.spanishLabel}: creación ilimitada"
                    } else {
                        "Usuarios creados: ${summary.ratioLabel}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = WelcomeTextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("user_quota_count")
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.16f)
            ) {
                Text(
                    text = if (summary.isUnlimited) "Ilimitado" else "${summary.remainingLabel} disp.",
                    color = accent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("user_quota_remaining")
                )
            }
        }
        if (!summary.isUnlimited && summary.maximumUsers > 0) {
            val progress = (summary.currentUsers.toFloat() / summary.maximumUsers.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (summary.canCreateMore) GoldAccent else SportRed,
                trackColor = SportOutline.copy(alpha = 0.4f)
            )
            Text(
                text = "Plazas disponibles: ${summary.remainingLabel} · Contador compartido en todos los paneles y dispositivos. Las invitaciones pendientes reservan 1 plaza; al activarse no descuentan una segunda plaza.",
                style = MaterialTheme.typography.bodySmall,
                color = WelcomeTextSecondary
            )
        }
        summary.limitReason?.let { reason ->
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = StatusErrorFg,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.testTag("user_quota_limit_reason")
            )
        }
    }
}

@Composable
fun LimitedCreatorQuotaSection(
    vm: AcademySessionViewModel,
    title: String = "Crear e Invitar Usuarios",
    modifier: Modifier = Modifier
) {
    val summary by vm.userCreationQuotaSummary.collectAsStateWithLifecycle()
    val invitesState by vm.myCreatedInvitesState.collectAsStateWithLifecycle()
    val lastCreatedInvite by vm.lastCreatedInvite.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showCreateDialog by remember { mutableStateOf(false) }

    val myInvites = (invitesState as? UiState.Success)?.data.orEmpty()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = GoldAccent,
            fontWeight = FontWeight.Bold
        )
        UserCreationQuotaBanner(summary = summary)

        Button(
            onClick = { showCreateDialog = true },
            enabled = summary.canCreateMore,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("user_quota_create_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = BasketballOrange,
                contentColor = Color.White,
                disabledContainerColor = SportOutline.copy(alpha = 0.35f),
                disabledContentColor = WelcomeTextSecondary
            )
        ) {
            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (summary.canCreateMore) "Crear usuario" else "Límite alcanzado (${summary.ratioLabel})",
                fontWeight = FontWeight.Bold
            )
        }

        lastCreatedInvite?.let { created ->
            CreatedCodeMiniCard(
                created = created,
                onCopy = {
                    copyToClipboard(context, "Código Sports Athletic", created.oneTimeAccessCode)
                    vm.reportActionMessage("Código copiado al portapapeles.")
                },
                onSendEmail = {
                    val res = launchInviteEmail(
                        context = context,
                        recipientEmail = created.email,
                        recipientName = "${created.nombres} ${created.apellidos}",
                        roleLabel = created.role.spanishLabel,
                        code = created.oneTimeAccessCode,
                        onError = { err -> vm.reportActionMessage(err) }
                    )
                    if (res is ExternalIntentResult.Launched) {
                        vm.logSecurityAudit(
                            action = "CREATE_INVITE",
                            entityType = "invites",
                            entityId = created.inviteId,
                            summary = "Correo de invitación abierto para ${created.email}"
                        )
                    }
                },
                onDismiss = { vm.dismissCreatedInvite() }
            )
        }

        if (myInvites.isNotEmpty()) {
            SalDarkCard(accentColor = SportOutline.copy(alpha = 0.6f)) {
                Text(
                    text = "Mis invitaciones (${myInvites.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = WelcomeTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                myInvites.forEach { invite ->
                    CreatorInviteRow(
                        invite = invite,
                        onRegenerate = { vm.regenerateInviteCode(invite.id) },
                        onRevoke = { vm.revokeInvite(invite.id) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AuthorizedCreateInviteDialog(
            allowedRoles = summary.allowedTargetRoles,
            remainingLabel = summary.remainingLabel,
            onDismiss = { showCreateDialog = false },
            onConfirm = { email, nombres, apellidos, role ->
                showCreateDialog = false
                vm.createInvite(
                    email = email,
                    nombres = nombres,
                    apellidos = apellidos,
                    roleToAssign = role
                )
            }
        )
    }
}

@Composable
private fun CreatedCodeMiniCard(
    created: CreatedInviteResult,
    onCopy: () -> Unit,
    onSendEmail: () -> Unit,
    onDismiss: () -> Unit
) {
    SalDarkCard(accentColor = GoldAccent.copy(alpha = 0.7f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Key, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp))
                Text(
                    text = "Código de un solo uso listo",
                    color = GoldAccent,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(onClick = onDismiss) {
                Text("Ocultar", color = WelcomeTextSecondary)
            }
        }
        Text(
            text = "${created.email} · ${created.role.spanishLabel}",
            color = WelcomeTextPrimary,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
        Surface(
            color = SportBlack,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = created.oneTimeAccessCode,
                color = GoldAccent,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(12.dp)
            )
        }
        Text(
            text = "Comparte este código con el usuario invitado para que active su cuenta sin cerrar tu sesión actual.",
            style = MaterialTheme.typography.labelSmall,
            color = WelcomeTextSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onCopy,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copiar")
            }
            Button(
                onClick = onSendEmail,
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Text("Enviar correo", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CreatorInviteRow(
    invite: MemberInvite,
    onRegenerate: () -> Unit,
    onRevoke: () -> Unit
) {
    val roleLabel = safeEnum(invite.role, UserRole.STUDENT).spanishLabel
    val (statusLabel, bg, fg) = when (invite.status.uppercase()) {
        "PENDING" -> Triple("Pendiente", StatusPendingBg, StatusPendingFg)
        "CLAIMED" -> Triple("Activada", StatusActiveBg, StatusActiveFg)
        "REVOKED" -> Triple("Revocada", StatusErrorBg, StatusErrorFg)
        else -> Triple(invite.status, SportOutline.copy(alpha = 0.2f), WelcomeTextSecondary)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SportBlack.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${invite.nombres} ${invite.apellidos}".trim().ifBlank { invite.email },
                        style = MaterialTheme.typography.bodyMedium,
                        color = WelcomeTextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${invite.email} · $roleLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeTextSecondary
                    )
                }
                Surface(shape = RoundedCornerShape(8.dp), color = bg) {
                    Text(
                        text = statusLabel,
                        color = fg,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            if (invite.status == "PENDING") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRegenerate,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nuevo código")
                    }
                    OutlinedButton(
                        onClick = onRevoke,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Block, contentDescription = null, tint = StatusErrorFg, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Revocar", color = StatusErrorFg)
                    }
                }
            } else if (invite.status == "CLAIMED") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StatusActiveFg, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Cuenta activada (ocupa su plaza original, sin doble descuento).",
                        style = MaterialTheme.typography.labelSmall,
                        color = WelcomeTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun AuthorizedCreateInviteDialog(
    allowedRoles: List<UserRole>,
    remainingLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (email: String, nombres: String, apellidos: String, role: UserRole) -> Unit
) {
    val defaultRole = allowedRoles.firstOrNull() ?: UserRole.STUDENT
    var email by remember { mutableStateOf("") }
    var nombres by remember { mutableStateOf("") }
    var apellidos by remember { mutableStateOf("") }
    var selectedRole by remember(allowedRoles) { mutableStateOf(defaultRole) }

    val canSubmit = email.trim().contains("@") &&
        nombres.trim().isNotBlank() &&
        apellidos.trim().isNotBlank() &&
        selectedRole in allowedRoles

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crear Usuario (Invitación Segura)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Plazas disponibles en tu cuota global: $remainingLabel. Se generará un código criptográfico único sin cerrar tu sesión actual.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Correo electrónico del usuario") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("limited_invite_email_input")
                )
                OutlinedTextField(
                    value = nombres,
                    onValueChange = { nombres = it },
                    label = { Text("Nombres") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("limited_invite_nombres_input")
                )
                OutlinedTextField(
                    value = apellidos,
                    onValueChange = { apellidos = it },
                    label = { Text("Apellidos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("limited_invite_apellidos_input")
                )
                Text("Rol permitido:", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allowedRoles.forEach { role ->
                        FilterChip(
                            selected = selectedRole == role,
                            onClick = { selectedRole = role },
                            label = { Text(role.spanishLabel) },
                            modifier = Modifier.testTag("limited_invite_role_${role.name.lowercase()}")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(email.trim(), nombres.trim(), apellidos.trim(), selectedRole) },
                enabled = canSubmit,
                modifier = Modifier.testTag("limited_invite_confirm_button")
            ) {
                Text("Generar invitación")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
