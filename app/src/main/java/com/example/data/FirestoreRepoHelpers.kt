package com.example.data

import android.content.Context
import com.example.R
import com.example.network.BackendApiClient
import com.example.network.BackendApiErrorParser
import com.example.network.BackendApiService
import com.example.network.RealtimeSyncBus
import com.example.util.SyncAndConflictPolicy
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import retrofit2.Response
import java.util.UUID

/**
 * Shared helpers for REST API execution, reactive topic observation via [RealtimeSyncBus],
 * deterministic/unique IDs, and Firebase Auth UID extraction.
 */
internal object FirestoreRepoHelpers {
    fun openNamedDb(context: Context): FirebaseFirestore =
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )

    fun api(): BackendApiService = BackendApiClient.service()

    fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    fun safeDocId(prefix: String, vararg parts: String, maxLen: Int = 120): String =
        SyncAndConflictPolicy.safeDeterministicDocId(prefix, *parts, maxLen = maxLen)

    fun requireUid(auth: FirebaseAuth): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sesión requerida.")

    suspend fun <T> callApi(
        vararg notifyTopics: String,
        block: suspend () -> Response<T>
    ): T {
        val body = BackendApiErrorParser.requireBody(block())
        notifyTopics.forEach { topic ->
            if (topic.isNotBlank()) RealtimeSyncBus.notifyChanged(topic)
        }
        return body
    }

    fun <T> observeRest(
        vararg topics: String,
        pollIntervalMs: Long = 30_000L,
        loader: suspend () -> T
    ): Flow<T> = RealtimeSyncBus.observeTopic(*topics, pollIntervalMs = pollIntervalMs) {
        loader()
    }.catch { err ->
        if (err is CancellationException) throw err
        throw err
    }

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
            "outcome" to outcome.trim().ifBlank { "SUCCESS" }.take(32)
        )
        if (cleanPrev.isNotBlank()) {
            map["previousSummary"] = cleanPrev
        }
        return map
    }
}
