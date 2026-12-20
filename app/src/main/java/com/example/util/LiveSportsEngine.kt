package com.example.util

import com.example.model.AiLiveAnalysisOutput
import com.example.model.ComputedParticipantStats
import com.example.model.LiveParticipantRef
import com.example.model.LiveRankingPeriod
import com.example.model.LiveRankingStatus
import com.example.model.LiveSportsCatalog
import com.example.model.LiveSportsEvent
import com.example.model.LiveSportsSession
import com.example.model.PlayerRankingEntry
import com.example.model.PlayerRankingReport
import com.example.model.TrainingGroup
import com.example.model.UserRole
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure, deterministic processing & authorization engine for LIVE SPORTS.
 *
 * Separated pipeline:
 * 1. Capture (LiveSportsEvent with verifiable studentUid + optional jersey number)
 * 2. Processing (computeSessionStats / aggregatePeriodRankings — strictly factual)
 * 3. AI analysis generation (AiAssistantRepository via Firebase AI Logic)
 * 4. Grounding & safety validation (buildProvisionalRankingFromAi — blocks invented stats/players/traits)
 * 5. Teacher validation (PENDING_APPROVAL -> APPROVED_PUBLISHED / REJECTED)
 */
object LiveSportsEngine {

    // --- AUTHORIZATION & ISOLATION GUARDS (mirrored in firestore.rules) ---

    fun canCreateOrManageLive(
        role: UserRole,
        actorUid: String,
        targetGroup: TrainingGroup?
    ): Boolean {
        if (actorUid.isBlank() || targetGroup == null) return false
        if (role.isAdminAccess) return true
        return role == UserRole.TEACHER && targetGroup.coachUid == actorUid
    }

    fun canAccessLiveSession(
        role: UserRole,
        actorUid: String,
        session: LiveSportsSession
    ): Boolean {
        if (actorUid.isBlank()) return false
        if (role.isAdminAccess) return true
        return role == UserRole.TEACHER && session.coachUid == actorUid
    }

    fun canCorrectEvent(
        role: UserRole,
        actorUid: String,
        event: LiveSportsEvent
    ): Boolean {
        if (actorUid.isBlank()) return false
        if (role.isAdminAccess) return true
        return role == UserRole.TEACHER && event.coachUid == actorUid
    }

    fun canApproveOrRejectRanking(
        role: UserRole,
        actorUid: String,
        report: PlayerRankingReport
    ): Boolean {
        if (actorUid.isBlank()) return false
        if (report.parsedStatus == LiveRankingStatus.APPROVED_PUBLISHED) return false
        if (role.isAdminAccess) return true
        return role == UserRole.TEACHER && report.coachUid == actorUid
    }

    fun canViewRankingReport(
        role: UserRole,
        actorUid: String,
        report: PlayerRankingReport
    ): Boolean {
        if (actorUid.isBlank()) return false
        return when (role) {
            UserRole.SUPER_ADMIN, UserRole.ADMIN -> true
            UserRole.TEACHER -> report.coachUid == actorUid
            UserRole.STUDENT ->
                report.parsedStatus == LiveRankingStatus.APPROVED_PUBLISHED &&
                    actorUid in report.participantUids
            UserRole.PARENT -> false
            UserRole.GUEST -> false
        }
    }

    fun filterGroupsForLiveTeacher(
        role: UserRole,
        actorUid: String,
        allGroups: List<TrainingGroup>,
        disciplineId: String = ""
    ): List<TrainingGroup> {
        val cleanDisc = disciplineId.trim()
        return allGroups.filter { grp ->
            val allowedOwner = role.isAdminAccess || (role == UserRole.TEACHER && grp.coachUid == actorUid)
            val matchesDisc = cleanDisc.isBlank() || grp.disciplineId == cleanDisc
            allowedOwner && matchesDisc && grp.status == "ACTIVE"
        }
    }

    // --- EVENT VALIDATION & STATS AGGREGATION ---

