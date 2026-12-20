package com.example.security

/**
 * Canonical payment lifecycle statuses for academy fees and Izipay orders.
 */
enum class PaymentOrderStatus(val labelEs: String) {
    PENDING("Pendiente"),
    PROCESSING("En proceso"),
    PAID("Pagado"),
    OVERDUE("Vencido"),
    FAILED("Fallido"),
    CANCELLED("Cancelado"),
    REFUND_PENDING("Reembolso pendiente"),
    REFUNDED("Reembolsado"),
    UNDER_REVIEW("En revisión");

    val isTerminal: Boolean
        get() = this == PAID || this == CANCELLED || this == REFUNDED

    companion object {
        fun fromRaw(raw: String?): PaymentOrderStatus {
            val normalized = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.name == normalized } ?: PENDING
        }
    }
}

/**
 * Request payload to initiate a future backend-mediated Izipay V4 payment order.
 * Contains ZERO merchant secrets, passwords, or HMAC keys.
 */
data class IzipayOrderRequest(
    val feeId: String,
    val studentUid: String,
    val amountPenCents: Long,
    val currency: String = "PEN",
    val idempotencyKey: String,
    val conceptDescription: String
)

data class IzipayOrderReceipt(
    val orderId: String,
    val status: PaymentOrderStatus,
    val currency: String = "PEN",
    val amountPenCents: Long,
    val apiEndpoint: String = DEFAULT_IZIPAY_API_ENDPOINT,
    val verifiedByBackend: Boolean
)

/**
 * Contract isolating the Android client from Izipay V4 server credentials and HMAC verification.
 * Production processing MUST occur strictly on a trusted backend (e.g. Cloud Functions on Blaze).
 */
interface IzipayPaymentAdapter {
    fun isLiveProcessingAvailable(): Boolean
    suspend fun createOrder(request: IzipayOrderRequest): Result<IzipayOrderReceipt>
    suspend fun reconcileOrder(orderId: String): Result<IzipayOrderReceipt>
    suspend fun requestRefund(orderId: String, reason: String): Result<IzipayOrderReceipt>
}

class PendingBackendIzipayAdapter(
    private val liveFlagProvider: () -> Boolean = { FeatureFlags.IZIPAY_LIVE_ENABLED },
    private val backendCallablesEnabled: () -> Boolean = { CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES }
) : IzipayPaymentAdapter {

    override fun isLiveProcessingAvailable(): Boolean =
        FeatureFlags.isIzipayLiveEffectivelyEnabled(
            backendEnabled = backendCallablesEnabled(),
            buildFlagOverride = liveFlagProvider()
        )

    override suspend fun createOrder(request: IzipayOrderRequest): Result<IzipayOrderReceipt> {
        if (request.feeId.isBlank() || request.idempotencyKey.isBlank()) {
            return Result.failure(IllegalArgumentException("feeId e idempotencyKey son obligatorios."))
        }
        if (request.amountPenCents <= 0L || request.currency.uppercase() != "PEN") {
            return Result.failure(IllegalArgumentException("El monto debe ser positivo en moneda PEN."))
        }
        if (!isLiveProcessingAvailable()) {
            return Result.failure(
                IllegalStateException(
                    "PENDIENTE DE INFRAESTRUCTURA: Izipay real está desactivado (IZIPAY_LIVE_ENABLED=false) " +
                        "y requiere backend seguro sobre ${DEFAULT_IZIPAY_API_ENDPOINT}."
                )
            )
        }
        return Result.failure(CloudFunctionsNotDeployedException())
    }

    override suspend fun reconcileOrder(orderId: String): Result<IzipayOrderReceipt> {
        if (orderId.isBlank()) {
            return Result.failure(IllegalArgumentException("orderId obligatorio."))
        }
        if (!isLiveProcessingAvailable()) {
            return Result.failure(
                IllegalStateException(
                    "PENDIENTE DE INFRAESTRUCTURA: la conciliación IPN/HMAC requiere backend activo."
                )
            )
        }
        return Result.failure(CloudFunctionsNotDeployedException())
    }

    override suspend fun requestRefund(orderId: String, reason: String): Result<IzipayOrderReceipt> {
        if (orderId.isBlank() || reason.isBlank()) {
            return Result.failure(IllegalArgumentException("orderId y motivo son obligatorios."))
        }
        if (!isLiveProcessingAvailable()) {
            return Result.failure(
                IllegalStateException(
                    "PENDIENTE DE INFRAESTRUCTURA: las solicitudes de reembolso requieren backend autorizado."
                )
            )
        }
        return Result.failure(CloudFunctionsNotDeployedException())
    }
}
