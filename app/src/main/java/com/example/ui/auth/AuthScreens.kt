package com.example.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AccountStatus
import com.example.model.EnrollmentRequest
import com.example.model.PublicCatalog
import com.example.model.UiState
import com.example.model.UserAccount
import androidx.compose.foundation.BorderStroke
import com.example.ui.components.CinematicBackdropIntensity
import com.example.ui.components.CinematicBackground
import com.example.ui.components.CinematicCrestBadge
import com.example.ui.components.CinematicDivider
import com.example.ui.components.DashboardEntranceMotion
import com.example.ui.components.LoadingSection
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportOutline
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.ui.theme.WelcomeAbyss
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeIndigoDeep
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.ExternalIntentHelper
import com.example.viewmodel.AcademySessionViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestPortalScreen(
    user: UserAccount,
    sessionVm: AcademySessionViewModel,
    inviteMessage: String?,
    initialOpenEnrollment: Boolean,
    onClaimInvite: (String) -> Unit,
    onClearInviteMessage: () -> Unit,
    onOpenPublicSite: () -> Unit,
    onSignOut: () -> Unit
) {
    val enrollmentsState by sessionVm.enrollmentsState.collectAsStateWithLifecycle()
    val feedback by sessionVm.feedbackBanner.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var inviteCode by remember { mutableStateOf("") }
    var nombres by remember { mutableStateOf(user.nombres) }
    var apellidos by remember { mutableStateOf(user.apellidos) }
    var phone by remember { mutableStateOf(user.phone) }
    var selectedCategory by remember { mutableStateOf(PublicCatalog.categories.first().name) }
    var catExpanded by remember { mutableStateOf(false) }
    var isMinor by remember { mutableStateOf(false) }
    var guardianName by remember { mutableStateOf("") }
    var guardianConsent by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var guestWhatsappError by remember { mutableStateOf<String?>(null) }

    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = WelcomeAbyss.copy(alpha = 0.92f), titleContentColor = Color.White),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CinematicCrestBadge(sizeDp = 36, glowEnabled = false)
                            Column {
                                Text("Portal de Invitado / Inscripción", style = MaterialTheme.typography.titleLarge, color = Color.White)
                                Text(user.email, style = MaterialTheme.typography.labelSmall, color = WelcomeElectricCyan)
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenPublicSite, modifier = Modifier.testTag("guest_public_button")) {
                            Icon(Icons.Default.SportsBasketball, contentDescription = "Sitio público", tint = Color.White)
                        }
                        IconButton(onClick = onSignOut, modifier = Modifier.testTag("guest_signout_button")) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Cerrar sesión", tint = GoldAccent)
                        }
                    }
                )
                CinematicDivider()
            }
        }
    ) { innerPadding ->
        DashboardEntranceMotion(index = 0, modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!feedback.isNullOrBlank()) {
                item {
                    Surface(color = StatusInProgressBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(feedback.orEmpty(), color = StatusInProgressFg, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = { sessionVm.dismissFeedback() }) { Text("OK") }
                        }
                    }
                }
            }

            if (!initialOpenEnrollment) {
                item {
                    InviteClaimCard(
                        inviteCode = inviteCode,
                        onInviteCodeChange = {
                            inviteCode = it
                            onClearInviteMessage()
                        },
                        inviteMessage = inviteMessage,
                        onClaim = { onClaimInvite(inviteCode) }
                    )
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Solicitar Inscripción Oficial", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Completa tus datos para postular a Sports Athletic Lambayeque.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(value = nombres, onValueChange = { nombres = it }, label = { Text("Nombres") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("enroll_nombres"))
                        OutlinedTextField(value = apellidos, onValueChange = { apellidos = it }, label = { Text("Apellidos") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("enroll_apellidos"))
                        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Teléfono / WhatsApp") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("enroll_phone"))

                        ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = !catExpanded }) {
                            OutlinedTextField(
                                value = selectedCategory,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Categoría de interés") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                                PublicCatalog.categories.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text("${cat.name} (${cat.ageRange})") },
                                        onClick = {
                                            selectedCategory = cat.name
                                            catExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isMinor, onCheckedChange = { isMinor = it }, modifier = Modifier.testTag("enroll_minor_check"))
                            Text("El postulante es menor de edad", style = MaterialTheme.typography.bodyMedium)
                        }

                        if (isMinor) {
                            OutlinedTextField(
                                value = guardianName,
                                onValueChange = { guardianName = it },
                                label = { Text("Nombre completo del padre/madre o apoderado") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("enroll_guardian_name")
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = guardianConsent, onCheckedChange = { guardianConsent = it }, modifier = Modifier.testTag("enroll_guardian_consent"))
                                Text("Autorizo como apoderado el envío de esta solicitud.", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("Comentarios o turno preferido (opcional)") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                sessionVm.submitEnrollmentRequest(
                                    nombres = nombres,
                                    apellidos = apellidos,
                                    contactEmail = user.email,
                                    contactPhone = phone,
                                    disciplineName = "Básquetbol",
                                    categoryName = selectedCategory,
                                    minorApplicant = isMinor,
                                    guardianName = guardianName,
                                    guardianConsent = guardianConsent,
                                    message = notes,
                                    onSubmitted = { notes = "" }
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("submit_enrollment_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Enviar Solicitud", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                guestWhatsappError = null
                                ExternalIntentHelper.openWhatsApp(
                                    context = context,
                                    uriString = "https://wa.me/${PublicCatalog.WHATSAPP_NUMBER_E164}",
                                    onError = { err -> guestWhatsappError = err }
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Default.Call, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Consultar por WhatsApp (${PublicCatalog.WHATSAPP_NUMBER_DISPLAY})")
                        }
                        if (!guestWhatsappError.isNullOrBlank()) {
                            Text(
                                text = guestWhatsappError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusCancelledFg,
                                modifier = Modifier.testTag("guest_whatsapp_error")
                            )
                        }
                    }
                }
            }

            if (initialOpenEnrollment) {
                item {
                    InviteClaimCard(
                        inviteCode = inviteCode,
                        onInviteCodeChange = {
                            inviteCode = it
                            onClearInviteMessage()
                        },
                        inviteMessage = inviteMessage,
                        onClaim = { onClaimInvite(inviteCode) }
                    )
                }
            }

            item {
                Text("Mis Solicitudes de Inscripción", style = MaterialTheme.typography.headlineMedium)
            }
            when (val st = enrollmentsState) {
                is UiState.Loading -> item { LoadingSection("Cargando solicitudes...") }
                is UiState.Error -> item { Text(st.message, color = MaterialTheme.colorScheme.error) }
                is UiState.Success -> {
                    if (st.data.isEmpty()) {
                        item { Text("Aún no has enviado solicitudes.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    } else {
                        items(st.data, key = { it.id }) { req ->
                            EnrollmentItemSummary(req)
                        }
                    }
                }
            }
        }
        }
    }
    }
}

@Composable
private fun InviteClaimCard(
    inviteCode: String,
    onInviteCodeChange: (String) -> Unit,
    inviteMessage: String?,
    onClaim: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = WelcomeIndigoDeep.copy(alpha = 0.92f)),
        border = BorderStroke(1.dp, WelcomeElectricVioletBright.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Key, contentDescription = null, tint = WelcomeElectricCyan)
                Spacer(Modifier.width(8.dp))
                Text("Activar Código de Invitación", style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            Text(
                "Si la administración te asignó un rol de Profesor o Alumno, pega aquí tu código seguro (mínimo 20 caracteres).",
                style = MaterialTheme.typography.bodyMedium,
                color = WelcomeTextSecondary
            )
            OutlinedTextField(
                value = inviteCode,
                onValueChange = onInviteCodeChange,
                label = { Text("Código institucional", color = WelcomeElectricCyan) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("claim_invite_code_input")
            )
            if (!inviteMessage.isNullOrBlank()) {
                Text(inviteMessage, color = GoldAccent, style = MaterialTheme.typography.bodyMedium)
            }
            Button(
                onClick = onClaim,
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                border = BorderStroke(1.dp, WelcomeBorderSoft.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("claim_invite_button")
            ) {
                Text("Validar y Activar Acceso", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EnrollmentItemSummary(req: EnrollmentRequest) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${req.nombres} ${req.apellidos}", style = MaterialTheme.typography.titleMedium)
                StatusBadge(req.status, StatusScheduledBg, StatusScheduledFg)
            }
            Text("Categoría: ${req.categoryName} · Tel: ${req.contactPhone}", style = MaterialTheme.typography.bodyMedium)
            if (req.message.isNotBlank()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(req.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun InactiveAccountScreen(
    user: UserAccount,
    onSignOut: () -> Unit
) {
    val isSuspended = user.parsedStatus == AccountStatus.SUSPENDED
    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, SportOutline),
            colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark.copy(alpha = 0.94f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CinematicCrestBadge(sizeDp = 52, glowEnabled = false)
                Icon(Icons.Default.Block, contentDescription = null, tint = StatusCancelledFg, modifier = Modifier.size(44.dp))
                Text(
                    text = if (isSuspended) "Cuenta Suspendida" else "Cuenta Desactivada",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = if (isSuspended) {
                        "Tu cuenta (${user.email}) ha sido SUSPENDIDA temporalmente por administración. Comunícate al ${PublicCatalog.WHATSAPP_NUMBER_DISPLAY} para regularizar tu acceso."
                    } else {
                        "Tu cuenta (${user.email}) está marcada como INACTIVA por administración. Comunícate al ${PublicCatalog.WHATSAPP_NUMBER_DISPLAY} para más información."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = WelcomeTextSecondary
                )
                if (user.suspendedReason.isNotBlank()) {
                    Surface(color = StatusCancelledBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Motivo registrado: ${user.suspendedReason}",
                            color = StatusCancelledFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("inactive_signout_button")
                ) {
                    Text("Cerrar Sesión", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    }
}

@Composable
fun FirstAccessSetupModal(
    user: UserAccount,
    onComplete: (newPersonalCode: String, onError: (String) -> Unit, onSuccess: () -> Unit) -> Unit,
    onSignOut: () -> Unit
) {
    var personalCode by remember { mutableStateOf("") }
    var confirmCode by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Key, contentDescription = null, tint = WelcomeElectricCyan)
                    Text("Activación de Primer Acceso", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    "Bienvenido ${user.fullName}. Para completar la activación de tu cuenta (${user.parsedRole.spanishLabel}), define una clave personal de confirmación (mínimo 8 caracteres).",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = personalCode,
                    onValueChange = {
                        personalCode = it
                        errorMsg = null
                    },
                    label = { Text("Nueva clave personal (>=8 caracteres)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("first_access_code_input")
                )
                OutlinedTextField(
                    value = confirmCode,
                    onValueChange = {
                        confirmCode = it
                        errorMsg = null
                    },
                    label = { Text("Confirmar clave personal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("first_access_confirm_input")
                )
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg.orEmpty(), color = StatusCancelledFg, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = {
                        val trimmed = personalCode.trim()
                        if (trimmed.length < 8) {
                            errorMsg = "La clave debe tener al menos 8 caracteres."
                            return@Button
                        }
                        if (trimmed != confirmCode.trim()) {
                            errorMsg = "Las claves no coinciden."
                            return@Button
                        }
                        busy = true
                        onComplete(
                            trimmed,
                            { err ->
                                busy = false
                                errorMsg = err
                            },
                            { busy = false }
                        )
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("complete_first_access_button")
                ) {
                    Text(if (busy) "Activando..." else "Completar Activación")
                }
                    OutlinedButton(
                    onClick = onSignOut,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Cerrar Sesión")
                }
            }
        }
    }
}

@Composable
fun EmailVerificationPendingScreen(
    email: String,
    busy: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onCheckVerified: () -> Unit,
    onResendVerification: () -> Unit,
    onSignOut: () -> Unit
) {
    CinematicBackground(intensity = CinematicBackdropIntensity.SUBTLE) {
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, WelcomeElectricVioletBright.copy(alpha = 0.45f)),
            colors = CardDefaults.cardColors(containerColor = WelcomeSurfaceDark.copy(alpha = 0.94f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CinematicCrestBadge(sizeDp = 56, glowEnabled = true)
                Icon(
                    imageVector = Icons.Default.MarkEmailRead,
                    contentDescription = null,
                    tint = WelcomeElectricCyan,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = "Verifica tu correo electrónico",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Enviamos un enlace de activación a ${email.ifBlank { "tu correo" }}. Abre ese enlace desde tu bandeja o spam y luego presiona el botón de verificación.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        color = StatusInProgressBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            color = StatusInProgressFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        color = StatusCancelledBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage,
                            color = StatusCancelledFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Button(
                    onClick = onCheckVerified,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("verify_email_refresh_button")
                ) {
                    Text(if (busy) "Comprobando..." else "Ya verifiqué mi correo · Continuar", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onResendVerification,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("verify_email_resend_button")
                ) {
                    Text("Reenviar correo de verificación")
                }
                OutlinedButton(
                    onClick = onSignOut,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("verify_email_signout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cerrar sesión / Cambiar cuenta")
                }
            }
        }
    }
    }
}
