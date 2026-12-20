package com.example.security

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = try {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId) else throw IllegalStateException("default_web_client_id missing")
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: NoCredentialException) {
            onUnauthenticated()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun registerWithEmailAndPassword(
    email: String,
    pass: String,
    accessCode: String = "",
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val cleanEmail = email.trim().lowercase()
    val cleanPass = pass.trim()

    if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
        onError("Ingresa un correo electrónico válido.")
        return
    }
    if (cleanPass.length < 6) {
        onError("La contraseña debe tener al menos 6 caracteres.")
        return
    }

    scope.launch {
        try {
            val auth = Firebase.auth
            val result = auth.createUserWithEmailAndPassword(cleanEmail, cleanPass).await()
            try {
                result.user?.sendEmailVerification()?.await()
            } catch (verErr: CancellationException) {
                throw verErr
            } catch (verErr: Exception) {
                Log.w("Auth", "Verification email send failed: ${verErr.message}")
            }
            onSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Registration failed: ${(e as? FirebaseAuthException)?.errorCode ?: e.javaClass.simpleName}")
            val errorCode = (e as? FirebaseAuthException)?.errorCode.orEmpty()
            val msg = when {
                e is FirebaseAuthUserCollisionException ||
                    errorCode == "ERROR_EMAIL_ALREADY_IN_USE" ||
                    e.localizedMessage?.contains("email-already-in-use") == true ||
                    e.localizedMessage?.contains("already in use") == true ->
                    "No se pudo completar el registro con este correo. Si ya tienes cuenta, inicia sesión o usa '¿Olvidaste tu contraseña?'."
                errorCode == "ERROR_WEAK_PASSWORD" ->
                    "La contraseña no cumple los requisitos mínimos de seguridad."
                else -> "No se pudo registrar la cuenta. Verifica tus datos e intenta nuevamente."
            }
            onError(msg)
        }
    }
}

enum class AuthSignInErrorKind {
    INVALID_CREDENTIALS,
    USER_DISABLED,
    USER_NOT_FOUND,
    TOO_MANY_REQUESTS,
    NETWORK_OR_UNKNOWN
}

data class AuthSignInFailure(
    val message: String,
    val kind: AuthSignInErrorKind
)

fun mapFirebaseAuthSignInError(errorCode: String?, rawMessage: String?): AuthSignInFailure {
    val code = errorCode?.trim()?.uppercase().orEmpty()
    val raw = rawMessage.orEmpty()
    return when {
        code == "ERROR_USER_DISABLED" ||
            raw.contains("USER_DISABLED", ignoreCase = true) ||
            raw.contains("has been disabled", ignoreCase = true) ->
            AuthSignInFailure(
                message = "Esta cuenta ha sido deshabilitada o suspendida por la administración. No puede iniciar sesión.",
                kind = AuthSignInErrorKind.USER_DISABLED
            )
        code == "ERROR_USER_NOT_FOUND" ||
            raw.contains("USER_NOT_FOUND", ignoreCase = true) ->
            AuthSignInFailure(
                message = "No encontramos esta cuenta en Firebase (puede haber sido eliminada). Puedes quitarla de este dispositivo.",
                kind = AuthSignInErrorKind.USER_NOT_FOUND
            )
        code == "ERROR_WRONG_PASSWORD" ||
            code == "ERROR_INVALID_CREDENTIAL" ||
            raw.contains("password", ignoreCase = true) ||
            raw.contains("credential", ignoreCase = true) ||
            raw.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) ->
            AuthSignInFailure(
                message = "Correo o contraseña incorrectos. Si no recuerdas tu clave, usa '¿Olvidaste tu contraseña?'.",
                kind = AuthSignInErrorKind.INVALID_CREDENTIALS
            )
        code == "ERROR_TOO_MANY_REQUESTS" ->
            AuthSignInFailure(
                message = "Demasiados intentos fallidos. Espera unos minutos antes de volver a intentar.",
                kind = AuthSignInErrorKind.TOO_MANY_REQUESTS
            )
        else ->
            AuthSignInFailure(
                message = "No se pudo iniciar sesión. Verifica tu conexión e intenta nuevamente.",
                kind = AuthSignInErrorKind.NETWORK_OR_UNKNOWN
            )
    }
}

