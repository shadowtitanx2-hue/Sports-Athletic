package com.example.security

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val DEFAULT_IZIPAY_API_ENDPOINT = "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"
const val DEFAULT_IZIPAY_CHECKOUT_URL = "https://static.micuentaweb.pe/static/js/krypton-client/V4.0/stable/kr-payment-form.min.js"

enum class IzipayEnvironmentMode(val labelEs: String) {
    TEST("Pruebas (TEST)"),
    PRODUCTION("Producción (LIVE)");

    companion object {
        fun fromRaw(raw: String?): IzipayEnvironmentMode {
            return when (raw?.trim()?.uppercase()) {
                "PRODUCTION", "PROD" -> PRODUCTION
                else -> TEST
            }
        }
    }
}

enum class IzipayCredentialsStatus(val labelEs: String) {
    PENDIENTE("PENDIENTE"),
    INCOMPLETO("INCOMPLETO"),
    CONFIGURADO("CONFIGURADO");

    companion object {
        fun fromRaw(raw: String?): IzipayCredentialsStatus {
            return entries.firstOrNull { it.name == raw?.trim()?.uppercase() } ?: PENDIENTE
        }
    }
}

/**
 * Sanitized status projection read from backend callable or `izipayConfigStatus/main`.
 * Contains ZERO plaintext secrets — only boolean flags and last-4 masked indicators.
 */
@Keep
@IgnoreExtraProperties
data class IzipayConfigStatusSummary(
    @DocumentId val id: String = "",
    val shopId: String = "",
    val activeEnvironment: String = IzipayEnvironmentMode.TEST.name,
    val enabled: Boolean = false,
    val apiEndpoint: String = DEFAULT_IZIPAY_API_ENDPOINT,
    val checkoutUrl: String = DEFAULT_IZIPAY_CHECKOUT_URL,
    val testPublicKey: String = "",
    val prodPublicKey: String = "",
    val testPasswordConfigured: Boolean = false,
    val testPasswordMask: String = "",
    val testHmacConfigured: Boolean = false,
    val testHmacMask: String = "",
    val prodPasswordConfigured: Boolean = false,
    val prodPasswordMask: String = "",
    val prodHmacConfigured: Boolean = false,
    val prodHmacMask: String = "",
    val testStatus: String = IzipayCredentialsStatus.PENDIENTE.name,
    val prodStatus: String = IzipayCredentialsStatus.PENDIENTE.name,
    val overallStatus: String = IzipayCredentialsStatus.PENDIENTE.name,
    val updatedByUid: String = "",
    val updatedByEmail: String = "",
    val updatedByName: String = "",
    val updatedAtIso: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedEnvironment: IzipayEnvironmentMode get() = IzipayEnvironmentMode.fromRaw(activeEnvironment)
    val parsedTestStatus: IzipayCredentialsStatus get() = IzipayCredentialsStatus.fromRaw(testStatus)
    val parsedProdStatus: IzipayCredentialsStatus get() = IzipayCredentialsStatus.fromRaw(prodStatus)
    val parsedOverallStatus: IzipayCredentialsStatus get() = IzipayCredentialsStatus.fromRaw(overallStatus)
}

/**
 * Ephemeral in-memory editor state only used while the admin is actively editing.
 * Never persisted locally on Android; cleared immediately on Cancel or Save.
 */
data class IzipayBackOfficeDraft(
    val shopId: String = "",
    val activeEnvironment: IzipayEnvironmentMode = IzipayEnvironmentMode.TEST,
    val enabled: Boolean = false,
    val apiEndpoint: String = DEFAULT_IZIPAY_API_ENDPOINT,
    val checkoutUrl: String = DEFAULT_IZIPAY_CHECKOUT_URL,
    val testPublicKey: String = "",
    val testPasswordInput: String = "",
    val testHmacKeyInput: String = "",
    val prodPublicKey: String = "",
    val prodPasswordInput: String = "",
    val prodHmacKeyInput: String = "",
    val clearTestSecrets: Boolean = false,
    val clearProdSecrets: Boolean = false
) {
    fun clearedOfSecrets(): IzipayBackOfficeDraft = copy(
        testPasswordInput = "",
        testHmacKeyInput = "",
        prodPasswordInput = "",
        prodHmacKeyInput = "",
        clearTestSecrets = false,
        clearProdSecrets = false
    )
}

