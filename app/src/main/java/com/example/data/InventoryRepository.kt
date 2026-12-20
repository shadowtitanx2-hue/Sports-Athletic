package com.example.data

import android.content.Context
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.InventoryMovementType
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.InventoryValidator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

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
 * Phase 9: Strictly admin-only Firestore repository for inventory items & immutable movements.
 * Stock mutations execute inside `db.runTransaction()` to prevent race conditions and negative stock.
 */
class InventoryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeItems(role: UserRole): Flow<List<InventoryItem>> {
        if (!role.isAdminAccess) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeQuery<InventoryItem>(db.collection("inventoryItems").limit(250))
            .map { list -> list.sortedBy { it.name.lowercase() } }
    }

    fun observeMovements(role: UserRole): Flow<List<InventoryMovement>> {
        if (!role.isAdminAccess) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeQuery<InventoryMovement>(db.collection("inventoryMovements").limit(250))
            .map { list -> list.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(200) }
    }

    suspend fun saveItem(item: InventoryItem): Result<String> {
        val err = InventoryValidator.validateItem(item)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val isCreate = item.id.isBlank()
        val id = if (isCreate) FirestoreRepoHelpers.newId("inv") else item.id.trim()
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val payload = mutableMapOf<String, Any>(
                "name" to item.name.trim().take(140),
                "category" to item.category.trim().take(80),
                "disciplineId" to item.disciplineId.trim().take(128),
                "disciplineName" to item.disciplineName.trim().take(120),
                "sku" to item.sku.trim().take(48),
                "quantity" to item.quantity.coerceAtLeast(0L),
                "minStock" to item.minStock.coerceAtLeast(0L),
                "loanedQuantity" to item.loanedQuantity.coerceIn(0L, item.quantity.coerceAtLeast(0L)),
                "unitLabel" to item.unitLabel.trim().ifBlank { "uds" }.take(24),
                "condition" to item.parsedCondition.name,
                "location" to item.location.trim().take(140),
                "assignedGroupId" to item.assignedGroupId.trim().take(128),
                "assignedGroupName" to item.assignedGroupName.trim().take(120),
                "assignedCoachName" to item.assignedCoachName.trim().take(120),
                "notes" to item.notes.trim().take(600),
                "active" to item.active,
                "updatedByUid" to actorUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            val ref = db.collection("inventoryItems").document(id)
            if (isCreate) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(ref, payload)
            } else {
                batch.update(ref, payload)
            }
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(auth, actorUid, "SAVE_INVENTORY_ITEM", "inventoryItems", id, item.name.trim())
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, "inventoryItems/$id")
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

    suspend fun recordMovementAtomicWithOutcome(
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
    ): Result<InventoryMovementOutcome> {
        val err = InventoryValidator.validateMovement(type, amount, reason)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val cleanItemId = itemId.trim()
        val cleanRefCode = referenceCode.trim().take(64)
        val movId = if (cleanRefCode.isNotBlank()) {
            FirestoreRepoHelpers.safeDocId("mov", cleanItemId, cleanRefCode)
        } else {
            FirestoreRepoHelpers.newId("mov")
        }
        val logId = FirestoreRepoHelpers.newId("log")
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val itemRef = db.collection("inventoryItems").document(cleanItemId)
            val movRef = db.collection("inventoryMovements").document(movId)
            val logRef = db.collection("auditLogs").document(logId)

            val outcome = db.runTransaction { tx ->
                if (cleanRefCode.isNotBlank()) {
                    val existingMov = tx.get(movRef)
                    if (existingMov.exists()) {
                        throw com.example.util.DuplicateOperationException(
                            "Movimiento duplicado: la referencia '$cleanRefCode' ya fue registrada para este artículo."
                        )
                    }
                }
                val snap = tx.get(itemRef)
                if (!snap.exists()) throw IllegalStateException("El artículo no existe.")
                val name = snap.getString("name").orEmpty()
                val curQty = snap.getLong("quantity") ?: 0L
                val curLoaned = snap.getLong("loanedQuantity") ?: 0L
                val minStock = (snap.getLong("minStock") ?: 0L).coerceAtLeast(0L)
                val next = InventoryValidator.computeNextStock(curQty, curLoaned, type, amount)
                    .getOrThrow()

                val itemUpdates = mutableMapOf<String, Any>(
                    "quantity" to next.nextQuantity,
                    "loanedQuantity" to next.nextLoaned,
                    "updatedByUid" to actorUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (type == InventoryMovementType.LOAN) {
                    if (assignedGroupId.isNotBlank()) itemUpdates["assignedGroupId"] = assignedGroupId.trim().take(128)
                    if (groupName.isNotBlank()) itemUpdates["assignedGroupName"] = groupName.trim().take(120)
                    if (assignedCoachName.isNotBlank()) itemUpdates["assignedCoachName"] = assignedCoachName.trim().take(120)
                }
                tx.update(itemRef, itemUpdates)

                val movPayload = mutableMapOf<String, Any>(
                    "itemId" to cleanItemId,
                    "itemName" to name.take(140),
                    "movementType" to type.name,
                    "quantityDelta" to amount,
                    "quantityBefore" to curQty,
                    "quantityAfter" to next.nextQuantity,
                    "loanedBefore" to curLoaned,
                    "loanedAfter" to next.nextLoaned,
                    "responsibleName" to responsibleName.trim().take(120),
                    "groupName" to groupName.trim().take(120),
                    "reason" to reason.trim().take(400),
                    "actorUid" to actorUid,
                    "actorName" to actorName.trim().take(140),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (cleanRefCode.isNotBlank()) {
                    movPayload["referenceCode"] = cleanRefCode
                }
                tx.set(movRef, movPayload)
                tx.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = actorUid,
                        action = "INVENTORY_MOVEMENT",
                        entityType = "inventoryMovements",
                        entityId = movId,
                        previousSummary = "qty=$curQty, loaned=$curLoaned",
                        newSummary = "$name · ${type.name} ($amount): $curQty -> ${next.nextQuantity}"
                    )
                )
                val available = (next.nextQuantity - next.nextLoaned).coerceAtLeast(0L)
                InventoryMovementOutcome(
                    movementId = movId,
                    itemId = cleanItemId,
                    itemName = name,
                    nextQuantity = next.nextQuantity,
                    nextLoaned = next.nextLoaned,
                    minStock = minStock,
                    isLowStock = minStock > 0L && (next.nextQuantity <= minStock || available <= minStock)
                )
            }.await()
            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "inventoryItems/$itemId")
            Result.failure(e)
        }
    }
}
