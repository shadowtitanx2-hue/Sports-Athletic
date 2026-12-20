package com.example.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

private const val TAG = "AppCheckInit"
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
        isDebug -> "Modo DEBUG listo con DebugAppCheckProviderFactory (solo debugImplementation)."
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
            AuthAuditTracer.updateAppCheckState("TOKEN_EMITTED")
            Result.success("Token App Check emitido correctamente (longitud=${token.length}, valor omitido por seguridad).")
        } else {
            AuthAuditTracer.updateAppCheckState("TOKEN_EMPTY")
            Result.failure(IllegalStateException("App Check devolvió un token vacío."))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val reason = e::class.java.simpleName.ifBlank { "ERROR" }
        AuthAuditTracer.updateAppCheckState("TOKEN_FAILED($reason)")
        Result.failure(e)
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        installVariantAppCheckProvider(context, intent)
        val mode = if (BuildConfig.DEBUG) "PROVIDER_INSTALLED_DEBUG" else "PROVIDER_INSTALLED_RELEASE"
        AuthAuditTracer.updateAppCheckState(mode)
    } catch (e: Exception) {
        val reason = e::class.java.simpleName.ifBlank { "ERROR" }
        AuthAuditTracer.updateAppCheckState("INIT_FAILED($reason)")
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
