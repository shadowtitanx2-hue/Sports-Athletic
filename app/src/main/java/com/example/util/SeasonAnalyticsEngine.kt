package com.example.util

import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.Discipline
import com.example.model.SportEvaluation
import com.example.model.TrainingGroup
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

enum class AnalyticsGranularity(val spanishLabel: String) {
    WEEKLY("Semanal"),
    MONTHLY("Mensual")
}

data class PeriodMetricPoint(
    val bucketKey: String,
    val label: String,
    val attendanceRatePct: Double,
    val avgEvaluation: Double,
    val recordsCount: Int
)

data class SeasonComparisonSummary(
    val seasonA: String,
    val seasonB: String,
    val attendancePctA: Double,
    val attendancePctB: Double,
    val avgEvalA: Double,
    val avgEvalB: Double,
    val avgTechA: Double,
    val avgTechB: Double,
    val avgTactA: Double,
    val avgTactB: Double,
    val avgPhysA: Double,
    val avgPhysB: Double,
    val avgAttA: Double,
    val avgAttB: Double,
    val recordsA: Int,
    val recordsB: Int
) {
    val attendanceDelta: Double get() = round1(attendancePctB - attendancePctA)
    val evalDelta: Double get() = round1(avgEvalB - avgEvalA)
}

data class GroupComparisonRow(
    val groupId: String,
    val groupName: String,
    val attendancePct: Double,
    val avgEval: Double,
    val recordsCount: Int
)

private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0

/**
 * Pure deterministic analytics & season-comparison engine for Phase 8.
 * Uses `Calendar` via `LimaTime` (zero `java.time.*`, safe on `minSdk = 24`).
 */
object SeasonAnalyticsEngine {

    fun bucketKey(dateIso: String, granularity: AnalyticsGranularity): String {
        val clean = dateIso.trim()
        if (clean.length < 7) return "Sin fecha"
        return when (granularity) {
            AnalyticsGranularity.MONTHLY -> clean.take(7)
            AnalyticsGranularity.WEEKLY -> {
                val cal = LimaTime.parseYmd(clean.take(10)) ?: return clean.take(7)
                val year = cal.get(Calendar.YEAR)
                val week = cal.get(Calendar.WEEK_OF_YEAR)
                String.format(Locale.US, "%04d-S%02d", year, week)
            }
        }
    }

