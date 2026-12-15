package com.example.util

import com.example.model.AcademySettings
import com.example.model.UserRole
import com.example.model.WebsiteContent
import java.net.URLEncoder

data class WhatsAppValidationResult(
    val isEmpty: Boolean,
    val isValid: Boolean,
    val normalizedDigits: String,
    val errorMessage: String? = null
)

data class WhatsAppConfigStatus(
    val isConfigured: Boolean,
    val normalizedDigits: String,
    val displayPhone: String,
    val initialMessage: String,
    val uriString: String?,
    val validationError: String? = null
)

data class PaginatedSlice<T>(
    val items: List<T>,
    val currentPage: Int,
    val totalPages: Int,
    val totalItems: Int,
    val startIndex: Int,
    val endIndex: Int
)

/**
 * Dirty-aware draft holder for AdminAppStatusScreen so live Firestore emissions
 * hydrate initial/saved data without overwriting unsaved administrator edits.
 */
data class AppStatusDraft(
    val hydrated: Boolean = false,
    val dirty: Boolean = false,
    val maintenanceEnabled: Boolean = false,
    val maintenanceMessage: String = MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE,
    val maintenanceEstimatedReturn: String = "",
    val officialContactInfo: String = "",
    val whatsappNumber: String = "",
    val whatsappInitialMessage: String = MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE
) {
    fun syncFromServer(persisted: AcademySettings): AppStatusDraft {
        if (dirty) return this
        return copy(
            hydrated = true,
            dirty = false,
            maintenanceEnabled = persisted.maintenanceEnabled,
            maintenanceMessage = persisted.maintenanceMessage.ifBlank { MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE },
            maintenanceEstimatedReturn = persisted.maintenanceEstimatedReturn,
            officialContactInfo = persisted.officialContactInfo,
            whatsappNumber = persisted.whatsappNumber,
            whatsappInitialMessage = persisted.whatsappInitialMessage.ifBlank { MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE }
        )
    }

    fun applyUserEdit(
        maintenanceEnabled: Boolean = this.maintenanceEnabled,
        maintenanceMessage: String = this.maintenanceMessage,
        maintenanceEstimatedReturn: String = this.maintenanceEstimatedReturn,
        officialContactInfo: String = this.officialContactInfo,
        whatsappNumber: String = this.whatsappNumber,
        whatsappInitialMessage: String = this.whatsappInitialMessage
    ): AppStatusDraft = copy(
        hydrated = true,
        dirty = true,
        maintenanceEnabled = maintenanceEnabled,
        maintenanceMessage = maintenanceMessage,
        maintenanceEstimatedReturn = maintenanceEstimatedReturn,
        officialContactInfo = officialContactInfo,
        whatsappNumber = whatsappNumber,
        whatsappInitialMessage = whatsappInitialMessage
    )

    fun toAcademySettings(base: AcademySettings): AcademySettings = base.copy(
        maintenanceEnabled = maintenanceEnabled,
        maintenanceMessage = maintenanceMessage,
        maintenanceEstimatedReturn = maintenanceEstimatedReturn,
        officialContactInfo = officialContactInfo,
        whatsappNumber = whatsappNumber,
        whatsappInitialMessage = whatsappInitialMessage
    )

    companion object {
        fun fromServer(persisted: AcademySettings): AppStatusDraft =
            AppStatusDraft().syncFromServer(persisted)
    }
}

/**
 * Dirty-aware draft holder for WebsiteContent CMS edits so live Firestore emissions
 * never discard unsaved administrator text changes.
 */
