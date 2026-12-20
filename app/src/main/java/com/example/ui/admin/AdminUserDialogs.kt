package com.example.ui.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.Category
import com.example.model.Discipline
import com.example.model.TrainingGroup
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.ReauthProviderMode
import com.example.ui.theme.BasketballOrange
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusCancelledFg

@Composable
fun CreateUserInviteDialog(
    isSuperAdmin: Boolean,
    groups: List<TrainingGroup>,
    disciplines: List<Discipline>,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onConfirm: (
        email: String,
        nombres: String,
        apellidos: String,
        role: UserRole,
        groupId: String,
        disciplineId: String,
        categoryId: String
    ) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var nombres by remember { mutableStateOf("") }
    var apellidos by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(UserRole.STUDENT) }
    var selectedGroupId by remember { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
    var selectedDisciplineId by remember { mutableStateOf(disciplines.firstOrNull()?.id.orEmpty()) }
    var selectedCategoryId by remember { mutableStateOf(categories.firstOrNull()?.id.orEmpty()) }

    val availableRoles = if (isSuperAdmin) {
        listOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.PARENT, UserRole.ADMIN)
    } else {
        listOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.PARENT)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crear Cuenta / Invitación") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Se generará un código criptográfico único (>=20 caracteres) sin guardar contraseñas en texto plano.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Correo Google del usuario") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("invite_email_input")
                )
                OutlinedTextField(
                    value = nombres,
                    onValueChange = { nombres = it },
                    label = { Text("Nombres") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("invite_nombres_input")
                )
                OutlinedTextField(
                    value = apellidos,
                    onValueChange = { apellidos = it },
                    label = { Text("Apellidos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("invite_apellidos_input")
                )
                Text("Rol a asignar:", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableRoles.forEach { r ->
                        FilterChip(
                            selected = selectedRole == r,
                            onClick = { selectedRole = r },
                            label = { Text(r.spanishLabel) },
                            modifier = Modifier.testTag("create_role_${r.name.lowercase()}")
                        )
                    }
                }
                if (selectedRole == UserRole.ADMIN) {
                    Text(
                        "Crear un administrador adicional requiere reautenticación previa.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BasketballOrange
                    )
                }
                if (selectedRole == UserRole.PARENT) {
                    Text(
                        "El portal de padres permanecerá desactivado hasta que administración verifique el vínculo con el menor, el consentimiento y la bandera de seguridad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (groups.isNotEmpty() && selectedRole == UserRole.STUDENT) {
                    Text("Grupo inicial:", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        groups.forEach { g ->
                            FilterChip(
                                selected = selectedGroupId == g.id,
                                onClick = {
                                    selectedGroupId = g.id
                                    if (g.disciplineId.isNotBlank()) selectedDisciplineId = g.disciplineId
                                    if (g.categoryId.isNotBlank()) selectedCategoryId = g.categoryId
                                },
                                label = { Text(g.name) }
                            )
                        }
                    }
                }
                if (disciplines.isNotEmpty() && selectedRole != UserRole.ADMIN && selectedRole != UserRole.PARENT) {
                    Text("Disciplina:", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        disciplines.forEach { d ->
                            FilterChip(
                                selected = selectedDisciplineId == d.id,
                                onClick = { selectedDisciplineId = d.id },
                                label = { Text(d.name) }
                            )
                        }
                    }
                }
                if (categories.isNotEmpty() && selectedRole == UserRole.STUDENT) {
                    Text("Categoría:", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { c ->
                            FilterChip(
                                selected = selectedCategoryId == c.id,
                                onClick = { selectedCategoryId = c.id },
                                label = { Text(c.name) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val grp = if (selectedRole == UserRole.PARENT) null else groups.firstOrNull { it.id == selectedGroupId }
                    val finalGroup = if (selectedRole == UserRole.PARENT) "" else selectedGroupId
                    val finalDisc = if (selectedRole == UserRole.PARENT) "" else (grp?.disciplineId?.ifBlank { selectedDisciplineId } ?: selectedDisciplineId)
                    val finalCat = if (selectedRole == UserRole.PARENT) "" else (grp?.categoryId?.ifBlank { selectedCategoryId } ?: selectedCategoryId)
                    onConfirm(email, nombres, apellidos, selectedRole, finalGroup, finalDisc, finalCat)
                },
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_create_invite_button")
            ) {
                Text("Generar Invitación")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun EditUserAccountDialog(
    targetUser: UserAccount,
    callerIsSuperAdmin: Boolean,
    groups: List<TrainingGroup>,
    onDismiss: () -> Unit,
    onSave: (
        nombres: String,
        apellidos: String,
        phone: String,
        newRole: UserRole,
        groupId: String,
        disciplineId: String,
        categoryId: String,
        specialty: String
    ) -> Unit
) {
    var nombres by remember(targetUser.userId) { mutableStateOf(targetUser.nombres) }
    var apellidos by remember(targetUser.userId) { mutableStateOf(targetUser.apellidos) }
    var phone by remember(targetUser.userId) { mutableStateOf(targetUser.phone) }
    var selectedRole by remember(targetUser.userId) { mutableStateOf(targetUser.parsedRole) }
    var selectedGroupId by remember(targetUser.userId) { mutableStateOf(targetUser.groupId) }
    var specialty by remember(targetUser.userId) { mutableStateOf(targetUser.specialty) }

    val editableRoles = when {
        targetUser.isSuperAdminAccount -> listOf(UserRole.SUPER_ADMIN)
        callerIsSuperAdmin -> listOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.PARENT, UserRole.ADMIN, UserRole.GUEST)
        else -> listOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.PARENT, UserRole.GUEST)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar Usuario") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(targetUser.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = nombres,
                    onValueChange = { nombres = it },
                    label = { Text("Nombres") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_user_nombres_input")
                )
                OutlinedTextField(
                    value = apellidos,
                    onValueChange = { apellidos = it },
                    label = { Text("Apellidos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_user_apellidos_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Teléfono / WhatsApp") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_user_phone_input")
                )
                if (!targetUser.isSuperAdminAccount) {
                    Text("Rol:", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        editableRoles.forEach { r ->
                            FilterChip(
                                selected = selectedRole == r,
                                onClick = { selectedRole = r },
                                label = { Text(r.spanishLabel) }
                            )
                        }
                    }
                } else {
                    Text(
                        "Rol SUPER_ADMIN bloqueado contra degradación o eliminación.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (selectedRole == UserRole.TEACHER) {
                    OutlinedTextField(
                        value = specialty,
                        onValueChange = { specialty = it },
                        label = { Text("Especialidad deportiva") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (groups.isNotEmpty() && selectedRole == UserRole.STUDENT) {
                    Text("Grupo asignado:", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedGroupId.isBlank(),
                            onClick = { selectedGroupId = "" },
                            label = { Text("Sin grupo") }
                        )
                        groups.forEach { g ->
                            FilterChip(
                                selected = selectedGroupId == g.id,
                                onClick = { selectedGroupId = g.id },
                                label = { Text(g.name) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val grp = groups.firstOrNull { it.id == selectedGroupId }
                    onSave(
                        nombres,
                        apellidos,
                        phone,
                        if (targetUser.isSuperAdminAccount) UserRole.SUPER_ADMIN else selectedRole,
                        selectedGroupId,
                        grp?.disciplineId ?: targetUser.disciplineId,
                        grp?.categoryId ?: targetUser.categoryId,
                        specialty
                    )
                },
                modifier = Modifier.testTag("confirm_edit_user_button")
            ) {
                Text("Guardar cambios")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun SuspendOrDeactivateDialog(
    targetUser: UserAccount,
    targetStatusLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (reason: String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$targetStatusLabel cuenta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Usuario: ${targetUser.fullName} (${targetUser.email})", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Esta operación sensible quedará registrada en auditoría y exigirá reautenticación previa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Motivo administrativo") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("status_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = StatusCancelledFg, contentColor = Color.White),
                modifier = Modifier.testTag("confirm_status_change_button")
            ) {
                Text("Continuar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun ReauthRequiredDialog(
    title: String,
    description: String,
    actorEmail: String,
    providerMode: ReauthProviderMode = ReauthProviderMode.EMAIL_PASSWORD,
    busy: Boolean,
    errorText: String?,
    onConfirmPasswordReauth: (String) -> Unit,
    onConfirmGoogleReauth: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMethod by remember(providerMode) {
        mutableStateOf(
            if (providerMode == ReauthProviderMode.GOOGLE) {
                ReauthProviderMode.GOOGLE
            } else {
                ReauthProviderMode.EMAIL_PASSWORD
            }
        )
    }
    var password by remember(actorEmail) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    val usePassword = when (providerMode) {
        ReauthProviderMode.EMAIL_PASSWORD -> true
        ReauthProviderMode.GOOGLE -> false
        ReauthProviderMode.BOTH -> selectedMethod == ReauthProviderMode.EMAIL_PASSWORD
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Default.Security, contentDescription = null, tint = BasketballOrange) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(description, style = MaterialTheme.typography.bodyMedium)
                if (providerMode == ReauthProviderMode.BOTH) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = usePassword,
                            onClick = { if (!busy) selectedMethod = ReauthProviderMode.EMAIL_PASSWORD },
                            label = { Text("Contraseña") },
                            modifier = Modifier.testTag("reauth_mode_password")
                        )
                        FilterChip(
                            selected = !usePassword,
                            onClick = { if (!busy) selectedMethod = ReauthProviderMode.GOOGLE },
                            label = { Text("Google") },
                            modifier = Modifier.testTag("reauth_mode_google")
                        )
                    }
                }
                Text(
                    if (usePassword) {
                        "Ingresa la contraseña actual de $actorEmail para autorizar este cambio crítico."
                    } else {
                        "Confirma tu identidad con Google ($actorEmail) para autorizar este cambio crítico."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (usePassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        enabled = !busy,
                        label = { Text("Contraseña actual") },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                modifier = Modifier.testTag("reauth_password_visibility_toggle")
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passwordVisible) "Ocultar contraseña" else "Mostrar contraseña"
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (!busy && password.isNotBlank()) {
                                    onConfirmPasswordReauth(password)
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("reauth_password_input")
                    )
                }
                if (!errorText.isNullOrBlank()) {
                    Text(
                        errorText,
                        color = StatusCancelledFg,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("reauth_error_text")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (usePassword) {
                        onConfirmPasswordReauth(password)
                    } else {
                        onConfirmGoogleReauth()
                    }
                },
                enabled = !busy && (!usePassword || password.isNotBlank()),
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                modifier = Modifier.testTag(
                    if (usePassword) "confirm_password_reauth_button" else "confirm_google_reauth_button"
                )
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (usePassword) "Confirmar con contraseña" else "Reautenticar con Google")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") }
        }
    )
}
