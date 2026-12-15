package com.example.security

import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

object CloudFunctionsConfig {
    /**
     * Kept disabled until the Firebase project is upgraded to Blaze and
     * `backend-functions/` is explicitly deployed with `firebase deploy --only functions`.
     */
    const val ENABLE_BACKEND_CALLABLES: Boolean = false
    const val FUNCTIONS_REGION: String = "us-central1"
}

class CloudFunctionsNotDeployedException(
    message: String = "Las Cloud Functions del backend aún no están desplegadas o habilitadas en este entorno."
) : IllegalStateException(message)

data class AssignSuperAdminClaimResponse(
    val uid: String,
    val email: String,
    val role: String,
    val displayName: String,
    val claimAssigned: Boolean
)

data class CreateManagedUserRequest(
    val email: String,
    val nombres: String,
    val apellidos: String,
    val role: String,
    val groupId: String = "",
    val disciplineId: String = "",
    val categoryId: String = ""
)

data class CreateManagedUserResponse(
    val uid: String,
    val inviteId: String,
    val email: String,
    val role: String,
    val oneTimeCode: String,
    val passwordSetupLink: String? = null
)

data class UpdateUserAccessStatusRequest(
    val targetUid: String,
    val status: String,
    val reason: String = ""
)

data class UpdateUserAccessStatusResponse(
    val targetUid: String,
    val status: String,
    val tokensRevoked: Boolean
)

data class VerifyAdminAccessCodeResponse(
    val required: Boolean,
    val verified: Boolean,
    val codeId: String
)

data class ClaimPrivilegedInviteResponse(
    val uid: String,
    val email: String,
    val role: String,
    val inviteId: String
)

interface CloudFunctionsGateway {
    fun isEnabled(): Boolean
    suspend fun assignSuperAdminClaim(): Result<AssignSuperAdminClaimResponse>
    suspend fun createManagedUser(request: CreateManagedUserRequest): Result<CreateManagedUserResponse>
    suspend fun updateUserAccessStatus(request: UpdateUserAccessStatusRequest): Result<UpdateUserAccessStatusResponse>
    suspend fun verifyAdminAccessCode(accessCode: String): Result<VerifyAdminAccessCodeResponse>
    suspend fun claimPrivilegedInviteWithCode(inviteCode: String): Result<ClaimPrivilegedInviteResponse>
}

object CloudFunctionsErrorMapper {
    fun map(codeName: String?, serverMessage: String?): Throwable {
        val clean = serverMessage?.trim().orEmpty()
        return when (codeName?.uppercase()) {
            "UNAVAILABLE", "NOT_FOUND", "UNIMPLEMENTED" ->
                CloudFunctionsNotDeployedException(
                    clean.ifBlank { "La función backend solicitada no se encuentra desplegada aún." }
                )
            "UNAUTHENTICATED" ->
                SecurityException(clean.ifBlank { "Debes iniciar sesión para ejecutar esta operación." })
            "PERMISSION_DENIED" ->
                SecurityException(clean.ifBlank { "No cuentas con permisos suficientes para esta operación." })
            "INVALID_ARGUMENT" ->
                IllegalArgumentException(clean.ifBlank { "Los parámetros enviados no son válidos." })
            "FAILED_PRECONDITION" ->
                IllegalStateException(clean.ifBlank { "Precondición de seguridad no cumplida." })
            else ->
                IllegalStateException(clean.ifBlank { "Error al comunicarse con Cloud Functions." })
        }
    }
}

class FirebaseCloudFunctionsGateway(
    private val functionsProvider: () -> FirebaseFunctions = {
        FirebaseFunctions.getInstance(CloudFunctionsConfig.FUNCTIONS_REGION)
    },
    private val enabledProvider: () -> Boolean = { CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES }
) : CloudFunctionsGateway {

    override fun isEnabled(): Boolean = enabledProvider()

    override suspend fun assignSuperAdminClaim(): Result<AssignSuperAdminClaimResponse> =
        callFunction("assignSuperAdminClaim", emptyMap()) { map ->
            AssignSuperAdminClaimResponse(
                uid = map["uid"] as? String ?: "",
                email = map["email"] as? String ?: "",
                role = map["role"] as? String ?: "",
                displayName = map["displayName"] as? String ?: "",
                claimAssigned = map["claimAssigned"] as? Boolean == true
            )
        }

    override suspend fun createManagedUser(
        request: CreateManagedUserRequest
    ): Result<CreateManagedUserResponse> = callFunction(
        name = "createManagedUser",
        payload = mapOf(
            "email" to request.email.trim().lowercase(),
            "nombres" to request.nombres.trim(),
            "apellidos" to request.apellidos.trim(),
            "role" to request.role.trim().uppercase(),
            "groupId" to request.groupId.trim(),
            "disciplineId" to request.disciplineId.trim(),
            "categoryId" to request.categoryId.trim()
        )
    ) { map ->
        CreateManagedUserResponse(
            uid = map["uid"] as? String ?: "",
            inviteId = map["inviteId"] as? String ?: "",
            email = map["email"] as? String ?: "",
            role = map["role"] as? String ?: "",
            oneTimeCode = map["oneTimeCode"] as? String ?: "",
            passwordSetupLink = map["passwordSetupLink"] as? String
        )
    }

    override suspend fun updateUserAccessStatus(
        request: UpdateUserAccessStatusRequest
    ): Result<UpdateUserAccessStatusResponse> = callFunction(
        name = "updateUserAccessStatus",
        payload = mapOf(
            "targetUid" to request.targetUid.trim(),
            "status" to request.status.trim().uppercase(),
            "reason" to request.reason.trim()
        )
    ) { map ->
        UpdateUserAccessStatusResponse(
            targetUid = map["targetUid"] as? String ?: "",
            status = map["status"] as? String ?: "",
            tokensRevoked = map["tokensRevoked"] as? Boolean == true
        )
    }

    override suspend fun verifyAdminAccessCode(
        accessCode: String
    ): Result<VerifyAdminAccessCodeResponse> = callFunction(
        name = "verifyAdminAccessCode",
        payload = mapOf("accessCode" to accessCode.trim())
    ) { map ->
        VerifyAdminAccessCodeResponse(
            required = map["required"] as? Boolean == true,
            verified = map["verified"] as? Boolean == true,
            codeId = map["codeId"] as? String ?: ""
        )
    }

    override suspend fun claimPrivilegedInviteWithCode(
        inviteCode: String
    ): Result<ClaimPrivilegedInviteResponse> = callFunction(
        name = "claimPrivilegedInviteWithCode",
        payload = mapOf("inviteCode" to inviteCode.trim())
    ) { map ->
        ClaimPrivilegedInviteResponse(
            uid = map["uid"] as? String ?: "",
            email = map["email"] as? String ?: "",
            role = map["role"] as? String ?: "",
            inviteId = map["inviteId"] as? String ?: ""
        )
    }

    private suspend fun <T> callFunction(
        name: String,
        payload: Map<String, Any?>,
        parser: (Map<*, *>) -> T
    ): Result<T> {
        if (!isEnabled()) {
            return Result.failure(CloudFunctionsNotDeployedException())
        }
        return try {
            val result = functionsProvider()
                .getHttpsCallable(name)
                .call(payload)
                .await()
            val dataMap = result.data as? Map<*, *> ?: emptyMap<String, Any?>()
            Result.success(parser(dataMap))
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFunctionsException) {
            Result.failure(CloudFunctionsErrorMapper.map(e.code.name, e.message))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
