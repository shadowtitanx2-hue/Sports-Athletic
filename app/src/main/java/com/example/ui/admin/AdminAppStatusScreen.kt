package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppSettingsReadState
import com.example.model.AcademySettings
import com.example.model.AuditLogEntry
import com.example.model.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MaintenanceContentCard
import com.example.ui.components.StatusBadge
import com.example.ui.publicsite.rememberPrefersReducedMotion
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.AppStatusDraft
import com.example.util.LimaTime
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminAppStatusScreen(vm: AcademySessionViewModel) {
    val settingsState by vm.appSettingsState.collectAsStateWithLifecycle()
    val readState by vm.appSettingsReadState.collectAsStateWithLifecycle()
    val auditLogsState by vm.auditLogsState.collectAsStateWithLifecycle()
    val draft by vm.appStatusDraft.collectAsStateWithLifecycle()

    val settingsErrorMessage = (settingsState as? UiState.Error)?.message
        ?: (readState as? AppSettingsReadState.Unavailable)?.userMessage
    val settingsDocMissing = (settingsState is UiState.Success && (settingsState as UiState.Success).data == null) ||
        readState is AppSettingsReadState.DocumentMissing
    val persisted = (readState as? AppSettingsReadState.Verified)?.settings
        ?: (settingsState as? UiState.Success)?.data
        ?: AcademySettings()
    val logs = (auditLogsState as? UiState.Success)?.data ?: emptyList()
    val statusLogs = remember(logs) {
        logs.filter { it.entityType == "appSettings" }
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
    }

    AdminAppStatusContent(
        persisted = persisted,
        draft = draft,
        statusLogs = statusLogs,
        isSuperAdmin = vm.isSuperAdmin,
        settingsErrorMessage = settingsErrorMessage,
        settingsDocMissing = settingsDocMissing,
        readState = readState,
        onRetryLoadSettings = { vm.retryAppSettings() },
        onInitializeSafeDefaults = { vm.initializeAppSettingsIfMissing() },
        onDraftChange = { transform -> vm.updateAppStatusDraft(transform) },
        onDiscardDraft = { vm.discardAppStatusDraft() },
        onSaveSettings = { vm.saveAppSettings(it) },
        onValidationError = { vm.reportActionMessage(it) }
    )
}

