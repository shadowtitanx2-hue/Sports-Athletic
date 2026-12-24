package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.viewmodel.AdminCodeChallenge

@Composable
fun AdminAccessCodeVerificationModal(
    challenge: AdminCodeChallenge,
    onSubmitCode: (String) -> Unit,
    onSignOut: () -> Unit,
    onToggleRecoveryMode: ((Boolean) -> Unit)? = null
) {
    com.example.security.SecureWindowEffect(enabled = true)
    var code by remember(challenge.codeId, challenge.isSuperAdminRecovery) { mutableStateOf("") }
    var codeVisible by remember(challenge.codeId, challenge.isSuperAdminRecovery) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OfficialCrestBadge(sizeDp = 42)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = SportRed, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (challenge.isSuperAdminRecovery) {
                                    "Recuperación de SUPER_ADMIN"
                                } else {
                                    "Código de Acceso Administrativo"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("admin_challenge_title")
                            )
                        }
                        Text(
                            text = challenge.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = if (challenge.isSuperAdminRecovery) {
                        "Ingresa el código de recuperación de un solo uso generado localmente para la cuenta SUPER_ADMIN original. Se conservarán tu UID y rol SUPER_ADMIN."
                    } else {
                        "Esta cuenta administrativa requiere validar su código de acceso configurado antes de ingresar al panel."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )

                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = {
                        Text(
                            if (challenge.isSuperAdminRecovery) {
                                "Código único de recuperación SUPER_ADMIN"
                            } else {
                                "Código de acceso"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { codeVisible = !codeVisible },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("admin_challenge_code_toggle")
                        ) {
                            Icon(
                                imageVector = if (codeVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (codeVisible) "Ocultar código" else "Mostrar código"
                            )
                        }
                    },
                    visualTransformation = if (codeVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    enabled = !challenge.isVerifying,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (!challenge.isVerifying) onSubmitCode(code) }),
                    modifier = Modifier.fillMaxWidth().testTag("admin_challenge_code_input")
                )

                if (!challenge.errorMessage.isNullOrBlank()) {
                    Surface(
                        color = StatusCancelledBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().testTag("admin_challenge_error_banner")
                    ) {
                        Text(
                            text = challenge.errorMessage,
                            color = StatusCancelledFg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Button(
                    onClick = { onSubmitCode(code) },
                    enabled = !challenge.isVerifying,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_challenge_submit_button")
                ) {
                    if (challenge.isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = when {
                            challenge.isVerifying -> "Verificando..."
                            challenge.isSuperAdminRecovery -> "Recuperar Acceso SUPER_ADMIN"
                            else -> "Verificar y Entrar"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                if (challenge.isSuperAdminAccount && onToggleRecoveryMode != null) {
                    if (!challenge.isSuperAdminRecovery) {
                        TextButton(
                            onClick = { onToggleRecoveryMode(true) },
                            enabled = !challenge.isVerifying,
                            modifier = Modifier.fillMaxWidth().testTag("toggle_super_admin_recovery_button")
                        ) {
                            Text("¿Perdiste tu código? Usar código de recuperación SUPER_ADMIN")
                        }
                    } else if (challenge.codeId != "super_admin_recovery") {
                        TextButton(
                            onClick = { onToggleRecoveryMode(false) },
                            enabled = !challenge.isVerifying,
                            modifier = Modifier.fillMaxWidth().testTag("toggle_super_admin_normal_button")
                        ) {
                            Text("Volver a verificación administrativa habitual")
                        }
                    }
                }

                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_challenge_signout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp), tint = NavyDeep)
                    Spacer(Modifier.width(6.dp))
                    Text("Cerrar Sesión")
                }
            }
        }
    }
}
