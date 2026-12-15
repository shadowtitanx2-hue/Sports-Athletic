package com.example.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.AdminAccessCode
import com.example.security.AuthSecurityHelpers
import com.example.security.CryptoAccessGenerator
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.StatusCancelledFg

@Composable
fun ConfigureAdminAccessCodeDialog(
    initialEmail: String,
    allowEmailEdit: Boolean,
    existingCode: AdminAccessCode?,
    onDismiss: () -> Unit,
    onConfirm: (email: String, rawCode: String, requireOnLogin: Boolean) -> Unit
) {
    var email by remember(initialEmail) { mutableStateOf(initialEmail) }
    var rawCode by remember { mutableStateOf("") }
    var confirmCode by remember { mutableStateOf("") }
    var codeVisible by remember { mutableStateOf(false) }
    var requireOnLogin by remember(existingCode) { mutableStateOf(existingCode?.requireOnLogin ?: true) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Security, contentDescription = null, tint = NavyPrimary) },
        title = {
            Text(
                text = if (existingCode != null) "Actualizar Código de Acceso" else "Agregar Código de Acceso Admin",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = NavyDeep.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Solo se guarda el hash criptográfico SHA-256 en Firestore. Al iniciar sesión con Google, este código valida el acceso administrativo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        errorText = null
                    },
                    enabled = allowEmailEdit,
                    readOnly = !allowEmailEdit,
                    label = { Text("Correo del administrador") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("admin_code_email_input")
                )

                OutlinedTextField(
                    value = rawCode,
                    onValueChange = {
                        rawCode = it
                        errorText = null
                    },
                    label = { Text("Código de acceso (mín. 8 caracteres)") },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { codeVisible = !codeVisible },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_code_visibility_toggle")
                        ) {
                            Icon(
                                imageVector = if (codeVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (codeVisible) "Ocultar código" else "Mostrar código"
                            )
                        }
                    },
                    visualTransformation = if (codeVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("admin_access_code_input")
                )

                OutlinedTextField(
                    value = confirmCode,
                    onValueChange = {
                        confirmCode = it
                        errorText = null
                    },
                    label = { Text("Confirmar código de acceso") },
                    visualTransformation = if (codeVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().testTag("admin_access_code_confirm_input")
                )

                OutlinedButton(
                    onClick = {
                        val generated = CryptoAccessGenerator.generateSecureCode(22)
                        rawCode = generated
                        confirmCode = generated
                        codeVisible = true
                        errorText = null
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_admin_code_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Generar código automático seguro")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Exigir código al iniciar sesión",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = requireOnLogin,
                        onCheckedChange = { requireOnLogin = it },
                        modifier = Modifier.testTag("admin_require_code_switch")
                    )
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText.orEmpty(),
                        color = StatusCancelledFg,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val emailErr = AuthSecurityHelpers.validateRequiredEmail(email)
                    if (emailErr != null) {
                        errorText = emailErr
                        return@Button
                    }
                    val codeErr = AuthSecurityHelpers.validateNewAccessCode(rawCode, confirmCode)
                    if (codeErr != null) {
                        errorText = codeErr
                        return@Button
                    }
                    onConfirm(email.trim().lowercase(), rawCode.trim(), requireOnLogin)
                },
                colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = GoldAccent),
                modifier = Modifier.testTag("confirm_save_admin_code_button")
            ) {
                Text("Guardar código", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = Color.Unspecified) }
        }
    )
}
