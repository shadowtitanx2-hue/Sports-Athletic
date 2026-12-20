package com.example.viewmodel

import android.util.Log
import com.example.data.InventoryRepository
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.InventoryMovementType
import com.example.model.UiState
import com.example.model.UserAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class InventoryCoordinator(
    private val currentUser: UserAccount,
    private val scope: CoroutineScope,
    private val repo: InventoryRepository,
    private val onFeedback: (String) -> Unit,
    private val eventDispatcher: com.example.data.CrossModuleEventDispatcher? = null,
    private val adminUidsProvider: () -> List<String> = { emptyList() }
) {
    private val role = currentUser.parsedRole
    private val isAdmin = role.isAdminAccess
    private val actorName = currentUser.fullName.ifBlank { currentUser.email.ifBlank { "Admin" } }

    private fun <T> Flow<T>.toSafe(label: String): StateFlow<UiState<T>> =
        toSafeSessionState(scope, currentUser.userId, "InventoryCoord", label)

    val itemsState: StateFlow<UiState<List<InventoryItem>>> = repo.observeItems(role).toSafe("inventario")
    val movementsState: StateFlow<UiState<List<InventoryMovement>>> = repo.observeMovements(role).toSafe("movimientos")

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun saveItem(item: InventoryItem, onDone: () -> Unit = {}) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            repo.saveItem(item)
                .onSuccess {
                    onFeedback("Artículo de inventario guardado.")
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo guardar el artículo.") }
            _busy.value = false
        }
    }

    fun recordMovement(
        itemId: String,
        type: InventoryMovementType,
        amount: Long,
        responsibleName: String,
        groupName: String,
        reason: String,
        referenceCode: String = "",
        assignedGroupId: String = "",
        assignedCoachName: String = "",
        onDone: () -> Unit = {}
    ) {
        if (!isAdmin) return
        scope.launch {
            _busy.value = true
            repo.recordMovementAtomicWithOutcome(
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
            )
                .onSuccess { outcome ->
                    if (outcome.isLowStock) {
                        val today = com.example.util.LimaTime.todayDateStr()
                        eventDispatcher?.dispatchBestEffort(
                            actorRole = role,
                            type = com.example.util.InstitutionalEventType.INVENTORY_LOW_STOCK,
                            entityId = outcome.itemId,
                            entityTitle = outcome.itemName.ifBlank { "Artículo de inventario" },
                            eventDateIso = today,
                            actorUid = currentUser.userId,
                            affectedUids = adminUidsProvider().distinct().filter { it.isNotBlank() },
                            reason = "Stock actual: ${outcome.nextQuantity} (mínimo ${outcome.minStock})",
                            versionTag = today
                        )
                    }
                    onFeedback(
                        if (outcome.isLowStock) "Movimiento registrado. Alerta: stock bajo (${outcome.nextQuantity}/${outcome.minStock})."
                        else "Movimiento registrado atómicamente."
                    )
                    onDone()
                }
                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo registrar el movimiento.") }
            _busy.value = false
        }
    }
}
