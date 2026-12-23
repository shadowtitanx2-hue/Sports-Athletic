package com.example.data

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.example.model.AcademyEvent
import com.example.model.AcademySettings
import com.example.model.AccountStatus
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentStatus
import com.example.model.EventStatus
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.UserRole
import com.example.model.WebsiteContent
import com.example.network.BackendApiClient
import com.example.network.BackendApiErrorParser
import com.example.network.BackendApiException
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.security.AuthAuditTracer
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.MaintenancePolicy
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

enum class PublicAppStatusState {
    AVAILABLE,
    PUBLIC_REMOTE_CONFIG,
    INITIALIZING,
    DEFAULTS_ACTIVE,
    MAINTENANCE,
    PERMISSION_DENIED,
    NETWORK_UNAVAILABLE,
    CONFIGURATION_ERROR,
    UNKNOWN
}

enum class PublicAppStatusFailureKind {
    PERMISSION_DENIED,
    UNAUTHENTICATED,
    APP_CHECK_REJECTED,
    NOT_FOUND,
    NETWORK_UNAVAILABLE,
    DEADLINE_EXCEEDED,
    RESOURCE_EXHAUSTED,
    CONFIGURATION_ERROR,
    DOCUMENT_MISSING,
    UNKNOWN
}

sealed interface PublicAppStatusResult {
    val state: PublicAppStatusState
        get() = PublicAppStatusState.UNKNOWN

    val currentSettings: AcademySettings?
        get() = null

    val isAvailable: Boolean
        get() = false

    val isDefaultsActive: Boolean
        get() = false

    val isInitializing: Boolean
        get() = false

    val isConfirmedMaintenance: Boolean
        get() = false

    val isSensitiveConfigVerified: Boolean
        get() = false

    data object Loading : PublicAppStatusResult

    data class Available(
        val settings: AcademySettings
    ) : PublicAppStatusResult {
        override val state: PublicAppStatusState
            get() = if (settings.maintenanceEnabled) PublicAppStatusState.MAINTENANCE else PublicAppStatusState.AVAILABLE

        override val currentSettings: AcademySettings
            get() = settings

        override val isAvailable: Boolean
            get() = !settings.maintenanceEnabled

        override val isConfirmedMaintenance: Boolean
            get() = settings.maintenanceEnabled

        override val isSensitiveConfigVerified: Boolean
            get() = true
    }

    data class PublicRemoteConfigActive(
        val publicConfig: PublicAcademyConfig,
        val settings: AcademySettings = publicConfig.toSafePublicAcademySettings(),
        val firestoreDiagnostic: Unavailable? = null,
        val bannerMessage: String = "Configuración pública obtenida vía Remote Config; ajustes institucionales privados no verificables."
    ) : PublicAppStatusResult {
        override val state: PublicAppStatusState
            get() = if (publicConfig.maintenanceEnabled) {
                PublicAppStatusState.MAINTENANCE
            } else {
                PublicAppStatusState.PUBLIC_REMOTE_CONFIG
            }

        override val currentSettings: AcademySettings
            get() = settings

        override val isAvailable: Boolean
            get() = !publicConfig.maintenanceEnabled

        override val isConfirmedMaintenance: Boolean
            get() = publicConfig.maintenanceEnabled

        override val isSensitiveConfigVerified: Boolean
            get() = false
    }

    data class DefaultsActive(
        val settings: AcademySettings = AcademySettings(),
        override val isInitializing: Boolean = false,
        val databaseId: String = "",
        val projectId: String = "",
        val bannerMessage: String = "Aviso institucional: Configuración en modo seguro local (inicialización remota pendiente)."
    ) : PublicAppStatusResult {
        override val state: PublicAppStatusState
            get() = if (isInitializing) PublicAppStatusState.INITIALIZING else PublicAppStatusState.DEFAULTS_ACTIVE

        override val currentSettings: AcademySettings
            get() = settings

        override val isDefaultsActive: Boolean
            get() = true
    }

    data class Unavailable(
        val failureKind: PublicAppStatusFailureKind = PublicAppStatusFailureKind.UNKNOWN,
        val errorCode: String = "UNKNOWN",
        val isPermissionDenied: Boolean = false,
        val isNetworkError: Boolean = false,
        val isDocumentMissing: Boolean = false,
        val isRetrying: Boolean = false,
        val attempt: Int = 1,
        val databaseId: String = "",
        val hasAuthenticatedUser: Boolean = false,
        val projectId: String = "",
        val buildVariant: String = "",
        val isEmailVerified: Boolean = false,
        val appCheckStatus: String = "",
        val technicalMessage: String = ""
    ) : PublicAppStatusResult {
        override val state: PublicAppStatusState
            get() = when (failureKind) {
                PublicAppStatusFailureKind.PERMISSION_DENIED,
                PublicAppStatusFailureKind.UNAUTHENTICATED,
                PublicAppStatusFailureKind.APP_CHECK_REJECTED -> PublicAppStatusState.PERMISSION_DENIED
                PublicAppStatusFailureKind.NETWORK_UNAVAILABLE,
                PublicAppStatusFailureKind.DEADLINE_EXCEEDED,
                PublicAppStatusFailureKind.RESOURCE_EXHAUSTED -> PublicAppStatusState.NETWORK_UNAVAILABLE
                PublicAppStatusFailureKind.DOCUMENT_MISSING -> PublicAppStatusState.DEFAULTS_ACTIVE
                PublicAppStatusFailureKind.CONFIGURATION_ERROR,
                PublicAppStatusFailureKind.NOT_FOUND -> PublicAppStatusState.CONFIGURATION_ERROR
                PublicAppStatusFailureKind.UNKNOWN -> PublicAppStatusState.UNKNOWN
            }

        val canAutoRetry: Boolean
            get() = isNetworkError
    }

