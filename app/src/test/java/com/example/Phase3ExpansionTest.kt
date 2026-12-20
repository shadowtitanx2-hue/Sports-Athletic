package com.example

import com.example.data.FinanceCalculators
import com.example.data.SportsAnalyticsCalculator
import com.example.model.AcademyEvent
import com.example.model.AcademySettings
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.FeeStatus
import com.example.model.SportEvaluation
import com.example.model.StudentAchievement
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.CloudFunctionsConfig
import com.example.security.CloudFunctionsNotDeployedException
import com.example.security.CreateIzipaySessionRequest
import com.example.security.FirebaseCloudFunctionsGateway
import com.example.security.PortalDestination
import com.example.security.VerifyIzipayPaymentRequest
import com.example.util.ReportExportHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class Phase3ExpansionTest {

    @Test
    fun `default AcademySettings keeps S70 fee reference and disabled Izipay until configured`() {
        val settings = AcademySettings()
        assertEquals(70.0, settings.defaultMonthlyFeePen, 0.001)
        assertEquals(10L, settings.defaultFeeDueDay)
        assertTrue(settings.sportsTopsVisibleToStudents)
        assertTrue(settings.sportsTopsVisibleToTeachers)
        assertFalse(settings.izipayEnabled)
        assertFalse(CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES)
    }

    @Test
    fun `FinanceCalculators computes discounts, scholarships, due dates, overdue status and summaries accurately`() {
        assertEquals(70.0, FinanceCalculators.computeFinalAmountPen(70.0, 0.0, false), 0.001)
        assertEquals(50.0, FinanceCalculators.computeFinalAmountPen(70.0, 20.0, false), 0.001)
        assertEquals(0.0, FinanceCalculators.computeFinalAmountPen(70.0, 150.0, false), 0.001)
        assertEquals(0.0, FinanceCalculators.computeFinalAmountPen(70.0, 0.0, true), 0.001)

        // February non-leap year clamps day 31 -> 28
        assertEquals("2026-02-28", FinanceCalculators.buildDueDateIso(2026, 2, 31))
        assertEquals("2026-12-10", FinanceCalculators.buildDueDateIso(2026, 12, 10))

        val today = "2026-12-16"
        val fees = listOf(
            StudentFee(id = "f1", finalAmountPen = 70.0, dueDate = "2026-12-10", status = FeeStatus.PAGADO.name),
            StudentFee(id = "f2", finalAmountPen = 50.0, dueDate = "2026-12-10", status = FeeStatus.PENDIENTE.name), // becomes VENCIDO
            StudentFee(id = "f3", finalAmountPen = 70.0, dueDate = "2026-12-25", status = FeeStatus.PENDIENTE.name), // stays PENDIENTE
            StudentFee(id = "f4", finalAmountPen = 70.0, dueDate = "2026-12-10", status = FeeStatus.EN_REVISION.name),
            StudentFee(id = "f5", finalAmountPen = 0.0, dueDate = "2026-12-10", status = FeeStatus.PAGADO.name, isScholarshipExempt = true)
        )
        assertEquals(FeeStatus.VENCIDO, fees[1].effectiveStatus(today))
        assertEquals(FeeStatus.PENDIENTE, fees[2].effectiveStatus(today))

        val summary = FinanceCalculators.summarize(fees, today)
        assertEquals(70.0, summary.totalCollectedPen, 0.001)
        assertEquals(140.0, summary.totalPendingPen, 0.001)
        assertEquals(50.0, summary.totalOverduePen, 0.001)
        assertEquals(2, summary.paidCount)
        assertEquals(1, summary.pendingCount)
        assertEquals(1, summary.overdueCount)
        assertEquals(1, summary.inReviewCount)
        assertEquals(1, summary.scholarshipCount)
    }

    @Test
    fun `FinanceCalculators buildUnifiedCalendar merges sessions, events, plans, and unpaid fees chronologically`() {
        val items = FinanceCalculators.buildUnifiedCalendar(
            sessions = listOf(
                ClassSession(id = "s1", sessionDate = "2026-12-18", startMinutes = 1080L, endMinutes = 1140L, groupName = "Cadetes", facilityName = "Coliseo", coachName = "Díaz")
            ),
            events = listOf(
                AcademyEvent(id = "e1", title = "Torneo Regional", eventDate = "2026-12-16", location = "Chiclayo")
            ),
            trainingPlans = listOf(
                TrainingPlan(id = "p1", planDate = "2026-12-17", title = "Defensa zonal", groupName = "Cadetes", durationMinutes = 90L)
            ),
            fees = listOf(
                StudentFee(id = "f_paid", month = 11L, year = 2026L, finalAmountPen = 70.0, dueDate = "2026-11-10", status = FeeStatus.PAGADO.name),
                StudentFee(id = "f_due", month = 12L, year = 2026L, finalAmountPen = 70.0, dueDate = "2026-12-20", status = FeeStatus.PENDIENTE.name)
            )
        )
        assertEquals(4, items.size) // paid fee excluded from pending due reminders
        assertEquals(listOf("2026-12-16", "2026-12-17", "2026-12-18", "2026-12-20"), items.map { it.dateIso })
    }

    @Test
    fun `SportsAnalyticsCalculator computes SPORTS TOPS metrics accurately and filters active athletes`() {
        val students = listOf(
            StudentProfile(userId = "stu_1", nombres = "Luis", apellidos = "Pérez", groupId = "grp_1", groupName = "Infantiles A", status = "ACTIVE"),
            StudentProfile(userId = "stu_2", nombres = "Ana", apellidos = "López", groupId = "grp_1", groupName = "Infantiles A", status = "INACTIVE")
        )
        val groups = listOf(TrainingGroup(id = "grp_1", name = "Infantiles A", disciplineId = "disc_basket", categoryId = "cat_inf"))
        val attendance = listOf(
            AttendanceRecord(studentUid = "stu_1", sessionDate = "2026-12-01", status = AttendanceStatus.ABSENT.name),
            AttendanceRecord(studentUid = "stu_1", sessionDate = "2026-12-03", status = AttendanceStatus.PRESENT.name),
            AttendanceRecord(studentUid = "stu_1", sessionDate = "2026-12-05", status = AttendanceStatus.LATE.name),
            AttendanceRecord(studentUid = "stu_1", sessionDate = "2026-12-07", status = AttendanceStatus.PRESENT.name)
        )
        val evals = listOf(
            SportEvaluation(studentUid = "stu_1", overallScore = 16.0),
            SportEvaluation(studentUid = "stu_1", overallScore = 18.0)
        )
        val achs = listOf(StudentAchievement(studentUid = "stu_1", title = "Constancia"))

        val entries = SportsAnalyticsCalculator.computeSportsTopsEntries(
            students = students,
            groups = groups,
            attendance = attendance,
            evaluations = evals,
            achievements = achs,
            periodLabel = "2026-12",
            visibleToStudents = true,
            visibleToTeachers = true,
            updatedByUid = "admin_1"
        )

        assertEquals(1, entries.size)
        val top = entries.first()
        assertEquals(75.0, top.attendanceRate, 0.01) // 3 of 4 attended
        assertEquals(66.7, top.punctualityRate, 0.01) // 2 on-time of 3 attended
        assertEquals(3L, top.constancyStreak) // last 3 consecutive non-absent
        assertEquals(17.0, top.progressScore, 0.01) // avg(16, 18)
        assertEquals(1L, top.recognitionsCount)
        assertTrue(top.participationScore > 0.0)
    }

    @Test
    fun `ReportExportHelper generates valid OpenXML xlsx package with escaped XML and numeric types`() {
        val bytes = ReportExportHelper.buildXlsxBytes(
            sheetName = "Finanzas/2026:Q4",
            headers = listOf("Alumno & Tutor", "Monto S/", "Codigo"),
            rows = listOf(
                listOf("Luis <Pérez>", "70.00", "00123"),
                listOf("Ana \"López\"", "0", "00456")
            )
        )
        assertTrue(bytes.isNotEmpty())
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                entry = zis.nextEntry
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        val sheet = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("Luis &lt;Pérez&gt;"))
        assertTrue(sheet.contains("Ana &quot;López&quot;"))
        // Leading-zero code must remain inline string, not numeric
        assertTrue(sheet.contains("t=\"inlineStr\""))
        assertTrue(sheet.contains("<v>70.00</v>"))
        assertTrue(sheet.contains("<v>0</v>"))
    }

    @Test
    fun `Izipay CloudFunctionsGateway stays safely disabled pre-Blaze and preserves strict RBAC portal routing`() = runTest {
        val gateway = FirebaseCloudFunctionsGateway(
            functionsProvider = { throw AssertionError("Must not invoke FirebaseFunctions pre-Blaze") },
            enabledProvider = { false }
        )
        val sessionRes = gateway.createIzipayPaymentSession(CreateIzipaySessionRequest("fee_1"))
        val verifyRes = gateway.verifyIzipayPayment(VerifyIzipayPaymentRequest("fee_1", "ORD-1", "{}", "hash"))
        assertTrue(sessionRes.exceptionOrNull() is CloudFunctionsNotDeployedException)
        assertTrue(verifyRes.exceptionOrNull() is CloudFunctionsNotDeployedException)

        val teacher = UserAccount(userId = "t1", email = "coach@club.pe", role = UserRole.TEACHER.name)
        assertFalse(teacher.parsedRole.isAdminAccess)
        assertEquals(PortalDestination.TEACHER_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(teacher))
    }
}
