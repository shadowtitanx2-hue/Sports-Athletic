package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.security.FeatureFlags

enum class TeacherWidgetAction(val intentAction: String) {
    RECORD_VIDEO(QuickRecordWidgetProvider.ACTION_QUICK_RECORD_VIDEO),
    ATTENDANCE(QuickRecordWidgetProvider.ACTION_QUICK_ATTENDANCE),
    NEXT_SESSION(QuickRecordWidgetProvider.ACTION_QUICK_NEXT_SESSION),
    TRAINING(QuickRecordWidgetProvider.ACTION_QUICK_TRAINING)
}

/**
 * Android Home Screen widget offering 4 explicit shortcuts for authenticated coaching staff:
 * 1) Quick video capture (opens screen; never starts recording automatically or accesses camera)
 * 2) Attendance registration
 * 3) Next session schedule
 * 4) Training Planner module
 *
 * PRIVACY & SAFETY: Never displays student names, emails, or other groups' data. Every tap opens
 * MainActivity where authentication, RBAC role verification, and runtime permissions are enforced.
 */
class QuickRecordWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val enabled = FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED
        val safeHint = readNextSessionHint(context)
        appWidgetIds.forEach { appWidgetId ->
            val views = buildRemoteViews(
                context = context,
                appWidgetId = appWidgetId,
                enabled = enabled,
                safeNextSessionHint = safeHint
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    companion object {
        const val ACTION_QUICK_RECORD_VIDEO = "com.example.action.QUICK_RECORD_VIDEO"
        const val ACTION_QUICK_ATTENDANCE = "com.example.action.QUICK_ATTENDANCE"
        const val ACTION_QUICK_NEXT_SESSION = "com.example.action.QUICK_NEXT_SESSION"
        const val ACTION_QUICK_TRAINING = "com.example.action.QUICK_TRAINING"

        private const val PREFS_NAME = "sal_widget_safe_cache"
        private const val KEY_NEXT_SESSION_HINT = "next_session_time_hint"
        private const val MAX_HINT_LENGTH = 32
        private val LONG_DIGIT_REGEX = Regex("\\d{7,}")
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun resolveAction(
            action: String?,
            enabled: Boolean = FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED
        ): TeacherWidgetAction? {
            if (!enabled || action.isNullOrBlank()) return null
            return TeacherWidgetAction.entries.firstOrNull { it.intentAction == action }
        }

        /**
         * Ensures only compact, non-personal time/date hints can ever be rendered on the widget.
         * Rejects emails, URLs, and long numeric identifiers (e.g. DNI or phone numbers).
         */
        fun sanitizeNextSessionHint(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val collapsed = raw.replace(WHITESPACE_REGEX, " ").trim()
            if (collapsed.isEmpty()) return ""
            val lower = collapsed.lowercase()
            if (collapsed.contains("@") || lower.contains("http://") || lower.contains("https://")) {
                return ""
            }
            if (LONG_DIGIT_REGEX.containsMatchIn(collapsed)) {
                return ""
            }
            return collapsed.take(MAX_HINT_LENGTH).trim()
        }

        fun updateNextSessionHint(context: Context, rawTimeOnlyHint: String?) {
            val safe = sanitizeNextSessionHint(rawTimeOnlyHint)
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_NEXT_SESSION_HINT, safe)
                    .apply()
                refreshAllWidgets(context.applicationContext)
            }
        }

        fun clearWidgetState(context: Context) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_NEXT_SESSION_HINT)
                    .apply()
                refreshAllWidgets(context.applicationContext)
            }
        }

        fun readNextSessionHint(context: Context): String {
            return runCatching {
                val stored = context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_NEXT_SESSION_HINT, "")
                sanitizeNextSessionHint(stored)
            }.getOrDefault("")
        }

        fun refreshAllWidgets(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext) ?: return
                val component = ComponentName(appContext, QuickRecordWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                val enabled = FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED
                val hint = readNextSessionHint(appContext)
                ids.forEach { id ->
                    manager.updateAppWidget(id, buildRemoteViews(appContext, id, enabled, hint))
                }
            }
        }

        /**
         * Requests the Android launcher to pin the teacher widget on API 26+.
         * Returns false gracefully on API 24-25 or unsupported launchers so the UI can direct the
         * teacher to the built-in in-app quick-access strip.
         */
        fun requestPinWidget(context: Context): Boolean {
            if (!FeatureFlags.ANDROID_RECORDING_WIDGET_ENABLED) return false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            return runCatching {
                val manager = AppWidgetManager.getInstance(context.applicationContext) ?: return false
                if (!manager.isRequestPinAppWidgetSupported) return false
                val provider = ComponentName(context.applicationContext, QuickRecordWidgetProvider::class.java)
                manager.requestPinAppWidget(provider, null, null)
            }.getOrDefault(false)
        }

        fun buildRemoteViews(
            context: Context,
            appWidgetId: Int,
            enabled: Boolean,
            safeNextSessionHint: String = ""
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_record)
            if (!enabled) {
                val disabledLabel = context.getString(R.string.widget_disabled_label)
                val fallback = buildPendingIntent(context, appWidgetId * 10, action = null)
                views.setTextViewText(R.id.widget_status_subtitle, disabledLabel)
                views.setTextViewText(R.id.widget_quick_record_cta, disabledLabel)
                views.setTextViewText(R.id.widget_btn_attendance, disabledLabel)
                views.setTextViewText(R.id.widget_btn_next_session, disabledLabel)
                views.setTextViewText(R.id.widget_btn_training, disabledLabel)
                views.setOnClickPendingIntent(R.id.widget_quick_record_root, fallback)
                views.setOnClickPendingIntent(R.id.widget_quick_record_cta, fallback)
                views.setOnClickPendingIntent(R.id.widget_btn_attendance, fallback)
                views.setOnClickPendingIntent(R.id.widget_btn_next_session, fallback)
                views.setOnClickPendingIntent(R.id.widget_btn_training, fallback)
                return views
            }

            val cleanHint = sanitizeNextSessionHint(safeNextSessionHint)
            val subtitle = if (cleanHint.isNotBlank()) {
                cleanHint
            } else {
                context.getString(R.string.widget_quick_record_subtitle)
            }
            views.setTextViewText(R.id.widget_status_subtitle, subtitle)
            views.setTextViewText(R.id.widget_quick_record_cta, context.getString(R.string.widget_btn_record))
            views.setTextViewText(R.id.widget_btn_attendance, context.getString(R.string.widget_btn_attendance))
            views.setTextViewText(R.id.widget_btn_next_session, context.getString(R.string.widget_btn_next_session))
            views.setTextViewText(R.id.widget_btn_training, context.getString(R.string.widget_btn_training))

            val recordPi = buildPendingIntent(context, appWidgetId * 10 + 1, ACTION_QUICK_RECORD_VIDEO)
            val attendancePi = buildPendingIntent(context, appWidgetId * 10 + 2, ACTION_QUICK_ATTENDANCE)
            val nextSessionPi = buildPendingIntent(context, appWidgetId * 10 + 3, ACTION_QUICK_NEXT_SESSION)
            val trainingPi = buildPendingIntent(context, appWidgetId * 10 + 4, ACTION_QUICK_TRAINING)

            views.setOnClickPendingIntent(R.id.widget_quick_record_root, recordPi)
            views.setOnClickPendingIntent(R.id.widget_quick_record_cta, recordPi)
            views.setOnClickPendingIntent(R.id.widget_btn_attendance, attendancePi)
            views.setOnClickPendingIntent(R.id.widget_btn_next_session, nextSessionPi)
            views.setOnClickPendingIntent(R.id.widget_btn_training, trainingPi)
            return views
        }

        private fun buildPendingIntent(
            context: Context,
            requestCode: Int,
            action: String?
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                if (!action.isNullOrBlank()) {
                    this.action = action
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
