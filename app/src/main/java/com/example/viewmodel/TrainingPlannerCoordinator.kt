package com.example.viewmodel

import com.example.data.AiAssistantRepository
import com.example.data.TrainingPlannerRepository
import com.example.model.AiTrainingPlanRequest
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanStatus
import com.example.model.TrainingPlannerAiUiState
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.util.LimaTime
import com.example.util.TrainingPlannerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates Phase 1 TRAINING PLANNER actions (CRUD, templates, duplication, status workflow,
 * and Firebase AI Logic plan proposals) while reusing `expansion.trainingPlansState` as the
 * single Firestore snapshot listener.
 */
class TrainingPlannerCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    val plansState: StateFlow<UiState<List<TrainingPlan>>>,
    private val plannerRepo: TrainingPlannerRepository,
    private val aiRepo: AiAssistantRepository,
    private val onFeedback: (String) -> Unit,
    private val eventDispatcher: com.example.data.CrossModuleEventDispatcher? = null,
    private val groupMemberUidsProvider: (String) -> List<String> = { emptyList() }
) {
    private val uid: String = currentUser.userId
    private val role: UserRole = currentUser.parsedRole
    private val actorName: String = currentUser.fullName.ifBlank { currentUser.email.ifBlank { "Profesor" } }

    private val _aiState = MutableStateFlow<TrainingPlannerAiUiState>(TrainingPlannerAiUiState.Idle)
    val aiState: StateFlow<TrainingPlannerAiUiState> = _aiState.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private fun canCreateOrEdit(): Boolean = role.isAdminAccess || role == UserRole.TEACHER

    fun savePlan(
        draft: TrainingPlan,
        group: TrainingGroup?,
        requestedStatus: TrainingPlanStatus,
        asTemplate: Boolean = false,
        templateName: String = "",
        auditActionOverride: String? = null,
        onSaved: (TrainingPlan) -> Unit = {}
    ) {
        if (!canCreateOrEdit() || !TrainingPlannerEngine.canManageGroup(role, uid, group)) {
            onFeedback("Solo el profesor asignado a este grupo o un administrador puede guardar planes.")
            return
        }
        val isNew = draft.id.isBlank()
        if (!isNew && !TrainingPlannerEngine.canEditPlan(role, uid, draft, group)) {
            onFeedback("No tienes permiso para modificar este plan.")
            return
        }
        val validation = TrainingPlannerEngine.validatePlanForSave(draft, asTemplate, templateName)
        if (validation != null) {
            onFeedback(validation)
            return
        }
        val normalized = TrainingPlannerEngine.normalizePlanForSave(
            plan = draft,
            actorUid = uid,
            actorName = actorName,
            asTemplate = asTemplate,
            templateName = templateName,
            requestedStatus = requestedStatus,
            isNewPlan = isNew
        )
        val action = auditActionOverride ?: when {
            asTemplate -> "SAVE_TRAINING_TEMPLATE"
            normalized.aiGenerated && isNew -> "GENERATE_AI_TRAINING_PLAN"
            else -> "SAVE_TRAINING_PLAN"
        }
        scope.launch {
            _busy.value = true
            plannerRepo.savePlan(normalized, auditAction = action)
                .onSuccess { savedId ->
                    val saved = normalized.copy(id = savedId)
                    if (!asTemplate && !saved.isPendingTeacherApproval && saved.parsedStatus == TrainingPlanStatus.ACTIVE) {
                        val targets = (group?.studentUids.orEmpty() + groupMemberUidsProvider(saved.groupId))
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != uid }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.TRAINING_CREATED,
                            entityId = savedId,
                            entityTitle = saved.title.trim(),
                            eventDateIso = saved.planDate.ifBlank { LimaTime.todayDateStr() },
                            actorUid = uid,
                            affectedUids = targets,
                            groupId = saved.groupId,
                            groupName = saved.groupName,
                            disciplineId = saved.disciplineId,
                            versionTag = if (isNew) "v1" else System.currentTimeMillis().toString()
                        )
                    }
                    val message = when {
                        asTemplate -> "Plantilla guardada."
                        saved.isPendingTeacherApproval -> "Borrador asistido por IA guardado. Revísalo y apruébalo para publicar."
                        saved.parsedStatus == TrainingPlanStatus.ACTIVE -> "Plan publicado y visible para el grupo."
                        else -> "Borrador de entrenamiento guardado."
                    }
                    onFeedback(message)
                    onSaved(saved)
                }
                .onFailure { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo guardar el plan de entrenamiento.")
                }
            _busy.value = false
        }
    }

    fun approveAndPublishPlan(
        plan: TrainingPlan,
        group: TrainingGroup? = null,
        publishActive: Boolean = true,
        onDone: () -> Unit = {}
    ) {
        if (!TrainingPlannerEngine.canEditPlan(role, uid, plan, group)) {
            onFeedback("No tienes permiso para aprobar este plan.")
            return
        }
        if (group != null && !TrainingPlannerEngine.canManageGroup(role, uid, group)) {
            onFeedback("Solo el profesor del grupo puede aprobar este plan.")
            return
        }
        scope.launch {
            _busy.value = true
            plannerRepo.approvePlan(plan, approverName = actorName, publishActive = publishActive)
                .onSuccess {
                    if (publishActive && !plan.isTemplate) {
                        val targets = (group?.studentUids.orEmpty() + groupMemberUidsProvider(plan.groupId))
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != uid }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.TRAINING_CREATED,
                            entityId = plan.id,
                            entityTitle = plan.title.trim(),
                            eventDateIso = plan.planDate.ifBlank { LimaTime.todayDateStr() },
                            actorUid = uid,
                            affectedUids = targets,
                            groupId = plan.groupId,
                            groupName = plan.groupName,
                            disciplineId = plan.disciplineId,
                            versionTag = "APPROVED"
                        )
                    }
                    onFeedback(
                        if (plan.isTemplate) "Plantilla aprobada."
                        else if (publishActive) "Plan aprobado y publicado para el grupo."
                        else "Plan aprobado como borrador."
                    )
                    onDone()
                }
                .onFailure { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo aprobar el plan.")
                }
            _busy.value = false
        }
    }

    fun cancelPlan(plan: TrainingPlan, reason: String, group: TrainingGroup? = null, onDone: () -> Unit = {}) {
        if (!TrainingPlannerEngine.canEditPlan(role, uid, plan, group)) {
            onFeedback("No tienes permiso para cancelar este plan.")
            return
        }
        scope.launch {
            _busy.value = true
            plannerRepo.cancelPlan(plan, reason)
                .onSuccess {
                    if (!plan.isTemplate) {
                        val targets = (group?.studentUids.orEmpty() + groupMemberUidsProvider(plan.groupId))
                            .map { it.trim() }
                            .filter { it.isNotBlank() && it != uid }
                            .distinct()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.TRAINING_CANCELLED,
                            entityId = plan.id,
                            entityTitle = plan.title.trim(),
                            eventDateIso = plan.planDate.ifBlank { LimaTime.todayDateStr() },
                            actorUid = uid,
                            affectedUids = targets,
                            groupId = plan.groupId,
                            groupName = plan.groupName,
                            disciplineId = plan.disciplineId,
                            reason = reason.trim(),
                            versionTag = "CANCELLED",
                            isMandatory = true
                        )
                    }
                    onFeedback("Sesión cancelada.")
                    onDone()
                }
                .onFailure { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo cancelar la sesión.")
                }
            _busy.value = false
        }
    }

    fun markCompleted(plan: TrainingPlan, group: TrainingGroup? = null, onDone: () -> Unit = {}) {
        if (!TrainingPlannerEngine.canEditPlan(role, uid, plan, group)) {
            onFeedback("No tienes permiso para completar este plan.")
            return
        }
        scope.launch {
            _busy.value = true
            plannerRepo.markCompleted(plan)
                .onSuccess {
                    onFeedback("Sesión marcada como completada.")
                    onDone()
                }
                .onFailure { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo completar la sesión.")
                }
            _busy.value = false
        }
    }

    fun duplicatePlan(
        source: TrainingPlan,
        group: TrainingGroup?,
        newDateIso: String = LimaTime.todayDateStr(),
        onCreated: (TrainingPlan) -> Unit = {}
    ) {
        if (!TrainingPlannerEngine.canManageGroup(role, uid, group)) {
            onFeedback("Solo el profesor del grupo puede duplicar esta sesión.")
            return
        }
        val copy = TrainingPlannerEngine.duplicatePlan(source, newDateIso, uid, actorName)
        scope.launch {
            _busy.value = true
            plannerRepo.savePlan(
                plan = copy,
                auditAction = "DUPLICATE_TRAINING_PLAN",
                auditSummary = "Duplicado de ${source.title.trim()}"
            )
                .onSuccess { id ->
                    onFeedback("Sesión duplicada como borrador.")
                    onCreated(copy.copy(id = id))
                }
                .onFailure { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo duplicar la sesión.")
                }
            _busy.value = false
        }
    }

    fun saveAsTemplate(
        source: TrainingPlan,
        group: TrainingGroup?,
        templateName: String,
        onCreated: (TrainingPlan) -> Unit = {}
    ) {
        if (!TrainingPlannerEngine.canManageGroup(role, uid, group)) {
            onFeedback("Solo el profesor del grupo puede guardar plantillas aquí.")
            return
        }
        val templateDraft = source.copy(
            id = "",
            blocks = source.orderedBlocks.map { it.copy(id = "") },
            sourcePlanId = source.id.take(128),
            aiGenerated = false,
            aiModelUsed = "",
            createdAt = null,
            updatedAt = null
        )
        savePlan(
            draft = templateDraft,
            group = group,
            requestedStatus = TrainingPlanStatus.TEMPLATE,
            asTemplate = true,
            templateName = templateName,
            auditActionOverride = "SAVE_TRAINING_TEMPLATE",
            onSaved = onCreated
        )
    }

    fun createFromTemplate(
        template: TrainingPlan,
        targetGroup: TrainingGroup,
        disciplineName: String,
        newDateIso: String,
        onCreated: (TrainingPlan) -> Unit = {}
    ) {
        if (!TrainingPlannerEngine.canManageGroup(role, uid, targetGroup)) {
            onFeedback("Solo puedes aplicar plantillas en tus grupos asignados.")
            return
        }
        if (!TrainingPlannerEngine.isValidIsoDate(newDateIso)) {
            onFeedback("Usa una fecha válida en formato YYYY-MM-DD.")
            return
        }
        val instance = TrainingPlannerEngine.instantiateFromTemplate(
            template = template,
            targetGroup = targetGroup,
            disciplineName = disciplineName,
            newDateIso = newDateIso,
            actorUid = uid,
            actorName = actorName
        )
        scope.launch {
            _busy.value = true
            plannerRepo.savePlan(
                plan = instance,
                auditAction = "SAVE_TRAINING_PLAN",
                auditSummary = "Desde plantilla: ${template.templateName.ifBlank { template.title }}"
            )
                .onSuccess { id ->
                    onFeedback("Sesión creada desde plantilla como borrador.")
                    onCreated(instance.copy(id = id))
                }
                .onFailure { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo crear la sesión desde la plantilla.")
                }
            _busy.value = false
        }
    }

    fun deletePlan(plan: TrainingPlan, group: TrainingGroup? = null, onDone: () -> Unit = {}) {
        if (!TrainingPlannerEngine.canEditPlan(role, uid, plan, group)) {
            onFeedback("No tienes permiso para eliminar este plan.")
            return
        }
        val allowed = plan.isTemplate || plan.parsedStatus in setOf(
            TrainingPlanStatus.DRAFT,
            TrainingPlanStatus.CANCELLED,
            TrainingPlanStatus.TEMPLATE
        )
        if (!allowed) {
            onFeedback("Solo puedes eliminar borradores, plantillas o sesiones canceladas.")
            return
        }
        scope.launch {
            _busy.value = true
            plannerRepo.deletePlan(plan)
                .onSuccess {
                    onFeedback(if (plan.isTemplate) "Plantilla eliminada." else "Plan eliminado.")
                    onDone()
                }
                .onFailure { err ->
                    onFeedback(err.localizedMessage ?: "No se pudo eliminar el plan.")
                }
            _busy.value = false
        }
    }

    fun requestAiProposal(request: AiTrainingPlanRequest) {
        if (!canCreateOrEdit()) {
            _aiState.value = TrainingPlannerAiUiState.Error("Solo profesores y administradores pueden usar el asistente.")
            return
        }
        scope.launch {
            _aiState.value = TrainingPlannerAiUiState.Loading
            aiRepo.proposeTrainingPlan(request)
                .onSuccess { proposal ->
                    _aiState.value = TrainingPlannerAiUiState.Success(proposal)
                }
                .onFailure { err ->
                    _aiState.value = TrainingPlannerAiUiState.Error(
                        err.localizedMessage ?: "No se pudo generar la propuesta con IA."
                    )
                }
        }
    }

    fun clearAiProposal() {
        _aiState.value = TrainingPlannerAiUiState.Idle
    }
}
