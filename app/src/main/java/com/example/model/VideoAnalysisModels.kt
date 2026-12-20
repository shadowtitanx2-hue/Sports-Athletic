package com.example.model

/**
 * Mandatory human-in-the-loop review states for AI-assisted sports video analysis.
 * AI output can NEVER mutate official academy statistics or published rankings automatically.
 */
enum class VideoAnalysisReviewStatus(val labelEs: String) {
    AI_GENERATED("Generado por IA"),
    PENDING_REVIEW("Pendiente de revisión docente"),
    TEACHER_APPROVED("Aprobado por profesor"),
    REJECTED("Rechazado")
}

/**
 * 9-step operational pipeline contract for institutional AI video analysis.
 */
enum class VideoAnalysisPipelineStep(val stepNumber: Int, val labelEs: String, val requiresBackend: Boolean) {
    UPLOAD_OR_SELECT(1, "Selección o registro del vídeo autorizado", false),
    CLASSIFY_CONTEXT(2, "Clasificación (grupo, disciplina, sesión, temporada, ejercicio)", false),
    VERIFY_PRIVACY(3, "Verificación de privacidad y consentimiento de menores", false),
    SAFETY_GUARD(4, "Validación ética (sin biometría, sin diagnóstico médico)", false),
    FLAG_AND_QUOTA(5, "Validación de bandera AI_VIDEO_ANALYSIS_ENABLED y backend", true),
    PROVIDER_DISPATCH(6, "Envío al proveedor compatible (sin simulación local)", true),
    STRUCTURED_RESULT(7, "Recepción en estado AI_GENERATED / PENDING_REVIEW", true),
    TEACHER_REVIEW(8, "Revisión y decisión docente (aprobar o rechazar)", false),
    FORMATIVE_ARCHIVE(9, "Archivo formativo (nunca altera rankings oficiales)", false)
}

data class VideoAnalysisRequest(
    val videoDraftId: String,
    val groupId: String,
    val focusArea: String,
    val promptNotes: String = "",
    val requestsBiometricOrFaceId: Boolean = false,
    val requestsMedicalDiagnosis: Boolean = false,
    val requestsAppearanceScoring: Boolean = false,
    val containsMinors: Boolean = true,
    val consentVerified: Boolean = false,
    val disciplineId: String = "",
    val sessionId: String = "",
    val seasonLabel: String = "2026",
    val exerciseType: String = "",
    val sourceOrigin: String = "INTERNAL_PROPOSAL",
    val createdAtIso: String = "",
    val pipelineStep: Int = VideoAnalysisPipelineStep.FLAG_AND_QUOTA.stepNumber
)

data class VideoAnalysisResult(
    val requestId: String,
    val status: VideoAnalysisReviewStatus,
    val technicalObservations: List<String>,
    val suggestedDrills: List<String>,
    val disclaimer: String,
    val canMutateOfficialStats: Boolean = false,
    val videoId: String = "",
    val analyzedAtIso: String = "",
    val modelUsed: String = "",
    val sessionSummary: String = "",
    val exerciseDescriptions: List<String> = emptyList(),
    val identifiableEvents: List<String> = emptyList(),
    val verifiableCounts: Map<String, Int> = emptyMap(),
    val practiceRecommendations: List<String> = emptyList(),
    val confidenceScore: Double? = null,
    val reviewerUid: String = "",
    val reviewerName: String = "",
    val approvedAtIso: String = "",
    val disciplineId: String = "",
    val sessionId: String = "",
    val seasonLabel: String = "2026",
    val exerciseType: String = "",
    val sourceOrigin: String = "AI_PROVIDER",
    val pipelineStep: Int = VideoAnalysisPipelineStep.STRUCTURED_RESULT.stepNumber
)

data class VideoAnalysisProposalRecord(
    val id: String,
    val videoDraftId: String,
    val groupId: String,
    val disciplineId: String,
    val sessionId: String,
    val seasonLabel: String,
    val exerciseType: String,
    val focusArea: String,
    val sourceOrigin: String,
    val statusLabel: String,
    val createdAtIso: String
)

object VideoAnalysisSafetyGuard {
    private val BLOCKED_KEYWORDS = listOf(
        "reconocimiento facial",
        "face id",
        "biometr",
        "identificar rostro",
        "diagnóstico",
        "lesión médica",
        "prescripción",
        "peso corporal",
        "apariencia física",
        "atractivo",
        "ranking automático"
    )

    fun validateRequest(request: VideoAnalysisRequest): String? {
        if (request.videoDraftId.isBlank()) {
            return "Debes indicar un identificador de vídeo válido."
        }
        if (request.focusArea.trim().length < 3) {
            return "Describe brevemente el objetivo técnico del análisis."
        }
        if (request.requestsBiometricOrFaceId) {
            return "Bloqueado por política: no se permite reconocimiento facial ni biometría de deportistas menores."
        }
        if (request.requestsMedicalDiagnosis) {
            return "Bloqueado por política: el análisis deportivo asistido por IA no realiza diagnósticos médicos."
        }
        if (request.requestsAppearanceScoring) {
            return "Bloqueado por política: no se permiten evaluaciones de apariencia física o corporal."
        }
        if (request.containsMinors && !request.consentVerified) {
            return "Bloqueado por privacidad: requiere consentimiento verificado antes de analizar vídeos con menores."
        }
        val combined = "${request.focusArea} ${request.promptNotes}".lowercase()
        val forbiddenHit = BLOCKED_KEYWORDS.firstOrNull { it in combined }
        if (forbiddenHit != null) {
            return "Solicitud bloqueada por contener criterio no permitido (\"$forbiddenHit\")."
        }
        return null
    }

    fun canTransitionReviewStatus(
        from: VideoAnalysisReviewStatus,
        to: VideoAnalysisReviewStatus
    ): Boolean = when (from) {
        VideoAnalysisReviewStatus.AI_GENERATED ->
            to == VideoAnalysisReviewStatus.PENDING_REVIEW ||
                to == VideoAnalysisReviewStatus.TEACHER_APPROVED ||
                to == VideoAnalysisReviewStatus.REJECTED
        VideoAnalysisReviewStatus.PENDING_REVIEW ->
            to == VideoAnalysisReviewStatus.TEACHER_APPROVED ||
                to == VideoAnalysisReviewStatus.REJECTED
        VideoAnalysisReviewStatus.TEACHER_APPROVED,
        VideoAnalysisReviewStatus.REJECTED -> false
    }
}
