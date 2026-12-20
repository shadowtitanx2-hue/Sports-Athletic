package com.example.security

/**
 * Contract for future trusted server-side QR attendance verification.
 *
 * IMPORTANT SECURITY NOTE:
 * Client-side and Firestore-only QR expiration checks reduce accidental misuse,
 * but DO NOT provide complete anti-fraud or clock-tampering protection.
 */
data class ServerQrValidationRequest(
    val tokenCode: String,
    val sessionId: String,
    val studentUid: String,
    val clientTimestampIso: String
)

data class ServerQrValidationResponse(
    val accepted: Boolean,
    val status: String,
    val message: String,
    val verifiedByServer: Boolean
)

interface ServerQrValidationAdapter {
    fun isServerValidationActive(): Boolean
    suspend fun validateAndRegisterOnServer(
        request: ServerQrValidationRequest
    ): Result<ServerQrValidationResponse>
}

class PendingServerQrValidationAdapter(
    private val backendEnabledProvider: () -> Boolean = { CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES }
) : ServerQrValidationAdapter {

    override fun isServerValidationActive(): Boolean = backendEnabledProvider()

    override suspend fun validateAndRegisterOnServer(
        request: ServerQrValidationRequest
    ): Result<ServerQrValidationResponse> {
        if (request.tokenCode.isBlank() || request.sessionId.isBlank() || request.studentUid.isBlank()) {
            return Result.failure(IllegalArgumentException("Datos incompletos para validación QR."))
        }
        if (!isServerValidationActive()) {
            return Result.failure(
                IllegalStateException(
                    "PENDIENTE DE INFRAESTRUCTURA: la validación QR en servidor confiable aún no está desplegada. " +
                        "La expiración en Firestore actual no reemplaza una verificación antifraude en backend."
                )
            )
        }
        return Result.failure(CloudFunctionsNotDeployedException())
    }
}
