package com.example

import com.example.data.FinanceCalculators
import com.example.model.AccountStatus
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.Discipline
import com.example.model.FeeStatus
import com.example.model.InventoryItem
import com.example.model.InventoryMovementType
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.Tournament
import com.example.model.TournamentStatus
import com.example.model.TrainingGroup
import com.example.util.DashboardTimeRange
import com.example.util.InstitutionalDashboardEngine
import com.example.util.InventoryValidator
import com.example.util.ReportExportHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InventoryFinanceDashboardTest {

    @Test
    fun inventoryValidatorEnforcesNonNegativeAndLoanBounds() {
        val afterEntry = InventoryValidator.computeNextStock(10, 0, InventoryMovementType.ENTRY, 5).getOrThrow()
        assertEquals(15L, afterEntry.nextQuantity)

        val afterLoan = InventoryValidator.computeNextStock(15, 0, InventoryMovementType.LOAN, 4).getOrThrow()
        assertEquals(15L, afterLoan.nextQuantity)
        assertEquals(4L, afterLoan.nextLoaned)

        // Available is 11, exiting 12 must fail
        assertTrue(InventoryValidator.computeNextStock(15, 4, InventoryMovementType.EXIT, 12).isFailure)
        // Returning more than loaned must fail
        assertTrue(InventoryValidator.computeNextStock(15, 4, InventoryMovementType.RETURN, 5).isFailure)
        // Adjusting below loaned must fail
        assertTrue(InventoryValidator.computeNextStock(15, 4, InventoryMovementType.ADJUSTMENT, -12).isFailure)

        val afterReturn = InventoryValidator.computeNextStock(15, 4, InventoryMovementType.RETURN, 4).getOrThrow()
        assertEquals(0L, afterReturn.nextLoaned)
        assertTrue(InventoryValidator.isLowStock(InventoryItem(quantity = 3, loanedQuantity = 1, minStock = 2, active = true)))
        assertFalse(InventoryValidator.isLowStock(InventoryItem(quantity = 10, loanedQuantity = 1, minStock = 2, active = true)))
    }

    @Test
    fun financeDueDateHandlesLeapYearsWithoutJavaTime() {
        assertEquals("2024-02-29", FinanceCalculators.buildDueDateIso(2024, 2, 31))
        assertEquals("2025-02-28", FinanceCalculators.buildDueDateIso(2025, 2, 31))
        assertEquals("2026-04-30", FinanceCalculators.buildDueDateIso(2026, 4, 31))
        assertEquals("PAID", FeeStatus.PAGADO.canonicalCode)
        assertEquals("UNDER_REVIEW", FeeStatus.EN_REVISION.canonicalCode)
    }

    @Test
    fun spreadsheetSanitizerNeutralizesFormulaInjection() {
        assertEquals("'=SUM(A1:A2)", ReportExportHelper.sanitizeSpreadsheetCell("=SUM(A1:A2)"))
        assertEquals("'+cmd|'/C calc'!A0", ReportExportHelper.sanitizeSpreadsheetCell("+cmd|'/C calc'!A0"))
        assertEquals("'-2+3", ReportExportHelper.sanitizeSpreadsheetCell("-2+3"))
        assertEquals("'@HYPERLINK(\"x\")", ReportExportHelper.sanitizeSpreadsheetCell("@HYPERLINK(\"x\")"))
        assertEquals("'\t=1+1", ReportExportHelper.sanitizeSpreadsheetCell("\t=1+1"))
        assertEquals("Mateo Rojas", ReportExportHelper.sanitizeSpreadsheetCell("Mateo Rojas"))
    }

    @Test
    fun institutionalDashboardComputesAggregateKpisWithoutPii() {
        val kpis = InstitutionalDashboardEngine.compute(
            range = DashboardTimeRange.ALL,
            students = listOf(StudentProfile(userId = "s1", nombres = "Secreto", apellidos = "Privado", status = AccountStatus.ACTIVE.name)),
            teachers = listOf(TeacherProfile(userId = "t1", status = AccountStatus.ACTIVE.name)),
            groups = listOf(TrainingGroup(id = "g1", disciplineId = "d1", studentUids = listOf("s1"), status = AccountStatus.ACTIVE.name)),
            disciplines = listOf(Discipline(id = "d1", name = "Fútbol")),
            attendance = listOf(
                AttendanceRecord(sessionDate = "2026-12-01", status = AttendanceStatus.PRESENT.name),
                AttendanceRecord(sessionDate = "2026-12-02", status = AttendanceStatus.ABSENT.name)
            ),
            fees = listOf(
                StudentFee(month = 12, year = 2026, finalAmountPen = 70.0, status = FeeStatus.PAGADO.name, dueDate = "2026-12-10"),
                StudentFee(month = 12, year = 2026, finalAmountPen = 70.0, status = FeeStatus.PENDIENTE.name, dueDate = "2026-12-01")
            ),
            tournaments = listOf(Tournament(id = "tr1", status = TournamentStatus.IN_PROGRESS.name)),
            inventory = listOf(InventoryItem(quantity = 1, minStock = 5, active = true)),
            pendingAchievements = 2,
            activeGuardianLinks = 1,
            todayIso = "2026-12-17"
        )
        assertEquals(1, kpis.activeStudents)
        assertEquals(50.0, kpis.attendanceRatePct, 0.01)
        assertEquals(70.0, kpis.collectedPen, 0.01)
        assertEquals(70.0, kpis.overduePen, 0.01)
        assertEquals(1, kpis.activeTournaments)
        assertEquals(1, kpis.lowStockItems)

        val spec = InstitutionalDashboardEngine.buildExecutiveExportSpec(DashboardTimeRange.ALL, kpis)
        val joined = spec.rows.flatten().joinToString(" ")
        assertFalse(joined.contains("Secreto"))
        assertFalse(joined.contains("Privado"))
    }
}
