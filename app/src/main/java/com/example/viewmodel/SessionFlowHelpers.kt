package com.example.viewmodel

import android.util.Log
import com.example.model.UiState
import com.example.network.BackendApiException
import com.example.util.SalErrorClassifier
import com.example.util.SyncAndConflictPolicy
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Returns true strictly when [expectedUid] is no longer the active Firebase Auth user
 * (sign-out or account switch teardown). Never suppresses errors while the same user
 * remains signed in or if Firebase Auth is unavailable (e.g. unit tests).
 */
internal fun isSessionTeardownFor(expectedUid: String): Boolean {
    if (expectedUid.isBlank()) return false
    return runCatching {
        FirebaseAuth.getInstance().currentUser?.uid != expectedUid
    }.getOrDefault(false)
}

/**
 * Converts a repository [Flow] into a [StateFlow] of [UiState], unwrapping
 * [BackendApiException] and legacy [FirebaseFirestoreException] causes, translating errors via [SalErrorClassifier],
 * and dropping only `401/403` / `PERMISSION_DENIED` events emitted strictly after sign-out/switch
 * teardown for [expectedUid]. Active-session errors are always logged and surfaced.
 */
internal fun <T> Flow<T>.toSafeSessionState(
    scope: CoroutineScope,
    expectedUid: String,
    tag: String,
    label: String,
    initial: UiState<T> = UiState.Loading
): StateFlow<UiState<T>> =
    this.map<T, UiState<T>> { UiState.Success(it) }
        .catch { error ->
            val apiErr = generateSequence(error) { it.cause }
                .filterIsInstance<BackendApiException>()
                .firstOrNull()
            val fsErr = SyncAndConflictPolicy.unwrapFirestoreException(error)
            if (apiErr == null && fsErr == null && error is CancellationException) throw error
            val isAuthTeardownError =
                (apiErr?.httpStatus == 401 || apiErr?.httpStatus == 403) ||
                    (fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
            if (isAuthTeardownError && isSessionTeardownFor(expectedUid)) {
                Log.d(tag, "Ignored post-teardown auth rejection observing $label")
                return@catch
            }
            val root = apiErr ?: fsErr ?: error
            val diag = com.example.security.AuthAuditTracer.currentSessionContext()
            com.example.security.AuthAuditTracer.logStructuredFirestoreFailure(
                operation = "REST_OBSERVE",
                collection = label,
                path = label,
                repository = tag,
                function = "toSafeSessionState",
                role = diag.role,
                authState = if (expectedUid.isBlank()) "SIGNED_OUT" else "AUTHENTICATED",
                emailVerified = diag.emailVerified,
                profileStatus = diag.profileStatus,
                projectId = diag.projectId,
                databaseId = diag.databaseId,
                buildVariant = if (com.example.BuildConfig.DEBUG) "debug" else "release",
                appCheckState = diag.appCheckState,
                firestoreCode = com.example.security.AuthAuditTracer.classifyFirestoreErrorCode(root),
                uid = expectedUid,
                sanitizedMessage = com.example.security.AuthAuditTracer.sanitizeText(root.message ?: root.toString(), 200),
                level = "E"
            )
            Log.w(tag, "Error observing $label", root)
            emit(UiState.Error(SalErrorClassifier.toFriendlyMessage(root, subject = label)))
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = initial
        )
