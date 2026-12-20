package com.example.model

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties

enum class TrainingBlockType(val spanishLabel: String, val shortLabel: String) {
    WARMUP("Calentamiento", "Calent."),
    DRILL("Ejercicio", "Ejerc."),
    REST("Descanso", "Descanso")
}

enum class ExerciseDifficulty(val spanishLabel: String) {
    BASIC("Básico"),
    INTERMEDIATE("Intermedio"),
    ADVANCED("Avanzado")
}

enum class TrainingPlanStatus(val spanishLabel: String) {
    DRAFT("Borrador"),
    ACTIVE("Activo"),
    COMPLETED("Completado"),
    CANCELLED("Cancelado"),
    TEMPLATE("Plantilla"),
    ARCHIVED("Archivado")
}

enum class TrainingPlanApprovalStatus(val spanishLabel: String) {
    DRAFT("Borrador"),
    PENDING_REVIEW("Pendiente de revisión"),
    APPROVED("Aprobado")
}

@Keep
@IgnoreExtraProperties
data class TrainingBlock(
    val id: String = "",
    val order: Long = 0L,
    val type: String = TrainingBlockType.DRILL.name,
    val name: String = "",
    val description: String = "",
    val objective: String = "",
    val durationMinutes: Long = 10L,
    val material: String = "",
    val instructions: String = "",
    val difficulty: String = ExerciseDifficulty.BASIC.name,
    val imageKey: String = "",
    val imageUrl: String = ""
) {
    val parsedType: TrainingBlockType get() = safeEnum(type, TrainingBlockType.DRILL)
    val parsedDifficulty: ExerciseDifficulty get() = safeEnum(difficulty, ExerciseDifficulty.BASIC)
}

data class LocalDrillArtwork(
    val key: String,
    val label: String,
    val categoryHint: String
)

object TrainingPlannerCatalog {
    const val ARTWORK_WARMUP = "warmup"
    const val ARTWORK_BASKETBALL = "basketball"
    const val ARTWORK_VOLLEYBALL = "volleyball"
    const val ARTWORK_FUTSAL = "futsal"
    const val ARTWORK_SHOOTING = "shooting"
    const val ARTWORK_DEFENSE = "defense"
    const val ARTWORK_AGILITY = "agility"
    const val ARTWORK_REST = "rest"

    val LOCAL_ARTWORKS: List<LocalDrillArtwork> = listOf(
        LocalDrillArtwork(ARTWORK_WARMUP, "Calentamiento", "Movilidad y activación"),
        LocalDrillArtwork(ARTWORK_BASKETBALL, "Básquetbol", "Media cancha y pase"),
        LocalDrillArtwork(ARTWORK_VOLLEYBALL, "Vóleibol", "Red y trayectoria"),
        LocalDrillArtwork(ARTWORK_FUTSAL, "Futsal", "Triangulación y arco"),
        LocalDrillArtwork(ARTWORK_SHOOTING, "Lanzamiento", "Tiro y definición"),
        LocalDrillArtwork(ARTWORK_DEFENSE, "Defensa", "Marca y cobertura"),
        LocalDrillArtwork(ARTWORK_AGILITY, "Agilidad", "Conos y velocidad"),
        LocalDrillArtwork(ARTWORK_REST, "Hidratación", "Pausa y recuperación")
    )

    val VALID_ARTWORK_KEYS: Set<String> = LOCAL_ARTWORKS.map { it.key }.toSet()

    fun labelForKey(key: String): String =
        LOCAL_ARTWORKS.firstOrNull { it.key == key }?.label ?: "Sin ilustración"

    fun defaultKeyFor(type: TrainingBlockType, disciplineHint: String): String {
        if (type == TrainingBlockType.WARMUP) return ARTWORK_WARMUP
        if (type == TrainingBlockType.REST) return ARTWORK_REST
        val lower = disciplineHint.lowercase()
        return when {
            "basquet" in lower || "básquet" in lower || "basket" in lower -> ARTWORK_BASKETBALL
            "vole" in lower || "vóle" in lower || "volley" in lower -> ARTWORK_VOLLEYBALL
            "fut" in lower || "fút" in lower || "soccer" in lower -> ARTWORK_FUTSAL
            else -> ARTWORK_AGILITY
        }
    }
}

/**
 * Input sent to Firebase AI Logic to propose a structured training plan.
 * Contains strictly non-personal sports context — never names or identifiers of minors.
 */
data class AiTrainingPlanRequest(
    val disciplineName: String,
    val categoryLabel: String,
    val ageRangeLabel: String,
    val durationMinutes: Long,
    val focusObjective: String,
    val difficulty: ExerciseDifficulty,
    val availableMaterial: String,
    val groupSizeApprox: Int,
    val extraNotes: String = ""
)

data class AiTrainingPlanProposal(
    val title: String,
    val objective: String,
    val instructions: String,
    val disclaimer: String,
    val blocks: List<TrainingBlock>,
    val modelUsed: String
)

sealed interface TrainingPlannerAiUiState {
    data object Idle : TrainingPlannerAiUiState
    data object Loading : TrainingPlannerAiUiState
    data class Success(val proposal: AiTrainingPlanProposal) : TrainingPlannerAiUiState
    data class Error(val message: String) : TrainingPlannerAiUiState
}
