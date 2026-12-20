package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.LocalPreferencesStore
import com.example.model.UserRole
import com.example.util.LimaTime
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

data class PushDeepLinkTarget(
    val targetTab: String,
    val entityId: String,
    val targetUid: String,
    val dedupeKey: String = "",
    val category: String = "",
    val eventType: String = ""
)

data class LockscreenPrivacySummary(
    val publicTitle: String,
    val publicBody: String
)

data class PushEventCopy(
    val title: String,
    val body: String
)

data class NotificationChannelSpec(
    val id: String,
    val displayName: String,
    val description: String,
    val lockscreenVisibility: Int = Notification.VISIBILITY_PRIVATE
)

object FcmNotificationManager {
    private const val TAG = "FcmNotificationMgr"

    // Legacy IDs preserved for backward compatibility
    const val CHANNEL_FEES_PRIVACY = "fees_privacy_channel"
    const val CHANNEL_SPORTS_PRIVACY = "sports_privacy_channel"
    const val CHANNEL_ANNOUNCEMENTS = "announcements_channel"

    // Dedicated Fase 9 category channels (7 required thematic channels)
    const val CHANNEL_GENERAL = "general_channel"
    const val CHANNEL_TRAININGS = "trainings_channel"
    const val CHANNEL_TOURNAMENTS = "tournaments_channel"
    const val CHANNEL_CALL_UPS = "call_ups_channel"
    const val CHANNEL_SPORTS_TV = "sports_tv_channel"
    const val CHANNEL_ADMINISTRATIVE = "administrative_channel"

    const val EXTRA_TARGET_TAB = "extra_target_tab"
    const val EXTRA_ENTITY_ID = "extra_entity_id"
    const val EXTRA_TARGET_UID = "extra_target_uid"
    const val EXTRA_DEDUPE_KEY = "extra_dedupe_key"
    const val EXTRA_CATEGORY = "extra_category"
    const val EXTRA_EVENT_TYPE = "extra_event_type"

    private val FINANCIAL_CATEGORIES = setOf("FINANCIAL", "REMINDER", "PAYMENT_CONFIRMATION")
    private val TOURNAMENT_CATEGORIES = setOf("TOURNAMENTS", "COMPETITION", "MATCH_RESULT")
    private val TRAINING_CATEGORIES = setOf("TRAININGS", "SCHEDULE_CHANGE", "CALENDAR")
    private val CALL_UP_CATEGORIES = setOf("CALL_UPS", "LINEUP")
    private val VIDEO_CATEGORIES = setOf("VIDEOS", "SPORTS_TV")
    private val ADMIN_CATEGORIES = setOf("ADMINISTRATIVE", "ADMIN")
    private val PRIVATE_SPORTS_CATEGORIES = setOf(
        "EVALUATIONS",
        "ATTENDANCE",
        "CALL_UPS",
        "LINEUP",
        "VIDEOS",
        "SPORTS_TV",
        "TRAININGS",
        "ACHIEVEMENTS",
        "SCHEDULE_CHANGE",
        "TOURNAMENTS",
        "COMPETITION",
        "MATCH_RESULT",
        "SPORTS",
        "CALENDAR",
        "RANKINGS"
    )

