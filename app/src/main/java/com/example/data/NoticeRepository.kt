package com.example.data

import android.content.Context
import com.example.model.Announcement
import com.example.model.AnnouncementPriority
import com.example.model.AnnouncementVersion
import com.example.model.NotificationAcknowledgement
import com.example.model.NotificationCategory
import com.example.model.NotificationDelivery
import com.example.model.NotificationPreference
import com.example.model.TargetAudience
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow

class NoticeRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeAnnouncements(role: UserRole, uid: String): Flow<List<Announcement>> =
        FirestoreRepoHelpers.observeRest("announcements", "notifications") {
            FirestoreRepoHelpers.requireUid(auth)
            val list = FirestoreRepoHelpers.callApi { apiProvider().getAnnouncements() }
                .items
                .map(BackendMappers::toAnnouncement)
            val normalizedRole = role.name
            if (role.isAdminAccess) {
                list.sortedByDescending { it.createdAt?.seconds ?: 0L }
            } else {
                list.filter { ann ->
                    ann.active && (
                        ann.targetAudience == TargetAudience.ALL.name ||
                            ann.targetAudience == TargetAudience.GROUP.name ||
                            ann.targetAudience == TargetAudience.CATEGORY.name ||
                            ann.targetAudience == TargetAudience.DISCIPLINE.name ||
                            ann.targetAudience == normalizedRole ||
                            uid in ann.targetUids ||
                            (role == UserRole.TEACHER && ann.targetAudience == TargetAudience.TEACHERS.name) ||
                            (role == UserRole.STUDENT && ann.targetAudience == TargetAudience.STUDENTS.name)
                        )
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
        }

    fun observeDeliveries(isAdmin: Boolean, uid: String): Flow<List<NotificationDelivery>> =
        FirestoreRepoHelpers.observeRest("announcements", "notifications") {
            FirestoreRepoHelpers.requireUid(auth)
            val list = FirestoreRepoHelpers.callApi { apiProvider().getNotificationDeliveries() }
                .items
                .map(BackendMappers::toNotificationDelivery)
            (if (isAdmin) list else list.filter { it.userId == uid })
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }

    fun observeAcknowledgements(isAdmin: Boolean, uid: String): Flow<List<NotificationAcknowledgement>> =
        FirestoreRepoHelpers.observeRest("announcements", "notifications") {
            FirestoreRepoHelpers.requireUid(auth)
            val list = FirestoreRepoHelpers.callApi { apiProvider().getNotificationAcknowledgements() }
                .items
                .map(BackendMappers::toNotificationAcknowledgement)
            (if (isAdmin) list else list.filter { it.userId == uid })
                .sortedByDescending { it.confirmedAt?.seconds ?: 0L }
        }

    @Suppress("UNCHECKED_CAST")
    fun observePreferences(uid: String): Flow<NotificationPreference?> =
        FirestoreRepoHelpers.observeRest("notifications", "announcements") {
            val currentUid = FirestoreRepoHelpers.requireUid(auth)
            if (currentUid != uid) throw IllegalStateException("Sesión no coincide.")
            val wrapper = FirestoreRepoHelpers.callApi { apiProvider().getNotificationPreferences() }
            val prefsMap = (wrapper["preferences"] as? Map<String, Any?>)?.toMutableMap() ?: mutableMapOf()
            prefsMap.putIfAbsent("uid", uid)
            BackendMappers.toNotificationPreference(prefsMap)
        }

    suspend fun observeAnnouncementVersions(announcementId: String): Result<List<AnnouncementVersion>> = try {
        FirestoreRepoHelpers.requireUid(auth)
        val res = FirestoreRepoHelpers.callApi {
            apiProvider().getAnnouncementVersions(announcementId.trim())
        }
        Result.success(res.items.map(BackendMappers::toAnnouncementVersion))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun publishAnnouncement(
        title: String,
        body: String,
        reason: String,
        instructions: String,
        additionalInfo: String,
        priority: AnnouncementPriority,
        requiresAck: Boolean,
        audience: TargetAudience,
        targetGroupId: String,
        affectedDate: String,
        affectedGroupsLabel: String,
        recipients: List<UserAccount>,
        targetDisciplineId: String = "",
        targetCategoryId: String = "",
        sendPushNotification: Boolean = false,
        publishStatus: String = "PUBLISHED",
        scheduledAtIso: String = "",
        expiresAtIso: String = "",
        idempotencyKey: String = "",
        emitUserNotifications: Boolean = true,
        actorRole: UserRole? = null
    ): Result<String> {
        if (title.trim().length < 2 || body.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Título y mensaje son obligatorios."))
        }
        val effectiveRequiresAck = requiresAck || priority == AnnouncementPriority.MANDATORY
        val effectiveGroupId = targetGroupId.trim()
        val effectiveDisciplineId = targetDisciplineId.trim()
        val effectiveCategoryId = targetCategoryId.trim()
        if (audience == TargetAudience.GROUP && effectiveGroupId.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes seleccionar un grupo válido para enviar el aviso."))
        }
        if (audience == TargetAudience.CATEGORY && effectiveCategoryId.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes seleccionar una categoría válida para enviar el aviso."))
        }
        if (audience == TargetAudience.DISCIPLINE && effectiveDisciplineId.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes seleccionar una disciplina válida para enviar el aviso."))
        }
        val cleanIdempotencyKey = idempotencyKey.trim()
        val fallbackAnnId = if (cleanIdempotencyKey.isNotBlank()) {
            FirestoreRepoHelpers.safeDocId("ann", cleanIdempotencyKey)
        } else {
            FirestoreRepoHelpers.newId("ann")
        }

        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val isAdminActor = actorRole?.isAdminAccess
                ?: (recipients.firstOrNull { it.userId == actorUid }?.parsedRole?.isAdminAccess == true)
            val targetUsers = recipients.filter { user ->
                isEligibleAnnouncementRecipient(
                    user = user,
                    audience = audience,
                    adminUid = actorUid,
                    isAdminActor = isAdminActor,
                    effectiveGroupId = effectiveGroupId,
                    effectiveCategoryId = effectiveCategoryId,
                    effectiveDisciplineId = effectiveDisciplineId
                )
            }.distinctBy { it.userId }.take(500)

            val fullBody = buildString {
                append(body.trim())
                if (reason.isNotBlank()) append("\n\nMotivo: ").append(reason.trim())
                if (instructions.isNotBlank()) append("\nIndicaciones: ").append(instructions.trim())
                if (additionalInfo.isNotBlank()) append("\nInfo adicional: ").append(additionalInfo.trim())
                if (affectedDate.isNotBlank()) append("\nFecha: ").append(affectedDate.trim())
                if (affectedGroupsLabel.isNotBlank()) append("\nGrupos: ").append(affectedGroupsLabel.trim())
            }.take(4000)

            if (isAdminActor) {
                val backendAudience = when (audience) {
                    TargetAudience.STUDENTS -> "STUDENT"
                    TargetAudience.TEACHERS -> "TEACHER"
                    else -> "ALL"
                }
                val backendPriority = when (priority) {
                    AnnouncementPriority.MANDATORY, AnnouncementPriority.URGENT -> "URGENT"
                    AnnouncementPriority.IMPORTANT -> "HIGH"
                    AnnouncementPriority.INFO -> "NORMAL"
                }
                val bodyMap = mutableMapOf<String, Any?>(
                    "title" to title.trim().take(160),
                    "body" to fullBody,
                    "audienceRole" to backendAudience,
                    "groupId" to effectiveGroupId.take(80),
                    "priority" to backendPriority,
                    "requireAcknowledgement" to effectiveRequiresAck,
                    "minReadSeconds" to if (effectiveRequiresAck) 5 else 0
                )
                if (effectiveDisciplineId.isNotBlank()) bodyMap["disciplineId"] = effectiveDisciplineId.take(80)
                if (effectiveCategoryId.isNotBlank()) bodyMap["categoryId"] = effectiveCategoryId.take(80)
                val res = FirestoreRepoHelpers.callApi("announcements", "notifications") {
                    apiProvider().createAnnouncement(bodyMap)
                }
                val annId = BackendMappers.str(res.item, "id").ifBlank { fallbackAnnId }
                Result.success(annId)
            } else {
                // Teachers use scoped notification dispatch endpoint
                val targetUids = targetUsers
                    .filter { it.userId.isNotBlank() && it.userId != actorUid }
                    .map { it.userId }
                if (emitUserNotifications && targetUids.isNotEmpty()) {
                    targetUids.chunked(500).forEach { chunk ->
                        val _sent = FirestoreRepoHelpers.callApi("announcements", "notifications") {
                            apiProvider().dispatchNotifications(
                                mapOf(
                                    "targetUids" to chunk,
                                    "category" to NotificationCategory.SPORTS.name,
                                    "title" to title.trim().take(160),
                                    "body" to fullBody.take(500),
                                    "referenceType" to "ANNOUNCEMENT",
                                    "referenceId" to fallbackAnnId
                                )
                            )
                        }
                    }
                }
                Result.success(fallbackAnnId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Publishes a new version of an existing announcement, preserving version history on the backend.
     */
    suspend fun publishNewVersion(
        existing: Announcement,
        newTitle: String,
        newBody: String,
        editReason: String,
        @Suppress("UNUSED_PARAMETER") recipients: List<UserAccount>
    ): Result<Long> {
        if (editReason.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Debes indicar el motivo de la modificación."))
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val resp = FirestoreRepoHelpers.callApi("announcements", "notifications") {
                apiProvider().createAnnouncementNewVersion(
                    existing.id,
                    mapOf(
                        "title" to newTitle.trim().take(160),
                        "body" to "${newBody.trim()}\n\nMotivo de actualización: ${editReason.trim()}".take(4000)
                    )
                )
            }
            Result.success(BackendMappers.lng(resp, "version", default = existing.version + 1L))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Records server timestamp when a mandatory notice is opened by the user.
     * Backend enforces min_read_seconds (default 5s) before confirming.
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun ensureDeliveryOpened(
        announcement: Announcement,
        @Suppress("UNUSED_PARAMETER") user: UserAccount,
        existingDelivery: NotificationDelivery?
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        val fallbackId = existingDelivery?.id?.ifBlank { "${announcement.id}_v${announcement.version}_$uid" }
            ?: "${announcement.id}_v${announcement.version}_$uid"
        return try {
            val resp = FirestoreRepoHelpers.callApi("announcements", "notifications") {
                apiProvider().markAnnouncementOpened(announcement.id)
            }
            val deliveryMap = resp["delivery"] as? Map<String, Any?>
            val deliveryId = deliveryMap?.let { BackendMappers.str(it, "id") }.orEmpty().ifBlank { fallbackId }
            Result.success(deliveryId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun confirmMandatoryRead(
        announcement: Announcement,
        @Suppress("UNUSED_PARAMETER") deliveryId: String
    ): Result<Unit> {
        auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        return try {
            FirestoreRepoHelpers.callApi("announcements", "notifications") {
                apiProvider().acknowledgeAnnouncement(announcement.id)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun savePreferences(allowNormalInternal: Boolean, allowPush: Boolean, allowEmail: Boolean): Result<Unit> {
        auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        return try {
            FirestoreRepoHelpers.callApi("announcements", "notifications") {
                apiProvider().updateNotificationPreferences(
                    mapOf(
                        "announcementsPush" to allowPush,
                        "schedulePush" to allowNormalInternal,
                        "financePush" to allowNormalInternal,
                        "sportsPush" to allowNormalInternal,
                        "emailDigest" to allowEmail
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * Pure audience eligibility rule shared by announcement fan-out and tests.
 * - Excludes inactive/suspended/deleted accounts.
 * - Excludes GUEST from institutional ALL broadcasts.
 * - Always includes the publishing ADMIN/SUPER_ADMIN (and fellow active admins on institutional scopes)
 *   so administrators receive their own publications on their registered devices.
 */
fun isEligibleAnnouncementRecipient(
    user: UserAccount,
    audience: TargetAudience,
    adminUid: String,
    isAdminActor: Boolean,
    effectiveGroupId: String = "",
    effectiveCategoryId: String = "",
    effectiveDisciplineId: String = "",
    parentPortalEnabled: Boolean = false
): Boolean {
    if (user.status != "ACTIVE") return false
    val role = user.parsedRole
    if (role == UserRole.GUEST) return false
    if (role == UserRole.PARENT && !parentPortalEnabled) return false
    val isCreator = user.userId == adminUid
    val isAdminPeer = isAdminActor && role.isAdminAccess
    return when (audience) {
        TargetAudience.ALL -> true
        TargetAudience.STUDENTS -> role == UserRole.STUDENT || isCreator
        TargetAudience.TEACHERS -> role == UserRole.TEACHER || isCreator
        TargetAudience.GROUP -> user.groupId == effectiveGroupId || isAdminPeer || isCreator
        TargetAudience.CATEGORY -> user.categoryId == effectiveCategoryId || isAdminPeer || isCreator
        TargetAudience.DISCIPLINE -> user.disciplineId == effectiveDisciplineId || isAdminPeer || isCreator
    }
}
