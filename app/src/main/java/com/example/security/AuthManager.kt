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
        context.getString(R.string.default_web_client_id)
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
            Log.e("Auth", "Registration failed", e)
            val errorCode = (e as? FirebaseAuthException)?.errorCode.orEmpty()
            val msg = when {
                e is FirebaseAuthUserCollisionException ||
                    errorCode == "ERROR_EMAIL_ALREADY_IN_USE" ||
                    e.localizedMessage?.contains("email-already-in-use") == true ||
                    e.localizedMessage?.contains("already in use") == true ->
                    "Ya existe una cuenta registrada con este correo. Inicia sesión o usa '¿Olvidaste tu contraseña?'."
                else -> e.localizedMessage ?: "No se pudo registrar la cuenta."
            }
            onError(msg)
        }
    }
}

fun signInWithEmailAndPasswordClicked(
    email: String,
    pass: String,
    accessCode: String = "",
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope
) {
    val cleanEmail = email.trim().lowercase()
    val cleanPass = pass.trim()

    if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
        onAuthError("Ingresa un correo electrónico válido.")
        return
    }
    if (cleanPass.length < 6) {
        onAuthError("Ingresa tu contraseña (mínimo 6 caracteres).")
        return
    }

    scope.launch {
        try {
            Firebase.auth.signInWithEmailAndPassword(cleanEmail, cleanPass).await()
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Sign-in failed", e)
            val errCode = (e as? FirebaseAuthException)?.errorCode.orEmpty()
            val errorMessage = when {
                errCode == "ERROR_USER_NOT_FOUND" ->
                    "No hay una cuenta registrada con este correo. Cambia a la pestaña 'Registrarse'."
                errCode == "ERROR_WRONG_PASSWORD" ||
                    errCode == "ERROR_INVALID_CREDENTIAL" ||
                    e.localizedMessage?.contains("password", ignoreCase = true) == true ||
                    e.localizedMessage?.contains("credential", ignoreCase = true) == true ||
                    e.localizedMessage?.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) == true ->
                    "Correo o contraseña incorrectos. Si no recuerdas tu clave, usa '¿Olvidaste tu contraseña?'."
                else -> e.localizedMessage ?: "No se pudo iniciar sesión."
            }
            onAuthError(errorMessage)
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
            Log.e("Auth", "Resend verification failed", e)
            onError(e.localizedMessage ?: "No se pudo reenviar el correo de verificación.")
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
            Log.e("Auth", "Refresh verification status failed", e)
            onError(e.localizedMessage ?: "No se pudo comprobar el estado de verificación.")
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
            Log.e("Auth", "Password reset failed", e)
            onError(e.localizedMessage ?: "No se pudo enviar el correo de recuperación.")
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
        context.getString(R.string.default_web_client_id)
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
