package com.example

import com.example.network.BackendApiException
import com.example.util.SalErrorClassifier
import com.example.util.SalErrorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class NetworkErrorClassificationTest {

    @Test
    fun distinguishesTimeoutConnectionRefusedDnsTlsAndHttpErrors() {
        val timeout = SalErrorClassifier.classify(SocketTimeoutException("Read timed out"), subject = "el perfil")
        assertEquals(SalErrorKind.SLOW_CONNECTION, timeout.kind)
        assertTrue(timeout.canRetry)

        val refused = SalErrorClassifier.classify(
            ConnectException("Failed to connect to /192.168.1.3:8080"),
            subject = "el perfil"
        )
        assertEquals(SalErrorKind.OFFLINE, refused.kind)
        assertTrue(refused.title.contains("rechazada", ignoreCase = true))
        assertTrue(refused.actionHint.contains("firewall", ignoreCase = true))
        assertTrue(refused.canRetry)

        val dns = SalErrorClassifier.classify(
            UnknownHostException("Unable to resolve host"),
            subject = "el perfil"
        )
        assertEquals(SalErrorKind.OFFLINE, dns.kind)
        assertTrue(dns.title.contains("Sin conexión", ignoreCase = true))

        val tls = SalErrorClassifier.classify(SSLException("Cleartext blocked"), subject = "la API")
        assertEquals(SalErrorKind.GENERIC, tls.kind)
        assertTrue(tls.title.contains("seguridad", ignoreCase = true))
        assertFalse(tls.canRetry)

        val http503 = SalErrorClassifier.classify(
            BackendApiException(503, "RATE_LIMIT_UNAVAILABLE", "Servicio no disponible"),
            subject = "la API"
        )
        assertEquals(SalErrorKind.GENERIC, http503.kind)
        assertTrue(http503.title.contains("503"))
        assertTrue(http503.canRetry)

        val http404 = SalErrorClassifier.classify(
            BackendApiException(404, "NOT_FOUND", "Endpoint no encontrado"),
            subject = "la API"
        )
        assertEquals(SalErrorKind.NOT_FOUND, http404.kind)
        assertFalse(http404.canRetry)

        val http429 = SalErrorClassifier.classify(
            BackendApiException(429, "RATE_LIMITED", "Demasiadas solicitudes"),
            subject = "la API"
        )
        assertEquals(SalErrorKind.SLOW_CONNECTION, http429.kind)
        assertTrue(http429.title.contains("429"))

        val http401 = SalErrorClassifier.classify(
            BackendApiException(401, "TOKEN_EXPIRED", "Sesión expirada"),
            subject = "el perfil"
        )
        assertEquals(SalErrorKind.SESSION_EXPIRED, http401.kind)
        assertFalse(http401.canRetry)

        val http403 = SalErrorClassifier.classify(
            BackendApiException(403, "FORBIDDEN", "Acceso denegado"),
            subject = "el panel"
        )
        assertEquals(SalErrorKind.PERMISSION_DENIED, http403.kind)
        assertFalse(http403.canRetry)

        val http502 = SalErrorClassifier.classify(
            BackendApiException(502, "BAD_GATEWAY", ""),
            subject = "el inicio de sesión"
        )
        assertEquals(SalErrorKind.GENERIC, http502.kind)
        assertTrue(http502.title.contains("502"))
        assertTrue(http502.message.contains("inactividad", ignoreCase = true))
        assertTrue(http502.canRetry)

        val authUnavailable = SalErrorClassifier.classify(
            BackendApiException(503, "AUTH_SERVICE_UNAVAILABLE", "Verificación temporalmente no disponible"),
            subject = "tu perfil"
        )
        assertEquals(SalErrorKind.GENERIC, authUnavailable.kind)
        assertTrue(authUnavailable.title.contains("503"))
        assertTrue(authUnavailable.actionHint.contains("credenciales", ignoreCase = true))
        assertTrue(authUnavailable.canRetry)

        // OkHttp connect timeout also includes "failed to connect ... after 30000ms" and must classify as timeout
        val connectTimeout = SalErrorClassifier.classify(
            SocketTimeoutException("failed to connect to /192.168.1.3 (port 8080) from /192.168.1.2 (port 51234) after 30000ms"),
            subject = "tu perfil institucional"
        )
        assertEquals(SalErrorKind.SLOW_CONNECTION, connectTimeout.kind)
        assertTrue(connectTimeout.title.contains("tardando", ignoreCase = true))

        // DNS distinction
        assertTrue(dns.title.contains("DNS", ignoreCase = true))

        // Remote / non-LAN ECONNREFUSED
        val remoteRefused = SalErrorClassifier.classify(
            ConnectException("Failed to connect to api.sportsathleticlambayeque.pe/216.24.57.18:443"),
            subject = "tu perfil institucional"
        )
        assertEquals(SalErrorKind.OFFLINE, remoteRefused.kind)
        assertTrue(remoteRefused.actionHint.contains("nube", ignoreCase = true))

        // Unreachable route
        val unreachable = SalErrorClassifier.classify(
            java.net.NoRouteToHostException("No route to host"),
            subject = "tu perfil institucional"
        )
        assertEquals(SalErrorKind.OFFLINE, unreachable.kind)
        assertTrue(unreachable.title.contains("inalcanzable", ignoreCase = true))

        // Double-classification (toFriendlyMessage -> UI SalErrorClassifier.classify(rawMessage)) must preserve metadata
        val friendly503 = SalErrorClassifier.toFriendlyMessage(
            throwable = BackendApiException(503, "SERVICE_UNAVAILABLE", ""),
            subject = "tu perfil institucional"
        )
        val reclassified503 = SalErrorClassifier.classify(rawMessage = friendly503, subject = "tu perfil institucional")
        assertTrue(reclassified503.title.contains("503"))
        assertTrue(reclassified503.canRetry)

        val friendlyRefused = SalErrorClassifier.toFriendlyMessage(
            throwable = ConnectException("Failed to connect to /192.168.1.3:8080"),
            subject = "tu perfil institucional"
        )
        val reclassifiedRefused = SalErrorClassifier.classify(rawMessage = friendlyRefused, subject = "tu perfil institucional")
        assertEquals(SalErrorKind.OFFLINE, reclassifiedRefused.kind)
        assertEquals("Conexión rechazada por el servidor", reclassifiedRefused.title)
        assertTrue(reclassifiedRefused.actionHint.contains("firewall", ignoreCase = true))

        val friendlyTls = SalErrorClassifier.toFriendlyMessage(
            throwable = SSLException("Trust anchor for certification path not found"),
            subject = "tu perfil institucional"
        )
        val reclassifiedTls = SalErrorClassifier.classify(rawMessage = friendlyTls, subject = "tu perfil institucional")
        assertEquals("Conexión bloqueada por seguridad de red", reclassifiedTls.title)
        assertFalse(reclassifiedTls.canRetry)
    }
}
