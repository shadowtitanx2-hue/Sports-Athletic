package com.example.data

import android.content.Context
import com.example.model.IzipayCheckoutSession
import com.example.model.IzipayPaymentResult
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException

class IzipayPaymentGateway(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    /**
     * Requests a checkout session from the backend REST API (`/api/v1/finance/izipay/sessions`).
     * The backend strictly blocks checkout when `IZIPAY_LIVE_ENABLED=false` (returning HTTP 503 IZIPAY_DISABLED).
     */
    suspend fun createPaymentSession(feeId: String): Result<IzipayCheckoutSession> {
        if (auth.currentUser == null) {
            return Result.failure(IllegalStateException("Debes iniciar sesión para realizar un pago."))
        }
        return try {
            val dto = FirestoreRepoHelpers.callApi("finance") {
                apiProvider().createIzipaySession(mapOf("feeId" to feeId.trim()))
            }
            val session = IzipayCheckoutSession(
                orderId = dto.orderId,
                feeId = feeId.trim(),
                formToken = dto.transactionId,
                amountPen = dto.amountPen,
                currency = dto.currency.ifBlank { "PEN" },
                environment = "TEST"
            )
            Result.success(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Verifies kr-answer and kr-hash signature exclusively on the backend (`/api/v1/finance/izipay/verify`).
     */
    suspend fun verifyPayment(
        feeId: String,
        orderId: String,
        krAnswer: String,
        krHash: String
    ): Result<IzipayPaymentResult> {
        if (auth.currentUser == null) {
            return Result.failure(IllegalStateException("Debes iniciar sesión."))
        }
        return try {
            val dto = FirestoreRepoHelpers.callApi("finance") {
                apiProvider().verifyIzipayPayment(
                    mapOf(
                        "feeId" to feeId.trim(),
                        "transactionId" to orderId.trim(),
                        "krAnswer" to krAnswer,
                        "krHash" to krHash
                    )
                )
            }
            Result.success(
                IzipayPaymentResult(
                    verified = dto.verified,
                    orderStatus = if (dto.verified) "PAID" else "FAILED",
                    feeId = feeId.trim(),
                    transactionId = dto.transactionId,
                    amountPen = 0.0,
                    currency = "PEN",
                    message = if (dto.verified) "Pago verificado en el servidor." else "Verificación rechazada."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
