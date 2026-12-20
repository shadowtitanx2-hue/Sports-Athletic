package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.LocalPreferencesStore
import com.example.data.LocalPushDiagnosticsSnapshot
import com.example.model.AcademySettings
import com.example.model.NotificationCategory
import com.example.model.NotificationDispatchLog
import com.example.model.NotificationPreference
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.notifications.FcmNotificationManager
import com.example.security.CloudFunctionsConfig
import com.example.security.FeatureFlags
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.SportOutline
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusErrorFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.util.LimaTime
import com.example.util.NetworkConnectivityMonitor
import kotlinx.coroutines.launch

/**
 * Pure diagnostic state evaluator distinguishing category muting, OS permission denial,
 * missing FCM token, offline connectivity, and backend callable availability.
 */
data class PushDeliveryReadinessSummary(
    val title: String,
    val detail: String,
    val isReady: Boolean,
    val isWarning: Boolean
)

fun evaluatePushReadiness(
    allowPush: Boolean,
    hasOsPermission: Boolean,
    isOnline: Boolean,
    localDiagnostics: LocalPushDiagnosticsSnapshot,
    mutedCategoriesCount: Int
): PushDeliveryReadinessSummary {
    return when {
        !isOnline -> PushDeliveryReadinessSummary(
            title = "Sin conexión a internet",
            detail = "El dispositivo está sin red. Las notificaciones remotas llegarán cuando vuelva la conexión.",
            isReady = false,
            isWarning = true
        )
        !allowPush -> PushDeliveryReadinessSummary(
            title = "Push desactivado en tu perfil",
            detail = "Activaste el silencio de notificaciones push para esta cuenta. Los avisos obligatorios se seguirán mostrando dentro de la app.",
            isReady = false,
            isWarning = false
        )
        !hasOsPermission -> PushDeliveryReadinessSummary(
            title = "Permiso de Android denegado",
            detail = "Android bloquea las notificaciones de esta app. Habilítalas manualmente en Ajustes del sistema para recibir alertas en la bandeja.",
            isReady = false,
            isWarning = true
        )
        localDiagnostics.tokenStatus in setOf("MISSING_TOKEN", "SYNC_ERROR", "TOKEN_PENDING", "TOKEN_OBTAINED") -> PushDeliveryReadinessSummary(
            title = "Token FCM pendiente u obtenido",
            detail = "El token de Firebase Cloud Messaging está pendiente de confirmación o registro remoto (${localDiagnostics.tokenStatus}).",
            isReady = false,
            isWarning = true
        )
        localDiagnostics.tokenStatus in setOf("NETWORK_ERROR", "FIRESTORE_PERMISSION_DENIED", "APP_CHECK_REJECTED", "CONFIGURATION_ERROR") -> PushDeliveryReadinessSummary(
            title = "Error de registro FCM (${localDiagnostics.tokenStatus})",
            detail = "No se pudo completar el registro del dispositivo debido a un error de red, App Check o permisos.",
            isReady = false,
            isWarning = true
        )
        localDiagnostics.tokenStatus == "UNREGISTERED" || localDiagnostics.tokenStatus == "UNBOUND" -> PushDeliveryReadinessSummary(
            title = "Dispositivo aún no sincronizado",
            detail = "Guarda tus preferencias para vincular este dispositivo a tu cuenta activa.",
            isReady = false,
            isWarning = false
        )
        else -> {
            val mutedNote = if (mutedCategoriesCount > 0) {
                " ($mutedCategoriesCount categoría(s) silenciada(s) en este dispositivo)."
            } else {
                "."
            }
            val remoteNote = if (!CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES) {
                " Nota: el despacho remoto automático requiere habilitar Cloud Functions en Firebase Blaze."
            } else {
                ""
            }
            PushDeliveryReadinessSummary(
                title = "Dispositivo listo para notificaciones nativas",
                detail = "Permiso Android concedido y token FCM registrado (${localDiagnostics.tokenMasked.ifBlank { "activo" }})$mutedNote$remoteNote",
                isReady = true,
                isWarning = false
            )
        }
    }
}

private val PREFERENCE_CATEGORIES = listOf(
    NotificationCategory.ADMINISTRATIVE to "Avisos institucionales",
    NotificationCategory.TRAININGS to "Entrenamientos y cambios",
    NotificationCategory.TOURNAMENTS to "Torneos y competencias",
    NotificationCategory.CALL_UPS to "Convocatorias y alineaciones",
    NotificationCategory.VIDEOS to "SPORTS TV",
    NotificationCategory.EVENT to "Eventos y calendario"
)