data class IzipayValidationResult(
    val isValid: Boolean,
    val errors: List<String>,
    val projectedTestStatus: IzipayCredentialsStatus,
    val projectedProdStatus: IzipayCredentialsStatus,
    val projectedOverallStatus: IzipayCredentialsStatus
)

object IzipayConfigValidator {
    private val SHOP_ID_REGEX = Regex("^\\d{6,12}$")

    fun maskSecret(secret: String): String {
        val clean = secret.trim()
        if (clean.isBlank()) return ""
        return if (clean.length <= 4) "••••" else "••••••••••••${clean.takeLast(4)}"
    }

    fun computeEnvironmentStatus(
        shopId: String,
        publicKey: String,
        hasPassword: Boolean,
        hasHmacKey: Boolean
    ): IzipayCredentialsStatus {
        val cleanShop = shopId.trim()
        val cleanPub = publicKey.trim()
        val anyPresent = cleanPub.isNotEmpty() || hasPassword || hasHmacKey
        if (cleanShop.isEmpty() && !anyPresent) return IzipayCredentialsStatus.PENDIENTE
        return if (cleanShop.isNotEmpty() && cleanPub.isNotEmpty() && hasPassword && hasHmacKey) {
            IzipayCredentialsStatus.CONFIGURADO
        } else {
            IzipayCredentialsStatus.INCOMPLETO
        }
    }

