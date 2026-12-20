package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class LiveActivityType(val spanishLabel: String) {
    TRAINING("Entrenamiento"),
    MATCH("Partido"),
    EVALUATION("Evaluación")
}

enum class LiveSessionStatus(val spanishLabel: String) {
    DRAFT("Borrador"),
    LIVE("EN VIVO"),
    PAUSED("Pausado"),
    FINISHED("Finalizado")
}

enum class LiveTrackingMode(val spanishLabel: String) {
    STATISTICAL_ONLY("Solo estadísticas en vivo (sin video/audio)")
}

enum class LiveRankingStatus(val spanishLabel: String) {
    PENDING_APPROVAL("Pendiente de aprobación"),
    APPROVED_PUBLISHED("Aprobado y publicado"),
    REJECTED("Rechazado")
}

enum class LiveRankingPeriod(val spanishLabel: String) {
    EVENT("Por evento"),
    WEEKLY("Semanal"),
    MONTHLY("Mensual")
}

/**
 * Objective, discipline-specific sports KPI definition.
 * Strictly excludes physical appearance, body traits, weight, height, or biometrics.
 */
data class LiveDisciplineMetric(
    val key: String,
    val label: String,
    val shortLabel: String,
    val defaultDelta: Long = 1L,
    val weight: Double = 1.0,
    val positiveAction: Boolean = true,
    val countsTowardEffectiveness: Boolean = false
)

object LiveSportsCatalog {

