package com.example.util

import com.example.model.InventoryItem
import com.example.model.InventoryMovementType

data class NextStockState(
    val nextQuantity: Long,
    val nextLoaned: Long
)

/**
 * Pure deterministic stock validator for Phase 9 (Inventory).
 * Never permits negative total stock, negative loaned stock, or loaned > total stock.
 */
object InventoryValidator {

    fun validateItem(item: InventoryItem): String? {
        if (item.name.trim().length < 2) return "El nombre del artículo debe tener al menos 2 caracteres."
        if (item.category.trim().length < 2) return "Indica una categoría válida."
        if (item.quantity < 0L) return "El stock inicial no puede ser negativo."
        if (item.minStock < 0L) return "El stock mínimo no puede ser negativo."
        if (item.loanedQuantity < 0L || item.loanedQuantity > item.quantity) {
            return "La cantidad prestada no puede ser negativa ni superar el stock total."
        }
        return null
    }

    fun validateMovement(type: InventoryMovementType, amount: Long, reason: String): String? {
        if (type == InventoryMovementType.ADJUSTMENT) {
            if (amount == 0L) return "El ajuste debe ser distinto de 0."
        } else if (amount <= 0L) {
            return "La cantidad del movimiento debe ser mayor a 0."
        }
        if (reason.trim().length < 3) return "Indica un motivo de al menos 3 caracteres."
        return null
    }

    fun computeNextStock(
        currentQuantity: Long,
        currentLoaned: Long,
        type: InventoryMovementType,
        amount: Long
    ): Result<NextStockState> {
        val next = when (type) {
            InventoryMovementType.ENTRY -> NextStockState(currentQuantity + amount, currentLoaned)
            InventoryMovementType.EXIT,
            InventoryMovementType.LOSS,
            InventoryMovementType.DAMAGE -> {
                val available = currentQuantity - currentLoaned
                if (amount > available) {
                    return Result.failure(IllegalStateException("Stock disponible insuficiente ($available)."))
                }
                NextStockState(currentQuantity - amount, currentLoaned)
            }
            InventoryMovementType.LOAN -> {
                val available = currentQuantity - currentLoaned
                if (amount > available) {
                    return Result.failure(IllegalStateException("Stock disponible insuficiente para préstamo ($available)."))
                }
                NextStockState(currentQuantity, currentLoaned + amount)
            }
            InventoryMovementType.MAINTENANCE -> {
                val available = currentQuantity - currentLoaned
                if (amount > available) {
                    return Result.failure(IllegalStateException("Stock disponible insuficiente para mantenimiento ($available)."))
                }
                NextStockState(currentQuantity, currentLoaned + amount)
            }
            InventoryMovementType.RETURN -> {
                if (amount > currentLoaned) {
                    return Result.failure(IllegalStateException("La devolución supera las unidades prestadas ($currentLoaned)."))
                }
                NextStockState(currentQuantity, currentLoaned - amount)
            }
            InventoryMovementType.ADJUSTMENT -> {
                val target = currentQuantity + amount
                if (target < 0L) return Result.failure(IllegalStateException("El ajuste dejaría el stock negativo."))
                if (target < currentLoaned) return Result.failure(IllegalStateException("El ajuste no puede quedar por debajo de las unidades prestadas ($currentLoaned)."))
                NextStockState(target, currentLoaned)
            }
        }
        if (next.nextQuantity < 0L || next.nextLoaned < 0L || next.nextLoaned > next.nextQuantity) {
            return Result.failure(IllegalStateException("Estado de stock inválido."))
        }
        return Result.success(next)
    }

    fun isLowStock(item: InventoryItem): Boolean =
        item.active && item.availableQuantity <= item.minStock

    fun buildInventoryExportSpec(items: List<InventoryItem>): ExportReportSpec = ExportReportSpec(
        filePrefix = "sal_inventario_${LimaTime.todayDateStr()}",
        title = "Inventario Deportivo e Indumentaria",
        subtitle = "Corte al ${LimaTime.todayDateStr()} · ${items.size} artículos",
        sheetName = "Inventario",
        headers = listOf("Artículo", "Categoría", "SKU", "Total", "Prestado", "Disponible", "Mín.", "Estado", "Ubicación", "Alerta"),
        rows = items.sortedBy { it.name.lowercase() }.map { i ->
            listOf(
                i.name,
                i.category,
                i.sku.ifBlank { "-" },
                i.quantity.toString(),
                i.loanedQuantity.toString(),
                i.availableQuantity.toString(),
                i.minStock.toString(),
                i.parsedCondition.spanishLabel,
                i.location.ifBlank { "-" },
                if (isLowStock(i)) "STOCK BAJO" else "OK"
            )
        }
    )
}
