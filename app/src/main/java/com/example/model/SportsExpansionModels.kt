package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class IncidentSeverity(val spanishLabel: String) {
    LOW("Leve"),
    MEDIUM("Moderada"),
    HIGH("Alta")
}

enum class IncidentStatus(val spanishLabel: String) {
    OPEN("Abierta"),
    IN_FOLLOW_UP("En seguimiento"),
    RESOLVED("Resuelta")
}

enum class AchievementCategory(val spanishLabel: String) {
    ATTENDANCE("Asistencia"),
    PUNCTUALITY("Puntualidad"),
    CONSTANCY("Constancia"),
    PARTICIPATION("Participación destacada"),
    OBJECTIVE("Objetivo alcanzado"),
    TRAINING_GOAL("Meta de entrenamiento"),
    TOURNAMENT("Torneo y competición"),
    SPORT_MERIT("Mérito deportivo")
}

enum class BadgeTier(val spanishLabel: String) {
    BRONZE("Bronce"),
    SILVER("Plata"),
    GOLD("Oro"),
    PLATINUM("Platino")
}

enum class AchievementApprovalStatus(val spanishLabel: String) {
    PENDING("Pendiente de aprobación"),
    APPROVED("Aprobado"),
    REJECTED("Rechazado")
}

enum class StudentRequestType(val spanishLabel: String) {
    ABSENCE_JUSTIFICATION("Justificación de inasistencia"),
    PROFILE_UPDATE("Actualización de información"),
    ADMIN_INQUIRY("Solicitud administrativa")
}

enum class StudentRequestStatus(val spanishLabel: String) {
    PENDING("Pendiente"),
    IN_REVIEW("En revisión"),
    APPROVED("Aprobada"),
    REJECTED("Rechazada")
}

enum class DocumentCategory(val spanishLabel: String) {
    REGULATION("Reglamento"),
    BULLETIN("Comunicado oficial"),
    MATERIAL("Material deportivo"),
    POLICY("Normativa institucional")
}

enum class FeeStatus(val spanishLabel: String, val canonicalCode: String) {
    PENDIENTE("PENDIENTE", "PENDING"),
    PAGADO("PAGADO", "PAID"),
    VENCIDO("VENCIDO", "OVERDUE"),
    EN_REVISION("EN REVISIÓN", "UNDER_REVIEW"),
    RECHAZADO("RECHAZADO", "REJECTED")
}

enum class PaymentMethodType(val spanishLabel: String) {
    NONE("Sin registrar"),
    IZIPAY("Izipay"),
    MANUAL_CASH("Efectivo (Admin)"),
    MANUAL_TRANSFER("Transferencia (Admin)"),
    MANUAL_YAPE_PLIN("Yape / Plin (Admin)"),
    SCHOLARSHIP_EXEMPT("Beca / Exoneración")
}

enum class IzipayTxStatus(val spanishLabel: String) {
    INITIATED("INICIADA"),
    PAID("APROBADA"),
    UNPAID("NO PAGADA"),
    FAILED("RECHAZADA"),
    CANCELLED("CANCELADA")
}

enum class NotificationCategory(val spanishLabel: String) {
    SPORTS("Deportiva"),
    ADMINISTRATIVE("Institucional"),
    FINANCIAL("Mensualidades"),
    EVENT("Evento"),
    REMINDER("Recordatorio"),
    SCHEDULE_CHANGE("Cambio de horario"),
    PAYMENT_CONFIRMATION("Confirmación de pago"),
    TRAININGS("Entrenamientos"),
    ATTENDANCE("Asistencia"),
    TOURNAMENTS("Torneos"),
    CALL_UPS("Convocatorias"),
    VIDEOS("Vídeos"),
    EVALUATIONS("Evaluaciones"),
    ACHIEVEMENTS("Logros"),
    CALENDAR("Calendario")
}

enum class SportsTopCategory(val spanishLabel: String) {
    GENERAL("TOP General"),
    ATTENDANCE("TOP Asistencia"),
    CONSTANCY("TOP Constancia"),
    PUNCTUALITY("TOP Puntualidad"),
    PARTICIPATION("TOP Participación"),
    PROGRESS("TOP Progreso deportivo"),
    RECOGNITIONS("TOP Reconocimientos")
}

object SportEvaluationPresets {
    val basketballCriteria: List<String> = listOf(
        "Fundamentos del baloncesto",
        "Coordinación deportiva",
        "Comprensión táctica",
        "Participación",
        "Trabajo en equipo",
        "Ejecución de ejercicios",
        "Cumplimiento de objetivos"
    )
}

