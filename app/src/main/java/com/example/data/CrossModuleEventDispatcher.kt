package com.example.data

import android.content.Context
import android.util.Log
import com.example.model.NotificationCategory
import com.example.model.NotificationPreference
import com.example.model.UserRole
import com.example.util.AutomationActionPlan
import com.example.util.InstitutionalAutomationEngine
import com.example.util.InstitutionalEvent
import com.example.util.InstitutionalEventType
import com.example.util.PlannedNotification
import com.example.util.SyncAndConflictPolicy
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Single cross-module event dispatcher translating [InstitutionalEvent]s into deduplicated
 * `userNotifications` (and respecting Firestore role allowlists, `hasOnly` schema fields,
 * sender identity, teacher group scoping, batch size limits, and user notification preferences).
 *
 * NOTE: Never writes a `priority` field to `userNotifications` (strictly forbidden by
 * `firestore.rules` `hasOnly` allowlist).
 */
class CrossModuleEventDispatcher(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    suspend fun dispatch(
        actorRole: UserRole,
        event: InstitutionalEvent,
        groupName: String = "",
        disciplineName: String = "",
        versionTag: String = "",
        preferencesByUid: Map<String, NotificationPreference> = emptyMap(),
        isMandatory: Boolean = false
    ): Result<Int> {
        val plan = InstitutionalAutomationEngine.planActions(
            event = event,
            groupName = groupName,
            disciplineName = disciplineName,
            versionTag = versionTag
        )
        return commitPlan(
            actorRole = actorRole,
            plan = plan,
            preferencesByUid = preferencesByUid,
            isMandatory = isMandatory,
            fallbackGroupId = event.groupId.trim()
        )
    }

    suspend fun commitPlan(
        actorRole: UserRole,
        plan: AutomationActionPlan,
        preferencesByUid: Map<String, NotificationPreference> = emptyMap(),
        isMandatory: Boolean = false,
        fallbackGroupId: String = ""
    ): Result<Int> {
        if (plan.alreadyProcessed || plan.notifications.isEmpty()) return Result.success(0)
        val actorUid = auth.currentUser?.uid?.trim().orEmpty()
        if (actorUid.isBlank()) return Result.success(0)
        if (!canActorEmitCategory(actorRole, plan.targetNotificationCategory)) {
            return Result.success(0)
        }

        val cleanFallbackGroup = fallbackGroupId.trim()
        var skippedMissingGroup = 0
        val prepared = plan.notifications.mapNotNull { planned ->
            val resolvedGroupId = planned.groupId.trim().ifBlank { cleanFallbackGroup }
            if (actorRole == UserRole.TEACHER && resolvedGroupId.isBlank()) {
                skippedMissingGroup += 1
                return@mapNotNull null
            }
            val uid = planned.recipientUid.trim()
            val allowed = isNotificationEligibleForActor(
                actorRole = actorRole,
                actorUid = actorUid,
                planned = planned,
                resolvedGroupId = resolvedGroupId,
                preference = preferencesByUid[uid],
                isMandatory = isMandatory
            )
            if (!allowed) return@mapNotNull null
            val safeDocId = SyncAndConflictPolicy.safeDeterministicDocId(
                prefix = "notif",
                planned.dedupeKey,
                maxLen = 120
            )
            PreparedNotification(
                docId = safeDocId,
                payload = buildNotificationPayload(
                    planned = planned,
                    actorUid = actorUid,
                    resolvedGroupId = resolvedGroupId,
                    safeDocId = safeDocId,
                    createdAt = FieldValue.serverTimestamp()
                )
            )
        }.distinctBy { it.docId }

        if (skippedMissingGroup > 0) {
            Log.w(TAG, "Skipped $skippedMissingGroup teacher notifications without a scoped groupId.")
        }
        if (prepared.isEmpty()) return Result.success(0)

        var written = 0
        var deduplicated = 0
        var failed = 0
        var lastError: Exception? = null

        return try {
            // Keep batches strictly below Firestore's 500-write ceiling.
            prepared.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { item ->
                    batch.set(db.collection("userNotifications").document(item.docId), item.payload)
                }
                try {
                    batch.commit().await()
                    written += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val fsCode = extractFirestoreCode(e)
                    val retryIndividually = fsCode == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        fsCode == FirebaseFirestoreException.Code.ALREADY_EXISTS ||
                        fsCode == FirebaseFirestoreException.Code.FAILED_PRECONDITION ||
                        fsCode == FirebaseFirestoreException.Code.ABORTED
                    if (!retryIndividually) throw e

                    // A single colliding dedupeKey (or single unauthorized recipient) turns batch.set into
                    // an update/PERMISSION_DENIED and would otherwise abort the entire 400-write batch.
                    // Commit each item with an idempotent create-if-absent transaction so duplicates are
                    // skipped without dropping valid recipients or exposing PII in logs.
                    chunk.forEach { item ->
                        try {
                            val ref = db.collection("userNotifications").document(item.docId)
                            val created = db.runTransaction { tx ->
                                val snap = tx.get(ref)
                                if (snap.exists()) {
                                    false
                                } else {
                                    tx.set(ref, item.payload)
                                    true
                                }
                            }.await()
                            if (created) {
                                written += 1
                            } else {
                                deduplicated += 1
                            }
                        } catch (itemErr: CancellationException) {
                            throw itemErr
                        } catch (itemErr: Exception) {
                            failed += 1
                            lastError = itemErr
                        }
                    }
                }
            }
            if (deduplicated > 0 || failed > 0) {
                val codeLabel = lastError?.let { extractFirestoreCode(it)?.name ?: "ERROR" } ?: "NONE"
                Log.w(
                    TAG,
                    "Notification dispatch summary: written=$written deduplicated=$deduplicated failed=$failed lastCode=$codeLabel"
                )
            }
            if (failed > 0 && written == 0) {
                Result.failure(lastError ?: IllegalStateException("No se pudieron entregar las notificaciones."))
            } else {
                Result.success(written)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val codeLabel = extractFirestoreCode(e)?.name ?: "ERROR"
            Log.w(TAG, "Cross-module notification dispatch failed: code=$codeLabel")
            Result.failure(e)
        }
    }

    suspend fun dispatchBestEffort(
        actorRole: UserRole,
        type: InstitutionalEventType,
        entityId: String,
        entityTitle: String,
        eventDateIso: String,
        actorUid: String,
        affectedUids: List<String>,
        groupId: String = "",
        groupName: String = "",
        disciplineId: String = "",
        reason: String = "",
        versionTag: String = "",
        isMandatory: Boolean = false
    ) {
        if (affectedUids.isEmpty()) return
        val event = InstitutionalEvent(
            eventId = FirestoreRepoHelpers.newId("evt"),
            type = type,
            entityId = entityId,
            entityTitle = entityTitle,
            eventDateIso = eventDateIso,
            actorUid = actorUid,
            groupId = groupId,
            disciplineId = disciplineId,
            affectedUids = affectedUids.distinct().filter { it.isNotBlank() },
            reason = reason
        )
        runCatching {
            dispatch(
                actorRole = actorRole,
                event = event,
                groupName = groupName,
                versionTag = versionTag,
                isMandatory = isMandatory
            )
        }.onFailure { err ->
            if (err is CancellationException) throw err
            val codeLabel = extractFirestoreCode(err)?.name ?: "ERROR"
            Log.w(TAG, "Best-effort dispatch failed for ${type.name}: code=$codeLabel")
        }
    }

    private data class PreparedNotification(
        val docId: String,
        val payload: Map<String, Any>
    )

    companion object {
        private const val TAG = "CrossModuleDispatcher"

        private val TEACHER_ALLOWED_CATEGORIES = setOf(
            NotificationCategory.SPORTS,
            NotificationCategory.SCHEDULE_CHANGE,
            NotificationCategory.EVENT,
            NotificationCategory.REMINDER,
            NotificationCategory.TRAININGS,
            NotificationCategory.ATTENDANCE,
            NotificationCategory.CALL_UPS,
            NotificationCategory.VIDEOS,
            NotificationCategory.EVALUATIONS,
            NotificationCategory.ACHIEVEMENTS,
            NotificationCategory.CALENDAR
        )

        fun canActorEmitCategory(actorRole: UserRole, category: NotificationCategory): Boolean = when {
            actorRole.isAdminAccess -> true
            actorRole == UserRole.TEACHER -> category in TEACHER_ALLOWED_CATEGORIES
            else -> false
        }

        fun isNotificationEligibleForActor(
            actorRole: UserRole,
            actorUid: String,
            planned: PlannedNotification,
            resolvedGroupId: String,
            preference: NotificationPreference?,
            isMandatory: Boolean
        ): Boolean {
            val recipientUid = planned.recipientUid.trim()
            val cleanActor = actorUid.trim()
            if (recipientUid.isBlank() || cleanActor.isBlank()) return false
            if (!canActorEmitCategory(actorRole, planned.category)) return false
            if (actorRole == UserRole.TEACHER) {
                if (resolvedGroupId.trim().isBlank()) return false
                if (recipientUid == cleanActor) return false
            }
            return SyncAndConflictPolicy.canDeliverNotificationForPreference(
                pref = preference,
                category = planned.category,
                isMandatory = isMandatory
            )
        }

        fun buildNotificationPayload(
            planned: PlannedNotification,
            actorUid: String,
            resolvedGroupId: String,
            safeDocId: String,
            createdAt: Any
        ): Map<String, Any> {
            val payload = mutableMapOf<String, Any>(
                "recipientUid" to planned.recipientUid.trim().take(128),
                "senderUid" to actorUid.trim().take(128),
                "title" to planned.title.trim().take(160),
                "message" to planned.message.trim().take(1000),
                "category" to planned.category.name,
                "isRead" to false,
                "relatedEntityType" to planned.relatedEntityType.trim().take(80),
                "relatedEntityId" to planned.relatedEntityId.trim().take(128),
                "eventDateLabel" to planned.eventDateLabel.trim().take(40),
                "dedupeKey" to safeDocId,
                "createdAt" to createdAt
            )
            val cleanGroupId = resolvedGroupId.trim().take(128)
            if (cleanGroupId.isNotBlank()) {
                payload["groupId"] = cleanGroupId
            }
            if (planned.targetTab.isNotBlank()) {
                payload["targetTab"] = planned.targetTab.trim().take(40)
            }
            if (planned.relatedEntityId.isNotBlank()) {
                payload["deepLinkEntityId"] = planned.relatedEntityId.trim().take(128)
            }
            return payload
        }

        private fun extractFirestoreCode(error: Throwable): FirebaseFirestoreException.Code? =
            generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
                ?.code
    }
}
