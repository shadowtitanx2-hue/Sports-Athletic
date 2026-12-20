package com.example.util

import com.example.model.AnnouncementPriority
import com.example.model.TargetAudience

enum class AnnouncementTemplateType(
    val labelEs: String,
    val defaultPriority: AnnouncementPriority,
    val defaultRequiresAck: Boolean
) {
    SCHEDULE_CHANGE("Cambio de horario", AnnouncementPriority.IMPORTANT, true),
    CANCELLATION("Cancelación", AnnouncementPriority.MANDATORY, true),
    TRAINING_REMINDER("Recordatorio de entrenamiento", AnnouncementPriority.INFO, false),
    TOURNAMENT_REMINDER("Recordatorio de torneo", AnnouncementPriority.IMPORTANT, false),
    CALL_UP("Convocatoria", AnnouncementPriority.IMPORTANT, true),
    ADMIN_REMINDER("Recordatorio administrativo", AnnouncementPriority.INFO, false),
    VIDEO_PUBLISHED("Publicación de vídeo", AnnouncementPriority.INFO, false)
}

data class AnnouncementTemplateInput(
    val groupName: String = "",
    val disciplineName: String = "Baloncesto",
    val exactDateIso: String = "",
    val timeRange: String = "",
    val venue: String = "",
    val reason: String = "",
    val extraDetails: String = "",
    val targetAudience: TargetAudience = TargetAudience.GROUP
)

data class RenderedAnnouncementDraft(
    val template: AnnouncementTemplateType,
    val exactDateIso: String,
    val dateValid: Boolean,
    val title: String,
    val body: String,
    val reason: String,
    val instructions: String,
    val priority: AnnouncementPriority,
    val requiresAck: Boolean
)

/**
 * Reusable institutional announcement templates bound strictly to an exact YYYY-MM-DD date.
 * Always requires human review before publishing.
 */
object AnnouncementTemplates {
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun isValidIsoDate(dateIso: String): Boolean {
        val clean = dateIso.trim()
        if (!ISO_DATE_REGEX.matches(clean)) return false
        val month = clean.substring(5, 7).toIntOrNull() ?: return false
        val day = clean.substring(8, 10).toIntOrNull() ?: return false
        return month in 1..12 && day in 1..31
    }

    fun render(
        template: AnnouncementTemplateType,
        input: AnnouncementTemplateInput
    ): RenderedAnnouncementDraft {
        val exactDate = input.exactDateIso.trim().take(10)
        val validDate = isValidIsoDate(exactDate)
        val dateDisplay = if (validDate) exactDate else "[DEFINIR FECHA YYYY-MM-DD]"
        val group = input.groupName.trim().ifBlank { "la academia" }
        val discipline = input.disciplineName.trim().ifBlank { "Baloncesto" }
        val timePart = input.timeRange.trim().takeIf { it.isNotBlank() }?.let { " en el horario $it" }.orEmpty()
        val venuePart = input.venue.trim().takeIf { it.isNotBlank() }?.let { " Sede: $it." }.orEmpty()
        val reasonClean = input.reason.trim()
        val extraClean = input.extraDetails.trim()
        val scopeGuard = "Nota importante: este aviso aplica exclusivamente a la fecha exacta $dateDisplay y no modifica automáticamente otros días del calendario."

        val (title, body, instructions) = when (template) {
            AnnouncementTemplateType.SCHEDULE_CHANGE -> Triple(
                "Cambio de horario — $group ($dateDisplay)",
                buildString {
                    appendLine("Informamos un ajuste puntual en el entrenamiento de $discipline para $group correspondiente únicamente al $dateDisplay$timePart.$venuePart")
                    if (reasonClean.isNotBlank()) appendLine("\nMotivo: $reasonClean.")
                    if (extraClean.isNotBlank()) appendLine("\nDetalle: $extraClean")
                    append("\n$scopeGuard")
                },
                "Verifica la nueva hora en tu agenda y llega 10 minutos antes."
            )
            AnnouncementTemplateType.CANCELLATION -> Triple(
                "Cancelación de entrenamiento — $group ($dateDisplay)",
                buildString {
                    appendLine("Se comunica la suspensión de la sesión de $discipline para $group del día $dateDisplay.$venuePart")
                    if (reasonClean.isNotBlank()) appendLine("\nMotivo: $reasonClean.")
                    if (extraClean.isNotBlank()) appendLine("\nDetalle adicional: $extraClean")
                    append("\n$scopeGuard")
                },
                "Revisa el calendario institucional para confirmar la siguiente sesión programada."
            )
            AnnouncementTemplateType.TRAINING_REMINDER -> Triple(
                "Recordatorio de entrenamiento — $group ($dateDisplay)",
                buildString {
                    appendLine("Recordamos a $group su entrenamiento de $discipline el día $dateDisplay$timePart.$venuePart")
                    if (extraClean.isNotBlank()) appendLine("\nObservaciones: $extraClean")
                    append("\n$scopeGuard")
                },
                "Asistir con uniforme deportivo, calzado adecuado e hidratación personal."
            )
            AnnouncementTemplateType.TOURNAMENT_REMINDER -> Triple(
                "Recordatorio de torneo — $discipline ($dateDisplay)",
                buildString {
                    appendLine("Recordamos la jornada de torneo programada para $group el $dateDisplay$timePart.$venuePart")
                    if (extraClean.isNotBlank()) appendLine("\nDetalle del encuentro: $extraClean")
                    append("\n$scopeGuard")
                },
                "Confirmar asistencia con el profesor y presentar puntualidad en la sede."
            )
            AnnouncementTemplateType.CALL_UP -> Triple(
                "Convocatoria oficial — $group ($dateDisplay)",
                buildString {
                    appendLine("Se ha publicado la convocatoria de $discipline para $group correspondiente al $dateDisplay$timePart.$venuePart")
                    if (extraClean.isNotBlank()) appendLine("\nIndicaciones: $extraClean")
                    append("\n$scopeGuard")
                },
                "Ingresa al módulo de Convocatorias y Alineaciones para revisar tu estado."
            )
            AnnouncementTemplateType.ADMIN_REMINDER -> Triple(
                "Recordatorio administrativo ($dateDisplay)",
                buildString {
                    appendLine("Aviso institucional de Sports Athletic Lambayeque con fecha de referencia $dateDisplay.")
                    if (reasonClean.isNotBlank()) appendLine("\nAsunto: $reasonClean.")
                    if (extraClean.isNotBlank()) appendLine("\nDetalle: $extraClean")
                    append("\n$scopeGuard")
                },
                "Ante consultas, utiliza el canal oficial de solicitudes dentro de la aplicación."
            )
            AnnouncementTemplateType.VIDEO_PUBLISHED -> Triple(
                "Nuevo material en SPORTS TV — $group ($dateDisplay)",
                buildString {
                    appendLine("Ya se encuentra disponible un nuevo vídeo formativo de $discipline publicado el $dateDisplay para $group.")
                    if (extraClean.isNotBlank()) appendLine("\nContenido: $extraClean")
                    append("\n$scopeGuard")
                },
                "Accede a SPORTS TV desde tu panel para visualizar el material autorizado."
            )
        }

        return RenderedAnnouncementDraft(
            template = template,
            exactDateIso = exactDate,
            dateValid = validDate,
            title = title.take(160),
            body = body.take(4000),
            reason = reasonClean,
            instructions = instructions,
            priority = template.defaultPriority,
            requiresAck = template.defaultRequiresAck
        )
    }
}
