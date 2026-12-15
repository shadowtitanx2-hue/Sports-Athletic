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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Schedule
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.AcademySettings
import com.example.model.PublicCatalog
import com.example.ui.publicsite.PublicMotionSpec
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyContainer
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportBlack
import com.example.ui.theme.SportCharcoal
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.util.ExternalIntentHelper
import com.example.util.MaintenancePolicy

private val WhatsAppGreen = Color(0xFF16A34A)

@Composable
fun MaintenanceScreen(
    settings: AcademySettings?,
    isSignedInNonAdmin: Boolean,
    onAdminLoginClick: () -> Unit,
    onSignOutClick: () -> Unit
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var visible by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { visible = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(SportBlack, NavyDeep, SportCharcoal)
                )
            )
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
                    modifier = Modifier.fillMaxWidth()
                )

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

@Composable
fun MaintenanceContentCard(
    settings: AcademySettings?,
    isPreview: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val whatsappStatus = remember(settings) { MaintenancePolicy.evaluateWhatsAppConfig(settings) }
    var intentError by remember(whatsappStatus.uriString) { mutableStateOf<String?>(null) }
    val displayMessage = settings?.maintenanceMessage?.trim().orEmpty()
        .ifBlank { MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE }
    val estimatedReturn = settings?.maintenanceEstimatedReturn?.trim().orEmpty()
    val officialContact = settings?.officialContactInfo?.trim().orEmpty()

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = NavyPrimary),
        border = BorderStroke(1.5.dp, SportRed.copy(alpha = 0.85f)),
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
                        Brush.horizontalGradient(listOf(SportRed, GoldAccent, SportRed)),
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
                color = SportRed,
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Build, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                        text = "APLICACIÓN EN MANTENIMIENTO",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = displayMessage,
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

            Text(
                text = "Las inscripciones dentro de la aplicación se encuentran temporalmente deshabilitadas.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center
            )

            if (whatsappStatus.isConfigured && whatsappStatus.uriString != null) {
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
            } else {
                Surface(
                    color = SportCharcoal,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isPreview) {
                            "Configura un número oficial de WhatsApp arriba para habilitar el botón de inscripción."
                        } else {
                            "El canal oficial de WhatsApp para inscripciones aún no ha sido configurado por administración."
                        },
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
