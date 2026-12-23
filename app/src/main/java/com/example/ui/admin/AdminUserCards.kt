package com.example.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AuthProfileRepository
import com.example.model.AccountStatus
import com.example.model.AdminAccessCode
import com.example.model.MemberInvite
import com.example.model.TrainingGroup
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime

@Composable
fun PrincipalAdminStatusBanner(
    principal: UserAccount?,
    principalAccessCode: AdminAccessCode?,
    canManagePrincipalCode: Boolean,
    onConfigureAccessCode: () -> Unit,
    onCopyCommand: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NavyPrimary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldAccent)
                    Column {
                        Text(
                            "${AuthProfileRepository.SUPER_ADMIN_NOMBRES} ${AuthProfileRepository.SUPER_ADMIN_APELLIDOS}",
                            style = MaterialTheme.typography.titleMedium,
                            color = GoldAccent
                        )
                        Text(AuthProfileRepository.SUPER_ADMIN_EMAIL, style = MaterialTheme.typography.bodySmall, color = Color.White)
                    }
                }
                StatusBadge("SUPER_ADMIN", GoldAccent, NavyDeep)
            }
            if (principal != null) {
                Text(
                    "Cuenta principal activa y protegida. Último acceso: ${LimaTime.formatTimestampPe(principal.lastLoginAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.88f)
                )
            } else {
                Text(
                    "Pendiente de activación inicial: el titular debe iniciar sesión con Google (${AuthProfileRepository.SUPER_ADMIN_EMAIL}) y ejecutar la asignación de custom claim en Firebase Admin SDK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }

            val codeStatusText = when {
                principalAccessCode == null -> "Código de acceso de ingreso: No configurado aún."
                principalAccessCode.lockedBySuperAdmin -> "Código de acceso configurado y bloqueado por SUPER_ADMIN."
                principalAccessCode.requireOnLogin -> "Código de acceso configurado · Exigido al iniciar sesión."
                else -> "Código de acceso configurado (verificación opcional al ingresar)."
            }
            Text(
                text = codeStatusText,
                style = MaterialTheme.typography.labelMedium,
                color = GoldAccent.copy(alpha = 0.95f)
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canManagePrincipalCode) {
                    Button(
                        onClick = onConfigureAccessCode,
                        colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep),
                        modifier = Modifier.testTag("configure_super_admin_code_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (principalAccessCode == null) "Agregar código de acceso" else "Actualizar código de acceso"
                        )
                    }
                }
                if (principal == null) {
                    OutlinedButton(onClick = onCopyCommand) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copiar comando Admin SDK", color = GoldAccent)
                    }
                }
            }
        }
    }
}

@Composable
fun OneTimeSecurityCodeCard(
    title: String,
    subtitle: String,
    code: String,
    onCopy: () -> Unit,
    onSendEmail: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = GoldAccent.copy(alpha = 0.2f))) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Key, contentDescription = null, tint = NavyPrimary)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
            Surface(color = NavyPrimary, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = code,
                    color = GoldAccent,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(10.dp).testTag("generated_invite_code_text")
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onCopy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copiar")
                }
                Button(
                    onClick = onSendEmail,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Enviar correo")
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Cerrar aviso") }
        }
    }
}

