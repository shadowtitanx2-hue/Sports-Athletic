package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.security.findActivity

sealed interface ExternalIntentResult {
    data object Launched : ExternalIntentResult
    data class Failed(val message: String, val cause: Throwable? = null) : ExternalIntentResult
}

object ExternalIntentHelper {

    fun isValidHttpOrHttpsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase().orEmpty()
        return (scheme == "https" || scheme == "http") && !parsed.host.isNullOrBlank()
    }

    fun isValidTelUri(rawPhoneOrUri: String): Boolean {
        val trimmed = rawPhoneOrUri.trim()
        val normalized = if (trimmed.startsWith("tel:", ignoreCase = true)) {
            trimmed.substringAfter(":")
        } else {
            trimmed
        }
        val digits = normalized.filter { it.isDigit() }
        return digits.length in 6..15
    }

    fun openWhatsApp(
        context: Context,
        uriString: String?,
        onError: ((String) -> Unit)? = null,
        launcher: ((Intent) -> Unit)? = null
    ): ExternalIntentResult {
        val trimmed = uriString?.trim().orEmpty()
        if (!isValidHttpOrHttpsUrl(trimmed)) {
            val msg = "El enlace de WhatsApp no es válido o no está configurado."
            notifyFailure(context, msg, onError)
            return ExternalIntentResult.Failed(msg)
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed))
        return launchSafely(
            context = context,
            intent = intent,
            noHandlerMessage = "No se encontró WhatsApp ni un navegador disponible para abrir el enlace.",
            checkPackageManager = true,
            onError = onError,
            launcher = launcher
        )
    }

    fun openWebUrl(
        context: Context,
        url: String,
        onError: ((String) -> Unit)? = null,
        launcher: ((Intent) -> Unit)? = null
    ): ExternalIntentResult {
        val trimmed = url.trim()
        if (!isValidHttpOrHttpsUrl(trimmed)) {
            val msg = "La dirección web ingresada no es válida."
            notifyFailure(context, msg, onError)
            return ExternalIntentResult.Failed(msg)
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed))
        return launchSafely(
            context = context,
            intent = intent,
            noHandlerMessage = "No hay un navegador instalado para abrir este enlace.",
            checkPackageManager = true,
            onError = onError,
            launcher = launcher
        )
    }

    fun dialPhone(
        context: Context,
        phoneNumber: String,
        onError: ((String) -> Unit)? = null,
        launcher: ((Intent) -> Unit)? = null
    ): ExternalIntentResult {
        val clean = phoneNumber.trim().removePrefix("tel:")
        if (!isValidTelUri(clean)) {
            val msg = "El número telefónico no tiene un formato válido para marcar."
            notifyFailure(context, msg, onError)
            return ExternalIntentResult.Failed(msg)
        }
        val digitsPlus = clean.filterIndexed { index, c -> c.isDigit() || (index == 0 && c == '+') }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digitsPlus"))
        return launchSafely(
            context = context,
            intent = intent,
            noHandlerMessage = "No hay una aplicación de teléfono disponible en este dispositivo.",
            checkPackageManager = true,
            onError = onError,
            launcher = launcher
        )
    }

    fun sendEmail(
        context: Context,
        recipientEmail: String,
        subject: String,
        body: String,
        chooserTitle: String = "Enviar correo",
        onError: ((String) -> Unit)? = null,
        launcher: ((Intent) -> Unit)? = null
    ): ExternalIntentResult {
        val cleanRecipient = recipientEmail.trim()
        if (cleanRecipient.isBlank() || !cleanRecipient.contains("@")) {
            val msg = "El correo destinatario no es válido."
            notifyFailure(context, msg, onError)
            return ExternalIntentResult.Failed(msg)
        }
        val baseIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(cleanRecipient))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        if (launcher == null && baseIntent.resolveActivity(context.packageManager) == null) {
            val msg = "No se encontró una app de correo configurada. Puedes copiar el código manualmente."
            notifyFailure(context, msg, onError)
            return ExternalIntentResult.Failed(msg)
        }
        val chooser = Intent.createChooser(baseIntent, chooserTitle)
        return launchSafely(
            context = context,
            intent = chooser,
            noHandlerMessage = "No se encontró una app de correo disponible para enviar el mensaje.",
            checkPackageManager = false,
            onError = onError,
            launcher = launcher
        )
    }

    fun sharePlainText(
        context: Context,
        subject: String,
        text: String,
        chooserTitle: String = "Compartir",
        onError: ((String) -> Unit)? = null,
        launcher: ((Intent) -> Unit)? = null
    ): ExternalIntentResult {
        if (text.isBlank()) {
            val msg = "No hay contenido disponible para exportar."
            notifyFailure(context, msg, onError)
            return ExternalIntentResult.Failed(msg)
        }
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        if (launcher == null && baseIntent.resolveActivity(context.packageManager) == null) {
            val msg = "No hay una aplicación disponible para compartir el reporte."
            notifyFailure(context, msg, onError)
            return ExternalIntentResult.Failed(msg)
        }
        val chooser = Intent.createChooser(baseIntent, chooserTitle)
        return launchSafely(
            context = context,
            intent = chooser,
            noHandlerMessage = "No hay una aplicación disponible para exportar este contenido.",
            checkPackageManager = false,
            onError = onError,
            launcher = launcher
        )
    }

    fun launchSafely(
        context: Context,
        intent: Intent,
        noHandlerMessage: String,
        checkPackageManager: Boolean = true,
        onError: ((String) -> Unit)? = null,
        launcher: ((Intent) -> Unit)? = null
    ): ExternalIntentResult {
        if (checkPackageManager && launcher == null && intent.resolveActivity(context.packageManager) == null) {
            notifyFailure(context, noHandlerMessage, onError)
            return ExternalIntentResult.Failed(noHandlerMessage)
        }
        if (context.findActivity() == null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            if (launcher != null) {
                launcher(intent)
            } else {
                context.startActivity(intent)
            }
            ExternalIntentResult.Launched
        } catch (e: ActivityNotFoundException) {
            notifyFailure(context, noHandlerMessage, onError)
            ExternalIntentResult.Failed(noHandlerMessage, e)
        } catch (e: SecurityException) {
            val msg = "El sistema bloqueó la apertura de la aplicación externa."
            notifyFailure(context, msg, onError)
            ExternalIntentResult.Failed(msg, e)
        } catch (e: Exception) {
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: noHandlerMessage
            notifyFailure(context, msg, onError)
            ExternalIntentResult.Failed(msg, e)
        }
    }

    private fun notifyFailure(context: Context, message: String, onError: ((String) -> Unit)?) {
        if (onError != null) {
            onError(message)
        } else {
            runCatching {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }
}
