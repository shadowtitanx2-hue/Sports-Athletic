package com.example.util

import java.util.Locale

enum class SalErrorKind {
    OFFLINE,
    SLOW_CONNECTION,
    APP_CHECK_FAILED,
    AUTH_ERROR,
    EMAIL_NOT_VERIFIED,
    PERMISSION_DENIED,
    MISSING_INDEX,
    NOT_FOUND,
    PENDING_SYNC,
    UPLOAD_INTERRUPTED,
    SESSION_EXPIRED,
    GENERIC
}

data class FriendlyErrorInfo(
    val kind: SalErrorKind,
    val title: String,
    val message: String,
    val actionHint: String,
    val canRetry: Boolean
)

/**
 * Represents a client-side RBAC or quota-policy denial (distinct from Firestore server
 * PERMISSION_DENIED and App Check rejections) so its exact policy reason is preserved.
 */
class LocalAuthorizationException(
    message: String,
    val policyCode: String = "LOCAL_ROLE_POLICY"
) : SecurityException(message)

/**
 * Translates raw Firebase, network, and platform errors into clear, actionable Spanish guidance
 * without hiding real failures or leaking internal SDK codes, stack traces, or tokens.
 */
object SalErrorClassifier {

    fun isAppCheckStateDegraded(appCheckState: String?): Boolean {
        val clean = appCheckState?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (clean.isEmpty()) return false
        return clean.startsWith("INIT_FAILED") ||
            clean.startsWith("TOKEN_FAILED") ||
            clean == "TOKEN_EMPTY" ||
            clean == "TOKEN_BLANK" ||
            clean.contains("APP_CHECK_REJECTED")
    }

    fun classify(
        throwable: Throwable?,
        isOnline: Boolean = true,
        subject: String = "la información",
        appCheckState: String = ""
    ): FriendlyErrorInfo {
        if (throwable is LocalAuthorizationException) {
            val cleanMsg = throwable.message?.trim().orEmpty()
                .ifBlank { "La acción no está permitida para el rol o política actual." }
            return FriendlyErrorInfo(
                kind = SalErrorKind.PERMISSION_DENIED,
                title = "Acción bloqueada por política de rol",
                message = cleanMsg,
                actionHint = "Verifica que el rol de destino esté habilitado para tu cuenta institucional.",
                canRetry = false
            )
        }
        if (throwable is com.example.network.BackendApiException) {
            val cleanServerMsg = throwable.serverMessage.trim()
            return when (throwable.httpStatus) {
                401 -> classify(
                    rawMessage = buildCauseText(throwable),
                    isOnline = isOnline,
                    subject = subject,
                    appCheckState = appCheckState
                )
                403 -> classify(
                    rawMessage = buildCauseText(throwable),
                    isOnline = isOnline,
                    subject = subject,
                    appCheckState = appCheckState
                )
                404 -> FriendlyErrorInfo(
                    kind = SalErrorKind.NOT_FOUND,
                    title = "Elemento no encontrado",
                    message = cleanServerMsg.ifBlank { "No encontramos $subject o el endpoint no está disponible (HTTP 404)." },
                    actionHint = "Verifica la ruta de la API o actualiza la pantalla.",
                    canRetry = false
                )
                429 -> FriendlyErrorInfo(
                    kind = SalErrorKind.SLOW_CONNECTION,
                    title = "Límite temporal alcanzado (HTTP 429)",
                    message = cleanServerMsg.ifBlank { "Se realizaron demasiadas solicitudes seguidas sobre $subject." },
                    actionHint = "Espera unos segundos antes de volver a intentarlo.",
                    canRetry = true
                )
                502, 503, 504 -> {
                    val message = if (throwable.errorCode == "AUTH_SERVICE_UNAVAILABLE") {
                        cleanServerMsg.ifBlank {
                            "El servicio de verificación de sesión no está disponible temporalmente al consultar $subject."
                        }
                    } else {
                        cleanServerMsg.ifBlank {
                            "El servidor puede estar iniciándose tras un periodo de inactividad o temporalmente no disponible al consultar $subject."
                        }
                    }
                    val actionHint = if (throwable.errorCode == "AUTH_SERVICE_UNAVAILABLE") {
                        "Espera unos segundos y reintenta. Si persiste, revisa la configuración de credenciales del servidor."
                    } else {
                        "Espera entre 30 y 60 segundos mientras el servidor despierta e intenta nuevamente."
                    }
                    FriendlyErrorInfo(
                        kind = SalErrorKind.GENERIC,
                        title = "Servidor temporalmente no disponible (HTTP ${throwable.httpStatus})",
                        message = message,
                        actionHint = actionHint,
                        canRetry = true
                    )
                }
                in 500..599 -> FriendlyErrorInfo(
                    kind = SalErrorKind.GENERIC,
                    title = "Error del servidor (HTTP ${throwable.httpStatus})",
                    message = cleanServerMsg.ifBlank { "El backend respondió con un error interno al consultar $subject." },
                    actionHint = "Revisa los registros del servidor o intenta nuevamente en unos segundos.",
                    canRetry = true
                )
                else -> FriendlyErrorInfo(
                    kind = SalErrorKind.GENERIC,
                    title = "Error de solicitud (HTTP ${throwable.httpStatus})",
                    message = cleanServerMsg.ifBlank { "No se pudo completar la operación sobre $subject." },
                    actionHint = "Verifica los datos enviados e intenta nuevamente.",
                    canRetry = false
                )
            }
        }
        val raw = buildCauseText(throwable)
        return classify(
            rawMessage = raw,
            isOnline = isOnline,
            subject = subject,
            appCheckState = appCheckState
        )
    }