data class WebsiteCmsDraft(
    val hydrated: Boolean = false,
    val dirty: Boolean = false,
    val motto: String = DEFAULT_MOTTO,
    val contactPhone: String = DEFAULT_PHONE,
    val scheduleSummary: String = DEFAULT_SCHEDULE_SUMMARY,
    val newsSummary: String = ""
) {
    fun syncFromServer(persisted: WebsiteContent): WebsiteCmsDraft {
        if (dirty) return this
        return copy(
            hydrated = true,
            dirty = false,
            motto = persisted.motto.ifBlank { DEFAULT_MOTTO },
            contactPhone = persisted.contactPhone.ifBlank { DEFAULT_PHONE },
            scheduleSummary = persisted.scheduleSummary.ifBlank { DEFAULT_SCHEDULE_SUMMARY },
            newsSummary = persisted.newsSummary
        )
    }

    fun applyUserEdit(
        motto: String = this.motto,
        contactPhone: String = this.contactPhone,
        scheduleSummary: String = this.scheduleSummary,
        newsSummary: String = this.newsSummary
    ): WebsiteCmsDraft = copy(
        hydrated = true,
        dirty = true,
        motto = motto,
        contactPhone = contactPhone,
        scheduleSummary = scheduleSummary,
        newsSummary = newsSummary
    )

    fun toWebsiteContent(base: WebsiteContent): WebsiteContent = base.copy(
        motto = motto,
        contactPhone = contactPhone,
        scheduleSummary = scheduleSummary,
        newsSummary = newsSummary
    )

    companion object {
        const val DEFAULT_MOTTO = "FORMAMOS PERSONAS, VIVIMOS BASKETBALL"
        const val DEFAULT_PHONE = "934 349 867"
        const val DEFAULT_SCHEDULE_SUMMARY = "Lunes, Miércoles y Viernes"

        fun fromServer(persisted: WebsiteContent): WebsiteCmsDraft =
            WebsiteCmsDraft().syncFromServer(persisted)
    }
}

object MaintenancePolicy {
    const val DEFAULT_MAINTENANCE_MESSAGE =
        "Estamos realizando mejoras en nuestra plataforma para brindarte una mejor experiencia deportiva."
    const val DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE =
        "Hola, quisiera obtener información sobre las inscripciones de SPORTS ATHLETIC LAMBAYEQUE."

    private val ALLOWED_PHONE_CHARS = setOf(' ', '-', '(', ')', '+')
    private val REJECTED_DUMMY_NUMBERS = setOf("12345678", "123456789", "012345678", "0123456789")

    fun shouldShowMaintenance(maintenanceEnabled: Boolean, role: UserRole?): Boolean {
        if (!maintenanceEnabled) return false
        if (role != null && role.isAdminAccess) return false
        return true
    }

    fun validateWhatsAppInput(rawPhone: String): WhatsAppValidationResult {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) {
            return WhatsAppValidationResult(
                isEmpty = true,
                isValid = false,
                normalizedDigits = "",
                errorMessage = null
            )
        }
        val hasInvalidChar = trimmed.any { !it.isDigit() && it !in ALLOWED_PHONE_CHARS }
        if (hasInvalidChar) {
            return WhatsAppValidationResult(
                isEmpty = false,
                isValid = false,
                normalizedDigits = "",
                errorMessage = "Solo se permiten dígitos, espacios, guiones, paréntesis y '+' al inicio."
            )
        }
        val plusCount = trimmed.count { it == '+' }
        if (plusCount > 1 || (plusCount == 1 && !trimmed.startsWith("+"))) {
            return WhatsAppValidationResult(
                isEmpty = false,
                isValid = false,
                normalizedDigits = "",
                errorMessage = "El símbolo '+' solo puede colocarse una vez al inicio del código de país."
            )
        }

