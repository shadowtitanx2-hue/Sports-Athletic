package com.example.viewmodel

import android.util.Log
import com.example.data.AcademyOperationsRepository
import com.example.data.FinanceRepository
import com.example.data.SportsPerformanceRepository
import com.example.model.AchievementCategory
import com.example.model.AttendanceRecord
import com.example.model.DocumentCategory
import com.example.model.FeeStatus
import com.example.model.InstitutionalDocument
import com.example.model.IzipayTransaction
import com.example.model.NotificationDispatchLog
import com.example.model.PaymentMethodType
import com.example.model.SportEvaluation
import com.example.model.SportIncident
import com.example.model.SportsTopEntry
import com.example.model.StudentAchievement
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.StudentRequest
import com.example.model.StudentRequestStatus
import com.example.model.StudentRequestType
import com.example.model.TargetAudience
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserNotification
import com.example.model.UserRole
import com.example.security.CloudFunctionsGateway
import com.example.security.CreateIzipaySessionRequest
import com.example.security.CreateIzipaySessionResponse
import com.example.security.FirebaseCloudFunctionsGateway
import com.example.security.IzipayBackOfficeDraft
import com.example.security.IzipayConfigStatusSummary
import com.example.security.IzipayConfigValidator
import com.example.security.SaveIzipayCredentialsRequest
import com.example.security.VerifyIzipayPaymentRequest
import com.example.security.VerifyIzipayPaymentResponse
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface IzipayCheckoutUiState {
    data object Idle : IzipayCheckoutUiState
    data class CreatingSession(val fee: StudentFee) : IzipayCheckoutUiState
    data class ReadyForWebCheckout(val fee: StudentFee, val session: CreateIzipaySessionResponse) : IzipayCheckoutUiState
    data class VerifyingPayment(val fee: StudentFee) : IzipayCheckoutUiState
    data class VerifiedResult(val result: VerifyIzipayPaymentResponse) : IzipayCheckoutUiState
    data class PendingConfigurationOrError(val fee: StudentFee, val message: String, val isPendingConfig: Boolean) : IzipayCheckoutUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class AcademyExpansionCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val perfRepo: SportsPerformanceRepository,
    private val financeRepo: FinanceRepository,
    private val opsRepo: AcademyOperationsRepository,
    private val functionsGateway: CloudFunctionsGateway = FirebaseCloudFunctionsGateway(),
    private val onFeedback: (String) -> Unit,
    private val guardianUidsForStudents: (Collection<String>) -> List<String> = { emptyList() },
    private val effectiveGroupIdFlow: Flow<String>? = null
) {
    private val uid: String = currentUser.userId
    private val role: UserRole = currentUser.parsedRole
    private val isAdmin: Boolean = role.isAdminAccess

    private fun <T> Flow<T>.toSafeState(
        label: String,
        initial: UiState<T> = UiState.Loading
    ): StateFlow<UiState<T>> =
        toSafeSessionState(scope, uid, "ExpansionCoord", label, initial)

    val evaluationsState: StateFlow<UiState<List<SportEvaluation>>> =
        perfRepo.observeEvaluations(role, uid).toSafeState("evaluaciones")

    val trainingPlansState: StateFlow<UiState<List<TrainingPlan>>> =
        if (role == UserRole.STUDENT && effectiveGroupIdFlow != null) {
            effectiveGroupIdFlow
                .map { it.trim() }
                .distinctUntilChanged()
                .flatMapLatest { resolvedGroupId ->
                    if (resolvedGroupId.isBlank()) flowOf(emptyList())
                    else perfRepo.observeTrainingPlans(role, uid, resolvedGroupId)
                }
                .toSafeState("planificación")
        } else {
            perfRepo.observeTrainingPlans(role, uid, currentUser.groupId).toSafeState("planificación")
        }

    val incidentsState: StateFlow<UiState<List<SportIncident>>> =
        perfRepo.observeIncidents(role, uid).toSafeState("incidencias")

    val achievementsState: StateFlow<UiState<List<StudentAchievement>>> =
        perfRepo.observeAchievements(role, uid).toSafeState("logros")

    val studentRequestsState: StateFlow<UiState<List<StudentRequest>>> =
        perfRepo.observeStudentRequests(role, uid).toSafeState("solicitudes")

    val documentsState: StateFlow<UiState<List<InstitutionalDocument>>> =
        perfRepo.observeDocuments(role).toSafeState("documentos")

    val userNotificationsState: StateFlow<UiState<List<UserNotification>>> =
        perfRepo.observeUserNotifications(role, uid).toSafeState("notificaciones")

    val notificationDispatchLogsState: StateFlow<UiState<List<NotificationDispatchLog>>> =
        perfRepo.observeNotificationDispatchLogs(role).toSafeState("registros push", initial = UiState.Success(emptyList()))

    val sportsTopsState: StateFlow<UiState<List<SportsTopEntry>>> =
        perfRepo.observeSportsTops(role).toSafeState("rankings")

    val studentFeesState: StateFlow<UiState<List<StudentFee>>> =
        financeRepo.observeStudentFees(role, uid).toSafeState("cuotas")

    val izipayTransactionsState: StateFlow<UiState<List<IzipayTransaction>>> =
        financeRepo.observeIzipayTransactions(role, uid).toSafeState("transacciones Izipay")

    val izipayConfigStatusState: StateFlow<UiState<IzipayConfigStatusSummary?>> =
        financeRepo.observeIzipayConfigStatus(role).toSafeState("estado Izipay", initial = UiState.Success(null))

    private val _izipaySaving = MutableStateFlow(false)
    val izipaySaving: StateFlow<Boolean> = _izipaySaving.asStateFlow()

    private val _izipayConfigFeedback = MutableStateFlow<String?>(null)
    val izipayConfigFeedback: StateFlow<String?> = _izipayConfigFeedback.asStateFlow()

    private val _izipayCheckoutState = MutableStateFlow<IzipayCheckoutUiState>(IzipayCheckoutUiState.Idle)
    val izipayCheckoutState: StateFlow<IzipayCheckoutUiState> = _izipayCheckoutState.asStateFlow()

    fun saveEvaluation(evaluation: SportEvaluation) {
        scope.launch {
            perfRepo.saveEvaluation(evaluation).fold(
                onSuccess = { onFeedback("Evaluación deportiva guardada correctamente.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al guardar evaluación.") }
            )
        }
    }

    fun saveTrainingPlan(plan: TrainingPlan) {
        scope.launch {
            perfRepo.saveTrainingPlan(plan).fold(
                onSuccess = { onFeedback("Plan de entrenamiento guardado.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al guardar plan.") }
            )
        }
    }

    fun saveIncident(incident: SportIncident) {
        scope.launch {
            perfRepo.saveIncident(incident).fold(
                onSuccess = { onFeedback("Incidencia deportiva registrada.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al registrar incidencia.") }
            )
        }
    }

    fun grantAchievement(
        studentUid: String,
        studentName: String,
        groupId: String,
        disciplineId: String,
        title: String,
        description: String,
        category: AchievementCategory,
        periodLabel: String
    ) {
        scope.launch {
            perfRepo.grantAchievement(
                studentUid = studentUid,
                studentName = studentName,
                groupId = groupId,
                disciplineId = disciplineId,
                title = title,
                description = description,
                category = category,
                periodLabel = periodLabel,
                awardedByName = currentUser.fullName
            ).fold(
                onSuccess = { onFeedback("Reconocimiento otorgado a $studentName.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al otorgar reconocimiento.") }
            )
        }
    }

    fun submitStudentRequest(
        type: StudentRequestType,
        subject: String,
        details: String,
        relatedDate: String
    ) {
        scope.launch {
            perfRepo.submitStudentRequest(
                studentName = currentUser.fullName,
                groupId = currentUser.groupId,
                type = type,
                subject = subject,
                details = details,
                relatedDate = relatedDate
            ).fold(
                onSuccess = { onFeedback("Solicitud enviada a administración.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al enviar solicitud.") }
            )
        }
    }

    fun reviewStudentRequest(
        request: StudentRequest,
        newStatus: StudentRequestStatus,
        resolutionNotes: String
    ) {
        if (!isAdmin) return
        scope.launch {
            perfRepo.reviewStudentRequest(request, newStatus, resolutionNotes, currentUser.fullName).fold(
                onSuccess = { onFeedback("Solicitud actualizada a ${newStatus.spanishLabel}.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al revisar solicitud.") }
            )
        }
    }

    fun saveInstitutionalDocument(
        title: String,
        summary: String,
        contentBody: String,
        category: DocumentCategory,
        audience: TargetAudience,
        externalUrl: String,
        versionLabel: String,
        active: Boolean,
        existingId: String = ""
    ) {
        if (!isAdmin) return
        scope.launch {
            perfRepo.saveInstitutionalDocument(
                title, summary, contentBody, category, audience, externalUrl, versionLabel, active, existingId
            ).fold(
                onSuccess = { onFeedback("Documento institucional guardado.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al guardar documento.") }
            )
        }
    }

    fun markNotificationRead(notificationId: String) {
        scope.launch {
            perfRepo.markNotificationRead(notificationId)
        }
    }

    fun markAllNotificationsRead() {
        val current = (userNotificationsState.value as? UiState.Success)?.data ?: emptyList()
        val unread = current.filter { !it.isRead }
        if (unread.isEmpty()) return
        scope.launch {
            perfRepo.markAllNotificationsRead(unread).fold(
                onSuccess = { count ->
                    if (count > 0) onFeedback("$count notificaciones marcadas como leídas.")
                },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al marcar notificaciones.") }
            )
        }
    }

    fun recomputeSportsTops(
        students: List<StudentProfile>,
        groups: List<TrainingGroup>,
        attendance: List<AttendanceRecord>,
        periodLabel: String,
        visibleToStudents: Boolean,
        visibleToTeachers: Boolean
    ) {
        if (!isAdmin) return
        val evals = (evaluationsState.value as? UiState.Success)?.data ?: emptyList()
        val achs = (achievementsState.value as? UiState.Success)?.data ?: emptyList()
        scope.launch {
            perfRepo.recomputeAndPublishSportsTops(
                students = students,
                groups = groups,
                attendance = attendance,
                evaluations = evals,
                achievements = achs,
                periodLabel = periodLabel,
                visibleToStudents = visibleToStudents,
                visibleToTeachers = visibleToTeachers
            ).fold(
                onSuccess = { count -> onFeedback("Rankings SPORTS TOPS actualizados ($count deportistas).") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al recalcular rankings.") }
            )
        }
    }

    fun generateMonthlyFees(
        students: List<StudentProfile>,
        month: Int,
        year: Int,
        baseAmountPen: Double,
        discountAmountPen: Double,
        discountReason: String,
        isScholarshipExempt: Boolean,
        dueDay: Int
    ) {
        if (!isAdmin) return
        scope.launch {
            val guardiansByStudent = students
                .map { it.userId.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .associateWith { stuUid -> guardianUidsForStudents(listOf(stuUid)) }
                .filterValues { it.isNotEmpty() }
            financeRepo.generateFeesForStudents(
                students = students,
                month = month,
                year = year,
                baseAmountPen = baseAmountPen,
                discountAmountPen = discountAmountPen,
                discountReason = discountReason,
                isScholarshipExempt = isScholarshipExempt,
                dueDay = dueDay,
                linkedGuardianUidsByStudent = guardiansByStudent
            ).fold(
                onSuccess = { created ->
                    onFeedback(
                        if (created > 0) "Se generaron $created cuotas para el periodo $month/$year."
                        else "Los alumnos seleccionados ya tienen cuota generada para $month/$year."
                    )
                },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al generar cuotas.") }
            )
        }
    }

    fun updateFeeTerms(
        fee: StudentFee,
        originalAmountPen: Double,
        discountAmountPen: Double,
        discountReason: String,
        isScholarshipExempt: Boolean,
        dueDate: String
    ) {
        if (!isAdmin) return
        scope.launch {
            financeRepo.updateFeeTerms(fee, originalAmountPen, discountAmountPen, discountReason, isScholarshipExempt, dueDate).fold(
                onSuccess = { onFeedback("Condiciones de cuota actualizadas.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al actualizar cuota.") }
            )
        }
    }

    fun recordAdminFeeDecision(
        fee: StudentFee,
        approveAsPaid: Boolean,
        paymentMethod: PaymentMethodType,
        transactionRef: String,
        rejectionReason: String = ""
    ) {
        if (!isAdmin) return
        scope.launch {
            financeRepo.recordAdminFeeDecision(
                fee = fee,
                approveAsPaid = approveAsPaid,
                paymentMethod = paymentMethod,
                transactionRef = transactionRef,
                adminName = currentUser.fullName,
                rejectionReason = rejectionReason,
                linkedGuardianUids = guardianUidsForStudents(listOf(fee.studentUid))
            ).fold(
                onSuccess = {
                    onFeedback(if (approveAsPaid) "Pago confirmado y notificado." else "Comprobante rechazado y notificado.")
                },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al procesar pago.") }
            )
        }
    }

    fun submitStudentReceipt(
        fee: StudentFee,
        paymentMethod: PaymentMethodType,
        transactionRef: String,
        receiptNote: String
    ) {
        if (role != UserRole.STUDENT) return
        if (fee.status == FeeStatus.PAGADO.name || fee.status == FeeStatus.EN_REVISION.name) {
            onFeedback("Esta mensualidad ya no requiere comprobante.")
            return
        }
        scope.launch {
            financeRepo.submitStudentPaymentReceipt(fee, paymentMethod, transactionRef, receiptNote).fold(
                onSuccess = { onFeedback("Comprobante enviado a revisión administrativa.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al enviar comprobante.") }
            )
        }
    }

    fun saveIzipayCredentials(
        draft: IzipayBackOfficeDraft,
        onComplete: (Boolean, String?) -> Unit
    ) {
        if (!isAdmin) {
            onComplete(false, "Solo SUPER_ADMIN o ADMIN autorizado puede editar credenciales de Izipay.")
            return
        }
        val currentSummary = (izipayConfigStatusState.value as? UiState.Success)?.data
        val validation = IzipayConfigValidator.validate(draft, currentSummary)
        if (!validation.isValid) {
            onComplete(false, validation.errors.first())
            return
        }
        if (!functionsGateway.isEnabled()) {
            val msg = "Las credenciales secretas (Contraseña REST y Clave HMAC-SHA-256) nunca se guardan en Android ni en Firestore público. Habilita y despliega backend-functions (Plan Blaze) para almacenarlas cifradas en el servidor."
            _izipayConfigFeedback.value = msg
            onFeedback(msg)
            onComplete(false, msg)
            return
        }
        scope.launch {
            _izipaySaving.value = true
            _izipayConfigFeedback.value = null
            functionsGateway.saveIzipayCredentials(
                SaveIzipayCredentialsRequest(
                    shopId = draft.shopId.trim(),
                    activeEnvironment = draft.activeEnvironment.name,
                    enabled = draft.enabled,
                    apiEndpoint = draft.apiEndpoint.trim(),
                    checkoutUrl = draft.checkoutUrl.trim(),
                    testPublicKey = draft.testPublicKey.trim(),
                    testPassword = draft.testPasswordInput.trim(),
                    testHmacKey = draft.testHmacKeyInput.trim(),
                    prodPublicKey = draft.prodPublicKey.trim(),
                    prodPassword = draft.prodPasswordInput.trim(),
                    prodHmacKey = draft.prodHmacKeyInput.trim(),
                    clearTestSecrets = draft.clearTestSecrets,
                    clearProdSecrets = draft.clearProdSecrets
                )
            ).fold(
                onSuccess = { summary ->
                    _izipaySaving.value = false
                    val msg = "Credenciales Izipay (${summary.activeEnvironment}) guardadas en el servidor. Estado: ${summary.overallStatus}."
                    _izipayConfigFeedback.value = msg
                    onFeedback(msg)
                    onComplete(true, null)
                },
                onFailure = { err ->
                    _izipaySaving.value = false
                    val msg = err.localizedMessage ?: "No se pudieron guardar las credenciales seguras en el servidor."
                    _izipayConfigFeedback.value = msg
                    onFeedback(msg)
                    onComplete(false, msg)
                }
            )
        }
    }

    fun clearIzipayConfigFeedback() {
        _izipayConfigFeedback.value = null
    }

    fun saveFinancialAndTopsConfig(
        defaultMonthlyFeePen: Double,
        defaultFeeDueDay: Long,
        sportsTopsVisibleToStudents: Boolean,
        sportsTopsVisibleToTeachers: Boolean,
        izipayEnabled: Boolean,
        izipayEnvironment: String,
        izipayMerchantId: String,
        izipayPublicKey: String,
        izipayEndpoint: String
    ) {
        if (!isAdmin) return
        scope.launch {
            opsRepo.saveFinancialAndTopsSettings(
                defaultMonthlyFeePen = defaultMonthlyFeePen,
                defaultFeeDueDay = defaultFeeDueDay,
                sportsTopsVisibleToStudents = sportsTopsVisibleToStudents,
                sportsTopsVisibleToTeachers = sportsTopsVisibleToTeachers,
                izipayEnabled = izipayEnabled,
                izipayEnvironment = izipayEnvironment,
                izipayMerchantId = izipayMerchantId,
                izipayPublicKey = izipayPublicKey,
                izipayEndpoint = izipayEndpoint
            ).fold(
                onSuccess = { onFeedback("Configuración financiera y Sports Tops guardada.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al guardar configuración.") }
            )
        }
    }

    fun saveNotificationReminderSettings(
        feeRemindersEnabled: Boolean,
        reminderDaysBeforeDue: Long,
        overdueRemindersEnabled: Boolean,
        announcementPushDefaultEnabled: Boolean
    ) {
        if (!isAdmin) return
        scope.launch {
            opsRepo.saveNotificationReminderSettings(
                feeRemindersEnabled = feeRemindersEnabled,
                reminderDaysBeforeDue = reminderDaysBeforeDue,
                overdueRemindersEnabled = overdueRemindersEnabled,
                announcementPushDefaultEnabled = announcementPushDefaultEnabled
            ).fold(
                onSuccess = { onFeedback("Configuración de recordatorios y push guardada.") },
                onFailure = { onFeedback(it.localizedMessage ?: "Error al guardar recordatorios.") }
            )
        }
    }

    fun initiateIzipayCheckout(fee: StudentFee, izipayEnabledInSettings: Boolean) {
        if (fee.status == FeeStatus.PAGADO.name || fee.status == FeeStatus.EN_REVISION.name) {
            onFeedback("Esta mensualidad ya no requiere pago.")
            return
        }
        if (!izipayEnabledInSettings) {
            _izipayCheckoutState.value = IzipayCheckoutUiState.PendingConfigurationOrError(
                fee = fee,
                message = "La pasarela Izipay está preparada en arquitectura V4, pero aún está desactivada o pendiente de configuración comercial por Administración.",
                isPendingConfig = true
            )
            return
        }
        if (!functionsGateway.isEnabled()) {
            _izipayCheckoutState.value = IzipayCheckoutUiState.PendingConfigurationOrError(
                fee = fee,
                message = "Cloud Functions (createIzipayPaymentSession / verifyIzipayPayment) aún no están habilitadas en este entorno (requiere plan Blaze y credenciales reales de Back Office Vendedor). Usa el registro de comprobante para revisión administrativa mientras tanto.",
                isPendingConfig = true
            )
            return
        }
        scope.launch {
            _izipayCheckoutState.value = IzipayCheckoutUiState.CreatingSession(fee)
            functionsGateway.createIzipayPaymentSession(CreateIzipaySessionRequest(fee.id)).fold(
                onSuccess = { session ->
                    _izipayCheckoutState.value = IzipayCheckoutUiState.ReadyForWebCheckout(fee, session)
                },
                onFailure = { err ->
                    _izipayCheckoutState.value = IzipayCheckoutUiState.PendingConfigurationOrError(
                        fee = fee,
                        message = err.localizedMessage ?: "No se pudo iniciar la sesión de pago Izipay.",
                        isPendingConfig = err is com.example.security.CloudFunctionsNotDeployedException ||
                            err.localizedMessage?.contains("pendiente de configuración", ignoreCase = true) == true
                    )
                }
            )
        }
    }

    fun verifyIzipayReturn(fee: StudentFee, orderId: String, krAnswer: String, krHash: String) {
        scope.launch {
            _izipayCheckoutState.value = IzipayCheckoutUiState.VerifyingPayment(fee)
            functionsGateway.verifyIzipayPayment(
                VerifyIzipayPaymentRequest(
                    feeId = fee.id,
                    orderId = orderId,
                    krAnswer = krAnswer,
                    krHash = krHash
                )
            ).fold(
                onSuccess = { res ->
                    _izipayCheckoutState.value = IzipayCheckoutUiState.VerifiedResult(res)
                    onFeedback(res.message)
                },
                onFailure = { err ->
                    _izipayCheckoutState.value = IzipayCheckoutUiState.PendingConfigurationOrError(
                        fee = fee,
                        message = err.localizedMessage ?: "Error al verificar la firma HMAC de Izipay.",
                        isPendingConfig = false
                    )
                }
            )
        }
    }

    fun dismissIzipayCheckout() {
        _izipayCheckoutState.value = IzipayCheckoutUiState.Idle
    }
}