    fun classify(
        rawMessage: String?,
        isOnline: Boolean = true,
        subject: String = "la información",
        appCheckState: String = ""
    ): FriendlyErrorInfo {
        val trimmedRaw = rawMessage.orEmpty().trim()
        val normalized = trimmedRaw.lowercase(Locale.ROOT)
        val safeSubject = subject.trim().ifEmpty { "la información" }

        // Preserve already-classified HTTP/5xx/network summaries if re-classified in UI cards.
        Regex("""servidor temporalmente no disponible \(http (\d{3})\)""")
            .find(normalized)?.let { match ->
                val code = match.groupValues[1]
                val body = trimmedRaw.substringAfter(":", "").trim()
                val isAuthSvc = body.contains("verificación de sesión", ignoreCase = true)
                return FriendlyErrorInfo(
                    kind = SalErrorKind.GENERIC,
                    title = "Servidor temporalmente no disponible (HTTP $code)",
                    message = body.ifBlank {
                        "El servidor puede estar iniciándose tras un periodo de inactividad o temporalmente no disponible al consultar $safeSubject."
                    },
                    actionHint = if (isAuthSvc) {
                        "Espera unos segundos y reintenta. Si persiste, revisa la configuración de credenciales del servidor."
                    } else {
                        "Espera entre 30 y 60 segundos mientras el servidor despierta e intenta nuevamente."
                    },
                    canRetry = true
                )
            }

        Regex("""error del servidor \(http (\d{3})\)""")
            .find(normalized)?.let { match ->
                val code = match.groupValues[1]
                val body = trimmedRaw.substringAfter(":", "").trim()
                return FriendlyErrorInfo(
                    kind = SalErrorKind.GENERIC,
                    title = "Error del servidor (HTTP $code)",
                    message = body.ifBlank { "El backend respondió con un error interno al consultar $safeSubject." },
                    actionHint = "Revisa los registros del servidor o intenta nuevamente en unos segundos.",
                    canRetry = true
                )
            }

        Regex("""límite temporal alcanzado \(http (\d{3})\)""")
            .find(normalized)?.let { match ->
                val code = match.groupValues[1]
                val body = trimmedRaw.substringAfter(":", "").trim()
                return FriendlyErrorInfo(
                    kind = SalErrorKind.SLOW_CONNECTION,
                    title = "Límite temporal alcanzado (HTTP $code)",
                    message = body.ifBlank { "Se realizaron demasiadas solicitudes seguidas sobre $safeSubject." },
                    actionHint = "Espera unos segundos antes de volver a intentarlo.",
                    canRetry = true
                )
            }

        if (normalized.startsWith("conexión bloqueada por seguridad de red")) {
            val body = trimmedRaw.substringAfter(":", "").trim()
            return FriendlyErrorInfo(
                kind = SalErrorKind.GENERIC,
                title = "Conexión bloqueada por seguridad de red",
                message = body.ifBlank {
                    "La app rechazó la conexión no segura o no verificada al consultar $safeSubject."
                },
                actionHint = "En producción se exige HTTPS válido. En depuración verifica la IP LAN configurada.",
                canRetry = false
            )
        }

        if (normalized.startsWith("conexión rechazada por el servidor")) {
            val body = trimmedRaw.substringAfter(":", "").trim()
            return FriendlyErrorInfo(
                kind = SalErrorKind.OFFLINE,
                title = "Conexión rechazada por el servidor",
                message = body.ifBlank { "No se pudo establecer conexión con el backend al consultar $safeSubject." },
                actionHint = "Confirma que el servidor esté encendido, que la URL/puerto de destino sean correctos y que el firewall permita la conexión.",
                canRetry = true
            )
        }

        if (normalized.startsWith("sin conexión dns con el servidor")) {
            val body = trimmedRaw.substringAfter(":", "").trim()
            return FriendlyErrorInfo(
                kind = SalErrorKind.OFFLINE,
                title = "Sin conexión DNS con el servidor",
                message = body.ifBlank {
                    "No se pudo resolver el dominio del backend (DNS) al consultar $safeSubject."
                },
                actionHint = "Verifica tu acceso a internet y confirma que el dominio de producción (o la URL de Render) esté activo y propagado en DNS.",
                canRetry = true
            )
        }

        if (normalized.startsWith("servidor no disponible o inalcanzable")) {
            val body = trimmedRaw.substringAfter(":", "").trim()
            return FriendlyErrorInfo(
                kind = SalErrorKind.OFFLINE,
                title = "Servidor no disponible o inalcanzable",
                message = body.ifBlank {
                    "No hubo ruta o se interrumpió la conexión con el backend al consultar $safeSubject."
                },
                actionHint = "Confirma que el teléfono y el servidor estén en la misma red o que el backend en la nube esté activo, e intenta nuevamente.",
                canRetry = true
            )
        }

        // 1. Timeouts first (OkHttp SocketTimeoutException on connect also contains "failed to connect ... after 30000ms")
        if (matchesAny(
                normalized,
                "sockettimeoutexception",
                "sockettimeout",
                "timed out",
                "timeout",
                "deadline_exceeded",
                "deadline exceeded",
                "conexión lenta",
                "conexion lenta",
                "la conexión está tardando demasiado"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.SLOW_CONNECTION,
                title = "La conexión está tardando demasiado",
                message = "El servidor tardó más de lo esperado en responder al cargar $safeSubject.",
                actionHint = "Si el backend está suspendido en la nube puede tardar 30-60 segundos en despertar; espera un momento y reintenta.",
                canRetry = true
            )
        }

        // 2. TLS / Certificate / Cleartext policy blocks
        if (matchesAny(
                normalized,
                "sslexception",
                "sslhandshakeexception",
                "sslpeerunverifiedexception",
                "certpathvalidatorexception",
                "trust anchor",
                "certificate",
                "cleartext"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.GENERIC,
                title = "Conexión bloqueada por seguridad de red",
                message = "La app rechazó la conexión no segura o no verificada al consultar $safeSubject.",
                actionHint = "En producción se exige HTTPS válido. En depuración verifica la IP LAN configurada.",
                canRetry = false
            )
        }

        // 3. Active TCP connection refused (ECONNREFUSED)
        if (matchesAny(
                normalized,
                "connection refused",
                "econnrefused",
                "failed to connect",
                "connectexception"
            )
        ) {
            val isLocalLanOrPort = matchesAny(
                normalized,
                "192.168.",
                "10.",
                "172.",
                "127.0.0.1",
                "localhost",
                ":8080"
            )
            return FriendlyErrorInfo(
                kind = SalErrorKind.OFFLINE,
                title = "Conexión rechazada por el servidor",
                message = "No se pudo establecer conexión con el backend al consultar $safeSubject.",
                actionHint = if (isLocalLanOrPort) {
                    "Confirma que el servidor esté encendido, que la IP/puerto de depuración sean correctos y que el firewall permita la red privada."
                } else {
                    "Verifica que el servicio backend en la nube esté activo y que el firewall/proxy permita conexiones en el puerto configurado."
                },
                canRetry = true
            )
        }

        // 4. DNS resolution failure
        if (isOnline && matchesAny(
                normalized,
                "unable to resolve host",
                "unknownhostexception",
                "no address associated",
                "eai_again",
                "enotfound",
                "nxdomain"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.OFFLINE,
                title = "Sin conexión DNS con el servidor",
                message = "No se pudo resolver el dominio del backend (DNS) al consultar $safeSubject.",
                actionHint = "Verifica tu acceso a internet y confirma que el dominio de producción (o la URL de Render) esté activo y propagado en DNS.",
                canRetry = true
            )
        }

        // 5. Route / host unreachable or abrupt socket reset
        if (matchesAny(
                normalized,
                "noroutetohostexception",
                "no route to host",
                "ehostunreach",
                "enetunreach",
                "network is unreachable",
                "connection reset",
                "eofexception",
                "unexpected end of stream"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.OFFLINE,
                title = "Servidor no disponible o inalcanzable",
                message = "No hubo ruta o se interrumpió la conexión con el backend al consultar $safeSubject.",
                actionHint = "Confirma que el teléfono y el servidor estén en la misma red o que el backend en la nube esté activo, e intenta nuevamente.",
                canRetry = true
            )
        }

        // 6. General offline device / no network
        if (!isOnline || matchesAny(
                normalized,
                "sin conexión",
                "sin conexion",
                "offline",
                "unable to resolve host",
                "unknownhostexception",
                "network error",
                "a network error",
                "failed to get document because the client is offline",
                "no address associated",
                "unavailable"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.OFFLINE,
                title = "Sin conexión a internet",
                message = "No se pudo consultar $safeSubject porque el dispositivo no tiene acceso estable a la red.",
                actionHint = "Verifica tu Wi-Fi o datos móviles y vuelve a intentarlo.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "app check",
                "appcheck",
                "app_check",
                "attestation",
                "play integrity",
                "playintegrity",
                "recaptcha",
                "check permission denied"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.APP_CHECK_FAILED,
                title = "Verificación de integridad pendiente (App Check)",
                message = "Firebase rechazó temporalmente la verificación de la aplicación al acceder a $safeSubject.",
                actionHint = "Verifica que la app esté firmada correctamente y con conexión estable, o registra el token Debug de App Check.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "token_expired",
                "token expired",
                "user-token-expired",
                "session expired",
                "sesión expirada",
                "sesion expirada",
                "requires-recent-login",
                "unauthenticated",
                "id token has been revoked"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.SESSION_EXPIRED,
                title = "Tu sesión necesita renovarse",
                message = "Por seguridad, tu sesión institucional venció o fue cerrada en otro dispositivo.",
                actionHint = "Inicia sesión nuevamente para continuar con $safeSubject.",
                canRetry = false
            )
        }

        if (matchesAny(
                normalized,
                "email_not_verified",
                "email not verified",
                "verificar tu correo",
                "verifica tu correo",
                "correo electrónico no verificado",
                "correo no verificado"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.EMAIL_NOT_VERIFIED,
                title = "Correo electrónico pendiente de verificación",
                message = "Debes confirmar tu dirección de correo antes de acceder a $safeSubject.",
                actionHint = "Revisa tu bandeja de entrada o spam, abre el enlace de verificación y vuelve a intentar.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "failed_precondition",
                "failed precondition",
                "requires an index",
                "requiere un índice",
                "requiere un indice",
                "missing index"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.MISSING_INDEX,
                title = "Consulta en configuración",
                message = "La consulta de $safeSubject requiere un índice en el servidor que aún no está disponible.",
                actionHint = "Intenta nuevamente más tarde o avisa al administrador de la academia.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "permission_denied",
                "permission denied",
                "missing or insufficient permissions",
                "permisos insuficientes",
                "no tienes permiso",
                "no autorizado",
                "unauthorized",
                "forbidden",
                "acceso denegado",
                "profile_inactive",
                "account_suspended",
                "izipay_disabled",
                "parent_portal_disabled",
                "uid_mismatch"
            )
        ) {
            if (isAppCheckStateDegraded(appCheckState)) {
                return FriendlyErrorInfo(
                    kind = SalErrorKind.APP_CHECK_FAILED,
                    title = "Verificación de integridad pendiente (App Check)",
                    message = "La verificación App Check falló o no está validada al acceder a $safeSubject.",
                    actionHint = "Verifica que el token Debug de App Check esté registrado en Firebase Console o que la app esté firmada correctamente.",
                    canRetry = true
                )
            }
            return FriendlyErrorInfo(
                kind = SalErrorKind.PERMISSION_DENIED,
                title = "Acceso no autorizado",
                message = "Tu perfil actual no cuenta con permisos habilitados para acceder a $safeSubject.",
                actionHint = "Si necesitas este acceso, solicita la verificación de tu rol al administrador de la academia.",
                canRetry = false
            )
        }

        if (matchesAny(
                normalized,
                "rate_limited",
                "demasiadas solicitudes"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.SLOW_CONNECTION,
                title = "Límite temporal alcanzado",
                message = "Se realizaron demasiadas solicitudes seguidas sobre $safeSubject.",
                actionHint = "Espera unos segundos antes de volver a intentarlo.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "wrong-password",
                "invalid-credential",
                "invalid_login_credentials",
                "user-not-found",
                "invalid-email",
                "user-disabled",
                "too-many-requests",
                "firebaseauth",
                "credenciales",
                "autenticación",
                "autenticacion"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.AUTH_ERROR,
                title = "Error de autenticación",
                message = "No pudimos validar tus credenciales para acceder a $safeSubject.",
                actionHint = "Revisa tu correo y contraseña o vuelve a iniciar sesión.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "upload",
                "subida",
                "carga interrumpida",
                "transfer interrupted",
                "cancelled",
                "canceled",
                "aborted",
                "broken pipe",
                "stream was reset"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.UPLOAD_INTERRUPTED,
                title = "Envío interrumpido",
                message = "La operación sobre $safeSubject se detuvo antes de completarse.",
                actionHint = "Mantén la pantalla activa con buena señal y vuelve a intentar el envío.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "pendiente de sincron",
                "pending sync",
                "pending_sync",
                "cola de sincron",
                "haspendingwrites"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.PENDING_SYNC,
                title = "Sincronización pendiente",
                message = "Tus cambios recientes en $safeSubject están guardados y esperan confirmación en la nube.",
                actionHint = "Cuando vuelva la conexión estable, sincroniza o reintenta desde este panel.",
                canRetry = true
            )
        }

        if (matchesAny(
                normalized,
                "not_found",
                "not found",
                "no encontrado",
                "no encontrada",
                "no existe",
                "document does not exist"
            )
        ) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.NOT_FOUND,
                title = "Elemento no encontrado",
                message = "No encontramos $safeSubject o ya fue retirado.",
                actionHint = "Actualiza la vista o regresa al panel principal.",
                canRetry = false
            )
        }

        // Preserve already-clean Spanish domain messages if they do not contain SDK/technical leakage.
        val trimmed = rawMessage.orEmpty().trim()
        if (trimmed.isNotEmpty() && isAlreadyFriendlyMessage(trimmed)) {
            return FriendlyErrorInfo(
                kind = SalErrorKind.GENERIC,
                title = "No se pudo completar la acción",
                message = trimmed,
                actionHint = "Intenta nuevamente en unos segundos.",
                canRetry = true
            )
        }

        return FriendlyErrorInfo(
            kind = SalErrorKind.GENERIC,
            title = "Ocurrió un inconveniente",
            message = "No se pudo cargar $safeSubject en este momento.",
            actionHint = "Por favor, reintenta. Si el problema persiste, informa a soporte de la academia.",
            canRetry = true
        )
    }

    fun toFriendlyMessage(
        throwable: Throwable?,
        subject: String = "los datos",
        isOnline: Boolean = true,
        appCheckState: String = ""
    ): String {
        val info = classify(
            throwable = throwable,
            isOnline = isOnline,
            subject = subject,
            appCheckState = appCheckState
        )
        return "${info.title}: ${info.message}"
    }

    fun toFriendlyMessage(
        rawMessage: String?,
        subject: String = "los datos",
        isOnline: Boolean = true,
        appCheckState: String = ""
    ): String {
        val info = classify(
            rawMessage = rawMessage,
            isOnline = isOnline,
            subject = subject,
            appCheckState = appCheckState
        )
        return "${info.title}: ${info.message}"
    }

    private fun buildCauseText(throwable: Throwable?): String {
        if (throwable == null) return ""
        val parts = mutableListOf<String>()
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 5) {
            parts.add(current.javaClass.simpleName)
            current.localizedMessage?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
            current.message?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
            current = current.cause
            depth++
        }
        return parts.joinToString(" | ")
    }

    private fun matchesAny(haystack: String, vararg needles: String): Boolean {
        if (haystack.isEmpty()) return false
        return needles.any { haystack.contains(it) }
    }

    private fun isAlreadyFriendlyMessage(text: String): Boolean {
        if (text.length > 220) return false
        val lower = text.lowercase(Locale.ROOT)
        val technicalMarkers = listOf(
            "exception",
            "firebase",
            "firestore",
            "grpc",
            "io.",
            "com.",
            "java.",
            "kotlin.",
            "status{",
            "nullpointer",
            "illegalstate",
            "illegalargument",
            "failed_precondition",
            "invalid_argument",
            "resource_exhausted",
            "http ",
            "stacktrace",
            "at com.",
            "bearer ",
            "eyj"
        )
        return technicalMarkers.none { lower.contains(it) }
    }
}
