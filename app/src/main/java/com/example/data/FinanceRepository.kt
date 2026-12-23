package com.example.data

import android.content.Context
import com.example.model.AcademyEvent
import com.example.model.ClassSession
import com.example.model.FeeStatus
import com.example.model.IzipayTransaction
import com.example.model.PaymentMethodType
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TrainingPlan
import com.example.model.UnifiedCalendarItem
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiErrorParser
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.security.IzipayConfigStatusSummary
import com.example.util.LimaTime
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

data class FinancialSummaryMetrics(
    val totalCollectedPen: Double = 0.0,
    val totalPendingPen: Double = 0.0,
    val totalOverduePen: Double = 0.0,
    val paidCount: Int = 0,
    val pendingCount: Int = 0,
    val overdueCount: Int = 0,
    val inReviewCount: Int = 0,
    val rejectedCount: Int = 0,
    val scholarshipCount: Int = 0
)

object FinanceCalculators {
    private val LIMA_TZ: TimeZone = TimeZone.getTimeZone(LimaTime.ZONE_ID)

    fun todayLimaIso(): String = LimaTime.todayDateStr()

    fun buildDueDateIso(year: Int, month: Int, dueDay: Int): String {
        val safeYear = year.coerceIn(2024, 2050)
        val safeMonth = month.coerceIn(1, 12)
        val cal = Calendar.getInstance(LIMA_TZ, Locale.US).apply {
            clear()
            set(Calendar.YEAR, safeYear)
            set(Calendar.MONTH, safeMonth - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val clampedDay = dueDay.coerceIn(1, maxDay)
        return String.format(Locale.US, "%04d-%02d-%02d", safeYear, safeMonth, clampedDay)
    }

    fun computeFinalAmountPen(
        originalAmountPen: Double,
        discountAmountPen: Double,
        isScholarshipExempt: Boolean
    ): Double {
        if (isScholarshipExempt) return 0.0
        val cleanOriginal = originalAmountPen.coerceAtLeast(0.0)
        val cleanDiscount = discountAmountPen.coerceIn(0.0, cleanOriginal)
        return ((cleanOriginal - cleanDiscount) * 100.0).roundToInt() / 100.0
    }

    fun summarize(fees: List<StudentFee>, todayIso: String = todayLimaIso()): FinancialSummaryMetrics {
        var collected = 0.0
        var pending = 0.0
        var overdue = 0.0
        var paidCount = 0
        var pendingCount = 0
        var overdueCount = 0
        var inReviewCount = 0
        var rejectedCount = 0
        var scholarshipCount = 0

        fees.forEach { fee ->
            if (fee.isScholarshipExempt) scholarshipCount++
            when (fee.effectiveStatus(todayIso)) {
                FeeStatus.PAGADO -> {
                    paidCount++
                    collected += fee.finalAmountPen
                }
                FeeStatus.VENCIDO -> {
                    overdueCount++
                    overdue += fee.finalAmountPen
                }
                FeeStatus.EN_REVISION -> {
                    inReviewCount++
                    pending += fee.finalAmountPen
                }
                FeeStatus.RECHAZADO -> {
                    rejectedCount++
                    pending += fee.finalAmountPen
                }
                FeeStatus.PENDIENTE -> {
                    pendingCount++
                    pending += fee.finalAmountPen
                }
            }
        }
        return FinancialSummaryMetrics(
            totalCollectedPen = (collected * 100.0).roundToInt() / 100.0,
            totalPendingPen = (pending * 100.0).roundToInt() / 100.0,
            totalOverduePen = (overdue * 100.0).roundToInt() / 100.0,
            paidCount = paidCount,
            pendingCount = pendingCount,
            overdueCount = overdueCount,
            inReviewCount = inReviewCount,
            rejectedCount = rejectedCount,
            scholarshipCount = scholarshipCount
        )
    }

    fun monthNameEs(month: Long): String = when (month.toInt()) {
        1 -> "Enero"
        2 -> "Febrero"
        3 -> "Marzo"
        4 -> "Abril"
        5 -> "Mayo"
        6 -> "Junio"
        7 -> "Julio"
        8 -> "Agosto"
        9 -> "Septiembre"
        10 -> "Octubre"
        11 -> "Noviembre"
        12 -> "Diciembre"
        else -> "Mes $month"
    }

    fun formatMinutes(minutes: Long): String {
        val h = (minutes / 60).toInt().coerceIn(0, 23)
        val m = (minutes % 60).toInt().coerceIn(0, 59)
        return "%02d:%02d".format(h, m)
    }

    fun buildUnifiedCalendar(
        sessions: List<ClassSession>,
        events: List<AcademyEvent>,
        trainingPlans: List<TrainingPlan>,
        fees: List<StudentFee> = emptyList(),
        tournaments: List<com.example.model.Tournament> = emptyList(),
        matches: List<com.example.model.TournamentMatch> = emptyList(),
        callUps: List<com.example.model.TeamCallUp> = emptyList(),
        evaluations: List<com.example.model.SportEvaluation> = emptyList(),
        announcements: List<com.example.model.Announcement> = emptyList(),
        challenges: List<com.example.model.AcademyChallenge> = emptyList()
    ): List<UnifiedCalendarItem> {
        val byId = LinkedHashMap<String, UnifiedCalendarItem>()
        val today = todayLimaIso()

        sessions.forEach { s ->
            val isChanged = s.parsedStatus.name == "CANCELLED" || s.parsedStatus.name == "MODIFIED"
            byId["sess_${s.id}"] = UnifiedCalendarItem(
                id = "sess_${s.id}",
                dateIso = s.sessionDate,
                timeLabel = "${formatMinutes(s.startMinutes)} - ${formatMinutes(s.endMinutes)}",
                title = "Entrenamiento · ${s.groupName}",
                subtitle = "${s.facilityName} · Coach ${s.coachName}${if (s.cancelReason.isNotBlank()) " (${s.cancelReason})" else ""}",
                typeLabel = if (isChanged) "Cambio de horario" else "Entrenamiento",
                isHighlight = isChanged,
                groupId = s.groupId,
                disciplineId = s.disciplineId,
                categoryKey = "SESSION"
            )
        }
        events.forEach { e ->
            byId["evt_${e.id}"] = UnifiedCalendarItem(
                id = "evt_${e.id}",
                dateIso = e.eventDate.take(10),
                timeLabel = "Evento",
                title = e.title,
                subtitle = "${e.location}${if (e.description.isNotBlank()) " · ${e.description.take(80)}" else ""}",
                typeLabel = "Evento / Competencia",
                isHighlight = true,
                categoryKey = "EVENT"
            )
        }
        trainingPlans.filter { !it.isTemplate && it.status != "CANCELLED" }.forEach { p ->
            byId["plan_${p.id}"] = UnifiedCalendarItem(
                id = "plan_${p.id}",
                dateIso = p.planDate.take(10),
                timeLabel = "${p.durationMinutes} min",
                title = "Plan: ${p.title}",
                subtitle = "${p.groupName} · ${p.objective.take(90)}",
                typeLabel = "Planificación",
                isHighlight = false,
                groupId = p.groupId,
                disciplineId = p.disciplineId,
                categoryKey = "PLAN"
            )
        }
        tournaments.filter { it.status != "CANCELLED" && it.startDate.isNotBlank() }.forEach { t ->
            byId["tourn_${t.id}"] = UnifiedCalendarItem(
                id = "tourn_${t.id}",
                dateIso = t.startDate.take(10),
                timeLabel = "Torneo",
                title = "Torneo: ${t.name}",
                subtitle = "${t.disciplineName}${if (t.venue.isNotBlank()) " · ${t.venue}" else ""} (${t.parsedStatus.spanishLabel})",
                typeLabel = "Torneo",
                isHighlight = true,
                disciplineId = t.disciplineId,
                categoryKey = "TOURNAMENT"
            )
        }
        matches.filter { it.status != "CANCELLED" && it.matchDate.isNotBlank() }.forEach { m ->
            byId["match_${m.id}"] = UnifiedCalendarItem(
                id = "match_${m.id}",
                dateIso = m.matchDate.take(10),
                timeLabel = m.matchTime.ifBlank { "Partido" },
                title = "${m.homeTeamName.ifBlank { "Local" }} vs ${m.awayTeamName.ifBlank { "Visita" }}",
                subtitle = "${m.tournamentName}${if (m.venue.isNotBlank()) " · ${m.venue}" else ""}",
                typeLabel = "Partido",
                isHighlight = true,
                groupId = m.homeGroupId.ifBlank { m.awayGroupId },
                disciplineId = m.disciplineId,
                categoryKey = "MATCH"
            )
        }
        callUps.filter { it.status in listOf("PUBLISHED", "CONFIRMED", "COMPLETED") && it.eventDate.isNotBlank() }.forEach { c ->
            byId["callup_${c.id}"] = UnifiedCalendarItem(
                id = "callup_${c.id}",
                dateIso = c.eventDate.take(10),
                timeLabel = c.eventTime.ifBlank { "Convocatoria" },
                title = "Convocatoria: ${c.title}",
                subtitle = "${c.groupName}${if (c.venue.isNotBlank()) " · ${c.venue}" else ""}",
                typeLabel = "Convocatoria",
                isHighlight = true,
                groupId = c.groupId,
                disciplineId = c.disciplineId,
                categoryKey = "CALLUP"
            )
        }
        evaluations.filter { it.evaluationDate.isNotBlank() }.forEach { ev ->
            byId["eval_${ev.id}"] = UnifiedCalendarItem(
                id = "eval_${ev.id}",
                dateIso = ev.evaluationDate.take(10),
                timeLabel = "Evaluación",
                title = "Evaluación · ${ev.periodLabel.ifBlank { ev.groupName }}",
                subtitle = "${ev.studentName} · Promedio ${"%.1f".format(ev.overallScore)}",
                typeLabel = "Evaluación",
                isHighlight = false,
                groupId = ev.groupId,
                disciplineId = ev.disciplineId,
                categoryKey = "EVALUATION"
            )
        }
        announcements.filter { it.active && it.affectedDate.trim().length >= 10 }.forEach { ann ->
            val dateCandidate = ann.affectedDate.trim().take(10)
            if (Regex("""\d{4}-\d{2}-\d{2}""").matches(dateCandidate)) {
                byId["ann_${ann.id}"] = UnifiedCalendarItem(
                    id = "ann_${ann.id}",
                    dateIso = dateCandidate,
                    timeLabel = "Aviso",
                    title = ann.title,
                    subtitle = ann.inferredCategory.labelEs + if (ann.affectedGroupsLabel.isNotBlank()) " · ${ann.affectedGroupsLabel}" else "",
                    typeLabel = "Comunicado",
                    isHighlight = ann.requiresAck || ann.priority == "URGENT" || ann.priority == "MANDATORY",
                    groupId = ann.targetGroupId,
                    disciplineId = ann.targetDisciplineId,
                    categoryKey = "ANNOUNCEMENT"
                )
            }
        }
        challenges.filter { it.status == "ACTIVE" && (it.startDate.trim().length >= 10 || it.endDate.trim().length >= 10) }.forEach { ch ->
            val dateCandidate = ch.startDate.trim().ifBlank { ch.endDate.trim() }.take(10)
            byId["chl_${ch.id}"] = UnifiedCalendarItem(
                id = "chl_${ch.id}",
                dateIso = dateCandidate,
                timeLabel = if (ch.endDate.isNotBlank()) "Hasta ${ch.endDate.take(10)}" else "Reto",
                title = "Reto: ${ch.title}",
                subtitle = "${ch.groupName.ifBlank { "Academia" }} · ${ch.targetMetric}",
                typeLabel = "Academy Challenge",
                isHighlight = false,
                groupId = ch.groupId,
                disciplineId = ch.disciplineId,
                categoryKey = "CHALLENGE"
            )
        }
        fees.filter { it.parsedStatus != FeeStatus.PAGADO }.forEach { f ->
            val eff = f.effectiveStatus(today)
            byId["fee_${f.id}"] = UnifiedCalendarItem(
                id = "fee_${f.id}",
                dateIso = f.dueDate.take(10),
                timeLabel = "Vencimiento",
                title = "Cuota ${monthNameEs(f.month)} ${f.year} · S/ ${"%.2f".format(f.finalAmountPen)}",
                subtitle = "Estado: ${eff.spanishLabel}",
                typeLabel = "Vencimiento de cuota",
                isHighlight = eff == FeeStatus.VENCIDO,
                groupId = f.groupId,
                categoryKey = "FEE"
            )
        }
        return byId.values.sortedWith(compareBy<UnifiedCalendarItem> { it.dateIso }.thenBy { it.timeLabel })
    }
}

class FinanceRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    private fun requireUid(): String = FirestoreRepoHelpers.requireUid(auth)

    /**
     * Strict RBAC isolation: Teachers and Guests NEVER receive or query financial fees.
     */
    fun observeStudentFees(role: UserRole, uid: String): Flow<List<StudentFee>> = when {
        role.isAdminAccess || role == UserRole.STUDENT || role == UserRole.PARENT ->
            FirestoreRepoHelpers.observeRest("finance", "payments") {
                requireUid()
                val filterStudent = if (role == UserRole.STUDENT) uid else null
                FirestoreRepoHelpers.callApi { apiProvider().getStudentFees(filterStudent) }
                    .items
                    .map(BackendMappers::toStudentFee)
            }
        else -> flowOf(emptyList())
    }

    /**
     * Strict RBAC isolation: Teachers and Guests NEVER access Izipay transactions.
     */
    fun observeIzipayTransactions(role: UserRole, @Suppress("unused") uid: String): Flow<List<IzipayTransaction>> = when {
        role.isAdminAccess || role == UserRole.STUDENT || role == UserRole.PARENT ->
            FirestoreRepoHelpers.observeRest("finance", "izipay") {
                requireUid()
                FirestoreRepoHelpers.callApi { apiProvider().getIzipayTransactions() }
                    .items
                    .map(BackendMappers::toIzipayTransaction)
            }
        else -> flowOf(emptyList())
    }

    /**
     * Reads ONLY sanitized non-secret configuration status for SUPER_ADMIN / ADMIN.
     */
    fun observeIzipayConfigStatus(role: UserRole): Flow<IzipayConfigStatusSummary?> {
        if (!role.isAdminAccess) return flowOf(null)
        return FirestoreRepoHelpers.observeRest("finance", "izipay", "settings") {
            requireUid()
            val dto = BackendApiErrorParser.requireBody(apiProvider().getIzipayStatus())
            IzipayConfigStatusSummary(
                id = "main",
                enabled = dto.liveEnabled,
                activeEnvironment = dto.environment,
                overallStatus = if (dto.available) "CONFIGURADO" else "PENDIENTE"
            )
        }
    }

    suspend fun generateFeesForStudents(
        students: List<StudentProfile>,
        month: Int,
        year: Int,
        baseAmountPen: Double,
        discountAmountPen: Double,
        discountReason: String,
        isScholarshipExempt: Boolean,
        dueDay: Int,
        linkedGuardianUidsByStudent: Map<String, List<String>> = emptyMap()
    ): Result<Int> {
        if (students.isEmpty()) {
            return Result.failure(IllegalArgumentException("Selecciona al menos un alumno para generar cuotas."))
        }
        if (baseAmountPen < 0.0 || baseAmountPen > 10000.0) {
            return Result.failure(IllegalArgumentException("Monto inválido para la cuota."))
        }
        val finalAmount = FinanceCalculators.computeFinalAmountPen(baseAmountPen, discountAmountPen, isScholarshipExempt)
        val dueDate = FinanceCalculators.buildDueDateIso(year, month, dueDay)
        val periodKey = String.format(Locale.US, "%04d-%02d", year.coerceIn(2024, 2050), month.coerceIn(1, 12))
        val monthLabel = FinanceCalculators.monthNameEs(month.toLong())
        val baseConcept = buildString {
            append("Mensualidad $monthLabel $year")
            if (isScholarshipExempt) append(" (Beca/Exonerado)")
            else if (discountReason.isNotBlank()) append(" (${discountReason.trim().take(60)})")
        }.take(160)
        // PostgreSQL CHECK (amount_pen > 0): preserve positive minimal nominal value on DB when exempt.
        val apiAmountPen = finalAmount.coerceAtLeast(0.01)

        return try {
            requireUid()
            val distinctStudents = students.distinctBy { it.userId }.filter { it.userId.isNotBlank() }
            var totalCreated = 0

            if (isScholarshipExempt || finalAmount == 0.0) {
                distinctStudents.forEach { stu ->
                    val body = mutableMapOf<String, Any?>(
                        "studentUid" to stu.userId,
                        "periodKey" to periodKey,
                        "concept" to baseConcept,
                        "amountPen" to apiAmountPen,
                        "dueDate" to dueDate
                    )
                    if (stu.groupId.isNotBlank()) body["groupId"] = stu.groupId
                    val created = FirestoreRepoHelpers.callApi("finance", "payments") {
                        apiProvider().createStudentFee(body)
                    }
                    val feeId = BackendMappers.str(created.item, "id")
                    if (feeId.isNotBlank()) {
                        totalCreated++
                        val _decision = FirestoreRepoHelpers.callApi("finance", "payments") {
                            apiProvider().decideFeePayment(
                                feeId,
                                mapOf(
                                    "decision" to "APPROVE",
                                    "idempotencyKey" to "beca_${feeId}"
                                )
                            )
                        }
                    }
                }
            } else {
                distinctStudents.chunked(500).forEach { chunk ->
                    val itemsPayload = chunk.map { stu ->
                        mutableMapOf<String, Any?>(
                            "studentUid" to stu.userId,
                            "periodKey" to periodKey,
                            "concept" to baseConcept,
                            "amountPen" to apiAmountPen,
                            "dueDate" to dueDate
                        ).apply {
                            if (stu.groupId.isNotBlank()) put("groupId", stu.groupId)
                        }
                    }
                    val resp = FirestoreRepoHelpers.callApi("finance", "payments") {
                        apiProvider().createFeesBatch(mapOf("items" to itemsPayload))
                    }
                    totalCreated += BackendMappers.lng(resp, "created", default = 0L).toInt()
                }
            }

            if (totalCreated > 0) {
                val notifyUids = distinctStudents.flatMap { stu ->
                    listOf(stu.userId) + linkedGuardianUidsByStudent[stu.userId].orEmpty()
                }.filter { it.isNotBlank() }.distinct().take(200)
                if (notifyUids.isNotEmpty()) {
                    runCatching {
                        FirestoreRepoHelpers.callApi("notifications", "inbox") {
                            apiProvider().dispatchNotifications(
                                mapOf(
                                    "targetUids" to notifyUids,
                                    "category" to "FINANCE",
                                    "title" to "Nueva cuota $monthLabel $year",
                                    "body" to if (isScholarshipExempt) {
                                        "Se registró tu beca/exoneración para $monthLabel $year."
                                    } else {
                                        "Cuota de S/ ${"%.2f".format(finalAmount)} con vencimiento el $dueDate."
                                    },
                                    "referenceType" to "studentFees"
                                )
                            )
                        }
                    }
                }
            }

            Result.success(totalCreated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateFeeTerms(
        fee: StudentFee,
        originalAmountPen: Double,
        discountAmountPen: Double,
        discountReason: String,
        isScholarshipExempt: Boolean,
        dueDate: String
    ): Result<Unit> {
        val finalAmount = FinanceCalculators.computeFinalAmountPen(originalAmountPen, discountAmountPen, isScholarshipExempt)
        return try {
            requireUid()
            val body = mutableMapOf<String, Any?>(
                "amountPen" to finalAmount.coerceAtLeast(0.01),
                "dueDate" to dueDate.trim().take(10)
            )
            if (discountReason.isNotBlank()) {
                body["concept"] = discountReason.trim().take(160)
            }
            FirestoreRepoHelpers.callApi("finance", "payments") {
                apiProvider().updateFeeTerms(fee.id, body)
            }
            if (isScholarshipExempt || finalAmount == 0.0) {
                FirestoreRepoHelpers.callApi("finance", "payments") {
                    apiProvider().decideFeePayment(
                        fee.id,
                        mapOf(
                            "decision" to "APPROVE",
                            "idempotencyKey" to "exempt_${fee.id}"
                        )
                    )
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordAdminFeeDecision(
        fee: StudentFee,
        approveAsPaid: Boolean,
        paymentMethod: PaymentMethodType,
        @Suppress("unused") transactionRef: String,
        @Suppress("unused") adminName: String,
        rejectionReason: String = "",
        linkedGuardianUids: List<String> = emptyList()
    ): Result<Unit> {
        if (approveAsPaid && paymentMethod == PaymentMethodType.IZIPAY) {
            return Result.failure(
                SecurityException(
                    "Los pagos en línea con Izipay solo pueden confirmarse mediante el backend verificado (HMAC/IPN)."
                )
            )
        }
        if (!approveAsPaid && rejectionReason.trim().length < 3) {
            return Result.failure(IllegalArgumentException("Indica el motivo del rechazo para notificar al alumno."))
        }
        return try {
            requireUid()
            // Strict schema on backend: ONLY { decision, reason?, idempotencyKey? }
            val body = linkedMapOf<String, Any?>(
                "decision" to if (approveAsPaid) "APPROVE" else "REJECT",
                "idempotencyKey" to "dec_${fee.id}_${if (approveAsPaid) "app" else "rej_${System.currentTimeMillis()}"}"
            )
            if (!approveAsPaid) {
                body["reason"] = rejectionReason.trim().take(240)
            }
            FirestoreRepoHelpers.callApi("finance", "payments") {
                apiProvider().decideFeePayment(fee.id, body)
            }
            val recipients = (listOf(fee.studentUid) + linkedGuardianUids)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(5)
            if (recipients.isNotEmpty()) {
                val monthLabel = FinanceCalculators.monthNameEs(fee.month)
                runCatching {
                    FirestoreRepoHelpers.callApi("notifications", "inbox") {
                        apiProvider().dispatchNotifications(
                            mapOf(
                                "targetUids" to recipients,
                                "category" to "FINANCE",
                                "title" to if (approveAsPaid) "Pago confirmado" else "Comprobante rechazado",
                                "body" to if (approveAsPaid) {
                                    "La cuota de ${fee.studentName.ifBlank { "deportista" }} de $monthLabel ${fee.year} (S/ ${"%.2f".format(fee.finalAmountPen)}) fue confirmada."
                                } else {
                                    "El comprobante de $monthLabel ${fee.year} fue observado: ${rejectionReason.trim()}"
                                },
                                "referenceType" to "studentFees",
                                "referenceId" to fee.id
                            )
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Student/Parent receipt submission. Transitions ONLY to EN_REVISION (never PAGADO).
     */
    suspend fun submitStudentPaymentReceipt(
        fee: StudentFee,
        paymentMethod: PaymentMethodType,
        transactionRef: String,
        receiptNote: String
    ): Result<Unit> {
        if (paymentMethod == PaymentMethodType.IZIPAY) {
            return Result.failure(
                IllegalArgumentException(
                    "Izipay en línea no se registra como comprobante manual; requiere confirmación verificada del backend."
                )
            )
        }
        if (transactionRef.trim().length < 3 || receiptNote.trim().length < 3) {
            return Result.failure(IllegalArgumentException("Ingresa el número de operación y una nota del comprobante."))
        }
        return try {
            requireUid()
            // Strict schema on backend: ONLY { paymentMethod, receiptReference, receiptUrl?, idempotencyKey? }
            val body = mapOf<String, Any?>(
                "paymentMethod" to paymentMethod.name,
                "receiptReference" to transactionRef.trim().take(120),
                "idempotencyKey" to "rcpt_${fee.id}_${transactionRef.trim().take(40)}"
            )
            FirestoreRepoHelpers.callApi("finance", "payments") {
                apiProvider().submitFeeReceipt(fee.id, body)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun validateBackendPaymentConfirmation(
        confirmation: com.example.security.ProviderPaymentConfirmation,
        expectedFeeAmountCents: Long,
        processedTransactionIds: Set<String> = emptySet(),
        currentStatus: com.example.security.PaymentOrderStatus? = null
    ): Result<com.example.security.ReconciliationDecision> =
        com.example.security.PaymentReconciliationValidator.validate(
            confirmation = confirmation,
            expectedFeeAmountCents = expectedFeeAmountCents,
            processedTransactionIds = processedTransactionIds,
            currentStatus = currentStatus
        )
}
