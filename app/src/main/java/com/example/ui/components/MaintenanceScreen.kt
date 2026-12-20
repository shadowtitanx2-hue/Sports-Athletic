package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SyncProblem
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.PublicAppStatusFailureKind
import com.example.data.PublicAppStatusResult
import com.example.model.AcademySettings
import com.example.model.PublicCatalog
import com.example.ui.publicsite.PublicMotionSpec
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportCharcoal
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.util.ExternalIntentHelper
import com.example.util.MaintenancePolicy

private val WhatsAppGreen = Color(0xFF16A34A)
private val VerificationAmber = Color(0xFFD97706)
private val VerificationSlate = Color(0xFF334155)

private data class StatusPresentation(
    val badgeTitle: String,
    val badgeColor: Color,
    val badgeIcon: ImageVector,
    val borderColor: Color,
    val mainMessage: String,
    val serviceStatusLabel: String,
    val enrollmentStatusLabel: String,
    val whatsappStatusLabel: String,
    val technicalDetail: String?,
    val showWhatsAppCta: Boolean,
    val showRetryAction: Boolean
)

private fun resolveStatusPresentation(
    settings: AcademySettings?,
    statusUnavailable: Boolean,
    unavailableInfo: PublicAppStatusResult.Unavailable?
): StatusPresentation {
    val isConfirmedMaintenance = settings?.maintenanceEnabled == true
    val isUnavailableMode = !isConfirmedMaintenance && (statusUnavailable || unavailableInfo != null)
    if (!isUnavailableMode) {
        val whatsappStatus = MaintenancePolicy.evaluateWhatsAppConfig(settings)
        return StatusPresentation(
            badgeTitle = "APLICACIÓN EN MANTENIMIENTO",
            badgeColor = SportRed,
            badgeIcon = Icons.Default.Build,
            borderColor = SportRed.copy(alpha = 0.85f),
            mainMessage = settings?.maintenanceMessage?.trim().orEmpty()
                .ifBlank { MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE },
            serviceStatusLabel = "Mantenimiento programado activado por administración.",
            enrollmentStatusLabel = "Las inscripciones dentro de la aplicación se encuentran temporalmente deshabilitadas.",
            whatsappStatusLabel = if (whatsappStatus.isConfigured) {
                "Canal oficial disponible: ${whatsappStatus.displayPhone}"
            } else {
                "El canal oficial de WhatsApp para inscripciones aún no ha sido configurado por administración."
            },
            technicalDetail = null,
            showWhatsAppCta = whatsappStatus.isConfigured && whatsappStatus.uriString != null,
            showRetryAction = false
        )
    }

    val kind = unavailableInfo?.failureKind ?: PublicAppStatusFailureKind.UNKNOWN
    val codeLabel = unavailableInfo?.errorCode?.takeIf { it.isNotBlank() } ?: "UNKNOWN"
    val retryingSuffix = if (unavailableInfo?.isRetrying == true) {
        " Reintentando automáticamente (intento ${unavailableInfo.attempt})."
    } else {
        ""
    }
    val isNetwork = kind == PublicAppStatusFailureKind.NETWORK_UNAVAILABLE ||
        kind == PublicAppStatusFailureKind.DEADLINE_EXCEEDED
    val isDocMissing = kind == PublicAppStatusFailureKind.DOCUMENT_MISSING

    val serviceStatusLabel = when (kind) {
        PublicAppStatusFailureKind.PERMISSION_DENIED ->
            "No verificable: permiso denegado al consultar appSettings/main."
        PublicAppStatusFailureKind.UNAUTHENTICATED ->
            "No verificable: se requiere sesión verificada o actualizar reglas públicas."
        PublicAppStatusFailureKind.APP_CHECK_REJECTED ->
            "No verificable: la validación de integridad App Check fue rechazada por el servidor."
        PublicAppStatusFailureKind.NOT_FOUND ->
            "No verificable: la base de datos configurada no respondió como disponible."
        PublicAppStatusFailureKind.NETWORK_UNAVAILABLE ->
            "Error temporal de conexión con el servidor.$retryingSuffix"
        PublicAppStatusFailureKind.DEADLINE_EXCEEDED ->
            "Tiempo de espera agotado al consultar el estado del servicio.$retryingSuffix"
        PublicAppStatusFailureKind.RESOURCE_EXHAUSTED ->
            "Servicio temporalmente saturado o con cuota agotada. Intenta nuevamente en unos minutos."
        PublicAppStatusFailureKind.CONFIGURATION_ERROR ->
            "No verificable: error de configuración local al leer Firestore."
        PublicAppStatusFailureKind.DOCUMENT_MISSING ->
            "Configuración institucional aún no inicializada (appSettings/main no existe)."
        PublicAppStatusFailureKind.UNKNOWN ->
            "No verificable temporalmente por un error inesperado de lectura."
    }

    val enrollmentStatusLabel = if (isDocMissing) {
        "Pausadas temporalmente hasta que administración inicialice la configuración institucional."
    } else {
        "Pausadas temporalmente por seguridad hasta verificar el estado real (no corresponde a una deshabilitación administrativa)."
    }

    val whatsappStatusLabel = if (isDocMissing) {
        "El canal oficial de WhatsApp para inscripciones aún no ha sido configurado por administración."
    } else {
        "No verificable mientras no se restablezca la lectura de la configuración institucional."
    }

    val technicalDetail = buildString {
        append("Código técnico: ").append(codeLabel)
        val dbId = unavailableInfo?.databaseId.orEmpty()
        if (dbId.isNotBlank()) {
            append(" · Base: ").append(dbId.take(28)).append(if (dbId.length > 28) "…" else "")
        }
    }

    return StatusPresentation(
        badgeTitle = "VERIFICACIÓN DEL SERVICIO",
        badgeColor = if (isNetwork) VerificationAmber else VerificationSlate,
        badgeIcon = when {
            isNetwork -> Icons.Default.CloudOff
            kind == PublicAppStatusFailureKind.PERMISSION_DENIED ||
                kind == PublicAppStatusFailureKind.UNAUTHENTICATED ||
                kind == PublicAppStatusFailureKind.APP_CHECK_REJECTED -> Icons.Default.Lock
            else -> Icons.Default.SyncProblem
        },
        borderColor = (if (isNetwork) VerificationAmber else GoldAccent).copy(alpha = 0.72f),
        mainMessage = "No pudimos verificar temporalmente el estado del servicio. Estamos intentando restablecer la conexión. Por seguridad, algunas funciones permanecen pausadas.",
        serviceStatusLabel = serviceStatusLabel,
        enrollmentStatusLabel = enrollmentStatusLabel,
        whatsappStatusLabel = whatsappStatusLabel,
        technicalDetail = technicalDetail,
        showWhatsAppCta = false,
        showRetryAction = true
    )
}