    fun validateEventForSession(
        session: LiveSportsSession,
        studentUid: String,
        metricKey: String,
        valueDelta: Long
    ): String? {
        if (studentUid.isBlank() || session.participants.none { it.studentUid == studentUid }) {
            return "El participante seleccionado no pertenece a esta sesión."
        }
        val cleanKey = metricKey.trim().lowercase()
        val discHint = session.disciplineName.ifBlank { session.disciplineId }
        if (!LiveSportsCatalog.isAllowedMetricKey(discHint, cleanKey)) {
            return "Indicador no permitido para la disciplina ${discHint.ifBlank { "actual" }}."
        }
        if (valueDelta < -50L || valueDelta > 50L || valueDelta == 0L) {
            return "El valor del registro debe estar entre -50 y 50 (distinto de cero)."
        }
        return null
    }

    fun computeSessionStats(
        session: LiveSportsSession,
        events: List<LiveSportsEvent>
    ): List<ComputedParticipantStats> {
        val discHint = session.disciplineName.ifBlank { session.disciplineId }
        val catalog = LiveSportsCatalog.metricsForDiscipline(discHint).associateBy { it.key }
        val validEvents = events.filter { it.sessionId == session.id && !it.voided }

        return session.participants.map { participant ->
            val mine = validEvents.filter { it.studentUid == participant.studentUid }
            val indicatorTotals = linkedMapOf<String, Long>()
            var posEff = 0L
            var totalEff = 0L
            var rawScore = 0.0
            var primaryPoints = 0L

            for (ev in mine) {
                val key = ev.metricKey.trim().lowercase()
                if (LiveSportsCatalog.FORBIDDEN_TRAIT_KEYWORDS.any { key.contains(it) }) continue
                val current = indicatorTotals[key] ?: 0L
                val updated = (current + ev.valueDelta).coerceAtLeast(0L)
                indicatorTotals[key] = updated

                val def = catalog[key]
                val delta = ev.valueDelta
                if (def != null) {
                    if (def.countsTowardEffectiveness) {
                        val attempts = if (key.startsWith("points_")) 1L else kotlin.math.abs(delta)
                        totalEff += attempts
                        if (def.positiveAction && delta > 0L) {
                            posEff += attempts
                        }
                    }
                    rawScore += delta * def.weight
                } else {
                    rawScore += delta
                }
                if (key == "points_1" || key == "points_2" || key == "points_3" || key == "goals" || key == "attack_point" || key == "ace") {
                    primaryPoints += delta
                }
            }

            // Consolidate basketball total points if any shooting metric occurred
            val totalBasketPoints = (indicatorTotals["points_1"] ?: 0L) +
                (indicatorTotals["points_2"] ?: 0L) +
                (indicatorTotals["points_3"] ?: 0L)
            if (totalBasketPoints > 0L) {
                indicatorTotals["points_total"] = totalBasketPoints
            }

            val effPct = if (totalEff == 0L) 0L else ((posEff * 100.0) / totalEff).roundToInt().toLong().coerceIn(0L, 100L)
            val roundedScore = (rawScore.coerceAtLeast(0.0) * 10.0).roundToInt() / 10.0

            ComputedParticipantStats(
                participant = participant,
                indicators = indicatorTotals.filterValues { it > 0L },
                totalPointsOrPrimary = primaryPoints.coerceAtLeast(0L),
                participationCount = mine.size.toLong(),
                positiveEffectivenessCount = posEff,
                totalEffectivenessAttempts = totalEff,
                effectivenessPct = effPct,
                objectiveScore = roundedScore
            )
        }.sortedWith(
            compareByDescending<ComputedParticipantStats> { it.objectiveScore }
                .thenByDescending { it.effectivenessPct }
                .thenByDescending { it.participationCount }
                .thenBy { it.participant.displayName.lowercase() }
        )
    }

