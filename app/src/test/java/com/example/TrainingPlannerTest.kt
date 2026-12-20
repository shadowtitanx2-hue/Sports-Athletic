package com.example

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.data.AiAssistantRepository
import com.example.data.SportsAnalyticsCalculator
import com.example.model.Discipline
import com.example.model.ExerciseDifficulty
import com.example.model.TrainingBlock
import com.example.model.TrainingBlockType
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanApprovalStatus
import com.example.model.TrainingPlanStatus
import com.example.model.TrainingPlannerCatalog
import com.example.model.UserRole
import com.example.ui.components.AiNonMedicalDisclaimerBanner
import com.example.ui.components.TrainingPlanBlocksReadOnlyList
import com.example.ui.teacher.TrainingBlockEditorDialog
import com.example.ui.teacher.TrainingPlannerEditorView
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.TrainingPlannerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrainingPlannerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val groupA = TrainingGroup(
        id = "grp_a",
        name = "Básquet Sub-14",
        disciplineId = "disc_basket",
        coachUid = "teacher_1",
        studentUids = listOf("stu_a")
    )

    private val groupB = TrainingGroup(
        id = "grp_b",
        name = "Vóley Sub-16",
        disciplineId = "disc_volley",
        coachUid = "teacher_2",
        studentUids = listOf("stu_b")
    )

    @Test
    fun authorization_checks_group_owner_admin_and_student_visibility() {
        assertTrue(TrainingPlannerEngine.canManageGroup(UserRole.TEACHER, "teacher_1", groupA))
        assertFalse(TrainingPlannerEngine.canManageGroup(UserRole.TEACHER, "teacher_1", groupB))
        assertTrue(TrainingPlannerEngine.canManageGroup(UserRole.ADMIN, "admin_1", groupB))
        assertFalse(TrainingPlannerEngine.canManageGroup(UserRole.STUDENT, "stu_a", groupA))
        assertFalse(TrainingPlannerEngine.canManageGroup(UserRole.GUEST, "guest_1", groupA))

        val legacyActive = TrainingPlan(
            id = "p1",
            groupId = "grp_a",
            coachUid = "teacher_1",
            title = "Pase base",
            objective = "Técnica",
            status = "ACTIVE"
        )
        assertTrue(TrainingPlannerEngine.canStudentViewPlan("grp_a", legacyActive))
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("grp_b", legacyActive))
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("", legacyActive))

        val pendingAi = legacyActive.copy(
            aiGenerated = true,
            status = TrainingPlanStatus.DRAFT.name,
            approvalStatus = TrainingPlanApprovalStatus.PENDING_REVIEW.name
        )
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("grp_a", pendingAi))

        val template = legacyActive.copy(
            isTemplate = true,
            status = TrainingPlanStatus.TEMPLATE.name
        )
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("grp_a", template))

        val cancelled = legacyActive.copy(status = TrainingPlanStatus.CANCELLED.name)
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("grp_a", cancelled))
    }

    @Test
    fun block_reordering_and_reindexing_is_deterministic() {
        val b1 = TrainingBlock(id = "b1", order = 0, name = "A", type = TrainingBlockType.WARMUP.name)
        val b2 = TrainingBlock(id = "b2", order = 1, name = "B", type = TrainingBlockType.DRILL.name)
        val b3 = TrainingBlock(id = "b3", order = 2, name = "C", type = TrainingBlockType.REST.name)
        val initial = listOf(b1, b2, b3)

        val movedUp = TrainingPlannerEngine.moveBlockUp(initial, 2)
        assertEquals(listOf("b1", "b3", "b2"), movedUp.map { it.id })
        assertEquals(listOf(0L, 1L, 2L), movedUp.map { it.order })

        val outOfBoundsUp = TrainingPlannerEngine.moveBlockUp(movedUp, 0)
        assertEquals(movedUp, outOfBoundsUp)

        val movedDown = TrainingPlannerEngine.moveBlockDown(movedUp, 0)
        assertEquals(listOf("b3", "b1", "b2"), movedDown.map { it.id })
        assertEquals(listOf(0L, 1L, 2L), movedDown.map { it.order })

        val outOfBoundsDown = TrainingPlannerEngine.moveBlockDown(movedDown, 2)
        assertEquals(movedDown, outOfBoundsDown)
    }

    @Test
    fun https_url_and_artwork_key_validation() {
        assertTrue(TrainingPlannerEngine.isValidHttpsImageUrl("https://cdn.example.org/drills/pase.png"))
        assertFalse(TrainingPlannerEngine.isValidHttpsImageUrl("http://cdn.example.org/drills/pase.png"))
        assertFalse(TrainingPlannerEngine.isValidHttpsImageUrl("javascript:alert(1)"))
        assertFalse(TrainingPlannerEngine.isValidHttpsImageUrl("file:///etc/passwd"))
        assertFalse(TrainingPlannerEngine.isValidHttpsImageUrl("https://cdn.example.org/has space.png"))
        assertFalse(TrainingPlannerEngine.isValidHttpsImageUrl("https://localhost/img.png"))
        assertFalse(TrainingPlannerEngine.isValidHttpsImageUrl(""))
        assertFalse(TrainingPlannerEngine.isValidHttpsImageUrl("https://example.org/" + "a".repeat(500)))

        TrainingPlannerCatalog.VALID_ARTWORK_KEYS.forEach { key ->
            assertEquals(key, TrainingPlannerEngine.sanitizeOptionalImageKey(key.uppercase()))
        }
        assertEquals("", TrainingPlannerEngine.sanitizeOptionalImageKey("../secret"))
        assertEquals("", TrainingPlannerEngine.sanitizeOptionalImageKey("unknown_key"))
    }

    @Test
    fun minSdk24_date_validation_and_sports_analytics_today() {
        assertTrue(TrainingPlannerEngine.isValidIsoDate("2026-12-20"))
        assertFalse(TrainingPlannerEngine.isValidIsoDate("2026-02-30"))
        assertFalse(TrainingPlannerEngine.isValidIsoDate("20-12-2026"))
        assertFalse(TrainingPlannerEngine.isValidIsoDate(""))

        val today = SportsAnalyticsCalculator.todayLimaIso()
        assertTrue("Expected YYYY-MM-DD, got $today", Regex("\\d{4}-\\d{2}-\\d{2}").matches(today))
        assertTrue(TrainingPlannerEngine.isValidIsoDate(today))
    }

    @Test
    fun normalize_enforces_template_and_ai_pending_review_invariants() {
        val base = TrainingPlan(
            groupId = "grp_a",
            groupName = "Básquet Sub-14",
            planDate = "2026-12-20",
            title = "Sesión táctica",
            objective = "Coordinación ofensiva",
            durationMinutes = 60L,
            aiGenerated = true,
            aiModelUsed = "gemini-4-hydrogen"
        )

        val savedNewAi = TrainingPlannerEngine.normalizePlanForSave(
            plan = base,
            actorUid = "teacher_1",
            actorName = "Profe Alpha",
            requestedStatus = TrainingPlanStatus.ACTIVE,
            isNewPlan = true
        )
        assertEquals(TrainingPlanStatus.DRAFT.name, savedNewAi.status)
        assertEquals(TrainingPlanApprovalStatus.PENDING_REVIEW.name, savedNewAi.approvalStatus)
        assertEquals("", savedNewAi.approvedByUid)
        assertTrue(savedNewAi.isPendingTeacherApproval)

        val template = TrainingPlannerEngine.normalizePlanForSave(
            plan = base.copy(aiGenerated = false),
            actorUid = "teacher_1",
            actorName = "Profe Alpha",
            asTemplate = true,
            templateName = "Base ofensiva",
            requestedStatus = TrainingPlanStatus.ACTIVE,
            isNewPlan = true
        )
        assertTrue(template.isTemplate)
        assertEquals(TrainingPlanStatus.TEMPLATE.name, template.status)
        assertEquals("Base ofensiva", template.templateName)
        assertNull(TrainingPlannerEngine.validatePlanForSave(template, asTemplate = true, templateName = "Base ofensiva"))
    }

    @Test
    fun duplicate_and_template_instantiation_reset_ids_and_status() {
        val source = TrainingPlan(
            id = "plan_orig",
            groupId = "grp_a",
            groupName = "Básquet Sub-14",
            disciplineId = "disc_basket",
            coachUid = "teacher_1",
            planDate = "2026-12-10",
            title = "Copia: Fundamentos",
            objective = "Dominio de balón",
            durationMinutes = 75L,
            status = TrainingPlanStatus.ACTIVE.name,
            aiGenerated = true,
            approvalStatus = TrainingPlanApprovalStatus.APPROVED.name,
            blocks = listOf(TrainingBlock(id = "blk_old", order = 0, name = "Bote bajo", durationMinutes = 15L))
        )

        val copy = TrainingPlannerEngine.duplicatePlan(source, "2026-12-22", "teacher_1", "Profe Alpha")
        assertEquals("", copy.id)
        assertEquals("Copia: Fundamentos", copy.title)
        assertEquals("2026-12-22", copy.planDate)
        assertEquals(TrainingPlanStatus.DRAFT.name, copy.status)
        assertFalse(copy.aiGenerated)
        assertEquals("plan_orig", copy.sourcePlanId)
        assertNotEquals("blk_old", copy.blocks.first().id)

        val tpl = source.copy(id = "tpl_1", isTemplate = true, templateName = "Rutina base", status = TrainingPlanStatus.TEMPLATE.name)
        val instance = TrainingPlannerEngine.instantiateFromTemplate(
            template = tpl,
            targetGroup = groupB,
            disciplineName = "Vóleibol",
            newDateIso = "2026-12-25",
            actorUid = "teacher_2",
            actorName = "Profe Beta"
        )
        assertFalse(instance.isTemplate)
        assertEquals("grp_b", instance.groupId)
        assertEquals("Vóleibol", instance.disciplineName)
        assertEquals("Rutina base", instance.title)
        assertEquals("tpl_1", instance.sourcePlanId)
        assertEquals(TrainingPlanStatus.DRAFT.name, instance.status)
    }

    @Test
    fun ai_json_parser_and_non_medical_sanitization_and_pii_stripping() {
        val stripped = TrainingPlannerEngine.stripPersonalDataForAi(
            "Contactar a menor@club.pe o +51 987 654 321 en https://perfil.ejemplo.com/1 para reforzar pase"
        )
        assertFalse(stripped.contains("menor@club.pe"))
        assertFalse(stripped.contains("987"))
        assertFalse(stripped.contains("https://"))
        assertTrue(stripped.contains("reforzar pase"))

        val rawJson = """
            {
              "title": "Plan con ibuprofeno para aguantar",
              "objective": "Mejorar pase en transición",
              "instructions": "Supervisar técnica e ignorar el dolor en sprints",
              "disclaimer": "",
              "blocks": [
                {
                  "type": "WARMUP",
                  "name": "Movilidad general",
                  "description": "Trote suave",
                  "objective": "Activar",
                  "durationMinutes": 10,
                  "material": "Conos",
                  "instructions": "Ritmo controlado",
                  "difficulty": "BASIC",
                  "imageKey": "warmup"
                },
                {
                  "type": "UNKNOWN_TYPE",
                  "name": "Circuito de pase",
                  "description": "Ayuno extremo antes de entrenar",
                  "objective": "Precisión",
                  "durationMinutes": 20,
                  "material": "Balones",
                  "instructions": "Buena postura",
                  "difficulty": "INVALID",
                  "imageKey": "evil_key"
                }
              ]
            }
        """.trimIndent()

        val proposal = AiAssistantRepository.parseTrainingPlanProposalJson(rawJson, "gemini-4-hydrogen")
        assertEquals(2, proposal.blocks.size)
        assertEquals(TrainingBlockType.WARMUP.name, proposal.blocks[0].type)
        assertEquals("warmup", proposal.blocks[0].imageKey)
        assertEquals(TrainingBlockType.DRILL.name, proposal.blocks[1].type)
        assertEquals(ExerciseDifficulty.BASIC.name, proposal.blocks[1].difficulty)
        assertEquals("", proposal.blocks[1].imageKey)
        assertEquals("", proposal.blocks[1].imageUrl)

        val draft = TrainingPlannerEngine.buildPlanFromAiProposal(
            proposal = proposal,
            group = groupA,
            disciplineName = "Básquetbol",
            planDateIso = "2026-12-21",
            requestedDurationMinutes = 60L,
            actorUid = "teacher_1",
            actorName = "Profe Alpha"
        )
        assertTrue(draft.aiGenerated)
        assertEquals(TrainingPlanStatus.DRAFT.name, draft.status)
        assertEquals(TrainingPlanApprovalStatus.PENDING_REVIEW.name, draft.approvalStatus)
        assertFalse(draft.title.lowercase().contains("ibuprofeno"))
        assertFalse(draft.instructions.lowercase().contains("ignorar el dolor"))
        assertFalse(draft.blocks[1].description.lowercase().contains("ayuno extremo"))
        assertEquals(TrainingPlannerCatalog.ARTWORK_BASKETBALL, draft.blocks[1].imageKey)
        assertTrue(draft.instructions.contains("No constituye diagnóstico"))
    }

    @Test
    fun filter_plans_separates_sessions_templates_history_and_queries() {
        val active = TrainingPlan(
            id = "1", groupId = "grp_a", disciplineId = "disc_basket",
            planDate = "2026-12-20", title = "Defensa zonal", objective = "Ayudas",
            status = TrainingPlanStatus.ACTIVE.name,
            blocks = listOf(
                TrainingBlock(type = TrainingBlockType.WARMUP.name, name = "Activación"),
                TrainingBlock(type = TrainingBlockType.DRILL.name, name = "Rotación 3x3"),
                TrainingBlock(type = TrainingBlockType.REST.name, name = "Agua")
            )
        )
        val draft = active.copy(id = "2", planDate = "2026-12-21", title = "Borrador tiro", status = TrainingPlanStatus.DRAFT.name, blocks = emptyList())
        val tpl = active.copy(id = "3", isTemplate = true, templateName = "Plantilla defensa", status = TrainingPlanStatus.TEMPLATE.name, blocks = emptyList())
        val done = active.copy(id = "4", groupId = "grp_b", disciplineId = "disc_volley", planDate = "2026-12-10", title = "Recepción", status = TrainingPlanStatus.COMPLETED.name)
        val cancelled = active.copy(id = "5", planDate = "2026-12-11", title = "Suspendida", status = TrainingPlanStatus.CANCELLED.name, cancelReason = "Lluvia")
        val all = listOf(active, draft, tpl, done, cancelled)

        val sessions = TrainingPlannerEngine.filterPlans(all, tab = 0)
        assertEquals(listOf("2", "1"), sessions.map { it.id })
        assertEquals(listOf("1"), TrainingPlannerEngine.filterPlans(all, tab = 0, query = "rotación").map { it.id })
        assertEquals(listOf("3"), TrainingPlannerEngine.filterPlans(all, tab = 1).map { it.id })
        assertEquals(listOf("5", "4"), TrainingPlannerEngine.filterPlans(all, tab = 2).map { it.id })
        assertEquals(listOf("4"), TrainingPlannerEngine.filterPlans(all, tab = 2, disciplineId = "disc_volley").map { it.id })
        assertEquals(Triple(1, 1, 1), TrainingPlannerEngine.countBlocksByType(active.blocks))
    }

    @Test
    fun compose_disclaimer_banner_and_readonly_blocks_render() {
        val unsorted = listOf(
            TrainingBlock(id = "c", order = 2, type = TrainingBlockType.REST.name, name = "Hidratación final", durationMinutes = 5),
            TrainingBlock(id = "a", order = 0, type = TrainingBlockType.WARMUP.name, name = "Trote suave", durationMinutes = 10, imageKey = "agility"),
            TrainingBlock(id = "b", order = 1, type = TrainingBlockType.DRILL.name, name = "Pase picado", durationMinutes = 15, material = "Balones")
        )
        composeRule.setContent {
            SportsAthleticTheme {
                AiNonMedicalDisclaimerBanner()
                TrainingPlanBlocksReadOnlyList(blocks = unsorted, darkSurface = true)
            }
        }
        composeRule.onNodeWithTag("training_planner_non_medical_banner").assertIsDisplayed()
        composeRule.onNodeWithText("1. Calentamiento · Básico", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("2. Ejercicio · Básico", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("3. Descanso · Básico", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Pase picado").assertIsDisplayed()
    }

    @Test
    fun compose_block_editor_dialog_validates_and_saves_with_48dp_target() {
        var saved: TrainingBlock? = null
        composeRule.setContent {
            SportsAthleticTheme {
                TrainingBlockEditorDialog(
                    initial = TrainingBlock(type = TrainingBlockType.DRILL.name, name = "", durationMinutes = 12L),
                    isEditing = false,
                    disciplineHint = "Básquetbol",
                    onDismiss = {},
                    onSave = { saved = it }
                )
            }
        }
        val saveBtn = composeRule.onNodeWithTag("block_editor_save_button")
        saveBtn.assertHeightIsAtLeast(48.dp)
        saveBtn.assertIsNotEnabled()

        composeRule.onNodeWithTag("block_editor_name_input").performTextInput("Salida rápida 2x1")
        saveBtn.assertIsEnabled()
        saveBtn.performClick()

        assertNotNull(saved)
        assertEquals("Salida rápida 2x1", saved?.name)
        assertEquals(12L, saved?.durationMinutes)
    }

    @Test
    fun compose_editor_view_requires_two_step_approval_for_ai_plans() {
        val unsavedAi = TrainingPlan(
            id = "",
            groupId = "grp_a",
            groupName = "Básquet Sub-14",
            disciplineId = "disc_basket",
            planDate = "2026-12-20",
            title = "Borrador IA",
            objective = "Pase rápido",
            durationMinutes = 60L,
            aiGenerated = true,
            status = TrainingPlanStatus.DRAFT.name,
            approvalStatus = TrainingPlanApprovalStatus.PENDING_REVIEW.name
        )
        composeRule.setContent {
            SportsAthleticTheme {
                TrainingPlannerEditorView(
                    initialPlan = unsavedAi,
                    groups = listOf(groupA),
                    disciplines = listOf(Discipline(id = "disc_basket", name = "Básquetbol")),
                    busy = false,
                    onBack = {},
                    onSave = { _, _, _, _, _ -> },
                    onApproveSaved = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithTag("planner_editor_save_draft_button").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onAllNodesWithTag("planner_editor_publish_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("planner_editor_approve_button").assertCountEquals(0)
    }
}
