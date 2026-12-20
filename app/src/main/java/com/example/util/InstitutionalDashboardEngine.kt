package com.example.util

import com.example.data.FinanceCalculators
import com.example.model.AccountStatus
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.Discipline
import com.example.model.FeeStatus
import com.example.model.InventoryItem
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.Tournament
import com.example.model.TournamentStatus
import com.example.model.TrainingGroup
import kotlin.math.roundToInt

enum class DashboardTimeRange(val spanishLabel: String, val daysBack: Int) {
    DAYS_30("30 días", 30),
    DAYS_90("90 días", 90),
    YEAR("Año", 365),
    ALL("Todo", 0)
}

data class InstitutionalKpis(
    val activeStudents: Int,
    val activeTeachers: Int,
    val activeGroups: Int,
    val attendanceRatePct: Double,
    val attendanceTotalRecords: Int,
    val collectedPen: Double,
    val pendingPen: Double,
    val overduePen: Double,
    val activeTournaments: Int,
    val lowStockItems: Int,
    val pendingAchievements: Int,
    val activeGuardianLinks: Int,
    val monthlyFinance: List<Triple<String, Double, Double>>, // label, collected, pending+overdue
    val disciplineCounts: List<Pair<String, Double>>
)

/**
 * Phase 11: Aggregate executive KPI engine with ZERO student PII.
 * Compatible with `minSdk = 24` via `LimaTime`.
 */
object InstitutionalDashboardEngine {

    fun compute(
        range: DashboardTimeRange,
        students: List<StudentProfile>,
        teachers: List<TeacherProfile>,
        groups: List<TrainingGroup>,
        disciplines: List<Discipline>,
        attendance: List<AttendanceRecord>,
        fees: List<StudentFee>,
        tournaments: List<Tournament>,
        inventory: List<InventoryItem>,
        pendingAchievements: Int,
        activeGuardianLinks: Int,
        todayIso: String = LimaTime.todayDateStr()
    ): InstitutionalKpis {
        val cutoff = if (range.daysBack > 0) LimaTime.dateStrOffset(-range.daysBack) else ""
        val scopedAtt = if (cutoff.isBlank()) attendance else attendance.filter { it.sessionDate >= cutoff }
        val present = scopedAtt.count {
            it.parsedStatus == AttendanceStatus.PRESENT ||
                it.parsedStatus == AttendanceStatus.LATE ||
                it.parsedStatus == AttendanceStatus.EXCUSED
        }
        val attPct = if (scopedAtt.isEmpty()) 0.0 else ((present * 1000.0) / scopedAtt.size).roundToInt() / 10.0

        val scopedFees = if (cutoff.isBlank()) fees else fees.filter { it.dueDate >= cutoff || it.dueDate.isBlank() }
        val fin = FinanceCalculators.summarize(scopedFees, todayIso)

        val monthly = fees.groupBy { "%04d-%02d".format(it.year, it.month) }
            .toSortedMap()
            .entries.toList().takeLast(6)
            .map { (ym, list) ->
                val paid = list.filter { it.effectiveStatus(todayIso) == FeeStatus.PAGADO }.sumOf { it.finalAmountPen }
                val unpaid = list.filter { it.effectiveStatus(todayIso) != FeeStatus.PAGADO }.sumOf { it.finalAmountPen }
                Triple(ym.takeLast(5), paid, unpaid)
            }

        val activeTourn = tournaments.count {
            it.parsedStatus == TournamentStatus.OPEN || it.parsedStatus == TournamentStatus.IN_PROGRESS
        }
        val lowStock = inventory.count { InventoryValidator.isLowStock(it) }
        val discDist = SeasonAnalyticsEngine.disciplineDistribution(disciplines, groups)

        return InstitutionalKpis(
            activeStudents = students.count { it.status == AccountStatus.ACTIVE.name },
            activeTeachers = teachers.count { it.status == AccountStatus.ACTIVE.name },
            activeGroups = groups.count { it.status == AccountStatus.ACTIVE.name },
            attendanceRatePct = attPct,
            attendanceTotalRecords = scopedAtt.size,
            collectedPen = fin.totalCollectedPen,
            pendingPen = fin.totalPendingPen,
            overduePen = fin.totalOverduePen,
            activeTournaments = activeTourn,
            lowStockItems = lowStock,
            pendingAchievements = pendingAchievements,
            activeGuardianLinks = activeGuardianLinks,
            monthlyFinance = monthly,
            disciplineCounts = discDist
        )
    }

    fun buildExecutiveExportSpec(range: DashboardTimeRange, kpis: InstitutionalKpis): ExportReportSpec =
        ExportReportSpec(
            filePrefix = "sal_dashboard_institucional_${LimaTime.todayDateStr()}",
            title = "Resumen Ejecutivo Institucional",
            subtitle = "Ventana: ${range.spanishLabel} · Indicadores agregados sin PII de alumnos",
            sheetName = "KPIs",
            headers = listOf("Indicador", "Valor"),
            rows = listOf(
                listOf("Deportistas activos", kpis.activeStudents.toString()),
                listOf("Profesores activos", kpis.activeTeachers.toString()),
                listOf("Grupos activos", kpis.activeGroups.toString()),
                listOf("Asistencia (%)", "${kpis.attendanceRatePct}%"),
                listOf("Registros de asistencia", kpis.attendanceTotalRecords.toString()),
                listOf("Recaudado (S/)", "%.2f".format(kpis.collectedPen)),
                listOf("Pendiente (S/)", "%.2f".format(kpis.pendingPen)),
                listOf("Vencido (S/)", "%.2f".format(kpis.overduePen)),
                listOf("Torneos activos", kpis.activeTournaments.toString()),
                listOf("Artículos stock bajo", kpis.lowStockItems.toString()),
                listOf("Logros pendientes de aprobación", kpis.pendingAchievements.toString()),
                listOf("Vínculos de tutores activos", kpis.activeGuardianLinks.toString())
            )
        )
}
