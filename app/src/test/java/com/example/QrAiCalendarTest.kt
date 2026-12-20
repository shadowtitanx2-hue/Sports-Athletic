package com.example

import com.example.data.AiAssistantRepository
import com.example.data.FinanceCalculators
import com.example.model.AcademyEvent
import com.example.model.AttendanceQrToken
import com.example.model.ClassSession
import com.example.model.FeeStatus
import com.example.model.SportEvaluation
import com.example.model.SportsAiTaskType
import com.example.model.StudentFee
import com.example.model.TeamCallUp
import com.example.model.Tournament
import com.example.model.TournamentMatch
import com.example.model.TrainingPlan
import com.example.util.AiPiiSanitizer
import com.example.util.QrAttendanceEngine
import com.example.util.QrCodeMatrixEncoder
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Date

@RunWith(RobolectricTestRunner::class)
class QrAiCalendarTest {

    @Test
    fun qrMatrixEncoderProducesValidFinderTimingDarkModuleAndRejectsOversize() {
        val m1 = QrCodeMatrixEncoder.encode("SALQR|v1|s1|QRABCDEF12")
        assertTrue(m1.size in listOf(21, 25, 29, 33, 37, 41))
        assertTrue(m1.all { it.size == m1.size })
        val n = m1.size

        fun assertFinder(top: Int, left: Int) {
            for (r in 0..6) {
                for (c in 0..6) {
                    val expected = r == 0 || r == 6 || c == 0 || c == 6 || (r in 2..4 && c in 2..4)
                    assertEquals("Finder ($top+$r,$left+$c)", expected, m1[top + r][left + c])
                }
            }
        }
        assertFinder(0, 0)
        assertFinder(0, n - 7)
        assertFinder(n - 7, 0)

        // Dark module is strictly (4*version + 9, 8) == (size - 8, 8)
        assertTrue(m1[n - 8][8])

        // Timing patterns alternate dark/light starting dark on (6,8) and (8,6)
        for (i in 8 until n - 8) {
            val expected = i % 2 == 0
            assertEquals("Row timing $i", expected, m1[6][i])
            assertEquals("Col timing $i", expected, m1[i][6])
        }

        // Larger payload scales up cleanly; > 106 bytes throws IllegalArgumentException
        val mLarge = QrCodeMatrixEncoder.encode("A".repeat(80))
        assertEquals(37, mLarge.size)
        assertThrows(IllegalArgumentException::class.java) {
            QrCodeMatrixEncoder.encode("A".repeat(107))
        }
    }

    @Test
    fun qrAttendanceEngineRoundTripExpirationAndDeterministicId() {
        val generated = QrAttendanceEngine.generateTokenId(10)
        assertTrue(generated.startsWith("QR"))
        assertEquals(12, generated.length)

        val encoded = QrAttendanceEngine.encodePayload("sess_42", generated)
        val decoded = QrAttendanceEngine.decodePayload(encoded)
        assertNotNull(decoded)
        assertEquals("v1", decoded!!.version)
        assertEquals("sess_42", decoded.sessionId)
        assertEquals(generated, decoded.tokenId)

        // Raw short code accepted case-insensitively
        val rawDecoded = QrAttendanceEngine.decodePayload("  ${generated.lowercase()} ")
        assertNotNull(rawDecoded)
        assertEquals("", rawDecoded!!.sessionId)
        assertEquals(generated, rawDecoded.tokenId)

        // Invalid payloads rejected
        assertNull(QrAttendanceEngine.decodePayload(""))
        assertNull(QrAttendanceEngine.decodePayload("BAD|v1|s1|QRABCDEF12"))
        assertNull(QrAttendanceEngine.decodePayload("SALQR|v2|s1|QRABCDEF12"))
        assertNull(QrAttendanceEngine.decodePayload("SALQR|v1||QRABCDEF12"))
        assertNull(QrAttendanceEngine.decodePayload("abc"))

        assertEquals("att_sess_42_uid_9", QrAttendanceEngine.deterministicAttendanceId("sess_42", "uid_9"))

        val now = 1_700_000_000_000L
        val activeToken = AttendanceQrToken(tokenId = generated, expiresAt = Timestamp(Date(now + 125_000L)), revoked = false)
        val expiredToken = AttendanceQrToken(tokenId = generated, expiresAt = Timestamp(Date(now - 1_000L)), revoked = false)
        val revokedToken = AttendanceQrToken(tokenId = generated, expiresAt = Timestamp(Date(now + 125_000L)), revoked = true)
        assertFalse(QrAttendanceEngine.isTokenExpired(activeToken, now))
        assertTrue(QrAttendanceEngine.isTokenExpired(expiredToken, now))
        assertTrue(QrAttendanceEngine.isTokenExpired(revokedToken, now))
        assertEquals(125L, QrAttendanceEngine.remainingSeconds(activeToken, now))
        assertEquals("02:05", QrAttendanceEngine.formatRemainingSeconds(125L))
        assertEquals("00:00", QrAttendanceEngine.formatRemainingSeconds(-5L))
    }

