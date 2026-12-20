package com.example.util

import com.example.model.NotificationCategory
import com.example.model.NotificationPreference
import com.example.model.UserRole

enum class InstitutionalEventType(
    val labelEs: String,
    val notificationCategory: NotificationCategory,
    val defaultPriority: String
) {
    ANNOUNCEMENT_CREATED("Comunicado creado", NotificationCategory.ADMINISTRATIVE, "NORMAL"),
    CALL_UP_PUBLISHED("Convocatoria publicada", NotificationCategory.CALL_UPS, "HIGH"),
    SCHEDULE_MODIFIED("Horario modificado", NotificationCategory.SCHEDULE_CHANGE, "HIGH"),
    TRAINING_CREATED("Entrenamiento creado", NotificationCategory.TRAININGS, "NORMAL"),
    TRAINING_CANCELLED("Entrenamiento cancelado", NotificationCategory.SCHEDULE_CHANGE, "URGENT"),
    SESSION_FINISHED("Sesión finalizada", NotificationCategory.TRAININGS, "NORMAL"),
    ATTENDANCE_RECORDED("Asistencia registrada", NotificationCategory.ATTENDANCE, "LOW"),
    VIDEO_PUBLISHED("Vídeo publicado", NotificationCategory.VIDEOS, "NORMAL"),
    EVALUATION_APPROVED("Evaluación aprobada", NotificationCategory.EVALUATIONS, "NORMAL"),
    PAYMENT_PENDING("Pago pendiente", NotificationCategory.FINANCIAL, "HIGH"),
    PAYMENT_CONFIRMED("Pago confirmado", NotificationCategory.PAYMENT_CONFIRMATION, "HIGH"),
    TOURNAMENT_CREATED("Torneo creado", NotificationCategory.TOURNAMENTS, "NORMAL"),
    AI_ANALYSIS_APPROVED("Ranking IA aprobado", NotificationCategory.SPORTS, "NORMAL"),
    INVENTORY_LOW_STOCK("Stock bajo en inventario", NotificationCategory.ADMINISTRATIVE, "HIGH"),
    GUARDIAN_LINK_UPDATED("Vínculo de tutor actualizado", NotificationCategory.ADMINISTRATIVE, "HIGH"),
    ACHIEVEMENT_EARNED("Logro otorgado", NotificationCategory.ACHIEVEMENTS, "NORMAL")
}

data class InstitutionalEvent(
    val eventId: String,
    val type: InstitutionalEventType,
    val entityId: String,
    val entityTitle: String,
    val eventDateIso: String,
    val actorUid: String,
    val groupId: String = "",
    val disciplineId: String = "",
    val targetRole: UserRole? = null,
    val affectedUids: List<String> = emptyList(),
    val reason: String = "",
    val createdAtIso: String = ""
)

data class PlannedNotification(
    val dedupeKey: String,
    val recipientUid: String,
    val title: String,
    val message: String,
    val category: NotificationCategory,
    val priority: String,
    val relatedEntityType: String,
    val relatedEntityId: String,
    val eventDateLabel: String,
    val targetTab: String,
    val groupId: String = ""
)

data class CalendarHistoryEntry(
    val entityId: String,
    val eventDateIso: String,
    val actionLabel: String,
    val reason: String,
    val recordedAtIso: String
)

data class AutomationActionPlan(
    val eventDedupeKey: String,
    val alreadyProcessed: Boolean,
    val targetNotificationCategory: NotificationCategory,
    val priority: String,
    val shouldUpdateCalendar: Boolean,
    val shouldSuggestAnnouncement: Boolean,
    val announcementDraft: RenderedAnnouncementDraft?,
    val notifications: List<PlannedNotification>,
    val calendarHistoryEntry: CalendarHistoryEntry?
)

/**
 * Pure, event-driven institutional automation engine with deterministic deduplication.
 * Produces explicit action plans so repositories or callers never emit duplicate notifications
 * or mutate calendars silently without preserving history.
 */
object InstitutionalAutomationEngine {

    fun buildEventDedupeKey(
        type: InstitutionalEventType,
        entityId: String,
        eventDateIso: String = "",
        versionTag: String = ""
    ): String {
        val cleanEntity = entityId.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(48)
        val cleanDate = eventDateIso.trim().take(10)
        val cleanVer = versionTag.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(16)
        return listOf("evt", type.name.lowercase(), cleanEntity, cleanDate, cleanVer)
            .filter { it.isNotBlank() }
            .joinToString(":")
            .take(120)
    }

    fun buildDedupeKey(
        type: InstitutionalEventType,
        entityId: String,
        recipientUid: String,
        versionTag: String = ""
    ): String = SyncAndConflictPolicy.safeDeterministicDocId(
        prefix = "notif",
        type.name.lowercase(),
        entityId,
        recipientUid,
        versionTag,
        maxLen = 120
    )

    fun shouldNotify(
        preference: NotificationPreference?,
        category: NotificationCategory,
        isMandatory: Boolean = false
    ): Boolean = SyncAndConflictPolicy.canDeliverNotificationForPreference(preference, category, isMandatory)

