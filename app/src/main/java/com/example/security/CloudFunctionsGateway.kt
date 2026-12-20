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

data class CreateIzipaySessionRequest(
    val feeId: String
)

data class CreateIzipaySessionResponse(
    val orderId: String,
    val feeId: String,
    val formToken: String,
    val publicKey: String,
    val checkoutUrl: String,
    val amountPen: Double,
    val currency: String,
    val merchantId: String,
    val environment: String
)

data class VerifyIzipayPaymentRequest(
    val feeId: String,
    val orderId: String,
    val krAnswer: String,
    val krHash: String
)

data class VerifyIzipayPaymentResponse(
    val verified: Boolean,
    val orderStatus: String,
    val feeId: String,
    val transactionId: String,
    val amountPen: Double,
    val currency: String,
    val message: String
)

data class SaveIzipayCredentialsRequest(
    val shopId: String,
    val activeEnvironment: String,
    val enabled: Boolean,
    val apiEndpoint: String,
    val checkoutUrl: String,
    val testPublicKey: String,
    val testPassword: String = "",
    val testHmacKey: String = "",
    val prodPublicKey: String,
    val prodPassword: String = "",
    val prodHmacKey: String = "",
    val clearTestSecrets: Boolean = false,
    val clearProdSecrets: Boolean = false
)

interface CloudFunctionsGateway {
    fun isEnabled(): Boolean
    suspend fun assignSuperAdminClaim(): Result<AssignSuperAdminClaimResponse>
    suspend fun createManagedUser(request: CreateManagedUserRequest): Result<CreateManagedUserResponse>
    suspend fun updateUserAccessStatus(request: UpdateUserAccessStatusRequest): Result<UpdateUserAccessStatusResponse>
    suspend fun verifyAdminAccessCode(accessCode: String): Result<VerifyAdminAccessCodeResponse>
    suspend fun claimPrivilegedInviteWithCode(inviteCode: String): Result<ClaimPrivilegedInviteResponse>
    suspend fun createIzipayPaymentSession(request: CreateIzipaySessionRequest): Result<CreateIzipaySessionResponse>
    suspend fun verifyIzipayPayment(request: VerifyIzipayPaymentRequest): Result<VerifyIzipayPaymentResponse>
    suspend fun getIzipayConfigStatus(): Result<IzipayConfigStatusSummary>
    suspend fun saveIzipayCredentials(request: SaveIzipayCredentialsRequest): Result<IzipayConfigStatusSummary>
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

    override suspend fun createIzipayPaymentSession(
        request: CreateIzipaySessionRequest
    ): Result<CreateIzipaySessionResponse> = callFunction(
        name = "createIzipayPaymentSession",
        payload = mapOf("feeId" to request.feeId.trim())
    ) { map ->
        CreateIzipaySessionResponse(
            orderId = map["orderId"] as? String ?: "",
            feeId = map["feeId"] as? String ?: "",
            formToken = map["formToken"] as? String ?: "",
            publicKey = map["publicKey"] as? String ?: "",
            checkoutUrl = map["checkoutUrl"] as? String ?: "",
            amountPen = (map["amountPen"] as? Number)?.toDouble() ?: 0.0,
            currency = map["currency"] as? String ?: "PEN",
            merchantId = map["merchantId"] as? String ?: "",
            environment = map["environment"] as? String ?: "PRODUCTION"
        )
    }

    override suspend fun verifyIzipayPayment(
        request: VerifyIzipayPaymentRequest
    ): Result<VerifyIzipayPaymentResponse> = callFunction(
        name = "verifyIzipayPayment",
        payload = mapOf(
            "feeId" to request.feeId.trim(),
            "orderId" to request.orderId.trim(),
            "krAnswer" to request.krAnswer,
            "krHash" to request.krHash.trim()
        )
    ) { map ->
        VerifyIzipayPaymentResponse(
            verified = map["verified"] as? Boolean == true,
            orderStatus = map["orderStatus"] as? String ?: "",
            feeId = map["feeId"] as? String ?: "",
            transactionId = map["transactionId"] as? String ?: "",
            amountPen = (map["amountPen"] as? Number)?.toDouble() ?: 0.0,
            currency = map["currency"] as? String ?: "PEN",
            message = map["message"] as? String ?: ""
        )
    }

    override suspend fun getIzipayConfigStatus(): Result<IzipayConfigStatusSummary> =
        callFunction("getIzipayConfigStatus", emptyMap()) { map ->
            parseIzipayStatusSummary(map)
        }

    override suspend fun saveIzipayCredentials(
        request: SaveIzipayCredentialsRequest
    ): Result<IzipayConfigStatusSummary> = callFunction(
        name = "saveIzipayCredentials",
        payload = mapOf(
            "shopId" to request.shopId.trim(),
            "activeEnvironment" to request.activeEnvironment.trim().uppercase(),
            "enabled" to request.enabled,
            "apiEndpoint" to request.apiEndpoint.trim(),
            "checkoutUrl" to request.checkoutUrl.trim(),
            "testPublicKey" to request.testPublicKey.trim(),
            "testPassword" to request.testPassword.trim(),
            "testHmacKey" to request.testHmacKey.trim(),
            "prodPublicKey" to request.prodPublicKey.trim(),
            "prodPassword" to request.prodPassword.trim(),
            "prodHmacKey" to request.prodHmacKey.trim(),
            "clearTestSecrets" to request.clearTestSecrets,
            "clearProdSecrets" to request.clearProdSecrets
        )
    ) { map ->
        parseIzipayStatusSummary(map)
    }

    private fun parseIzipayStatusSummary(map: Map<*, *>): IzipayConfigStatusSummary {
        return IzipayConfigStatusSummary(
            id = "main",
            shopId = map["shopId"] as? String ?: "",
            activeEnvironment = map["activeEnvironment"] as? String ?: IzipayEnvironmentMode.TEST.name,
            enabled = map["enabled"] as? Boolean == true,
            apiEndpoint = map["apiEndpoint"] as? String ?: DEFAULT_IZIPAY_API_ENDPOINT,
            checkoutUrl = map["checkoutUrl"] as? String ?: DEFAULT_IZIPAY_CHECKOUT_URL,
            testPublicKey = map["testPublicKey"] as? String ?: "",
            prodPublicKey = map["prodPublicKey"] as? String ?: "",
            testPasswordConfigured = map["testPasswordConfigured"] as? Boolean == true,
            testPasswordMask = map["testPasswordMask"] as? String ?: "",
            testHmacConfigured = map["testHmacConfigured"] as? Boolean == true,
            testHmacMask = map["testHmacMask"] as? String ?: "",
            prodPasswordConfigured = map["prodPasswordConfigured"] as? Boolean == true,
            prodPasswordMask = map["prodPasswordMask"] as? String ?: "",
            prodHmacConfigured = map["prodHmacConfigured"] as? Boolean == true,
            prodHmacMask = map["prodHmacMask"] as? String ?: "",
            testStatus = map["testStatus"] as? String ?: IzipayCredentialsStatus.PENDIENTE.name,
            prodStatus = map["prodStatus"] as? String ?: IzipayCredentialsStatus.PENDIENTE.name,
            overallStatus = map["overallStatus"] as? String ?: IzipayCredentialsStatus.PENDIENTE.name,
            updatedByUid = map["updatedByUid"] as? String ?: "",
            updatedByEmail = map["updatedByEmail"] as? String ?: "",
            updatedByName = map["updatedByName"] as? String ?: "",
            updatedAtIso = map["updatedAtIso"] as? String ?: ""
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