    @Test
    fun aiPiiSanitizerPseudonymizesRestoresStripsContactsAndBlocksUnsafeTerms() {
        val map = AiPiiSanitizer.buildPseudonymMap(
            listOf("u1" to "Mateo Rojas", "u2" to "Sofía Paredes")
        )
        val uidToName = mapOf("u1" to "Mateo Rojas", "u2" to "Sofía Paredes")
        val raw = "Mateo Rojas (mateo@club.pe, 987654321, DNI 71234567) y Sofía Paredes entrenaron pases."
        val safe = map.pseudonymize(raw, uidToName)
        assertFalse(safe.contains("Mateo"))
        assertFalse(safe.contains("Sofía"))
        assertFalse(safe.contains("mateo@club.pe"))
        assertFalse(safe.contains("987654321"))
        assertFalse(safe.contains("71234567"))
        assertTrue(safe.contains("Deportista A"))
        assertTrue(safe.contains("Deportista B"))

        val restored = map.restoreNames("Buen control de balón de Deportista A y apoyo de Deportista B.")
        assertTrue(restored.contains("Mateo Rojas"))
        assertTrue(restored.contains("Sofía Paredes"))

        assertTrue(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("Necesito un diagnóstico de fractura"))
        assertTrue(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("Plan para bajar de peso rápido"))
        assertFalse(AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms("Mejorar precisión de pase corto y coordinación"))
    }

    @Test
    fun aiAssistantParserHandlesCleanAndFencedJson() {
        val clean = """
            {
              "title": "Resumen Sub-12",
              "summary": "Buen ritmo colectivo en transiciones.",
              "bulletPoints": ["Mantener amplitud", "Reforzar perfilado"],
              "cautions": "Pausas de hidratación cada 15 min.",
              "disclaimer": "Borrador sujeto a revisión docente."
            }
        """.trimIndent()
        val parsed = AiAssistantRepository.parseSportsAssistantJson(SportsAiTaskType.SESSION_SUMMARY, clean, "gemini-2.5-flash")
        assertEquals("Resumen Sub-12", parsed.title)
        assertEquals(2, parsed.bulletPoints.size)
        assertEquals("gemini-2.5-flash", parsed.modelUsed)

        val fenced = "```json\n$clean\n```"
        val parsedFenced = AiAssistantRepository.parseSportsAssistantJson(SportsAiTaskType.DRILL_SUGGESTIONS, fenced, "gemini-2.5-flash")
        assertEquals(SportsAiTaskType.DRILL_SUGGESTIONS, parsedFenced.taskType)
        assertEquals("Buen ritmo colectivo en transiciones.", parsedFenced.summary)
    }

    @Test
    fun unifiedCalendarMergesAllEightTypesFiltersExclusionsAndDeduplicates() {
        val session = ClassSession(id = "1", sessionDate = "2026-12-18", startMinutes = 960, endMinutes = 1020, groupId = "g1", groupName = "Sub-12")
        val event = AcademyEvent(id = "1", eventDate = "2026-12-19", title = "Festival SAL")
        val planActive = TrainingPlan(id = "1", planDate = "2026-12-20", title = "Pases", isTemplate = false, status = "APPROVED")
        val planTemplate = TrainingPlan(id = "2", planDate = "2026-12-20", title = "Plantilla", isTemplate = true, status = "APPROVED")
        val planCancelled = TrainingPlan(id = "3", planDate = "2026-12-20", title = "Cancelado", isTemplate = false, status = "CANCELLED")
        val tournament = Tournament(id = "1", name = "Copa Verano", startDate = "2026-12-21", status = "OPEN")
        val match = TournamentMatch(id = "1", tournamentName = "Copa Verano", homeTeamName = "SAL A", awayTeamName = "SAL B", matchDate = "2026-12-22", matchTime = "10:00", status = "SCHEDULED")
        val callUpPub = TeamCallUp(id = "1", title = "Fecha 1", eventDate = "2026-12-22", eventTime = "09:00", status = "PUBLISHED")
        val callUpDraft = TeamCallUp(id = "2", title = "Borrador", eventDate = "2026-12-22", eventTime = "09:00", status = "DRAFT")
        val evaluation = SportEvaluation(id = "1", evaluationDate = "2026-12-23", studentName = "Mateo", overallScore = 4.5)
        val feePending = StudentFee(id = "1", month = 12, year = 2026, dueDate = "2026-12-24", finalAmountPen = 70.0, status = FeeStatus.PENDIENTE.name)
        val feePaid = StudentFee(id = "2", month = 12, year = 2026, dueDate = "2026-12-24", finalAmountPen = 70.0, status = FeeStatus.PAGADO.name)

        val items = FinanceCalculators.buildUnifiedCalendar(
            sessions = listOf(session, session), // duplicate ID
            events = listOf(event),
            trainingPlans = listOf(planActive, planTemplate, planCancelled),
            fees = listOf(feePending, feePaid),
            tournaments = listOf(tournament),
            matches = listOf(match),
            callUps = listOf(callUpPub, callUpDraft),
            evaluations = listOf(evaluation)
        )

        assertEquals(8, items.size)
        val categories = items.map { it.categoryKey }.toSet()
        assertEquals(setOf("SESSION", "EVENT", "PLAN", "TOURNAMENT", "MATCH", "CALLUP", "EVALUATION", "FEE"), categories)
        assertTrue(items.none { it.title.contains("Plantilla") || it.title.contains("Cancelado") || it.title.contains("Borrador") })
    }
}
