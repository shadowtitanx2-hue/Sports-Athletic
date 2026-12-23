package com.example.data

import android.content.Context
import com.example.model.TrainingBlock
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanStatus
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.util.LimaTime
import com.example.util.TrainingPlannerEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException

/**
 * REST-backed repository for TRAINING PLANNER (`/api/v1/sports/training-plans`).
 */
class TrainingPlannerRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    private fun toBackendStatus(status: TrainingPlanStatus, isTemplate: Boolean): String = when {
        isTemplate || status == TrainingPlanStatus.TEMPLATE || status == TrainingPlanStatus.DRAFT -> "DRAFT"
        status == TrainingPlanStatus.ACTIVE -> "PUBLISHED"
        status == TrainingPlanStatus.CANCELLED -> "ARCHIVED"
        status == TrainingPlanStatus.COMPLETED -> "COMPLETED"
        else -> "PUBLISHED"
    }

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
            "difficulty" to clean.difficulty
        )
    }

    suspend fun savePlan(
        plan: TrainingPlan,
        @Suppress("UNUSED_PARAMETER") auditAction: String = "SAVE_TRAINING_PLAN",
        @Suppress("UNUSED_PARAMETER") auditSummary: String = ""
    ): Result<String> {
        val validationError = TrainingPlannerEngine.validatePlanForSave(
            plan = plan,
            asTemplate = plan.isTemplate,
            templateName = plan.templateName
        )
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val reindexed = TrainingPlannerEngine.reindexBlocks(plan.blocks)
            val sessionDate = plan.planDate.trim().take(10).ifBlank { LimaTime.todayDateStr() }
            val backendStatus = toBackendStatus(plan.parsedStatus, plan.isTemplate)
            val drills = reindexed.mapIndexed { idx, blk -> blockToMap(blk, idx) }

            val item = if (plan.id.isBlank()) {
                FirestoreRepoHelpers.callApi("training_plans") {
                    apiProvider().createTrainingPlan(
                        mapOf(
                            "groupId" to plan.groupId.trim(),
                            "title" to plan.title.trim().take(160),
                            "objective" to plan.objective.trim().take(400),
                            "microcycle" to plan.templateName.trim().take(80),
                            "sessionDate" to sessionDate,
                            "drills" to drills,
                            "status" to backendStatus
                        )
                    )
                }.item
            } else {
                FirestoreRepoHelpers.callApi("training_plans") {
                    apiProvider().updateTrainingPlan(
                        plan.id.trim(),
                        mapOf(
                            "title" to plan.title.trim().take(160),
                            "objective" to plan.objective.trim().take(400),
                            "microcycle" to plan.templateName.trim().take(80),
                            "sessionDate" to sessionDate,
                            "drills" to drills,
                            "status" to backendStatus
                        )
                    )
                }.item
            }
            Result.success(BackendMappers.str(item, "id", default = plan.id.trim()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun approvePlan(
        plan: TrainingPlan,
        @Suppress("UNUSED_PARAMETER") approverName: String,
        publishActive: Boolean = true
    ): Result<Unit> {
        val id = plan.id.trim()
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Guarda el plan antes de aprobarlo."))
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val targetStatus = if (!plan.isTemplate && publishActive) "PUBLISHED" else "DRAFT"
            FirestoreRepoHelpers.callApi("training_plans") {
                apiProvider().updateTrainingPlanStatus(id, mapOf("status" to targetStatus))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi("training_plans") {
                apiProvider().updateTrainingPlanStatus(id, mapOf("status" to "ARCHIVED"))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markCompleted(plan: TrainingPlan): Result<Unit> {
        val id = plan.id.trim()
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Plan no guardado."))
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi("training_plans") {
                apiProvider().updateTrainingPlanStatus(id, mapOf("status" to "COMPLETED"))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deletePlan(plan: TrainingPlan): Result<Unit> {
        val id = plan.id.trim()
        if (id.isBlank()) return Result.failure(IllegalArgumentException("Plan no guardado."))
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi("training_plans") {
                apiProvider().deleteTrainingPlan(id)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
