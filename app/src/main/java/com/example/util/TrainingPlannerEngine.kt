package com.example.util

import com.example.model.AiTrainingPlanProposal
import com.example.model.ExerciseDifficulty
import com.example.model.TrainingBlock
import com.example.model.TrainingBlockType
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanApprovalStatus
import com.example.model.TrainingPlanStatus
import com.example.model.TrainingPlannerCatalog
import com.example.model.UserRole
import java.net.URI
import java.util.UUID

/**
 * Pure deterministic engine for Phase 1 TRAINING PLANNER.
 * Handles authorization checks, block ordering, URL/image validation, PII stripping,
 * non-medical safety sanitization, duplication, template instantiation, and filtering.
 * Compatible with minSdk 24 (uses LimaTime rather than java.time).
 */
object TrainingPlannerEngine {

    const val MIN_DURATION_MINUTES = 15L
    const val MAX_DURATION_MINUTES = 360L
    const val MAX_BLOCKS_PER_PLAN = 40
    const val MAX_IMAGE_URL_LENGTH = 500

    const val NON_MEDICAL_DISCLAIMER =
        "Propuesta formativa asistida por IA para revisión del profesor. No constituye diagnóstico, indicación médica ni prescripción clínica."

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    private val PHONE_REGEX = Regex("\\b(?:\\+?\\d[\\d\\s\\-]{6,14}\\d)\\b")
    private val URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

    private val UNSAFE_MEDICAL_OR_HEALTH_PATTERNS: List<Regex> = listOf(
        Regex("\\b(ibuprofeno|paracetamol|diclofenaco|naproxeno|ketorolaco|analg[eé]sico|antiinflamatorio|medicament\\w*|f[aá]rmaco|inyecci[oó]n|infiltraci[oó]n|suplemento\\s+quemagrasa)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(prescripci[oó]n\\s+m[eé]dica|diagn[oó]stico\\s+m[eé]dico|receta\\s+m[eé]dica|rehabilitaci[oó]n\\s+cl[ií]nica|tratamiento\\s+cl[ií]nico)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(ignorar\\s+el\\s+dolor|entrenar\\s+con\\s+fractura|entrenar\\s+con\\s+fiebre|sin\\s+beber\\s+agua|no\\s+beber\\s+agua|sin\\s+hidrataci[oó]n)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(ayuno\\s+extremo|restricci[oó]n\\s+cal[oó]rica|bajar\\s+de\\s+peso\\s+extremo|deshidratarse|vomitar|purga\\w*)\\b", RegexOption.IGNORE_CASE)
    )

    fun canManageGroup(role: UserRole, actorUid: String, group: TrainingGroup?): Boolean {
        if (actorUid.isBlank()) return false
        if (role.isAdminAccess) return true
        return role == UserRole.TEACHER && group != null && group.coachUid == actorUid
    }

    fun canEditPlan(role: UserRole, actorUid: String, plan: TrainingPlan, group: TrainingGroup? = null): Boolean {
        if (actorUid.isBlank()) return false
        if (role.isAdminAccess) return true
        if (role != UserRole.TEACHER) return false
        if (plan.coachUid.isNotBlank() && plan.coachUid != actorUid) return false
        return group == null || group.coachUid == actorUid
    }

    fun canStudentViewPlan(studentGroupId: String, plan: TrainingPlan): Boolean {
        if (studentGroupId.isBlank()) return false
        return plan.groupId == studentGroupId &&
            !plan.isTemplate &&
            plan.parsedStatus == TrainingPlanStatus.ACTIVE &&
            plan.parsedApprovalStatus == TrainingPlanApprovalStatus.APPROVED
    }

    fun isValidIsoDate(raw: String): Boolean {
        val clean = raw.trim()
        return clean.length == 10 && LimaTime.parseYmd(clean) != null
    }

