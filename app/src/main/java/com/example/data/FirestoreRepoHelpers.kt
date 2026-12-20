package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AcademySettings
import com.example.util.SyncAndConflictPolicy
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Shared helpers for opening the named Firestore database, generating deterministic/unique IDs,
 * producing compliant `auditLogs` payloads, preserving optional `appSettings/main` fields,
 * and mapping snapshot queries safely with `ServerTimestampBehavior.ESTIMATE`.
 */
internal object FirestoreRepoHelpers {
    fun openNamedDb(context: Context): FirebaseFirestore =
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )

    fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    fun safeDocId(prefix: String, vararg parts: String, maxLen: Int = 120): String =
        SyncAndConflictPolicy.safeDeterministicDocId(prefix, *parts, maxLen = maxLen)

    fun requireUid(auth: FirebaseAuth): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sesión requerida.")

    fun auditPayload(
        auth: FirebaseAuth,
        actorUid: String,
        action: String,
        entityType: String,
        entityId: String,
        newSummary: String,
        previousSummary: String = "",
        outcome: String = "SUCCESS"
    ): Map<String, Any> {
        val cleanNew = SyncAndConflictPolicy.sanitizeAuditText(newSummary, 480)
        val cleanPrev = SyncAndConflictPolicy.sanitizeAuditText(previousSummary, 480)
        val map = mutableMapOf<String, Any>(
            "actorUid" to actorUid.trim().take(128),
            "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase().take(160),
            "action" to action.trim().take(120),
            "entityType" to entityType.trim().take(80),
            "entityId" to entityId.trim().take(128),
            "newSummary" to cleanNew,
            "outcome" to outcome.trim().ifBlank { "SUCCESS" }.take(32),
            "createdAt" to FieldValue.serverTimestamp()
        )
        if (cleanPrev.isNotBlank()) {
            map["previousSummary"] = cleanPrev
        }
        return map
    }

    /**
     * Copies existing optional `parentPortal*` and (when absent) financial/reminder settings from
     * [serverSnap] into [payload] so updating one section of `appSettings/main` never silently wipes
     * another section.
     */
    fun preserveAppSettingsExtras(serverSnap: DocumentSnapshot, payload: MutableMap<String, Any>) {
        if (!serverSnap.exists()) return
        val defaults = AcademySettings()
        if (!payload.containsKey("parentPortalEnabled")) {
            payload["parentPortalEnabled"] = serverSnap.getBoolean("parentPortalEnabled") ?: defaults.parentPortalEnabled
        }
        if (!payload.containsKey("parentConsentVersion")) {
            val ver = serverSnap.getString("parentConsentVersion")?.trim().orEmpty().take(32)
            payload["parentConsentVersion"] = ver.ifBlank { defaults.parentConsentVersion }
        }
        if (!payload.containsKey("parentConsentSummary")) {
            val sum = serverSnap.getString("parentConsentSummary")?.trim().orEmpty().take(600)
            payload["parentConsentSummary"] = sum.ifBlank { defaults.parentConsentSummary }
        }
        if (!payload.containsKey("defaultMonthlyFeePen")) {
            serverSnap.getDouble("defaultMonthlyFeePen")?.takeIf { it in 1.0..10000.0 }?.let {
                payload["defaultMonthlyFeePen"] = it
            }
        }
        if (!payload.containsKey("defaultFeeDueDay")) {
            serverSnap.getLong("defaultFeeDueDay")?.takeIf { it in 1L..28L }?.let {
                payload["defaultFeeDueDay"] = it
            }
        }
        if (!payload.containsKey("sportsTopsVisibleToStudents")) {
            serverSnap.getBoolean("sportsTopsVisibleToStudents")?.let { payload["sportsTopsVisibleToStudents"] = it }
        }
        if (!payload.containsKey("sportsTopsVisibleToTeachers")) {
            serverSnap.getBoolean("sportsTopsVisibleToTeachers")?.let { payload["sportsTopsVisibleToTeachers"] = it }
        }
        if (!payload.containsKey("izipayEnabled")) {
            serverSnap.getBoolean("izipayEnabled")?.let { payload["izipayEnabled"] = it }
        }
        if (!payload.containsKey("izipayEnvironment")) {
            serverSnap.getString("izipayEnvironment")?.takeIf { it in setOf("TEST", "SANDBOX", "PRODUCTION") }?.let {
                payload["izipayEnvironment"] = it
            }
        }
        if (!payload.containsKey("izipayMerchantId")) {
            serverSnap.getString("izipayMerchantId")?.let { payload["izipayMerchantId"] = it.take(80) }
        }
        if (!payload.containsKey("izipayPublicKey")) {
            serverSnap.getString("izipayPublicKey")?.let { payload["izipayPublicKey"] = it.take(180) }
        }
        if (!payload.containsKey("izipayEndpoint")) {
            serverSnap.getString("izipayEndpoint")?.let { payload["izipayEndpoint"] = it.take(240) }
        }
        if (!payload.containsKey("feeRemindersEnabled")) {
            serverSnap.getBoolean("feeRemindersEnabled")?.let { payload["feeRemindersEnabled"] = it }
        }
        if (!payload.containsKey("reminderDaysBeforeDue")) {
            serverSnap.getLong("reminderDaysBeforeDue")?.takeIf { it in 1L..15L }?.let {
                payload["reminderDaysBeforeDue"] = it
            }
        }
        if (!payload.containsKey("overdueRemindersEnabled")) {
            serverSnap.getBoolean("overdueRemindersEnabled")?.let { payload["overdueRemindersEnabled"] = it }
        }
        if (!payload.containsKey("announcementPushDefaultEnabled")) {
            serverSnap.getBoolean("announcementPushDefaultEnabled")?.let {
                payload["announcementPushDefaultEnabled"] = it
            }
        }
    }

    inline fun <reified T> observeQuery(query: Query): Flow<List<T>> =
        query.snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
            }
            .catch { err ->
                val fsErr = SyncAndConflictPolicy.unwrapFirestoreException(err)
                if (fsErr == null && err is CancellationException) throw err
                throw fsErr ?: err
            }
}
