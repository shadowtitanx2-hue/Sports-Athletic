package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class ChallengeScope(val spanishLabel: String) {
    INDIVIDUAL("Individual"),
    GROUP("Grupal")
}

enum class ChallengeStatus(val spanishLabel: String) {
    ACTIVE("Activo"),
    COMPLETED("Completado"),
    CANCELLED("Cancelado")
}

@Keep
@IgnoreExtraProperties
data class AcademyChallenge(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val scope: String = ChallengeScope.GROUP.name,
    val status: String = ChallengeStatus.ACTIVE.name,
    val disciplineId: String = "",
    val disciplineName: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val targetMetric: String = "Sesiones completadas",
    val targetValue: Double = 10.0,
    val currentValue: Double = 0.0,
    val unitLabel: String = "uds",
    val startDate: String = "",
    val endDate: String = "",
    val rewardTitle: String = "",
    val coachUid: String = "",
    val createdByUid: String = "",
    val createdByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedScope: ChallengeScope get() = safeEnum(scope, ChallengeScope.GROUP)
    val parsedStatus: ChallengeStatus get() = safeEnum(status, ChallengeStatus.ACTIVE)
    val progressFraction: Float
        get() = if (targetValue <= 0.0) 0f else (currentValue / targetValue).toFloat().coerceIn(0f, 1f)
}

@Keep
@IgnoreExtraProperties
data class ChallengeParticipation(
    @DocumentId val id: String = "",
    val challengeId: String = "",
    val groupId: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val progressValue: Double = 0.0,
    val completed: Boolean = false,
    val note: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class SportsTvContentType(val spanishLabel: String) {
    STATISTICAL_LIVE("En vivo estadístico"),
    REAL_STREAM("Transmisión audiovisual"),
    RECAP_RECORDED("Resumen / Grabación")
}

enum class SportsTvVisibility(val spanishLabel: String) {
    PUBLIC("Público"),
    MEMBERS("Solo miembros"),
    GROUP("Solo grupo")
}

enum class SportsTvCategory(val spanishLabel: String) {
    ALL("Todas"),
    FUNDAMENTALS("Fundamentos"),
    BASKETBALL_TECHNIQUE("Técnica individual"),
    COLLECTIVE_TECHNIQUE("Técnica colectiva"),
    TACTICS("Táctica"),
    EXERCISES("Ejercicios"),
    WARM_UP("Calentamiento"),
    TRAININGS("Entrenamientos"),
    COMPETITIONS("Competiciones"),
    RECAPS("Resúmenes"),
    EDUCATIONAL("Material educativo"),
    HIGHLIGHTS("Momentos destacados");

    companion object {
        fun infer(title: String, summary: String, contentType: SportsTvContentType): SportsTvCategory {
            val text = "$title $summary".lowercase()
            return when {
                "destacad" in text || "highlight" in text || "jugada" in text -> HIGHLIGHTS
                "calentam" in text || "movilidad" in text || "activaci" in text -> WARM_UP
                "táctic" in text || "tactic" in text || "sistema" in text || "zona" in text -> TACTICS
                "colectiv" in text || "en equipo" in text || "pick and roll" in text || "corte" in text -> COLLECTIVE_TECHNIQUE
                "fundament" in text || "bote" in text || "pase" in text || "defens" in text -> FUNDAMENTALS
                "técnic" in text || "tiro" in text || "mecánic" in text -> BASKETBALL_TECHNIQUE
                "ejercic" in text || "drill" in text -> EXERCISES
                "educat" in text || "charla" in text || "reglamento" in text -> EDUCATIONAL
                "torneo" in text || "partido" in text || "compet" in text || "liga" in text -> COMPETITIONS
                "entrenam" in text || "sesión" in text -> TRAININGS
                contentType == SportsTvContentType.RECAP_RECORDED -> RECAPS
                contentType == SportsTvContentType.STATISTICAL_LIVE -> COMPETITIONS
                else -> TRAININGS
            }
        }
    }
}

enum class SportsTvLifecycleStatus(val spanishLabel: String) {
    DRAFT("Borrador"),
    PROCESSING("Procesando"),
    PENDING_REVIEW("Pendiente de revisión"),
    APPROVED("Aprobado"),
    PUBLISHED("Publicado"),
    REJECTED("Rechazado"),
    ARCHIVED("Archivado")
}

@Keep
@IgnoreExtraProperties
data class SportsTvItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val summary: String = "",
    val contentType: String = SportsTvContentType.RECAP_RECORDED.name,
    val visibility: String = SportsTvVisibility.MEMBERS.name,
    val disciplineId: String = "",
    val disciplineName: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val linkedSessionId: String = "",
    val linkedMatchId: String = "",
    val externalUrl: String = "",
    val thumbnailUrl: String = "",
    val durationLabel: String = "",
    val category: String = "",
    val lifecycleStatus: String = "",
    val eventDate: String = "",
    @get:PropertyName("isLiveNow") @field:PropertyName("isLiveNow") val isLiveNow: Boolean = false,
    val published: Boolean = true,
    val containsMinors: Boolean = true,
    val consentVerified: Boolean = false,
    val minorStreamBlocked: Boolean = true,
    val processingStatus: String = "",
    val storageStatus: String = "",
    val sharedAcrossDevices: Boolean = false,
    val retentionPolicyDays: Long = 180L,
    val guardianVisible: Boolean = false,
    val createdByUid: String = "",
    val createdByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: SportsTvContentType get() = safeEnum(contentType, SportsTvContentType.RECAP_RECORDED)
    val parsedVisibility: SportsTvVisibility get() = safeEnum(visibility, SportsTvVisibility.MEMBERS)
    val resolvedCategory: SportsTvCategory
        get() = SportsTvCategory.entries.firstOrNull {
            it != SportsTvCategory.ALL && it.name.equals(category.trim(), ignoreCase = true)
        } ?: SportsTvCategory.infer(title, summary, parsedType)
    val resolvedLifecycleStatus: SportsTvLifecycleStatus
        get() {
            val explicit = SportsTvLifecycleStatus.entries.firstOrNull {
                it.name.equals(lifecycleStatus.trim(), ignoreCase = true)
            }
            if (explicit != null) return explicit
            return when {
                published -> SportsTvLifecycleStatus.PUBLISHED
                createdByUid.isNotBlank() -> SportsTvLifecycleStatus.PENDING_REVIEW
                else -> SportsTvLifecycleStatus.DRAFT
            }
        }
}
