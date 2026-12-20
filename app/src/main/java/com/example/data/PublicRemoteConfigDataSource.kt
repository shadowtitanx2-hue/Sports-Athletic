package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.example.model.AcademySettings
import com.example.security.AuthAuditTracer
import com.example.util.MaintenancePolicy
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Clasificación estricta de los campos de `appSettings/main`:
 * - [PUBLIC_CONFIG_FIELDS]: valores informativos o de presentación pública sin datos privados
 *   ni controles de autorización/cobro. Pueden residir en Firebase Remote Config.
 * - [SENSITIVE_INSTITUTIONAL_FIELDS]: controles financieros, banderas de portales privados,
 *   llaves/endpoints de pago y auditoría administrativa. NUNCA se trasladan a Remote Config.
 */
object AppSettingsClassification {
    val PUBLIC_CONFIG_FIELDS: Set<String> = setOf(
        "academyName",
        "timezone",
        "primaryPhone",
        "maintenanceEnabled",
        "maintenanceMessage",
        "maintenanceEstimatedReturn",
        "whatsappNumber",
        "whatsappInitialMessage",
        "officialContactInfo",
        "sportsTopsVisibleToStudents",
        "sportsTopsVisibleToTeachers"
    )

    val SENSITIVE_INSTITUTIONAL_FIELDS: Set<String> = setOf(
        "pushConfigured",
        "emailConfigured",
        "defaultMonthlyFeePen",
        "defaultFeeDueDay",
        "izipayEnabled",
        "izipayEnvironment",
        "izipayMerchantId",
        "izipayPublicKey",
        "izipayEndpoint",
        "feeRemindersEnabled",
        "reminderDaysBeforeDue",
        "overdueRemindersEnabled",
        "announcementPushDefaultEnabled",
        "parentPortalEnabled",
        "parentConsentVersion",
        "parentConsentSummary",
        "maintenanceUpdatedByUid",
        "maintenanceUpdatedByName",
        "maintenanceUpdatedAt",
        "updatedByUid",
        "updatedAt"
    )
}

/**
 * Configuración pública segura (Categoría A). Nunca contiene secretos, tarifas, credenciales,
 * estados de pasarela de pago ni banderas de autorización administrativa/parental.
 */
data class PublicAcademyConfig(
    val academyName: String = "Sports Athletic Lambayeque",
    val timezone: String = "America/Lima",
    val primaryPhone: String = "",
    val maintenanceEnabled: Boolean = false,
    val maintenanceMessage: String = MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE,
    val maintenanceEstimatedReturn: String = "",
    val whatsappNumber: String = "",
    val whatsappInitialMessage: String = MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE,
    val officialContactInfo: String = "",
    val sportsTopsVisibleToStudents: Boolean = true,
    val sportsTopsVisibleToTeachers: Boolean = true,
    val sourceLabel: String = "SAFE_DEFAULTS"
) {
    /**
     * Convierte solo los campos públicos manteniendo toda la configuración sensible
     * bloqueada en sus valores seguros por defecto (deshabilitada y sin credenciales).
     */
    fun toSafePublicAcademySettings(): AcademySettings = AcademySettings(
        timezone = timezone.ifBlank { "America/Lima" },
        academyName = academyName.ifBlank { "Sports Athletic Lambayeque" },
        primaryPhone = primaryPhone.trim(),
        pushConfigured = false,
        emailConfigured = false,
        maintenanceEnabled = maintenanceEnabled,
        maintenanceMessage = maintenanceMessage.ifBlank { MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE },
        maintenanceEstimatedReturn = maintenanceEstimatedReturn.trim(),
        whatsappNumber = whatsappNumber.trim(),
        whatsappInitialMessage = whatsappInitialMessage.ifBlank { MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE },
        officialContactInfo = officialContactInfo.trim(),
        sportsTopsVisibleToStudents = sportsTopsVisibleToStudents,
        sportsTopsVisibleToTeachers = sportsTopsVisibleToTeachers,
        izipayEnabled = false,
        izipayMerchantId = "",
        izipayPublicKey = "",
        izipayEndpoint = "",
        parentPortalEnabled = false
    )

    companion object {
        fun fromAcademySettings(settings: AcademySettings, sourceLabel: String = "FIRESTORE"): PublicAcademyConfig =
            PublicAcademyConfig(
                academyName = settings.academyName.trim().ifBlank { "Sports Athletic Lambayeque" },
                timezone = settings.timezone.trim().ifBlank { "America/Lima" },
                primaryPhone = settings.primaryPhone.trim(),
                maintenanceEnabled = settings.maintenanceEnabled,
                maintenanceMessage = settings.maintenanceMessage.trim().ifBlank { MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE },
                maintenanceEstimatedReturn = settings.maintenanceEstimatedReturn.trim(),
                whatsappNumber = settings.whatsappNumber.trim(),
                whatsappInitialMessage = settings.whatsappInitialMessage.trim()
                    .ifBlank { MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE },
                officialContactInfo = settings.officialContactInfo.trim(),
                sportsTopsVisibleToStudents = settings.sportsTopsVisibleToStudents,
                sportsTopsVisibleToTeachers = settings.sportsTopsVisibleToTeachers,
                sourceLabel = sourceLabel
            )
    }
}