    fun requiredChannelSpecs(): List<NotificationChannelSpec> = listOf(
        NotificationChannelSpec(
            id = CHANNEL_GENERAL,
            displayName = "General",
            description = "Notificaciones generales de Sports Athletic Lambayeque."
        ),
        NotificationChannelSpec(
            id = CHANNEL_ANNOUNCEMENTS,
            displayName = "Avisos institucionales",
            description = "Comunicados oficiales y novedades institucionales de la academia."
        ),
        NotificationChannelSpec(
            id = CHANNEL_TRAININGS,
            displayName = "Entrenamientos",
            description = "Programación, cambios y cancelaciones de entrenamientos."
        ),
        NotificationChannelSpec(
            id = CHANNEL_TOURNAMENTS,
            displayName = "Torneos y competencias",
            description = "Torneos, resultados, competencias y logros deportivos."
        ),
        NotificationChannelSpec(
            id = CHANNEL_CALL_UPS,
            displayName = "Convocatorias",
            description = "Convocatorias y alineaciones oficiales de equipo (protegidas en pantalla bloqueada)."
        ),
        NotificationChannelSpec(
            id = CHANNEL_SPORTS_TV,
            displayName = "SPORTS TV",
            description = "Nuevo contenido audiovisual y análisis deportivo publicado."
        ),
        NotificationChannelSpec(
            id = CHANNEL_ADMINISTRATIVE,
            displayName = "Administración",
            description = "Actualizaciones administrativas, inscripciones y gestión interna."
        )
    )

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val feesChannel = NotificationChannel(
            CHANNEL_FEES_PRIVACY,
            "Mensualidades y Pagos",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Recordatorios de vencimiento y confirmaciones de mensualidades (oculto en pantalla bloqueada)."
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        val sportsPrivacyChannel = NotificationChannel(
            CHANNEL_SPORTS_PRIVACY,
            "Actividad Deportiva Privada",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Evaluaciones, asistencia y detalles deportivos privados (oculto en pantalla bloqueada)."
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        manager.createNotificationChannel(feesChannel)
        manager.createNotificationChannel(sportsPrivacyChannel)
        requiredChannelSpecs().forEach { spec ->
            val channel = NotificationChannel(
                spec.id,
                spec.displayName,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = spec.description
                lockscreenVisibility = spec.lockscreenVisibility
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun isPrivateFinancialCategory(category: String, isSensitiveFee: Boolean): Boolean =
        isSensitiveFee || category.trim().uppercase() in FINANCIAL_CATEGORIES

    fun isPrivateSportsCategory(category: String): Boolean =
        category.trim().uppercase() in PRIVATE_SPORTS_CATEGORIES

    fun isLockscreenPrivate(category: String, isSensitiveFee: Boolean, targetUid: String = ""): Boolean =
        isPrivateFinancialCategory(category, isSensitiveFee) ||
            isPrivateSportsCategory(category) ||
            targetUid.trim().isNotBlank()

    fun resolveChannelId(category: String, isSensitiveFee: Boolean, targetUid: String = ""): String {
        val normalized = category.trim().uppercase()
        return when {
            isPrivateFinancialCategory(normalized, isSensitiveFee) -> CHANNEL_FEES_PRIVACY
            normalized in CALL_UP_CATEGORIES -> CHANNEL_CALL_UPS
            normalized in TOURNAMENT_CATEGORIES -> CHANNEL_TOURNAMENTS
            normalized in TRAINING_CATEGORIES -> CHANNEL_TRAININGS
            normalized in VIDEO_CATEGORIES -> CHANNEL_SPORTS_TV
            normalized == "ANNOUNCEMENTS" || normalized == "NOTICE" || normalized == "EVENT" -> CHANNEL_ANNOUNCEMENTS
            normalized in ADMIN_CATEGORIES -> CHANNEL_ADMINISTRATIVE
            normalized == "EVALUATIONS" || normalized == "ATTENDANCE" || normalized == "ACHIEVEMENTS" -> CHANNEL_SPORTS_PRIVACY
            normalized == "SPORTS" -> CHANNEL_SPORTS_PRIVACY
            targetUid.trim().isNotBlank() -> CHANNEL_GENERAL
            else -> CHANNEL_GENERAL
        }
    }

    /**
     * Builds standardized, clear Spanish copy for institutional and sports events.
     */
    fun buildDefaultCopyForEvent(eventType: String, detail: String = ""): PushEventCopy {
        val cleanDetail = detail.trim()
        return when (eventType.trim().uppercase()) {
            "TOURNAMENT_CREATED", "TOURNAMENT_PUBLISHED" -> PushEventCopy(
                title = "Nuevo torneo publicado",
                body = cleanDetail.ifBlank { "Revisa las fechas, categorías e inscripciones en la app." }
            )
            "TRAINING_UPDATED" -> PushEventCopy(
                title = "Entrenamiento actualizado",
                body = cleanDetail.ifBlank { "Se modificó el horario o sede de una sesión. Revisa tu agenda." }
            )
            "TRAINING_CANCELLED" -> PushEventCopy(
                title = "Entrenamiento cancelado",
                body = cleanDetail.ifBlank { "Una sesión de entrenamiento fue cancelada. Revisa los detalles en tu agenda." }
            )
            "CALL_UP_PUBLISHED" -> PushEventCopy(
                title = "Nueva convocatoria disponible",
                body = cleanDetail.ifBlank { "Se publicó una convocatoria oficial. Abre la app para confirmar." }
            )
            "SPORTS_TV_PUBLISHED" -> PushEventCopy(
                title = "Nuevo vídeo en SPORTS TV",
                body = cleanDetail.ifBlank { "Ya está disponible un nuevo contenido deportivo en SPORTS TV." }
            )
            "ACHIEVEMENT_APPROVED" -> PushEventCopy(
                title = "Logro deportivo reconocido",
                body = cleanDetail.ifBlank { "Se aprobó un nuevo reconocimiento deportivo en la academia." }
            )
            else -> PushEventCopy(
                title = "Sports Athletic Lambayeque",
                body = cleanDetail.ifBlank { "Tienes una nueva actualización oficial en la app." }
            )
        }
    }

    /**
     * Builds a sanitized lockscreen summary so exact debt amounts, overdue statuses,
     * evaluations, attendance, call-ups, or minor details never leak on a locked screen.
     */
    fun buildFeePrivacySummary(
        category: String,
        isSensitiveFee: Boolean,
        targetUid: String = ""
    ): LockscreenPrivacySummary {
        val normalized = category.trim().uppercase()
        return when {
            isPrivateFinancialCategory(normalized, isSensitiveFee) -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Tienes una actualización en tus mensualidades. Abre la app para ver los detalles."
            )
            normalized in CALL_UP_CATEGORIES -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Tienes una nueva convocatoria disponible. Abre la app para ver los detalles."
            )
            normalized in TOURNAMENT_CATEGORIES -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Nueva actualización de torneos y competencias. Abre la app para revisar."
            )
            normalized in TRAINING_CATEGORIES -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Actualización en tu agenda de entrenamientos. Abre la app para revisar."
            )
            normalized in VIDEO_CATEGORIES -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Nuevo contenido disponible en SPORTS TV."
            )
            isPrivateSportsCategory(normalized) -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Tienes una actualización deportiva en tu cuenta. Abre la app para ver los detalles."
            )
            targetUid.trim().isNotBlank() -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Tienes una notificación privada. Abre la app para ver los detalles."
            )
            else -> LockscreenPrivacySummary(
                publicTitle = "Sports Athletic Lambayeque",
                publicBody = "Nuevo comunicado oficial de la escuela."
            )
        }
    }

    fun isRouteValidForRole(
        targetTab: String,
        role: UserRole,
        parentPortalEnabled: Boolean = false
    ): Boolean {
        val tab = targetTab.trim().uppercase()
        if (tab.isBlank()) return true
        return when (role) {
            UserRole.GUEST -> false
            UserRole.PARENT -> parentPortalEnabled && tab in setOf(
                "HOME", "PAYMENTS", "AGENDA", "ANNOUNCEMENTS", "NOTIFICATIONS"
            )
            UserRole.STUDENT -> tab in setOf(
                "HOME", "PAYMENTS", "AGENDA", "TRAININGS", "PROGRESS", "ANNOUNCEMENTS",
                "NOTIFICATIONS", "TOURNAMENTS", "SPORTS_TV", "CALL_UPS", "ACHIEVEMENTS", "RANKINGS"
            )
            UserRole.TEACHER -> tab in setOf(
                "HOME", "AGENDA", "TRAININGS", "GROUPS", "ANNOUNCEMENTS", "NOTIFICATIONS",
                "TOURNAMENTS", "SPORTS_TV", "CALL_UPS", "ACHIEVEMENTS", "RANKINGS", "PROGRESS"
            )
            UserRole.ADMIN, UserRole.SUPER_ADMIN -> tab in setOf(
                "HOME", "PAYMENTS", "AGENDA", "TRAININGS", "GROUPS", "ANNOUNCEMENTS",
                "NOTIFICATIONS", "TOURNAMENTS", "SPORTS_TV", "CALL_UPS", "ACHIEVEMENTS",
                "RANKINGS", "PROGRESS", "ADMIN", "STUDENTS"
            )
        }
    }

    fun tokenDocumentId(rawToken: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawToken.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun maskToken(rawToken: String): String {
        val clean = rawToken.trim()
        if (clean.length <= 10) return if (clean.isBlank()) "" else "****"
        return "${clean.take(4)}...${clean.takeLast(4)}"
    }

    fun parseDeepLinkIntent(intent: Intent?): PushDeepLinkTarget? {
        if (intent == null) return null
        val targetTab = intent.getStringExtra(EXTRA_TARGET_TAB)?.trim().orEmpty()
        val entityId = intent.getStringExtra(EXTRA_ENTITY_ID)?.trim().orEmpty()
        val targetUid = intent.getStringExtra(EXTRA_TARGET_UID)?.trim().orEmpty()
        val dedupeKey = intent.getStringExtra(EXTRA_DEDUPE_KEY)?.trim().orEmpty()
        val category = intent.getStringExtra(EXTRA_CATEGORY)?.trim().orEmpty()
        val eventType = intent.getStringExtra(EXTRA_EVENT_TYPE)?.trim().orEmpty()
        if (targetTab.isBlank() && entityId.isBlank()) return null
        return PushDeepLinkTarget(
            targetTab = targetTab,
            entityId = entityId,
            targetUid = targetUid,
            dedupeKey = dedupeKey,
            category = category,
            eventType = eventType
        )
    }

    /**
     * Multi-account push isolation guard: only permits showing a notification when
     * an active session exists and either the message has no targetUid or it matches activeUid.
     */
    fun shouldDeliverNotificationForActiveUser(activeUid: String?, targetUid: String?): Boolean {
        val active = activeUid?.trim().orEmpty()
        if (active.isBlank()) return false
        val target = targetUid?.trim().orEmpty()
        return target.isBlank() || target == active
    }

    /**
     * Cancels all previously posted Android tray notifications so an account switch
     * or sign-out never leaves another user's private alerts visible.
     */
    fun clearDisplayedNotifications(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context.applicationContext).cancelAll()
        }.onFailure { err ->
            Log.w(TAG, "Unable to clear displayed notifications", err)
        }
    }

    fun hasPostNotificationsPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun buildNotification(
        context: Context,
        title: String,
        body: String,
        category: String,
        targetTab: String,
        entityId: String,
        targetUid: String,
        isSensitiveFee: Boolean,
        dedupeKey: String = "",
        eventType: String = ""
    ): Notification {
        val channelId = resolveChannelId(category, isSensitiveFee, targetUid)
        val lockPrivate = isLockscreenPrivate(category, isSensitiveFee, targetUid)
        val privacySummary = buildFeePrivacySummary(category, isSensitiveFee, targetUid)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TARGET_TAB, targetTab)
            putExtra(EXTRA_ENTITY_ID, entityId)
            putExtra(EXTRA_TARGET_UID, targetUid)
            putExtra(EXTRA_DEDUPE_KEY, dedupeKey.ifBlank { entityId })
            putExtra(EXTRA_CATEGORY, category)
            putExtra(EXTRA_EVENT_TYPE, eventType)
        }
        val effectiveKey = dedupeKey.ifBlank { entityId }
        val reqCode = ("$targetUid:$targetTab:$effectiveKey").hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            reqCode,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicNotification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(privacySummary.publicTitle)
            .setContentText(privacySummary.publicBody)
            .setAutoCancel(true)
            .build()

        return NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.ifBlank { "Sports Athletic Lambayeque" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(
                if (lockPrivate) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setPublicVersion(publicNotification)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        category: String,
        targetTab: String,
        entityId: String,
        targetUid: String,
        isSensitiveFee: Boolean,
        dedupeKey: String = "",
        eventType: String = ""
    ): Boolean {
        if (!hasPostNotificationsPermission(context)) return false
        createNotificationChannels(context)

        val effectiveKey = dedupeKey.ifBlank { entityId }
        val reqCode = ("$targetUid:$targetTab:$effectiveKey").hashCode()
        val notification = buildNotification(
            context = context,
            title = title,
            body = body,
            category = category,
            targetTab = targetTab,
            entityId = entityId,
            targetUid = targetUid,
            isSensitiveFee = isSensitiveFee,
            dedupeKey = effectiveKey,
            eventType = eventType
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            NotificationManagerCompat.from(context).notify(reqCode, notification)
            true
        } catch (err: SecurityException) {
            Log.w(TAG, "POST_NOTIFICATIONS denied while dispatching notification", err)
            false
        } catch (err: RuntimeException) {
            Log.w(TAG, "Unable to dispatch local notification", err)
            false
        }
    }

    /**
     * Multi-device FCM token sync keyed by SHA-256(token).take(32) so each physical device
     * owns a separate document under users/{uid}/fcmTokens without overwriting others.
     * Payload strictly matches the unchanged firestore.rules 5-field allowlist.
     */
    suspend fun syncTokenForActiveUser(
        context: Context,
        uid: String,
        allowPush: Boolean
    ) {
        if (uid.isBlank()) return
        val prefs = LocalPreferencesStore(context.applicationContext)
        prefs.getOrCreateInstallationId()
        val nowIso = LimaTime.todayDateStr()
        runCatching {
            prefs.recordPushTokenMetadata(
                tokenMasked = "",
                status = "TOKEN_PENDING",
                timestampIso = nowIso,
                appVersion = BuildConfig.VERSION_NAME
            )
            val db = FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            val token = FirebaseMessaging.getInstance().token.await().trim()
            if (token.isBlank()) {
                prefs.recordPushTokenMetadata(
                    tokenMasked = "",
                    status = "TOKEN_PENDING",
                    timestampIso = nowIso,
                    appVersion = BuildConfig.VERSION_NAME
                )
                return
            }
            val masked = maskToken(token)
            prefs.recordPushTokenMetadata(
                tokenMasked = masked,
                status = "TOKEN_OBTAINED",
                timestampIso = nowIso,
                appVersion = BuildConfig.VERSION_NAME
            )

            val docRef = db.collection("users").document(uid)
                .collection("fcmTokens").document(tokenDocumentId(token))
            if (!allowPush) {
                docRef.delete().await()
                prefs.recordPushTokenMetadata(
                    tokenMasked = masked,
                    status = "DISABLED_BY_USER",
                    timestampIso = nowIso,
                    appVersion = BuildConfig.VERSION_NAME
                )
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "token" to token,
                        "platform" to "ANDROID",
                        "activeUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                prefs.recordPushTokenMetadata(
                    tokenMasked = masked,
                    status = "TOKEN_REGISTERED",
                    timestampIso = nowIso,
                    appVersion = BuildConfig.VERSION_NAME
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Token sync failed for $uid: ${err.localizedMessage}")
            runCatching {
                val statusReason = when {
                    err is java.io.IOException || err.message?.contains("network", ignoreCase = true) == true -> "NETWORK_ERROR"
                    err is com.google.firebase.firestore.FirebaseFirestoreException &&
                        err.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED -> "FIRESTORE_PERMISSION_DENIED"
                    err.message?.contains("app check", ignoreCase = true) == true -> "APP_CHECK_REJECTED"
                    err is com.google.firebase.FirebaseException || err is IllegalArgumentException -> "CONFIGURATION_ERROR"
                    else -> "TOKEN_PENDING"
                }
                prefs.recordPushTokenMetadata(
                    tokenMasked = "",
                    status = statusReason,
                    timestampIso = nowIso,
                    appVersion = BuildConfig.VERSION_NAME
                )
            }
        }
    }

    suspend fun unbindTokenForUser(context: Context, uid: String) {
        if (uid.isBlank()) return
        val prefs = LocalPreferencesStore(context.applicationContext)
        runCatching {
            val db = FirebaseFirestore.getInstance(
                context.applicationContext.getString(R.string.firestore_database_id)
            )
            val token = FirebaseMessaging.getInstance().token.await().trim()
            if (token.isNotBlank()) {
                db.collection("users").document(uid)
                    .collection("fcmTokens").document(tokenDocumentId(token))
                    .delete()
                    .await()
            }
            prefs.recordPushTokenMetadata(
                tokenMasked = "",
                status = "UNBOUND",
                timestampIso = LimaTime.todayDateStr(),
                appVersion = BuildConfig.VERSION_NAME
            )
        }.onFailure { err ->
            Log.w(TAG, "Token unbind skipped/failed for $uid: ${err.localizedMessage}")
        }
    }
}
