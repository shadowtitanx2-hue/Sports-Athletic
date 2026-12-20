package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole {
    SUPER_ADMIN,
    ADMIN,
    TEACHER,
    STUDENT,
    PARENT,
    GUEST;

    val isAdminAccess: Boolean get() = this == SUPER_ADMIN || this == ADMIN
    val isSuperAdmin: Boolean get() = this == SUPER_ADMIN

    val spanishLabel: String
        get() = when (this) {
            SUPER_ADMIN -> "SUPER_ADMIN"
            ADMIN -> "ADMIN"
            TEACHER -> "PROFESOR"
            STUDENT -> "ALUMNO"
            PARENT -> "APODERADO"
            GUEST -> "INVITADO"
        }

    companion object {
        fun fromRaw(raw: String?): UserRole {
            val clean = raw?.trim()?.uppercase()
                ?.replace('-', '_')
                ?.replace(Regex("\\s+"), "_")
                .orEmpty()
            return when (clean) {
                "SUPER_ADMIN", "SUPERADMIN" -> SUPER_ADMIN
                "ADMIN", "ADMINISTRADOR" -> ADMIN
                "TEACHER", "PROFESOR" -> TEACHER
                "STUDENT", "ALUMNO" -> STUDENT
                "PARENT", "APODERADO", "TUTOR" -> PARENT
                "GUEST", "INVITADO", "" -> GUEST
                else -> entries.firstOrNull { it.name == clean } ?: GUEST
            }
        }
    }
}

enum class AccountStatus {
    ACTIVE,
    SUSPENDED,
    INACTIVE;

    val spanishLabel: String
        get() = when (this) {
            ACTIVE -> "ACTIVO"
            SUSPENDED -> "SUSPENDIDO"
            INACTIVE -> "INACTIVO"
        }

    companion object {
        fun fromRaw(raw: String?): AccountStatus {
            val clean = raw?.trim()?.uppercase()
                ?.replace('-', '_')
                ?.replace(Regex("\\s+"), "_")
                .orEmpty()
            return when (clean) {
                "ACTIVE", "ACTIVO" -> ACTIVE
                "SUSPENDED", "SUSPENDIDO" -> SUSPENDED
                "INACTIVE", "INACTIVO" -> INACTIVE
                else -> INACTIVE
            }
        }
    }
}

enum class SessionStatus(val spanishLabel: String) {
    SCHEDULED("Programada"),
    IN_PROGRESS("En curso"),
    FINISHED("Completada"),
    MODIFIED("Reprogramada"),
    CANCELLED("Cancelada")
}
enum class AttendanceStatus { PRESENT, ABSENT, LATE, EXCUSED }
enum class AnnouncementPriority { INFO, IMPORTANT, URGENT, MANDATORY }
enum class TargetAudience { ALL, STUDENTS, TEACHERS, GROUP, CATEGORY, DISCIPLINE }
enum class DeliveryStatus { PENDING, DELIVERED, OPENED, CONFIRMED, FAILED }
enum class EnrollmentStatus { NEW, IN_REVIEW, APPROVED, REJECTED, WAITLIST }
enum class ChangeRequestStatus { PENDING, APPROVED, REJECTED }
enum class EventStatus { DRAFT, PUBLISHED, CANCELLED, COMPLETED }

inline fun <reified T : Enum<T>> safeEnum(raw: String?, default: T): T {
    val clean = raw?.trim()?.uppercase().orEmpty()
    return enumValues<T>().firstOrNull { it.name == clean } ?: default
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val nombres: String = "",
    val apellidos: String = "",
    val phone: String = "",
    val role: String = UserRole.GUEST.name,
    val status: String = AccountStatus.ACTIVE.name,
    val activationStatus: String = "ACTIVATED",
    val groupId: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val inviteId: String = "",
    val specialty: String = "",
    val suspendedReason: String = "",
    val invitedByUid: String = "",
    val accessCodeHash: String = "",
    val mustResetAccessCode: Boolean = false,
    val lastLoginAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedRole: UserRole get() = UserRole.fromRaw(role)
    val parsedStatus: AccountStatus get() = AccountStatus.fromRaw(status)
    val isSuperAdminAccount: Boolean
        get() = parsedRole == UserRole.SUPER_ADMIN || email.trim().lowercase() == "eltails9000@gmail.com"
    val isActiveSuperAdmin: Boolean
        get() = parsedStatus == AccountStatus.ACTIVE &&
            (parsedRole == UserRole.SUPER_ADMIN || (role.isBlank() && email.trim().lowercase() == "eltails9000@gmail.com"))
    val isPendingActivation: Boolean
        get() = activationStatus == "PENDING_ACTIVATION" || mustResetAccessCode
    val fullName: String
        get() = listOf(nombres, apellidos)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { if (isSuperAdminAccount) "Administrador principal" else email }
}

