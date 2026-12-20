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
private val installLock = Any()
private val installedApps = java.util.WeakHashMap<FirebaseApp, Boolean>()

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
        val appContext = context.applicationContext ?: context
        val firebaseApp = if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(appContext)
        } else {
            FirebaseApp.getInstance()
        }
        if (firebaseApp == null) {
            AuthAuditTracer.updateAppCheckState("INIT_FAILED(NO_FIREBASE_APP)")
            Log.e(TAG, "FirebaseApp could not be initialized before App Check setup.")
            return
        }
        val shouldInstall = synchronized(installLock) {
            if (installedApps[firebaseApp] == true) {
                false
            } else {
                true
            }
        }
        if (!shouldInstall) {
            if (BuildConfig.DEBUG && !intent?.getStringExtra("FIREBASE_APPCHECK_DEBUG_TOKEN").isNullOrBlank()) {
                Log.w(
                    TAG,
                    "App Check provider is already installed for this process; ignoring late debug token extra (value omitted). Restart process to apply a new debug secret."
                )
            }
            return
        }
        val installed = installVariantAppCheckProvider(appContext, intent)
        if (installed) {
            synchronized(installLock) {
                installedApps[firebaseApp] = true
            }
            val mode = if (BuildConfig.DEBUG) "PROVIDER_INSTALLED_DEBUG" else "PROVIDER_INSTALLED_RELEASE"
            AuthAuditTracer.updateAppCheckState(mode)
        } else {
            AuthAuditTracer.updateAppCheckState("INIT_FAILED(PROVIDER_NOT_INSTALLED)")
        }
    } catch (e: Exception) {
        val reason = e::class.java.simpleName.ifBlank { "ERROR" }
        AuthAuditTracer.updateAppCheckState("INIT_FAILED($reason)")
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

@androidx.annotation.VisibleForTesting
internal fun isAppCheckInstalledFor(firebaseApp: FirebaseApp): Boolean =
    synchronized(installLock) { installedApps[firebaseApp] == true }

@androidx.annotation.VisibleForTesting
internal fun resetAppCheckInstallGuardForTests() {
    synchronized(installLock) {
        installedApps.clear()
    }
}
