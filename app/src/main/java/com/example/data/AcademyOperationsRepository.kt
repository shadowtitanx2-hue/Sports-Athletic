package com.example.data

import android.content.Context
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
import com.example.security.AuthAuditTracer
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.MaintenancePolicy
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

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

    /**
     * Modo degradado seguro cuando `appSettings/main` no pudo leerse en Firestore (p. ej. PERMISSION_DENIED
     * o reglas previas al despliegue), pero la configuración PÚBLICA se obtuvo desde Firebase Remote Config.
     * La configuración institucional/sensible permanece estrictamente bloqueada y NO verificable.
     */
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
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            val code = fsErr?.code
            val rawMessage = fsErr?.message ?: error.message.orEmpty()
            val explicitAppCheck = AuthAuditTracer.isExplicitAppCheckRejection(rawMessage)
            val kind = when {
                explicitAppCheck && (
                    code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
                        code == null
                    ) -> PublicAppStatusFailureKind.APP_CHECK_REJECTED
                code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    PublicAppStatusFailureKind.PERMISSION_DENIED
                code == FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    PublicAppStatusFailureKind.UNAUTHENTICATED
                code == FirebaseFirestoreException.Code.NOT_FOUND ->
                    PublicAppStatusFailureKind.NOT_FOUND
                code == FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                    PublicAppStatusFailureKind.RESOURCE_EXHAUSTED
                code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                    code == FirebaseFirestoreException.Code.ABORTED ||
                    error is java.io.IOException ->
                    PublicAppStatusFailureKind.NETWORK_UNAVAILABLE
                code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    PublicAppStatusFailureKind.DEADLINE_EXCEEDED
                code == FirebaseFirestoreException.Code.FAILED_PRECONDITION ||
                    code == FirebaseFirestoreException.Code.INVALID_ARGUMENT ||
                    error is IllegalStateException ||
                    error is IllegalArgumentException ->
                    PublicAppStatusFailureKind.CONFIGURATION_ERROR
                else -> PublicAppStatusFailureKind.UNKNOWN
            }
            val codeLabel = when {
                kind == PublicAppStatusFailureKind.APP_CHECK_REJECTED -> "APP_CHECK_REJECTED"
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
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val databaseId: String = "",
    private val remoteConfigDataSource: PublicRemoteConfigDataSource = FirebasePublicRemoteConfigDataSource(),
    private val appSettingsDocumentSource: AppSettingsDocumentSource? = null,
    private val appCheckInspector: (suspend () -> String)? = null,
    private val idTokenFreshnessChecker: (suspend () -> Result<Unit>)? = null,
    private val authSnapshotProvider: (() -> AuthReadSnapshot?)? = null
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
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

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    private inline fun <reified T> observeQuery(
        path: String,
        crossinline buildQuery: () -> com.google.firebase.firestore.Query
    ): Flow<List<T>> = flow {
        val uid = requireUid()
        emitAll(
            buildQuery().snapshots()
                .map { it.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeStudents(role: UserRole, uid: String): Flow<List<StudentProfile>> = when {
        role.isAdminAccess -> observeQuery("students") { db.collection("students") }
        role == UserRole.TEACHER -> observeQuery("students") { db.collection("students").whereEqualTo("coachUid", uid) }
        role == UserRole.STUDENT -> observeQuery("students") { db.collection("students").whereEqualTo("userId", uid) }
        else -> kotlinx.coroutines.flow.flowOf(emptyList())
    }

    fun observeTeachers(isAdmin: Boolean): Flow<List<TeacherProfile>> = observeQuery("teachers") {
        val col = db.collection("teachers")
        if (isAdmin) col else col.whereEqualTo("status", AccountStatus.ACTIVE.name)
    }

    fun observeAttendance(role: UserRole, uid: String): Flow<List<AttendanceRecord>> = when {
        role.isAdminAccess -> observeQuery("attendance") { db.collection("attendance") }
        role == UserRole.TEACHER -> observeQuery("attendance") { db.collection("attendance").whereEqualTo("coachUid", uid) }
        role == UserRole.STUDENT -> observeQuery("attendance") { db.collection("attendance").whereEqualTo("studentUid", uid) }
        else -> kotlinx.coroutines.flow.flowOf(emptyList())
    }

    fun observeEvents(role: UserRole): Flow<List<AcademyEvent>> = observeQuery("events") {
        val col = db.collection("events")
        if (role.isAdminAccess) col else col.whereEqualTo("publicVisible", true)
    }

    fun observeEnrollmentRequests(role: UserRole, uid: String): Flow<List<EnrollmentRequest>> =
        observeQuery("enrollmentRequests") {
            val col = db.collection("enrollmentRequests")
            if (role.isAdminAccess) col else col.whereEqualTo("submittedByUid", uid)
        }

    fun observeWebsiteContent(): Flow<WebsiteContent?> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("websiteContent").document("main")
                .snapshots()
                .map { it.toObject(WebsiteContent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, "websiteContent/main")
                    }
                    throw error
                }
        )
    }

    private suspend fun resolveAppCheckStatus(): String {
        appCheckInspector?.let { return it.invoke() }
        return runCatching {
            val hasApp = runCatching { FirebaseApp.getInstance() }.isSuccess
            if (!hasApp) return "NO_FIREBASE_APP"
            // Routine Firestore operations rely on automatic Firestore SDK App Check attachment.
            // Avoid manual getAppCheckToken() calls here to prevent rate limiting (Too many attempts).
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
        return db.collection("appSettings").document("main")
            .snapshots()
            .map { snap ->
                if (!snap.exists()) {
                    AppSettingsRemoteSnapshot(exists = false, settings = null)
                } else {
                    val settings = snap.toObject(
                        AcademySettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: AcademySettings()
                    AppSettingsRemoteSnapshot(exists = true, settings = settings)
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
                        val msg = "Documento appSettings/main no existe en Firestore. Activando valores seguros locales (DEFAULTS_ACTIVE)."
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
                                "Aviso institucional: Configuración pública vía Remote Config (inicialización remota en Firestore pendiente)."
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

    /**
     * Consulta autenticada y verificada de `appSettings/main`:
     * 1. Verifica sesión activa en Firebase Auth.
     * 2. Verifica coincidencia exacta entre Auth UID y [expectedProfileUid].
     * 3. Verifica correo verificado y cuenta institucional activa.
     * 4. Verifica vigencia del token de sesión (`getIdToken(false)`).
     * 5. Inspecciona el estado real de Firebase App Check.
     * 6. Ante denegación o indisponibilidad, NUNCA fabrica ajustes sensibles y consulta Remote Config
     *    únicamente para datos públicos no sensibles.
     */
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
                            publicConfig = PublicAcademyConfig.fromAcademySettings(settings, "FIRESTORE")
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
                    val rawMsg = fsErr?.message ?: error.message.orEmpty()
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
                        code == FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                            AppSettingsAccessFailureKind.SESSION_EXPIRED
                        code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                            AppSettingsAccessFailureKind.PERMISSION_DENIED
                        code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                            code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
                            code == FirebaseFirestoreException.Code.ABORTED ||
                            error is java.io.IOException ->
                            AppSettingsAccessFailureKind.NETWORK_UNAVAILABLE
                        code == FirebaseFirestoreException.Code.FAILED_PRECONDITION ||
                            code == FirebaseFirestoreException.Code.INVALID_ARGUMENT ->
                            AppSettingsAccessFailureKind.CONFIGURATION_ERROR
                        else -> AppSettingsAccessFailureKind.UNKNOWN
                    }
                    val codeLabel = when (kind) {
                        AppSettingsAccessFailureKind.APP_CHECK_REJECTED -> "APP_CHECK_REJECTED"
                        AppSettingsAccessFailureKind.SESSION_EXPIRED -> "SESSION_EXPIRED"
                        AppSettingsAccessFailureKind.PERMISSION_DENIED -> "PERMISSION_DENIED"
                        else -> code?.name ?: error::class.java.simpleName.ifBlank { "UNKNOWN" }
                    }
                    val userMessage = when (kind) {
                        AppSettingsAccessFailureKind.APP_CHECK_REJECTED ->
                            "Firebase rechazó la validación de integridad App Check al consultar appSettings/main."
                        AppSettingsAccessFailureKind.SESSION_EXPIRED ->
                            "Tu sesión expiró o necesita renovarse para consultar la configuración institucional."
                        AppSettingsAccessFailureKind.PERMISSION_DENIED ->
                            "Permiso denegado en Firestore al consultar la configuración institucional (appSettings/main)."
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
        val cleanStudentUid = studentUid.trim()
        val cleanNewGroupId = groupId.trim()
        val id = existingId.trim().ifBlank { cleanStudentUid.ifBlank { newId("stu") } }
        return try {
            val adminUid = requireUid()
            val studentRef = db.collection("students").document(id)
            val userRef = if (cleanStudentUid.isNotBlank()) db.collection("users").document(cleanStudentUid) else null
            val newGroupRef = if (cleanNewGroupId.isNotBlank()) db.collection("groups").document(cleanNewGroupId) else null
            val auditRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                // Read ALL documents before issuing any write inside the transaction.
                val existingStudentSnap = tx.get(studentRef)
                val studentExists = existingStudentSnap.exists()
                val oldGroupId = if (studentExists) existingStudentSnap.getString("groupId").orEmpty().trim() else ""
                val oldGroupName = if (studentExists) existingStudentSnap.getString("groupName").orEmpty().trim() else ""
                val oldGroupRef = if (oldGroupId.isNotBlank() && oldGroupId != cleanNewGroupId) {
                    db.collection("groups").document(oldGroupId)
                } else null

                val userSnap = userRef?.let { tx.get(it) }
                val newGroupSnap = newGroupRef?.let { tx.get(it) }
                val oldGroupSnap = oldGroupRef?.let { tx.get(it) }

                val newGroupMembers = if (newGroupSnap != null) {
                    if (!newGroupSnap.exists()) {
                        throw IllegalStateException("El grupo seleccionado no existe.")
                    }
                    val curMembers = (newGroupSnap.get("studentUids") as? List<*>)
                        ?.filterIsInstance<String>()
                        ?.map { it.trim() }
                        ?.filter { it.isNotBlank() }
                        ?.distinct()
                        .orEmpty()
                    val cap = (newGroupSnap.getLong("capacity") ?: 100L).toInt().coerceIn(1, 100)
                    if (cleanStudentUid.isNotBlank() && cleanStudentUid !in curMembers && curMembers.size >= cap) {
                        throw IllegalStateException("El grupo seleccionado alcanzó su capacidad máxima ($cap cupos).")
                    }
                    curMembers
                } else emptyList()

                val payload = mutableMapOf<String, Any>(
                    "userId" to cleanStudentUid.ifBlank { id },
                    "nombres" to nombres.trim(),
                    "apellidos" to apellidos.trim(),
                    "groupId" to cleanNewGroupId,
                    "groupName" to groupName.trim(),
                    "disciplineId" to disciplineId.trim(),
                    "categoryId" to categoryId.trim(),
                    "coachUid" to coachUid.trim(),
                    "guardianSummary" to guardianSummary.trim(),
                    "status" to AccountStatus.ACTIVE.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!studentExists) {
                    payload["createdAt"] = FieldValue.serverTimestamp()
                    tx.set(studentRef, payload)
                } else {
                    tx.update(studentRef, payload)
                }

                if (userRef != null && userSnap != null && userSnap.exists()) {
                    val targetRole = userSnap.getString("role").orEmpty().trim()
                    if (targetRole != UserRole.ADMIN.name && targetRole != UserRole.SUPER_ADMIN.name) {
                        tx.update(
                            userRef,
                            mapOf(
                                "groupId" to cleanNewGroupId,
                                "disciplineId" to disciplineId.trim(),
                                "categoryId" to categoryId.trim(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                if (newGroupRef != null && cleanStudentUid.isNotBlank() && cleanStudentUid !in newGroupMembers) {
                    tx.update(
                        newGroupRef,
                        mapOf(
                            "studentUids" to (newGroupMembers + cleanStudentUid).distinct().take(100),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (oldGroupRef != null && oldGroupSnap != null && oldGroupSnap.exists() && cleanStudentUid.isNotBlank()) {
                    val oldMembers = (oldGroupSnap.get("studentUids") as? List<*>)
                        ?.filterIsInstance<String>()
                        ?.map { it.trim() }
                        ?.filter { it.isNotBlank() }
                        ?.distinct()
                        .orEmpty()
                    if (cleanStudentUid in oldMembers) {
                        tx.update(
                            oldGroupRef,
                            mapOf(
                                "studentUids" to oldMembers.filterNot { it == cleanStudentUid }.take(100),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                val isTransfer = studentExists && oldGroupId != cleanNewGroupId
                val prevSummary = if (isTransfer) {
                    "Grupo anterior: ${oldGroupName.ifBlank { oldGroupId.ifBlank { "Sin grupo" } }}"
                } else ""
                tx.set(
                    auditRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = adminUid,
                        action = if (!studentExists) "CREATE_STUDENT" else "TRANSFER_OR_UPDATE_STUDENT",
                        entityType = "students",
                        entityId = id,
                        previousSummary = prevSummary,
                        newSummary = "${nombres.trim()} ${apellidos.trim()} -> Grupo ${groupName.trim()}"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "students/$id")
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
        val cleanCoachUid = session.coachUid.trim()
        val cleanStudentUid = studentUid.trim()
        if (cleanSessionId.isBlank() || cleanGroupId.isBlank() || cleanCoachUid.isBlank() || cleanStudentUid.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Faltan datos obligatorios de la sesión o del deportista para registrar la asistencia.")
            )
        }
        val (qrDocId, legacyDocId) = com.example.util.SyncAndConflictPolicy.buildAttendanceCandidateIds(
            cleanSessionId,
            cleanStudentUid
        )
        return try {
            val uid = requireUid()
            val qrRef = db.collection("attendance").document(qrDocId)
            val legacyRef = db.collection("attendance").document(legacyDocId)
            val auditRef = db.collection("auditLogs").document(newId("log"))
            val cleanReason = correctionReason.trim().take(300)
            val cleanObs = sportObservation.trim().take(500)

            db.runTransaction { tx ->
                // Read BOTH candidate QR & manual doc IDs before writing to prevent duplicates.
                val qrSnap = tx.get(qrRef)
                val legacySnap = tx.get(legacyRef)
                val existingPair = when {
                    qrSnap.exists() -> Triple(qrDocId, qrRef, qrSnap)
                    legacySnap.exists() -> Triple(legacyDocId, legacyRef, legacySnap)
                    else -> null
                }
                if (existingPair == null) {
                    tx.set(
                        legacyRef,
                        mapOf(
                            "sessionId" to cleanSessionId,
                            "sessionDate" to session.sessionDate,
                            "groupId" to cleanGroupId,
                            "studentUid" to cleanStudentUid,
                            "studentName" to studentName.trim().ifBlank { "Deportista" },
                            "coachUid" to cleanCoachUid,
                            "status" to status.name,
                            "sportObservation" to cleanObs,
                            "recordedByUid" to uid,
                            "correctionReason" to cleanReason,
                            "checkInSource" to "MANUAL",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        auditRef,
                        FirestoreRepoHelpers.auditPayload(
                            auth = auth,
                            actorUid = uid,
                            action = "RECORD_ATTENDANCE",
                            entityType = "attendance",
                            entityId = legacyDocId,
                            newSummary = "${studentName.trim()} -> ${status.name} (MANUAL)"
                        )
                    )
                } else {
                    val (targetDocId, targetRef, targetSnap) = existingPair
                    val existingStatus = targetSnap.getString("status").orEmpty().ifBlank { previousStatus.trim() }
                    val updateMap = mutableMapOf<String, Any>(
                        "status" to status.name,
                        "sportObservation" to cleanObs,
                        "recordedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (cleanReason.isNotBlank()) {
                        updateMap["correctionReason"] = cleanReason
                    }
                    tx.update(targetRef, updateMap)
                    val summarySuffix = if (cleanReason.isNotBlank()) " ($cleanReason)" else ""
                    tx.set(
                        auditRef,
                        FirestoreRepoHelpers.auditPayload(
                            auth = auth,
                            actorUid = uid,
                            action = "CORRECT_ATTENDANCE",
                            entityType = "attendance",
                            entityId = targetDocId,
                            previousSummary = existingStatus,
                            newSummary = "${status.name}$summarySuffix"
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "attendance/$legacyDocId")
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
        val id = existingId.ifBlank { newId("evt") }
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            if (existingId.isBlank()) {
                batch.set(
                    db.collection("events").document(id),
                    mapOf(
                        "title" to title.trim(),
                        "description" to description.trim(),
                        "eventDate" to eventDate.trim(),
                        "location" to location.trim(),
                        "authorizedResults" to authorizedResults.trim(),
                        "status" to status.name,
                        "publicVisible" to publicVisible,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    db.collection("events").document(id),
                    mapOf(
                        "title" to title.trim(),
                        "description" to description.trim(),
                        "eventDate" to eventDate.trim(),
                        "location" to location.trim(),
                        "authorizedResults" to authorizedResults.trim(),
                        "status" to status.name,
                        "publicVisible" to publicVisible,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to actorEmail,
                    "action" to if (existingId.isBlank()) "CREATE_EVENT" else "UPDATE_EVENT",
                    "entityType" to "events",
                    "entityId" to id,
                    "newSummary" to "${title.trim()} (${status.name}) · ${eventDate.trim()}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "events/$id")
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
        val id = newId("enr")
        return try {
            val uid = requireUid()
            val settingsSnap = db.collection("appSettings").document("main").get().await()
            val maintenanceActive = settingsSnap.getBoolean("maintenanceEnabled") == true
            if (maintenanceActive) {
                return Result.failure(
                    IllegalStateException(
                        "Las inscripciones en línea están pausadas por mantenimiento. Utiliza el enlace de WhatsApp."
                    )
                )
            }
            val payload = mutableMapOf<String, Any>(
                "submittedByUid" to uid,
                "nombres" to nombres.trim(),
                "apellidos" to apellidos.trim(),
                "contactEmail" to contactEmail.trim(),
                "contactPhone" to contactPhone.trim(),
                "disciplineName" to disciplineName.trim(),
                "categoryName" to categoryName.trim(),
                "minorApplicant" to minorApplicant,
                "guardianName" to guardianName.trim(),
                "guardianConsent" to guardianConsent,
                "message" to message.trim().take(800),
                "status" to EnrollmentStatus.NEW.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("enrollmentRequests").document(id).set(payload).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "enrollmentRequests/$id")
            Result.failure(e)
        }
    }

    suspend fun updateEnrollmentStatus(requestId: String, status: EnrollmentStatus): Result<Unit> {
        return try {
            val adminUid = requireUid()
            val batch = db.batch()
            batch.update(
                db.collection("enrollmentRequests").document(requestId),
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
                    "action" to "UPDATE_ENROLLMENT_STATUS",
                    "entityType" to "enrollmentRequests",
                    "entityId" to requestId,
                    "newSummary" to "Estado -> ${status.name}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "enrollmentRequests/$requestId")
            Result.failure(e)
        }
    }

    suspend fun saveWebsiteContent(content: WebsiteContent): Result<Unit> {
        val cleanPhone = content.contactPhone.trim().ifBlank { "934 349 867" }
        val phoneValidation = MaintenancePolicy.validateWhatsAppInput(cleanPhone)
        if (!phoneValidation.isValid) {
            return Result.failure(
                IllegalArgumentException(
                    phoneValidation.errorMessage ?: "El teléfono de contacto web debe ser válido."
                )
            )
        }
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val cleanMotto = content.motto.trim().ifBlank { "Formamos personas, vivimos basketball" }
            val batch = db.batch()
            batch.set(
                db.collection("websiteContent").document("main"),
                mapOf(
                    "headline" to content.headline.trim().ifBlank { "Sports Athletic Lambayeque" },
                    "motto" to cleanMotto,
                    "aboutText" to content.aboutText.trim().ifBlank { "Escuela de Básquetbol en Lambayeque." },
                    "contactPhone" to cleanPhone,
                    "instagramHandle" to content.instagramHandle.trim().ifBlank { "@sports.athleticlambayeque" },
                    "venueName" to content.venueName.trim().ifBlank { "Coliseo Deportivo I.E. N° 10104 Juan Fanning García" },
                    "venueAddress" to content.venueAddress.trim(),
                    "scheduleSummary" to content.scheduleSummary.trim(),
                    "faqSummary" to content.faqSummary.trim(),
                    "newsSummary" to content.newsSummary.trim(),
                    "published" to content.published,
                    "updatedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to actorEmail,
                    "action" to "UPDATE_WEBSITE_CONTENT",
                    "entityType" to "websiteContent",
                    "entityId" to "main",
                    "newSummary" to "CMS actualizado · Tel: $cleanPhone · Lema: ${cleanMotto.take(60)}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "websiteContent/main")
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
                    IllegalArgumentException(
                        validation.errorMessage ?: "El número de WhatsApp ingresado no es válido."
                    )
                )
            }
        }
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val resolvedActorName = actorName.trim().ifBlank {
                auth.currentUser?.displayName?.trim().orEmpty().ifBlank { "Administración" }
            }
            val cleanWhatsappMsg = settings.whatsappInitialMessage.trim().take(500)
            val cleanMaintMsg = settings.maintenanceMessage.trim().take(800)
            val cleanReturn = settings.maintenanceEstimatedReturn.trim().take(120)
            val cleanContact = settings.officialContactInfo.trim().take(300)

            val settingsRef = db.collection("appSettings").document("main")
            val auditRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { transaction ->
                val serverSnap = transaction.get(settingsRef)
                val serverExists = serverSnap.exists()
                val serverSettings = if (serverExists) {
                    serverSnap.toObject(AcademySettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    previousSettings
                }

                val prevMaint = serverSettings?.maintenanceEnabled == true
                val prevWhatsapp = serverSettings?.whatsappNumber.orEmpty()
                val maintenanceChangedOrFirst = !serverExists ||
                    prevMaint != settings.maintenanceEnabled ||
                    serverSettings?.maintenanceMessage != cleanMaintMsg ||
                    serverSettings?.maintenanceEstimatedReturn != cleanReturn

                val resolvedTimezone = settings.timezone.trim().ifBlank {
                    serverSettings?.timezone?.ifBlank { "America/Lima" } ?: "America/Lima"
                }
                val resolvedAcademyName = settings.academyName.trim().ifBlank {
                    serverSettings?.academyName?.ifBlank { "Sports Athletic Lambayeque" } ?: "Sports Athletic Lambayeque"
                }
                val resolvedPrimaryPhone = settings.primaryPhone.trim().ifBlank {
                    serverSettings?.primaryPhone.orEmpty()
                }.take(40)
                val resolvedPush = settings.pushConfigured || (serverSettings?.pushConfigured == true)
                val resolvedEmail = settings.emailConfigured || (serverSettings?.emailConfigured == true)

                val resolvedMonthlyFee = settings.defaultMonthlyFeePen
                    .takeIf { it > 0.0 }
                    ?: (serverSettings?.defaultMonthlyFeePen?.takeIf { it > 0.0 } ?: 70.0)
                val resolvedDueDay = settings.defaultFeeDueDay
                    .takeIf { it in 1L..28L }
                    ?: (serverSettings?.defaultFeeDueDay?.takeIf { it in 1L..28L } ?: 10L)
                val resolvedTopsStudents = if (serverExists) {
                    serverSettings?.sportsTopsVisibleToStudents ?: settings.sportsTopsVisibleToStudents
                } else settings.sportsTopsVisibleToStudents
                val resolvedTopsTeachers = if (serverExists) {
                    serverSettings?.sportsTopsVisibleToTeachers ?: settings.sportsTopsVisibleToTeachers
                } else settings.sportsTopsVisibleToTeachers
                val resolvedIzipayEnabled = if (serverExists) {
                    serverSettings?.izipayEnabled ?: settings.izipayEnabled
                } else settings.izipayEnabled
                val resolvedIzipayEnv = settings.izipayEnvironment.trim().ifBlank {
                    serverSettings?.izipayEnvironment?.ifBlank { "PRODUCTION" } ?: "PRODUCTION"
                }
                val resolvedMerchantId = serverSettings?.izipayMerchantId?.ifBlank { settings.izipayMerchantId }
                    ?: settings.izipayMerchantId
                val resolvedPublicKey = serverSettings?.izipayPublicKey?.ifBlank { settings.izipayPublicKey }
                    ?: settings.izipayPublicKey
                val resolvedEndpoint = settings.izipayEndpoint.trim().ifBlank {
                    serverSettings?.izipayEndpoint?.ifBlank {
                        "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"
                    } ?: "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"
                }

                val resolvedFeeReminders = if (serverExists) {
                    serverSettings?.feeRemindersEnabled ?: settings.feeRemindersEnabled
                } else settings.feeRemindersEnabled
                val resolvedReminderDays = (serverSettings?.reminderDaysBeforeDue ?: settings.reminderDaysBeforeDue).coerceIn(1L, 14L)
                val resolvedOverdueReminders = if (serverExists) {
                    serverSettings?.overdueRemindersEnabled ?: settings.overdueRemindersEnabled
                } else settings.overdueRemindersEnabled
                val resolvedAnnPushDefault = if (serverExists) {
                    serverSettings?.announcementPushDefaultEnabled ?: settings.announcementPushDefaultEnabled
                } else settings.announcementPushDefaultEnabled

                val payload = mutableMapOf<String, Any>(
                    "timezone" to resolvedTimezone,
                    "academyName" to resolvedAcademyName,
                    "primaryPhone" to resolvedPrimaryPhone,
                    "pushConfigured" to resolvedPush,
                    "emailConfigured" to resolvedEmail,
                    "maintenanceEnabled" to settings.maintenanceEnabled,
                    "maintenanceMessage" to cleanMaintMsg,
                    "maintenanceEstimatedReturn" to cleanReturn,
                    "maintenanceUpdatedByUid" to if (maintenanceChangedOrFirst) {
                        adminUid
                    } else {
                        serverSettings?.maintenanceUpdatedByUid?.ifBlank { adminUid } ?: adminUid
                    },
                    "maintenanceUpdatedByName" to if (maintenanceChangedOrFirst) {
                        resolvedActorName
                    } else {
                        serverSettings?.maintenanceUpdatedByName?.ifBlank { resolvedActorName } ?: resolvedActorName
                    },
                    "whatsappNumber" to cleanWhatsapp,
                    "whatsappInitialMessage" to cleanWhatsappMsg,
                    "officialContactInfo" to cleanContact,
                    "defaultMonthlyFeePen" to resolvedMonthlyFee,
                    "defaultFeeDueDay" to resolvedDueDay,
                    "sportsTopsVisibleToStudents" to resolvedTopsStudents,
                    "sportsTopsVisibleToTeachers" to resolvedTopsTeachers,
                    "izipayEnabled" to resolvedIzipayEnabled,
                    "izipayEnvironment" to resolvedIzipayEnv.take(24),
                    "izipayMerchantId" to resolvedMerchantId.trim().take(80),
                    "izipayPublicKey" to resolvedPublicKey.trim().take(180),
                    "izipayEndpoint" to resolvedEndpoint.take(240),
                    "feeRemindersEnabled" to resolvedFeeReminders,
                    "reminderDaysBeforeDue" to resolvedReminderDays,
                    "overdueRemindersEnabled" to resolvedOverdueReminders,
                    "announcementPushDefaultEnabled" to resolvedAnnPushDefault,
                    "updatedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (maintenanceChangedOrFirst || serverSettings?.maintenanceUpdatedAt == null) {
                    payload["maintenanceUpdatedAt"] = FieldValue.serverTimestamp()
                } else {
                    payload["maintenanceUpdatedAt"] = serverSettings.maintenanceUpdatedAt!!
                }

                val action = when {
                    !prevMaint && settings.maintenanceEnabled -> "ENABLE_MAINTENANCE_MODE"
                    prevMaint && !settings.maintenanceEnabled -> "DISABLE_MAINTENANCE_MODE"
                    else -> "UPDATE_APP_STATUS"
                }
                val prevSummary = if (!serverExists && previousSettings == null) {
                    "Sin configuración previa"
                } else {
                    "Mantenimiento=$prevMaint, WhatsApp=${prevWhatsapp.ifBlank { "sin configurar" }}"
                }
                val newSummary = "Mantenimiento=${settings.maintenanceEnabled}, Retorno=${cleanReturn.ifBlank { "no definido" }}, WhatsApp=${cleanWhatsapp.ifBlank { "sin configurar" }}"

                FirestoreRepoHelpers.preserveAppSettingsExtras(serverSnap, payload)
                transaction.set(settingsRef, payload)
                transaction.set(
                    auditRef,
                    mapOf(
                        "actorUid" to adminUid,
                        "actorEmail" to actorEmail,
                        "action" to action,
                        "entityType" to "appSettings",
                        "entityId" to "main",
                        "previousSummary" to prevSummary.take(500),
                        "newSummary" to newSummary.take(500),
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appSettings/main")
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
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val settingsRef = db.collection("appSettings").document("main")
            val auditRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { transaction ->
                val serverSnap = transaction.get(settingsRef)
                val serverSettings = if (serverSnap.exists()) {
                    serverSnap.toObject(AcademySettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null

                val payload = mutableMapOf<String, Any>(
                    "timezone" to (serverSettings?.timezone?.ifBlank { "America/Lima" } ?: "America/Lima"),
                    "academyName" to (serverSettings?.academyName?.ifBlank { "Sports Athletic Lambayeque" } ?: "Sports Athletic Lambayeque"),
                    "primaryPhone" to (serverSettings?.primaryPhone.orEmpty().take(40)),
                    "pushConfigured" to (serverSettings?.pushConfigured ?: false),
                    "emailConfigured" to (serverSettings?.emailConfigured ?: false),
                    "maintenanceEnabled" to (serverSettings?.maintenanceEnabled ?: false),
                    "maintenanceMessage" to (serverSettings?.maintenanceMessage ?: MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE).take(800),
                    "maintenanceEstimatedReturn" to (serverSettings?.maintenanceEstimatedReturn.orEmpty().take(120)),
                    "maintenanceUpdatedByUid" to (serverSettings?.maintenanceUpdatedByUid?.ifBlank { adminUid } ?: adminUid),
                    "maintenanceUpdatedByName" to (serverSettings?.maintenanceUpdatedByName?.ifBlank { "Administración" } ?: "Administración"),
                    "whatsappNumber" to (serverSettings?.whatsappNumber.orEmpty().take(40)),
                    "whatsappInitialMessage" to (serverSettings?.whatsappInitialMessage ?: MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE).take(500),
                    "officialContactInfo" to (serverSettings?.officialContactInfo.orEmpty().take(300)),
                    "defaultMonthlyFeePen" to defaultMonthlyFeePen,
                    "defaultFeeDueDay" to defaultFeeDueDay,
                    "sportsTopsVisibleToStudents" to sportsTopsVisibleToStudents,
                    "sportsTopsVisibleToTeachers" to sportsTopsVisibleToTeachers,
                    "izipayEnabled" to izipayEnabled,
                    "izipayEnvironment" to izipayEnvironment.trim().ifBlank { "PRODUCTION" }.take(24),
                    "izipayMerchantId" to izipayMerchantId.trim().take(80),
                    "izipayPublicKey" to izipayPublicKey.trim().take(180),
                    "izipayEndpoint" to izipayEndpoint.trim().ifBlank {
                        "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"
                    }.take(240),
                    "feeRemindersEnabled" to (serverSettings?.feeRemindersEnabled ?: true),
                    "reminderDaysBeforeDue" to (serverSettings?.reminderDaysBeforeDue?.coerceIn(1L, 14L) ?: 3L),
                    "overdueRemindersEnabled" to (serverSettings?.overdueRemindersEnabled ?: true),
                    "announcementPushDefaultEnabled" to (serverSettings?.announcementPushDefaultEnabled ?: true),
                    "updatedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (serverSettings?.maintenanceUpdatedAt != null) {
                    payload["maintenanceUpdatedAt"] = serverSettings.maintenanceUpdatedAt!!
                }
                FirestoreRepoHelpers.preserveAppSettingsExtras(serverSnap, payload)
                transaction.set(settingsRef, payload)
                transaction.set(
                    auditRef,
                    mapOf(
                        "actorUid" to adminUid,
                        "actorEmail" to actorEmail,
                        "action" to "UPDATE_FINANCE_AND_TOPS_CONFIG",
                        "entityType" to "appSettings",
                        "entityId" to "main",
                        "newSummary" to "Cuota=S/$defaultMonthlyFeePen, Día=$defaultFeeDueDay, TopsAlum=$sportsTopsVisibleToStudents, Izipay=$izipayEnabled ($izipayEnvironment)",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appSettings/main")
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
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val settingsRef = db.collection("appSettings").document("main")
            val auditRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { transaction ->
                val serverSnap = transaction.get(settingsRef)
                val serverSettings = if (serverSnap.exists()) {
                    serverSnap.toObject(AcademySettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null

                val payload = mutableMapOf<String, Any>(
                    "timezone" to (serverSettings?.timezone?.ifBlank { "America/Lima" } ?: "America/Lima"),
                    "academyName" to (serverSettings?.academyName?.ifBlank { "Sports Athletic Lambayeque" } ?: "Sports Athletic Lambayeque"),
                    "primaryPhone" to (serverSettings?.primaryPhone.orEmpty().take(40)),
                    "pushConfigured" to (serverSettings?.pushConfigured ?: false),
                    "emailConfigured" to (serverSettings?.emailConfigured ?: false),
                    "maintenanceEnabled" to (serverSettings?.maintenanceEnabled ?: false),
                    "maintenanceMessage" to (serverSettings?.maintenanceMessage ?: MaintenancePolicy.DEFAULT_MAINTENANCE_MESSAGE).take(800),
                    "maintenanceEstimatedReturn" to (serverSettings?.maintenanceEstimatedReturn.orEmpty().take(120)),
                    "maintenanceUpdatedByUid" to (serverSettings?.maintenanceUpdatedByUid?.ifBlank { adminUid } ?: adminUid),
                    "maintenanceUpdatedByName" to (serverSettings?.maintenanceUpdatedByName?.ifBlank { "Administración" } ?: "Administración"),
                    "whatsappNumber" to (serverSettings?.whatsappNumber.orEmpty().take(40)),
                    "whatsappInitialMessage" to (serverSettings?.whatsappInitialMessage ?: MaintenancePolicy.DEFAULT_WHATSAPP_ENROLLMENT_MESSAGE).take(500),
                    "officialContactInfo" to (serverSettings?.officialContactInfo.orEmpty().take(300)),
                    "defaultMonthlyFeePen" to (serverSettings?.defaultMonthlyFeePen?.takeIf { it > 0.0 } ?: 70.0),
                    "defaultFeeDueDay" to (serverSettings?.defaultFeeDueDay?.takeIf { it in 1L..28L } ?: 10L),
                    "sportsTopsVisibleToStudents" to (serverSettings?.sportsTopsVisibleToStudents ?: true),
                    "sportsTopsVisibleToTeachers" to (serverSettings?.sportsTopsVisibleToTeachers ?: true),
                    "izipayEnabled" to (serverSettings?.izipayEnabled ?: false),
                    "izipayEnvironment" to (serverSettings?.izipayEnvironment?.ifBlank { "PRODUCTION" } ?: "PRODUCTION"),
                    "izipayMerchantId" to (serverSettings?.izipayMerchantId.orEmpty().take(80)),
                    "izipayPublicKey" to (serverSettings?.izipayPublicKey.orEmpty().take(180)),
                    "izipayEndpoint" to (serverSettings?.izipayEndpoint?.ifBlank {
                        "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"
                    } ?: "https://api.micuentaweb.pe/api-payment/V4/Charge/CreatePayment"),
                    "feeRemindersEnabled" to feeRemindersEnabled,
                    "reminderDaysBeforeDue" to clampedDays,
                    "overdueRemindersEnabled" to overdueRemindersEnabled,
                    "announcementPushDefaultEnabled" to announcementPushDefaultEnabled,
                    "updatedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (serverSettings?.maintenanceUpdatedAt != null) {
                    payload["maintenanceUpdatedAt"] = serverSettings.maintenanceUpdatedAt!!
                }
                FirestoreRepoHelpers.preserveAppSettingsExtras(serverSnap, payload)
                transaction.set(settingsRef, payload)
                transaction.set(
                    auditRef,
                    mapOf(
                        "actorUid" to adminUid,
                        "actorEmail" to actorEmail,
                        "action" to "UPDATE_NOTIFICATION_REMINDER_CONFIG",
                        "entityType" to "appSettings",
                        "entityId" to "main",
                        "newSummary" to "Recordatorios=$feeRemindersEnabled (${clampedDays}d antes), Vencidas=$overdueRemindersEnabled, PushAvisosDefault=$announcementPushDefaultEnabled",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appSettings/main")
            Result.failure(e)
        }
    }

    /**
     * Strictly idempotent initialization of `appSettings/main` for authorized ADMIN/SUPER_ADMIN.
     * NEVER overwrites an existing document or clears previously configured settings.
     * Differentiates write operations and failure reporting between `appSettings/main` and `auditLogs`,
     * avoiding misattributing audit log permission issues to `appSettings/main`.
     * Returns `Result.success(true)` when created, or `Result.success(false)` when it already existed.
     */
    suspend fun initializeAppSettingsIfMissing(actorName: String = ""): Result<Boolean> {
        val adminUid = try {
            requireUid()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
        val resolvedActorName = actorName.trim().ifBlank {
            auth.currentUser?.displayName?.trim().orEmpty().ifBlank { "Administración" }
        }
        val settingsRef = db.collection("appSettings").document("main")
        val auditRef = db.collection("auditLogs").document(newId("log"))

        val created = try {
            db.runTransaction { transaction ->
                val existingSnap = transaction.get(settingsRef)
                if (existingSnap.exists()) {
                    return@runTransaction false
                }
                val payload = buildSafeInitialAppSettingsPayload(
                    adminUid = adminUid,
                    actorName = resolvedActorName
                ).toMutableMap()
                payload["maintenanceUpdatedAt"] = FieldValue.serverTimestamp()
                payload["updatedAt"] = FieldValue.serverTimestamp()
                transaction.set(settingsRef, payload)
                true
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "appSettings/main")
            return Result.failure(e)
        }

        if (created) {
            try {
                auditRef.set(
                    mapOf(
                        "actorUid" to adminUid,
                        "actorEmail" to actorEmail,
                        "action" to "INIT_APP_SETTINGS",
                        "entityType" to "appSettings",
                        "entityId" to "main",
                        "previousSummary" to "Documento inexistente",
                        "newSummary" to "Inicialización segura: maintenanceEnabled=false, parentPortalEnabled=false, izipayEnabled=false, whatsappNumber=sin configurar",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, "auditLogs")
                Log.w("AcademyOpsRepo", "appSettings/main inicializado pero falló registro en auditLogs: ${e.message}")
            }
        }

        return Result.success(created)
    }

    companion object {
        /**
         * Pure safe default payload for creating `appSettings/main` when missing.
         * Never invents a WhatsApp phone number and keeps all launch/payment flags disabled.
         */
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
