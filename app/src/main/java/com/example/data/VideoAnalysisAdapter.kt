package com.example.data

import com.example.model.VideoAnalysisRequest
import com.example.model.VideoAnalysisResult
import com.example.model.VideoAnalysisSafetyGuard
import com.example.security.FeatureFlags

/**
 * Backend-agnostic contract for future AI sports video analysis (pose/tactical feedback).
 * Never runs fake inferences and never alters official stats or published TOP rankings directly.
 */
interface VideoAnalysisAdapter {
    fun isVideoAnalysisBackendConfigured(): Boolean
    suspend fun submitAnalysis(request: VideoAnalysisRequest): Result<VideoAnalysisResult>
}

class PendingBackendVideoAnalysisAdapter(
    private val flagProvider: () -> Boolean = { FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED },
    private val backendConfiguredProvider: () -> Boolean = { false }
) : VideoAnalysisAdapter {

    override fun isVideoAnalysisBackendConfigured(): Boolean =
        FeatureFlags.isAiVideoAnalysisEffectivelyEnabled(
            backendConfigured = backendConfiguredProvider(),
            buildFlagOverride = flagProvider()
        )

    override suspend fun submitAnalysis(request: VideoAnalysisRequest): Result<VideoAnalysisResult> {
        val safetyError = VideoAnalysisSafetyGuard.validateRequest(request)
        if (safetyError != null) {
            return Result.failure(SecurityException(safetyError))
        }
        if (!flagProvider()) {
            return Result.failure(
                IllegalStateException(
                    "PENDIENTE DE INFRAESTRUCTURA · DESACTIVADO POR BANDERA (AI_VIDEO_ANALYSIS_ENABLED=false): " +
                        "el análisis de vídeo con IA está bloqueado en la capa de datos hasta habilitarse " +
                        "con un proveedor compatible y revisión docente obligatoria."
                )
            )
        }
        return Result.failure(
            IllegalStateException(
                "PENDIENTE DE INFRAESTRUCTURA: el backend de análisis de vídeo con IA aún no está conectado. " +
                    "Todo resultado futuro iniciará en estado AI_GENERATED / PENDING_REVIEW y exigirá aprobación docente " +
                    "antes de usarse como retroalimentación formativa."
            )
        )
    }
}