    fun planActions(
        event: InstitutionalEvent,
        processedDedupeKeys: Set<String> = emptySet(),
        groupName: String = "",
        disciplineName: String = "",
        versionTag: String = ""
    ): AutomationActionPlan {
        val effectiveVersion = versionTag.ifBlank {
            if (event.type == InstitutionalEventType.SCHEDULE_MODIFIED) event.eventDateIso.take(10) else ""
        }
        val eventKey = buildEventDedupeKey(event.type, event.entityId, event.eventDateIso, effectiveVersion)
        if (eventKey in processedDedupeKeys) {
            return AutomationActionPlan(
                eventDedupeKey = eventKey,
                alreadyProcessed = true,
                targetNotificationCategory = event.type.notificationCategory,
                priority = event.type.defaultPriority,
                shouldUpdateCalendar = false,
                shouldSuggestAnnouncement = false,
                announcementDraft = null,
                notifications = emptyList(),
                calendarHistoryEntry = null
            )
        }

        val (title, message, targetTab) = buildCopy(event)
        val shouldUpdateCalendar = event.type in setOf(
            InstitutionalEventType.SCHEDULE_MODIFIED,
            InstitutionalEventType.TRAINING_CREATED,
            InstitutionalEventType.TRAINING_CANCELLED,
            InstitutionalEventType.CALL_UP_PUBLISHED,
            InstitutionalEventType.TOURNAMENT_CREATED
        )
        val shouldSuggestAnnouncement = event.type in setOf(
            InstitutionalEventType.TRAINING_CANCELLED,
            InstitutionalEventType.SCHEDULE_MODIFIED,
            InstitutionalEventType.CALL_UP_PUBLISHED
        )
        val draft = if (shouldSuggestAnnouncement) {
            val template = when (event.type) {
                InstitutionalEventType.TRAINING_CANCELLED -> AnnouncementTemplateType.CANCELLATION
                InstitutionalEventType.SCHEDULE_MODIFIED -> AnnouncementTemplateType.SCHEDULE_CHANGE
                else -> AnnouncementTemplateType.CALL_UP
            }
            AnnouncementTemplates.render(
                template = template,
                input = AnnouncementTemplateInput(
                    groupName = groupName.ifBlank { event.groupId.ifBlank { "Grupo asignado" } },
                    disciplineName = disciplineName.ifBlank { "Baloncesto" },
                    exactDateIso = event.eventDateIso.take(10),
                    reason = event.reason,
                    extraDetails = event.entityTitle
                )
            )
        } else {
            null
        }

        val seenKeys = processedDedupeKeys.toMutableSet()
        val planned = event.affectedUids
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .mapNotNull { recipient ->
                val key = buildDedupeKey(event.type, event.entityId, recipient, effectiveVersion)
                if (!seenKeys.add(key)) return@mapNotNull null
                PlannedNotification(
                    dedupeKey = key,
                    recipientUid = recipient,
                    title = title.take(160),
                    message = message.take(1000),
                    category = event.type.notificationCategory,
                    priority = event.type.defaultPriority,
                    relatedEntityType = entityTypeFor(event.type),
                    relatedEntityId = event.entityId.take(128),
                    eventDateLabel = event.eventDateIso.take(10),
                    targetTab = targetTab,
                    groupId = event.groupId.trim()
                )
            }

        val history = if (shouldUpdateCalendar) {
            CalendarHistoryEntry(
                entityId = event.entityId,
                eventDateIso = event.eventDateIso.take(10),
                actionLabel = event.type.labelEs,
                reason = event.reason.trim(),
                recordedAtIso = event.createdAtIso.ifBlank { event.eventDateIso }
            )
        } else {
            null
        }

        return AutomationActionPlan(
            eventDedupeKey = eventKey,
            alreadyProcessed = false,
            targetNotificationCategory = event.type.notificationCategory,
            priority = event.type.defaultPriority,
            shouldUpdateCalendar = shouldUpdateCalendar,
            shouldSuggestAnnouncement = shouldSuggestAnnouncement,
            announcementDraft = draft,
            notifications = planned,
            calendarHistoryEntry = history
        )
    }

    private fun entityTypeFor(type: InstitutionalEventType): String = when (type) {
        InstitutionalEventType.ANNOUNCEMENT_CREATED -> "announcements"
        InstitutionalEventType.CALL_UP_PUBLISHED -> "teamCallUps"
        InstitutionalEventType.TRAINING_CREATED -> "trainingPlans"
        InstitutionalEventType.SCHEDULE_MODIFIED,
        InstitutionalEventType.TRAINING_CANCELLED,
        InstitutionalEventType.SESSION_FINISHED -> "classSessions"
        InstitutionalEventType.ATTENDANCE_RECORDED -> "attendance"
        InstitutionalEventType.VIDEO_PUBLISHED -> "sportsTvItems"
        InstitutionalEventType.EVALUATION_APPROVED -> "sportEvaluations"
        InstitutionalEventType.PAYMENT_PENDING,
        InstitutionalEventType.PAYMENT_CONFIRMED -> "studentFees"
        InstitutionalEventType.TOURNAMENT_CREATED -> "tournaments"
        InstitutionalEventType.AI_ANALYSIS_APPROVED -> "playerRankings"
        InstitutionalEventType.INVENTORY_LOW_STOCK -> "inventoryItems"
        InstitutionalEventType.GUARDIAN_LINK_UPDATED -> "guardianLinks"
        InstitutionalEventType.ACHIEVEMENT_EARNED -> "studentAchievements"
    }