        val hasExplicitPlus = plusCount == 1
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length !in 8..15) {
            return WhatsAppValidationResult(
                isEmpty = false,
                isValid = false,
                normalizedDigits = "",
                errorMessage = "Ingresa un número válido de entre 8 y 15 dígitos (ej. 934 349 867 o +51 934 349 867)."
            )
        }
        if (digits.startsWith("0")) {
            return WhatsAppValidationResult(
                isEmpty = false,
                isValid = false,
                normalizedDigits = "",
                errorMessage = "El número no puede iniciar con 0 (usa 9XXXXXXXX o +51 9XXXXXXXX)."
            )
        }
        if (digits.toSet().size <= 1 || digits in REJECTED_DUMMY_NUMBERS) {
            return WhatsAppValidationResult(
                isEmpty = false,
                isValid = false,
                normalizedDigits = "",
                errorMessage = "Ingresa un número de WhatsApp real, no dígitos repetidos o secuenciales."
            )
        }

        if (digits.startsWith("51")) {
            if (digits.length != 11 || digits[2] != '9') {
                return WhatsAppValidationResult(
                    isEmpty = false,
                    isValid = false,
                    normalizedDigits = "",
                    errorMessage = "Para Perú (+51), ingresa un celular de 9 dígitos que inicie en 9 (ej. +51 934 349 867)."
                )
            }
            return WhatsAppValidationResult(
                isEmpty = false,
                isValid = true,
                normalizedDigits = digits,
                errorMessage = null
            )
        }

        if (!hasExplicitPlus && digits.length == 9) {
            return if (digits.startsWith("9")) {
                WhatsAppValidationResult(
                    isEmpty = false,
                    isValid = true,
                    normalizedDigits = "51$digits",
                    errorMessage = null
                )
            } else {
                WhatsAppValidationResult(
                    isEmpty = false,
                    isValid = false,
                    normalizedDigits = "",
                    errorMessage = "Para celular en Perú usa 9 dígitos iniciando en 9, o incluye '+' y código de país."
                )
            }
        }

        if (!hasExplicitPlus && digits.length == 8) {
            return WhatsAppValidationResult(
                isEmpty = false,
                isValid = false,
                normalizedDigits = "",
                errorMessage = "Incluye '+' y código de país para números internacionales (ej. +51 934 349 867)."
            )
        }

        return WhatsAppValidationResult(
            isEmpty = false,
            isValid = true,
            normalizedDigits = digits,
            errorMessage = null
        )
    }

    fun normalizeWhatsAppDigits(rawPhone: String): String {
        return validateWhatsAppInput(rawPhone).normalizedDigits
    }

    fun buildWhatsAppEnrollmentUri(rawPhone: String, rawMessage: String): String? {
        val digits = normalizeWhatsAppDigits(rawPhone)
        if (digits.isBlank()) return null
        val effectiveMessage = rawMessage.trim().ifBlank { DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE }
        val encodedMessage = URLEncoder.encode(effectiveMessage, "UTF-8").replace("+", "%20")
        return "https://wa.me/$digits?text=$encodedMessage"
    }

    fun evaluateWhatsAppConfig(settings: AcademySettings?): WhatsAppConfigStatus {
        val rawNumber = settings?.whatsappNumber?.trim().orEmpty()
        val validation = validateWhatsAppInput(rawNumber)
        val digits = validation.normalizedDigits
        val initialMessage = settings?.whatsappInitialMessage?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE
        val uri = if (validation.isValid && digits.isNotBlank()) {
            buildWhatsAppEnrollmentUri(rawNumber, initialMessage)
        } else {
            null
        }
        return WhatsAppConfigStatus(
            isConfigured = uri != null,
            normalizedDigits = digits,
            displayPhone = rawNumber,
            initialMessage = initialMessage,
            uriString = uri,
            validationError = validation.errorMessage
        )
    }

    fun <T> paginate(items: List<T>, requestedPage: Int, pageSize: Int): PaginatedSlice<T> {
        val safePageSize = pageSize.coerceAtLeast(1)
        val totalItems = items.size
        val totalPages = if (totalItems == 0) 1 else ((totalItems + safePageSize - 1) / safePageSize)
        val currentPage = requestedPage.coerceIn(0, totalPages - 1)
        if (totalItems == 0) {
            return PaginatedSlice(
                items = emptyList(),
                currentPage = 0,
                totalPages = 1,
                totalItems = 0,
                startIndex = 0,
                endIndex = 0
            )
        }
        val from = currentPage * safePageSize
        val to = (from + safePageSize).coerceAtMost(totalItems)
        return PaginatedSlice(
            items = items.subList(from, to),
            currentPage = currentPage,
            totalPages = totalPages,
            totalItems = totalItems,
            startIndex = from + 1,
            endIndex = to
        )
    }
}