    val basketballMetrics: List<LiveDisciplineMetric> = listOf(
        LiveDisciplineMetric("points_2", "Puntos (+2)", "+2 PTS", 2L, weight = 1.0, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("points_3", "Triple (+3)", "+3 PTS", 3L, weight = 1.2, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("points_1", "Tiro libre (+1)", "+1 TL", 1L, weight = 0.9, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("missed_shot", "Tiro fallado", "FALLO", 1L, weight = -0.3, positiveAction = false, countsTowardEffectiveness = true),
        LiveDisciplineMetric("assists", "Asistencia", "AST", 1L, weight = 1.5, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("rebounds", "Rebote", "REB", 1L, weight = 1.2, positiveAction = true, countsTowardEffectiveness = false),
        LiveDisciplineMetric("steals", "Recuperación / Robo", "ROB", 1L, weight = 1.6, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("turnovers", "Pérdida", "PER", 1L, weight = -0.8, positiveAction = false, countsTowardEffectiveness = true),
        LiveDisciplineMetric("participation", "Participación activa", "PART", 1L, weight = 0.6, positiveAction = true, countsTowardEffectiveness = false)
    )

    val volleyballMetrics: List<LiveDisciplineMetric> = listOf(
        LiveDisciplineMetric("attack_point", "Punto de ataque", "ATAQ+", 1L, weight = 1.5, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("ace", "Saque directo (Ace)", "ACE", 1L, weight = 1.8, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("block", "Bloqueo efectivo", "BLOQ", 1L, weight = 1.6, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("dig", "Recepción / Defensa", "DEF", 1L, weight = 1.1, positiveAction = true, countsTowardEffectiveness = false),
        LiveDisciplineMetric("assist", "Armado / Asistencia", "ARM", 1L, weight = 1.2, positiveAction = true, countsTowardEffectiveness = false),
        LiveDisciplineMetric("error", "Error no forzado", "ERR", 1L, weight = -0.9, positiveAction = false, countsTowardEffectiveness = true),
        LiveDisciplineMetric("participation", "Participación activa", "PART", 1L, weight = 0.6, positiveAction = true, countsTowardEffectiveness = false)
    )

    val futsalMetrics: List<LiveDisciplineMetric> = listOf(
        LiveDisciplineMetric("goals", "Gol", "GOL", 1L, weight = 3.0, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("assists", "Asistencia", "AST", 1L, weight = 2.0, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("shot_on_target", "Remate al arco", "REM+", 1L, weight = 1.0, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("shot_off_target", "Remate desviado", "REM-", 1L, weight = -0.3, positiveAction = false, countsTowardEffectiveness = true),
        LiveDisciplineMetric("recoveries", "Recuperación", "REC", 1L, weight = 1.3, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("saves", "Atajada / Corte", "ATJ", 1L, weight = 1.5, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("turnovers", "Pérdida", "PER", 1L, weight = -0.7, positiveAction = false, countsTowardEffectiveness = true),
        LiveDisciplineMetric("participation", "Participación activa", "PART", 1L, weight = 0.6, positiveAction = true, countsTowardEffectiveness = false)
    )

    val generalMetrics: List<LiveDisciplineMetric> = listOf(
        LiveDisciplineMetric("positive_action", "Acción efectiva", "EFEC+", 1L, weight = 1.5, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("assist_support", "Apoyo / Equipo", "APOYO", 1L, weight = 1.3, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("recovery", "Recuperación", "REC", 1L, weight = 1.2, positiveAction = true, countsTowardEffectiveness = false),
        LiveDisciplineMetric("technique_ok", "Ejecución técnica", "TEC+", 1L, weight = 1.4, positiveAction = true, countsTowardEffectiveness = true),
        LiveDisciplineMetric("missed_action", "Acción fallida", "FALLO", 1L, weight = -0.5, positiveAction = false, countsTowardEffectiveness = true),
        LiveDisciplineMetric("participation", "Participación activa", "PART", 1L, weight = 0.8, positiveAction = true, countsTowardEffectiveness = false)
    )

    fun metricsForDiscipline(disciplineNameOrId: String): List<LiveDisciplineMetric> {
        val norm = disciplineNameOrId.trim().lowercase()
        return when {
            norm.contains("basquet") || norm.contains("básquet") || norm.contains("basket") -> basketballMetrics
            norm.contains("voley") || norm.contains("vóley") || norm.contains("volley") -> volleyballMetrics
            norm.contains("futbol") || norm.contains("fútbol") || norm.contains("futsal") || norm.contains("soccer") -> futsalMetrics
            else -> generalMetrics
        }
    }

    fun isAllowedMetricKey(disciplineNameOrId: String, metricKey: String): Boolean {
        val clean = metricKey.trim().lowercase()
        if (FORBIDDEN_TRAIT_KEYWORDS.any { clean.contains(it) }) return false
        return metricsForDiscipline(disciplineNameOrId).any { it.key == clean }
    }

    /**
     * Keywords strictly prohibited in metrics, rankings, and AI explanations
     * to prevent evaluating minors on physical appearance, body traits, or biometrics.
     */
    val FORBIDDEN_TRAIT_KEYWORDS: Set<String> = setOf(
        "peso", "weight", "estatura", "altura", "height", "imc", "bmi",
        "grasa", "gordo", "flaco", "delgado", "apariencia", "aspecto", "físico facial",
        "rostro", "facial", "biometr", "atractivo", "belleza", "talla corporal",
        "piel", "cabello", "contextura"
    )
}

/**
 * Verifiable participant reference using internal account ID and optional jersey number (dorsal).
 * Never uses facial recognition or biometric identifiers.
 */
@Keep
@IgnoreExtraProperties
data class LiveParticipantRef(
    val studentUid: String = "",
    val studentId: String = "",
    val displayName: String = "",
    val jerseyNumber: String = ""
) {
    val labelWithJersey: String
        get() = if (jerseyNumber.isNotBlank()) "#${jerseyNumber.trim()} $displayName" else displayName
}

@Keep
@IgnoreExtraProperties
data class LiveSportsSession(
    @DocumentId val id: String = "",
    val title: String = "",
    val activityType: String = LiveActivityType.TRAINING.name,
    val trackingMode: String = LiveTrackingMode.STATISTICAL_ONLY.name,
    val status: String = LiveSessionStatus.DRAFT.name,
    val disciplineId: String = "",
    val disciplineName: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val sessionDate: String = "",
    val participants: List<LiveParticipantRef> = emptyList(),
    val participantUids: List<String> = emptyList(),
    val elapsedSeconds: Long = 0L,
    val totalEvents: Long = 0L,
    val publicVisibility: Boolean = false,
    val aiSummary: String = "",
    val aiTrends: List<String> = emptyList(),
    val aiModelUsed: String = "",
    val startedAt: Timestamp? = null,
    val pausedAt: Timestamp? = null,
    val finishedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedActivityType: LiveActivityType get() = safeEnum(activityType, LiveActivityType.TRAINING)
    val parsedStatus: LiveSessionStatus get() = safeEnum(status, LiveSessionStatus.DRAFT)
}

@Keep
@IgnoreExtraProperties
data class LiveSportsEvent(
    @DocumentId val id: String = "",
    val sessionId: String = "",
    val groupId: String = "",
    val disciplineId: String = "",
    val coachUid: String = "",
    val studentUid: String = "",
    val studentId: String = "",
    val participantName: String = "",
    val jerseyNumber: String = "",
    val metricKey: String = "",
    val metricLabel: String = "",
    val valueDelta: Long = 1L,
    val note: String = "",
    val corrected: Boolean = false,
    val correctionReason: String = "",
    val correctedByUid: String = "",
    val correctedAt: Timestamp? = null,
    val voided: Boolean = false,
    val recordedByUid: String = "",
    @ServerTimestamp val recordedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlayerRankingEntry(
    val position: Long = 1L,
    val studentUid: String = "",
    val studentId: String = "",
    val participantName: String = "",
    val jerseyNumber: String = "",
    val score: Double = 0.0,
    val indicators: Map<String, Long> = emptyMap(),
    val effectivenessPct: Long = 0L,
    val participationCount: Long = 0L,
    val performanceSummary: String = "",
    val positionExplanation: String = ""
)

@Keep
@IgnoreExtraProperties
data class PlayerRankingReport(
    @DocumentId val id: String = "",
    val sessionId: String = "",
    val sessionTitle: String = "",
    val periodType: String = LiveRankingPeriod.EVENT.name,
    val periodKey: String = "",
    val disciplineId: String = "",
    val disciplineName: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val coachUid: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = LiveRankingStatus.PENDING_APPROVAL.name,
    val publicVisibility: Boolean = false,
    val generatedByAi: Boolean = false,
    val aiModelUsed: String = "",
    val overallSummary: String = "",
    val trends: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val entries: List<PlayerRankingEntry> = emptyList(),
    val approvedByUid: String = "",
    val approvedByName: String = "",
    val approvedAt: Timestamp? = null,
    val rejectionReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: LiveRankingStatus get() = safeEnum(status, LiveRankingStatus.PENDING_APPROVAL)
    val parsedPeriod: LiveRankingPeriod get() = safeEnum(periodType, LiveRankingPeriod.EVENT)
}

/**
 * Deterministic per-participant stats produced solely from verified, non-voided LiveSportsEvent records.
 */
data class ComputedParticipantStats(
    val participant: LiveParticipantRef,
    val indicators: Map<String, Long>,
    val totalPointsOrPrimary: Long,
    val participationCount: Long,
    val positiveEffectivenessCount: Long,
    val totalEffectivenessAttempts: Long,
    val effectivenessPct: Long,
    val objectiveScore: Double
)

/**
 * Raw structured output produced by Firebase AI Logic before deterministic grounding & validation.
 */
data class AiPlayerRankingNote(
    val studentUid: String,
    val proposedPosition: Int,
    val performanceSummary: String,
    val positionExplanation: String
)

data class AiLiveAnalysisOutput(
    val overallSummary: String,
    val trends: List<String>,
    val improvements: List<String>,
    val playerNotes: List<AiPlayerRankingNote>,
    val modelUsed: String
)

/**
 * Lightweight UI state for Firebase AI Logic analysis inside LIVE SPORTS.
 */
sealed interface LiveAiAnalysisUiState {
    data object Idle : LiveAiAnalysisUiState
    data object Loading : LiveAiAnalysisUiState
    data class Success(val message: String, val modelUsed: String) : LiveAiAnalysisUiState
    data class Error(val message: String) : LiveAiAnalysisUiState
}
