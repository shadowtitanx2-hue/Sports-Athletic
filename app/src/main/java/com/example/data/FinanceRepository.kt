package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AcademyEvent
import com.example.model.ClassSession
import com.example.model.FeeStatus
import com.example.model.IzipayTransaction
import com.example.model.NotificationCategory
import com.example.model.PaymentMethodType
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TrainingPlan
import com.example.model.UnifiedCalendarItem
import com.example.model.UserRole
import com.example.security.IzipayConfigStatusSummary
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import com.example.util.LimaTime
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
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
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sesión requerida.")

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    private inline fun <reified T> observeQuery(
        path: String,
        crossinline buildQuery: () -> Query
    ): Flow<List<T>> = flow {
        val uid = requireUid()
        emitAll(
            buildQuery().snapshots()
                .map { it.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Strict RBAC isolation: Teachers and Guests NEVER receive or query financial fees.
     */
    fun observeStudentFees(role: UserRole, uid: String): Flow<List<StudentFee>> = when {
        role.isAdminAccess -> observeQuery("studentFees") { db.collection("studentFees") }
        role == UserRole.STUDENT -> observeQuery("studentFees") { db.collection("studentFees").whereEqualTo("studentUid", uid) }
        else -> flowOf(emptyList())
    }

    /**
     * Strict RBAC isolation: Teachers and Guests NEVER access Izipay transactions.
     */
    fun observeIzipayTransactions(role: UserRole, uid: String): Flow<List<IzipayTransaction>> = when {
        role.isAdminAccess -> observeQuery("izipayTransactions") { db.collection("izipayTransactions") }
        role == UserRole.STUDENT -> observeQuery("izipayTransactions") { db.collection("izipayTransactions").whereEqualTo("studentUid", uid) }
        else -> flowOf(emptyList())
    }

    /**
     * Reads ONLY sanitized non-secret configuration status for SUPER_ADMIN / ADMIN.
     * Secret API passwords and HMAC keys are never stored in or returned from this document.
     */
    fun observeIzipayConfigStatus(role: UserRole): Flow<IzipayConfigStatusSummary?> {
        if (!role.isAdminAccess) return flowOf(null)
        return flow {
            val uid = requireUid()
            emitAll(
                db.collection("izipayConfigStatus").document("main")
                    .snapshots()
                    .map { snap ->
                        if (snap.exists()) {
                            snap.toObject(
                                IzipayConfigStatusSummary::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        } else null
                    }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        if (auth.currentUser?.uid == uid) {
                            handleFirestoreError(fsErr ?: error, OperationType.GET, "izipayConfigStatus/main")
                        }
                        throw error
                    }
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
        val initialStatus = if (isScholarshipExempt || finalAmount == 0.0) FeeStatus.PAGADO.name else FeeStatus.PENDIENTE.name
        val monthLabel = FinanceCalculators.monthNameEs(month.toLong())

        return try {
            val adminUid = requireUid()
            var totalCreated = 0
            // 50 students * (1 fee + 1 student notif + up to 4 guardian notifs) + 1 audit <= 301 writes (< 500 ceiling).
            students.distinctBy { it.userId }.filter { it.userId.isNotBlank() }.chunked(50).forEach { chunk ->
                val auditRef = db.collection("auditLogs").document(newId("log"))
                val chunkCreated = db.runTransaction { tx ->
                    val feeEntries = chunk.map { stu ->
                        val docId = FirestoreRepoHelpers.safeDocId(
                            "fee",
                            year.toString(),
                            month.toString().padStart(2, '0'),
                            stu.userId
                        )
                        val feeRef = db.collection("studentFees").document(docId)
                        val guardianUids = linkedGuardianUidsByStudent[stu.userId]
                            .orEmpty()
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != stu.userId }
                            .distinct()
                            .take(4)
                        Triple(stu, docId to feeRef, guardianUids)
                    }
                    // Read ALL documents before issuing any write inside the transaction.
                    val existingFeeById = feeEntries.associate { (_, pair, _) ->
                        pair.first to tx.get(pair.second).exists()
                    }
                    val notifRefsToCheck = buildList {
                        feeEntries.forEach { (stu, pair, guardianUids) ->
                            val docId = pair.first
                            if (existingFeeById[docId] != true) {
                                (listOf(stu.userId) + guardianUids).forEach { recipientUid ->
                                    val notifId = FirestoreRepoHelpers.safeDocId("notif_fee", docId, recipientUid)
                                    add(notifId to db.collection("userNotifications").document(notifId))
                                }
                            }
                        }
                    }
                    val existingNotifById = notifRefsToCheck.associate { (notifId, ref) ->
                        notifId to tx.get(ref).exists()
                    }

                    var createdInChunk = 0
                    feeEntries.forEach { (stu, pair, guardianUids) ->
                        val (docId, ref) = pair
                        if (existingFeeById[docId] != true) {
                            createdInChunk++
                            val payload = mutableMapOf<String, Any>(
                                "studentUid" to stu.userId,
                                "studentName" to stu.fullName.ifBlank { "Deportista" },
                                "groupId" to stu.groupId,
                                "groupName" to stu.groupName,
                                "month" to month.toLong(),
                                "year" to year.toLong(),
                                "originalAmountPen" to baseAmountPen,
                                "discountAmountPen" to discountAmountPen.coerceIn(0.0, baseAmountPen),
                                "discountReason" to discountReason.trim().take(200),
                                "isScholarshipExempt" to isScholarshipExempt,
                                "finalAmountPen" to finalAmount,
                                "dueDate" to dueDate,
                                "status" to initialStatus,
                                "paidAtLabel" to if (isScholarshipExempt) FinanceCalculators.todayLimaIso() else "",
                                "paymentMethod" to if (isScholarshipExempt) PaymentMethodType.SCHOLARSHIP_EXEMPT.name else PaymentMethodType.NONE.name,
                                "transactionRef" to "",
                                "receiptNote" to "",
                                "confirmedByUid" to if (isScholarshipExempt) adminUid else "",
                                "confirmedByName" to if (isScholarshipExempt) "Beca / Exoneración" else "",
                                "rejectionReason" to "",
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            tx.set(ref, payload)
                            val studentLabel = stu.fullName.ifBlank { "Deportista" }
                            (listOf(stu.userId) + guardianUids).forEach { recipientUid ->
                                val notifId = FirestoreRepoHelpers.safeDocId("notif_fee", docId, recipientUid)
                                if (existingNotifById[notifId] != true) {
                                    val isGuardian = recipientUid != stu.userId
                                    val msg = when {
                                        isScholarshipExempt && isGuardian ->
                                            "Se registró la beca/exoneración de $studentLabel para $monthLabel $year."
                                        isScholarshipExempt ->
                                            "Se registró tu beca/exoneración para $monthLabel $year."
                                        isGuardian ->
                                            "Cuota pendiente de $studentLabel por S/ ${"%.2f".format(finalAmount)} (vence $dueDate)."
                                        else ->
                                            "Cuota de S/ ${"%.2f".format(finalAmount)} con vencimiento el $dueDate."
                                    }
                                    tx.set(
                                        db.collection("userNotifications").document(notifId),
                                        mapOf(
                                            "recipientUid" to recipientUid,
                                            "title" to "Nueva cuota $monthLabel $year",
                                            "message" to msg,
                                            "category" to NotificationCategory.FINANCIAL.name,
                                            "isRead" to false,
                                            "relatedEntityType" to "studentFees",
                                            "relatedEntityId" to docId,
                                            "eventDateLabel" to dueDate,
                                            "dedupeKey" to notifId,
                                            "targetTab" to "payments",
                                            "deepLinkEntityId" to docId,
                                            "createdAt" to FieldValue.serverTimestamp()
                                        )
                                    )
                                }
                            }
                        }
                    }
                    if (createdInChunk > 0) {
                        tx.set(
                            auditRef,
                            FirestoreRepoHelpers.auditPayload(
                                auth = auth,
                                actorUid = adminUid,
                                action = "GENERATE_STUDENT_FEES",
                                entityType = "studentFees",
                                entityId = "batch_${year}_$month",
                                newSummary = "Generadas $createdInChunk cuotas $monthLabel $year (S/ $finalAmount)"
                            )
                        )
                    }
                    createdInChunk
                }.await()
                totalCreated += chunkCreated
            }
            Result.success(totalCreated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "studentFees")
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
            val adminUid = requireUid()
            val batch = db.batch()
            val updates = mutableMapOf<String, Any>(
                "originalAmountPen" to originalAmountPen.coerceAtLeast(0.0),
                "discountAmountPen" to discountAmountPen.coerceIn(0.0, originalAmountPen.coerceAtLeast(0.0)),
                "discountReason" to discountReason.trim().take(200),
                "isScholarshipExempt" to isScholarshipExempt,
                "finalAmountPen" to finalAmount,
                "dueDate" to dueDate.trim(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isScholarshipExempt || finalAmount == 0.0) {
                updates["status"] = FeeStatus.PAGADO.name
                updates["paymentMethod"] = PaymentMethodType.SCHOLARSHIP_EXEMPT.name
                updates["paidAtLabel"] = FinanceCalculators.todayLimaIso()
                updates["confirmedByUid"] = adminUid
            }
            batch.update(db.collection("studentFees").document(fee.id), updates)
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
                    "action" to "UPDATE_FEE_TERMS",
                    "entityType" to "studentFees",
                    "entityId" to fee.id,
                    "newSummary" to "${fee.studentName}: S/ $finalAmount (beca=$isScholarshipExempt, vence=$dueDate)",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "studentFees/${fee.id}")
            Result.failure(e)
        }
    }

    suspend fun recordAdminFeeDecision(
        fee: StudentFee,
        approveAsPaid: Boolean,
        paymentMethod: PaymentMethodType,
        transactionRef: String,
        adminName: String,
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
        val today = FinanceCalculators.todayLimaIso()
        val targetStatus = if (approveAsPaid) FeeStatus.PAGADO.name else FeeStatus.RECHAZADO.name
        val recipients = (listOf(fee.studentUid) + linkedGuardianUids)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)
        val rejectionTag = System.currentTimeMillis().toString()
        val monthLabel = FinanceCalculators.monthNameEs(fee.month)
        return try {
            val adminUid = requireUid()
            val feeRef = db.collection("studentFees").document(fee.id)
            val auditRef = db.collection("auditLogs").document(newId("log"))
            db.runTransaction { tx ->
                val feeSnap = tx.get(feeRef)
                if (!feeSnap.exists()) {
                    throw IllegalStateException("La cuota seleccionada ya no existe.")
                }
                val currentStatus = feeSnap.getString("status").orEmpty()
                if (approveAsPaid && currentStatus == FeeStatus.PAGADO.name) {
                    throw com.example.util.DuplicateOperationException("Esta cuota ya se encuentra confirmada como pagada.")
                }
                val notifTargets = recipients.map { recipientUid ->
                    val notifId = if (approveAsPaid) {
                        FirestoreRepoHelpers.safeDocId("notif_pay", fee.id, targetStatus, recipientUid)
                    } else {
                        FirestoreRepoHelpers.safeDocId("notif_pay", fee.id, targetStatus, recipientUid, rejectionTag)
                    }
                    val notifRef = db.collection("userNotifications").document(notifId)
                    Triple(recipientUid, notifId, notifRef)
                }
                val existingNotifs = notifTargets.associate { (_, notifId, ref) ->
                    notifId to tx.get(ref).exists()
                }
                tx.update(
                    feeRef,
                    mapOf(
                        "status" to targetStatus,
                        "paymentMethod" to paymentMethod.name,
                        "transactionRef" to transactionRef.trim().take(120),
                        "paidAtLabel" to if (approveAsPaid) today else "",
                        "confirmedByUid" to adminUid,
                        "confirmedByName" to adminName.trim().take(140),
                        "rejectionReason" to if (approveAsPaid) "" else rejectionReason.trim().take(400),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                notifTargets.forEach { (recipientUid, notifId, notifRef) ->
                    if (existingNotifs[notifId] != true) {
                        val isGuardian = recipientUid != fee.studentUid
                        val msg = when {
                            approveAsPaid && isGuardian ->
                                "La cuota de ${fee.studentName.ifBlank { "tu vinculado" }} de $monthLabel ${fee.year} (S/ ${"%.2f".format(fee.finalAmountPen)}) fue confirmada."
                            approveAsPaid ->
                                "Tu cuota de $monthLabel ${fee.year} (S/ ${"%.2f".format(fee.finalAmountPen)}) fue confirmada."
                            isGuardian ->
                                "El comprobante de ${fee.studentName.ifBlank { "tu vinculado" }} ($monthLabel ${fee.year}) fue observado: ${rejectionReason.trim()}"
                            else ->
                                "Tu comprobante de $monthLabel ${fee.year} fue observado: ${rejectionReason.trim()}"
                        }
                        tx.set(
                            notifRef,
                            mapOf(
                                "recipientUid" to recipientUid,
                                "title" to if (approveAsPaid) "Pago confirmado" else "Comprobante rechazado",
                                "message" to msg,
                                "category" to if (approveAsPaid) NotificationCategory.PAYMENT_CONFIRMATION.name else NotificationCategory.FINANCIAL.name,
                                "isRead" to false,
                                "relatedEntityType" to "studentFees",
                                "relatedEntityId" to fee.id,
                                "eventDateLabel" to today,
                                "dedupeKey" to notifId,
                                "targetTab" to "payments",
                                "deepLinkEntityId" to fee.id,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                tx.set(
                    auditRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = adminUid,
                        action = if (approveAsPaid) "APPROVE_STUDENT_FEE" else "REJECT_STUDENT_FEE",
                        entityType = "studentFees",
                        entityId = fee.id,
                        previousSummary = currentStatus,
                        newSummary = "${fee.studentName} (${fee.month}/${fee.year}) -> $targetStatus"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "studentFees/${fee.id}")
            Result.failure(e)
        }
    }

    /**
     * Student-only receipt submission. Transitions ONLY to EN_REVISION (never PAGADO).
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
            val uid = requireUid()
            val feeRef = db.collection("studentFees").document(fee.id)
            val auditRef = db.collection("auditLogs").document(newId("log"))
            db.runTransaction { tx ->
                val feeSnap = tx.get(feeRef)
                if (!feeSnap.exists()) {
                    throw IllegalStateException("La cuota seleccionada ya no existe.")
                }
                val currentStatus = feeSnap.getString("status").orEmpty()
                if (currentStatus !in setOf(FeeStatus.PENDIENTE.name, FeeStatus.VENCIDO.name, FeeStatus.RECHAZADO.name)) {
                    throw IllegalStateException("La cuota en estado $currentStatus no admite envío de comprobante.")
                }
                tx.update(
                    feeRef,
                    mapOf(
                        "status" to FeeStatus.EN_REVISION.name,
                        "paymentMethod" to paymentMethod.name,
                        "transactionRef" to transactionRef.trim().take(120),
                        "receiptNote" to receiptNote.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    auditRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = uid,
                        action = "SUBMIT_FEE_RECEIPT",
                        entityType = "studentFees",
                        entityId = fee.id,
                        previousSummary = currentStatus,
                        newSummary = "Comprobante enviado por alumno (${transactionRef.trim().take(40)}) -> EN_REVISION"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "studentFees/${fee.id}")
            Result.failure(e)
        }
    }

    /**
     * Non-mutating validation hook delegating backend-verified Izipay confirmations to
     * [com.example.security.PaymentReconciliationValidator]. Never writes to Firestore.
     */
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
