package com.example.data

import android.content.Context
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.InventoryMovementType
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.util.InventoryValidator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class InventoryMovementOutcome(
    val movementId: String,
    val itemId: String,
    val itemName: String,
    val nextQuantity: Long,
    val nextLoaned: Long,
    val minStock: Long,
    val isLowStock: Boolean
)

/**
 * Strictly admin-only REST repository for inventory items & immutable movements.
 * Stock mutations execute transactionally in PostgreSQL (`SELECT ... FOR UPDATE`) to prevent race conditions.
 */
class InventoryRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeItems(role: UserRole): Flow<List<InventoryItem>> {
        if (!role.isAdminAccess) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("inventory") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getInventoryItems() }
                .items
                .map(BackendMappers::toInventoryItem)
                .sortedBy { it.name.lowercase() }
        }
    }

    fun observeMovements(role: UserRole): Flow<List<InventoryMovement>> {
        if (!role.isAdminAccess) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("inventory") {
            FirestoreRepoHelpers.requireUid(auth)
            FirestoreRepoHelpers.callApi { apiProvider().getInventoryMovements() }
                .items
                .map(BackendMappers::toInventoryMovement)
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
                .take(200)
        }
    }

    suspend fun saveItem(item: InventoryItem): Result<String> {
        val err = InventoryValidator.validateItem(item)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val id = if (item.id.isBlank()) FirestoreRepoHelpers.newId("inv") else item.id.trim()
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val res = FirestoreRepoHelpers.callApi("inventory") {
                apiProvider().createInventoryItem(
                    mapOf(
                        "id" to id,
                        "name" to item.name.trim().take(120),
                        "category" to item.category.trim().ifBlank { "EQUIPAMIENTO" }.take(60),
                        "facilityId" to item.location.trim().take(80).ifBlank { null },
                        "totalQty" to item.quantity.coerceIn(0L, 10000L).toInt(),
                        "condition" to item.parsedCondition.name,
                        "minThreshold" to item.minStock.coerceIn(0L, 1000L).toInt()
                    )
                )
            }
            val savedId = BackendMappers.str(res.item, "id").ifBlank { id }
            Result.success(savedId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordMovementAtomic(
        itemId: String,
        type: InventoryMovementType,
        amount: Long,
        responsibleName: String,
        groupName: String,
        reason: String,
        actorName: String,
        referenceCode: String = "",
        assignedGroupId: String = "",
        assignedCoachName: String = ""
    ): Result<Unit> = recordMovementAtomicWithOutcome(
        itemId = itemId,
        type = type,
        amount = amount,
        responsibleName = responsibleName,
        groupName = groupName,
        reason = reason,
        actorName = actorName,
        referenceCode = referenceCode,
        assignedGroupId = assignedGroupId,
        assignedCoachName = assignedCoachName
    ).map { Unit }

    @Suppress("UNCHECKED_CAST")
    suspend fun recordMovementAtomicWithOutcome(
        itemId: String,
        type: InventoryMovementType,
        amount: Long,
        responsibleName: String,
        groupName: String,
        reason: String,
        @Suppress("UNUSED_PARAMETER") actorName: String,
        referenceCode: String = "",
        @Suppress("UNUSED_PARAMETER") assignedGroupId: String = "",
        @Suppress("UNUSED_PARAMETER") assignedCoachName: String = ""
    ): Result<InventoryMovementOutcome> {
        val err = InventoryValidator.validateMovement(type, amount, reason)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val cleanItemId = itemId.trim()
        val backendMovementType = when (type) {
            InventoryMovementType.ENTRY -> "IN"
            InventoryMovementType.LOAN -> "LOAN"
            InventoryMovementType.RETURN -> "RETURN"
            InventoryMovementType.EXIT,
            InventoryMovementType.LOSS,
            InventoryMovementType.DAMAGE,
            InventoryMovementType.MAINTENANCE,
            InventoryMovementType.ADJUSTMENT -> "OUT"
        }
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val currentItem = runCatching {
                FirestoreRepoHelpers.callApi { apiProvider().getInventoryItems() }
                    .items
                    .map(BackendMappers::toInventoryItem)
                    .firstOrNull { it.id == cleanItemId }
            }.getOrNull()

            val notesCombined = listOfNotNull(
                reason.trim().ifBlank { null },
                groupName.trim().takeIf { it.isNotBlank() }?.let { "Grupo: $it" },
                referenceCode.trim().takeIf { it.isNotBlank() }?.let { "Ref: $it" }
            ).joinToString(" · ").take(300)

            val resp = FirestoreRepoHelpers.callApi("inventory") {
                apiProvider().recordInventoryMovement(
                    mapOf(
                        "itemId" to cleanItemId,
                        "movementType" to backendMovementType,
                        "quantity" to amount.coerceIn(1L, 5000L).toInt(),
                        "borrowerUid" to responsibleName.trim().take(128),
                        "notes" to notesCombined
                    )
                )
            }
            val movMap = resp["movement"] as? Map<String, Any?> ?: emptyMap()
            val movId = BackendMappers.str(movMap, "id").ifBlank { FirestoreRepoHelpers.newId("mov") }
            val nextTotal = BackendMappers.lng(resp, "totalQty", default = currentItem?.quantity ?: 0L)
            val nextAvail = BackendMappers.lng(resp, "availableQty", default = nextTotal)
            val nextLoaned = (nextTotal - nextAvail).coerceAtLeast(0L)
            val minStock = currentItem?.minStock ?: 2L
            Result.success(
                InventoryMovementOutcome(
                    movementId = movId,
                    itemId = cleanItemId,
                    itemName = currentItem?.name.orEmpty(),
                    nextQuantity = nextTotal,
                    nextLoaned = nextLoaned,
                    minStock = minStock,
                    isLowStock = minStock > 0L && (nextTotal <= minStock || nextAvail <= minStock)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