    fun validate(
        draft: IzipayBackOfficeDraft,
        existingStatus: IzipayConfigStatusSummary?
    ): IzipayValidationResult {
        val errors = mutableListOf<String>()
        val shopId = draft.shopId.trim()
        val endpoint = draft.apiEndpoint.trim()
        val checkoutUrl = draft.checkoutUrl.trim()
        val testPub = draft.testPublicKey.trim()
        val prodPub = draft.prodPublicKey.trim()
        val testPass = draft.testPasswordInput.trim()
        val testHmac = draft.testHmacKeyInput.trim()
        val prodPass = draft.prodPasswordInput.trim()
        val prodHmac = draft.prodHmacKeyInput.trim()

        if (!SHOP_ID_REGEX.matches(shopId)) {
            errors += "El Identificador de Tienda (Shop ID) debe tener entre 6 y 12 dígitos numéricos."
        }
        if (!IzipayWebCheckoutSecurity.isAllowedApiEndpoint(endpoint)) {
            errors += "El Endpoint REST API V4 debe usar HTTPS y pertenecer a un dominio oficial *.micuentaweb.pe."
        }
        if (!IzipayWebCheckoutSecurity.isAllowedCheckoutUrl(checkoutUrl)) {
            errors += "La URL JS Krypton V4 debe usar HTTPS y pertenecer a un dominio oficial *.micuentaweb.pe."
        }

        if (testPub.isNotEmpty() && shopId.isNotEmpty() && !testPub.startsWith("$shopId:testpublickey_")) {
            errors += "La Clave pública de Pruebas debe iniciar con \"$shopId:testpublickey_\"."
        }
        if (prodPub.isNotEmpty() && shopId.isNotEmpty() && !prodPub.startsWith("$shopId:prodpublickey_")) {
            errors += "La Clave pública de Producción debe iniciar con \"$shopId:prodpublickey_\"."
        }

        if (testPass.isNotEmpty() && (!testPass.startsWith("testpassword_") || testPass.length < 20)) {
            errors += "La Contraseña REST de Pruebas debe iniciar con \"testpassword_\" (mínimo 20 caracteres)."
        }
        if (prodPass.isNotEmpty() && (!prodPass.startsWith("prodpassword_") || prodPass.length < 20)) {
            errors += "La Contraseña REST de Producción debe iniciar con \"prodpassword_\" (mínimo 20 caracteres)."
        }

        if (testHmac.isNotEmpty() && (testHmac.length < 16 || testHmac.any { it.isWhitespace() })) {
            errors += "La Clave HMAC-SHA-256 de Pruebas debe tener al menos 16 caracteres sin espacios."
        }
        if (prodHmac.isNotEmpty() && (prodHmac.length < 16 || prodHmac.any { it.isWhitespace() })) {
            errors += "La Clave HMAC-SHA-256 de Producción debe tener al menos 16 caracteres sin espacios."
        }

        val hasTestPass = !draft.clearTestSecrets && (testPass.isNotEmpty() || existingStatus?.testPasswordConfigured == true)
        val hasTestHmac = !draft.clearTestSecrets && (testHmac.isNotEmpty() || existingStatus?.testHmacConfigured == true)
        val hasProdPass = !draft.clearProdSecrets && (prodPass.isNotEmpty() || existingStatus?.prodPasswordConfigured == true)
        val hasProdHmac = !draft.clearProdSecrets && (prodHmac.isNotEmpty() || existingStatus?.prodHmacConfigured == true)

        val projectedTest = computeEnvironmentStatus(shopId, testPub, hasTestPass, hasTestHmac)
        val projectedProd = computeEnvironmentStatus(shopId, prodPub, hasProdPass, hasProdHmac)
        val activeProjected = if (draft.activeEnvironment == IzipayEnvironmentMode.PRODUCTION) {
            projectedProd
        } else {
            projectedTest
        }

        if (draft.enabled && activeProjected != IzipayCredentialsStatus.CONFIGURADO) {
            errors += "Para habilitar Izipay en modo ${draft.activeEnvironment.labelEs}, todas sus credenciales oficiales deben estar en estado CONFIGURADO."
        }

        val projectedOverall = when {
            activeProjected == IzipayCredentialsStatus.CONFIGURADO -> IzipayCredentialsStatus.CONFIGURADO
            projectedTest != IzipayCredentialsStatus.PENDIENTE ||
                projectedProd != IzipayCredentialsStatus.PENDIENTE ||
                shopId.isNotEmpty() -> IzipayCredentialsStatus.INCOMPLETO
            else -> IzipayCredentialsStatus.PENDIENTE
        }

        return IzipayValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            projectedTestStatus = projectedTest,
            projectedProdStatus = projectedProd,
            projectedOverallStatus = projectedOverall
        )
    }

    fun fromStatusSummary(
        summary: IzipayConfigStatusSummary?,
        fallbackShopId: String = "",
        fallbackEnvRaw: String = "TEST",
        fallbackEnabled: Boolean = false,
        fallbackEndpoint: String = DEFAULT_IZIPAY_API_ENDPOINT
    ): IzipayBackOfficeDraft {
        if (summary == null) {
            return IzipayBackOfficeDraft(
                shopId = fallbackShopId,
                activeEnvironment = IzipayEnvironmentMode.fromRaw(fallbackEnvRaw),
                enabled = fallbackEnabled,
                apiEndpoint = fallbackEndpoint.ifBlank { DEFAULT_IZIPAY_API_ENDPOINT },
                checkoutUrl = DEFAULT_IZIPAY_CHECKOUT_URL
            )
        }
        return IzipayBackOfficeDraft(
            shopId = summary.shopId.ifBlank { fallbackShopId },
            activeEnvironment = summary.parsedEnvironment,
            enabled = summary.enabled,
            apiEndpoint = summary.apiEndpoint.ifBlank { DEFAULT_IZIPAY_API_ENDPOINT },
            checkoutUrl = summary.checkoutUrl.ifBlank { DEFAULT_IZIPAY_CHECKOUT_URL },
            testPublicKey = summary.testPublicKey,
            prodPublicKey = summary.prodPublicKey
        )
    }
}