fun signInWithEmailAndPasswordClicked(
    email: String,
    pass: String,
    accessCode: String = "",
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthErrorDetail: ((AuthSignInFailure) -> Unit)? = null
) {
    val cleanEmail = email.trim().lowercase()
    val cleanPass = pass.trim()

    if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
        val failure = AuthSignInFailure("Ingresa un correo electrónico válido.", AuthSignInErrorKind.INVALID_CREDENTIALS)
        onAuthErrorDetail?.invoke(failure)
        onAuthError(failure.message)
        return
    }
    if (cleanPass.length < 6) {
        val failure = AuthSignInFailure("Ingresa tu contraseña (mínimo 6 caracteres).", AuthSignInErrorKind.INVALID_CREDENTIALS)
        onAuthErrorDetail?.invoke(failure)
        onAuthError(failure.message)
        return
    }

    scope.launch {
        try {
            Firebase.auth.signInWithEmailAndPassword(cleanEmail, cleanPass).await()
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val errCode = (e as? FirebaseAuthException)?.errorCode.orEmpty()
            Log.e("Auth", "Sign-in failed: ${errCode.ifBlank { e.javaClass.simpleName }}")
            val failure = mapFirebaseAuthSignInError(errCode, e.localizedMessage)
            onAuthErrorDetail?.invoke(failure)
            onAuthError(failure.message)
        }
    }
}

fun resendVerificationEmail(
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val user = Firebase.auth.currentUser ?: run {
        onError("Sesión expirada. Vuelve a iniciar sesión.")
        return
    }
    scope.launch {
        try {
            user.sendEmailVerification().await()
            onSuccess("Se envió un nuevo enlace de verificación a ${user.email.orEmpty()}. Revisa tu bandeja de entrada o spam.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Resend verification failed: ${(e as? FirebaseAuthException)?.errorCode ?: e.javaClass.simpleName}")
            onError("No se pudo reenviar el correo de verificación. Intenta nuevamente en unos minutos.")
        }
    }
}

