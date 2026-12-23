package com.example.security

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * Non-sensitive in-memory session diagnostic snapshot attached to Firestore failure traces.
 * Security invariant: NEVER holds emails, raw UIDs, passwords, JWTs, App Check tokens, or invite codes.
 */
data class SessionDiagnosticContext(
    val role: String = "UNKNOWN",
    val profileStatus: String = "UNKNOWN",
    val authState: String = "UNKNOWN",
    val emailVerified: Boolean = false,
    val projectId: String = "",
    val databaseId: String = "",
    val appCheckState: String = "NOT_INITIALIZED"
)

/**
 * Structured, non-sensitive diagnostic tracer for Auth, App Check, and Firestore operations.
 * Security invariant: NEVER logs passwords, ID/App Check/refresh tokens, invite/admin codes,
 * raw email addresses, or private user payloads.
 */
object AuthAuditTracer {
    private const val TAG = "AuthAuditTracer"

    private val EMAIL_REGEX = Regex("[a-zA-Z0-9_.+-]+@[a-zA-Z0-9-]+\\.[a-zA-Z0-9-.]+")
    private val BEARER_OR_JWT_REGEX = Regex("(Bearer\\s+)?eyJ[a-zA-Z0-9_-]{8,}\\.[a-zA-Z0-9_-]{8,}\\.[a-zA-Z0-9_-]*")
    private val TOKEN_KV_REGEX = Regex("(?i)(token|password|secret|code|apikey|api_key)=[^\\s,&;]+")
    private val UUID_SUFFIX_REGEX = Regex("([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-)[0-9a-fA-F]{12}")

    private val sessionContextRef = AtomicReference(SessionDiagnosticContext())

    fun currentSessionContext(): SessionDiagnosticContext = sessionContextRef.get()

    fun updateSessionContext(
        role: String? = null,
        profileStatus: String? = null,
        authState: String? = null,
        emailVerified: Boolean? = null,
        projectId: String? = null,
        databaseId: String? = null,
        appCheckState: String? = null
    ) {
        while (true) {
            val prev = sessionContextRef.get()
            val next = prev.copy(
                role = role?.trim()?.ifBlank { "UNKNOWN" } ?: prev.role,
                profileStatus = profileStatus?.trim()?.ifBlank { "UNKNOWN" } ?: prev.profileStatus,
                authState = authState?.trim()?.ifBlank { "UNKNOWN" } ?: prev.authState,
                emailVerified = emailVerified ?: prev.emailVerified,
                projectId = projectId?.trim() ?: prev.projectId,
                databaseId = databaseId?.trim() ?: prev.databaseId,
                appCheckState = appCheckState?.let { sanitizeText(it, 80) }?.ifBlank { prev.appCheckState }
                    ?: prev.appCheckState
            )
            if (sessionContextRef.compareAndSet(prev, next)) return
        }
    }

    fun updateAppCheckState(state: String) {
        updateSessionContext(appCheckState = state)
    }

    fun clearSessionContext() {
        while (true) {
            val prev = sessionContextRef.get()
            val next = prev.copy(
                role = "UNKNOWN",
                profileStatus = "UNKNOWN",
                authState = "SIGNED_OUT",
                emailVerified = false
            )
            if (sessionContextRef.compareAndSet(prev, next)) return
        }
    }

    fun generateCorrelationId(): String =
        "corr_${UUID.randomUUID().toString().replace("-", "").take(10)}"

    fun sanitizeUid(uid: String?): String {
        val clean = uid?.trim().orEmpty()
        if (clean.isEmpty()) return "uid_none"
        return "uid_${clean.take(6)}***"
    }