sealed interface PublicRemoteConfigFetchResult {
    data class Success(
        val config: PublicAcademyConfig,
        val activatedFromServer: Boolean
    ) : PublicRemoteConfigFetchResult

    data class Failure(
        val errorCode: String,
        val sanitizedMessage: String
    ) : PublicRemoteConfigFetchResult
}

interface PublicRemoteConfigDataSource {
    suspend fun fetchPublicConfig(): PublicRemoteConfigFetchResult
}

object PublicRemoteConfigKeys {
    const val ACADEMY_NAME = "public_academy_name"
    const val TIMEZONE = "public_timezone"
    const val PRIMARY_PHONE = "public_primary_phone"
    const val MAINTENANCE_ENABLED = "public_maintenance_enabled"
    const val MAINTENANCE_MESSAGE = "public_maintenance_message"
    const val MAINTENANCE_ESTIMATED_RETURN = "public_maintenance_estimated_return"
    const val WHATSAPP_NUMBER = "public_whatsapp_number"
    const val WHATSAPP_INITIAL_MESSAGE = "public_whatsapp_initial_message"
    const val OFFICIAL_CONTACT_INFO = "public_official_contact_info"
    const val SPORTS_TOPS_STUDENTS = "public_sports_tops_visible_to_students"
    const val SPORTS_TOPS_TEACHERS = "public_sports_tops_visible_to_teachers"

    val ALL_KEYS: Set<String> = setOf(
        ACADEMY_NAME,
        TIMEZONE,
        PRIMARY_PHONE,
        MAINTENANCE_ENABLED,
        MAINTENANCE_MESSAGE,
        MAINTENANCE_ESTIMATED_RETURN,
        WHATSAPP_NUMBER,
        WHATSAPP_INITIAL_MESSAGE,
        OFFICIAL_CONTACT_INFO,
        SPORTS_TOPS_STUDENTS,
        SPORTS_TOPS_TEACHERS
    )

    fun defaultValuesMap(): Map<String, Any> = mapOf(
        ACADEMY_NAME to "Sports Athletic Lambayeque",
        TIMEZONE to "America/Lima",
        PRIMARY_PHONE to "",
        MAINTENANCE_ENABLED to false,
        MAINTENANCE_MESSAGE to MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE,
        MAINTENANCE_ESTIMATED_RETURN to "",
        WHATSAPP_NUMBER to "",
        WHATSAPP_INITIAL_MESSAGE to MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE,
        OFFICIAL_CONTACT_INFO to "",
        SPORTS_TOPS_STUDENTS to true,
        SPORTS_TOPS_TEACHERS to true
    )
}

