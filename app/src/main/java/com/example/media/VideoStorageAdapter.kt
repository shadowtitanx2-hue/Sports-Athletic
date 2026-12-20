package com.example.media

import com.example.model.SportsTvCategory
import com.example.model.SportsTvVisibility

data class VideoProcessingConfig(
    val maxSizeMb: Long = 250L,
    val maxDurationSeconds: Long = 600L,
    val allowedMimeTypes: Set<String> = setOf("video/mp4", "video/webm", "video/quicktime")
) {
    val maxSizeBytes: Long get() = maxSizeMb * 1024L * 1024L
    val maxDurationMs: Long get() = maxDurationSeconds * 1000L
}

data class VideoMetadataSummary(
    val mimeType: String = "",
    val sizeBytes: Long = -1L,
    val durationMs: Long = -1L,
    val width: Int = 0,
    val height: Int = 0,
    val thumbnailExtracted: Boolean = false,
    val displayName: String = ""
) {
    val formattedSizeLabel: String
        get() = when {
            sizeBytes < 0L -> "Tamaño desconocido"
            sizeBytes < 1024L * 1024L -> "${(sizeBytes / 1024L).coerceAtLeast(1L)} KB"
            else -> "${"%.1f".format(sizeBytes / (1024.0 * 1024.0))} MB"
        }

    val formattedDurationLabel: String
        get() {
            if (durationMs < 0L) return "Duración desconocida"
            val totalSec = durationMs / 1000L
            val mins = totalSec / 60L
            val secs = totalSec % 60L
            return "%d:%02d".format(mins, secs)
        }
}

data class VideoValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
)

object VideoMetadataValidator {
    fun validate(
        metadata: VideoMetadataSummary,
        config: VideoProcessingConfig = VideoProcessingConfig()
    ): VideoValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val normalizedMime = metadata.mimeType.trim().lowercase()
        if (normalizedMime.isBlank()) {
            warnings.add("No se pudo detectar el tipo MIME exacto; se verificará nuevamente al subir.")
        } else if (normalizedMime !in config.allowedMimeTypes) {
            errors.add("Formato no soportado ($normalizedMime). Permitidos: MP4, WebM o MOV.")
        }
        if (metadata.sizeBytes < 0L) {
            warnings.add("No se pudo leer el tamaño exacto del archivo desde el proveedor.")
        } else if (metadata.sizeBytes == 0L) {
            errors.add("El archivo de vídeo está vacío (0 bytes).")
        } else if (metadata.sizeBytes > config.maxSizeBytes) {
            errors.add("El vídeo supera el límite de ${config.maxSizeMb} MB (${metadata.formattedSizeLabel}).")
        }
        if (metadata.durationMs > config.maxDurationMs) {
            errors.add("La duración supera el máximo permitido de ${config.maxDurationSeconds / 60L} minutos (${metadata.formattedDurationLabel}).")
        }
        if (!metadata.thumbnailExtracted) {
            warnings.add("No se pudo extraer miniatura local de vista previa.")
        }
        return VideoValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            warnings = warnings
        )
    }
}

/**
 * Local draft metadata for a recorded or selected training/match clip.
 * Videos are NEVER serialized as Base64 inside Firestore documents.
 */
data class PrivateVideoDraft(
    val localUriString: String,
    val title: String,
    val description: String,
    val groupId: String,
    val groupName: String,
    val linkedSessionId: String = "",
    val disciplineName: String = "Básquetbol",
    val category: SportsTvCategory = SportsTvCategory.TRAININGS,
    val visibility: SportsTvVisibility = SportsTvVisibility.GROUP,
    val containsMinors: Boolean = true,
    val consentVerified: Boolean = false,
    val ownerUid: String = "",
    val retentionPolicyDays: Long = 180L,
    val metadata: VideoMetadataSummary? = null
)

enum class VideoUploadStatus(val labelEs: String) {
    LOCAL_ONLY("Guardado solo en este dispositivo"),
    PENDING_BACKEND("Pendiente de infraestructura de almacenamiento"),
    UPLOADED("Subido al repositorio privado"),
    FAILED("Error de carga")
}

data class VideoUploadReceipt(
    val status: VideoUploadStatus,
    val message: String,
    val remoteStoragePath: String = "",
    val sharedAcrossDevices: Boolean = false
)

/**
 * Storage contract separating Android recording/selection from remote video object storage
 * (e.g., Firebase Storage or authorized external media provider).
 */
interface VideoStorageAdapter {
    fun isRemoteStorageConfigured(): Boolean
    suspend fun uploadPrivateVideo(draft: PrivateVideoDraft): Result<VideoUploadReceipt>
}

class PendingRemoteVideoStorageAdapter(
    private val config: VideoProcessingConfig = VideoProcessingConfig()
) : VideoStorageAdapter {

    override fun isRemoteStorageConfigured(): Boolean = false

    override suspend fun uploadPrivateVideo(draft: PrivateVideoDraft): Result<VideoUploadReceipt> {
        if (draft.localUriString.isBlank()) {
            return Result.failure(IllegalArgumentException("Primero graba o selecciona un vídeo."))
        }
        if (com.example.util.SyncAndConflictPolicy.isBase64OrDataUri(draft.localUriString)) {
            return Result.failure(
                SecurityException("Bloqueado: los vídeos no se almacenan en Base64 dentro de Firestore.")
            )
        }
        if (draft.retentionPolicyDays !in 7L..1825L) {
            return Result.failure(IllegalArgumentException("La política de retención debe estar entre 7 y 1825 días."))
        }
        if (draft.title.trim().length < 3) {
            return Result.failure(IllegalArgumentException("El título debe tener al menos 3 caracteres."))
        }
        if (draft.groupId.isBlank()) {
            return Result.failure(IllegalArgumentException("Selecciona un grupo para clasificar el vídeo."))
        }
        if (draft.containsMinors && draft.visibility == SportsTvVisibility.PUBLIC && !draft.consentVerified) {
            return Result.failure(
                SecurityException("No se permite visibilidad pública con menores sin consentimiento legal verificado.")
            )
        }
        draft.metadata?.let { meta ->
            val validation = VideoMetadataValidator.validate(meta, config)
            if (!validation.isValid) {
                return Result.failure(IllegalArgumentException(validation.errors.joinToString(" ")))
            }
        }
        return Result.success(
            VideoUploadReceipt(
                status = VideoUploadStatus.PENDING_BACKEND,
                message = "PENDIENTE DE INFRAESTRUCTURA: Firebase Storage aún no está configurado. " +
                    "El vídeo permanece únicamente en este dispositivo y NO se almacena en Base64 en Firestore ni se comparte entre dispositivos todavía.",
                remoteStoragePath = "",
                sharedAcrossDevices = false
            )
        )
    }
}
