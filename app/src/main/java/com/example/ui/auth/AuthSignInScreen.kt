package com.example.ui.auth

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PublicCatalog
import com.example.security.AuthSecurityHelpers
import com.example.ui.components.OfficialCrestBadge
import com.example.ui.publicsite.PublicMotionSpec
import com.example.ui.publicsite.StaggeredEntrance
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.util.ExternalIntentHelper
import androidx.compose.material.icons.filled.CheckCircle

enum class AuthScreenMode {
    LOGIN,
    REGISTER_INVITE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthSignInScreen(
    rememberedEmail: String,
    rememberEmailEnabled: Boolean,
    authBusy: Boolean,
    authError: String?,
    authSuccessMessage: String?,
    highlightEnrollment: Boolean,
    maintenanceModeActive: Boolean = false,
    serviceStatusUnverified: Boolean = false,
    isAddingAccount: Boolean = false,
    isUsingOtherAccount: Boolean = false,
    savedAccountsAtLimit: Boolean = false,
    inviteSelfRegistrationEnabled: Boolean = com.example.security.CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES,
    backContentDescription: String = "Volver al sitio público",
    onModeChanged: (Boolean) -> Unit,
    onRememberChanged: (String, Boolean) -> Unit,
    onSignInCredentials: (email: String, password: String, accessCode: String) -> Unit,
    onRegisterCredentials: (email: String, password: String, accessCode: String) -> Unit,
    onForgotPassword: (email: String) -> Unit,
    onBackToPublic: () -> Unit
) {
    BackHandler { onBackToPublic() }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val reducedMotion = rememberPrefersReducedMotion()

    var authMode by remember(highlightEnrollment) {
        mutableStateOf(if (highlightEnrollment) AuthScreenMode.REGISTER_INVITE else AuthScreenMode.LOGIN)
    }
    val isRegistering = authMode == AuthScreenMode.REGISTER_INVITE
    val isBlankAccountFlow = isAddingAccount || isUsingOtherAccount
    var emailHint by remember(rememberedEmail, isBlankAccountFlow) {
        mutableStateOf(if (isBlankAccountFlow) "" else rememberedEmail)
    }
    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberChecked by remember(rememberEmailEnabled, isAddingAccount, isUsingOtherAccount, savedAccountsAtLimit) {
        mutableStateOf(
            when {
                isAddingAccount -> true
                isUsingOtherAccount -> false
                savedAccountsAtLimit -> false
                else -> rememberEmailEnabled
            }
        )
    }
    var accessCode by remember { mutableStateOf("") }
    var codeVisible by remember { mutableStateOf(false) }

    com.example.security.SecureWindowEffect(
        enabled = passwordInput.isNotBlank() || confirmPasswordInput.isNotBlank() || accessCode.isNotBlank()
    )
    var localEmailError by remember { mutableStateOf<String?>(null) }
    var localPasswordError by remember { mutableStateOf<String?>(null) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        entered = true
    }

    LaunchedEffect(rememberedEmail, isBlankAccountFlow) {
        if (!isBlankAccountFlow && rememberedEmail.isNotBlank() && emailHint.isBlank()) {
            emailHint = rememberedEmail
        }
    }

    val submitAction = {
        focusManager.clearFocus()
        val emailErr = AuthSecurityHelpers.validateRequiredEmail(emailHint)
        localEmailError = emailErr
        val p = passwordInput.trim()
        val c = accessCode.trim()
        when (authMode) {
            AuthScreenMode.REGISTER_INVITE -> {
                if (!inviteSelfRegistrationEnabled) {
                    localPasswordError = "El autorregistro directo está temporalmente deshabilitado. Inicia sesión con tu cuenta verificada e ingresa tu código de invitación en el campo opcional."
                } else {
                    val passErr = when {
                        c.length < 8 -> "Ingresa el código de invitación provisto (mínimo 8 caracteres)."
                        p.length < 6 -> "La contraseña debe tener al menos 6 caracteres."
                        p != confirmPasswordInput.trim() -> "Las contraseñas no coinciden."
                        else -> null
                    }
                    localPasswordError = passErr
                    if (emailErr == null && passErr == null) {
                        onRememberChanged(emailHint.trim(), rememberChecked)
                        onRegisterCredentials(emailHint.trim(), p, c)
                    }
                }
            }
            AuthScreenMode.LOGIN -> {
                val passErr = if (p.length < 6) {
                    "Ingresa tu contraseña (mínimo 6 caracteres)."
                } else {
                    null
                }
                localPasswordError = passErr
                if (emailErr == null && passErr == null) {
                    onRememberChanged(emailHint.trim(), rememberChecked)
                    onSignInCredentials(emailHint.trim(), p, c)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyDeep, titleContentColor = Color.White),
                    navigationIcon = {
                        IconButton(
                            onClick = onBackToPublic,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_back_public")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backContentDescription, tint = Color.White)
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OfficialCrestBadge(sizeDp = 32)
                            Column {
                                Text(
                                    text = when {
                                        isAddingAccount -> "Agregar Cuenta"
                                        isUsingOtherAccount -> stringResource(R.string.auth_title_use_other_account)
                                        authMode == AuthScreenMode.REGISTER_INVITE -> stringResource(R.string.welcome_auth_mode_register_title)
                                        else -> "Portal de Usuarios"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = PublicCatalog.SHORT_NAME,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldAccent,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                )
                Box(modifier = Modifier.fillMaxWidth().height(2.5.dp).background(SportRed))
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            val isWideScreen = maxWidth >= 720.dp
            val containerMaxWidth = if (isWideScreen) 940.dp else 480.dp

            Box(
                modifier = Modifier.widthIn(max = containerMaxWidth).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (isWideScreen) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StaggeredEntrance(
                            visible = entered,
                            delayMs = 50,
                            durationMs = PublicMotionSpec.TITLE_DURATION_MS,
                            reducedMotion = reducedMotion,
                            offsetY = 14.dp,
                            modifier = Modifier.weight(1f)
                        ) {
                            AthleticIdentityShowcasePanel(highlightEnrollment = highlightEnrollment)
                        }

                        StaggeredEntrance(
                            visible = entered,
                            delayMs = 140,
                            durationMs = PublicMotionSpec.TITLE_DURATION_MS,
                            reducedMotion = reducedMotion,
                            offsetY = 18.dp,
                            modifier = Modifier.weight(1.05f)
                        ) {
                            SignInFormCard(
                                showCompactBanner = false,
                                authMode = authMode,
                                maintenanceModeActive = maintenanceModeActive,
                                serviceStatusUnverified = serviceStatusUnverified,
                                isAddingAccount = isAddingAccount,
                                isUsingOtherAccount = isUsingOtherAccount,
                                savedAccountsAtLimit = savedAccountsAtLimit,
                                inviteSelfRegistrationEnabled = inviteSelfRegistrationEnabled,
                                emailHint = emailHint,
                                passwordInput = passwordInput,
                                confirmPasswordInput = confirmPasswordInput,
                                passwordVisible = passwordVisible,
                                accessCode = accessCode,
                                codeVisible = codeVisible,
                                rememberChecked = rememberChecked,
                                authBusy = authBusy,
                                combinedError = localEmailError ?: localPasswordError ?: authError,
                                authSuccessMessage = authSuccessMessage,
                                hasEmailFormatError = localEmailError != null,
                                onModeChanged = { mode ->
                                    authMode = mode
                                    localEmailError = null
                                    localPasswordError = null
                                    onModeChanged(mode != AuthScreenMode.LOGIN)
                                },
                                onEmailChanged = {
                                    emailHint = it
                                    if (localEmailError != null) {
                                        localEmailError = AuthSecurityHelpers.validateRequiredEmail(it)
                                    }
                                    onRememberChanged(it, rememberChecked)
                                },
                                onPasswordChanged = {
                                    passwordInput = it
                                    if (localPasswordError != null) {
                                        localPasswordError = if (it.trim().length < 6) "La contraseña debe tener al menos 6 caracteres." else null
                                    }
                                },
                                onConfirmPasswordChanged = { confirmPasswordInput = it },
                                onTogglePasswordVisible = { passwordVisible = !passwordVisible },
                                onAccessCodeChanged = { accessCode = it },
                                onToggleCodeVisible = { codeVisible = !codeVisible },
                                onRememberSwitchChanged = { checked ->
                                    rememberChecked = checked
                                    onRememberChanged(emailHint, checked)
                                },
                                onSubmit = submitAction,
                                onForgotPassword = {
                                    focusManager.clearFocus()
                                    val emailErr = AuthSecurityHelpers.validateRequiredEmail(emailHint)
                                    localEmailError = emailErr
                                    if (emailErr == null) {
                                        onForgotPassword(emailHint.trim())
                                    }
                                },
                                onOpenHelp = { showHelpDialog = true }
                            )
                        }
                    }
                } else {
                    StaggeredEntrance(
                        visible = entered,
                        delayMs = 60,
                        durationMs = 420,
                        reducedMotion = reducedMotion,
                        offsetY = 16.dp
                    ) {
                        SignInFormCard(
                            showCompactBanner = true,
                            authMode = authMode,
                            maintenanceModeActive = maintenanceModeActive,
                            serviceStatusUnverified = serviceStatusUnverified,
                            isAddingAccount = isAddingAccount,
                            isUsingOtherAccount = isUsingOtherAccount,
                            savedAccountsAtLimit = savedAccountsAtLimit,
                            inviteSelfRegistrationEnabled = inviteSelfRegistrationEnabled,
                            emailHint = emailHint,
                            passwordInput = passwordInput,
                            confirmPasswordInput = confirmPasswordInput,
                            passwordVisible = passwordVisible,
                            accessCode = accessCode,
                            codeVisible = codeVisible,
                            rememberChecked = rememberChecked,
                            authBusy = authBusy,
                            combinedError = localEmailError ?: localPasswordError ?: authError,
                            authSuccessMessage = authSuccessMessage,
                            hasEmailFormatError = localEmailError != null,
                            onModeChanged = { mode ->
                                authMode = mode
                                localEmailError = null
                                localPasswordError = null
                                onModeChanged(mode != AuthScreenMode.LOGIN)
                            },
                            onEmailChanged = {
                                emailHint = it
                                if (localEmailError != null) {
                                    localEmailError = AuthSecurityHelpers.validateRequiredEmail(it)
                                }
                                onRememberChanged(it, rememberChecked)
                            },
                            onPasswordChanged = {
                                passwordInput = it
                                if (localPasswordError != null) {
                                    localPasswordError = if (it.trim().length < 6) "La contraseña debe tener al menos 6 caracteres." else null
                                }
                            },
                            onConfirmPasswordChanged = { confirmPasswordInput = it },
                            onTogglePasswordVisible = { passwordVisible = !passwordVisible },
                            onAccessCodeChanged = { accessCode = it },
                            onToggleCodeVisible = { codeVisible = !codeVisible },
                            onRememberSwitchChanged = { checked ->
                                rememberChecked = checked
                                onRememberChanged(emailHint, checked)
                            },
                            onSubmit = submitAction,
                            onForgotPassword = {
                                focusManager.clearFocus()
                                val emailErr = AuthSecurityHelpers.validateRequiredEmail(emailHint)
                                localEmailError = emailErr
                                if (emailErr == null) {
                                    onForgotPassword(emailHint.trim())
                                }
                            },
                            onOpenHelp = { showHelpDialog = true }
                        )
                    }
                }
            }
        }
    }

    var helpIntentError by remember { mutableStateOf<String?>(null) }

    if (showHelpDialog) {
        AccessRecoveryHelpDialog(
            errorText = helpIntentError,
            onDismiss = {
                helpIntentError = null
                showHelpDialog = false
            },
            onOpenGoogleRecovery = {
                helpIntentError = null
                ExternalIntentHelper.openWebUrl(
                    context = context,
                    url = "https://accounts.google.com/signin/recovery",
                    onError = { helpIntentError = it }
                )
            },
            onOpenWhatsAppSupport = {
                helpIntentError = null
                val msg = "Hola Sports Athletic Lambayeque, necesito ayuda para acceder o restablecer mi cuenta en el portal."
                val uriString = "https://wa.me/${PublicCatalog.WHATSAPP_NUMBER_E164}?text=${Uri.encode(msg)}"
                ExternalIntentHelper.openWhatsApp(
                    context = context,
                    uriString = uriString,
                    onError = { helpIntentError = it }
                )
            }
        )
    }
}

@Composable
private fun AthleticIdentityShowcasePanel(highlightEnrollment: Boolean) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SportBlack),
        border = BorderStroke(1.dp, NavyPrimary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(490.dp)) {
            Image(
                painter = painterResource(id = R.drawable.img_flyer_equipo_grupal),
                contentDescription = "Plantel oficial de Sports Athletic Lambayeque",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                NavyDeep.copy(alpha = 0.72f),
                                SportBlack.copy(alpha = 0.88f),
                                SportBlack.copy(alpha = 0.97f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OfficialCrestBadge(sizeDp = 64)
                    Column {
                        Text(
                            text = PublicCatalog.SHORT_NAME.uppercase(),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Text(
                            text = "ESCUELA DE BÁSQUETBOL",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(modifier = Modifier.width(34.dp).height(3.dp).background(SportRed))
                    Text(
                        text = PublicCatalog.MOTTO,
                        style = MaterialTheme.typography.displayMedium,
                        color = Color.White
                    )
                    Text(
                        text = if (highlightEnrollment) {
                            "Inicia tu postulación oficial para integrarte a nuestras categorías formativas y competitivas."
                        } else {
                            "Acceso verificado con redirección automática según tu rol autorizado en la academia."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.86f)
                    )

                    HorizontalDivider(color = Color.White.copy(alpha = 0.16f), modifier = Modifier.padding(vertical = 4.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "ROLES AUTORIZADOS",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Administración · Profesores · Alumnos · Inscripciones",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SignInFormCard(
    showCompactBanner: Boolean,
    authMode: AuthScreenMode,
    maintenanceModeActive: Boolean,
    serviceStatusUnverified: Boolean = false,
    isAddingAccount: Boolean,
    isUsingOtherAccount: Boolean,
    savedAccountsAtLimit: Boolean,
    inviteSelfRegistrationEnabled: Boolean = true,
    emailHint: String,
    passwordInput: String,
    confirmPasswordInput: String,
    passwordVisible: Boolean,
    accessCode: String,
    codeVisible: Boolean,
    rememberChecked: Boolean,
    authBusy: Boolean,
    combinedError: String?,
    authSuccessMessage: String?,
    hasEmailFormatError: Boolean,
    onModeChanged: (AuthScreenMode) -> Unit,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onTogglePasswordVisible: () -> Unit,
    onAccessCodeChanged: (String) -> Unit,
    onToggleCodeVisible: () -> Unit,
    onRememberSwitchChanged: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onForgotPassword: () -> Unit,
    onOpenHelp: () -> Unit
) {
    val isRegistering = authMode != AuthScreenMode.LOGIN

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (showCompactBanner) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyDeep)
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OfficialCrestBadge(sizeDp = 56)
                        Column {
                            Text(
                                text = PublicCatalog.SHORT_NAME.uppercase(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = "Disciplina · Esfuerzo · Formación",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(SportRed))
            }

            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (maintenanceModeActive) {
                    Surface(
                        color = GoldAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("auth_maintenance_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldAccent)
                            Text(
                                text = "Modo mantenimiento activo: acceso exclusivo para administración. Las inscripciones regulares están redirigidas a WhatsApp en la pantalla principal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else if (serviceStatusUnverified) {
                    Surface(
                        color = GoldAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("auth_service_unverified_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldAccent)
                            Text(
                                text = "Verificación del servicio pendiente: no pudimos confirmar appSettings/main. El acceso administrativo autorizado sigue disponible para diagnosticar o inicializar la configuración.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ModePill(
                            label = "Iniciar Sesión",
                            icon = Icons.AutoMirrored.Filled.Login,
                            selected = authMode == AuthScreenMode.LOGIN,
                            onClick = { onModeChanged(AuthScreenMode.LOGIN) },
                            modifier = Modifier.weight(1f).testTag("auth_mode_login")
                        )
                        ModePill(
                            label = "Registrarse con Invitación",
                            icon = Icons.Default.HowToReg,
                            selected = authMode == AuthScreenMode.REGISTER_INVITE,
                            onClick = { onModeChanged(AuthScreenMode.REGISTER_INVITE) },
                            modifier = Modifier.weight(1f).testTag("auth_mode_register")
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when {
                            isAddingAccount && authMode == AuthScreenMode.LOGIN -> stringResource(R.string.account_selector_add_button)
                            isUsingOtherAccount && authMode == AuthScreenMode.LOGIN -> stringResource(R.string.auth_title_use_other_account)
                            authMode == AuthScreenMode.LOGIN -> "Iniciar Sesión"
                            else -> "Registrarse con Invitación"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            isAddingAccount && authMode == AuthScreenMode.LOGIN -> stringResource(R.string.auth_subtitle_add_account)
                            isUsingOtherAccount && authMode == AuthScreenMode.LOGIN -> stringResource(R.string.auth_subtitle_use_other_account)
                            authMode == AuthScreenMode.LOGIN -> "Exclusivo para cuentas ya registradas. Ingresa tu correo y contraseña."
                            else -> "Para usuarios que aún no tienen cuenta. Ingresa tu código de invitación oficial, correo y define tu contraseña."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (authMode == AuthScreenMode.REGISTER_INVITE) {
                    if (!inviteSelfRegistrationEnabled) {
                        Surface(
                            color = GoldAccent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("auth_register_disabled_banner")
                        ) {
                            Text(
                                text = "Registro directo temporalmente deshabilitado: si ya cuentas con un correo verificado, selecciona «Iniciar Sesión» e ingresa tu código de invitación en el campo opcional para activar tu rol automáticamente, o solicita apoyo a administración.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    } else {
                        Surface(
                            color = NavyDeep.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Acceso por invitación oficial: Tu rol (Profesor o Alumno) y grupo asignado serán verificados en el backend y aplicados automáticamente.",
                                style = MaterialTheme.typography.bodySmall,
                                color = NavyDeep,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // 1. Código de acceso (obligatorio)
                    OutlinedTextField(
                        value = accessCode,
                        onValueChange = onAccessCodeChanged,
                        label = { Text("Código de acceso / invitación (obligatorio)") },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = onToggleCodeVisible,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_access_code_toggle")
                            ) {
                                Icon(
                                    imageVector = if (codeVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (codeVisible) "Ocultar código" else "Mostrar código"
                                )
                            }
                        },
                        visualTransformation = if (codeVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auth_access_code_input")
                    )

                    // 2. Correo electrónico asociado a la invitación
                    OutlinedTextField(
                        value = emailHint,
                        onValueChange = onEmailChanged,
                        label = { Text("Correo electrónico asociado a la invitación") },
                        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                        isError = hasEmailFormatError,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auth_email_input")
                    )

                    // 3. Nueva contraseña
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = onPasswordChanged,
                        label = { Text("Nueva contraseña (mínimo 6 caracteres)") },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = onTogglePasswordVisible,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_password_toggle")
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passwordVisible) "Ocultar contraseña" else "Mostrar contraseña"
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                    )

                    // 4. Confirmación de contraseña
                    OutlinedTextField(
                        value = confirmPasswordInput,
                        onValueChange = onConfirmPasswordChanged,
                        label = { Text("Confirmar contraseña") },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                        modifier = Modifier.fillMaxWidth().testTag("auth_confirm_password_input")
                    )
                } else {
                    // LOGIN MODE
                    OutlinedTextField(
                        value = emailHint,
                        onValueChange = onEmailChanged,
                        label = { Text("Correo electrónico") },
                        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                        isError = hasEmailFormatError,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auth_email_input")
                    )

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = onPasswordChanged,
                        label = { Text("Contraseña") },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = onTogglePasswordVisible,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_password_toggle")
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passwordVisible) "Ocultar contraseña" else "Mostrar contraseña"
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                    )

                    OutlinedTextField(
                        value = accessCode,
                        onValueChange = onAccessCodeChanged,
                        label = { Text("Código de acceso admin o invitación (opcional)") },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = onToggleCodeVisible,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_access_code_toggle")
                            ) {
                                Icon(
                                    imageVector = if (codeVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (codeVisible) "Ocultar código" else "Mostrar código"
                                )
                            }
                        },
                        visualTransformation = if (codeVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                        modifier = Modifier.fillMaxWidth().testTag("auth_access_code_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = stringResource(R.string.auth_remember_account_switch),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (savedAccountsAtLimit && !isAddingAccount) {
                                Text(
                                    text = stringResource(R.string.auth_remember_account_limit_note),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = rememberChecked,
                            enabled = !isAddingAccount && !savedAccountsAtLimit,
                            onCheckedChange = onRememberSwitchChanged,
                            modifier = Modifier.testTag("remember_email_switch")
                        )
                    }
                }

                AnimatedVisibility(visible = !authSuccessMessage.isNullOrBlank()) {
                    Surface(
                        color = StatusInProgressBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StatusInProgressFg.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth().testTag("auth_success_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = StatusInProgressFg, modifier = Modifier.size(18.dp))
                            Text(
                                text = authSuccessMessage.orEmpty(),
                                color = StatusInProgressFg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = !combinedError.isNullOrBlank()) {
                    Surface(
                        color = StatusCancelledBg,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StatusCancelledFg.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth().testTag("auth_error_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = StatusCancelledFg, modifier = Modifier.size(18.dp))
                            Text(
                                text = combinedError.orEmpty(),
                                color = StatusCancelledFg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Button(
                    onClick = onSubmit,
                    enabled = !authBusy && (authMode == AuthScreenMode.LOGIN || inviteSelfRegistrationEnabled),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NavyDeep, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag(if (authMode == AuthScreenMode.LOGIN) "email_signin_button" else "register_button")
                ) {
                    if (authBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = when (authMode) {
                                AuthScreenMode.LOGIN -> "Iniciando sesión..."
                                AuthScreenMode.REGISTER_INVITE -> "Registrando cuenta..."
                            },
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = GoldAccent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when (authMode) {
                                AuthScreenMode.LOGIN -> "INICIAR SESIÓN"
                                AuthScreenMode.REGISTER_INVITE -> if (inviteSelfRegistrationEnabled) {
                                    "REGISTRARSE CON INVITACIÓN"
                                } else {
                                    "REGISTRO DIRECTO NO DISPONIBLE"
                                }
                            },
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (authMode == AuthScreenMode.LOGIN) {
                        TextButton(
                            onClick = onForgotPassword,
                            enabled = !authBusy,
                            colors = ButtonDefaults.textButtonColors(contentColor = SportRed),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_forgot_password_button")
                        ) {
                            Text("¿Olvidaste tu contraseña? Restablecer por correo", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = { onModeChanged(AuthScreenMode.REGISTER_INVITE) },
                            colors = ButtonDefaults.textButtonColors(contentColor = NavyPrimary),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_switch_to_register_button")
                        ) {
                            Text("¿No tienes cuenta? Regístrate con tu código de invitación", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        TextButton(
                            onClick = { onModeChanged(AuthScreenMode.LOGIN) },
                            colors = ButtonDefaults.textButtonColors(contentColor = NavyPrimary),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_switch_to_login_button")
                        ) {
                            Text("¿Ya tienes una cuenta registrada? Iniciar sesión", fontWeight = FontWeight.Bold)
                        }
                    }
                    TextButton(
                        onClick = onOpenHelp,
                        colors = ButtonDefaults.textButtonColors(contentColor = NavyPrimary),
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("auth_help_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Help, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("¿Problemas de acceso o ayuda?", fontWeight = FontWeight.SemiBold)
                    }
                }

                Surface(
                    color = NavyDeep.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Acceso protegido mediante correo, contraseña y código de acceso verificado en backend.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) NavyDeep else Color.Transparent,
        contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (selected) GoldAccent else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AccessRecoveryHelpDialog(
    errorText: String? = null,
    onDismiss: () -> Unit,
    onOpenGoogleRecovery: () -> Unit,
    onOpenWhatsAppSupport: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Filled.Help, contentDescription = null, tint = SportRed) },
        title = { Text("Ayuda y Restablecimiento de Acceso", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "El acceso al portal está protegido por Firebase Authentication con correo electrónico, contraseña y códigos de acceso institucionales.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Opciones disponibles:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "1. Si ya tienes cuenta pero olvidaste tu contraseña, usa '¿Olvidaste tu contraseña?' en la pantalla de ingreso.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "2. Si recibiste un código de invitación (profesor, estudiante o directiva), selecciona la pestaña 'Activar' para registrar tu clave y activar tu rol.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "3. Si eres usuario nuevo sin código de invitación, selecciona la pestaña 'Registrarse'.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Button(
                    onClick = onOpenGoogleRecovery,
                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Recuperar cuenta Google", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenWhatsAppSupport,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, tint = SportRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Contactar a Administración")
                }
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusCancelledFg,
                        modifier = Modifier.testTag("help_intent_error")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        }
    )
}