    fun buildSeries(
        attendance: List<AttendanceRecord>,
        evaluations: List<SportEvaluation>,
        granularity: AnalyticsGranularity,
        groupIdFilter: String = "",
        studentUidFilter: String = "",
        seasonPrefix: String = ""
    ): List<PeriodMetricPoint> {
        val att = attendance.filter {
            (groupIdFilter.isBlank() || it.groupId == groupIdFilter) &&
                (studentUidFilter.isBlank() || it.studentUid == studentUidFilter) &&
                (seasonPrefix.isBlank() || it.sessionDate.startsWith(seasonPrefix))
        }
        val evals = evaluations.filter {
            (groupIdFilter.isBlank() || it.groupId == groupIdFilter) &&
                (studentUidFilter.isBlank() || it.studentUid == studentUidFilter) &&
                (seasonPrefix.isBlank() || it.evaluationDate.startsWith(seasonPrefix))
        }
        val attByBucket = att.groupBy { bucketKey(it.sessionDate, granularity) }
        val evalByBucket = evals.groupBy { bucketKey(it.evaluationDate, granularity) }
        val keys = (attByBucket.keys + evalByBucket.keys).filter { it != "Sin fecha" }.sorted()
        return keys.map { key ->
            val aList = attByBucket[key].orEmpty()
            val present = aList.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE || it.parsedStatus == AttendanceStatus.EXCUSED }
            val pct = if (aList.isEmpty()) 0.0 else round1(present * 100.0 / aList.size)
            val eList = evalByBucket[key].orEmpty()
            val avg = if (eList.isEmpty()) 0.0 else round1(eList.map { it.overallScore }.average())
            val shortLabel = if (key.length >= 7) key.substring(5) else key
            PeriodMetricPoint(
                bucketKey = key,
                label = shortLabel,
                attendanceRatePct = pct,
                avgEvaluation = avg,
                recordsCount = aList.size + eList.size
            )
        }
    }

    fun compareSeasons(
        attendance: List<AttendanceRecord>,
        evaluations: List<SportEvaluation>,
        seasonA: String,
        seasonB: String,
        groupIdFilter: String = "",
        studentUidFilter: String = ""
    ): SeasonComparisonSummary {
        fun attPct(prefix: String): Pair<Double, Int> {
            val list = attendance.filter {
                it.sessionDate.startsWith(prefix) &&
                    (groupIdFilter.isBlank() || it.groupId == groupIdFilter) &&
                    (studentUidFilter.isBlank() || it.studentUid == studentUidFilter)
            }
            if (list.isEmpty()) return 0.0 to 0
            val ok = list.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE || it.parsedStatus == AttendanceStatus.EXCUSED }
            return round1(ok * 100.0 / list.size) to list.size
        }
        fun evalList(prefix: String): List<SportEvaluation> = evaluations.filter {
            it.evaluationDate.startsWith(prefix) &&
                (groupIdFilter.isBlank() || it.groupId == groupIdFilter) &&
                (studentUidFilter.isBlank() || it.studentUid == studentUidFilter)
        }
        fun avgOf(list: List<SportEvaluation>, sel: (SportEvaluation) -> Double): Double =
            if (list.isEmpty()) 0.0 else round1(list.map(sel).average())

        val (pctA, cntA) = attPct(seasonA)
        val (pctB, cntB) = attPct(seasonB)
        val evA = evalList(seasonA)
        val evB = evalList(seasonB)
        return SeasonComparisonSummary(
            seasonA = seasonA,
            seasonB = seasonB,
            attendancePctA = pctA,
            attendancePctB = pctB,
            avgEvalA = avgOf(evA) { it.overallScore },
            avgEvalB = avgOf(evB) { it.overallScore },
            avgTechA = avgOf(evA) { it.technicalScore },
            avgTechB = avgOf(evB) { it.technicalScore },
            avgTactA = avgOf(evA) { it.tacticalScore },
            avgTactB = avgOf(evB) { it.tacticalScore },
            avgPhysA = avgOf(evA) { it.physicalScore },
            avgPhysB = avgOf(evB) { it.physicalScore },
            avgAttA = avgOf(evA) { it.attitudeScore },
            avgAttB = avgOf(evB) { it.attitudeScore },
            recordsA = cntA + evA.size,
            recordsB = cntB + evB.size
        )
    }

    fun compareGroups(
        groups: List<TrainingGroup>,
        attendance: List<AttendanceRecord>,
        evaluations: List<SportEvaluation>,
        seasonPrefix: String = ""
    ): List<GroupComparisonRow> = groups.map { g ->
        val a = attendance.filter { it.groupId == g.id && (seasonPrefix.isBlank() || it.sessionDate.startsWith(seasonPrefix)) }
        val ok = a.count { it.parsedStatus == AttendanceStatus.PRESENT || it.parsedStatus == AttendanceStatus.LATE || it.parsedStatus == AttendanceStatus.EXCUSED }
        val pct = if (a.isEmpty()) 0.0 else round1(ok * 100.0 / a.size)
        val e = evaluations.filter { it.groupId == g.id && (seasonPrefix.isBlank() || it.evaluationDate.startsWith(seasonPrefix)) }
        val avg = if (e.isEmpty()) 0.0 else round1(e.map { it.overallScore }.average())
        GroupComparisonRow(g.id, g.name, pct, avg, a.size + e.size)
    }.sortedByDescending { it.avgEval }

    fun disciplineDistribution(disciplines: List<Discipline>, groups: List<TrainingGroup>): List<Pair<String, Double>> =
        disciplines.map { d ->
            val count = groups.filter { it.disciplineId == d.id }.sumOf { it.studentUids.size }
            d.name to count.toDouble()
        }.filter { it.second > 0.0 || disciplines.size <= 4 }

    fun buildExportSpec(
        title: String,
        series: List<PeriodMetricPoint>,
        comparison: SeasonComparisonSummary
    ): ExportReportSpec {
        val rows = series.map { p ->
            listOf(p.bucketKey, "${p.attendanceRatePct}%", "${p.avgEvaluation}", "${p.recordsCount}")
        } + listOf(
            listOf(
                "Comparación ${comparison.seasonA} vs ${comparison.seasonB}",
                "Δ ${comparison.attendanceDelta}%",
                "Δ ${comparison.evalDelta}",
                "${comparison.recordsA}/${comparison.recordsB}"
            )
        )
        return ExportReportSpec(
            filePrefix = "sal_evolucion_${LimaTime.todayDateStr()}",
            title = title,
            subtitle = "Reporte de evolución deportiva y comparación de temporadas (sin PII innecesaria)",
            sheetName = "Evolucion",
            headers = listOf("Periodo", "Asistencia %", "Promedio Eval.", "Registros"),
            rows = rows
        )
    }
}