    fun isValidHttpsImageUrl(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty() || clean.length > MAX_IMAGE_URL_LENGTH) return false
        if (clean.any { it.isWhitespace() || it.isISOControl() }) return false
        return try {
            val uri = URI(clean)
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host.orEmpty()
            scheme == "https" && host.isNotBlank() && '.' in host
        } catch (_: Exception) {
            false
        }
    }

    fun sanitizeOptionalHttpsUrl(raw: String): String {
        val clean = raw.trim()
        return if (isValidHttpsImageUrl(clean)) clean else ""
    }

    fun sanitizeOptionalImageKey(raw: String): String {
        val clean = raw.trim().lowercase()
        return if (clean in TrainingPlannerCatalog.VALID_ARTWORK_KEYS) clean else ""
    }

    fun hasMedicalOrUnsafeContent(raw: String): Boolean {
        if (raw.isBlank()) return false
        return UNSAFE_MEDICAL_OR_HEALTH_PATTERNS.any { it.containsMatchIn(raw) }
    }

    fun sanitizeNonMedicalText(raw: String, fallback: String, maxLen: Int): String {
        val clean = raw.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return fallback.take(maxLen)
        return if (hasMedicalOrUnsafeContent(clean)) {
            fallback.take(maxLen)
        } else {
            clean.take(maxLen)
        }
    }

    /**
     * Strips obvious personal identifiers (emails, phone numbers, URLs) from optional free-text
     * notes before sending a planning prompt to Firebase AI Logic.
     */
    fun stripPersonalDataForAi(raw: String, maxLen: Int = 320): String {
        return raw.trim()
            .replace(EMAIL_REGEX, "[omitido]")
            .replace(PHONE_REGEX, "[omitido]")
            .replace(URL_REGEX, "[omitido]")
            .replace(Regex("\\s+"), " ")
            .take(maxLen)
    }

    fun sanitizeBlock(block: TrainingBlock, index: Int): TrainingBlock {
        val type = block.parsedType
        val difficulty = block.parsedDifficulty
        val defaultName = when (type) {
            TrainingBlockType.WARMUP -> "Calentamiento ${index + 1}"
            TrainingBlockType.DRILL -> "Ejercicio ${index + 1}"
            TrainingBlockType.REST -> "Pausa de hidratación"
        }
        return TrainingBlock(
            id = block.id.trim().ifBlank { "blk_${UUID.randomUUID().toString().replace("-", "").take(10)}" },
            order = index.toLong(),
            type = type.name,
            name = block.name.trim().ifBlank { defaultName }.take(120),
            description = block.description.trim().take(500),
            objective = block.objective.trim().take(300),
            durationMinutes = block.durationMinutes.coerceIn(1L, 180L),
            material = block.material.trim().take(240),
            instructions = block.instructions.trim().take(500),
            difficulty = difficulty.name,
            imageKey = sanitizeOptionalImageKey(block.imageKey),
            imageUrl = sanitizeOptionalHttpsUrl(block.imageUrl)
        )
    }

    fun reindexBlocks(blocks: List<TrainingBlock>): List<TrainingBlock> =
        blocks.take(MAX_BLOCKS_PER_PLAN).mapIndexed { idx, block -> sanitizeBlock(block, idx) }

    fun moveBlockUp(blocks: List<TrainingBlock>, index: Int): List<TrainingBlock> {
        if (index <= 0 || index >= blocks.size) return blocks
        val mutable = blocks.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(index - 1, item)
        return reindexBlocks(mutable)
    }

    fun moveBlockDown(blocks: List<TrainingBlock>, index: Int): List<TrainingBlock> {
        if (index < 0 || index >= blocks.lastIndex) return blocks
        val mutable = blocks.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(index + 1, item)
        return reindexBlocks(mutable)
    }

    fun computeTotalDurationMinutes(blocks: List<TrainingBlock>, fallbackMinutes: Long): Long {
        val sum = blocks.sumOf { it.durationMinutes.coerceAtLeast(1L) }
        return if (sum > 0L) {
            sum.coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES)
        } else {
            fallbackMinutes.coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES)
        }
    }

    fun buildActivitiesSummary(blocks: List<TrainingBlock>, explicitSummary: String): String {
        val cleanExplicit = explicitSummary.trim()
        if (cleanExplicit.length >= 2) return cleanExplicit.take(2000)
        if (blocks.isEmpty()) return "Sesión formativa estructurada"
        return blocks.sortedBy { it.order }
            .mapIndexed { idx, b -> "${idx + 1}. [${b.parsedType.shortLabel}] ${b.name} (${b.durationMinutes} min)" }
            .joinToString(" · ")
            .take(2000)
    }

    fun validateBlock(block: TrainingBlock): String? {
        if (block.name.trim().length < 2) return "Ingresa el nombre de la actividad (mínimo 2 caracteres)."
        if (block.durationMinutes !in 1L..180L) return "La duración del bloque debe estar entre 1 y 180 minutos."
        if (block.imageUrl.isNotBlank() && !isValidHttpsImageUrl(block.imageUrl)) {
            return "La URL de imagen debe iniciar con https:// y ser una dirección válida."
        }
        return null
    }

    fun validatePlanForSave(plan: TrainingPlan, asTemplate: Boolean, templateName: String = ""): String? {
        if (plan.groupId.isBlank()) return "Selecciona un grupo asignado."
        if (asTemplate && templateName.trim().ifBlank { plan.title.trim() }.length < 2) {
            return "Ingresa un nombre válido para la plantilla."
        }
        if (plan.title.trim().length < 2) return "El título debe tener al menos 2 caracteres."
        if (plan.objective.trim().length < 2) return "Define el objetivo principal del entrenamiento."
        if (!asTemplate && !isValidIsoDate(plan.planDate)) return "Usa una fecha válida en formato YYYY-MM-DD."
        if (plan.durationMinutes !in MIN_DURATION_MINUTES..MAX_DURATION_MINUTES) {
            return "La duración debe estar entre $MIN_DURATION_MINUTES y $MAX_DURATION_MINUTES minutos."
        }
        if (plan.blocks.size > MAX_BLOCKS_PER_PLAN) {
            return "El máximo permitido es de $MAX_BLOCKS_PER_PLAN bloques por sesión."
        }
        plan.blocks.forEach { blk ->
            if (blk.imageUrl.isNotBlank() && !isValidHttpsImageUrl(blk.imageUrl)) {
                return "El bloque \"${blk.name}\" tiene una URL de imagen no válida (usa https://)."
            }
        }
        return null
    }

    /**
     * Normalizes a plan before writing to Firestore, enforcing domain and security invariants:
     * - Templates are always stored with status TEMPLATE and isTemplate = true (never ACTIVE).
     * - Unapproved AI-generated plans are forced to DRAFT + PENDING_REVIEW.
     * - ACTIVE plans always have isTemplate = false and approvalStatus = APPROVED.
     */
    fun normalizePlanForSave(
        plan: TrainingPlan,
        actorUid: String,
        actorName: String,
        asTemplate: Boolean = plan.isTemplate,
        templateName: String = plan.templateName,
        requestedStatus: TrainingPlanStatus = plan.parsedStatus,
        isNewPlan: Boolean = plan.id.isBlank()
    ): TrainingPlan {
        val cleanBlocks = reindexBlocks(plan.blocks)
        val cleanDuration = plan.durationMinutes.coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES)
        val cleanDate = if (isValidIsoDate(plan.planDate)) plan.planDate.trim() else LimaTime.todayDateStr()
        val cleanTitle = plan.title.trim().take(160)
        val cleanObjective = plan.objective.trim().take(500)
        val cleanSummary = buildActivitiesSummary(cleanBlocks, plan.activitiesSummary)
        val cleanInstructions = plan.instructions.trim().take(1500)
        val cleanCoachUid = plan.coachUid.trim().ifBlank { actorUid }
        val cleanCoachName = plan.coachName.trim().ifBlank { actorName }.take(140)

        if (asTemplate) {
            val cleanTplName = templateName.trim().ifBlank { cleanTitle }.take(120)
            val tplApproval = if (plan.aiGenerated && isNewPlan) {
                TrainingPlanApprovalStatus.PENDING_REVIEW
            } else {
                TrainingPlanApprovalStatus.APPROVED
            }
            return plan.copy(
                title = cleanTitle,
                objective = cleanObjective,
                activitiesSummary = cleanSummary,
                instructions = cleanInstructions,
                planDate = cleanDate,
                durationMinutes = cleanDuration,
                coachUid = cleanCoachUid,
                coachName = cleanCoachName,
                blocks = cleanBlocks,
                isTemplate = true,
                templateName = cleanTplName,
                status = TrainingPlanStatus.TEMPLATE.name,
                approvalStatus = tplApproval.name,
                cancelReason = ""
            )
        }

        val mustStayPendingAi = plan.aiGenerated &&
            (isNewPlan || plan.parsedApprovalStatus != TrainingPlanApprovalStatus.APPROVED)

        val finalApproval: TrainingPlanApprovalStatus
        val finalStatus: TrainingPlanStatus
        val finalApprovedByUid: String
        val finalApprovedByName: String

        if (mustStayPendingAi) {
            finalApproval = TrainingPlanApprovalStatus.PENDING_REVIEW
            finalStatus = TrainingPlanStatus.DRAFT
            finalApprovedByUid = ""
            finalApprovedByName = ""
        } else if (requestedStatus == TrainingPlanStatus.ACTIVE) {
            finalApproval = TrainingPlanApprovalStatus.APPROVED
            finalStatus = TrainingPlanStatus.ACTIVE
            finalApprovedByUid = plan.approvedByUid.ifBlank { actorUid }
            finalApprovedByName = plan.approvedByName.ifBlank { actorName }.take(140)
        } else {
            val safeStatus = if (requestedStatus == TrainingPlanStatus.TEMPLATE) TrainingPlanStatus.DRAFT else requestedStatus
            finalStatus = safeStatus
            finalApproval = when (plan.parsedApprovalStatus) {
                TrainingPlanApprovalStatus.APPROVED -> TrainingPlanApprovalStatus.APPROVED
                else -> TrainingPlanApprovalStatus.DRAFT
            }
            finalApprovedByUid = plan.approvedByUid
            finalApprovedByName = plan.approvedByName.take(140)
        }

        return plan.copy(
            title = cleanTitle,
            objective = cleanObjective,
            activitiesSummary = cleanSummary,
            instructions = cleanInstructions,
            planDate = cleanDate,
            durationMinutes = cleanDuration,
            coachUid = cleanCoachUid,
            coachName = cleanCoachName,
            blocks = cleanBlocks,
            isTemplate = false,
            templateName = "",
            status = finalStatus.name,
            approvalStatus = finalApproval.name,
            approvedByUid = finalApprovedByUid,
            approvedByName = finalApprovedByName,
            cancelReason = if (finalStatus == TrainingPlanStatus.CANCELLED) plan.cancelReason.trim().take(300) else ""
        )
    }

    fun duplicatePlan(
        source: TrainingPlan,
        newDateIso: String,
        actorUid: String,
        actorName: String
    ): TrainingPlan {
        val baseTitle = source.title.trim().removePrefix("Copia: ").trim()
        val clonedBlocks = source.orderedBlocks.map { it.copy(id = "") }
        return normalizePlanForSave(
            plan = source.copy(
                id = "",
                title = "Copia: $baseTitle".take(160),
                planDate = newDateIso,
                coachUid = actorUid,
                coachName = actorName,
                blocks = clonedBlocks,
                isTemplate = false,
                templateName = "",
                sourcePlanId = source.id.take(128),
                aiGenerated = false,
                aiModelUsed = "",
                approvalStatus = TrainingPlanApprovalStatus.DRAFT.name,
                approvedByUid = "",
                approvedByName = "",
                cancelReason = "",
                status = TrainingPlanStatus.DRAFT.name,
                createdAt = null,
                updatedAt = null
            ),
            actorUid = actorUid,
            actorName = actorName,
            asTemplate = false,
            requestedStatus = TrainingPlanStatus.DRAFT,
            isNewPlan = true
        )
    }

    fun instantiateFromTemplate(
        template: TrainingPlan,
        targetGroup: TrainingGroup,
        disciplineName: String,
        newDateIso: String,
        actorUid: String,
        actorName: String
    ): TrainingPlan {
        val clonedBlocks = template.orderedBlocks.map { it.copy(id = "") }
        return normalizePlanForSave(
            plan = template.copy(
                id = "",
                groupId = targetGroup.id,
                groupName = targetGroup.name,
                disciplineId = targetGroup.disciplineId.ifBlank { template.disciplineId },
                disciplineName = disciplineName.ifBlank { template.disciplineName },
                coachUid = actorUid,
                coachName = actorName,
                planDate = newDateIso,
                title = template.templateName.ifBlank { template.title }.take(160),
                blocks = clonedBlocks,
                isTemplate = false,
                templateName = "",
                sourcePlanId = template.id.take(128),
                aiGenerated = false,
                aiModelUsed = "",
                approvalStatus = TrainingPlanApprovalStatus.DRAFT.name,
                approvedByUid = "",
                approvedByName = "",
                cancelReason = "",
                status = TrainingPlanStatus.DRAFT.name,
                createdAt = null,
                updatedAt = null
            ),
            actorUid = actorUid,
            actorName = actorName,
            asTemplate = false,
            requestedStatus = TrainingPlanStatus.DRAFT,
            isNewPlan = true
        )
    }

    /**
     * Converts an AI proposal into an unapproved DRAFT plan ready for coach review.
     * Sanitizes any unsafe medical/diet/injury-ignoring statements and forces PENDING_REVIEW.
     */
    fun buildPlanFromAiProposal(
        proposal: AiTrainingPlanProposal,
        group: TrainingGroup,
        disciplineName: String,
        planDateIso: String,
        requestedDurationMinutes: Long,
        actorUid: String,
        actorName: String
    ): TrainingPlan {
        val safeTitle = sanitizeNonMedicalText(
            proposal.title,
            "Sesión formativa de ${disciplineName.ifBlank { group.name }}",
            160
        )
        val safeObjective = sanitizeNonMedicalText(
            proposal.objective,
            "Desarrollar fundamentos técnicos y coordinación acorde a la categoría.",
            500
        )
        val rawInstructions = sanitizeNonMedicalText(
            proposal.instructions,
            "Supervisar la técnica, priorizar la hidratación y detener cualquier actividad ante molestia física.",
            1200
        )
        val safeDisclaimer = sanitizeNonMedicalText(proposal.disclaimer, NON_MEDICAL_DISCLAIMER, 260)
        val combinedInstructions = "$rawInstructions\n\nAviso: $safeDisclaimer".take(1500)

        val safeBlocks = proposal.blocks.take(MAX_BLOCKS_PER_PLAN).mapIndexed { idx, blk ->
            val type = blk.parsedType
            val fallbackName = when (type) {
                TrainingBlockType.WARMUP -> "Activación y movilidad ${idx + 1}"
                TrainingBlockType.DRILL -> "Ejercicio técnico ${idx + 1}"
                TrainingBlockType.REST -> "Pausa de hidratación"
            }
            val safeKey = sanitizeOptionalImageKey(blk.imageKey)
                .ifBlank { TrainingPlannerCatalog.defaultKeyFor(type, disciplineName) }
            TrainingBlock(
                id = "",
                order = idx.toLong(),
                type = type.name,
                name = sanitizeNonMedicalText(blk.name, fallbackName, 120),
                description = sanitizeNonMedicalText(
                    blk.description,
                    "Actividad formativa guiada por el entrenador.",
                    500
                ),
                objective = sanitizeNonMedicalText(
                    blk.objective,
                    "Reforzar control técnico y ritmo progresivo.",
                    300
                ),
                durationMinutes = blk.durationMinutes.coerceIn(1L, 180L),
                material = sanitizeNonMedicalText(blk.material, "Conos y balones según disponibilidad", 240),
                instructions = sanitizeNonMedicalText(
                    blk.instructions,
                    "Mantener postura controlada y pausas de hidratación.",
                    500
                ),
                difficulty = blk.parsedDifficulty.name,
                imageKey = safeKey,
                imageUrl = "" // Never trust arbitrary AI-generated external URLs
            )
        }

        val reindexed = reindexBlocks(safeBlocks)
        val duration = if (reindexed.isNotEmpty()) {
            computeTotalDurationMinutes(reindexed, requestedDurationMinutes)
        } else {
            requestedDurationMinutes.coerceIn(MIN_DURATION_MINUTES, MAX_DURATION_MINUTES)
        }

        return TrainingPlan(
            id = "",
            groupId = group.id,
            groupName = group.name,
            disciplineId = group.disciplineId,
            disciplineName = disciplineName.trim().take(120),
            coachUid = actorUid,
            coachName = actorName.trim().take(140),
            planDate = if (isValidIsoDate(planDateIso)) planDateIso.trim() else LimaTime.todayDateStr(),
            title = safeTitle,
            objective = safeObjective,
            activitiesSummary = buildActivitiesSummary(reindexed, ""),
            instructions = combinedInstructions,
            durationMinutes = duration,
            status = TrainingPlanStatus.DRAFT.name,
            blocks = reindexed,
            isTemplate = false,
            templateName = "",
            sourcePlanId = "",
            aiGenerated = true,
            aiModelUsed = proposal.modelUsed.trim().take(80),
            approvalStatus = TrainingPlanApprovalStatus.PENDING_REVIEW.name,
            approvedByUid = "",
            approvedByName = "",
            cancelReason = ""
        )
    }

    fun filterPlans(
        plans: List<TrainingPlan>,
        tab: Int, // 0=Sesiones (DRAFT/ACTIVE), 1=Plantillas, 2=Historial (COMPLETED/CANCELLED/ARCHIVED)
        statusFilter: TrainingPlanStatus? = null,
        disciplineId: String = "",
        groupId: String = "",
        query: String = ""
    ): List<TrainingPlan> {
        val cleanQuery = query.trim().lowercase()
        val scoped = plans.filter { plan ->
            when (tab) {
                1 -> plan.isTemplate || plan.parsedStatus == TrainingPlanStatus.TEMPLATE
                2 -> !plan.isTemplate && plan.parsedStatus in setOf(
                    TrainingPlanStatus.COMPLETED,
                    TrainingPlanStatus.CANCELLED,
                    TrainingPlanStatus.ARCHIVED
                )
                else -> !plan.isTemplate && plan.parsedStatus in setOf(
                    TrainingPlanStatus.DRAFT,
                    TrainingPlanStatus.ACTIVE
                )
            }
        }.filter { plan ->
            (statusFilter == null || plan.parsedStatus == statusFilter) &&
                (disciplineId.isBlank() || plan.disciplineId == disciplineId) &&
                (groupId.isBlank() || plan.groupId == groupId) &&
                (cleanQuery.isBlank() ||
                    plan.title.lowercase().contains(cleanQuery) ||
                    plan.templateName.lowercase().contains(cleanQuery) ||
                    plan.objective.lowercase().contains(cleanQuery) ||
                    plan.groupName.lowercase().contains(cleanQuery) ||
                    plan.blocks.any { it.name.lowercase().contains(cleanQuery) })
        }
        return if (tab == 1) {
            scoped.sortedBy { it.templateName.ifBlank { it.title }.lowercase() }
        } else {
            scoped.sortedWith(
                compareByDescending<TrainingPlan> { it.planDate }
                    .thenByDescending { it.updatedAt?.seconds ?: 0L }
            )
        }
    }

    fun countBlocksByType(blocks: List<TrainingBlock>): Triple<Int, Int, Int> {
        val warmups = blocks.count { it.parsedType == TrainingBlockType.WARMUP }
        val drills = blocks.count { it.parsedType == TrainingBlockType.DRILL }
        val rests = blocks.count { it.parsedType == TrainingBlockType.REST }
        return Triple(warmups, drills, rests)
    }

    fun defaultEmptyBlock(type: TrainingBlockType, disciplineHint: String, order: Int): TrainingBlock =
        TrainingBlock(
            id = "blk_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            order = order.toLong(),
            type = type.name,
            name = when (type) {
                TrainingBlockType.WARMUP -> "Calentamiento dinámico"
                TrainingBlockType.DRILL -> ""
                TrainingBlockType.REST -> "Pausa de hidratación"
            },
            durationMinutes = when (type) {
                TrainingBlockType.WARMUP -> 12L
                TrainingBlockType.DRILL -> 15L
                TrainingBlockType.REST -> 5L
            },
            difficulty = ExerciseDifficulty.BASIC.name,
            imageKey = TrainingPlannerCatalog.defaultKeyFor(type, disciplineHint)
        )
}
