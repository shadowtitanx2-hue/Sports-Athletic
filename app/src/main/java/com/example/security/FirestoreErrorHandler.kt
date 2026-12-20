package com.example.security

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
    repository: String = "",
    function: String = "",
    appCheckState: String = "NOT_CHECKED"
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = runCatching { FirebaseAuth.getInstance() }.getOrNull()
    val currentUser = auth?.currentUser
    val projectId = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull().orEmpty()
    val buildVariant = if (BuildConfig.DEBUG) "debug" else "release"
    val safePath = path?.trim().orEmpty().ifBlank { "unknown" }
    val collection = safePath.substringBefore('/').ifBlank { "unknown" }
    val firestoreCode = AuthAuditTracer.classifyFirestoreErrorCode(rootError)
    val sanitizedError = AuthAuditTracer.sanitizeText(rootError.message ?: rootError.toString(), 220)
    val correlationId = AuthAuditTracer.generateCorrelationId()

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("hasEmail", !provider.email.isNullOrBlank())
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", AuthAuditTracer.sanitizeUid(currentUser?.uid))
        put("emailMasked", maskEmail(currentUser?.email.orEmpty()))
        put("emailVerified", currentUser?.isEmailVerified ?: false)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("correlationId", correlationId)
        put("errorCode", firestoreCode)
        put("error", sanitizedError)
        put("operationType", operationType.value)
        put("path", safePath)
        put("projectId", projectId)
        put("buildVariant", buildVariant)
        put("authInfo", authInfoJson)
    }

    val isTeardownRead = currentUser == null &&
        rootError is FirebaseFirestoreException &&
        rootError.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
        (operationType == OperationType.GET || operationType == OperationType.LIST)

    val diag = AuthAuditTracer.currentSessionContext()
    AuthAuditTracer.logStructuredFirestoreFailure(
        operation = operationType.value.uppercase(),
        collection = collection,
        path = safePath,
        repository = repository,
        function = function,
        role = if (currentUser == null) "UNAUTHENTICATED" else diag.role.ifBlank { "UNKNOWN" },
        authState = if (currentUser == null) "SIGNED_OUT" else "AUTHENTICATED",
        emailVerified = currentUser?.isEmailVerified == true,
        profileStatus = if (currentUser == null) "SIGNED_OUT" else diag.profileStatus,
        projectId = projectId.ifBlank { diag.projectId },
        databaseId = diag.databaseId,
        buildVariant = buildVariant,
        appCheckState = if (appCheckState == "NOT_CHECKED") diag.appCheckState else appCheckState,
        firestoreCode = firestoreCode,
        retryAttempt = 0,
        uid = currentUser?.uid,
        sanitizedMessage = sanitizedError,
        correlationId = correlationId,
        level = if (isTeardownRead) "D" else "E"
    )

    val jsonString = errorInfoJson.toString()
    if (isTeardownRead) {
        Log.d("FirestoreError", "Suppressed signed-out teardown read: $jsonString")
    } else {
        Log.e("FirestoreError", "Firestore Error: $jsonString")
    }
    return jsonString
}
