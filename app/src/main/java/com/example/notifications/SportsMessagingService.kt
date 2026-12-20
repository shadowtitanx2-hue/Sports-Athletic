package com.example.notifications

import com.example.R
import com.example.data.LocalPreferencesStore
import com.example.security.configureAppCheck
import com.example.util.LimaTime
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

class SportsMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val currentUser = Firebase.auth.currentUser ?: return
        if (!currentUser.isEmailVerified) return
        val uid = currentUser.uid
        serviceScope.launch {
            runCatching {
                configureAppCheck(applicationContext, null)
                val db = FirebaseFirestore.getInstance(
                    applicationContext.getString(R.string.firestore_database_id)
                )
                val prefSnap = db.collection("users").document(uid)
                    .collection("preferences").document("channels")
                    .get()
                    .await()
                val allowPush = prefSnap.getBoolean("allowPush") == true
                FcmNotificationManager.syncTokenForActiveUser(applicationContext, uid, allowPush)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val activeUser = Firebase.auth.currentUser
        val activeUid = activeUser?.uid.orEmpty()
        val targetUid = data["targetUid"].orEmpty().trim()

        // Multi-account isolation guard: never render a notification for an inactive/other user or signed-out state
        if (!FcmNotificationManager.shouldDeliverNotificationForActiveUser(activeUid, targetUid)) return
        if (activeUser != null && !activeUser.isEmailVerified) return

        val category = data["category"].orEmpty().ifBlank { "ADMINISTRATIVE" }.trim().uppercase()
        val targetTab = data["targetTab"].orEmpty()
        val entityId = data["entityId"].orEmpty()
        val eventType = data["eventType"].orEmpty()
        val isMandatory = data["mandatory"] == "true"
        val isSensitiveFee = data["sensitiveFee"] == "true" ||
            FcmNotificationManager.isPrivateFinancialCategory(category, isSensitiveFee = false)
        val dedupeKey = data["dedupeKey"].orEmpty().trim().ifBlank {
            if (entityId.isNotBlank()) "${eventType.ifBlank { category }}_${entityId}_${targetUid.ifBlank { activeUid }}" else ""
        }

        val prefs = LocalPreferencesStore(applicationContext)
        val isNew = if (dedupeKey.isNotBlank()) {
            runCatching { runBlocking { prefs.recordPushReceivedIfNew(dedupeKey) } }.getOrDefault(true)
        } else {
            true
        }
        if (!isNew) return

        if (!isMandatory) {
            val muted = runCatching { runBlocking { prefs.mutedNotificationCategories.first() } }
                .getOrDefault(emptySet())
            if (category in muted) return
        }

        val fallbackCopy = FcmNotificationManager.buildDefaultCopyForEvent(eventType)
        val title = data["title"].orEmpty()
            .ifBlank { message.notification?.title.orEmpty() }
            .ifBlank { fallbackCopy.title }
        val body = data["body"].orEmpty()
            .ifBlank { message.notification?.body.orEmpty() }

        if (body.isBlank()) return

        val displayed = FcmNotificationManager.showNotification(
            context = applicationContext,
            title = title,
            body = body,
            category = category,
            targetTab = targetTab,
            entityId = entityId.ifBlank { dedupeKey },
            targetUid = targetUid.ifBlank { activeUid },
            isSensitiveFee = isSensitiveFee,
            dedupeKey = dedupeKey,
            eventType = eventType
        )
        runCatching {
            runBlocking {
                prefs.incrementPushDiagnosticCounter(
                    receivedDelta = 1,
                    displayedDelta = if (displayed) 1 else 0,
                    timestampIso = LimaTime.todayDateStr()
                )
            }
        }
    }
}
