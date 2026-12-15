package com.example.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

data class AppCheckReadiness(
    val isDebugBuild: Boolean,
    val hasFirebaseApp: Boolean,
    val hasRecaptchaSiteKey: Boolean,
    val providerConfigured: Boolean,
    val modeLabel: String,
    val diagnosticMessage: String
)

fun inspectAppCheckReadiness(
    context: Context,
    isDebug: Boolean = BuildConfig.DEBUG
): AppCheckReadiness {
    val hasFirebase = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    val siteKey = if (resId != 0) runCatching { context.getString(resId) }.getOrDefault("") else ""
    val hasRecaptcha = siteKey.isNotBlank()
    val configured = if (isDebug) hasFirebase else (hasFirebase && hasRecaptcha)
    val modeLabel = if (isDebug) "DEBUG_APP_CHECK" else "RECAPTCHA_ENTERPRISE"
    val message = when {
        !hasFirebase -> "FirebaseApp no inicializada aún en el contexto."
        isDebug -> "Modo DEBUG listo con DebugAppCheckProviderFactory."
        hasRecaptcha -> "Modo RELEASE listo con RecaptchaAppCheckProviderFactory."
        else -> "Falta recaptcha_site_key para habilitar App Check en release."
    }
    return AppCheckReadiness(
        isDebugBuild = isDebug,
        hasFirebaseApp = hasFirebase,
        hasRecaptchaSiteKey = hasRecaptcha,
        providerConfigured = configured,
        modeLabel = modeLabel,
        diagnosticMessage = message
    )
}

suspend fun fetchAppCheckTokenDiagnostic(forceRefresh: Boolean = false): Result<String> {
    return try {
        val result = FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh).await()
        val token = result.token
        if (token.isNotBlank()) {
            Result.success("Token App Check emitido (${token.take(8)}...)")
        } else {
            Result.failure(IllegalStateException("App Check devolvió un token vacío."))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() is required before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
