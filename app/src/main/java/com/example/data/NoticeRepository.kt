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
        val activeCol = db.collection("announcements").whereEqualTo("active", true)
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
        recipients: List<UserAccount>
    ): Result<String> {
        if (title.trim().length < 2 || body.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Título y mensaje son obligatorios."))
        }
        val effectiveRequiresAck = requiresAck || priority == AnnouncementPriority.MANDATORY
        val effectiveGroupId = targetGroupId.trim()
        if (audience == TargetAudience.GROUP && effectiveGroupId.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes seleccionar un grupo válido para enviar el aviso."))
        }
        val annId = newId("ann")
        return try {
            val adminUid = requireUid()
            val targetUsers = recipients.filter { user ->
                user.status == "ACTIVE" && when (audience) {
                    TargetAudience.ALL -> true
                    TargetAudience.STUDENTS -> user.parsedRole == UserRole.STUDENT
                    TargetAudience.TEACHERS -> user.parsedRole == UserRole.TEACHER
                    TargetAudience.GROUP ->
                        user.groupId == effectiveGroupId ||
                            user.parsedRole.isAdminAccess ||
                            user.userId == adminUid
                }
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
                "version" to 1L,
                "active" to true,
                "createdByUid" to adminUid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (effectiveGroupId.isNotBlank()) payload["targetGroupId"] = effectiveGroupId

            val batch = db.batch()
            batch.set(db.collection("announcements").document(annId), payload)
            batch.set(
                db.collection("announcements").document(annId).collection("versions").document("v1"),
                mapOf(
                    "announcementId" to annId,
                    "version" to 1L,
                    "title" to title.trim().take(160),
                    "body" to body.trim().take(4000),
                    "editReason" to "Publicación inicial",
                    "editedByUid" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            targetUsers.forEach { target ->
                val deliveryId = "${annId}_v1_${target.userId}"
                val deliveryGroupId = if (audience == TargetAudience.GROUP) {
                    effectiveGroupId
                } else {
                    target.groupId
                }
                batch.set(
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
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
                    "action" to "PUBLISH_ANNOUNCEMENT",
                    "entityType" to "announcements",
                    "entityId" to annId,
                    "newSummary" to "${priority.name}: ${title.trim()} (${targetUsers.size} destinatarios)",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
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
            val batch = db.batch()
            val annRef = db.collection("announcements").document(existing.id)
            batch.update(
                annRef,
                mapOf(
                    "title" to newTitle.trim().take(160),
                    "body" to newBody.trim().take(4000),
                    "version" to nextVersion,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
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
            val targetUsers = recipients.filter { user ->
                user.status == "ACTIVE" && (existing.targetUids.isEmpty() || user.userId in existing.targetUids)
            }.take(200)
            targetUsers.forEach { target ->
                val deliveryId = "${existing.id}_v${nextVersion}_${target.userId}"
                batch.set(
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
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
                    "action" to "PUBLISH_ANNOUNCEMENT_VERSION",
                    "entityType" to "announcements",
                    "entityId" to existing.id,
                    "previousSummary" to "v${existing.version}: ${existing.title.take(120)}",
                    "newSummary" to "v$nextVersion: ${newTitle.trim().take(120)} · Motivo: ${editReason.trim().take(120)} (${targetUsers.size} entregas)",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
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
            val exists = docRef.get().await().exists()
            if (exists) {
                docRef.update(
                    mapOf(
                        "allowNormalInternal" to allowNormalInternal,
                        "allowPush" to allowPush,
                        "allowEmail" to allowEmail,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "allowNormalInternal" to allowNormalInternal,
                        "allowPush" to allowPush,
                        "allowEmail" to allowEmail,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
