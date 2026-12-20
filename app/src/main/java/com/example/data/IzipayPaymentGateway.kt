package com.example.data

import android.content.Context
import com.example.R
import com.example.model.IzipayCheckoutSession
import com.example.model.IzipayPaymentResult
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class IzipayPaymentGateway(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val functions = com.google.firebase.functions.FirebaseFunctions.getInstance("us-central1")

    /**
     * Calls Cloud Function `createIzipayPaymentSession` securely on the backend,
     * returning the Krypton V4 formToken for card payments or Yape code authorization.
     */
    suspend fun createPaymentSession(feeId: String): Result<IzipayCheckoutSession> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Debes iniciar sesión para realizar un pago."))
        return try {
            val data = mapOf("feeId" to feeId)
            val result = functions
                .getHttpsCallable("createIzipayPaymentSession")
                .call(data)
                .await()
            val map = result.data as? Map<*, *> ?: throw IllegalStateException("Respuesta inválida del servidor de pagos.")
            val session = IzipayCheckoutSession(
                orderId = map["orderId"] as? String ?: "",
                feeId = map["feeId"] as? String ?: feeId,
                formToken = map["formToken"] as? String ?: "",
                publicKey = map["publicKey"] as? String ?: "",
                checkoutUrl = map["checkoutUrl"] as? String ?: "",
                amountPen = (map["amountPen"] as? Number)?.toDouble() ?: 0.0,
                currency = map["currency"] as? String ?: "PEN",
                merchantId = map["merchantId"] as? String ?: "",
                environment = map["environment"] as? String ?: "TEST"
            )
            if (session.formToken.isBlank()) {
                return Result.failure(IllegalStateException("No se pudo generar el token seguro de pago en Izipay."))
            }
            Result.success(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "izipayTransactions")
            Result.failure(e)
        }
    }

    /**
     * Verifies kr-answer and kr-hash signature on the backend via Cloud Function `verifyIzipayPayment`.
     */
    suspend fun verifyPayment(
        feeId: String,
        orderId: String,
        krAnswer: String,
        krHash: String
    ): Result<IzipayPaymentResult> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Debes iniciar sesión."))
        return try {
            val data = mapOf(
                "feeId" to feeId,
                "orderId" to orderId,
                "krAnswer" to krAnswer,
                "krHash" to krHash
            )
            val result = functions
                .getHttpsCallable("verifyIzipayPayment")
                .call(data)
                .await()
            val map = result.data as? Map<*, *> ?: throw IllegalStateException("Respuesta inválida de verificación.")
            val paymentResult = IzipayPaymentResult(
                verified = map["verified"] as? Boolean == true,
                orderStatus = map["orderStatus"] as? String ?: "",
                feeId = map["feeId"] as? String ?: feeId,
                transactionId = map["transactionId"] as? String ?: "",
                amountPen = (map["amountPen"] as? Number)?.toDouble() ?: 0.0,
                currency = map["currency"] as? String ?: "PEN",
                message = map["message"] as? String ?: "Procesado correctamente."
            )
            Result.success(paymentResult)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "izipayTransactions")
            Result.failure(e)
        }
    }
}
