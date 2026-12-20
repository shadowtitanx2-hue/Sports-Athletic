package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AcademySettings
import com.example.model.UiState
import com.example.security.CloudFunctionsConfig
import com.example.security.IzipayBackOfficeDraft
import com.example.security.IzipayConfigStatusSummary
import com.example.security.IzipayConfigValidator
import com.example.security.IzipayCredentialsStatus
import com.example.security.IzipayEnvironmentMode
import com.example.security.currentUserReauthProviderMode
import com.example.security.reauthenticateWithEmailPassword
import com.example.security.reauthenticateWithGoogle
import com.example.ui.components.StatusBadge
import com.example.ui.theme.GoldContainer
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.SportRed
import com.example.ui.theme.StatusCancelledBg
import com.example.ui.theme.StatusCancelledFg
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusModifiedBg
import com.example.ui.theme.StatusModifiedFg
import com.example.viewmodel.AcademySessionViewModel
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun AdminIzipayBackOfficeSection(
    vm: AcademySessionViewModel,
    settings: AcademySettings
) {
    if (!vm.currentUser.parsedRole.isAdminAccess) return

    val statusState by vm.expansion.izipayConfigStatusState.collectAsStateWithLifecycle()
    val saving by vm.expansion.izipaySaving.collectAsStateWithLifecycle()
    val feedback by vm.expansion.izipayConfigFeedback.collectAsStateWithLifecycle()
    val summary = (statusState as? UiState.Success)?.data

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isEditing by remember { mutableStateOf(false) }
    var draft by remember(summary, settings.izipayMerchantId, settings.izipayEnvironment, settings.izipayEnabled, settings.izipayEndpoint) {
        mutableStateOf(
            IzipayConfigValidator.fromStatusSummary(
                summary = summary,
                fallbackShopId = settings.izipayMerchantId,
                fallbackEnvRaw = settings.izipayEnvironment,
                fallbackEnabled = settings.izipayEnabled,
                fallbackEndpoint = settings.izipayEndpoint
            )
        )
    }

    val effectiveSummary = summary ?: IzipayConfigStatusSummary(
        shopId = settings.izipayMerchantId,
        activeEnvironment = IzipayEnvironmentMode.fromRaw(settings.izipayEnvironment).name,
        enabled = settings.izipayEnabled,
        apiEndpoint = settings.izipayEndpoint,
        testPublicKey = if (IzipayEnvironmentMode.fromRaw(settings.izipayEnvironment) == IzipayEnvironmentMode.TEST) settings.izipayPublicKey else "",
        prodPublicKey = if (IzipayEnvironmentMode.fromRaw(settings.izipayEnvironment) == IzipayEnvironmentMode.PRODUCTION) settings.izipayPublicKey else "",
        testStatus = IzipayCredentialsStatus.PENDIENTE.name,
        prodStatus = IzipayCredentialsStatus.PENDIENTE.name,
        overallStatus = if (settings.izipayMerchantId.isNotBlank() || settings.izipayPublicKey.isNotBlank()) {
            IzipayCredentialsStatus.INCOMPLETO.name
        } else {
            IzipayCredentialsStatus.PENDIENTE.name
        }
    )

    var readOnlyEnv by remember(effectiveSummary.activeEnvironment) {
        mutableStateOf(effectiveSummary.parsedEnvironment)
    }
    var showProdConfirmDialog by remember { mutableStateOf(false) }
    var showReauthDialog by remember { mutableStateOf(false) }
    var reauthBusy by remember { mutableStateOf(false) }
    var reauthError by remember { mutableStateOf<String?>(null) }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_izipay_backoffice_card"),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!com.example.security.FeatureFlags.IZIPAY_LIVE_ENABLED) {
                Surface(
                    color = StatusModifiedBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StatusModifiedFg.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("izipay_live_disabled_banner")
                ) {
                    Text(
                        text = "Protección activa: IZIPAY_LIVE_ENABLED=false. Los cobros reales en producción, firma HMAC y webhooks IPN permanecen deshabilitados hasta activar backend seguro (Blaze / Cloud Functions).",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusModifiedFg,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CreditCard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Configuración de Izipay — Back Office Vendedor",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "MiCuentaWeb REST V4 · TEST y PRODUCCIÓN separados",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IzipayStatusPill(
                    status = effectiveSummary.parsedOverallStatus,
                    modifier = Modifier.testTag("izipay_overall_status_badge")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeEnv = if (isEditing) draft.activeEnvironment else effectiveSummary.parsedEnvironment
                Surface(
                    color = GoldContainer,
                    border = if (activeEnv == IzipayEnvironmentMode.TEST) BorderStroke(1.5.dp, NavyPrimary) else null,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (activeEnv == IzipayEnvironmentMode.TEST) "TEST · ENTORNO ACTIVO" else "TEST · En espera",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = NavyPrimary
                        )
                        Text(
                            effectiveSummary.parsedTestStatus.labelEs,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = NavyPrimary,
                            modifier = Modifier.testTag("izipay_test_status_label")
                        )
                    }
                }
                Surface(
                    color = StatusInProgressBg.copy(alpha = 0.65f),
                    border = if (activeEnv == IzipayEnvironmentMode.PRODUCTION) BorderStroke(1.5.dp, StatusInProgressFg) else null,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (activeEnv == IzipayEnvironmentMode.PRODUCTION) "PRODUCCIÓN · ACTIVO" else "PRODUCCIÓN · En espera",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = StatusInProgressFg
                        )
                        Text(
                            effectiveSummary.parsedProdStatus.labelEs,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = StatusInProgressFg,
                            modifier = Modifier.testTag("izipay_prod_status_label")
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp), tint = NavyPrimary)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES) {
                                "Almacenamiento cifrado en Cloud Functions activo. Nunca se retornan claves secretas al cliente."
                            } else {
                                "Modo seguro pre-Blaze: las claves privadas nunca se guardan en Android, SharedPreferences ni Firestore público. Cada entorno conserva sus credenciales por separado."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val modifiedActor = effectiveSummary.updatedByName.ifBlank { effectiveSummary.updatedByEmail }
                        val modifiedDate = formatAuditTimestamp(effectiveSummary)
                        if (modifiedActor.isNotBlank()) {
                            Text(
                                text = "Última modificación: $modifiedActor${if (modifiedDate.isNotBlank()) " · $modifiedDate" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("izipay_last_modified_info")
                            )
                        }
                    }
                }
            }

            if (!feedback.isNullOrBlank()) {
                Surface(
                    color = StatusModifiedBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = feedback.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusModifiedFg,
                        modifier = Modifier.padding(10.dp).testTag("izipay_feedback_banner")
                    )
                }
            }

            HorizontalDivider()

            if (!isEditing) {
                IzipayEnvironmentSelector(
                    selected = readOnlyEnv,
                    onSelect = { readOnlyEnv = it },
                    activeSavedEnv = effectiveSummary.parsedEnvironment
                )

                // READ-ONLY MASKED VIEW — exclusively displays credentials of the selected environment
                IzipayReadOnlyDetails(
                    summary = effectiveSummary,
                    selectedEnv = readOnlyEnv
                )

                Button(
                    onClick = {
                        vm.expansion.clearIzipayConfigFeedback()
                        localValidationError = null
                        draft = IzipayConfigValidator.fromStatusSummary(
                            summary = summary,
                            fallbackShopId = settings.izipayMerchantId,
                            fallbackEnvRaw = settings.izipayEnvironment,
                            fallbackEnabled = settings.izipayEnabled,
                            fallbackEndpoint = settings.izipayEndpoint
                        ).copy(activeEnvironment = readOnlyEnv)
                        isEditing = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("izipay_edit_button")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Editar credenciales (${if (readOnlyEnv == IzipayEnvironmentMode.TEST) "TEST" else "PRODUCCIÓN"})")
                }
            } else {
                // EDITABLE FORM: ONLY 2 ENVIRONMENTS, STRICTLY SEPARATED, SHOWING ONLY SELECTED ENV
                val validation = remember(draft, summary) { IzipayConfigValidator.validate(draft, summary) }

                IzipayEnvironmentSelector(
                    selected = draft.activeEnvironment,
                    onSelect = { chosen ->
                        // Switch active/visible environment without clearing or overwriting the other
                        draft = draft.copy(activeEnvironment = chosen)
                    },
                    activeSavedEnv = effectiveSummary.parsedEnvironment
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Habilitar botón de pago Izipay", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "Requiere que ${if (draft.activeEnvironment == IzipayEnvironmentMode.TEST) "TEST" else "PRODUCCIÓN"} esté CONFIGURADO",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = draft.enabled,
                        onCheckedChange = { draft = draft.copy(enabled = it) },
                        modifier = Modifier.testTag("izipay_enabled_switch")
                    )
                }

                OutlinedTextField(
                    value = draft.shopId,
                    onValueChange = { draft = draft.copy(shopId = it.filter(Char::isDigit).take(12)) },
                    label = { Text("Identificador de Tienda / Shop ID (8 dígitos)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("izipay_shop_id_input")
                )

                OutlinedTextField(
                    value = draft.apiEndpoint,
                    onValueChange = { draft = draft.copy(apiEndpoint = it) },
                    label = { Text("Endpoint REST API V4 (CreatePayment)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("izipay_api_endpoint_input")
                )

                OutlinedTextField(
                    value = draft.checkoutUrl,
                    onValueChange = { draft = draft.copy(checkoutUrl = it) },
                    label = { Text("URL Script JS Krypton V4") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("izipay_checkout_url_input")
                )

                HorizontalDivider()

                if (draft.activeEnvironment == IzipayEnvironmentMode.TEST) {
                    Text(
                        "Credenciales oficiales — Entorno TEST (Pruebas)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = NavyPrimary,
                        modifier = Modifier.testTag("izipay_env_section_title")
                    )

                    OutlinedTextField(
                        value = draft.testPublicKey,
                        onValueChange = { draft = draft.copy(testPublicKey = it.trim()) },
                        label = { Text("Clave pública TEST (<ShopID>:testpublickey_...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("izipay_test_public_key_input")
                    )

                    SecretCredentialField(
                        value = draft.testPasswordInput,
                        onValueChange = { draft = draft.copy(testPasswordInput = it.trim()) },
                        label = "Contraseña REST TEST (testpassword_...)",
                        existingMask = effectiveSummary.testPasswordMask,
                        configured = effectiveSummary.testPasswordConfigured,
                        testTag = "izipay_test_password_input"
                    )

                    SecretCredentialField(
                        value = draft.testHmacKeyInput,
                        onValueChange = { draft = draft.copy(testHmacKeyInput = it.trim()) },
                        label = "Clave HMAC-SHA-256 TEST",
                        existingMask = effectiveSummary.testHmacMask,
                        configured = effectiveSummary.testHmacConfigured,
                        testTag = "izipay_test_hmac_input"
                    )
                } else {
                    Text(
                        "Credenciales oficiales — Entorno PRODUCCIÓN (Cobros reales)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = SportRed,
                        modifier = Modifier.testTag("izipay_env_section_title")
                    )

                    OutlinedTextField(
                        value = draft.prodPublicKey,
                        onValueChange = { draft = draft.copy(prodPublicKey = it.trim()) },
                        label = { Text("Clave pública PRODUCCIÓN (<ShopID>:prodpublickey_...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("izipay_prod_public_key_input")
                    )

                    SecretCredentialField(
                        value = draft.prodPasswordInput,
                        onValueChange = { draft = draft.copy(prodPasswordInput = it.trim()) },
                        label = "Contraseña REST PRODUCCIÓN (prodpassword_...)",
                        existingMask = effectiveSummary.prodPasswordMask,
                        configured = effectiveSummary.prodPasswordConfigured,
                        testTag = "izipay_prod_password_input"
                    )

                    SecretCredentialField(
                        value = draft.prodHmacKeyInput,
                        onValueChange = { draft = draft.copy(prodHmacKeyInput = it.trim()) },
                        label = "Clave HMAC-SHA-256 PRODUCCIÓN",
                        existingMask = effectiveSummary.prodHmacMask,
                        configured = effectiveSummary.prodHmacConfigured,
                        testTag = "izipay_prod_hmac_input"
                    )
                }

                if (!localValidationError.isNullOrBlank() || validation.errors.isNotEmpty()) {
                    Surface(
                        color = StatusCancelledBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = localValidationError ?: validation.errors.first(),
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusCancelledFg,
                            modifier = Modifier.padding(10.dp).testTag("izipay_validation_error")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            draft = draft.clearedOfSecrets()
                            localValidationError = null
                            isEditing = false
                        },
                        enabled = !saving,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("izipay_cancel_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            val check = IzipayConfigValidator.validate(draft, summary)
                            if (!check.isValid) {
                                localValidationError = check.errors.first()
                            } else {
                                localValidationError = null
                                reauthError = null
                                if (draft.activeEnvironment == IzipayEnvironmentMode.PRODUCTION) {
                                    showProdConfirmDialog = true
                                } else {
                                    showReauthDialog = true
                                }
                            }
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (draft.activeEnvironment == IzipayEnvironmentMode.PRODUCTION) SportRed else NavyPrimary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("izipay_save_button")
                    ) {
                        if (saving) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Guardar")
                    }
                }
            }
        }
    }

    if (showProdConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showProdConfirmDialog = false },
            title = { Text("Activar entorno PRODUCCIÓN", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Estás a punto de guardar y activar el entorno PRODUCCIÓN. Los pagos procesados con Izipay corresponderán a operaciones reales. Tus credenciales de TEST permanecerán guardadas por separado sin modificarse."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showProdConfirmDialog = false
                        showReauthDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SportRed, contentColor = Color.White),
                    modifier = Modifier.testTag("izipay_confirm_prod_button")
                ) {
                    Text("Confirmar PRODUCCIÓN")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showProdConfirmDialog = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showReauthDialog) {
        val providerMode = remember(showReauthDialog) { currentUserReauthProviderMode() }
        ReauthRequiredDialog(
            title = "Reautenticación requerida — Izipay",
            description = "Confirmar identidad de ${vm.currentUser.email} para actualizar credenciales de pasarela de pagos en servidor.",
            actorEmail = vm.currentUser.email,
            providerMode = providerMode,
            busy = reauthBusy,
            errorText = reauthError,
            onDismiss = {
                showReauthDialog = false
                reauthError = null
            },
            onConfirmPasswordReauth = { password ->
                reauthBusy = true
                reauthError = null
                reauthenticateWithEmailPassword(
                    password = password,
                    scope = scope,
                    onSuccess = {
                        reauthBusy = false
                        showReauthDialog = false
                        val savedEnv = draft.activeEnvironment
                        vm.expansion.saveIzipayCredentials(draft) { success, err ->
                            draft = draft.clearedOfSecrets()
                            if (success) {
                                readOnlyEnv = savedEnv
                                isEditing = false
                            } else if (!err.isNullOrBlank()) {
                                localValidationError = err
                            }
                        }
                    },
                    onError = { err ->
                        reauthBusy = false
                        reauthError = err
                    }
                )
            },
            onConfirmGoogleReauth = {
                reauthBusy = true
                reauthError = null
                reauthenticateWithGoogle(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onSuccess = {
                        reauthBusy = false
                        showReauthDialog = false
                        val savedEnv = draft.activeEnvironment
                        vm.expansion.saveIzipayCredentials(draft) { success, err ->
                            draft = draft.clearedOfSecrets()
                            if (success) {
                                readOnlyEnv = savedEnv
                                isEditing = false
                            } else if (!err.isNullOrBlank()) {
                                localValidationError = err
                            }
                        }
                    },
                    onError = { err ->
                        reauthBusy = false
                        reauthError = err
                    },
                    onCancelled = {
                        reauthBusy = false
                    }
                )
            }
        )
    }
}

@Composable
private fun IzipayEnvironmentSelector(
    selected: IzipayEnvironmentMode,
    onSelect: (IzipayEnvironmentMode) -> Unit,
    activeSavedEnv: IzipayEnvironmentMode
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "¿Qué entorno deseas utilizar?",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag("izipay_env_selector_prompt")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selected == IzipayEnvironmentMode.TEST,
                onClick = { onSelect(IzipayEnvironmentMode.TEST) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = NavyPrimary,
                    selectedLabelColor = Color.White
                ),
                label = {
                    Text(
                        text = if (activeSavedEnv == IzipayEnvironmentMode.TEST) "TEST (Activo)" else "TEST",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("izipay_env_test_chip")
            )
            FilterChip(
                selected = selected == IzipayEnvironmentMode.PRODUCTION,
                onClick = { onSelect(IzipayEnvironmentMode.PRODUCTION) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SportRed,
                    selectedLabelColor = Color.White
                ),
                label = {
                    Text(
                        text = if (activeSavedEnv == IzipayEnvironmentMode.PRODUCTION) "PRODUCCIÓN (Activo)" else "PRODUCCIÓN",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("izipay_env_prod_chip")
            )
        }
    }
}

@Composable
private fun IzipayStatusPill(status: IzipayCredentialsStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        IzipayCredentialsStatus.CONFIGURADO -> StatusInProgressBg to StatusInProgressFg
        IzipayCredentialsStatus.INCOMPLETO -> StatusModifiedBg to StatusModifiedFg
        IzipayCredentialsStatus.PENDIENTE -> StatusCancelledBg to StatusCancelledFg
    }
    Box(modifier = modifier) {
        StatusBadge(label = status.labelEs, bg = bg, fg = fg)
    }
}

@Composable
private fun IzipayReadOnlyDetails(
    summary: IzipayConfigStatusSummary,
    selectedEnv: IzipayEnvironmentMode
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CredentialSummaryRow("Identificador de Tienda (Shop ID)", summary.shopId.ifBlank { "Pendiente" })
        CredentialSummaryRow("Entorno guardado como activo", summary.parsedEnvironment.labelEs)
        CredentialSummaryRow("Pagos habilitados", if (summary.enabled) "ACTIVADO" else "DESACTIVADO")
        CredentialSummaryRow("Endpoint REST V4", summary.apiEndpoint.ifBlank { "No definido" })
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        if (selectedEnv == IzipayEnvironmentMode.TEST) {
            Text(
                "Credenciales de Pruebas (TEST)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = NavyPrimary,
                modifier = Modifier.testTag("izipay_readonly_env_title")
            )
            CredentialSummaryRow("Clave pública TEST", summary.testPublicKey.ifBlank { "Pendiente" })
            CredentialSummaryRow(
                "Contraseña REST TEST",
                if (summary.testPasswordConfigured) summary.testPasswordMask.ifBlank { "••••••••••••" } else "No configurada"
            )
            CredentialSummaryRow(
                "Clave HMAC-SHA-256 TEST",
                if (summary.testHmacConfigured) summary.testHmacMask.ifBlank { "••••••••••••" } else "No configurada"
            )
        } else {
            Text(
                "Credenciales de Producción (PRODUCCIÓN)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = SportRed,
                modifier = Modifier.testTag("izipay_readonly_env_title")
            )
            CredentialSummaryRow("Clave pública PRODUCCIÓN", summary.prodPublicKey.ifBlank { "Pendiente" })
            CredentialSummaryRow(
                "Contraseña REST PRODUCCIÓN",
                if (summary.prodPasswordConfigured) summary.prodPasswordMask.ifBlank { "••••••••••••" } else "No configurada"
            )
            CredentialSummaryRow(
                "Clave HMAC-SHA-256 PRODUCCIÓN",
                if (summary.prodHmacConfigured) summary.prodHmacMask.ifBlank { "••••••••••••" } else "No configurada"
            )
        }
    }
}

@Composable
private fun CredentialSummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SecretCredentialField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    existingMask: String,
    configured: Boolean,
    testTag: String
) {
    var revealed by remember { mutableStateOf(false) }
    val placeholder = if (configured) {
        "Configurada (${existingMask.ifBlank { "••••••••" }}). Escribe solo si deseas reemplazarla."
    } else {
        "Ingresa el valor oficial desde Back Office Vendedor"
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall) },
        singleLine = true,
        visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(
                onClick = { revealed = !revealed },
                modifier = Modifier.testTag("${testTag}_toggle")
            ) {
                Icon(
                    imageVector = if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (revealed) "Ocultar clave" else "Mostrar clave escrita"
                )
            }
        },
        modifier = Modifier.fillMaxWidth().testTag(testTag)
    )
}

private fun formatAuditTimestamp(summary: IzipayConfigStatusSummary): String {
    val ts = summary.updatedAt
    if (ts != null) {
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        sdf.timeZone = TimeZone.getTimeZone("America/Lima")
        return "${sdf.format(ts.toDate())} (Lima)"
    }
    return summary.updatedAtIso.take(16).replace("T", " ")
}