    fun sanitizeText(raw: String?, maxLen: Int = 220): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(EMAIL_REGEX, "[REDACTED_EMAIL]")
            .replace(BEARER_OR_JWT_REGEX, "[REDACTED_TOKEN]")
            .replace(TOKEN_KV_REGEX, "$1=[REDACTED]")
            .replace(UUID_SUFFIX_REGEX, "$1[REDACTED]")
            .replace('\n', ' ')
            .trim()
            .take(maxLen)
    }

    fun isExplicitAppCheckRejection(message: String?): Boolean {
        val lower = message?.lowercase().orEmpty()
        return lower.contains("app check") ||
            lower.contains("appcheck") ||
            lower.contains("app_check") ||
            lower.contains("attestation") ||
            lower.contains("play integrity") ||
            lower.contains("playintegrity") ||
            lower.contains("recaptcha") ||
            lower.contains("check permission denied")
    }

    fun classifyFirestoreErrorCode(error: Throwable): String {
        val apiErr = generateSequence(error) { it.cause }
            .filterIsInstance<com.example.network.BackendApiException>()
            .firstOrNull()
        if (apiErr != null) {
            return apiErr.errorCode.ifBlank { "HTTP_${apiErr.httpStatus}" }
        }
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsErr != null) {
            if ((fsErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                    fsErr.code == FirebaseFirestoreException.Code.UNAUTHENTICATED) &&
                isExplicitAppCheckRejection(fsErr.message)
            ) {
                return "APP_CHECK_REJECTED"
            }
            return fsErr.code.name
        }
        return when {
            isExplicitAppCheckRejection(error.message) -> "APP_CHECK_REJECTED"
            error is IOException -> "IO_ERROR"
            else -> error::class.java.simpleName.ifBlank { "UNKNOWN" }
        }
    }

    fun logEvent(
        event: String,
        correlationId: String,
        uid: String?,
        authStatus: String,
        result: String,
        details: String = ""
    ) {
        val safeUid = sanitizeUid(uid)
        val safeDetails = sanitizeText(details, 180)
        val msg = "TRACE: event=$event corr=$correlationId uid=$safeUid " +
            "authStatus=$authStatus result=$result details=$safeDetails"
        runCatching { Log.d(TAG, msg) }
    }

    fun logFirestoreFailure(
        path: String,
        method: String,
        errorCode: String,
        uid: String?,
        rbacStatus: String,
        networkState: String,
        correlationId: String
    ) {
        logStructuredFirestoreFailure(
            operation = method,
            collection = path.substringBefore('/').ifBlank { "unknown" },
            path = path,
            repository = "",
            function = "",
            role = rbacStatus,
            authState = if (uid.isNullOrBlank()) "SIGNED_OUT" else "AUTHENTICATED",
            emailVerified = false,
            profileStatus = currentSessionContext().profileStatus,
            projectId = "",
            databaseId = "",
            buildVariant = "",
            appCheckState = currentSessionContext().appCheckState,
            firestoreCode = errorCode,
            retryAttempt = 0,
            uid = uid,
            networkState = networkState,
            correlationId = correlationId
        )
    }

    fun formatStructuredFirestoreFailure(
        operation: String,
        collection: String,
        path: String,
        repository: String = "",
        function: String = "",
        role: String = "UNKNOWN",
        authState: String = "UNKNOWN",
        emailVerified: Boolean = false,
        profileStatus: String = "UNKNOWN",
        projectId: String = "",
        databaseId: String = "",
        buildVariant: String = "",
        appCheckState: String = "UNKNOWN",
        firestoreCode: String,
        retryAttempt: Int = 0,
        uid: String? = null,
        networkState: String = "",
        sanitizedMessage: String = "",
        correlationId: String = generateCorrelationId(),
        timestampMs: Long = System.currentTimeMillis()
    ): String {
        val ctx = sessionContextRef.get()
        val resolvedRole = role.ifBlank { "UNKNOWN" }.let { if (it == "UNKNOWN" || it == "AUTHENTICATED") ctx.role.ifBlank { it } else it }
        val resolvedProfileStatus = profileStatus.ifBlank { "UNKNOWN" }.let { if (it == "UNKNOWN") ctx.profileStatus else it }
        val resolvedAuthState = authState.ifBlank { "UNKNOWN" }.let { if (it == "UNKNOWN") ctx.authState else it }
        val resolvedEmailVerified = emailVerified || (resolvedAuthState == "AUTHENTICATED" && ctx.emailVerified)
        val resolvedProject = projectId.ifBlank { ctx.projectId }
        val resolvedDb = databaseId.ifBlank { ctx.databaseId }
        val resolvedAppCheck = when {
            appCheckState.isBlank() || appCheckState == "UNKNOWN" || appCheckState == "NOT_CHECKED" -> ctx.appCheckState
            else -> appCheckState
        }
        val safeUid = sanitizeUid(uid)
        val safeMsg = sanitizeText(sanitizedMessage, 200)

        return buildString {
            append("FIRESTORE_FAILURE:")
            append(" ts=").append(timestampMs)
            append(" corr=").append(correlationId)
            append(" op=").append(operation)
            append(" col=").append(collection)
            append(" path=").append(path)
            if (repository.isNotBlank()) append(" repo=").append(repository)
            if (function.isNotBlank()) append(" fn=").append(function)
            append(" code=").append(firestoreCode)
            append(" uid=").append(safeUid)
            append(" role=").append(resolvedRole)
            append(" authState=").append(resolvedAuthState)
            append(" emailVerified=").append(resolvedEmailVerified)
            append(" profileStatus=").append(resolvedProfileStatus)
            if (resolvedProject.isNotBlank()) append(" project=").append(resolvedProject)
            if (resolvedDb.isNotBlank()) append(" db=").append(resolvedDb)
            if (buildVariant.isNotBlank()) append(" variant=").append(buildVariant)
            append(" appCheck=").append(sanitizeText(resolvedAppCheck, 80))
            append(" retry=").append(retryAttempt)
            if (networkState.isNotBlank()) append(" network=").append(networkState)
            if (safeMsg.isNotBlank()) append(" msg=").append(safeMsg)
        }
    }

    fun logStructuredFirestoreFailure(
        operation: String,
        collection: String,
        path: String,
        repository: String = "",
        function: String = "",
        role: String = "UNKNOWN",
        authState: String = "UNKNOWN",
        emailVerified: Boolean = false,
        profileStatus: String = "UNKNOWN",
        projectId: String = "",
        databaseId: String = "",
        buildVariant: String = "",
        appCheckState: String = "UNKNOWN",
        firestoreCode: String,
        retryAttempt: Int = 0,
        uid: String? = null,
        networkState: String = "",
        sanitizedMessage: String = "",
        correlationId: String = generateCorrelationId(),
        level: String = "E"
    ) {
        val msg = formatStructuredFirestoreFailure(
            operation = operation,
            collection = collection,
            path = path,
            repository = repository,
            function = function,
            role = role,
            authState = authState,
            emailVerified = emailVerified,
            profileStatus = profileStatus,
            projectId = projectId,
            databaseId = databaseId,
            buildVariant = buildVariant,
            appCheckState = appCheckState,
            firestoreCode = firestoreCode,
            retryAttempt = retryAttempt,
            uid = uid,
            networkState = networkState,
            sanitizedMessage = sanitizedMessage,
            correlationId = correlationId
        )
        runCatching {
            when (level) {
                "D" -> Log.d(TAG, msg)
                "W" -> Log.w(TAG, msg)
                else -> Log.e(TAG, msg)
            }
        }
    }

    fun formatAuthorizationDecision(
        action: String,
        allowed: Boolean,
        code: String,
        uid: String?,
        role: String,
        accountStatus: String,
        authState: String,
        profileLoadState: String,
        databaseId: String = "",
        reason: String = ""
    ): String {
        val ctx = sessionContextRef.get()
        val resolvedDb = databaseId.ifBlank { ctx.databaseId }
        val safeUid = sanitizeUid(uid)
        val safeReason = sanitizeText(reason, 160)
        return buildString {
            append("AUTH_DECISION:")
            append(" op=").append(action)
            append(" decision=").append(if (allowed) "ALLOWED" else "DENIED")
            append(" code=").append(code)
            append(" uid=").append(safeUid)
            append(" role=").append(role.ifBlank { "UNKNOWN" })
            append(" status=").append(accountStatus.ifBlank { "UNKNOWN" })
            append(" authState=").append(authState.ifBlank { "UNKNOWN" })
            append(" profileState=").append(profileLoadState.ifBlank { "UNKNOWN" })
            if (resolvedDb.isNotBlank()) append(" db=").append(resolvedDb)
            if (safeReason.isNotBlank()) append(" reason=").append(safeReason)
        }
    }

    fun logAuthorizationDecision(
        action: String,
        allowed: Boolean,
        code: String,
        uid: String?,
        role: String,
        accountStatus: String,
        authState: String,
        profileLoadState: String,
        databaseId: String = "",
        reason: String = ""
    ) {
        val msg = formatAuthorizationDecision(
            action = action,
            allowed = allowed,
            code = code,
            uid = uid,
            role = role,
            accountStatus = accountStatus,
            authState = authState,
            profileLoadState = profileLoadState,
            databaseId = databaseId,
            reason = reason
        )
        runCatching {
            if (allowed) Log.d(TAG, msg) else Log.w(TAG, msg)
        }
    }
}