@Composable
fun MaintenanceScreen(
    settings: AcademySettings?,
    isSignedInNonAdmin: Boolean,
    onAdminLoginClick: () -> Unit,
    onSignOutClick: () -> Unit,
    statusUnavailable: Boolean = false,
    unavailableInfo: PublicAppStatusResult.Unavailable? = null,
    onRetryVerification: (() -> Unit)? = null
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var visible by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { visible = true }

    CinematicBackground(
        intensity = CinematicBackdropIntensity.SUBTLE,
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(salDarkBackgroundBrush())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(PublicMotionSpec.resolveDuration(360, reducedMotion)))
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    MaintenanceContentCard(
                        settings = settings,
                        isPreview = false,
                        statusUnavailable = statusUnavailable,
                        unavailableInfo = unavailableInfo,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if ((statusUnavailable || unavailableInfo != null) &&
                        settings?.maintenanceEnabled != true &&
                        onRetryVerification != null
                    ) {
                        Button(
                            onClick = onRetryVerification,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldAccent,
                                contentColor = Color(0xFF0F172A)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("maintenance_retry_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Reintentar verificación", fontWeight = FontWeight.Bold)
                        }
                    }

                    if (isSignedInNonAdmin) {
                        OutlinedButton(
                            onClick = onSignOutClick,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("maintenance_signout_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Cerrar sesión", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onAdminLoginClick,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.32f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White.copy(alpha = 0.9f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("maintenance_admin_login_button")
                        ) {
                            Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = GoldAccent)
                            Spacer(Modifier.width(8.dp))
                            Text("Acceso Administrativo", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MaintenanceContentCard(
    settings: AcademySettings?,
    isPreview: Boolean,
    modifier: Modifier = Modifier,
    statusUnavailable: Boolean = false,
    unavailableInfo: PublicAppStatusResult.Unavailable? = null
) {
    val context = LocalContext.current
    val whatsappStatus = remember(settings) { MaintenancePolicy.evaluateWhatsAppConfig(settings) }
    var intentError by remember(whatsappStatus.uriString) { mutableStateOf<String?>(null) }
    val presentation = remember(settings, statusUnavailable, unavailableInfo) {
        resolveStatusPresentation(settings, statusUnavailable, unavailableInfo)
    }
    val estimatedReturn = if (settings?.maintenanceEnabled == true) {
        settings.maintenanceEstimatedReturn.trim()
    } else {
        ""
    }
    val officialContact = if (settings?.maintenanceEnabled == true) {
        settings.officialContactInfo.trim()
    } else {
        ""
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NavyPrimary),
        border = BorderStroke(1.5.dp, presentation.borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(
                        Brush.horizontalGradient(listOf(presentation.badgeColor, GoldAccent, presentation.badgeColor)),
                        shape = RoundedCornerShape(50)
                    )
            )

            OfficialCrestBadge(sizeDp = if (isPreview) 62 else 86)

            Text(
                text = "SPORTS ATHLETIC LAMBAYEQUE",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Surface(
                color = presentation.badgeColor,
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(presentation.badgeIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                        text = presentation.badgeTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = presentation.mainMessage,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.94f),
                textAlign = TextAlign.Center
            )

            if (estimatedReturn.isNotBlank()) {
                Surface(
                    color = NavyContainer,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null, tint = GoldAccent)
                        Column {
                            Text("Regreso estimado", style = MaterialTheme.typography.labelSmall, color = GoldAccent)
                            Text(estimatedReturn, style = MaterialTheme.typography.bodyMedium, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (officialContact.isNotBlank()) {
                Surface(
                    color = SportCharcoal.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = Color.White.copy(alpha = 0.85f))
                        Column {
                            Text("Contacto oficial de la academia", style = MaterialTheme.typography.labelSmall, color = GoldAccent)
                            Text(officialContact, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusDetailRow(
                    title = "Estado del servicio",
                    value = presentation.serviceStatusLabel,
                    tag = "status_row_service"
                )
                StatusDetailRow(
                    title = "Estado de inscripciones",
                    value = presentation.enrollmentStatusLabel,
                    tag = "status_row_enrollments"
                )
                StatusDetailRow(
                    title = "Canal oficial de WhatsApp",
                    value = presentation.whatsappStatusLabel,
                    tag = "status_row_whatsapp"
                )
            }

            if (!presentation.technicalDetail.isNullOrBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("service_verification_code")
                ) {
                    Text(
                        text = presentation.technicalDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            if (presentation.showWhatsAppCta && whatsappStatus.uriString != null) {
                Button(
                    onClick = {
                        if (!isPreview) {
                            intentError = null
                            ExternalIntentHelper.openWhatsApp(
                                context = context,
                                uriString = whatsappStatus.uriString,
                                onError = { err -> intentError = err }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WhatsAppGreen,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag(if (isPreview) "preview_whatsapp_button" else "maintenance_whatsapp_button")
                ) {
                    Icon(Icons.Default.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "INSCRIBIRME POR WHATSAPP",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Text(
                    text = "Atención oficial WhatsApp: ${whatsappStatus.displayPhone}",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldAccent,
                    textAlign = TextAlign.Center
                )
                if (!intentError.isNullOrBlank()) {
                    Surface(
                        color = StatusCancelledBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("maintenance_intent_error")
                    ) {
                        Text(
                            text = intentError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusCancelledFg,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            } else if (isPreview && !whatsappStatus.isConfigured) {
                Surface(
                    color = SportCharcoal,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Configura un número oficial de WhatsApp arriba para habilitar el botón de inscripción.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Text(
                text = PublicCatalog.VENUE_NAME,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun StatusDetailRow(
    title: String,
    value: String,
    tag: String
) {
    Surface(
        color = SportCharcoal.copy(alpha = 0.88f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth().testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = GoldAccent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.9f)
            )
        }
    }
}
