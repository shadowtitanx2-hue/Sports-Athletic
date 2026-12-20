package com.example.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@androidx.annotation.Keep
@IgnoreExtraProperties
data class IzipayCheckoutSession(
    val orderId: String = "",
    val feeId: String = "",
    val formToken: String = "",
    val publicKey: String = "",
    val checkoutUrl: String = "",
    val amountPen: Double = 0.0,
    val currency: String = "PEN",
    val merchantId: String = "",
    val environment: String = "TEST"
)

@androidx.annotation.Keep
@IgnoreExtraProperties
data class IzipayPaymentResult(
    val verified: Boolean = false,
    val orderStatus: String = "",
    val feeId: String = "",
    val transactionId: String = "",
    val amountPen: Double = 0.0,
    val currency: String = "PEN",
    val message: String = ""
)