@Keep
@IgnoreExtraProperties
data class SportEvaluation(
    @DocumentId val id: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val periodLabel: String = "",
    val evaluationDate: String = "",
    val technicalScore: Double = 0.0,
    val tacticalScore: Double = 0.0,
    val physicalScore: Double = 0.0,
    val attitudeScore: Double = 0.0,
    val overallScore: Double = 0.0,
    val objectiveSummary: String = "",
    val observations: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TrainingPlan(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val disciplineId: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val planDate: String = "",
    val title: String = "",
    val objective: String = "",
    val activitiesSummary: String = "",
    val durationMinutes: Long = 90L,
    val status: String = "ACTIVE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    val disciplineName: String = "",
    val instructions: String = "",
    val blocks: List<TrainingBlock> = emptyList(),
    @get:PropertyName("isTemplate") @field:PropertyName("isTemplate") val isTemplate: Boolean = false,
    val templateName: String = "",
    val sourcePlanId: String = "",
    val aiGenerated: Boolean = false,
    val aiModelUsed: String = "",
    val approvalStatus: String = TrainingPlanApprovalStatus.APPROVED.name,
    val approvedByUid: String = "",
    val approvedByName: String = "",
    val cancelReason: String = ""
) {
    val parsedStatus: TrainingPlanStatus get() = safeEnum(status, TrainingPlanStatus.ACTIVE)
    val parsedApprovalStatus: TrainingPlanApprovalStatus
        get() = safeEnum(approvalStatus, TrainingPlanApprovalStatus.APPROVED)
    val orderedBlocks: List<TrainingBlock> get() = blocks.sortedBy { it.order }
    val totalBlockMinutes: Long get() = blocks.sumOf { it.durationMinutes.coerceAtLeast(0L) }
    val isPendingTeacherApproval: Boolean
        get() = !isTemplate && parsedApprovalStatus == TrainingPlanApprovalStatus.PENDING_REVIEW
}

@Keep
@IgnoreExtraProperties
data class SportIncident(
    @DocumentId val id: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val coachUid: String = "",
    val incidentDate: String = "",
    val title: String = "",
    val description: String = "",
    val severity: String = IncidentSeverity.LOW.name,
    val followUpNotes: String = "",
    val status: String = IncidentStatus.OPEN.name,
    val tournamentId: String = "",
    val matchId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedSeverity: IncidentSeverity get() = safeEnum(severity, IncidentSeverity.LOW)
    val parsedStatus: IncidentStatus get() = safeEnum(status, IncidentStatus.OPEN)
}

@Keep
@IgnoreExtraProperties
data class StudentAchievement(
    @DocumentId val id: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val groupId: String = "",
    val disciplineId: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = AchievementCategory.ATTENDANCE.name,
    val periodLabel: String = "",
    val awardedByUid: String = "",
    val awardedByName: String = "",
    val awardedDate: String = "",
    val badgeTier: String = BadgeTier.GOLD.name,
    val seasonLabel: String = "2026",
    val eventLabel: String = "",
    val approvalStatus: String = AchievementApprovalStatus.APPROVED.name,
    val published: Boolean = true,
    val hallOfFame: Boolean = false,
    val approvedByUid: String = "",
    val approvedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedCategory: AchievementCategory get() = safeEnum(category, AchievementCategory.ATTENDANCE)
    val parsedTier: BadgeTier get() = safeEnum(badgeTier, BadgeTier.GOLD)
    val parsedApprovalStatus: AchievementApprovalStatus get() = safeEnum(approvalStatus, AchievementApprovalStatus.APPROVED)
}

@Keep
@IgnoreExtraProperties
data class StudentRequest(
    @DocumentId val id: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val groupId: String = "",
    val requestType: String = StudentRequestType.ADMIN_INQUIRY.name,
    val subject: String = "",
    val details: String = "",
    val relatedDate: String = "",
    val status: String = StudentRequestStatus.PENDING.name,
    val resolutionNotes: String = "",
    val reviewedByUid: String = "",
    val reviewedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: StudentRequestType get() = safeEnum(requestType, StudentRequestType.ADMIN_INQUIRY)
    val parsedStatus: StudentRequestStatus get() = safeEnum(status, StudentRequestStatus.PENDING)
}

@Keep
@IgnoreExtraProperties
data class InstitutionalDocument(
    @DocumentId val id: String = "",
    val title: String = "",
    val summary: String = "",
    val contentBody: String = "",
    val category: String = DocumentCategory.REGULATION.name,
    val audience: String = TargetAudience.ALL.name,
    val externalUrl: String = "",
    val versionLabel: String = "v1.0",
    val active: Boolean = true,
    val uploadedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCategory: DocumentCategory get() = safeEnum(category, DocumentCategory.REGULATION)
}

@Keep
@IgnoreExtraProperties
data class StudentFee(
    @DocumentId val id: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val month: Long = 1L,
    val year: Long = 2026L,
    val originalAmountPen: Double = 70.0,
    val discountAmountPen: Double = 0.0,
    val discountReason: String = "",
    @get:PropertyName("isScholarshipExempt") @field:PropertyName("isScholarshipExempt") val isScholarshipExempt: Boolean = false,
    val finalAmountPen: Double = 70.0,
    val dueDate: String = "",
    val status: String = FeeStatus.PENDIENTE.name,
    val paidAtLabel: String = "",
    val paymentMethod: String = PaymentMethodType.NONE.name,
    val transactionRef: String = "",
    val receiptNote: String = "",
    val confirmedByUid: String = "",
    val confirmedByName: String = "",
    val rejectionReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: FeeStatus get() = safeEnum(status, FeeStatus.PENDIENTE)
    val parsedPaymentMethod: PaymentMethodType get() = safeEnum(paymentMethod, PaymentMethodType.NONE)

    fun effectiveStatus(todayIso: String): FeeStatus {
        return if (parsedStatus == FeeStatus.PENDIENTE && dueDate.isNotBlank() && dueDate < todayIso) {
            FeeStatus.VENCIDO
        } else {
            parsedStatus
        }
    }
}

@Keep
@IgnoreExtraProperties
data class IzipayTransaction(
    @DocumentId val id: String = "",
    val feeId: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val orderId: String = "",
    val merchantId: String = "",
    val amountPen: Double = 0.0,
    val currency: String = "PEN",
    val status: String = IzipayTxStatus.INITIATED.name,
    val paymentMethodLabel: String = "IZIPAY",
    val externalTransactionId: String = "",
    val krHashVerified: Boolean = false,
    val confirmationSource: String = "NONE",
    val errorDetail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: IzipayTxStatus get() = safeEnum(status, IzipayTxStatus.INITIATED)
}

@Keep
@IgnoreExtraProperties
data class UserNotification(
    @DocumentId val id: String = "",
    val recipientUid: String = "",
    val title: String = "",
    val message: String = "",
    val category: String = NotificationCategory.ADMINISTRATIVE.name,
    @get:PropertyName("isRead") @field:PropertyName("isRead") val isRead: Boolean = false,
    val relatedEntityType: String = "",
    val relatedEntityId: String = "",
    val eventDateLabel: String = "",
    val dedupeKey: String = "",
    val targetTab: String = "",
    val deepLinkEntityId: String = "",
    val priority: String = "NORMAL",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedCategory: NotificationCategory get() = safeEnum(category, NotificationCategory.ADMINISTRATIVE)
}

@Keep
@IgnoreExtraProperties
data class NotificationDispatchLog(
    @DocumentId val id: String = "",
    val type: String = "",
    val triggerType: String = "",
    val eventType: String = "",
    val recipientUid: String = "",
    val targetUid: String = "",
    val title: String = "",
    val category: String = "",
    val status: String = "",
    val dedupeKey: String = "",
    val channel: String = "FCM",
    val targetEntityId: String = "",
    val entityId: String = "",
    val sentCount: Long = 0L,
    val acceptedByFcm: Long = 0L,
    val totalTokens: Long = 0L,
    val failedCount: Long = 0L,
    val invalidTokenCount: Long = 0L,
    val publisherIncluded: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SportsTopEntry(
    @DocumentId val id: String = "",
    val studentUid: String = "",
    val displayName: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val periodLabel: String = "",
    val attendanceRate: Double = 0.0,
    val constancyStreak: Long = 0L,
    val punctualityRate: Double = 0.0,
    val participationScore: Double = 0.0,
    val progressScore: Double = 0.0,
    val recognitionsCount: Long = 0L,
    val visibleToStudents: Boolean = true,
    val visibleToTeachers: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class RankingHistorySnapshot(
    val periodLabel: String,
    val studentUid: String,
    val displayName: String,
    val rank: Int,
    val participationScore: Double,
    val recordedAtIso: String
)

data class UnifiedCalendarItem(
    val id: String,
    val dateIso: String,
    val timeLabel: String,
    val title: String,
    val subtitle: String,
    val typeLabel: String,
    val isHighlight: Boolean = false,
    val groupId: String = "",
    val disciplineId: String = "",
    val categoryKey: String = ""
)
