package com.example.data

import android.content.Context
import com.example.R
import com.example.model.TrainingBlock
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanApprovalStatus
import com.example.model.TrainingPlanStatus
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.TrainingPlannerEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Focused write repository for Phase 1 TRAINING PLANNER targeting the existing
 * `trainingPlans` collection on the named Firestore database.
 * Reads reuse `SportsPerformanceRepository.observeTrainingPlans` so only one listener exists.
 */
class TrainingPlannerRepository(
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

    private fun blockToMap(block: TrainingBlock, index: Int): Map<String, Any> {
        val clean = TrainingPlannerEngine.sanitizeBlock(block, index)
        return mapOf(
            "id" to clean.id,
            "order" to clean.order,
            "type" to clean.type,
            "name" to clean.name,
            "description" to clean.description,
            "objective" to clean.objective,
            "durationMinutes" to clean.durationMinutes,
            "material" to clean.material,
            "instructions" to clean.instructions,
            "difficulty" to clean.difficulty,
            "imageKey" to clean.imageKey,
            "imageUrl" to clean.imageUrl
        )
    }

    private fun auditPayload(
        actorUid: String,
        action: String,
        entityId: String,
        summary: String
    ): Map<String, Any> = mapOf(
        "actorUid" to actorUid,
        "actorEmail" to auth.currentUser?.email.orEmpty().trim().lowercase(),
        "action" to action,
        "entityType" to "trainingPlans",
        "entityId" to entityId,
        "newSummary" to summary.trim().take(240),
        "outcome" to "SUCCESS",
        "createdAt" to FieldValue.serverTimestamp()
    )

    suspend fun savePlan(
        plan: TrainingPlan,
        auditAction: String = "SAVE_TRAINING_PLAN",
        auditSummary: String = ""
    ): Result<String> {
        val validationError = TrainingPlannerEngine.validatePlanForSave(
            plan = plan,
            asTemplate = plan.isTemplate,
            templateName = plan.templateName
        )
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val isCreate = plan.id.isBlank()
        val id = if (isCreate) newId("plan") else plan.id.trim()
        return try {
            val actorUid = requireUid()
            val coachUid = plan.coachUid.ifBlank { actorUid }
            val reindexed = TrainingPlannerEngine.reindexBlocks(plan.blocks)
            val payload = mutableMapOf<String, Any>(
                "groupId" to plan.groupId.trim(),
                "groupName" to plan.groupName.trim().take(120),
                "disciplineId" to plan.disciplineId.trim().take(120),
                "disciplineName" to plan.disciplineName.trim().take(120),
                "coachUid" to coachUid,
                "coachName" to plan.coachName.trim().take(140),
                "planDate" to plan.planDate.trim(),
                "title" to plan.title.trim().take(160),
                "objective" to plan.objective.trim().take(500),
                "activitiesSummary" to TrainingPlannerEngine.buildActivitiesSummary(reindexed, plan.activitiesSummary),
                "instructions" to plan.instructions.trim().take(1500),
                "durationMinutes" to plan.durationMinutes.coerceIn(
                    TrainingPlannerEngine.MIN_DURATION_MINUTES,
                    TrainingPlannerEngine.MAX_DURATION_MINUTES
                ),
                "status" to plan.parsedStatus.name,
                "blocks" to reindexed.mapIndexed { idx, blk -> blockToMap(blk, idx) },
                "isTemplate" to plan.isTemplate,
                "templateName" to plan.templateName.trim().take(120),
                "sourcePlanId" to plan.sourcePlanId.trim().take(128),
                "aiGenerated" to plan.aiGenerated,
                "aiModelUsed" to plan.aiModelUsed.trim().take(80),
                "approvalStatus" to plan.parsedApprovalStatus.name,
                "approvedByUid" to plan.approvedByUid.trim().take(128),
                "approvedByName" to plan.approvedByName.trim().take(140),
                "cancelReason" to plan.cancelReason.trim().take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            val docRef = db.collection("trainingPlans").document(id)
            if (isCreate) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(docRef, payload)
            } else {
                batch.update(docRef, payload)
            }
            val label = auditSummary.ifBlank {
                "${plan.title.trim()} · ${plan.groupName.trim()} [${plan.parsedStatus.name}]"
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                auditPayload(actorUid, auditAction, id, label)
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, "trainingPlans/$id")
            Result.failure(e)
        }
    }

    suspend fun approvePlan(
        plan: TrainingPlan,
        approverName: String,
        publishActive: Boolean = true
    ): Result<Unit> {
        val id = plan.id.trim()
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Guarda el plan antes de aprobarlo."))
        return try {
            val actorUid = requireUid()
            val targetStatus = when {
                plan.isTemplate -> TrainingPlanStatus.TEMPLATE.name
                publishActive -> TrainingPlanStatus.ACTIVE.name
                else -> TrainingPlanStatus.DRAFT.name
            }
            val batch = db.batch()
            batch.update(
                db.collection("trainingPlans").document(id),
                mapOf(
                    "status" to targetStatus,
                    "approvalStatus" to TrainingPlanApprovalStatus.APPROVED.name,
                    "approvedByUid" to actorUid,
                    "approvedByName" to approverName.trim().take(140),
                    "cancelReason" to "",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                auditPayload(
                    actorUid = actorUid,
                    action = "APPROVE_TRAINING_PLAN",
                    entityId = id,
                    summary = "Aprobado (${targetStatus}): ${plan.title.trim()}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "trainingPlans/$id")
            Result.failure(e)
        }
    }

    suspend fun cancelPlan(plan: TrainingPlan, reason: String): Result<Unit> {
        val id = plan.id.trim()
        val cleanReason = reason.trim().take(300)
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Plan no guardado."))
        if (cleanReason.length < 3) {
            return Result.failure(IllegalArgumentException("Indica el motivo de cancelación (mínimo 3 caracteres)."))
        }
        return try {
            val actorUid = requireUid()
            val batch = db.batch()
            batch.update(
                db.collection("trainingPlans").document(id),
                mapOf(
                    "status" to TrainingPlanStatus.CANCELLED.name,
                    "cancelReason" to cleanReason,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                auditPayload(
                    actorUid = actorUid,
                    action = "CANCEL_TRAINING_PLAN",
                    entityId = id,
                    summary = "Cancelado: ${plan.title.trim()} · $cleanReason"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "trainingPlans/$id")
            Result.failure(e)
        }
    }

    suspend fun markCompleted(plan: TrainingPlan): Result<Unit> {
        val id = plan.id.trim()
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Plan no guardado."))
        return try {
            val actorUid = requireUid()
            val batch = db.batch()
            batch.update(
                db.collection("trainingPlans").document(id),
                mapOf(
                    "status" to TrainingPlanStatus.COMPLETED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                auditPayload(
                    actorUid = actorUid,
                    action = "COMPLETE_TRAINING_PLAN",
                    entityId = id,
                    summary = "Completado: ${plan.title.trim()} · ${plan.groupName.trim()}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "trainingPlans/$id")
            Result.failure(e)
        }
    }

    suspend fun deletePlan(plan: TrainingPlan): Result<Unit> {
        val id = plan.id.trim()
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Plan no guardado."))
        return try {
            val actorUid = requireUid()
            val batch = db.batch()
            batch.delete(db.collection("trainingPlans").document(id))
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                auditPayload(
                    actorUid = actorUid,
                    action = "DELETE_TRAINING_PLAN",
                    entityId = id,
                    summary = "Eliminado: ${plan.title.trim()} (${plan.parsedStatus.name})"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "trainingPlans/$id")
            Result.failure(e)
        }
    }
}
