package com.example.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private val DEBUG_TOKEN_UUID_REGEX = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)

internal fun normalizeDebugTokenExtra(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() }

internal fun isStandardDebugTokenFormat(token: String): Boolean =
    DEBUG_TOKEN_UUID_REGEX.matches(token)

/**
 * Debug-only App Check installer. This source set is compiled exclusively into debug builds
 * so DebugAppCheckProviderFactory is never packaged inside release APKs.
 */
internal fun installVariantAppCheckProvider(context: Context, intent: Intent?): Boolean {
    val appContext = context.applicationContext ?: context
    val firebaseApp = FirebaseApp.getInstance()
    val rawExtra = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
    val debugToken = normalizeDebugTokenExtra(rawExtra)
    if (debugToken != null) {
        if (!isStandardDebugTokenFormat(debugToken)) {
            Log.w(
                TAG,
                "App Check debug token extra does not match standard UUID format (value omitted); Firebase may reject it with HTTP 403."
            )
        }
        val persistenceKey = firebaseApp.persistenceKey
        val prefs = appContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        // Synchronous commit() is required before DebugAppCheckProvider reads SharedPreferences.
        val persisted = prefs.edit()
            .putString(DEBUG_SECRET_KEY, debugToken)
            .commit()
        if (persisted) {
            Log.d(TAG, "App Check debug secret persisted synchronously (value omitted).")
        } else {
            Log.w(TAG, "Failed to persist App Check debug secret synchronously (value omitted).")
        }
    } else if (rawExtra != null) {
        Log.w(TAG, "Blank App Check debug token extra ignored; Firebase SDK will manage local debug secret.")
    } else {
        Log.w(TAG, "No debug token extra provided; Firebase SDK will manage local debug secret.")
    }

    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    Log.d(TAG, "DebugAppCheckProviderFactory installed (debug build only).")
    return true
}
