package com.example.network

import com.squareup.moshi.JsonClass
import retrofit2.Response
import java.io.IOException

@JsonClass(generateAdapter = false)
data class ApiErrorDetail(
    val code: String = "UNKNOWN",
    val message: String = "",
    val correlationId: String = ""
)

@JsonClass(generateAdapter = false)
data class ApiErrorEnvelope(
    val error: ApiErrorDetail? = null
)

class BackendApiException(
    val httpStatus: Int,
    val errorCode: String,
    val serverMessage: String,
    val correlationId: String = ""
) : IOException(
    when (httpStatus) {
        401 -> "UNAUTHENTICATED ($errorCode): ${serverMessage.ifBlank { "Sesión expirada" }}"
        403 -> "PERMISSION_DENIED ($errorCode): ${serverMessage.ifBlank { "Acceso denegado" }}"
        404 -> "NOT_FOUND ($errorCode): ${serverMessage.ifBlank { "Elemento no encontrado" }}"
        409 -> "CONFLICT ($errorCode): ${serverMessage.ifBlank { "Conflicto de operación" }}"
        429 -> "RATE_LIMITED ($errorCode): ${serverMessage.ifBlank { "Demasiadas solicitudes" }}"
        else -> "$errorCode: ${serverMessage.ifBlank { "Error del servidor ($httpStatus)" }}"
    }
)

object BackendApiErrorParser {
    private val errorAdapter by lazy { MoshiProvider.moshi.adapter(ApiErrorEnvelope::class.java) }

    fun parse(response: Response<*>): BackendApiException {
        val rawBody = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty()
        val parsed = if (rawBody.isNotBlank()) {
            runCatching { errorAdapter.fromJson(rawBody) }.getOrNull()?.error
        } else null
        return BackendApiException(
            httpStatus = response.code(),
            errorCode = parsed?.code?.ifBlank { "HTTP_${response.code()}" } ?: "HTTP_${response.code()}",
            serverMessage = parsed?.message?.ifBlank { response.message() } ?: response.message(),
            correlationId = parsed?.correlationId.orEmpty()
        )
    }

    fun <T> requireBody(response: Response<T>): T {
        if (!response.isSuccessful) {
            throw parse(response)
        }
        return response.body()
            ?: throw BackendApiException(response.code(), "EMPTY_BODY", "Respuesta vacía del servidor.")
    }
}