@Composable
fun PendingInviteCard(
    invite: MemberInvite,
    callerIsSuperAdmin: Boolean,
    onSendReminder: () -> Unit,
    onRegenerate: () -> Unit,
    onRevoke: () -> Unit
) {
    val isProtectedAdminInvite = invite.role == UserRole.ADMIN.name && !callerIsSuperAdmin
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${invite.nombres} ${invite.apellidos}".trim(), style = MaterialTheme.typography.titleMedium)
                    Text("${invite.email} · Rol: ${invite.role}", style = MaterialTheme.typography.bodySmall)
                    Text("Creada: ${LimaTime.formatTimestampPe(invite.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusBadge(
                    label = if (invite.status == "PENDING") "Pend. Activación" else invite.status,
                    bg = if (invite.status == "PENDING") StatusModifiedBg else StatusCancelledBg,
                    fg = if (invite.status == "PENDING") StatusModifiedFg else StatusCancelledFg
                )
            }
            if (invite.status == "PENDING" && !isProtectedAdminInvite) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onSendReminder) {
                        Icon(Icons.Default.MailOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Invitar")
                    }
                    TextButton(onClick = onRegenerate) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nuevo código")
                    }
                    TextButton(onClick = onRevoke) {
                        Text("Revocar", color = StatusCancelledFg)
                    }
                }
            } else if (isProtectedAdminInvite) {
                Text("Solo el SUPER_ADMIN gestiona invitaciones ADMIN.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun UserAccountManagementCard(
    user: UserAccount,
    callerUid: String,
    callerIsSuperAdmin: Boolean,
    groups: List<TrainingGroup>,
    onEdit: () -> Unit,
    onSuspend: () -> Unit,
    onDeactivate: () -> Unit,
    onActivate: () -> Unit,
    onResetAccess: () -> Unit,
    onConfigureAdminCode: (() -> Unit)? = null
) {
    val isSelf = user.userId == callerUid
    val isTargetSuper = user.isSuperAdminAccount
    val isTargetAdminProtected = user.parsedRole == UserRole.ADMIN && !callerIsSuperAdmin
    val groupName = groups.firstOrNull { it.id == user.groupId }?.name

    val (statusBg, statusFg) = when (user.parsedStatus) {
        AccountStatus.ACTIVE -> StatusInProgressBg to StatusInProgressFg
        AccountStatus.SUSPENDED -> StatusModifiedBg to StatusModifiedFg
        AccountStatus.INACTIVE -> StatusCancelledBg to StatusCancelledFg
    }

    Card(modifier = Modifier.fillMaxWidth().testTag("user_card_${user.userId}")) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(user.fullName, style = MaterialTheme.typography.titleMedium)
                    Text(user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusBadge(
                        label = user.parsedRole.spanishLabel,
                        bg = if (isTargetSuper) GoldAccent else StatusScheduledBg,
                        fg = if (isTargetSuper) NavyDeep else StatusScheduledFg
                    )
                    StatusBadge(user.parsedStatus.spanishLabel, statusBg, statusFg)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(
                    label = if (user.isPendingActivation) "Pendiente de activación" else "Activada",
                    bg = if (user.isPendingActivation) StatusModifiedBg else StatusInProgressBg,
                    fg = if (user.isPendingActivation) StatusModifiedFg else StatusInProgressFg
                )
                Text(
                    "Último acceso: ${LimaTime.formatTimestampPe(user.lastLoginAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!groupName.isNullOrBlank()) {
                Text("Grupo: $groupName", style = MaterialTheme.typography.bodySmall)
            }
            if (user.specialty.isNotBlank()) {
                Text("Especialidad: ${user.specialty}", style = MaterialTheme.typography.bodySmall)
            }
            if (user.suspendedReason.isNotBlank() && user.parsedStatus != AccountStatus.ACTIVE) {
                Text("Motivo: ${user.suspendedReason}", style = MaterialTheme.typography.bodySmall, color = StatusCancelledFg)
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            when {
                isTargetSuper -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(16.dp))
                            Text(
                                "Cuenta protegida (SUPER_ADMIN)",
                                style = MaterialTheme.typography.labelMedium,
                                color = NavyPrimary
                            )
                        }
                        if (onConfigureAdminCode != null) {
                            TextButton(onClick = onConfigureAdminCode) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Código de acceso")
                            }
                        }
                        if (callerIsSuperAdmin && isSelf) {
                            TextButton(onClick = onEdit) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Editar")
                            }
                        }
                        if (callerIsSuperAdmin && user.parsedRole != UserRole.GUEST) {
                            TextButton(
                                onClick = onResetAccess,
                                modifier = Modifier.testTag("reset_access_button_${user.userId}")
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restablecer acceso y generar nuevo código")
                            }
                        }
                    }
                }
                isTargetAdminProtected -> {
                    Text(
                        "Protegido: solo el SUPER_ADMIN puede editar, suspender o restablecer otros ADMIN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TextButton(onClick = onEdit) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Editar")
                        }
                        if (onConfigureAdminCode != null && user.parsedRole.isAdminAccess) {
                            TextButton(onClick = onConfigureAdminCode) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Código de acceso")
                            }
                        }
                        if (!isSelf) {
                            if (user.parsedStatus == AccountStatus.ACTIVE) {
                                TextButton(onClick = onSuspend) {
                                    Icon(Icons.Default.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusModifiedFg)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Suspender", color = StatusModifiedFg)
                                }
                                TextButton(onClick = onDeactivate) {
                                    Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusCancelledFg)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Desactivar", color = StatusCancelledFg)
                                }
                            } else {
                                TextButton(onClick = onActivate) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusInProgressFg)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Activar", color = StatusInProgressFg)
                                }
                            }
                        }
                        if (callerIsSuperAdmin && user.parsedRole != UserRole.GUEST) {
                            TextButton(
                                onClick = onResetAccess,
                                modifier = Modifier.testTag("reset_access_button_${user.userId}")
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restablecer acceso y generar nuevo código")
                            }
                        }
                    }
                }
            }
        }
    }
}

fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun launchInviteEmail(
    context: Context,
    recipientEmail: String,
    recipientName: String,
    roleLabel: String,
    code: String,
    onError: ((String) -> Unit)? = null
): com.example.util.ExternalIntentResult {
    val subject = "Invitación Institucional - Sports Athletic Lambayeque ($roleLabel)"
    val body = buildString {
        appendLine("Hola $recipientName,")
        appendLine()
        appendLine("La administración de Sports Athletic Lambayeque te ha asignado una cuenta con rol $roleLabel.")
        appendLine("Correo habilitado: $recipientEmail")
        appendLine("Código de activación temporal: $code")
        appendLine()
        appendLine("Pasos:")
        appendLine("1. Abre la app Sports Athletic Lambayeque e inicia sesión con tu correo $recipientEmail.")
        appendLine("2. En tu primer acceso ingresa el código si se solicita y define tu clave personal de confirmación.")
    }
    return com.example.util.ExternalIntentHelper.sendEmail(
        context = context,
        recipientEmail = recipientEmail,
        subject = subject,
        body = body,
        chooserTitle = "Enviar invitación por correo",
        onError = onError
    )
}

fun launchResetEmail(
    context: Context,
    recipientEmail: String,
    recipientName: String,
    code: String,
    onError: ((String) -> Unit)? = null
): com.example.util.ExternalIntentResult {
    val subject = "Restablecimiento de Acceso - Sports Athletic Lambayeque"
    val body = buildString {
        appendLine("Hola $recipientName,")
        appendLine()
        appendLine("La administración ha restablecido tu acceso en Sports Athletic Lambayeque.")
        appendLine("Código temporal seguro: $code")
        appendLine("Inicia sesión con tu cuenta ($recipientEmail) y completa la activación de primer acceso en la app.")
    }
    return com.example.util.ExternalIntentHelper.sendEmail(
        context = context,
        recipientEmail = recipientEmail,
        subject = subject,
        body = body,
        chooserTitle = "Enviar código de restablecimiento",
        onError = onError
    )
}