    private fun buildCopy(event: InstitutionalEvent): Triple<String, String, String> {
        val dateText = event.eventDateIso.take(10).ifBlank { "fecha programada" }
        val reasonSuffix = event.reason.trim().takeIf { it.isNotBlank() }?.let { " Motivo: $it." }.orEmpty()
        return when (event.type) {
            InstitutionalEventType.ANNOUNCEMENT_CREATED -> Triple(
                "Nuevo comunicado: ${event.entityTitle}",
                "Se publicó un comunicado institucional para el $dateText. Revísalo en Avisos.",
                "announcements"
            )
            InstitutionalEventType.CALL_UP_PUBLISHED -> Triple(
                "Convocatoria publicada: ${event.entityTitle}",
                "Has sido considerado en la convocatoria del $dateText.$reasonSuffix",
                "team_management"
            )
            InstitutionalEventType.TRAINING_CREATED -> Triple(
                "Nuevo entrenamiento: ${event.entityTitle}",
                "Se programó una sesión de entrenamiento para el $dateText.",
                "agenda"
            )
            InstitutionalEventType.SCHEDULE_MODIFIED -> Triple(
                "Cambio de horario ($dateText)",
                "Se actualizó únicamente la sesión ${event.entityTitle} del $dateText. Los demás días permanecen sin cambios.$reasonSuffix",
                "agenda"
            )
            InstitutionalEventType.TRAINING_CANCELLED -> Triple(
                "Entrenamiento cancelado ($dateText)",
                "Se canceló únicamente la sesión ${event.entityTitle} del $dateText. El resto del calendario no se modifica.$reasonSuffix",
                "agenda"
            )
            InstitutionalEventType.SESSION_FINISHED -> Triple(
                "Sesión finalizada: ${event.entityTitle}",
                "El entrenamiento del $dateText fue cerrado y registrado en el historial.",
                "agenda"
            )
            InstitutionalEventType.ATTENDANCE_RECORDED -> Triple(
                "Asistencia registrada ($dateText)",
                "Tu asistencia para ${event.entityTitle} del $dateText ya fue actualizada.",
                "agenda"
            )
            InstitutionalEventType.VIDEO_PUBLISHED -> Triple(
                "Nuevo vídeo en SPORTS TV",
                "Ya está disponible el material autorizado: ${event.entityTitle}.",
                "sports_tv"
            )
            InstitutionalEventType.EVALUATION_APPROVED -> Triple(
                "Evaluación deportiva registrada",
                "Se aprobó tu evaluación deportiva: ${event.entityTitle} ($dateText).",
                "performance"
            )
            InstitutionalEventType.PAYMENT_PENDING -> Triple(
                "Mensualidad pendiente: ${event.entityTitle}",
                "Tienes una cuota programada con vencimiento $dateText. Abre la app para ver los detalles.",
                "payments"
            )
            InstitutionalEventType.PAYMENT_CONFIRMED -> Triple(
                "Pago confirmado",
                "Se confirmó tu pago correspondiente a ${event.entityTitle}.",
                "payments"
            )
            InstitutionalEventType.TOURNAMENT_CREATED -> Triple(
                "Nuevo torneo: ${event.entityTitle}",
                "Se registró la competencia ${event.entityTitle} con inicio $dateText.",
                "tournaments"
            )
            InstitutionalEventType.AI_ANALYSIS_APPROVED -> Triple(
                "TOP deportivo aprobado",
                "El profesor aprobó y publicó el resumen deportivo: ${event.entityTitle}.",
                "progress"
            )
            InstitutionalEventType.INVENTORY_LOW_STOCK -> Triple(
                "Alerta de stock bajo: ${event.entityTitle}",
                "El artículo alcanzó el mínimo permitido.$reasonSuffix",
                "notifications"
            )
            InstitutionalEventType.GUARDIAN_LINK_UPDATED -> Triple(
                "Actualización de vínculo de tutor",
                "El estado del vínculo para ${event.entityTitle} fue actualizado.$reasonSuffix",
                "notifications"
            )
            InstitutionalEventType.ACHIEVEMENT_EARNED -> Triple(
                "Nuevo reconocimiento deportivo",
                "Se aprobó el logro '${event.entityTitle}'. Revísalo en tu perfil deportivo.",
                "progress"
            )
        }
    }
}