class FirebasePublicRemoteConfigDataSource(
    private val remoteConfigProvider: () -> FirebaseRemoteConfig = { Firebase.remoteConfig },
    private val hasFirebaseApp: () -> Boolean = { runCatching { FirebaseApp.getInstance() }.isSuccess },
    private val minimumFetchIntervalSeconds: Long = if (BuildConfig.DEBUG) 60L else 900L
) : PublicRemoteConfigDataSource {

    override suspend fun fetchPublicConfig(): PublicRemoteConfigFetchResult {
        if (!hasFirebaseApp()) {
            return PublicRemoteConfigFetchResult.Failure(
                errorCode = "NO_FIREBASE_APP",
                sanitizedMessage = "FirebaseApp no inicializada para Remote Config."
            )
        }
        return try {
            val rc = remoteConfigProvider()
            rc.setConfigSettingsAsync(
                remoteConfigSettings {
                    minimumFetchIntervalInSeconds = minimumFetchIntervalSeconds
                }
            ).await()
            rc.setDefaultsAsync(PublicRemoteConfigKeys.defaultValuesMap()).await()
            val activated = rc.fetchAndActivate().await()
            val status = rc.info.lastFetchStatus
            if (status != FirebaseRemoteConfig.LAST_FETCH_STATUS_SUCCESS &&
                status != FirebaseRemoteConfig.LAST_FETCH_STATUS_NO_FETCH_YET
            ) {
                val failReason = when (status) {
                    FirebaseRemoteConfig.LAST_FETCH_STATUS_THROTTLED -> "REMOTE_CONFIG_THROTTLED"
                    else -> "REMOTE_CONFIG_FETCH_FAILED"
                }
                Log.w("RemoteConfig", "Remote Config fetch incomplete status=$failReason")
                return PublicRemoteConfigFetchResult.Failure(
                    errorCode = failReason,
                    sanitizedMessage = "No se pudo confirmar configuración pública remota ($failReason)."
                )
            }
            val config = PublicAcademyConfig(
                academyName = rc.getString(PublicRemoteConfigKeys.ACADEMY_NAME).trim()
                    .ifBlank { "Sports Athletic Lambayeque" },
                timezone = rc.getString(PublicRemoteConfigKeys.TIMEZONE).trim()
                    .ifBlank { "America/Lima" },
                primaryPhone = rc.getString(PublicRemoteConfigKeys.PRIMARY_PHONE).trim(),
                maintenanceEnabled = rc.getBoolean(PublicRemoteConfigKeys.MAINTENANCE_ENABLED),
                maintenanceMessage = rc.getString(PublicRemoteConfigKeys.MAINTENANCE_MESSAGE).trim()
                    .ifBlank { MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE },
                maintenanceEstimatedReturn = rc.getString(PublicRemoteConfigKeys.MAINTENANCE_ESTIMATED_RETURN).trim(),
                whatsappNumber = rc.getString(PublicRemoteConfigKeys.WHATSAPP_NUMBER).trim(),
                whatsappInitialMessage = rc.getString(PublicRemoteConfigKeys.WHATSAPP_INITIAL_MESSAGE).trim()
                    .ifBlank { MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE },
                officialContactInfo = rc.getString(PublicRemoteConfigKeys.OFFICIAL_CONTACT_INFO).trim(),
                sportsTopsVisibleToStudents = rc.getBoolean(PublicRemoteConfigKeys.SPORTS_TOPS_STUDENTS),
                sportsTopsVisibleToTeachers = rc.getBoolean(PublicRemoteConfigKeys.SPORTS_TOPS_TEACHERS),
                sourceLabel = "REMOTE_CONFIG"
            )
            PublicRemoteConfigFetchResult.Success(
                config = config,
                activatedFromServer = activated
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val safe = AuthAuditTracer.sanitizeText(e.message ?: e::class.java.simpleName, 160)
            Log.w("RemoteConfig", "Remote Config unavailable: $safe")
            PublicRemoteConfigFetchResult.Failure(
                errorCode = e::class.java.simpleName.ifBlank { "REMOTE_CONFIG_ERROR" },
                sanitizedMessage = safe
            )
        }
    }
}

enum class AppSettingsAccessFailureKind {
    UNAUTHENTICATED,
    SESSION_EXPIRED,
    UID_MISMATCH,
    EMAIL_UNVERIFIED,
    PROFILE_INACTIVE,
    APP_CHECK_REJECTED,
    PERMISSION_DENIED,
    NETWORK_UNAVAILABLE,
    CONFIGURATION_ERROR,
    UNKNOWN
}

sealed interface AppSettingsReadState {
    val isSensitiveConfigVerified: Boolean
        get() = false

    val publicConfigOrNull: PublicAcademyConfig?
        get() = null

    data object Loading : AppSettingsReadState

    data class Verified(
        val settings: AcademySettings,
        val publicConfig: PublicAcademyConfig = PublicAcademyConfig.fromAcademySettings(settings, "FIRESTORE")
    ) : AppSettingsReadState {
        override val isSensitiveConfigVerified: Boolean = true
        override val publicConfigOrNull: PublicAcademyConfig = publicConfig
    }

    data class DocumentMissing(
        val publicConfig: PublicAcademyConfig? = null,
        val remoteConfigAvailable: Boolean = false
    ) : AppSettingsReadState {
        override val publicConfigOrNull: PublicAcademyConfig? = publicConfig
    }

    data class Unavailable(
        val kind: AppSettingsAccessFailureKind,
        val userMessage: String,
        val errorCode: String,
        val appCheckStatus: String = "NOT_CHECKED",
        val authVerified: Boolean = false,
        val uidMatched: Boolean = false,
        val publicConfig: PublicAcademyConfig? = null,
        val remoteConfigAvailable: Boolean = false,
        val technicalDetail: String = ""
    ) : AppSettingsReadState {
        override val publicConfigOrNull: PublicAcademyConfig? = publicConfig
    }
}
