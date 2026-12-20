package com.example.security

/**
 * Payload received from a trusted backend after validating the payment provider webhook/IPN.
 * Client-side confirmations (verifiedByBackend=false or signatureValidatedOnServer=false) are ALWAYS rejected.
 */
data class ProviderPaymentConfirmation(
    val transactionId: String,
    val orderId: String,
    val feeId: String,
    val studentUid: String,
    val amountPenCents: Long,
    val currency: String = "PEN",
    val providerStatus: PaymentOrderStatus,
    val verifiedByBackend: Boolean,
    val signatureValidatedOnServer: Boolean,
    val isLiveMode: Boolean = false
)

data class ReconciliationDecision(
    val approvedForPaidTransition: Boolean,
    val targetStatus: PaymentOrderStatus,
    val transactionId: String,
    val feeId: String,
    val amountPenCents: Long,
    val reason: String
)

/**
 * Strict, non-mutating payment reconciliation validator.
 * Never performs live charges and never flips Firestore studentFees from PENDING to PAID.
 */
object PaymentReconciliationValidator {

    fun validate(
        confirmation: ProviderPaymentConfirmation,
        expectedFeeAmountCents: Long,
        expectedCurrency: String = "PEN",
        processedTransactionIds: Set<String> = emptySet(),
        liveFlagOverride: Boolean = FeatureFlags.IZIPAY_LIVE_ENABLED,
        currentStatus: PaymentOrderStatus? = null
    ): Result<ReconciliationDecision> {
        if (!confirmation.verifiedByBackend || !confirmation.signatureValidatedOnServer) {
            return Result.failure(
                SecurityException(
                    "Confirmación rechazada: solo el backend autorizado con firma HMAC/IPN verificada puede confirmar un pago."
                )
            )
        }
        if (confirmation.isLiveMode && !liveFlagOverride) {
            return Result.failure(
                IllegalStateException(
                    "Confirmación en modo real bloqueada: IZIPAY_LIVE_ENABLED=false."
                )
            )
        }
        val txId = confirmation.transactionId.trim()
        val orderId = confirmation.orderId.trim()
        val feeId = confirmation.feeId.trim()
        if (txId.isBlank() || orderId.isBlank() || feeId.isBlank()) {
            return Result.failure(
                IllegalArgumentException("transactionId, orderId y feeId son obligatorios para conciliar.")
            )
        }
        if (txId in processedTransactionIds) {
            return Result.failure(
                IllegalStateException("Transacción duplicada ($txId): ya fue conciliada previamente.")
            )
        }
        val normalizedCurrency = confirmation.currency.trim().uppercase()
        if (normalizedCurrency != expectedCurrency.trim().uppercase()) {
            return Result.failure(
                IllegalArgumentException(
                    "Moneda inválida ($normalizedCurrency): se esperaba ${expectedCurrency.trim().uppercase()}."
                )
            )
        }
        if (expectedFeeAmountCents <= 0L || confirmation.amountPenCents != expectedFeeAmountCents) {
            return Result.failure(
                IllegalArgumentException(
                    "El monto recibido (${confirmation.amountPenCents}) no coincide con la cuota esperada ($expectedFeeAmountCents)."
                )
            )
        }
        if (confirmation.studentUid.isBlank()) {
            return Result.failure(IllegalArgumentException("studentUid es obligatorio para conciliar."))
        }
        if (currentStatus != null &&
            !com.example.util.PaymentLifecyclePolicy.canTransition(
                from = currentStatus,
                to = confirmation.providerStatus,
                isVerifiedBackend = true
            )
        ) {
            return Result.failure(
                IllegalStateException(
                    "Transición de estado de pago inválida: ${currentStatus.name} -> ${confirmation.providerStatus.name}."
                )
            )
        }

        return when (confirmation.providerStatus) {
            PaymentOrderStatus.PAID -> Result.success(
                ReconciliationDecision(
                    approvedForPaidTransition = true,
                    targetStatus = PaymentOrderStatus.PAID,
                    transactionId = txId,
                    feeId = feeId,
                    amountPenCents = confirmation.amountPenCents,
                    reason = "Confirmación verificada por backend y firma HMAC; elegible para conciliación."
                )
            )
            PaymentOrderStatus.FAILED,
            PaymentOrderStatus.CANCELLED,
            PaymentOrderStatus.REFUNDED,
            PaymentOrderStatus.UNDER_REVIEW,
            PaymentOrderStatus.PROCESSING,
            PaymentOrderStatus.PENDING,
            PaymentOrderStatus.OVERDUE,
            PaymentOrderStatus.REFUND_PENDING -> Result.success(
                ReconciliationDecision(
                    approvedForPaidTransition = false,
                    targetStatus = confirmation.providerStatus,
                    transactionId = txId,
                    feeId = feeId,
                    amountPenCents = confirmation.amountPenCents,
                    reason = "Estado del proveedor (${confirmation.providerStatus.labelEs}) no autoriza marcar como pagado."
                )
            )
        }
    }
}