    /**
     * Merges structured AI analysis output with deterministic computed stats.
     * - Drops any fabricated studentUid not present in computedStats.
     * - Always keeps factual indicator counts, effectivenessPct, participationCount, and objectiveScore.
     * - Rejects or neutralizes any forbidden physical-appearance / biometric wording.
     * - Always sets status = PENDING_APPROVAL and publicVisibility = false.
     */
    fun buildProvisionalRankingFromAi(
        reportId: String,
        session: LiveSportsSession,
        computedStats: List<ComputedParticipantStats>,
        aiOutput: AiLiveAnalysisOutput
    ): PlayerRankingReport {
        val statsByUid = computedStats.associateBy { it.participant.studentUid }
        val aiNotesByUid = aiOutput.playerNotes
            .filter { it.studentUid in statsByUid }
            .associateBy { it.studentUid }

        val orderedStats = computedStats.sortedWith(
            compareByDescending<ComputedParticipantStats> { it.objectiveScore }
                .thenBy { aiNotesByUid[it.participant.studentUid]?.proposedPosition ?: Int.MAX_VALUE }
                .thenByDescending { it.effectivenessPct }
                .thenBy { it.participant.displayName.lowercase() }
        )

        val entries = orderedStats.mapIndexed { idx, st ->
            val note = aiNotesByUid[st.participant.studentUid]
            val safeSummary = sanitizeNarrative(
                raw = note?.performanceSummary,
                fallback = buildFactualSummary(st)
            )
            val safeExplanation = sanitizeNarrative(
                raw = note?.positionExplanation,
                fallback = buildFactualExplanation(idx + 1, st)
            )
            PlayerRankingEntry(
                position = (idx + 1).toLong(),
                studentUid = st.participant.studentUid,
                studentId = st.participant.studentId,
                participantName = st.participant.displayName,
                jerseyNumber = st.participant.jerseyNumber,
                score = st.objectiveScore,
                indicators = st.indicators,
                effectivenessPct = st.effectivenessPct,
                participationCount = st.participationCount,
                performanceSummary = safeSummary,
                positionExplanation = safeExplanation
            )
        }

        return PlayerRankingReport(
            id = reportId,
            sessionId = session.id,
            sessionTitle = session.title,
            periodType = LiveRankingPeriod.EVENT.name,
            periodKey = session.sessionDate.ifBlank { LimaTime.todayDateStr() },
            disciplineId = session.disciplineId,
            disciplineName = session.disciplineName,
            groupId = session.groupId,
            groupName = session.groupName,
            coachUid = session.coachUid,
            participantUids = entries.map { it.studentUid },
            status = LiveRankingStatus.PENDING_APPROVAL.name,
            publicVisibility = false,
            generatedByAi = true,
            aiModelUsed = aiOutput.modelUsed.ifBlank { "gemini-4-hydrogen" },
            overallSummary = sanitizeNarrative(
                aiOutput.overallSummary,
                "Resumen provisional generado a partir de ${session.totalEvents} registros deportivos."
            ),
            trends = aiOutput.trends.mapNotNull { sanitizeOptionalLine(it) }.take(6),
            improvements = aiOutput.improvements.mapNotNull { sanitizeOptionalLine(it) }.take(6),
            entries = entries
        )
    }

