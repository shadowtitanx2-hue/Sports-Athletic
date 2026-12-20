package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.InventoryCondition
import com.example.model.InventoryItem
import com.example.model.InventoryMovementType
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.ui.components.SalDarkCard
import com.example.ui.components.SalDarkTopBar
import com.example.ui.components.SalEmptyStateCard
import com.example.ui.components.SalInfoBanner
import com.example.ui.components.SalMetricTile
import com.example.ui.components.SalStatusPill
import com.example.ui.components.salDarkBackgroundBrush
import com.example.ui.components.salDarkChipColors
import com.example.ui.components.salDarkFieldColors
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.SportRed
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricViolet
import com.example.ui.theme.WelcomeMidnightNavy
import com.example.ui.theme.WelcomeSurfaceDark
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary
import com.example.util.InventoryValidator
import com.example.util.LimaTime
import com.example.util.ReportExportHelper
import com.example.viewmodel.InventoryCoordinator

/**
 * Phase 9: Admin-only Sports Inventory & Equipment Management screen with atomic transactions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminInventoryScreen(
    coordinator: InventoryCoordinator,
    groups: List<TrainingGroup>,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val itemsState by coordinator.itemsState.collectAsStateWithLifecycle()
    val movementsState by coordinator.movementsState.collectAsStateWithLifecycle()
    val busy by coordinator.busy.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var editingItem by remember { mutableStateOf<InventoryItem?>(null) }
    var movingItem by remember { mutableStateOf<InventoryItem?>(null) }

    val allItems = (itemsState as? UiState.Success)?.data.orEmpty()
    val categories = remember(allItems) { allItems.map { it.category }.distinct().sorted() }
    val lowStock = remember(allItems) { allItems.filter { InventoryValidator.isLowStock(it) } }
    val filtered = remember(allItems, search, selectedCategory) {
        val q = search.trim().lowercase()
        allItems.filter { i ->
            (selectedCategory == null || i.category == selectedCategory) &&
                (q.isBlank() || i.name.lowercase().contains(q) || i.sku.lowercase().contains(q) || i.location.lowercase().contains(q))
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = Color.Transparent,
        topBar = {
            SalDarkTopBar(
                title = "Inventario Deportivo",
                subtitle = "Control transaccional de stock y préstamos",
                onBack = onBack,
                backTag = "inventory_back_button",
                actions = {
                    IconButton(
                        onClick = {
                            ReportExportHelper.exportAndSharePdf(context, InventoryValidator.buildInventoryExportSpec(allItems))
                                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo exportar PDF.") }
                        },
                        modifier = Modifier.testTag("inventory_export_pdf")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Exportar inventario PDF", tint = WelcomeElectricCyan)
                    }
                    IconButton(
                        onClick = {
                            ReportExportHelper.exportAndShareXlsx(context, InventoryValidator.buildInventoryExportSpec(allItems))
                                .onFailure { onFeedback(it.localizedMessage ?: "No se pudo exportar Excel.") }
                        },
                        modifier = Modifier.testTag("inventory_export_xlsx")
                    ) {
                        Icon(Icons.Default.TableChart, contentDescription = "Exportar inventario Excel", tint = GoldAccent)
                    }
                }
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                FloatingActionButton(
                    onClick = { editingItem = InventoryItem() },
                    containerColor = WelcomeElectricViolet,
                    contentColor = WelcomeTextPrimary,
                    modifier = Modifier.testTag("inventory_add_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Agregar artículo")
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(salDarkBackgroundBrush())
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(modifier = Modifier.fillMaxSize().widthIn(max = 900.dp)) {
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = WelcomeMidnightNavy,
                    contentColor = WelcomeElectricCyan
                ) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Artículos (${allItems.size})", color = WelcomeTextPrimary) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Movimientos", color = WelcomeTextPrimary) })
                }

                if (tab == 0) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SalMetricTile("Total unidades", allItems.sumOf { it.quantity }.toString(), WelcomeElectricCyan, Modifier.weight(1f))
                                SalMetricTile("Prestadas", allItems.sumOf { it.loanedQuantity }.toString(), GoldAccent, Modifier.weight(1f))
                                SalMetricTile("Stock bajo", lowStock.size.toString(), if (lowStock.isEmpty()) Color(0xFF22C55E) else SportRed, Modifier.weight(1f))
                            }
                        }
                        if (lowStock.isNotEmpty()) {
                            item {
                                SalInfoBanner(
                                    icon = Icons.Default.Warning,
                                    title = "${lowStock.size} artículo(s) con stock bajo",
                                    body = lowStock.take(4).joinToString(", ") { "${it.name} (${it.availableQuantity}/${it.minStock})" },
                                    accent = SportRed
                                )
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = search,
                                onValueChange = { search = it },
                                label = { Text("Buscar por nombre, SKU o ubicación") },
                                singleLine = true,
                                colors = salDarkFieldColors(),
                                modifier = Modifier.fillMaxWidth().testTag("inventory_search_input")
                            )
                        }
                        if (categories.isNotEmpty()) {
                            item {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item {
                                        FilterChip(
                                            selected = selectedCategory == null,
                                            onClick = { selectedCategory = null },
                                            label = { Text("Todas") },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                    items(categories) { cat ->
                                        FilterChip(
                                            selected = selectedCategory == cat,
                                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                                            label = { Text(cat) },
                                            colors = salDarkChipColors()
                                        )
                                    }
                                }
                            }
                        }
                        when (itemsState) {
                            is UiState.Loading -> item {
                                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = WelcomeElectricCyan)
                                }
                            }
                            is UiState.Error -> item {
                                SalEmptyStateCard(Icons.Default.Inventory2, "Error de inventario", (itemsState as UiState.Error).message)
                            }
                            is UiState.Success -> {
                                if (filtered.isEmpty()) {
                                    item {
                                        SalEmptyStateCard(Icons.Default.Inventory2, "Sin artículos", "Registra equipamiento deportivo con el botón +.")
                                    }
                                } else {
                                    items(filtered, key = { it.id }) { item ->
                                        val low = InventoryValidator.isLowStock(item)
                                        SalDarkCard(accentColor = if (low) SportRed.copy(alpha = 0.65f) else WelcomeElectricBlue.copy(alpha = 0.35f)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(item.name, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                                    Text("${item.category}${if (item.sku.isNotBlank()) " · ${item.sku}" else ""}", color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall)
                                                }
                                                SalStatusPill(
                                                    text = "${item.availableQuantity} disp. / ${item.quantity}",
                                                    accent = if (low) SportRed else Color(0xFF22C55E)
                                                )
                                            }
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                SalStatusPill(item.parsedCondition.spanishLabel, WelcomeElectricBlue)
                                                if (item.loanedQuantity > 0) SalStatusPill("Prestado: ${item.loanedQuantity}", GoldAccent)
                                                if (item.location.isNotBlank()) SalStatusPill(item.location, WelcomeElectricViolet)
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(
                                                    onClick = { movingItem = item },
                                                    enabled = !busy,
                                                    colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                                                    modifier = Modifier.testTag("inventory_move_${item.id}")
                                                ) {
                                                    Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.size(4.dp))
                                                    Text("Movimiento")
                                                }
                                                OutlinedButton(
                                                    onClick = { editingItem = item },
                                                    enabled = !busy,
                                                    modifier = Modifier.testTag("inventory_edit_${item.id}")
                                                ) {
                                                    Text("Editar", color = WelcomeTextPrimary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val moves = (movementsState as? UiState.Success)?.data.orEmpty()
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (moves.isEmpty()) {
                            item {
                                SalEmptyStateCard(Icons.Default.History, "Sin movimientos registrados", "Cada ingreso, salida o préstamo queda registrado de forma inmutable.")
                            }
                        } else {
                            items(moves, key = { it.id }) { m ->
                                SalDarkCard {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(m.itemName, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        SalStatusPill(m.parsedType.spanishLabel, WelcomeElectricCyan)
                                    }
                                    Text(
                                        text = "Cantidad: ${m.quantityDelta} · Stock: ${m.quantityBefore} → ${m.quantityAfter} (Prestado: ${m.loanedBefore} → ${m.loanedAfter})",
                                        color = WelcomeTextSecondary,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (m.reason.isNotBlank()) Text("Motivo: ${m.reason}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "${m.actorName} · ${LimaTime.formatTimestampPe(m.createdAt)}${if (m.responsibleName.isNotBlank()) " · Resp: ${m.responsibleName}" else ""}",
                                        color = WelcomeTextMuted,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { target ->
        InventoryItemDialog(
            initial = target,
            busy = busy,
            onDismiss = { editingItem = null },
            onSave = { item -> coordinator.saveItem(item) { editingItem = null } }
        )
    }

    movingItem?.let { target ->
        InventoryMovementDialog(
            item = target,
            groups = groups,
            busy = busy,
            onDismiss = { movingItem = null },
            onSave = { type, amount, resp, grp, reason ->
                coordinator.recordMovement(target.id, type, amount, resp, grp, reason) { movingItem = null }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InventoryItemDialog(
    initial: InventoryItem,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (InventoryItem) -> Unit
) {
    val isCreate = initial.id.isBlank()
    var name by remember { mutableStateOf(initial.name) }
    var category by remember { mutableStateOf(initial.category) }
    var sku by remember { mutableStateOf(initial.sku) }
    var qty by remember { mutableStateOf(initial.quantity.toString()) }
    var minStock by remember { mutableStateOf(initial.minStock.toString()) }
    var location by remember { mutableStateOf(initial.location) }
    var condition by remember { mutableStateOf(initial.parsedCondition) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text(if (isCreate) "Nuevo artículo" else "Editar artículo", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it; error = null }, label = { Text("Nombre *") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth().testTag("inventory_name_input"))
                OutlinedTextField(category, { category = it; error = null }, label = { Text("Categoría *") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(sku, { sku = it }, label = { Text("Código / SKU") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        qty, { qty = it.filter(Char::isDigit) },
                        label = { Text(if (isCreate) "Stock inicial" else "Stock actual") },
                        enabled = isCreate,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        minStock, { minStock = it.filter(Char::isDigit) },
                        label = { Text("Stock mínimo") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = salDarkFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(location, { location = it }, label = { Text("Ubicación / almacén") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InventoryCondition.entries.forEach { c ->
                        FilterChip(selected = condition == c, onClick = { condition = c }, label = { Text(c.spanishLabel) }, colors = salDarkChipColors())
                    }
                }
                if (error != null) Text(error!!, color = SportRed, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    val candidate = initial.copy(
                        name = name.trim(),
                        category = category.trim(),
                        sku = sku.trim(),
                        quantity = if (isCreate) (qty.toLongOrNull() ?: 0L) else initial.quantity,
                        minStock = minStock.toLongOrNull() ?: 0L,
                        location = location.trim(),
                        condition = condition.name
                    )
                    val err = InventoryValidator.validateItem(candidate)
                    if (err != null) { error = err; return@Button }
                    onSave(candidate)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.testTag("inventory_save_button")
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InventoryMovementDialog(
    item: InventoryItem,
    groups: List<TrainingGroup>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (InventoryMovementType, Long, String, String, String) -> Unit
) {
    var type by remember { mutableStateOf(InventoryMovementType.ENTRY) }
    var amountStr by remember { mutableStateOf("1") }
    var responsible by remember { mutableStateOf("") }
    var groupName by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WelcomeSurfaceDark,
        title = { Text("Movimiento: ${item.name}", color = WelcomeTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Disponible: ${item.availableQuantity} · Prestado: ${item.loanedQuantity}", color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InventoryMovementType.entries.forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t; error = null }, label = { Text(t.spanishLabel) }, colors = salDarkChipColors())
                    }
                }
                OutlinedTextField(
                    amountStr, { amountStr = it; error = null },
                    label = { Text(if (type == InventoryMovementType.ADJUSTMENT) "Cantidad (+ o -)" else "Cantidad *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = salDarkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("inventory_move_amount")
                )
                OutlinedTextField(responsible, { responsible = it }, label = { Text("Responsable / receptor") }, singleLine = true, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth())
                if (groups.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(groups, key = { it.id }) { g ->
                            FilterChip(selected = groupName == g.name, onClick = { groupName = if (groupName == g.name) "" else g.name }, label = { Text(g.name) }, colors = salDarkChipColors())
                        }
                    }
                }
                OutlinedTextField(reason, { reason = it; error = null }, label = { Text("Motivo / observación *") }, minLines = 2, colors = salDarkFieldColors(), modifier = Modifier.fillMaxWidth().testTag("inventory_move_reason"))
                if (error != null) Text(error!!, color = SportRed, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    val amt = amountStr.trim().toLongOrNull() ?: 0L
                    val err = InventoryValidator.validateMovement(type, amt, reason)
                        ?: InventoryValidator.computeNextStock(item.quantity, item.loanedQuantity, type, amt).exceptionOrNull()?.localizedMessage
                    if (err != null) { error = err; return@Button }
                    onSave(type, amt, responsible, groupName, reason)
                },
                colors = ButtonDefaults.buttonColors(containerColor = WelcomeElectricViolet),
                modifier = Modifier.testTag("inventory_move_save")
            ) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = WelcomeTextSecondary) } }
    )
}
