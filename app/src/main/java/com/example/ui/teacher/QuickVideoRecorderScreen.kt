package com.example.ui.teacher

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.media.PendingRemoteVideoStorageAdapter
import com.example.media.PrivateVideoDraft
import com.example.media.VideoMetadataSummary
import com.example.media.VideoMetadataValidator
import com.example.media.VideoStorageAdapter
import com.example.media.VideoUploadReceipt
import com.example.media.VideoValidationResult
import com.example.model.ClassSession
import com.example.model.SportsTvCategory
import com.example.model.SportsTvVisibility
import com.example.model.TrainingGroup
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SalStatusPill
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.components.salDarkChipColors
import com.example.ui.components.salDarkFieldColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Play-Policy-compliant quick video recording and gallery selection screen for authorized staff.
 * - Camera capture uses runtime CAMERA permission ONLY on explicit tap and writes via FileProvider.
 * - Gallery selection uses Android Photo Picker (PickVisualMedia.VideoOnly) — zero storage permissions.
 * - Remote upload delegates to VideoStorageAdapter; NO Base64 videos are ever stored in Firestore.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickVideoRecorderScreen(
    groups: List<TrainingGroup>,
    sessions: List<ClassSession>,
    storageAdapter: VideoStorageAdapter = remember { PendingRemoteVideoStorageAdapter() },
    onFeedback: (String) -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var selectedVideoUriString by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var selectedGroupId by rememberSaveable { mutableStateOf(groups.firstOrNull()?.id.orEmpty()) }
    var selectedSessionId by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(SportsTvCategory.TRAININGS.name) }
    var selectedVisibility by rememberSaveable { mutableStateOf(SportsTvVisibility.GROUP.name) }
    var containsMinors by rememberSaveable { mutableStateOf(true) }
    var consentVerified by rememberSaveable { mutableStateOf(false) }
    var receipt by remember { mutableStateOf<VideoUploadReceipt?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var metadata by remember { mutableStateOf<VideoMetadataSummary?>(null) }
    var thumbnail by remember { mutableStateOf<ImageBitmap?>(null) }
    var clipConfirmed by rememberSaveable { mutableStateOf(false) }
    var validation by remember { mutableStateOf<VideoValidationResult?>(null) }
    var uploadJob by remember { mutableStateOf<Job?>(null) }

    val selectedGroup = groups.firstOrNull { it.id == selectedGroupId }
    val groupSessions = remember(sessions, selectedGroupId) {
        sessions.filter { selectedGroupId.isBlank() || it.groupId == selectedGroupId }.take(10)
    }

    LaunchedEffect(selectedVideoUriString) {
        if (selectedVideoUriString.isBlank()) {
            metadata = null
            thumbnail = null
            validation = null
            clipConfirmed = false
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(selectedVideoUriString)
                val mime = context.contentResolver.getType(uri).orEmpty()
                var sizeBytes = -1L
                var displayName = ""
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE, OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) displayName = cursor.getString(nameIdx).orEmpty()
                    }
                }
                var durationMs = -1L
                var width = 0
                var height = 0
                var thumbBitmap: ImageBitmap? = null
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    thumbBitmap = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.asImageBitmap()
                } catch (_: Exception) {
                    // Best-effort extraction; validator emits honest warnings if missing.
                } finally {
                    runCatching { retriever.release() }
                }
                val summary = VideoMetadataSummary(
                    mimeType = mime,
                    sizeBytes = sizeBytes,
                    durationMs = durationMs,
                    width = width,
                    height = height,
                    thumbnailExtracted = thumbBitmap != null,
                    displayName = displayName
                )
                summary to thumbBitmap
            }.getOrNull()
        }
        val meta = extracted?.first ?: VideoMetadataSummary()
        metadata = meta
        thumbnail = extracted?.second
        validation = VideoMetadataValidator.validate(meta)
    }

    val captureVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { saved ->
        if (saved && pendingCaptureUri != null) {
            selectedVideoUriString = pendingCaptureUri.toString()
            clipConfirmed = false
            receipt = null
            errorMsg = null
            onFeedback("Vídeo grabado localmente en caché temporal del dispositivo.")
        }
    }

    val launchCameraCapture = {
        runCatching {
            val videoDir = File(context.cacheDir, "videos").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val videoFile = File(videoDir, "SAL_$stamp.mp4")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", videoFile)
            pendingCaptureUri = uri
            captureVideoLauncher.launch(uri)
        }.onFailure { err ->
            errorMsg = err.localizedMessage ?: "No se pudo iniciar la cámara de vídeo."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            errorMsg = "Permiso de cámara denegado. Puedes usar el selector de galería sin permisos amplios."
        }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedVideoUriString = uri.toString()
            clipConfirmed = false
            receipt = null
            errorMsg = null
            onFeedback("Vídeo seleccionado mediante Android Photo Picker.")
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Grabación rápida de vídeo",
                subtitle = "Clasificación privada y repositorio seguro",
                onBack = onBack,
                backTag = "quick_record_back_button"
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(salDarkBackgroundBrush())
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 780.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SalInfoBanner(
                        icon = Icons.Default.PrivacyTip,
                        title = "Privacidad y almacenamiento honesto",
                        body = if (storageAdapter.isRemoteStorageConfigured()) {
                            "Los clips se suben únicamente al repositorio privado con validación de consentimiento para menores."
                        } else {
                            "PENDIENTE DE INFRAESTRUCTURA: Firebase Storage no está configurado en este proyecto. " +
                                "Los vídeos nunca se guardan en Base64 en Firestore ni se comparten entre dispositivos todavía; permanecen solo en este equipo."
                        },
                        accent = GoldAccent
                    )
                }

                item {
                    SalDarkCard(accentColor = WelcomeElectricViolet.copy(alpha = 0.55f)) {
                        Text("1. Capturar o seleccionar clip", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            "Nunca se graba en segundo plano ni de forma automática. La cámara solo se abre al pulsar el botón.",
                            color = WelcomeTextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) launchCameraCapture() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                modifier = Modifier.weight(1f).testTag("quick_record_camera_button")
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Grabar")
                            }
                            OutlinedButton(
                                onClick = {
                                    pickVideoLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                },
                                modifier = Modifier.weight(1f).testTag("quick_record_gallery_button")
                            ) {
                                Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Galería", color = WelcomeElectricCyan)
                            }
                        }
                        if (selectedVideoUriString.isNotBlank()) {
                            thumbnail?.let { thumb ->
                                Image(
                                    bitmap = thumb,
                                    contentDescription = "Vista previa del clip seleccionado",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(160.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .testTag("quick_record_thumbnail")
                                )
                            }
                            SalStatusPill(
                                text = if (clipConfirmed) {
                                    "Clip confirmado (${selectedVideoUriString.substringAfterLast('/').take(22)})"
                                } else {
                                    "Clip listo para revisar (${selectedVideoUriString.substringAfterLast('/').take(20)})"
                                },
                                accent = if (clipConfirmed) WelcomeElectricCyan else GoldAccent
                            )
                            metadata?.let { meta ->
                                Text(
                                    text = "${meta.formattedDurationLabel} · ${meta.formattedSizeLabel} · ${meta.mimeType.ifBlank { "vídeo" }}",
                                    color = WelcomeTextSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.testTag("quick_record_metadata_line")
                                )
                            }
                            validation?.errors?.forEach { err ->
                                Text("• $err", color = SportRed, style = MaterialTheme.typography.bodySmall)
                            }
                            validation?.warnings?.forEach { warn ->
                                Text("• $warn", color = GoldAccent, style = MaterialTheme.typography.labelSmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    enabled = validation?.isValid != false && !clipConfirmed,
                                    onClick = { clipConfirmed = true; errorMsg = null },
                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_record_confirm_clip_button")
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(if (clipConfirmed) "Confirmado" else "Confirmar clip")
                                }
                                OutlinedButton(
                                    onClick = {
                                        uploadJob?.cancel()
                                        isProcessing = false
                                        selectedVideoUriString = ""
                                        pendingCaptureUri = null
                                        clipConfirmed = false
                                        metadata = null
                                        thumbnail = null
                                        validation = null
                                        receipt = null
                                        errorMsg = null
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_record_discard_clip_button")
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = SportRed, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Descartar", color = SportRed)
                                }
                            }
                        }
                    }
                }

                item {
                    SalDarkCard {
                        Text("2. Clasificación deportiva", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it; errorMsg = null },
                            label = { Text("Título del clip *") },
                            singleLine = true,
                            colors = salDarkFieldColors(),
                            modifier = Modifier.fillMaxWidth().testTag("quick_record_title_input")
                        )
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Descripción / foco técnico") },
                            minLines = 2,
                            colors = salDarkFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Grupo / Equipo *", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                        if (groups.isEmpty()) {
                            Text("No hay grupos disponibles.", color = SportRed, style = MaterialTheme.typography.bodySmall)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(groups, key = { it.id }) { grp ->
                                    FilterChip(
                                        selected = selectedGroupId == grp.id,
                                        onClick = { selectedGroupId = grp.id; selectedSessionId = ""; errorMsg = null },
                                        label = { Text(grp.name) },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                        if (groupSessions.isNotEmpty()) {
                            Text("Sesión vinculada (opcional)", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(groupSessions, key = { it.id }) { sess ->
                                    FilterChip(
                                        selected = selectedSessionId == sess.id,
                                        onClick = { selectedSessionId = if (selectedSessionId == sess.id) "" else sess.id },
                                        label = { Text("${sess.sessionDate} · ${sess.facilityName.take(12)}") },
                                        colors = salDarkChipColors()
                                    )
                                }
                            }
                        }
                        Text("Categoría SPORTS TV", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SportsTvCategory.entries.filter { it != SportsTvCategory.ALL }.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat.name,
                                    onClick = { selectedCategory = cat.name },
                                    label = { Text(cat.spanishLabel) },
                                    colors = salDarkChipColors()
                                )
                            }
                        }
                        Text("Visibilidad prevista", color = WelcomeTextSecondary, style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SportsTvVisibility.entries.forEach { vis ->
                                FilterChip(
                                    selected = selectedVisibility == vis.name,
                                    onClick = { selectedVisibility = vis.name; errorMsg = null },
                                    label = { Text(vis.spanishLabel) },
                                    colors = salDarkChipColors()
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("¿Incluye menores de edad?", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                            Switch(checked = containsMinors, onCheckedChange = { containsMinors = it; errorMsg = null })
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Consentimiento de apoderados verificado", color = WelcomeTextPrimary, style = MaterialTheme.typography.bodySmall)
                            Switch(checked = consentVerified, onCheckedChange = { consentVerified = it; errorMsg = null })
                        }
                        val submitDraft: () -> Unit = {
                            uploadJob?.cancel()
                            uploadJob = scope.launch {
                                isProcessing = true
                                errorMsg = null
                                try {
                                    val draft = PrivateVideoDraft(
                                        localUriString = selectedVideoUriString,
                                        title = title.trim(),
                                        description = description.trim(),
                                        groupId = selectedGroupId,
                                        groupName = selectedGroup?.name.orEmpty(),
                                        linkedSessionId = selectedSessionId,
                                        category = SportsTvCategory.entries.firstOrNull { it.name == selectedCategory } ?: SportsTvCategory.TRAININGS,
                                        visibility = SportsTvVisibility.entries.firstOrNull { it.name == selectedVisibility } ?: SportsTvVisibility.GROUP,
                                        containsMinors = containsMinors,
                                        consentVerified = consentVerified,
                                        metadata = metadata
                                    )
                                    storageAdapter.uploadPrivateVideo(draft).fold(
                                        onSuccess = {
                                            receipt = it
                                            onFeedback(it.message)
                                        },
                                        onFailure = { err ->
                                            errorMsg = err.localizedMessage ?: "No se pudo preparar el clip."
                                        }
                                    )
                                } catch (ce: CancellationException) {
                                    errorMsg = "Operación cancelada por el usuario."
                                    throw ce
                                } finally {
                                    isProcessing = false
                                }
                            }
                        }
                        if (selectedVideoUriString.isNotBlank() && !clipConfirmed) {
                            Text(
                                text = "Revisa la vista previa y pulsa \"Confirmar clip\" antes de continuar.",
                                color = GoldAccent,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (isProcessing) {
                            LinearProgressIndicator(
                                color = WelcomeElectricCyan,
                                modifier = Modifier.fillMaxWidth().testTag("quick_record_progress")
                            )
                            OutlinedButton(
                                onClick = {
                                    uploadJob?.cancel()
                                    isProcessing = false
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("quick_record_cancel_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, tint = SportRed, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Cancelar", color = SportRed)
                            }
                        }
                        errorMsg?.let { err ->
                            Text(err, color = SportRed, style = MaterialTheme.typography.bodySmall)
                            if (!isProcessing && clipConfirmed && validation?.isValid != false) {
                                OutlinedButton(
                                    onClick = submitDraft,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("quick_record_retry_button")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, tint = WelcomeElectricCyan, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Reintentar", color = WelcomeElectricCyan)
                                }
                            }
                        }
                        Button(
                            enabled = !isProcessing && clipConfirmed && (validation?.isValid != false),
                            onClick = submitDraft,
                            colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricBlue),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("quick_record_submit_button")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(if (storageAdapter.isRemoteStorageConfigured()) "Subir al repositorio privado" else "Validar y registrar estado local")
                        }
                    }
                }

                receipt?.let { r ->
                    item {
                        SalDarkCard(accentColor = GoldAccent.copy(alpha = 0.6f)) {
                            SalStatusPill(text = r.status.labelEs, accent = GoldAccent)
                            Text(r.message, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "Compartido entre dispositivos: ${if (r.sharedAcrossDevices) "Sí" else "No (local únicamente)"}",
                                color = WelcomeTextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}