    /**
     * Pure deterministic provisional ranking (no AI phrasing claimed) used for period rollups
     * (weekly / monthly) or when teacher needs an objective snapshot before requesting AI narrative.
     */
    fun aggregateReportsByPeriod(
        reports: List<PlayerRankingReport>,
        period: LiveRankingPeriod,
        disciplineId: String = "",
        groupId: String = ""
    ): List<PlayerRankingEntry> {
        val cleanDisc = disciplineId.trim()
        val cleanGroup = groupId.trim()
        val targetKey = currentPeriodKey(period)
        val matching = reports.filter { rep ->
            (cleanDisc.isBlank() || rep.disciplineId == cleanDisc) &&
                (cleanGroup.isBlank() || rep.groupId == cleanGroup) &&
                when (period) {
                    LiveRankingPeriod.EVENT -> rep.parsedPeriod == LiveRankingPeriod.EVENT
                    LiveRankingPeriod.WEEKLY -> weekKeyFromIsoDate(rep.periodKey) == targetKey || rep.periodKey == targetKey
                    LiveRankingPeriod.MONTHLY -> rep.periodKey.take(7) == targetKey
                }
        }
        if (matching.isEmpty()) return emptyList()

        data class Acc(
            val ref: LiveParticipantRef,
            var scoreSum: Double = 0.0,
            var effSum: Long = 0L,
            var effCount: Long = 0L,
            var partSum: Long = 0L,
            val indicators: MutableMap<String, Long> = linkedMapOf()
        )

        val map = linkedMapOf<String, Acc>()
        for (rep in matching) {
            for (e in rep.entries) {
                val acc = map.getOrPut(e.studentUid) {
                    Acc(LiveParticipantRef(e.studentUid, e.studentId, e.participantName, e.jerseyNumber))
                }
                acc.scoreSum += e.score
                if (e.participationCount > 0L) {
                    acc.effSum += e.effectivenessPct
                    acc.effCount += 1L
                }
                acc.partSum += e.participationCount
                e.indicators.forEach { (k, v) ->
                    acc.indicators[k] = (acc.indicators[k] ?: 0L) + v
                }
            }
        }

        return map.values
            .sortedWith(
                compareByDescending<Acc> { it.scoreSum }
                    .thenByDescending { it.partSum }
                    .thenBy { it.ref.displayName.lowercase() }
            )
            .mapIndexed { idx, acc ->
                val avgEff = if (acc.effCount == 0L) 0L else (acc.effSum / acc.effCount).coerceIn(0L, 100L)
                val rounded = (acc.scoreSum * 10.0).roundToInt() / 10.0
                PlayerRankingEntry(
                    position = (idx + 1).toLong(),
                    studentUid = acc.ref.studentUid,
                    studentId = acc.ref.studentId,
                    participantName = acc.ref.displayName,
                    jerseyNumber = acc.ref.jerseyNumber,
                    score = rounded,
                    indicators = acc.indicators.toMap(),
                    effectivenessPct = avgEff,
                    participationCount = acc.partSum,
                    performanceSummary = "Acumulado ${period.spanishLabel.lowercase()}: ${acc.partSum} acciones registradas, efectividad promedio $avgEff%.",
                    positionExplanation = "Puesto #${idx + 1} por puntaje objetivo acumulado ($rounded) en ${matching.size} reporte(s)."
                )
            }
    }

    fun containsForbiddenTrait(text: String): Boolean {
        val norm = text.lowercase(Locale.ROOT)
        return LiveSportsCatalog.FORBIDDEN_TRAIT_KEYWORDS.any { norm.contains(it) }
    }

    fun sanitizeNarrative(raw: String?, fallback: String): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank() || containsForbiddenTrait(clean)) return fallback
        return clean.take(600)
    }

    private fun sanitizeOptionalLine(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank() || containsForbiddenTrait(clean)) return null
        return clean.take(260)
    }

    private fun buildFactualSummary(st: ComputedParticipantStats): String {
        if (st.participationCount == 0L) return "Sin acciones registradas en esta sesión."
        return "${st.participationCount} acción(es) registrada(s), efectividad ${st.effectivenessPct}%, índice objetivo ${st.objectiveScore}."
    }

    private fun buildFactualExplanation(position: Int, st: ComputedParticipantStats): String {
        val topIndicators = st.indicators.entries
            .filter { it.key != "points_total" }
            .sortedByDescending { it.value }
            .take(3)
            .joinToString(", ") { "${it.key}: ${it.value}" }
            .ifBlank { "sin indicadores destacados aún" }
        return "Ubicado #$position con índice objetivo ${st.objectiveScore} basado en $topIndicators."
    }

    fun currentPeriodKey(period: LiveRankingPeriod, todayIso: String = LimaTime.todayDateStr()): String =
        when (period) {
            LiveRankingPeriod.EVENT -> todayIso
            LiveRankingPeriod.WEEKLY -> weekKeyFromIsoDate(todayIso)
            LiveRankingPeriod.MONTHLY -> todayIso.take(7)
        }

    fun weekKeyFromIsoDate(isoDate: String): String {
        val cal = LimaTime.parseYmd(isoDate.take(10)) ?: return isoDate.take(7)
        cal.firstDayOfWeek = Calendar.MONDAY
        cal.minimalDaysInFirstWeek = 4
        val year = cal.get(Calendar.YEAR)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return String.format(Locale.US, "%04d-W%02d", year, week)
    }

    fun formatDuration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val seconds = safe % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatMetricLabel(disciplineNameOrId: String, key: String): String {
        if (key == "points_total") return "Pts totales"
        return LiveSportsCatalog.metricsForDiscipline(disciplineNameOrId)
            .firstOrNull { it.key == key }?.shortLabel ?: key.uppercase(Locale.ROOT)
    }
}