@Composable
fun NotificationPreferencesSection(
    prefs: NotificationPreference,
    settings: AcademySettings,
    onSavePreferences: (allowInternal: Boolean, allowPush: Boolean, allowEmail: Boolean) -> Unit,
    pushSwitchTestTag: String = "push_opt_in_switch"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localStore = remember(context) { LocalPreferencesStore(context) }
    val mutedCategories by localStore.mutedNotificationCategories.collectAsStateWithLifecycle(initialValue = emptySet())
    val localDiag by localStore.localPushDiagnostics.collectAsStateWithLifecycle(initialValue = LocalPushDiagnosticsSnapshot())
    val connectivityMonitor = remember(context) { NetworkConnectivityMonitor(context) }
    val connectivity by remember(connectivityMonitor) { connectivityMonitor.observe() }
        .collectAsStateWithLifecycle(initialValue = connectivityMonitor.currentSnapshot())

    var allowInternal by remember(prefs) { mutableStateOf(prefs.allowNormalInternal) }
    var allowPush by remember(prefs) { mutableStateOf(prefs.allowPush) }
    var allowEmail by remember(prefs) { mutableStateOf(prefs.allowEmail) }
    var hasOsPermission by remember { mutableStateOf(FcmNotificationManager.hasPostNotificationsPermission(context)) }
    var showPermissionRationale by remember { mutableStateOf(false) }

    val pushPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasOsPermission = granted
        allowPush = granted
        scope.launch { localStore.markNotificationPermissionAsked() }
    }

    val readiness = remember(allowPush, hasOsPermission, connectivity.isOnline, localDiag, mutedCategories.size) {
        evaluatePushReadiness(
            allowPush = allowPush,
            hasOsPermission = hasOsPermission,
            isOnline = connectivity.isOnline,
            localDiagnostics = localDiag,
            mutedCategoriesCount = mutedCategories.size
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag("notification_preferences_card"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SportOutline)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (readiness.isReady) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                    contentDescription = null,
                    tint = if (readiness.isReady) GoldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Preferencias de Notificación", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(
                "Configura cómo recibes avisos en este dispositivo. Los comunicados obligatorios siempre se muestran dentro de la app por seguridad.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                color = when {
                    readiness.isReady -> StatusInProgressBg
                    readiness.isWarning -> StatusErrorBg
                    else -> StatusModifiedBg
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("push_readiness_banner")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = when {
                            readiness.isReady -> Icons.Default.CheckCircle
                            readiness.isWarning -> Icons.Default.Warning
                            else -> Icons.Default.Info
                        },
                        contentDescription = null,
                        tint = when {
                            readiness.isReady -> StatusInProgressFg
                            readiness.isWarning -> StatusErrorFg
                            else -> StatusModifiedFg
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            readiness.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                readiness.isReady -> StatusInProgressFg
                                readiness.isWarning -> StatusErrorFg
                                else -> StatusModifiedFg
                            }
                        )
                        Text(
                            readiness.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                readiness.isReady -> StatusInProgressFg
                                readiness.isWarning -> StatusErrorFg
                                else -> StatusModifiedFg
                            }
                        )
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasOsPermission) {
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            data = Uri.parse("package:${context.packageName}")
                        }
                        val canOpen = intent.resolveActivity(context.packageManager) != null
                        if (canOpen) {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                            )
                        } else {
                            showPermissionRationale = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_os_notif_settings_button")
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Abrir ajustes de notificaciones de Android")
                }
            }

            if (showPermissionRationale) {
                Surface(color = StatusModifiedBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Las notificaciones nativas te permiten enterarte de comunicados urgentes, cambios de entrenamiento y convocatorias incluso con la app en segundo plano.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusModifiedFg
                        )
                        Button(
                            onClick = {
                                showPermissionRationale = false
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    pushPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Permitir notificaciones") }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Avisos internos normales", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Alertas en la bandeja interna de la app", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = allowInternal, onCheckedChange = { allowInternal = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Notificaciones Push nativas (FCM)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (settings.pushConfigured) "Activas en bandeja y pantalla bloqueada protegida"
                        else "Preferencia guardada; envío remoto requiere Cloud Functions/Blaze",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = allowPush,
                    onCheckedChange = { checked ->
                        if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasOsPermission) {
                            showPermissionRationale = true
                            return@Switch
                        }
                        allowPush = checked
                    },
                    modifier = Modifier.testTag(pushSwitchTestTag)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Avisos por correo electrónico", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    if (!settings.emailConfigured) {
                        Text("Requiere servicio SMTP/Cloud Functions", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(checked = allowEmail, enabled = settings.emailConfigured, onCheckedChange = { allowEmail = it })
            }

            HorizontalDivider()
            Text("Categorías en este dispositivo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "Activa o silencia categorías no obligatorias. Los menores y montos nunca se muestran detallados en pantalla bloqueada.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            PREFERENCE_CATEGORIES.forEach { (cat, label) ->
                val enabled = cat.name !in mutedCategories
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { scope.launch { localStore.toggleMutedNotificationCategory(cat.name) } },
                        modifier = Modifier.testTag("notif_pref_cat_${cat.name.lowercase()}")
                    )
                }
            }

            Button(
                onClick = { onSavePreferences(allowInternal, allowPush, allowEmail) },
                colors = ButtonDefaults.buttonColors(containerColor = GoldAccent, contentColor = NavyDeep),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_notification_preferences_button")
            ) {
                Text("Guardar Preferencias", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun AdminPushDiagnosticsSection(
    users: List<UserAccount>,
    dispatchLogs: List<NotificationDispatchLog>,
    parentPortalEnabled: Boolean = FeatureFlags.PARENT_PORTAL_ENABLED
) {
    val context = LocalContext.current
    val localStore = remember(context) { LocalPreferencesStore(context) }
    val localDiag by localStore.localPushDiagnostics.collectAsStateWithLifecycle(initialValue = LocalPushDiagnosticsSnapshot())

    val eligibleUsers = remember(users, parentPortalEnabled) {
        users.count { u ->
            u.status == "ACTIVE" &&
                u.parsedRole != UserRole.GUEST &&
                (u.parsedRole != UserRole.PARENT || parentPortalEnabled)
        }
    }
    val excludedUsers = remember(users, eligibleUsers) { (users.size - eligibleUsers).coerceAtLeast(0) }
    val acceptedTotal = remember(dispatchLogs) {
        dispatchLogs.sumOf { maxOf(it.acceptedByFcm, it.sentCount) }
    }
    val invalidTokensTotal = remember(dispatchLogs) { dispatchLogs.sumOf { it.invalidTokenCount } }
    val failedLogs = remember(dispatchLogs) { dispatchLogs.count { it.status == "FAILED" || it.failedCount > 0L } }
    val latestDispatchLabel = remember(dispatchLogs) {
        dispatchLogs.maxByOrNull { it.createdAt?.seconds ?: 0L }
            ?.createdAt?.let { LimaTime.formatTimestampPe(it) }
            ?: "Sin registros remotos"
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag("admin_push_diagnostics_card"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.55f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Diagnóstico Push Nativo (FCM)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Estado operativo sin exponer tokens ni credenciales. " +
                    "Diferencia explícita: «Aceptado por FCM» no garantiza recepción física en el dispositivo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Usuarios elegibles (activos)", style = MaterialTheme.typography.bodySmall)
                Text("$eligibleUsers (excluidos: $excludedUsers)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Distribuciones registradas", style = MaterialTheme.typography.bodySmall)
                Text("${dispatchLogs.size}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Envíos aceptados por FCM", style = MaterialTheme.typography.bodySmall)
                Text("$acceptedTotal", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Tokens inválidos / errores", style = MaterialTheme.typography.bodySmall)
                Text("$invalidTokensTotal inv. · $failedLogs err.", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Última actividad remota", style = MaterialTheme.typography.bodySmall)
                Text(latestDispatchLabel, style = MaterialTheme.typography.labelMedium)
            }
            HorizontalDivider()
            Text("Este dispositivo (contadores locales)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Estado del token", style = MaterialTheme.typography.bodySmall)
                Text("${localDiag.tokenStatus} ${localDiag.tokenMasked}".trim(), style = MaterialTheme.typography.labelMedium)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Recibidas / Mostradas / Abiertas", style = MaterialTheme.typography.bodySmall)
                Text("${localDiag.receivedCount} / ${localDiag.displayedCount} / ${localDiag.openedCount}", style = MaterialTheme.typography.labelLarge)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Duplicadas suprimidas", style = MaterialTheme.typography.bodySmall)
                Text("${localDiag.dedupedCount}", style = MaterialTheme.typography.labelMedium)
            }
            if (!CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES) {
                Surface(color = StatusModifiedBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Cloud Functions remotas preparadas pero no desplegadas (plan Spark / bandera desactivada). " +
                            "El envío masivo push real requiere plan Blaze y despliegue backend.",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusModifiedFg,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}