fun refreshEmailVerificationStatus(
    onVerified: () -> Unit,
    onNotVerifiedYet: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val user = Firebase.auth.currentUser ?: run {
        onError("Sesión expirada. Vuelve a iniciar sesión.")
        return
    }
    scope.launch {
        try {
            user.reload().await()
            val refreshed = Firebase.auth.currentUser
            if (refreshed != null && refreshed.isEmailVerified) {
                refreshed.getIdToken(true).await()
                onVerified()
            } else {
                onNotVerifiedYet("Tu correo aún no aparece como verificado. Abre el enlace en tu correo y vuelve a intentar.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Refresh verification status failed: ${(e as? FirebaseAuthException)?.errorCode ?: e.javaClass.simpleName}")
            onError("No se pudo comprobar el estado de verificación. Verifica tu conexión.")
        }
    }
}

fun sendPasswordResetEmailClicked(
    email: String,
    onSuccess: (String) -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val cleanEmail = email.trim().lowercase()
    if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
        onError("Ingresa tu correo electrónico primero para enviarte el enlace de recuperación.")
        return
    }
    scope.launch {
        try {
            Firebase.auth.sendPasswordResetEmail(cleanEmail).await()
            onSuccess("Se envió un correo para restablecer tu contraseña a $cleanEmail. Revisa tu bandeja o spam.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Password reset failed: ${(e as? FirebaseAuthException)?.errorCode ?: e.javaClass.simpleName}")
            onError("No se pudo enviar el correo de recuperación. Verifica el correo ingresado e intenta nuevamente.")
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    // Deprecated / replaced by Email/Password sign-in per user request
    onAuthError("El inicio de sesión se realiza mediante correo, contraseña y código de acceso.")
}

fun currentUserReauthProviderMode(auth: FirebaseAuth = Firebase.auth): ReauthProviderMode {
    val providerIds = auth.currentUser?.providerData?.map { it.providerId }.orEmpty()
    return AuthSecurityHelpers.resolveReauthProviderMode(providerIds)
}

fun reauthenticateWithEmailPassword(
    password: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope
) {
    val currentUser = Firebase.auth.currentUser ?: run {
        onError("Sesión expirada. Inicia sesión nuevamente.")
        return
    }
    val email = currentUser.email?.trim()?.lowercase().orEmpty()
    if (email.isBlank()) {
        onError("No se encontró un correo electrónico en la sesión activa.")
        return
    }
    if (password.isBlank()) {
        onError("Ingresa tu contraseña actual para confirmar tu identidad.")
        return
    }
    scope.launch {
        try {
            val credential = EmailAuthProvider.getCredential(email, password)
            currentUser.reauthenticate(credential).await()
            currentUser.getIdToken(true).await()
            onSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Email/Password reauthentication failed", e)
            val errCode = (e as? FirebaseAuthException)?.errorCode.orEmpty()
            val msg = when {
                errCode == "ERROR_WRONG_PASSWORD" ||
                    errCode == "ERROR_INVALID_CREDENTIAL" ||
                    e.localizedMessage?.contains("password", ignoreCase = true) == true ||
                    e.localizedMessage?.contains("credential", ignoreCase = true) == true ->
                    "La contraseña ingresada es incorrecta."
                errCode == "ERROR_TOO_MANY_REQUESTS" ->
                    "Demasiados intentos fallidos. Espera unos minutos antes de reintentar."
                errCode == "ERROR_USER_MISMATCH" ->
                    "Las credenciales no corresponden al usuario autenticado."
                else -> e.localizedMessage ?: "No se pudo confirmar tu identidad con contraseña."
            }
            onError(msg)
        }
    }
}

fun reauthenticateWithGoogle(
    context: Context,
    credentialManager: CredentialManager,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    scope: CoroutineScope,
    onCancelled: () -> Unit = {}
) {
    val currentUser = Firebase.auth.currentUser ?: run {
        onError("Sesión expirada. Inicia sesión nuevamente.")
        return
    }
    val mode = currentUserReauthProviderMode()
    if (mode == ReauthProviderMode.EMAIL_PASSWORD) {
        onError("Esta cuenta usa correo y contraseña; confirma tu identidad ingresando tu contraseña.")
        return
    }
    val activity = context.findActivity() ?: run {
        onError("Actividad no disponible para reautenticación.")
        return
    }
    val clientId = try {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId) else throw IllegalStateException("default_web_client_id missing")
    } catch (_: Exception) {
        onError("Falta configuración de Google Sign-In en este proyecto.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val expectedEmail = currentUser.email?.trim()?.lowercase().orEmpty()
                val chosenEmail = googleCred.id.trim().lowercase()
                if (expectedEmail.isNotBlank() && chosenEmail.isNotBlank() && expectedEmail != chosenEmail) {
                    onError("Debes reautenticarte con tu misma cuenta ($expectedEmail).")
                    return@launch
                }
                currentUser.reauthenticate(GoogleAuthProvider.getCredential(googleCred.idToken, null)).await()
                currentUser.getIdToken(true).await()
                onSuccess()
            } else {
                onError("Tipo de credencial inesperado.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Reauthentication cancelled: ${e.message}", e)
            onCancelled()
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google credential available for reauth: ${e.message}", e)
            onError("No hay cuentas de Google disponibles en este dispositivo para reautenticarte.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Reauthentication failed", e)
            onError(e.localizedMessage ?: "No se pudo confirmar tu identidad con Google.")
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