@Keep
@IgnoreExtraProperties
data class MemberInvite(
    @DocumentId val id: String = "",
    val email: String = "",
    val nombres: String = "",
    val apellidos: String = "",
    val role: String = UserRole.STUDENT.name,
    val groupId: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val codeHash: String = "",
    val status: String = "PENDING",
    val claimedByUid: String = "",
    val createdByUid: String = "",
    val linkedStudentUid: String = "",
    val linkedStudentName: String = "",
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserCreationQuota(
    @DocumentId val id: String = "",
    val creatorUid: String = "",
    val creatorRole: String = UserRole.GUEST.name,
    val maximumUsers: Int = 3,
    val currentUsers: Int = 0,
    val remainingUsers: Int = 3,
    val lastInviteId: String = "",
    val lastOperation: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminAccessCode(
    @DocumentId val id: String = "",
    val email: String = "",
    val codeHash: String = "",
    val requireOnLogin: Boolean = true,
    val lockedBySuperAdmin: Boolean = false,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudentProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nombres: String = "",
    val apellidos: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val coachUid: String = "",
    val guardianSummary: String = "",
    val status: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val fullName: String get() = "$nombres $apellidos".trim()
}

@Keep
@IgnoreExtraProperties
data class TeacherProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nombres: String = "",
    val apellidos: String = "",
    val specialty: String = "",
    val status: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val fullName: String get() = "$nombres $apellidos".trim()
}

@Keep
@IgnoreExtraProperties
data class Discipline(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val publicInfo: String = "",
    val imageUrl: String = "",
    val configNotes: String = "",
    val status: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Category(
    @DocumentId val id: String = "",
    val name: String = "",
    val ageRangeLabel: String = "",
    val description: String = "",
    val requirements: String = "",
    val status: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TrainingGroup(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val additionalCoachUids: List<String> = emptyList(),
    val facilityId: String = "",
    val facilityName: String = "",
    val capacity: Long = 20L,
    val studentUids: List<String> = emptyList(),
    val status: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Facility(
    @DocumentId val id: String = "",
    val name: String = "",
    val address: String = "",
    val district: String = "",
    val capacity: Long = 40L,
    val status: String = AccountStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ScheduleTemplate(
    @DocumentId val id: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val groupId: String = "",
    val groupName: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val facilityId: String = "",
    val facilityName: String = "",
    val dayOfWeek: Long = 1L,
    val startMinutes: Long = 1080L,
    val endMinutes: Long = 1140L,
    val capacity: Long = 20L,
    val status: String = "ACTIVE",
    val adminNotes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ClassSession(
    @DocumentId val id: String = "",
    val templateId: String = "",
    val sessionDate: String = "",
    val startMinutes: Long = 1080L,
    val endMinutes: Long = 1140L,
    val groupId: String = "",
    val groupName: String = "",
    val disciplineId: String = "",
    val categoryId: String = "",
    val coachUid: String = "",
    val coachName: String = "",
    val facilityId: String = "",
    val facilityName: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = SessionStatus.SCHEDULED.name,
    val cancelReason: String = "",
    val notes: String = "",
    val originalSessionId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: SessionStatus get() = safeEnum(status, SessionStatus.SCHEDULED)
}

@Keep
@IgnoreExtraProperties
data class ScheduleChangeRequest(
    @DocumentId val id: String = "",
    val sessionId: String = "",
    val groupId: String = "",
    val requestedByUid: String = "",
    val requestedByName: String = "",
    val proposedDate: String = "",
    val proposedStartMinutes: Long = 1080L,
    val proposedEndMinutes: Long = 1140L,
    val reason: String = "",
    val status: String = ChangeRequestStatus.PENDING.name,
    val reviewedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AttendanceRecord(
    @DocumentId val id: String = "",
    val sessionId: String = "",
    val sessionDate: String = "",
    val groupId: String = "",
    val studentUid: String = "",
    val studentName: String = "",
    val coachUid: String = "",
    val status: String = AttendanceStatus.PRESENT.name,
    val sportObservation: String = "",
    val recordedByUid: String = "",
    val correctionReason: String = "",
    val checkInSource: String = "MANUAL",
    val qrTokenId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: AttendanceStatus get() = safeEnum(status, AttendanceStatus.PRESENT)
}

@Keep
@IgnoreExtraProperties
data class Announcement(
    @DocumentId val id: String = "",
    val title: String = "",
    val body: String = "",
    val reason: String = "",
    val instructions: String = "",
    val additionalInfo: String = "",
    val priority: String = AnnouncementPriority.INFO.name,
    val requiresAck: Boolean = false,
    val targetAudience: String = TargetAudience.ALL.name,
    val targetGroupId: String = "",
    val targetDisciplineId: String = "",
    val targetCategoryId: String = "",
    val targetUids: List<String> = emptyList(),
    val affectedDate: String = "",
    val affectedGroupsLabel: String = "",
    val sendPushNotification: Boolean = false,
    val publishStatus: String = "PUBLISHED",
    val scheduledAtIso: String = "",
    val expiresAtIso: String = "",
    val version: Long = 1L,
    val active: Boolean = true,
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedPriority: AnnouncementPriority get() = safeEnum(priority, AnnouncementPriority.INFO)
    val parsedAudience: TargetAudience get() = safeEnum(targetAudience, TargetAudience.ALL)
    val inferredCategory: AnnouncementCategoryType get() = AnnouncementCategoryType.infer(title, body, reason)
}

enum class AnnouncementCategoryType(val labelEs: String) {
    GENERAL("Anuncio general"),
    SCHEDULE_CHANGE("Cambio de horario"),
    CANCELLATION("Cancelación"),
    RESCHEDULE("Reprogramación"),
    LOCATION_CHANGE("Cambio de sede"),
    PAYMENT_REMINDER("Recordatorio de pago"),
    TOURNAMENT_NOTICE("Aviso de torneo"),
    CALL_UP("Convocatoria"),
    IMPORTANT_INFO("Información importante");

    companion object {
        fun infer(title: String, body: String, reason: String = ""): AnnouncementCategoryType {
            val haystack = "$title $body $reason".lowercase()
            return when {
                "cancel" in haystack || "suspend" in haystack -> CANCELLATION
                "reprogram" in haystack -> RESCHEDULE
                "horario" in haystack -> SCHEDULE_CHANGE
                "cancha" in haystack || "sede" in haystack || "coliseo" in haystack || "ubicación" in haystack -> LOCATION_CHANGE
                "pago" in haystack || "mensualidad" in haystack || "cuota" in haystack || "venc" in haystack -> PAYMENT_REMINDER
                "convoc" in haystack || "alineaci" in haystack -> CALL_UP
                "torneo" in haystack || "partido" in haystack || "campeonato" in haystack -> TOURNAMENT_NOTICE
                "importante" in haystack || "urgente" in haystack -> IMPORTANT_INFO
                else -> GENERAL
            }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class AnnouncementVersion(
    @DocumentId val id: String = "",
    val announcementId: String = "",
    val version: Long = 1L,
    val title: String = "",
    val body: String = "",
    val editReason: String = "",
    val editedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationDelivery(
    @DocumentId val id: String = "",
    val announcementId: String = "",
    val announcementTitle: String = "",
    val version: Long = 1L,
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val userRole: String = "",
    val groupId: String = "",
    val requiresAck: Boolean = false,
    val status: String = DeliveryStatus.PENDING.name,
    @ServerTimestamp val openedAt: Timestamp? = null,
    @ServerTimestamp val confirmedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: DeliveryStatus get() = safeEnum(status, DeliveryStatus.PENDING)
}

@Keep
@IgnoreExtraProperties
data class NotificationAcknowledgement(
    @DocumentId val id: String = "",
    val announcementId: String = "",
    val version: Long = 1L,
    val userId: String = "",
    val deliveryId: String = "",
    val declaredRead: Boolean = true,
    @ServerTimestamp val confirmedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationPreference(
    @DocumentId val id: String = "",
    val userId: String = "",
    val allowNormalInternal: Boolean = true,
    val allowPush: Boolean = false,
    val allowEmail: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AcademyEvent(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String = "",
    val eventDate: String = "",
    val location: String = "",
    val participantUids: List<String> = emptyList(),
    val groupIds: List<String> = emptyList(),
    val authorizedResults: String = "",
    val status: String = EventStatus.PUBLISHED.name,
    val publicVisible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EnrollmentRequest(
    @DocumentId val id: String = "",
    val submittedByUid: String = "",
    val nombres: String = "",
    val apellidos: String = "",
    val contactEmail: String = "",
    val contactPhone: String = "",
    val disciplineName: String = "",
    val categoryName: String = "",
    val minorApplicant: Boolean = false,
    val guardianName: String = "",
    val guardianConsent: Boolean = false,
    val message: String = "",
    val status: String = EnrollmentStatus.NEW.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: EnrollmentStatus get() = safeEnum(status, EnrollmentStatus.NEW)
}

@Keep
@IgnoreExtraProperties
data class WebsiteContent(
    @DocumentId val id: String = "",
    val headline: String = "",
    val motto: String = "",
    val aboutText: String = "",
    val contactPhone: String = "",
    val instagramHandle: String = "",
    val venueName: String = "",
    val venueAddress: String = "",
    val scheduleSummary: String = "",
    val faqSummary: String = "",
    val newsSummary: String = "",
    val published: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AcademySettings(
    @DocumentId val id: String = "",
    val timezone: String = "America/Lima",
    val academyName: String = "Sports Athletic Lambayeque",
    val primaryPhone: String = "",
    val pushConfigured: Boolean = false,
    val emailConfigured: Boolean = false,
    val maintenanceEnabled: Boolean = false,
    val maintenanceMessage: String = "Estamos realizando mejoras en nuestra plataforma para brindarte una mejor experiencia deportiva.",
    val maintenanceEstimatedReturn: String = "",
    val maintenanceUpdatedByUid: String = "",
    val maintenanceUpdatedByName: String = "",
    @ServerTimestamp val maintenanceUpdatedAt: Timestamp? = null,
    val whatsappNumber: String = "",
    val whatsappInitialMessage: String = "Hola, quisiera obtener información sobre las inscripciones de SPORTS ATHLETIC LAMBAYEQUE.",
    val officialContactInfo: String = "",
    val defaultMonthlyFeePen: Double = 70.0,
    val defaultFeeDueDay: Long = 10L,
    val sportsTopsVisibleToStudents: Boolean = true,
    val sportsTopsVisibleToTeachers: Boolean = true,
    val izipayEnabled: Boolean = false,
    val izipayEnvironment: String = "PRODUCTION",
    val izipayMerchantId: String = "",
    val izipayPublicKey: String = "",
    val izipayEndpoint: String = "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment",
    val feeRemindersEnabled: Boolean = true,
    val reminderDaysBeforeDue: Long = 3L,
    val overdueRemindersEnabled: Boolean = true,
    val announcementPushDefaultEnabled: Boolean = true,
    val parentPortalEnabled: Boolean = false,
    val parentConsentVersion: String = "2026.1",
    val parentConsentSummary: String = "Acceso de solo lectura exclusivamente a la información deportiva y de mensualidades del menor expresamente vinculado y verificado por administración.",
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogEntry(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorEmail: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val previousSummary: String = "",
    val newSummary: String = "",
    val outcome: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