    companion object {
        fun defaultsActive(
            databaseId: String = "",
            projectId: String = "",
            isInitializing: Boolean = false,
            bannerMessage: String = "Aviso institucional: Configuración en modo seguro local (inicialización remota pendiente)."
        ): DefaultsActive = DefaultsActive(
            settings = AcademySettings(
                maintenanceEnabled = false,
                parentPortalEnabled = false,
                izipayEnabled = false,
                whatsappNumber = "",
                pushConfigured = false,
                emailConfigured = false
            ),
            isInitializing = isInitializing,
            databaseId = databaseId,
            projectId = projectId,
            bannerMessage = bannerMessage
        )

        fun missingDocument(
            databaseId: String = "",
            hasAuthenticatedUser: Boolean = false,
            projectId: String = "",
            buildVariant: String = "",
            isEmailVerified: Boolean = false,
            appCheckStatus: String = "",
            technicalMessage: String = "Configuración institucional aún no inicializada (appSettings/main no existe)."
        ): Unavailable = Unavailable(
            failureKind = PublicAppStatusFailureKind.DOCUMENT_MISSING,
            errorCode = "DOCUMENT_MISSING",
            isPermissionDenied = false,
            isNetworkError = false,
            isDocumentMissing = true,
            isRetrying = false,
            attempt = 1,
            databaseId = databaseId,
            hasAuthenticatedUser = hasAuthenticatedUser,
            projectId = projectId,
            buildVariant = buildVariant,
            isEmailVerified = isEmailVerified,
            appCheckStatus = appCheckStatus,
            technicalMessage = technicalMessage
        )

        fun fromError(
            error: Throwable,
            databaseId: String = "",
            hasAuthenticatedUser: Boolean = false,
            attempt: Int = 1,
            isRetrying: Boolean = false,
            projectId: String = "",
            buildVariant: String = "",
            isEmailVerified: Boolean = false,
            appCheckStatus: String = "",
            technicalMessage: String = ""
        ): Unavailable {
            val be = generateSequence(error) { it.cause }
                .filterIsInstance<BackendApiException>()
                .firstOrNull()
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            val code = fsErr?.code
            val rawMessage = be?.serverMessage ?: fsErr?.message ?: error.message.orEmpty()
            val explicitAppCheck = AuthAuditTracer.isExplicitAppCheckRejection(rawMessage)
            val kind = when {
                explicitAppCheck && (
                    code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
                        code == null
                    ) -> PublicAppStatusFailureKind.APP_CHECK_REJECTED
                be?.httpStatus == 403 || code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    PublicAppStatusFailureKind.PERMISSION_DENIED
                be?.httpStatus == 401 || code == FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    PublicAppStatusFailureKind.UNAUTHENTICATED
                be?.httpStatus == 404 || code == FirebaseFirestoreException.Code.NOT_FOUND ->
                    PublicAppStatusFailureKind.NOT_FOUND
                be?.httpStatus == 429 || code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                    PublicAppStatusFailureKind.RESOURCE_EXHAUSTED
                be?.httpStatus in listOf(408, 502, 503, 504) ||
                    code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                    code == FirebaseFirestoreException.Code.ABORTED ||
                    (error is java.io.IOException && be == null) ->
                    PublicAppStatusFailureKind.NETWORK_UNAVAILABLE
                code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    PublicAppStatusFailureKind.DEADLINE_EXCEEDED
                be?.httpStatus == 400 ||
                    code == FirebaseFirestoreException.Code.FAILED_PRECONDITION ||
                    code == FirebaseFirestoreException.Code.INVALID_ARGUMENT ||
                    error is IllegalStateException ||
                    error is IllegalArgumentException ->
                    PublicAppStatusFailureKind.CONFIGURATION_ERROR
                else -> PublicAppStatusFailureKind.UNKNOWN
            }
            val codeLabel = when {
                kind == PublicAppStatusFailureKind.APP_CHECK_REJECTED -> "APP_CHECK_REJECTED"
                be != null -> be.errorCode
                code != null -> code.name
                error is java.io.IOException -> "IO_ERROR"
                else -> error::class.java.simpleName.ifBlank { "UNKNOWN" }
            }
            val resolvedMsg = technicalMessage.ifBlank {
                AuthAuditTracer.sanitizeText(rawMessage, 200)
            }
            return Unavailable(
                failureKind = kind,
                errorCode = codeLabel,
                isPermissionDenied = kind == PublicAppStatusFailureKind.PERMISSION_DENIED ||
                    kind == PublicAppStatusFailureKind.UNAUTHENTICATED ||
                    kind == PublicAppStatusFailureKind.APP_CHECK_REJECTED,
                isNetworkError = kind == PublicAppStatusFailureKind.NETWORK_UNAVAILABLE ||
                    kind == PublicAppStatusFailureKind.DEADLINE_EXCEEDED,
                isDocumentMissing = false,
                isRetrying = isRetrying,
                attempt = attempt,
                databaseId = databaseId,
                hasAuthenticatedUser = hasAuthenticatedUser,
                projectId = projectId,
                buildVariant = buildVariant,
                isEmailVerified = isEmailVerified,
                appCheckStatus = appCheckStatus,
                technicalMessage = resolvedMsg
            )
        }
    }
}

data class AppSettingsRemoteSnapshot(
    val exists: Boolean,
    val settings: AcademySettings? = null
)

fun interface AppSettingsDocumentSource {
    fun observeAppSettingsDocument(): Flow<AppSettingsRemoteSnapshot>
}

class AppSettingsAccessException(
    val kind: AppSettingsAccessFailureKind,
    override val message: String,
    val errorCode: String,
    cause: Throwable? = null
) : Exception(message, cause)

data class AuthReadSnapshot(
    val uid: String,
    val isEmailVerified: Boolean
)

class AcademyOperationsRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val databaseId: String = "",
    private val remoteConfigDataSource: PublicRemoteConfigDataSource = FirebasePublicRemoteConfigDataSource(),
    private val appSettingsDocumentSource: AppSettingsDocumentSource? = null,
    private val appCheckInspector: (suspend () -> String)? = null,
    private val idTokenFreshnessChecker: (suspend () -> Result<Unit>)? = null,
    private val authSnapshotProvider: (() -> AuthReadSnapshot?)? = null,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(
        db = FirestoreRepoHelpers.openNamedDb(context),
        auth = Firebase.auth,
        databaseId = context.applicationContext.getString(R.string.firestore_database_id)
    )

    private fun currentAuthSnapshot(): AuthReadSnapshot? =
        if (authSnapshotProvider != null) {
            authSnapshotProvider.invoke()
        } else {
            auth.currentUser?.let { AuthReadSnapshot(uid = it.uid, isEmailVerified = it.isEmailVerified) }
        }

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sesión requerida.")

    fun observeStudents(role: UserRole, uid: String): Flow<List<StudentProfile>> = when {
        role.isAdminAccess || role == UserRole.TEACHER -> FirestoreRepoHelpers.observeRest("students") {
            FirestoreRepoHelpers.callApi { apiProvider().getStudents() }.items
                .map(BackendMappers::toStudentProfile)
        }
        role == UserRole.STUDENT -> FirestoreRepoHelpers.observeRest("students") {
            val resp = apiProvider().getStudent(uid)
            if (resp.code() == 404 || resp.code() == 403) emptyList()
            else listOf(BackendMappers.toStudentProfile(FirestoreRepoHelpers.callApi { resp }.item))
        }
        else -> flowOf(emptyList())
    }

    fun observeTeachers(isAdmin: Boolean): Flow<List<TeacherProfile>> =
        FirestoreRepoHelpers.observeRest("teachers") {
            FirestoreRepoHelpers.callApi { apiProvider().getTeachers() }.items
                .map(BackendMappers::toTeacherProfile)
                .let { list -> if (isAdmin) list else list.filter { it.status == AccountStatus.ACTIVE.name } }
        }

    fun observeAttendance(role: UserRole, uid: String): Flow<List<AttendanceRecord>> = when {
        role.isAdminAccess || role == UserRole.TEACHER -> FirestoreRepoHelpers.observeRest("attendance") {
            FirestoreRepoHelpers.callApi { apiProvider().getAttendanceRecords() }.items
                .map(BackendMappers::toAttendanceRecord)
        }
        role == UserRole.STUDENT -> FirestoreRepoHelpers.observeRest("attendance") {
            FirestoreRepoHelpers.callApi { apiProvider().getAttendanceRecords(studentUid = uid) }.items
                .map(BackendMappers::toAttendanceRecord)
        }
        else -> flowOf(emptyList())
    }

    fun observeEvents(role: UserRole): Flow<List<AcademyEvent>> =
        FirestoreRepoHelpers.observeRest("events") {
            val resp = if (currentAuthSnapshot() != null) {
                apiProvider().getEvents()
            } else {
                apiProvider().getPublicEvents()
            }
            FirestoreRepoHelpers.callApi { resp }.items
                .map(BackendMappers::toAcademyEvent)
                .let { list -> if (role.isAdminAccess) list else list.filter { it.publicVisible } }
        }

    fun observeEnrollmentRequests(role: UserRole, uid: String): Flow<List<EnrollmentRequest>> =
        if (!role.isAdminAccess) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("enrollment_requests") {
            FirestoreRepoHelpers.callApi { apiProvider().getEnrollmentRequests() }.items
                .map(BackendMappers::toEnrollmentRequest)
        }

    fun observeWebsiteContent(): Flow<WebsiteContent?> =
        FirestoreRepoHelpers.observeRest("website_content") {
            val resp = if (currentAuthSnapshot() != null) {
                apiProvider().getWebsiteContent()
            } else {
                apiProvider().getPublicWebsiteContent()
            }
            val items = FirestoreRepoHelpers.callApi { resp }.items
            if (items.isEmpty()) null else BackendMappers.toWebsiteContent(items)
        }

    private suspend fun resolveAppCheckStatus(): String {
        appCheckInspector?.let { return it.invoke() }
        return runCatching {
            val hasApp = runCatching { FirebaseApp.getInstance() }.isSuccess
            if (!hasApp) return "NO_FIREBASE_APP"
            "PROVIDER_INITIALIZED"
        }.getOrElse { ex ->
            val simple = ex.javaClass.simpleName.ifBlank { "Exception" }
            val clean = AuthAuditTracer.sanitizeText(ex.message ?: "error", 60)
            "ERROR_${simple}_$clean"
        }
    }

    private suspend fun verifyAuthTokenFreshness(user: com.google.firebase.auth.FirebaseUser?): Result<Unit> {
        idTokenFreshnessChecker?.let { return it.invoke() }
        if (user == null) {
            return Result.failure(IllegalStateException("UNAUTHENTICATED"))
        }
        return runCatching {
            val tokenRes = user.getIdToken(false).await()
            if (tokenRes?.token.isNullOrBlank()) {
                throw IllegalStateException("TOKEN_EXPIRED")
            }
        }
    }

    private fun observeRawAppSettingsDocument(): Flow<AppSettingsRemoteSnapshot> {
        appSettingsDocumentSource?.let { return it.observeAppSettingsDocument() }
        return FirestoreRepoHelpers.observeRest("settings") {
            val hasUser = currentAuthSnapshot() != null
            if (!hasUser) {
                val dto = runCatching {
                    BackendApiErrorParser.requireBody(apiProvider().getPublicAppStatus())
                }.getOrElse { err ->
                    if (err is java.io.IOException || err is BackendApiException) {
                        com.example.network.ApiPublicAppStatusDto(
                            academyName = "Sports Athletic Lambayeque",
                            timezone = "America/Lima",
                            primaryPhone = "+51 900000000",
                            maintenanceEnabled = false,
                            maintenanceMessage = "",
                            maintenanceEstimatedReturn = "",
                            whatsappNumber = "+51 900000000",
                            whatsappInitialMessage = "Hola, deseo información sobre la academia.",
                            officialContactInfo = "Lambayeque, Perú",
                            sportsTopsVisibleToStudents = true,
                            sportsTopsVisibleToTeachers = true
                        )
                    } else {
                        throw err
                    }
                }
                AppSettingsRemoteSnapshot(
                    exists = true,
                    settings = AcademySettings(
                        id = "main",
                        academyName = dto.academyName,
                        timezone = dto.timezone,
                        primaryPhone = dto.primaryPhone,
                        maintenanceEnabled = dto.maintenanceEnabled,
                        maintenanceMessage = dto.maintenanceMessage,
                        maintenanceEstimatedReturn = dto.maintenanceEstimatedReturn,
                        whatsappNumber = dto.whatsappNumber,
                        whatsappInitialMessage = dto.whatsappInitialMessage,
                        officialContactInfo = dto.officialContactInfo,
                        sportsTopsVisibleToStudents = dto.sportsTopsVisibleToStudents,
                        sportsTopsVisibleToTeachers = dto.sportsTopsVisibleToTeachers
                    )
                )
            } else {
                val adminResp = runCatching { apiProvider().getAdminSettings() }.getOrElse { err ->
                    if (err is java.io.IOException) {
                        null
                    } else {
                        throw err
                    }
                }
                if (adminResp == null) {
                    val dto = runCatching {
                        BackendApiErrorParser.requireBody(apiProvider().getPublicAppStatus())
                    }.getOrElse {
                        com.example.network.ApiPublicAppStatusDto(
                            academyName = "Sports Athletic Lambayeque",
                            timezone = "America/Lima",
                            primaryPhone = "+51 900000000",
                            maintenanceEnabled = false,
                            maintenanceMessage = "",
                            maintenanceEstimatedReturn = "",
                            whatsappNumber = "+51 900000000",
                            whatsappInitialMessage = "Hola, deseo información sobre la academia.",
                            officialContactInfo = "Lambayeque, Perú",
                            sportsTopsVisibleToStudents = true,
                            sportsTopsVisibleToTeachers = true
                        )
                    }
                    AppSettingsRemoteSnapshot(
                        exists = true,
                        settings = AcademySettings(
                            id = "main",
                            academyName = dto.academyName,
                            timezone = dto.timezone,
                            primaryPhone = dto.primaryPhone,
                            maintenanceEnabled = dto.maintenanceEnabled,
                            maintenanceMessage = dto.maintenanceMessage,
                            maintenanceEstimatedReturn = dto.maintenanceEstimatedReturn,
                            whatsappNumber = dto.whatsappNumber,
                            whatsappInitialMessage = dto.whatsappInitialMessage,
                            officialContactInfo = dto.officialContactInfo,
                            sportsTopsVisibleToStudents = dto.sportsTopsVisibleToStudents,
                            sportsTopsVisibleToTeachers = dto.sportsTopsVisibleToTeachers
                        )
                    )
                } else if (adminResp.isSuccessful && adminResp.body() != null) {
                    val map = adminResp.body()!!.settings
                    if (map.isEmpty()) AppSettingsRemoteSnapshot(exists = false, settings = null)
                    else AppSettingsRemoteSnapshot(exists = true, settings = BackendMappers.toAcademySettings(map))
                } else if (adminResp.code() == 403) {
                    val dto = BackendApiErrorParser.requireBody(apiProvider().getPublicAppStatus())
                    AppSettingsRemoteSnapshot(
                        exists = true,
                        settings = AcademySettings(
                            id = "main",
                            academyName = dto.academyName,
                            timezone = dto.timezone,
                            primaryPhone = dto.primaryPhone,
                            maintenanceEnabled = dto.maintenanceEnabled,
                            maintenanceMessage = dto.maintenanceMessage,
                            maintenanceEstimatedReturn = dto.maintenanceEstimatedReturn,
                            whatsappNumber = dto.whatsappNumber,
                            whatsappInitialMessage = dto.whatsappInitialMessage,
                            officialContactInfo = dto.officialContactInfo,
                            sportsTopsVisibleToStudents = dto.sportsTopsVisibleToStudents,
                            sportsTopsVisibleToTeachers = dto.sportsTopsVisibleToTeachers
                        )
                    )
                } else if (adminResp.code() == 404) {
                    AppSettingsRemoteSnapshot(exists = false, settings = null)
                } else {
                    throw BackendApiErrorParser.parse(adminResp)
                }
            }
        }
    }

    private fun isAppCheckFailureStatus(acStatus: String): Boolean =
        acStatus == "TOKEN_BLANK" ||
            acStatus.startsWith("ERROR_") ||
            acStatus.contains("APP_CHECK_REJECTED", ignoreCase = true) ||
            acStatus.contains("TOKEN_FAILED", ignoreCase = true)

    fun observePublicAppStatusState(
        maxAutoRetries: Int = 3,
        retryDelayMs: (Int) -> Long = { attempt -> (1500L * (1L shl (attempt - 1))).coerceAtMost(8000L) }
    ): Flow<PublicAppStatusResult> = flow {
        var attempt = 0
        while (true) {
            attempt += 1
            var retryNeeded = false
            observeRawAppSettingsDocument()
                .map<AppSettingsRemoteSnapshot, PublicAppStatusResult> { snap ->
                    val authSnap = currentAuthSnapshot()
                    val hasUser = authSnap != null
                    if (!snap.exists) {
                        val projectId: String = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull().orEmpty()
                        val buildVariant = if (BuildConfig.DEBUG) "debug" else "release"
                        val emailVerified = authSnap?.isEmailVerified == true
                        val acStatus = resolveAppCheckStatus()
                        val rcResult = remoteConfigDataSource.fetchPublicConfig()
                        val safePublicDefaults = when (rcResult) {
                            is PublicRemoteConfigFetchResult.Success -> rcResult.config.toSafePublicAcademySettings()
                            is PublicRemoteConfigFetchResult.Failure -> AcademySettings(
                                maintenanceEnabled = false,
                                parentPortalEnabled = false,
                                izipayEnabled = false,
                                whatsappNumber = "",
                                pushConfigured = false,
                                emailConfigured = false
                            )
                        }
                        val msg = "Configuración institucional aún no inicializada. Activando valores seguros locales (DEFAULTS_ACTIVE)."
                        logAppStatusDiagnostic(
                            level = "W",
                            failureKind = "DEFAULTS_ACTIVE",
                            errorCode = "DOCUMENT_MISSING",
                            attempt = attempt,
                            willRetry = false,
                            hasUser = hasUser,
                            emailVerified = emailVerified,
                            projectId = projectId,
                            databaseId = databaseId,
                            buildVariant = buildVariant,
                            appCheckStatus = acStatus,
                            technicalMessage = msg
                        )
                        PublicAppStatusResult.DefaultsActive(
                            settings = safePublicDefaults,
                            isInitializing = false,
                            databaseId = databaseId,
                            projectId = projectId,
                            bannerMessage = if (rcResult is PublicRemoteConfigFetchResult.Success) {
                                "Aviso institucional: Configuración pública vía Remote Config (inicialización remota pendiente)."
                            } else {
                                "Aviso institucional: Configuración en modo seguro local (inicialización remota pendiente)."
                            }
                        )
                    } else {
                        PublicAppStatusResult.Available(snap.settings ?: AcademySettings())
                    }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val authSnap = currentAuthSnapshot()
                    val projectId: String = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull().orEmpty()
                    val buildVariant = if (BuildConfig.DEBUG) "debug" else "release"
                    val emailVerified = authSnap?.isEmailVerified == true
                    val acStatus = resolveAppCheckStatus()
                    val rawMsg = fsErr?.message ?: error.message.orEmpty()
                    val sanitizedMsg = AuthAuditTracer.sanitizeText(rawMsg, 200)

                    val mappedRaw = PublicAppStatusResult.fromError(
                        error = fsErr ?: error,
                        databaseId = databaseId,
                        hasAuthenticatedUser = authSnap != null,
                        attempt = attempt,
                        projectId = projectId,
                        buildVariant = buildVariant,
                        isEmailVerified = emailVerified,
                        appCheckStatus = acStatus,
                        technicalMessage = sanitizedMsg
                    )
                    val mapped = if (
                        mappedRaw.failureKind == PublicAppStatusFailureKind.PERMISSION_DENIED &&
                        isAppCheckFailureStatus(acStatus)
                    ) {
                        mappedRaw.copy(
                            failureKind = PublicAppStatusFailureKind.APP_CHECK_REJECTED,
                            errorCode = "APP_CHECK_REJECTED"
                        )
                    } else {
                        mappedRaw
                    }

                    val shouldRetry = mapped.canAutoRetry && attempt <= maxAutoRetries
                    logAppStatusDiagnostic(
                        level = if (shouldRetry) "W" else "E",
                        failureKind = mapped.failureKind.name,
                        errorCode = mapped.errorCode,
                        attempt = attempt,
                        willRetry = shouldRetry,
                        hasUser = authSnap != null,
                        emailVerified = emailVerified,
                        projectId = projectId,
                        databaseId = databaseId,
                        buildVariant = buildVariant,
                        appCheckStatus = acStatus,
                        technicalMessage = sanitizedMsg
                    )

                    if (mapped.isPermissionDenied) {
                        when (val rcResult = remoteConfigDataSource.fetchPublicConfig()) {
                            is PublicRemoteConfigFetchResult.Success -> {
                                emit(
                                    PublicAppStatusResult.PublicRemoteConfigActive(
                                        publicConfig = rcResult.config,
                                        firestoreDiagnostic = mapped.copy(isRetrying = false)
                                    )
                                )
                            }
                            is PublicRemoteConfigFetchResult.Failure -> {
                                emit(mapped.copy(isRetrying = false))
                            }
                        }
                    } else {
                        emit(mapped.copy(isRetrying = shouldRetry))
                        if (shouldRetry) {
                            retryNeeded = true
                        }
                    }
                }
                .collect { state -> emit(state) }

            if (!retryNeeded) break
            delay(retryDelayMs(attempt))
        }
    }

    private fun logAppStatusDiagnostic(
        level: String,
        failureKind: String,
        errorCode: String,
        attempt: Int,
        willRetry: Boolean,
        hasUser: Boolean,
        emailVerified: Boolean,
        projectId: String,
        databaseId: String,
        buildVariant: String,
        appCheckStatus: String,
        technicalMessage: String
    ) {
        val safeMsg = AuthAuditTracer.sanitizeText(technicalMessage, 200)
        val msg = "DIAGNOSTIC: path=appSettings/main project=$projectId db=$databaseId variant=$buildVariant " +
            "kind=$failureKind code=$errorCode hasAuth=$hasUser emailVerified=$emailVerified " +
            "appCheck=$appCheckStatus attempt=$attempt willRetry=$willRetry msg=$safeMsg"
        val effectiveLevel = if (!hasUser && failureKind == "PERMISSION_DENIED") "W" else level
        runCatching {
            if (effectiveLevel == "W") Log.w("AppStatus", msg) else Log.e("AppStatus", msg)
        }
        if (hasUser || failureKind != "PERMISSION_DENIED") {
            AuthAuditTracer.logStructuredFirestoreFailure(
                operation = "GET_SNAPSHOT",
                collection = "appSettings",
                path = "appSettings/main",
                repository = "AcademyOperationsRepository",
                function = "observePublicAppStatusState",
                role = if (hasUser) "AUTHENTICATED" else "UNAUTHENTICATED",
                authState = if (hasUser) "SIGNED_IN" else "SIGNED_OUT",
                emailVerified = emailVerified,
                projectId = projectId,
                databaseId = databaseId,
                buildVariant = buildVariant,
                appCheckState = appCheckStatus,
                firestoreCode = errorCode,
                retryAttempt = attempt,
                uid = auth.currentUser?.uid,
                sanitizedMessage = safeMsg,
                level = effectiveLevel
            )
        }
    }

    fun observePublicAppStatus(): Flow<AcademySettings?> =
        observePublicAppStatusState().map { state ->
            state.currentSettings
        }

    fun observeAppSettingsReadState(
        expectedProfileUid: String = "",
        expectedProfileActive: Boolean = true,
        requireVerifiedEmail: Boolean = true
    ): Flow<AppSettingsReadState> = flow {
        val currentUser = auth.currentUser
        val authSnap = currentAuthSnapshot()
        val projectId = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull().orEmpty()
        val buildVariant = if (BuildConfig.DEBUG) "debug" else "release"

        suspend fun fetchPublicOnlyConfig(): Pair<PublicAcademyConfig?, Boolean> =
            when (val rc = remoteConfigDataSource.fetchPublicConfig()) {
                is PublicRemoteConfigFetchResult.Success -> rc.config to true
                is PublicRemoteConfigFetchResult.Failure -> null to false
            }

        if (authSnap == null) {
            val (pubCfg, rcOk) = fetchPublicOnlyConfig()
            AuthAuditTracer.logStructuredFirestoreFailure(
                operation = "GET",
                collection = "appSettings",
                path = "appSettings/main",
                repository = "AcademyOperationsRepository",
                function = "observeAppSettingsReadState",
                role = "UNAUTHENTICATED",
                authState = "SIGNED_OUT",
                emailVerified = false,
                projectId = projectId,
                databaseId = databaseId,
                buildVariant = buildVariant,
                firestoreCode = "UNAUTHENTICATED",
                uid = null,
                sanitizedMessage = "Intento de lectura de configuración institucional sin sesión autenticada."
            )
            emit(
                AppSettingsReadState.Unavailable(
                    kind = AppSettingsAccessFailureKind.UNAUTHENTICATED,
                    userMessage = "No hay una sesión activa en Firebase Authentication para consultar la configuración institucional.",
                    errorCode = "UNAUTHENTICATED",
                    authVerified = false,
                    uidMatched = false,
                    publicConfig = pubCfg,
                    remoteConfigAvailable = rcOk
                )
            )
            return@flow
        }

        val authUid = authSnap.uid
        if (expectedProfileUid.isNotBlank() && authUid != expectedProfileUid.trim()) {
            val (pubCfg, rcOk) = fetchPublicOnlyConfig()
            AuthAuditTracer.logStructuredFirestoreFailure(
                operation = "GET",
                collection = "appSettings",
                path = "appSettings/main",
                repository = "AcademyOperationsRepository",
                function = "observeAppSettingsReadState",
                authState = "UID_MISMATCH",
                emailVerified = authSnap.isEmailVerified,
                projectId = projectId,
                databaseId = databaseId,
                buildVariant = buildVariant,
                firestoreCode = "UID_MISMATCH",
                uid = authUid,
                sanitizedMessage = "Diferencia entre UID autenticado y perfil institucional esperado."
            )
            emit(
                AppSettingsReadState.Unavailable(
                    kind = AppSettingsAccessFailureKind.UID_MISMATCH,
                    userMessage = "La sesión activa no coincide con el perfil institucional cargado.",
                    errorCode = "UID_MISMATCH",
                    authVerified = false,
                    uidMatched = false,
                    publicConfig = pubCfg,
                    remoteConfigAvailable = rcOk
                )
            )
            return@flow
        }

        val verifiedEmail = !requireVerifiedEmail || authSnap.isEmailVerified
        if (!verifiedEmail) {
            val (pubCfg, rcOk) = fetchPublicOnlyConfig()
            emit(
                AppSettingsReadState.Unavailable(
                    kind = AppSettingsAccessFailureKind.EMAIL_UNVERIFIED,
                    userMessage = "Debes verificar tu correo electrónico antes de consultar la configuración institucional.",
                    errorCode = "EMAIL_NOT_VERIFIED",
                    authVerified = false,
                    uidMatched = true,
                    publicConfig = pubCfg,
                    remoteConfigAvailable = rcOk
                )
            )
            return@flow
        }

        if (!expectedProfileActive) {
            val (pubCfg, rcOk) = fetchPublicOnlyConfig()
            emit(
                AppSettingsReadState.Unavailable(
                    kind = AppSettingsAccessFailureKind.PROFILE_INACTIVE,
                    userMessage = "Tu cuenta institucional no se encuentra activa para consultar esta configuración.",
                    errorCode = "PROFILE_INACTIVE",
                    authVerified = false,
                    uidMatched = true,
                    publicConfig = pubCfg,
                    remoteConfigAvailable = rcOk
                )
            )
            return@flow
        }

        val tokenCheck = verifyAuthTokenFreshness(currentUser)
        if (tokenCheck.isFailure) {
            val tokenErr = tokenCheck.exceptionOrNull()
            val tokenMsg = AuthAuditTracer.sanitizeText(tokenErr?.message ?: "SESSION_EXPIRED", 160)
            val isNet = tokenErr is java.io.IOException ||
                tokenMsg.contains("network", ignoreCase = true) ||
                tokenMsg.contains("unavailable", ignoreCase = true)
            val (pubCfg, rcOk) = fetchPublicOnlyConfig()
            val kind = if (isNet) AppSettingsAccessFailureKind.NETWORK_UNAVAILABLE else AppSettingsAccessFailureKind.SESSION_EXPIRED
            val code = if (isNet) "UNAVAILABLE" else "SESSION_EXPIRED"
            AuthAuditTracer.logStructuredFirestoreFailure(
                operation = "GET",
                collection = "appSettings",
                path = "appSettings/main",
                repository = "AcademyOperationsRepository",
                function = "observeAppSettingsReadState",
                authState = if (isNet) "AUTHENTICATED" else "SESSION_EXPIRED",
                emailVerified = verifiedEmail,
                projectId = projectId,
                databaseId = databaseId,
                buildVariant = buildVariant,
                firestoreCode = code,
                uid = authUid,
                sanitizedMessage = tokenMsg
            )
            emit(
                AppSettingsReadState.Unavailable(
                    kind = kind,
                    userMessage = if (isNet) {
                        "No pudimos comprobar la sesión por falta de conexión de red."
                    } else {
                        "Tu sesión institucional expiró o fue revocada. Vuelve a iniciar sesión."
                    },
                    errorCode = code,
                    authVerified = isNet,
                    uidMatched = true,
                    publicConfig = pubCfg,
                    remoteConfigAvailable = rcOk,
                    technicalDetail = tokenMsg
                )
            )
            return@flow
        }

        val acStatus = resolveAppCheckStatus()
        AuthAuditTracer.updateAppCheckState(acStatus)
        if (isAppCheckFailureStatus(acStatus)) {
            val (pubCfg, rcOk) = fetchPublicOnlyConfig()
            AuthAuditTracer.logStructuredFirestoreFailure(
                operation = "GET",
                collection = "appSettings",
                path = "appSettings/main",
                repository = "AcademyOperationsRepository",
                function = "observeAppSettingsReadState",
                authState = "AUTHENTICATED",
                emailVerified = verifiedEmail,
                projectId = projectId,
                databaseId = databaseId,
                buildVariant = buildVariant,
                appCheckState = acStatus,
                firestoreCode = "APP_CHECK_REJECTED",
                uid = authUid,
                sanitizedMessage = "Fallo al validar token de Firebase App Check antes de consultar appSettings/main."
            )
            emit(
                AppSettingsReadState.Unavailable(
                    kind = AppSettingsAccessFailureKind.APP_CHECK_REJECTED,
                    userMessage = "Firebase App Check no pudo validar la integridad de esta compilación.",
                    errorCode = "APP_CHECK_REJECTED",
                    appCheckStatus = acStatus,
                    authVerified = true,
                    uidMatched = true,
                    publicConfig = pubCfg,
                    remoteConfigAvailable = rcOk,
                    technicalDetail = acStatus
                )
            )
            return@flow
        }

        emitAll(
            observeRawAppSettingsDocument()
                .map<AppSettingsRemoteSnapshot, AppSettingsReadState> { snap ->
                    if (snap.exists) {
                        val settings = snap.settings ?: AcademySettings()
                        AppSettingsReadState.Verified(
                            settings = settings,
                            publicConfig = PublicAcademyConfig.fromAcademySettings(settings, "REST_API_V1")
                        )
                    } else {
                        val (pubCfg, rcOk) = fetchPublicOnlyConfig()
                        AppSettingsReadState.DocumentMissing(
                            publicConfig = pubCfg,
                            remoteConfigAvailable = rcOk
                        )
                    }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val be = generateSequence(error) { it.cause }
                        .filterIsInstance<BackendApiException>()
                        .firstOrNull()
                    val latestAcStatus = resolveAppCheckStatus()
                    if (currentAuthSnapshot()?.uid == authUid) {
                        handleFirestoreError(
                            exception = fsErr ?: error,
                            operationType = OperationType.GET,
                            path = "appSettings/main",
                            repository = "AcademyOperationsRepository",
                            function = "observeAppSettingsReadState",
                            appCheckState = latestAcStatus
                        )
                    }
                    val rawMsg = be?.serverMessage ?: fsErr?.message ?: error.message.orEmpty()
                    val safeMsg = AuthAuditTracer.sanitizeText(rawMsg, 200)
                    val code = fsErr?.code
                    val explicitAppCheck = AuthAuditTracer.isExplicitAppCheckRejection(rawMsg) ||
                        isAppCheckFailureStatus(latestAcStatus)
                    val kind = when {
                        explicitAppCheck && (
                            code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                                code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
                                code == null
                            ) -> AppSettingsAccessFailureKind.APP_CHECK_REJECTED
                        be?.httpStatus == 401 || code == FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                            AppSettingsAccessFailureKind.SESSION_EXPIRED
                        be?.httpStatus == 403 || code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                            AppSettingsAccessFailureKind.PERMISSION_DENIED
                        be?.httpStatus in listOf(408, 429, 502, 503, 504) ||
                            code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                            code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                            code == FirebaseFirestoreException.Code.ABORTED ||
                            (error is java.io.IOException && be == null) ->
                            AppSettingsAccessFailureKind.NETWORK_UNAVAILABLE
                        be?.httpStatus == 400 ||
                            code == FirebaseFirestoreException.Code.FAILED_PRECONDITION ||
                            code == FirebaseFirestoreException.Code.INVALID_ARGUMENT ->
                            AppSettingsAccessFailureKind.CONFIGURATION_ERROR
                        else -> AppSettingsAccessFailureKind.UNKNOWN
                    }
                    val codeLabel = when (kind) {
                        AppSettingsAccessFailureKind.APP_CHECK_REJECTED -> "APP_CHECK_REJECTED"
                        AppSettingsAccessFailureKind.SESSION_EXPIRED -> "SESSION_EXPIRED"
                        AppSettingsAccessFailureKind.PERMISSION_DENIED -> "PERMISSION_DENIED"
                        else -> be?.errorCode ?: code?.name ?: error::class.java.simpleName.ifBlank { "UNKNOWN" }
                    }
                    val userMessage = when (kind) {
                        AppSettingsAccessFailureKind.APP_CHECK_REJECTED ->
                            "Firebase rechazó la validación de integridad App Check al consultar la configuración."
                        AppSettingsAccessFailureKind.SESSION_EXPIRED ->
                            "Tu sesión expiró o necesita renovarse para consultar la configuración institucional."
                        AppSettingsAccessFailureKind.PERMISSION_DENIED ->
                            "Permiso denegado al consultar la configuración institucional."
                        AppSettingsAccessFailureKind.NETWORK_UNAVAILABLE ->
                            "No se pudo verificar la configuración institucional por falta de conexión."
                        AppSettingsAccessFailureKind.CONFIGURATION_ERROR ->
                            "Error de configuración al consultar la base de datos de ajustes."
                        else ->
                            "No se pudo verificar la configuración institucional en este momento."
                    }
                    val (pubCfg, rcOk) = fetchPublicOnlyConfig()
                    emit(
                        AppSettingsReadState.Unavailable(
                            kind = kind,
                            userMessage = userMessage,
                            errorCode = codeLabel,
                            appCheckStatus = latestAcStatus,
                            authVerified = kind != AppSettingsAccessFailureKind.SESSION_EXPIRED,
                            uidMatched = true,
                            publicConfig = pubCfg,
                            remoteConfigAvailable = rcOk,
                            technicalDetail = safeMsg
                        )
                    )
                }
        )
    }

    fun observeAppSettings(
        expectedProfileUid: String = "",
        expectedProfileActive: Boolean = true,
        requireVerifiedEmail: Boolean = true
    ): Flow<AcademySettings?> = observeAppSettingsReadState(
        expectedProfileUid = expectedProfileUid,
        expectedProfileActive = expectedProfileActive,
        requireVerifiedEmail = requireVerifiedEmail
    ).map { state ->
        when (state) {
            is AppSettingsReadState.Verified -> state.settings
            is AppSettingsReadState.DocumentMissing -> null
            is AppSettingsReadState.Unavailable -> throw AppSettingsAccessException(
                kind = state.kind,
                message = "${state.errorCode}: ${state.userMessage}",
                errorCode = state.errorCode
            )
            AppSettingsReadState.Loading -> null
        }
    }

    suspend fun saveStudentProfile(
        studentUid: String,
        nombres: String,
        apellidos: String,
        groupId: String,
        groupName: String,
        disciplineId: String,
        categoryId: String,
        coachUid: String,
        guardianSummary: String,
        existingId: String = ""
    ): Result<Unit> {
        if (nombres.trim().isBlank() || apellidos.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("Nombre y apellido del alumno son obligatorios."))
        }
        val cleanUid = existingId.trim().ifBlank { studentUid.trim().ifBlank { FirestoreRepoHelpers.newId("stu") } }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("students", "groups", "audit") {
                apiProvider().upsertStudentProfile(
                    mapOf(
                        "uid" to cleanUid,
                        "fullName" to "${nombres.trim()} ${apellidos.trim()}".trim(),
                        "groupId" to groupId.trim().ifBlank { null },
                        "disciplineId" to disciplineId.trim().ifBlank { null },
                        "categoryId" to categoryId.trim().ifBlank { null },
                        "emergencyContact" to guardianSummary.trim().take(160)
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordAttendance(
        session: ClassSession,
        studentUid: String,
        studentName: String,
        status: AttendanceStatus,
        sportObservation: String,
        correctionReason: String = "",
        previousStatus: String = ""
    ): Result<Unit> {
        val cleanSessionId = session.id.trim()
        val cleanGroupId = session.groupId.trim()
        val cleanStudentUid = studentUid.trim()
        if (cleanSessionId.isBlank() || cleanGroupId.isBlank() || cleanStudentUid.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Faltan datos obligatorios de la sesión o del deportista para registrar la asistencia.")
            )
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("attendance", "audit") {
                apiProvider().recordManualAttendance(
                    mapOf(
                        "sessionId" to cleanSessionId,
                        "studentUid" to cleanStudentUid,
                        "status" to status.name,
                        "notes" to sportObservation.trim().ifBlank { correctionReason.trim() }.take(300)
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveEvent(
        title: String,
        description: String,
        eventDate: String,
        location: String,
        authorizedResults: String,
        status: EventStatus,
        publicVisible: Boolean,
        existingId: String = ""
    ): Result<Unit> {
        if (title.trim().length < 2 || location.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Título y ubicación son obligatorios."))
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("events", "audit") {
                apiProvider().upsertEvent(
                    mapOf(
                        "id" to existingId.trim().ifBlank { null },
                        "title" to title.trim(),
                        "description" to description.trim(),
                        "eventDate" to eventDate.trim().ifBlank { "2026-12-25T10:00:00Z" },
                        "location" to location.trim(),
                        "publicVisible" to publicVisible
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitEnrollmentRequest(
        nombres: String,
        apellidos: String,
        contactEmail: String,
        contactPhone: String,
        disciplineName: String,
        categoryName: String,
        minorApplicant: Boolean,
        guardianName: String,
        guardianConsent: Boolean,
        message: String
    ): Result<String> {
        if (nombres.trim().isBlank() || apellidos.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("Nombres y apellidos son obligatorios."))
        }
        if (contactPhone.trim().length < 6) {
            return Result.failure(IllegalArgumentException("Ingresa un teléfono o WhatsApp válido."))
        }
        if (minorApplicant && (guardianName.trim().length < 2 || !guardianConsent)) {
            return Result.failure(IllegalArgumentException("Para menores de edad, se requiere el nombre y autorización del padre, madre o tutor."))
        }
        return try {
            val res = FirestoreRepoHelpers.callApi("enrollment_requests") {
                apiProvider().submitPublicEnrollmentRequest(
                    mapOf(
                        "applicantName" to "${nombres.trim()} ${apellidos.trim()}".trim(),
                        "applicantEmail" to contactEmail.trim().ifBlank { "sincorreo@sportsathletic.local" },
                        "applicantPhone" to contactPhone.trim(),
                        "guardianName" to guardianName.trim(),
                        "notes" to "$disciplineName $categoryName ${message.trim()}".trim().take(500)
                    )
                )
            }
            Result.success(BackendMappers.str(res, "id", default = FirestoreRepoHelpers.newId("enr")))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateEnrollmentStatus(requestId: String, status: EnrollmentStatus): Result<Unit> {
        val mapped = when (status) {
            EnrollmentStatus.NEW -> "PENDING"
            EnrollmentStatus.IN_REVIEW, EnrollmentStatus.WAITLIST -> "CONTACTED"
            EnrollmentStatus.APPROVED -> "APPROVED"
            EnrollmentStatus.REJECTED -> "REJECTED"
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("enrollment_requests", "audit") {
                apiProvider().updateEnrollmentRequestStatus(requestId, mapOf("status" to mapped))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveWebsiteContent(content: WebsiteContent): Result<Unit> {
        val cleanPhone = content.contactPhone.trim().ifBlank { "934 349 867" }
        val phoneValidation = MaintenancePolicy.validateWhatsAppInput(cleanPhone)
        if (!phoneValidation.isValid) {
            return Result.failure(
                IllegalArgumentException(phoneValidation.errorMessage ?: "El teléfono de contacto web debe ser válido.")
            )
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("website_content", "audit") {
                apiProvider().updateWebsiteContent(
                    mapOf(
                        "id" to "main",
                        "title" to content.headline.trim().ifBlank { "Sports Athletic Lambayeque" },
                        "subtitle" to content.motto.trim().ifBlank { "Formamos personas, vivimos basketball" },
                        "body" to content.aboutText.trim().ifBlank { "Escuela de Básquetbol en Lambayeque." },
                        "published" to content.published
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveAppSettings(
        settings: AcademySettings,
        previousSettings: AcademySettings? = null,
        actorName: String = ""
    ): Result<Unit> {
        val cleanWhatsapp = settings.whatsappNumber.trim().take(40)
        if (cleanWhatsapp.isNotBlank()) {
            val validation = MaintenancePolicy.validateWhatsAppInput(cleanWhatsapp)
            if (!validation.isValid) {
                return Result.failure(
                    IllegalArgumentException(validation.errorMessage ?: "El número de WhatsApp ingresado no es válido.")
                )
            }
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("settings", "audit") {
                apiProvider().updateAdminSettings(
                    mapOf(
                        "academyName" to settings.academyName.trim().ifBlank { "Sports Athletic Lambayeque" },
                        "timezone" to settings.timezone.trim().ifBlank { "America/Lima" },
                        "primaryPhone" to settings.primaryPhone.trim().take(40),
                        "whatsappNumber" to cleanWhatsapp,
                        "whatsappInitialMessage" to settings.whatsappInitialMessage.trim().take(500),
                        "officialContactInfo" to settings.officialContactInfo.trim().take(300),
                        "maintenanceEnabled" to settings.maintenanceEnabled,
                        "maintenanceMessage" to settings.maintenanceMessage.trim().take(500),
                        "maintenanceEstimatedReturn" to settings.maintenanceEstimatedReturn.trim().take(120),
                        "defaultMonthlyFeePen" to (settings.defaultMonthlyFeePen.takeIf { it > 0.0 } ?: 70.0),
                        "defaultFeeDueDay" to settings.defaultFeeDueDay.coerceIn(1L, 28L),
                        "sportsTopsVisibleToStudents" to settings.sportsTopsVisibleToStudents,
                        "sportsTopsVisibleToTeachers" to settings.sportsTopsVisibleToTeachers,
                        "parentPortalEnabled" to settings.parentPortalEnabled,
                        "parentConsentVersion" to settings.parentConsentVersion.ifBlank { "v1" },
                        "parentConsentSummary" to settings.parentConsentSummary.take(600)
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveFinancialAndTopsSettings(
        defaultMonthlyFeePen: Double,
        defaultFeeDueDay: Long,
        sportsTopsVisibleToStudents: Boolean,
        sportsTopsVisibleToTeachers: Boolean,
        izipayEnabled: Boolean,
        izipayEnvironment: String,
        izipayMerchantId: String,
        izipayPublicKey: String,
        izipayEndpoint: String
    ): Result<Unit> {
        if (defaultMonthlyFeePen <= 0.0 || defaultMonthlyFeePen > 10000.0) {
            return Result.failure(IllegalArgumentException("La cuota mensual referencial debe ser mayor a S/ 0.00."))
        }
        if (defaultFeeDueDay !in 1L..28L) {
            return Result.failure(IllegalArgumentException("El día de vencimiento debe estar entre 1 y 28."))
        }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("settings", "audit") {
                apiProvider().updateAdminSettings(
                    mapOf(
                        "defaultMonthlyFeePen" to defaultMonthlyFeePen,
                        "defaultFeeDueDay" to defaultFeeDueDay,
                        "sportsTopsVisibleToStudents" to sportsTopsVisibleToStudents,
                        "sportsTopsVisibleToTeachers" to sportsTopsVisibleToTeachers,
                        "izipayEnabled" to izipayEnabled,
                        "izipayEnvironment" to izipayEnvironment.trim().ifBlank { "TEST" },
                        "izipayMerchantId" to izipayMerchantId.trim().take(80),
                        "izipayPublicKey" to izipayPublicKey.trim().take(180),
                        "izipayEndpoint" to izipayEndpoint.trim().take(240)
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveNotificationReminderSettings(
        feeRemindersEnabled: Boolean,
        reminderDaysBeforeDue: Long,
        overdueRemindersEnabled: Boolean,
        announcementPushDefaultEnabled: Boolean
    ): Result<Unit> {
        val clampedDays = reminderDaysBeforeDue.coerceIn(1L, 14L)
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("settings", "audit") {
                apiProvider().updateAdminSettings(
                    mapOf(
                        "feeRemindersEnabled" to feeRemindersEnabled,
                        "reminderDaysBeforeDue" to clampedDays,
                        "overdueRemindersEnabled" to overdueRemindersEnabled,
                        "announcementPushDefaultEnabled" to announcementPushDefaultEnabled
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun initializeAppSettingsIfMissing(actorName: String = ""): Result<Boolean> {
        return try {
            requireUid()
            val cur = apiProvider().getAdminSettings()
            if (cur.isSuccessful && (cur.body()?.settings?.isNotEmpty() == true)) {
                return Result.success(false)
            }
            FirestoreRepoHelpers.callApi("settings", "audit") {
                apiProvider().updateAdminSettings(
                    mapOf(
                        "academyName" to "Sports Athletic Lambayeque",
                        "timezone" to "America/Lima",
                        "maintenanceEnabled" to false,
                        "maintenanceMessage" to MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE,
                        "whatsappNumber" to "",
                        "whatsappInitialMessage" to MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE,
                        "defaultMonthlyFeePen" to 70.0,
                        "defaultFeeDueDay" to 10L,
                        "sportsTopsVisibleToStudents" to true,
                        "sportsTopsVisibleToTeachers" to true,
                        "parentPortalEnabled" to false
                    )
                )
            }
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        internal fun buildSafeInitialAppSettingsPayload(
            adminUid: String,
            actorName: String = "Administración"
        ): Map<String, Any> {
            val defaults = AcademySettings()
            return mapOf(
                "timezone" to "America/Lima",
                "academyName" to "Sports Athletic Lambayeque",
                "primaryPhone" to "",
                "pushConfigured" to false,
                "emailConfigured" to false,
                "maintenanceEnabled" to false,
                "maintenanceMessage" to MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE,
                "maintenanceEstimatedReturn" to "",
                "maintenanceUpdatedByUid" to adminUid.trim().take(128),
                "maintenanceUpdatedByName" to actorName.trim().ifBlank { "Administración" }.take(140),
                "whatsappNumber" to "",
                "whatsappInitialMessage" to MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE,
                "officialContactInfo" to "",
                "defaultMonthlyFeePen" to 70.0,
                "defaultFeeDueDay" to 10L,
                "sportsTopsVisibleToStudents" to true,
                "sportsTopsVisibleToTeachers" to true,
                "izipayEnabled" to false,
                "izipayEnvironment" to "PRODUCTION",
                "izipayMerchantId" to "",
                "izipayPublicKey" to "",
                "izipayEndpoint" to "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment",
                "feeRemindersEnabled" to true,
                "reminderDaysBeforeDue" to 3L,
                "overdueRemindersEnabled" to true,
                "announcementPushDefaultEnabled" to true,
                "parentPortalEnabled" to false,
                "parentConsentVersion" to defaults.parentConsentVersion,
                "parentConsentSummary" to defaults.parentConsentSummary.take(600),
                "updatedByUid" to adminUid.trim().take(128)
            )
        }
    }
}