@Composable
fun AdminAppStatusContent(
    persisted: AcademySettings,
    draft: AppStatusDraft,
    statusLogs: List<AuditLogEntry>,
    isSuperAdmin: Boolean = false,
    settingsErrorMessage: String? = null,
    settingsDocMissing: Boolean = false,
    readState: AppSettingsReadState? = null,
    onRetryLoadSettings: () -> Unit = {},
    onInitializeSafeDefaults: () -> Unit = {},
    onDraftChange: ((AppStatusDraft) -> AppStatusDraft) -> Unit,
    onDiscardDraft: () -> Unit,
    onSaveSettings: (AcademySettings) -> Unit,
    onValidationError: (String) -> Unit
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var showConfirmModal by remember { mutableStateOf(false) }

    val unavailableState = readState as? AppSettingsReadState.Unavailable
    val isSensitiveUnverified = !settingsErrorMessage.isNullOrBlank() || unavailableState != null
    val draftSettings = remember(persisted, draft) { draft.toAcademySettings(persisted) }
    val whatsappValidation = remember(draft.whatsappNumber) {
        MaintenancePolicy.validateWhatsAppInput(draft.whatsappNumber)
    }
    val whatsappStatus = remember(draftSettings) { MaintenancePolicy.evaluateWhatsAppConfig(draftSettings) }
    val maintenanceStateChanged = draft.maintenanceEnabled != persisted.maintenanceEnabled
    val hasInvalidNonBlankWhatsapp = !whatsappValidation.isEmpty && !whatsappValidation.isValid

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("app_status_lazy_column"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            AdminDarkBannerHeader(
                eyebrow = "Control de disponibilidad y mantenimiento",
                title = "Estado de la aplicación",
                subtitle = "Solo administradores autorizados pueden activar el modo mantenimiento. El panel administrativo permanece siempre accesible.",
                badgeLabel = when {
                    isSensitiveUnverified -> "NO VERIFICABLE"
                    persisted.maintenanceEnabled -> "MANTENIMIENTO ACTIVO"
                    else -> "EN LÍNEA"
                },
                badgeColor = when {
                    isSensitiveUnverified -> Color(0xFFD97706)
                    persisted.maintenanceEnabled -> SportRed
                    else -> Color(0xFF22C55E)
                },
                footerContent = {
                    val lastAudit = statusLogs.firstOrNull()
                    Text(
                        text = when {
                            isSensitiveUnverified ->
                                "Configuración privada (Categoría B) no verificable; no se muestran datos inventados ni se permiten cambios hasta restablecer la lectura."
                            persisted.maintenanceUpdatedAt != null ->
                                "Última actualización: ${LimaTime.formatTimestampPe(persisted.maintenanceUpdatedAt)} · ${persisted.maintenanceUpdatedByName.ifBlank { lastAudit?.actorEmail ?: "Administrador" }}"
                            else ->
                                "Aún no se ha guardado configuración de mantenimiento."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            )
        }

        if (isSensitiveUnverified) {
            item {
                Surface(
                    color = StatusCancelledBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StatusCancelledFg.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("admin_app_status_error_banner")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Configuración institucional no verificable en appSettings/main",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusCancelledFg
                        )
                        Text(
                            settingsErrorMessage ?: unavailableState?.userMessage
                                ?: "No se pudo verificar la configuración institucional desde Firestore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusCancelledFg
                        )
                        if (unavailableState != null) {
                            Text(
                                "Diagnóstico: código=${unavailableState.errorCode}, appCheck=${unavailableState.appCheckStatus}, authVerificado=${unavailableState.authVerified}, uidCoincide=${unavailableState.uidMatched}.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusCancelledFg.copy(alpha = 0.85f)
                            )
                            val publicCfg = unavailableState.publicConfig
                            if (unavailableState.remoteConfigAvailable && publicCfg != null) {
                                Surface(
                                    color = StatusInProgressBg,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("admin_remote_config_public_card")
                                ) {
                                    Text(
                                        "Categoría A (Remote Config público activo): mantenimiento=${if (publicCfg.maintenanceEnabled) "ACTIVO" else "INACTIVO"}, WhatsApp público=${publicCfg.whatsappNumber.ifBlank { "sin definir" }}. Los ajustes privados (Categoría B) siguen bloqueados.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusInProgressFg,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = onRetryLoadSettings,
                            modifier = Modifier.testTag("admin_app_status_retry_button")
                        ) {
                            Text("Reintentar lectura")
                        }
                    }
                }
            }
        } else if (settingsDocMissing) {
            item {
                Surface(
                    color = StatusInProgressBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth().testTag("admin_app_status_missing_banner")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Documento institucional appSettings/main pendiente en Firestore",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusInProgressFg
                        )
                        Text(
                            "Estado remoto: No creado en Firestore.\nEstado local: VALORES SEGUROS ACTIVOS (Mantenimiento desactivado, Portal de Padres e Izipay desactivados, WhatsApp sin número inventado). La aplicación no está bloqueada.\nSin backend confiable activo (ENABLE_BACKEND_CALLABLES=${com.example.security.CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES}), se requiere inicialización administrativa manual para crear el documento remoto.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusInProgressFg
                        )
                        Button(
                            onClick = onInitializeSafeDefaults,
                            modifier = Modifier.testTag("init_app_settings_button")
                        ) {
                            Text("Inicializar appSettings/main en Firestore", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (isSuperAdmin) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().testTag("super_admin_feature_flags_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Gobernanza de Banderas y Módulos",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            StatusBadge("SUPER_ADMIN", StatusScheduledBg, StatusScheduledFg)
                        }
                        Text(
                            "Estado de solo lectura de las protecciones críticas de compilación y configuración remota:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val flagRows = listOf(
                            "PARENT_PORTAL_ENABLED (build)" to com.example.security.FeatureFlags.PARENT_PORTAL_ENABLED,
                            "parentPortalEnabled (remoto)" to (!isSensitiveUnverified && persisted.parentPortalEnabled),
                            "IZIPAY_LIVE_ENABLED (build)" to com.example.security.FeatureFlags.IZIPAY_LIVE_ENABLED,
                            "AI_VIDEO_ANALYSIS_ENABLED (build)" to com.example.security.FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED,
                            "ANDROID_RECORDING_WIDGET_ENABLED (build)" to com.example.security.FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED,
                            "ADVANCED_RANKINGS_ENABLED (build)" to com.example.security.FeatureFlags.ADVANCED_RANKINGS_ENABLED,
                            "ENABLE_BACKEND_CALLABLES (build)" to com.example.security.CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES,
                            "SPORTS TOPS visible alumnos" to (!isSensitiveUnverified && persisted.sportsTopsVisibleToStudents),
                            "Modo mantenimiento activo" to (!isSensitiveUnverified && persisted.maintenanceEnabled)
                        )
                        flagRows.forEach { (label, enabled) ->
                            val unverifiedRemoteRow = isSensitiveUnverified && !label.contains("(build)")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                StatusBadge(
                                    when {
                                        unverifiedRemoteRow -> "NO VERIFICABLE"
                                        enabled -> "ACTIVO"
                                        else -> "DESACTIVADO"
                                    },
                                    if (enabled && !unverifiedRemoteRow) StatusInProgressBg else StatusModifiedBg,
                                    if (enabled && !unverifiedRemoteRow) StatusInProgressFg else StatusModifiedFg
                                )
                            }
                        }
                        HorizontalDivider()
                        Text(
                            "Seguridad: ninguna pantalla de usuario regular permite elevación de privilegios ni modificación de banderas de compilación.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (draft.dirty) {
            item {
                Surface(
                    color = StatusInProgressBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StatusInProgressFg.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("app_status_unsaved_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Tienes cambios sin guardar. Las actualizaciones remotas no sobrescribirán tu borrador.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusInProgressFg,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDiscardDraft,
                            modifier = Modifier.testTag("discard_app_status_draft_button")
                        ) {
                            Text("Descartar cambios", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Administrative warning when no official WhatsApp phone is configured
        if (!isSensitiveUnverified && !whatsappStatus.isConfigured) {
            item {
                Surface(
                    color = StatusModifiedBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StatusModifiedFg.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("whatsapp_unconfigured_warning")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = StatusModifiedFg)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Aviso administrativo: Número de WhatsApp no configurado",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = StatusModifiedFg
                            )
                            Text(
                                "Mientras no ingreses un número oficial válido (9XXXXXXXX en Perú o +código país de 8 a 15 dígitos), no se generará enlace de inscripción por WhatsApp.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusModifiedFg
                            )
                        }
                    }
                }
            }
        }

        // Maintenance Toggle & Message Editor
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, if (draft.maintenanceEnabled) SportRed.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                            Icon(
                                if (draft.maintenanceEnabled) Icons.Default.Build else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (draft.maintenanceEnabled) SportRed else Color(0xFF16A34A)
                            )
                            Column {
                                Text("Modo Mantenimiento", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    if (draft.maintenanceEnabled) "Activo: bloquea portal público, alumnos e inscripciones en la app."
                                    else "Inactivo: aplicación operativa para todos los usuarios.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = draft.maintenanceEnabled,
                            enabled = !isSensitiveUnverified,
                            onCheckedChange = { enabled ->
                                onDraftChange { it.applyUserEdit(maintenanceEnabled = enabled) }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = SportRed),
                            modifier = Modifier.testTag("maintenance_mode_switch")
                        )
                    }

                    HorizontalDivider()

                    OutlinedTextField(
                        value = draft.maintenanceMessage,
                        onValueChange = { value ->
                            onDraftChange { it.applyUserEdit(maintenanceMessage = value) }
                        },
                        label = { Text("Mensaje personalizado para visitantes y alumnos") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("maintenance_message_input")
                    )

                    OutlinedTextField(
                        value = draft.maintenanceEstimatedReturn,
                        onValueChange = { value ->
                            onDraftChange { it.applyUserEdit(maintenanceEstimatedReturn = value) }
                        },
                        label = { Text("Fecha / hora estimada de regreso (opcional)") },
                        placeholder = { Text("Ej. Hoy a las 8:00 p. m. / 16 de diciembre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("maintenance_return_input")
                    )

                    OutlinedTextField(
                        value = draft.officialContactInfo,
                        onValueChange = { value ->
                            onDraftChange { it.applyUserEdit(officialContactInfo = value) }
                        },
                        label = { Text("Información de contacto oficial de la academia (opcional)") },
                        placeholder = { Text("Ej. Coliseo Juan Fanning García · secretaría@...") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("maintenance_contact_input")
                    )
                }
            }
        }

        // WhatsApp Enrollment Configurator
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Call, contentDescription = null, tint = Color(0xFF16A34A))
                        Text("Inscripciones por WhatsApp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Cuando el mantenimiento esté activo, las inscripciones se redirigirán al número oficial de WhatsApp con el mensaje inicial configurado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draft.whatsappNumber,
                        onValueChange = { value ->
                            onDraftChange { it.applyUserEdit(whatsappNumber = value) }
                        },
                        label = { Text("Número oficial de WhatsApp (solo dígitos o +código país)") },
                        placeholder = { Text("Ej. 934349867 o +51 934 349 867") },
                        isError = hasInvalidNonBlankWhatsapp,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("whatsapp_number_input")
                    )
                    if (hasInvalidNonBlankWhatsapp) {
                        Text(
                            text = whatsappValidation.errorMessage
                                ?: "Ingresa un número válido de entre 8 y 15 dígitos.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusCancelledFg,
                            modifier = Modifier.testTag("whatsapp_validation_error")
                        )
                    } else if (whatsappStatus.uriString != null) {
                        Surface(color = StatusInProgressBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Enlace generado: ${whatsappStatus.uriString}",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusInProgressFg,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draft.whatsappInitialMessage,
                        onValueChange = { value ->
                            onDraftChange { it.applyUserEdit(whatsappInitialMessage = value) }
                        },
                        label = { Text("Mensaje inicial predeterminado de WhatsApp") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("whatsapp_message_input")
                    )
                    TextButton(
                        onClick = {
                            onDraftChange {
                                it.applyUserEdit(whatsappInitialMessage = MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE)
                            }
                        }
                    ) {
                        Text("Restaurar mensaje recomendado")
                    }
                }
            }
        }

        // Save Action Button
        item {
            Button(
                enabled = !isSensitiveUnverified,
                onClick = {
                    if (hasInvalidNonBlankWhatsapp) {
                        onValidationError(
                            whatsappValidation.errorMessage
                                ?: "Corrige el número de WhatsApp antes de guardar."
                        )
                    } else if (maintenanceStateChanged) {
                        showConfirmModal = true
                    } else {
                        onSaveSettings(draftSettings)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (draft.maintenanceEnabled) SportRed else NavyPrimary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_app_status_button")
            ) {
                Icon(Icons.Default.Save, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        isSensitiveUnverified -> "Lectura requerida antes de guardar cambios"
                        !persisted.maintenanceEnabled && draft.maintenanceEnabled -> "Activar Modo Mantenimiento y Guardar"
                        persisted.maintenanceEnabled && !draft.maintenanceEnabled -> "Desactivar Mantenimiento y Restaurar App"
                        else -> "Guardar Configuración de Estado"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Live Preview Section
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Visibility, contentDescription = null, tint = SportRed)
                    Text("Vista previa (Visitantes y Alumnos)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                MaintenanceContentCard(
                    settings = draftSettings,
                    isPreview = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Audit Trail for App Status Changes
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.History, contentDescription = null, tint = GoldAccent)
                Text("Auditoría de Cambios de Estado (${statusLogs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        if (statusLogs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Sin cambios registrados",
                    subtitle = "Cada activación, desactivación o edición quedará auditada aquí."
                )
            }
        } else {
            items(statusLogs.take(15), key = { it.id }) { log ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(log.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            StatusBadge(log.outcome, StatusScheduledBg, StatusScheduledFg)
                        }
                        if (log.newSummary.isNotBlank()) {
                            Text(log.newSummary, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "${log.actorEmail.ifBlank { log.actorUid }} · ${LimaTime.formatTimestampPe(log.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showConfirmModal) {
        AdminAnimatedModal(
            onDismiss = { showConfirmModal = false },
            reducedMotion = reducedMotion
        ) {
            Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (draft.maintenanceEnabled) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (draft.maintenanceEnabled) SportRed else Color(0xFF16A34A)
                    )
                    Text(
                        text = if (draft.maintenanceEnabled) "Confirmar activación de mantenimiento" else "Restaurar acceso normal",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (draft.maintenanceEnabled) {
                        "Al activar el modo mantenimiento, los visitantes, invitados, alumnos y profesores verán la pantalla de mantenimiento y se bloquearán las inscripciones dentro de la app. Tu panel administrativo seguirá funcionando."
                    } else {
                        "Al desactivar el mantenimiento, todos los portales e inscripciones volverán a operar normalmente."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (draft.maintenanceEnabled && !whatsappStatus.isConfigured) {
                    Surface(color = StatusCancelledBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Nota: No has configurado un número oficial de WhatsApp. Puedes activarlo igualmente o cancelarlo para ingresarlo ahora.",
                            color = StatusCancelledFg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showConfirmModal = false },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            showConfirmModal = false
                            if (hasInvalidNonBlankWhatsapp) {
                                onValidationError(
                                    whatsappValidation.errorMessage
                                        ?: "Corrige el número de WhatsApp antes de guardar."
                                )
                            } else {
                                onSaveSettings(draftSettings)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (draft.maintenanceEnabled) SportRed else NavyPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("confirm_maintenance_toggle_button")
                    ) {
                        Text("Confirmar", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
