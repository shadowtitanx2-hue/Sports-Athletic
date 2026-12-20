package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.GuardianLink
import com.example.model.GuardianLinkStatus
import com.example.model.StudentProfile
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.FeatureFlags
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.components.SalEmptyStateCard
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SalStatusPill
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.components.salDarkChipColors
import com.example.ui.components.salDarkFieldColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary

@Composable
fun AdminGuardianLinksScreen(
    links: List<GuardianLink>,
    users: List<UserAccount>,
    students: List<StudentProfile>,
    remotePortalEnabled: Boolean,
    busy: Boolean,
    onCreateLink: (UserAccount, StudentProfile, String, String, Boolean) -> Unit,
    onSetStatus: (GuardianLink, GuardianLinkStatus, String) -> Unit,
    onToggleRemoteFlag: (Boolean) -> Unit,
    onBack: (() -> Unit)? = null
) {
    if (onBack != null) BackHandler(onBack = onBack)
    var showCreate by remember { mutableStateOf(false) }
    val parentUsers = remember(users) { users.filter { it.parsedRole == UserRole.PARENT } }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            SalDarkTopBar(
                title = "Vínculos de Padres y Tutores",
                subtitle = "Verificación obligatoria y control por bandera",
                onBack = onBack,
                backTag = "admin_guardians_back_btn"
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().background(salDarkBackgroundBrush()).padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SalInfoBanner(
                        icon = Icons.Default.Security,
                        title = "Doble bandera de seguridad activa",
                        body = "Bandera de compilación PARENT_PORTAL_ENABLED=${FeatureFlags.PARENT_PORTAL_ENABLED}. El portal solo se abre si ambas banderas (compilación + appSettings) están en true y el tutor aceptó el consentimiento.",
                        accent = GoldAccent
                    )
                }
                item {
                    SalDarkCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("appSettings.parentPortalEnabled", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                                Text("Habilitación remota en Firestore (solo cuando corresponda).", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = remotePortalEnabled,
                                enabled = !busy,
                                onCheckedChange = onToggleRemoteFlag,
                                modifier = Modifier.testTag("admin_parent_flag_switch")
                            )
                        }
                    }
                }
                item {
                    Button(
                        onClick = { showCreate = true },
                        enabled = !busy && parentUsers.isNotEmpty() && students.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().testTag("admin_create_guardian_link_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("  Crear / verificar vínculo tutor-alumno")
                    }
                }
                if (links.isEmpty()) {
                    item {
                        SalEmptyStateCard(
                            icon = Icons.Default.FamilyRestroom,
                            title = "Sin vínculos registrados",
                            subtitle = if (parentUsers.isEmpty()) "Primero invita o asigna una cuenta con rol APODERADO."
                            else "Crea y verifica vínculos tutor-alumno con auditoría."
                        )
                    }
                } else {
                    items(links, key = { it.id }) { link ->
                        SalDarkCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${link.guardianName} → ${link.studentName}", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                SalStatusPill(
                                    link.parsedStatus.spanishLabel,
                                    when (link.parsedStatus) {
                                        GuardianLinkStatus.ACTIVE -> StatusInProgressFg
                                        GuardianLinkStatus.PENDING_VERIFICATION -> GoldAccent
                                        GuardianLinkStatus.REVOKED -> SportRed
                                    }
                                )
                            }
                            Text("${link.relationship} · ${link.guardianEmail}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                            if (link.verifiedByName.isNotBlank()) {
                                Text("Verificado por: ${link.verifiedByName}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (link.parsedStatus != GuardianLinkStatus.ACTIVE) {
                                    Button(
                                        onClick = { onSetStatus(link, GuardianLinkStatus.ACTIVE, "") },
                                        enabled = !busy,
                                        colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue)
                                    ) {
                                        Icon(Icons.Default.Verified, contentDescription = null)
                                        Text("  Verificar")
                                    }
                                }
                                if (link.parsedStatus != GuardianLinkStatus.REVOKED) {
                                    OutlinedButton(
                                        onClick = { onSetStatus(link, GuardianLinkStatus.REVOKED, "Revocado por administración") },
                                        enabled = !busy
                                    ) {
                                        Icon(Icons.Default.Block, contentDescription = null, tint = SportRed)
                                        Text("  Revocar", color = SportRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateGuardianLinkDialog(
            parents = parentUsers,
            students = students,
            onDismiss = { showCreate = false },
            onConfirm = { g, s, rel, notes, verify ->
                onCreateLink(g, s, rel, notes, verify)
                showCreate = false
            }
        )
    }
}

@Composable
private fun CreateGuardianLinkDialog(
    parents: List<UserAccount>,
    students: List<StudentProfile>,
    onDismiss: () -> Unit,
    onConfirm: (UserAccount, StudentProfile, String, String, Boolean) -> Unit
) {
    var selectedParent by remember { mutableStateOf(parents.firstOrNull()) }
    var selectedStudent by remember { mutableStateOf(students.firstOrNull()) }
    var relationship by remember { mutableStateOf("Madre / Padre / Tutor") }
    var notes by remember { mutableStateOf("") }
    var verifyNow by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Nuevo vínculo tutor-alumno", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Apoderado", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    parents.forEach { p ->
                        FilterChip(selected = selectedParent?.userId == p.userId, onClick = { selectedParent = p }, label = { Text(p.fullName) }, colors = salDarkChipColors())
                    }
                }
                Text("Alumno menor", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    students.forEach { s ->
                        FilterChip(selected = selectedStudent?.userId == s.userId, onClick = { selectedStudent = s }, label = { Text(s.fullName) }, colors = salDarkChipColors())
                    }
                }
                OutlinedTextField(value = relationship, onValueChange = { relationship = it.take(80) }, label = { Text("Parentesco") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it.take(400) }, label = { Text("Nota de verificación (DNI/acta)") }, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Activar verificación inmediatamente", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Switch(checked = verifyNow, onCheckedChange = { verifyNow = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = selectedParent ?: return@Button
                    val s = selectedStudent ?: return@Button
                    onConfirm(p, s, relationship, notes, verifyNow)
                },
                enabled = selectedParent != null && selectedStudent != null && relationship.trim().length >= 3
            ) { Text("Guardar vínculo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}
