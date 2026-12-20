package com.example.data

import android.content.Context
import com.example.R
import com.example.model.Announcement
import com.example.model.AnnouncementPriority
import com.example.model.AnnouncementVersion
import com.example.model.DeliveryStatus
import com.example.model.NotificationAcknowledgement
import com.example.model.NotificationDelivery
import com.example.model.NotificationPreference
import com.example.model.TargetAudience
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class NoticeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sesión requerida.")

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    private inline fun <reified T> observeQuery(
        path: String,
        crossinline buildQuery: () -> com.google.firebase.firestore.Query
    ): Flow<List<T>> = flow {
        val uid = requireUid()
        emitAll(
            buildQuery().snapshots()
                .map { it.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAnnouncements(role: UserRole, uid: String): Flow<List<Announcement>> {
        if (role.isAdminAccess) {
            return observeQuery("announcements") { db.collection("announcements") }
        }
        val activeCol = db.collection("announcements")
            .whereEqualTo("active", true)
            .whereEqualTo("publishStatus", "PUBLISHED")
        val flows = buildList {
            add(
                observeQuery<Announcement>("announcements/all") {
                    activeCol.whereEqualTo("targetAudience", TargetAudience.ALL.name)
                }
            )
            add(
                observeQuery<Announcement>("announcements/direct") {
                    activeCol.whereArrayContains("targetUids", uid)
                }
            )
            if (role == UserRole.TEACHER) {
                add(
                    observeQuery<Announcement>("announcements/teachers") {
                        activeCol.whereEqualTo("targetAudience", TargetAudience.TEACHERS.name)
                    }
                )
            } else if (role == UserRole.STUDENT) {
                add(
                    observeQuery<Announcement>("announcements/students") {
                        activeCol.whereEqualTo("targetAudience", TargetAudience.STUDENTS.name)
                    }
                )
            }
        }
        return combine(flows) { lists ->
            lists.asSequence()
                .flatMap { it.asSequence() }
                .distinctBy { it.id }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
                .toList()
        }
    }

    fun observeDeliveries(isAdmin: Boolean, uid: String): Flow<List<NotificationDelivery>> =
        observeQuery("notificationDeliveries") {
            val col = db.collection("notificationDeliveries")
            if (isAdmin) col else col.whereEqualTo("userId", uid)
        }

    fun observeAcknowledgements(isAdmin: Boolean, uid: String): Flow<List<NotificationAcknowledgement>> =
        observeQuery("notificationAcknowledgements") {
            val col = db.collection("notificationAcknowledgements")
            if (isAdmin) col else col.whereEqualTo("userId", uid)
        }

    fun observePreferences(uid: String): Flow<NotificationPreference?> = flow {
        val currentUid = requireUid()
        if (currentUid != uid) throw IllegalStateException("Sesión no coincide.")
        emitAll(
            db.collection("users").document(uid).collection("preferences").document("channels")
                .snapshots()
                .map { it.toObject(NotificationPreference::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, "users/$uid/preferences/channels")
                    }
                    throw error
                }
        )
    }

    suspend fun observeAnnouncementVersions(announcementId: String): Result<List<AnnouncementVersion>> = try {
        requireUid()
        val snap = db.collection("announcements").document(announcementId).collection("versions").get().await()
        Result.success(snap.toObjects(AnnouncementVersion::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, "announcements/$announcementId/versions")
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
        emitUserNotifications: Boolean = true
    ): Result<String> {
        if (title.trim().length < 2 || body.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Título y mensaje son obligatorios."))
        }
        val effectiveRequiresAck = requiresAck || priority == AnnouncementPriority.MANDATORY
        val effectiveGroupId = targetGroupId.trim()
        val effectiveDisciplineId = targetDisciplineId.trim()
        val effectiveCategoryId = targetCategoryId.trim()
        val effectivePublishStatus = if (publishStatus == "SCHEDULED" && scheduledAtIso.trim().isNotBlank()) {
            "SCHEDULED"
        } else {
            "PUBLISHED"
        }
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
        val annId = if (cleanIdempotencyKey.isNotBlank()) {
            FirestoreRepoHelpers.safeDocId("ann", cleanIdempotencyKey)
        } else {
            newId("ann")
        }
        return try {
            val adminUid = requireUid()
            val isAdminActor = recipients.firstOrNull { it.userId == adminUid }?.parsedRole?.isAdminAccess == true
            val targetUsers = recipients.filter { user ->
                isEligibleAnnouncementRecipient(
                    user = user,
                    audience = audience,
                    adminUid = adminUid,
                    isAdminActor = isAdminActor,
                    effectiveGroupId = effectiveGroupId,
                    effectiveCategoryId = effectiveCategoryId,
                    effectiveDisciplineId = effectiveDisciplineId
                )
            }.distinctBy { it.userId }.take(200)

            val payload = mutableMapOf<String, Any>(
                "title" to title.trim().take(160),
                "body" to body.trim().take(4000),
                "reason" to reason.trim().take(300),
                "instructions" to instructions.trim().take(1000),
                "additionalInfo" to additionalInfo.trim().take(1000),
                "priority" to priority.name,
                "requiresAck" to effectiveRequiresAck,
                "targetAudience" to audience.name,
                "targetUids" to targetUsers.map { it.userId },
                "affectedDate" to affectedDate.trim().take(80),
                "affectedGroupsLabel" to affectedGroupsLabel.trim().take(240),
                "sendPushNotification" to sendPushNotification,
                "publishStatus" to effectivePublishStatus,
                "version" to 1L,
                "active" to true,
                "createdByUid" to adminUid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (effectiveGroupId.isNotBlank()) payload["targetGroupId"] = effectiveGroupId
            if (effectiveDisciplineId.isNotBlank()) payload["targetDisciplineId"] = effectiveDisciplineId
            if (effectiveCategoryId.isNotBlank()) payload["targetCategoryId"] = effectiveCategoryId
            if (scheduledAtIso.trim().isNotBlank()) payload["scheduledAtIso"] = scheduledAtIso.trim().take(40)
            if (expiresAtIso.trim().isNotBlank()) payload["expiresAtIso"] = expiresAtIso.trim().take(40)


            val notifCategory = if (isAdminActor) {
                com.example.model.NotificationCategory.ADMINISTRATIVE.name
            } else {
                com.example.model.NotificationCategory.SPORTS.name
            }
            val annRef = db.collection("announcements").document(annId)
            val versionRef = annRef.collection("versions").document("v1")
            val versionPayload = mapOf(
                "announcementId" to annId,
                "version" to 1L,
                "title" to title.trim().take(160),
                "body" to body.trim().take(4000),
                "editReason" to "Publicación inicial",
                "editedByUid" to adminUid,
                "createdAt" to FieldValue.serverTimestamp()
            )
            val shouldFanOutNotifs = emitUserNotifications && effectivePublishStatus == "PUBLISHED"
            val notifBodySnippet = body.trim().take(280).ifBlank { title.trim().take(160) }
            val auditRef = db.collection("auditLogs").document(newId("log"))
            val auditData = FirestoreRepoHelpers.auditPayload(
                auth = auth,
                actorUid = adminUid,
                action = "PUBLISH_ANNOUNCEMENT",
                entityType = "announcements",
                entityId = annId,
                newSummary = "${priority.name}: ${title.trim()} (${targetUsers.size} destinatarios)"
            )

            fun applyWrites(setDoc: (com.google.firebase.firestore.DocumentReference, Map<String, Any>) -> Unit) {
                setDoc(annRef, payload)
                setDoc(versionRef, versionPayload)
                // Bounded strictly below 500 ops: 1 ann + 1 version + <=200 deliveries + <=200 notifications + 1 audit = <=403.
                targetUsers.forEach { target ->
                    val deliveryId = FirestoreRepoHelpers.safeDocId(annId, "v1", target.userId)
                    val deliveryGroupId = if (audience == TargetAudience.GROUP) {
                        effectiveGroupId
                    } else {
                        target.groupId
                    }
                    setDoc(
                        db.collection("notificationDeliveries").document(deliveryId),
                        mapOf(
                            "announcementId" to annId,
                            "announcementTitle" to title.trim().take(160),
                            "version" to 1L,
                            "userId" to target.userId,
                            "userName" to target.fullName,
                            "userEmail" to target.email,
                            "userRole" to target.role,
                            "groupId" to deliveryGroupId,
                            "requiresAck" to effectiveRequiresAck,
                            "status" to DeliveryStatus.DELIVERED.name,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val canNotifyTarget = isAdminActor || (
                        deliveryGroupId.isNotBlank() &&
                            target.parsedRole == UserRole.STUDENT &&
                            target.userId != adminUid
                        )
                    if (shouldFanOutNotifs && target.userId.isNotBlank() && canNotifyTarget) {
                        val notifId = FirestoreRepoHelpers.safeDocId("notif_ann", annId, target.userId)
                        val notifPayload = mutableMapOf<String, Any>(
                            "recipientUid" to target.userId,
                            "senderUid" to adminUid,
                            "title" to title.trim().take(160),
                            "message" to notifBodySnippet,
                            "category" to notifCategory,
                            "isRead" to false,
                            "relatedEntityType" to "announcements",
                            "relatedEntityId" to annId,
                            "eventDateLabel" to affectedDate.trim().take(40),
                            "dedupeKey" to notifId,
                            "targetTab" to "announcements",
                            "deepLinkEntityId" to annId,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                        if (deliveryGroupId.isNotBlank()) {
                            notifPayload["groupId"] = deliveryGroupId
                        }
                        setDoc(
                            db.collection("userNotifications").document(notifId),
                            notifPayload
                        )
                    }
                }
                setDoc(auditRef, auditData)
            }

            if (cleanIdempotencyKey.isNotBlank()) {
                db.runTransaction { tx ->
                    if (tx.get(annRef).exists()) {
                        throw com.example.util.DuplicateOperationException("Este comunicado ya fue publicado previamente.")
                    }
                    applyWrites { ref, data -> tx.set(ref, data) }
                }.await()
            } else {
                val batch = db.batch()
                applyWrites { ref, data -> batch.set(ref, data) }
                batch.commit().await()
            }
            Result.success(annId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "announcements/$annId")
            Result.failure(e)
        }
    }

    /**
     * Publishes a new version of an existing announcement, preserving version history
     * and generating fresh mandatory deliveries for affected users.
     */
    suspend fun publishNewVersion(
        existing: Announcement,
        newTitle: String,
        newBody: String,
        editReason: String,
        recipients: List<UserAccount>
    ): Result<Long> {
        if (editReason.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Debes indicar el motivo de la modificación."))
        }
        val nextVersion = existing.version + 1L
        return try {
            val adminUid = requireUid()
            val annRef = db.collection("announcements").document(existing.id)
            val targetUsers = recipients.filter { user ->
                user.status == "ACTIVE" && (existing.targetUids.isEmpty() || user.userId in existing.targetUids)
            }.distinctBy { it.userId }.take(200)
            val auditRef = db.collection("auditLogs").document(newId("log"))
            db.runTransaction { tx ->
                val annSnap = tx.get(annRef)
                if (!annSnap.exists()) {
                    throw IllegalStateException("El comunicado ya no existe.")
                }
                val serverVersion = annSnap.getLong("version") ?: 1L
                if (com.example.util.SyncAndConflictPolicy.hasVersionConflict(existing.version, serverVersion)) {
                    throw com.example.util.OptimisticConflictException(
                        "El comunicado fue modificado por otro administrador (v$serverVersion). Recarga antes de publicar una nueva versión."
                    )
                }
                tx.update(
                    annRef,
                    mapOf(
                        "title" to newTitle.trim().take(160),
                        "body" to newBody.trim().take(4000),
                        "version" to nextVersion,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    annRef.collection("versions").document("v$nextVersion"),
                    mapOf(
                        "announcementId" to existing.id,
                        "version" to nextVersion,
                        "title" to newTitle.trim().take(160),
                        "body" to newBody.trim().take(4000),
                        "editReason" to editReason.trim().take(300),
                        "editedByUid" to adminUid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                targetUsers.forEach { target ->
                    val deliveryId = FirestoreRepoHelpers.safeDocId(existing.id, "v$nextVersion", target.userId)
                    tx.set(
                        db.collection("notificationDeliveries").document(deliveryId),
                        mapOf(
                            "announcementId" to existing.id,
                            "announcementTitle" to newTitle.trim().take(160),
                            "version" to nextVersion,
                            "userId" to target.userId,
                            "userName" to target.fullName,
                            "userEmail" to target.email,
                            "userRole" to target.role,
                            "groupId" to target.groupId,
                            "requiresAck" to existing.requiresAck,
                            "status" to DeliveryStatus.DELIVERED.name,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    auditRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = adminUid,
                        action = "PUBLISH_ANNOUNCEMENT_VERSION",
                        entityType = "announcements",
                        entityId = existing.id,
                        previousSummary = "v${existing.version}: ${existing.title.take(120)}",
                        newSummary = "v$nextVersion: ${newTitle.trim().take(120)} · Motivo: ${editReason.trim().take(120)} (${targetUsers.size} entregas)"
                    )
                )
            }.await()
            Result.success(nextVersion)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "announcements/${existing.id}")
            Result.failure(e)
        }
    }

    /**
     * Records server timestamp when a mandatory notice is opened by the user.
     * Firestore security rules enforce openedAt + 5s <= request.time before confirming.
     */
    suspend fun ensureDeliveryOpened(
        announcement: Announcement,
        user: UserAccount,
        existingDelivery: NotificationDelivery?
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        val deliveryId = existingDelivery?.id?.ifBlank { "${announcement.id}_v${announcement.version}_$uid" }
            ?: "${announcement.id}_v${announcement.version}_$uid"
        return try {
            val docRef = db.collection("notificationDeliveries").document(deliveryId)
            if (existingDelivery == null) {
                docRef.set(
                    mapOf(
                        "announcementId" to announcement.id,
                        "announcementTitle" to announcement.title,
                        "version" to announcement.version,
                        "userId" to uid,
                        "userName" to user.fullName,
                        "userEmail" to user.email,
                        "userRole" to user.role,
                        "groupId" to user.groupId,
                        "requiresAck" to announcement.requiresAck,
                        "status" to DeliveryStatus.OPENED.name,
                        "openedAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else if (existingDelivery.parsedStatus != DeliveryStatus.CONFIRMED) {
                docRef.update(
                    mapOf(
                        "status" to DeliveryStatus.OPENED.name,
                        "openedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(deliveryId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "notificationDeliveries/$deliveryId")
            Result.failure(e)
        }
    }

    suspend fun confirmMandatoryRead(
        announcement: Announcement,
        deliveryId: String
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        val ackId = "${announcement.id}_v${announcement.version}_$uid"
        return try {
            val batch = db.batch()
            batch.set(
                db.collection("notificationAcknowledgements").document(ackId),
                mapOf(
                    "announcementId" to announcement.id,
                    "version" to announcement.version,
                    "userId" to uid,
                    "deliveryId" to deliveryId,
                    "declaredRead" to true,
                    "confirmedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("notificationDeliveries").document(deliveryId),
                mapOf(
                    "status" to DeliveryStatus.CONFIRMED.name,
                    "confirmedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "notificationAcknowledgements/$ackId")
            Result.failure(e)
        }
    }

    suspend fun savePreferences(allowNormalInternal: Boolean, allowPush: Boolean, allowEmail: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sesión no iniciada."))
        val path = "users/$uid/preferences/channels"
        return try {
            val docRef = db.document(path)
            db.runTransaction { tx ->
                val exists = tx.get(docRef).exists()
                if (exists) {
                    tx.update(
                        docRef,
                        mapOf(
                            "allowNormalInternal" to allowNormalInternal,
                            "allowPush" to allowPush,
                            "allowEmail" to allowEmail,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        docRef,
                        mapOf(
                            "userId" to uid,
                            "allowNormalInternal" to allowNormalInternal,
                            "allowPush" to allowPush,
                            "allowEmail" to allowEmail,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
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
