package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class InventoryCondition(val spanishLabel: String) {
    NEW("Nuevo"),
    GOOD("Bueno"),
    FAIR("Regular"),
    DAMAGED("Dañado"),
    RETIRED("Baja")
}

enum class InventoryMovementType(val spanishLabel: String) {
    ENTRY("Ingreso"),
    EXIT("Salida"),
    LOAN("Préstamo"),
    RETURN("Devolución"),
    LOSS("Pérdida"),
    DAMAGE("Daño / Baja"),
    MAINTENANCE("Mantenimiento"),
    ADJUSTMENT("Ajuste")
}

@Keep
@IgnoreExtraProperties
data class InventoryItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val category: String = "Material deportivo",
    val disciplineId: String = "",
    val disciplineName: String = "",
    val sku: String = "",
    val quantity: Long = 0L,
    val minStock: Long = 2L,
    val loanedQuantity: Long = 0L,
    val unitLabel: String = "uds",
    val condition: String = InventoryCondition.GOOD.name,
    val location: String = "",
    val assignedGroupId: String = "",
    val assignedGroupName: String = "",
    val assignedCoachName: String = "",
    val notes: String = "",
    val active: Boolean = true,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedCondition: InventoryCondition get() = safeEnum(condition, InventoryCondition.GOOD)
    val availableQuantity: Long get() = (quantity - loanedQuantity).coerceAtLeast(0L)
}

@Keep
@IgnoreExtraProperties
data class InventoryMovement(
    @DocumentId val id: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val movementType: String = InventoryMovementType.ENTRY.name,
    val quantityDelta: Long = 0L,
    val quantityBefore: Long = 0L,
    val quantityAfter: Long = 0L,
    val loanedBefore: Long = 0L,
    val loanedAfter: Long = 0L,
    val responsibleName: String = "",
    val groupName: String = "",
    val reason: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val parsedType: InventoryMovementType get() = safeEnum(movementType, InventoryMovementType.ENTRY)
}
