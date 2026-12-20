package com.example.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AccountStatus
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.Category
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.Facility
import com.example.model.StudentProfile
import com.example.model.TrainingGroup
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.StatusInProgressBg
import com.example.ui.theme.StatusInProgressFg
import com.example.ui.theme.StatusScheduledBg
import com.example.ui.theme.StatusScheduledFg
import com.example.util.LimaTime
import com.example.viewmodel.AcademySessionViewModel

@Composable
fun AdminCatalogAndAttendanceScreen(
    vm: AcademySessionViewModel,
    preselectedSession: ClassSession? = null,
    initialTab: Int = 0
) {
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) } // 0 = Catálogo/Grupos, 1 = Alumnos, 2 = Asistencia

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Catálogo") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Alumnos") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Asistencia") })
        }
        when (tab) {
            0 -> AdminCatalogTab(vm)
            1 -> AdminStudentsTab(vm)
            2 -> AdminAttendanceTab(vm, preselectedSession)
        }
    }
}

@Composable
private fun AdminCatalogTab(vm: AcademySessionViewModel) {
    val disciplines = (vm.disciplinesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val categories = (vm.categoriesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val facilities = (vm.facilitiesState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val users = (vm.allUsersState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    var showDisciplineDialog by remember { mutableStateOf<Discipline?>(null) }
    var showCategoryDialog by remember { mutableStateOf<Category?>(null) }
    var showFacilityDialog by remember { mutableStateOf<Facility?>(null) }
    var showGroupDialog by remember { mutableStateOf<TrainingGroup?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { vm.initializeOfficialCatalog() },
                modifier = Modifier.fillMaxWidth().testTag("catalog_init_official_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Inicializar Catálogo Oficial (Básquetbol · 5 Categorías · Sede)")
            }
        }

        // Groups
        item {
            val activeCoaches = users.filter {
                it.parsedStatus == AccountStatus.ACTIVE &&
                    (it.parsedRole == UserRole.TEACHER || it.parsedRole.isAdminAccess)
            }
            SectionActionHeader("Grupos / Equipos (${groups.size})") {
                showGroupDialog = TrainingGroup(
                    disciplineId = disciplines.firstOrNull()?.id.orEmpty(),
                    categoryId = categories.firstOrNull()?.id.orEmpty(),
                    facilityId = facilities.firstOrNull()?.id.orEmpty(),
                    facilityName = facilities.firstOrNull()?.name.orEmpty(),
                    coachUid = activeCoaches.firstOrNull()?.userId.orEmpty(),
                    coachName = activeCoaches.firstOrNull()?.fullName.orEmpty()
                )
            }
        }
        items(groups, key = { it.id }) { grp ->
            val isActive = grp.status.uppercase() == "ACTIVE"
            val discName = disciplines.firstOrNull { it.id == grp.disciplineId }?.name.orEmpty()
            val catName = categories.firstOrNull { it.id == grp.categoryId }?.name.orEmpty()
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(grp.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                buildString {
                                    if (discName.isNotBlank()) append("$discName · ")
                                    if (catName.isNotBlank()) append("$catName · ")
                                    append(if (isActive) "Activo" else "Inactivo")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                            Text("Prof. ${grp.coachName.ifBlank { "Sin asignar" }} · ${grp.facilityName.ifBlank { "Sin sede" }} · ${grp.studentUids.size}/${grp.capacity} alumnos", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { vm.toggleGroupStatus(grp) },
                                modifier = Modifier.testTag("toggle_group_status_${grp.id}")
                            ) {
                                Text(if (isActive) "Desactivar" else "Activar")
                            }
                            TextButton(
                                onClick = { showGroupDialog = grp },
                                modifier = Modifier.testTag("edit_group_${grp.id}")
                            ) {
                                Text("Editar")
                            }
                        }
                    }
                }
            }
        }

        // Disciplines
        item { SectionActionHeader("Disciplinas (${disciplines.size})") { showDisciplineDialog = Discipline() } }
        items(disciplines, key = { it.id }) { d ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(d.name, style = MaterialTheme.typography.titleMedium)
                        Text(d.description, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { showDisciplineDialog = d }) { Text("Editar") }
                }
            }
        }

        // Categories
        item { SectionActionHeader("Categorías (${categories.size})") { showCategoryDialog = Category() } }
        items(categories, key = { it.id }) { c ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${c.name} (${c.ageRangeLabel})", style = MaterialTheme.typography.titleMedium)
                        Text(c.description, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { showCategoryDialog = c }) { Text("Editar") }
                }
            }
        }

        // Facilities
        item { SectionActionHeader("Instalaciones (${facilities.size})") { showFacilityDialog = Facility() } }
        items(facilities, key = { it.id }) { f ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.titleMedium)
                        Text("${f.address} · Aforo ${f.capacity}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { showFacilityDialog = f }) { Text("Editar") }
                }
            }
        }
    }

    showDisciplineDialog?.let { initial ->
        var name by remember { mutableStateOf(initial.name) }
        var desc by remember { mutableStateOf(initial.description) }
        var pub by remember { mutableStateOf(initial.publicInfo) }
        AlertDialog(
            onDismissRequest = { showDisciplineDialog = null },
            title = { Text(if (initial.id.isBlank()) "Nueva Disciplina" else "Editar Disciplina") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") })
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descripción") })
                    OutlinedTextField(value = pub, onValueChange = { pub = it }, label = { Text("Resumen público") })
                }
            },
            confirmButton = {
                Button(onClick = { vm.saveDiscipline(name, desc, pub, initial.id); showDisciplineDialog = null }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showDisciplineDialog = null }) { Text("Cancelar") } }
        )
    }

    showCategoryDialog?.let { initial ->
        var name by remember { mutableStateOf(initial.name) }
        var age by remember { mutableStateOf(initial.ageRangeLabel) }
        var desc by remember { mutableStateOf(initial.description) }
        var req by remember { mutableStateOf(initial.requirements) }
        AlertDialog(
            onDismissRequest = { showCategoryDialog = null },
            title = { Text(if (initial.id.isBlank()) "Nueva Categoría" else "Editar Categoría") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") })
                    OutlinedTextField(value = age, onValueChange = { age = it }, label = { Text("Rango de edades") })
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Descripción") })
                    OutlinedTextField(value = req, onValueChange = { req = it }, label = { Text("Horarios / requisitos") })
                }
            },
            confirmButton = {
                Button(onClick = { vm.saveCategory(name, age, desc, req, initial.id); showCategoryDialog = null }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showCategoryDialog = null }) { Text("Cancelar") } }
        )
    }

    showFacilityDialog?.let { initial ->
        var name by remember { mutableStateOf(initial.name) }
        var addr by remember { mutableStateOf(initial.address) }
        var dist by remember { mutableStateOf(initial.district) }
        var cap by remember { mutableStateOf(initial.capacity.toString()) }
        AlertDialog(
            onDismissRequest = { showFacilityDialog = null },
            title = { Text(if (initial.id.isBlank()) "Nueva Instalación" else "Editar Instalación") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre sede / cancha") })
                    OutlinedTextField(value = addr, onValueChange = { addr = it }, label = { Text("Dirección") })
                    OutlinedTextField(value = dist, onValueChange = { dist = it }, label = { Text("Distrito") })
                    OutlinedTextField(value = cap, onValueChange = { cap = it }, label = { Text("Capacidad") })
                }
            },
            confirmButton = {
                Button(onClick = { vm.saveFacility(name, addr, dist, cap.toLongOrNull() ?: 40L, initial.id); showFacilityDialog = null }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showFacilityDialog = null }) { Text("Cancelar") } }
        )
    }

    showGroupDialog?.let { initial ->
        val activeCoaches = users.filter {
            it.parsedStatus == AccountStatus.ACTIVE &&
                (it.parsedRole == UserRole.TEACHER || it.parsedRole.isAdminAccess)
        }
        val activeStudents = users.filter {
            it.parsedStatus == AccountStatus.ACTIVE && it.parsedRole == UserRole.STUDENT
        }
        GroupEditorDialog(
            initial = initial,
            disciplines = disciplines,
            categories = categories,
            facilities = facilities,
            coaches = activeCoaches,
            students = activeStudents,
            onDismiss = { showGroupDialog = null },
            onSave = { n, dId, cId, coachUid, coachName, facId, facName, cap, stUids, status, onDone ->
                vm.saveGroup(n, dId, cId, coachUid, coachName, facId, facName, cap, stUids, initial.id, status) { ok ->
                    onDone(ok)
                    if (ok) showGroupDialog = null
                }
            }
        )
    }
}

@Composable
private fun SectionActionHeader(title: String, onAdd: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        OutlinedButton(onClick = onAdd) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Nuevo")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupEditorDialog(
    initial: TrainingGroup,
    disciplines: List<Discipline>,
    categories: List<Category>,
    facilities: List<Facility>,
    coaches: List<UserAccount>,
    students: List<UserAccount>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, Long, List<String>, String, (Boolean) -> Unit) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var discId by remember { mutableStateOf(initial.disciplineId.ifBlank { disciplines.firstOrNull()?.id.orEmpty() }) }
    var catId by remember { mutableStateOf(initial.categoryId.ifBlank { categories.firstOrNull()?.id.orEmpty() }) }
    var coachUid by remember { mutableStateOf(initial.coachUid.ifBlank { coaches.firstOrNull()?.userId.orEmpty() }) }
    var facId by remember { mutableStateOf(initial.facilityId.ifBlank { facilities.firstOrNull()?.id.orEmpty() }) }
    var cap by remember { mutableStateOf(initial.capacity.toString()) }
    var isActive by remember { mutableStateOf(initial.status.uppercase() != "INACTIVE") }
    var selectedStudents by remember { mutableStateOf(initial.studentUids.toSet()) }
    var coachExpanded by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(disciplines, categories, facilities, coaches) {
        if (discId.isBlank()) discId = disciplines.firstOrNull()?.id.orEmpty()
        if (catId.isBlank()) catId = categories.firstOrNull()?.id.orEmpty()
        if (facId.isBlank()) facId = facilities.firstOrNull()?.id.orEmpty()
        if (coachUid.isBlank()) coachUid = coaches.firstOrNull()?.userId.orEmpty()
    }

    val selectedCoachName = coaches.firstOrNull { it.userId == coachUid }?.fullName ?: initial.coachName
    val selectedFacilityName = facilities.firstOrNull { it.id == facId }?.name ?: initial.facilityName

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Crear Grupo" else "Editar Grupo") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (disciplines.isEmpty() || categories.isEmpty() || facilities.isEmpty() || coaches.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(
                            "Faltan catálogos base (disciplinas, categorías, instalaciones o profesores). " +
                                "Pulsa 'Inicializar Catálogo Oficial' antes de crear un grupo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; validationError = null },
                    label = { Text("Nombre (ej. Cadetes A)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("group_name_input")
                )
                Text("Disciplina:", style = MaterialTheme.typography.labelLarge)
                if (disciplines.isEmpty()) {
                    Text("Sin disciplinas registradas.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(disciplines, key = { it.id }) { disc ->
                            FilterChip(
                                selected = discId == disc.id,
                                onClick = { discId = disc.id; validationError = null },
                                label = { Text(disc.name) },
                                modifier = Modifier.testTag("group_discipline_chip_${disc.id}")
                            )
                        }
                    }
                }
                ExposedDropdownMenuBox(expanded = coachExpanded, onExpandedChange = { coachExpanded = !coachExpanded }) {
                    OutlinedTextField(
                        value = selectedCoachName.ifBlank { "Selecciona profesor" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Profesor asignado") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = coachExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = coachExpanded, onDismissRequest = { coachExpanded = false }) {
                        coaches.forEach { c ->
                            DropdownMenuItem(text = { Text("${c.fullName} (${c.role})") }, onClick = { coachUid = c.userId; validationError = null; coachExpanded = false })
                        }
                    }
                }
                Text("Categoría:", style = MaterialTheme.typography.labelLarge)
                if (categories.isEmpty()) {
                    Text("Sin categorías registradas.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(categories, key = { it.id }) { cat ->
                            FilterChip(selected = catId == cat.id, onClick = { catId = cat.id; validationError = null }, label = { Text(cat.name) })
                        }
                    }
                }
                Text("Instalación:", style = MaterialTheme.typography.labelLarge)
                if (facilities.isEmpty()) {
                    Text("Sin instalaciones registradas.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(facilities, key = { it.id }) { fac ->
                            FilterChip(selected = facId == fac.id, onClick = { facId = fac.id; validationError = null }, label = { Text(fac.name) })
                        }
                    }
                }
                OutlinedTextField(value = cap, onValueChange = { cap = it }, label = { Text("Cupo máximo (1 - 200)") }, singleLine = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Estado del grupo: ${if (isActive) "Activo" else "Inactivo"}", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
                if (students.isNotEmpty()) {
                    Text("Alumnos asignados (${selectedStudents.size}):", style = MaterialTheme.typography.labelLarge)
                    students.forEach { st ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = st.userId in selectedStudents,
                                onCheckedChange = { checked ->
                                    selectedStudents = if (checked) selectedStudents + st.userId else selectedStudents - st.userId
                                }
                            )
                            Text(st.fullName, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                validationError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val parsedCap = cap.toLongOrNull()
                    when {
                        name.trim().length < 2 -> validationError = "Ingresa un nombre de al menos 2 caracteres."
                        discId.isBlank() -> validationError = "Selecciona una disciplina."
                        catId.isBlank() -> validationError = "Selecciona una categoría."
                        coachUid.isBlank() -> validationError = "Asigna un profesor."
                        facId.isBlank() -> validationError = "Selecciona una instalación."
                        parsedCap == null || parsedCap !in 1L..200L -> validationError = "El cupo debe estar entre 1 y 200."
                        else -> {
                            isSaving = true
                            validationError = null
                            onSave(
                                name.trim(),
                                discId,
                                catId,
                                coachUid,
                                selectedCoachName,
                                facId,
                                selectedFacilityName,
                                parsedCap,
                                selectedStudents.toList(),
                                if (isActive) "ACTIVE" else "INACTIVE"
                            ) { ok ->
                                isSaving = false
                                if (!ok) {
                                    validationError = "No se pudo guardar el grupo. Revisa el aviso superior e intenta de nuevo."
                                }
                            }
                        }
                    }
                },
                modifier = Modifier.testTag("save_group_button")
            ) { Text(if (isSaving) "Guardando..." else "Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun AdminStudentsTab(vm: AcademySessionViewModel) {
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val groups = (vm.groupsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    var editing by remember { mutableStateOf<StudentProfile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Fichas de Alumnos (${students.size})", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { editing = StudentProfile() }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ficha")
                }
            }
        }
        if (students.isEmpty()) {
            item { EmptyStateCard("Sin fichas registradas", "Crea o transfiere fichas de alumnos y asígnalas a un grupo conservando su historial.") }
        } else {
            items(students, key = { it.id }) { stu ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stu.fullName, style = MaterialTheme.typography.titleMedium)
                            Text("Grupo: ${stu.groupName.ifBlank { "Sin asignar" }} · ${stu.guardianSummary}", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { editing = stu }) { Text("Transferir / Editar") }
                    }
                }
            }
        }
    }

    editing?.let { initial ->
        var nombres by remember { mutableStateOf(initial.nombres) }
        var apellidos by remember { mutableStateOf(initial.apellidos) }
        var selectedGroup by remember { mutableStateOf(groups.firstOrNull { it.id == initial.groupId } ?: groups.firstOrNull()) }
        var guardian by remember { mutableStateOf(initial.guardianSummary) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (initial.id.isBlank()) "Nueva Ficha de Alumno" else "Editar / Transferir Alumno") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nombres, onValueChange = { nombres = it }, label = { Text("Nombres") })
                    OutlinedTextField(value = apellidos, onValueChange = { apellidos = it }, label = { Text("Apellidos") })
                    OutlinedTextField(value = guardian, onValueChange = { guardian = it }, label = { Text("Apoderado / Teléfono") })
                    Text("Grupo asignado:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(groups, key = { it.id }) { g ->
                            FilterChip(selected = selectedGroup?.id == g.id, onClick = { selectedGroup = g }, label = { Text(g.name) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val g = selectedGroup
                    vm.saveStudentProfile(
                        studentUid = initial.userId,
                        nombres = nombres,
                        apellidos = apellidos,
                        groupId = g?.id.orEmpty(),
                        groupName = g?.name.orEmpty(),
                        disciplineId = g?.disciplineId.orEmpty(),
                        categoryId = g?.categoryId.orEmpty(),
                        coachUid = g?.coachUid.orEmpty(),
                        guardianSummary = guardian,
                        existingId = initial.id
                    )
                    editing = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun AdminAttendanceTab(vm: AcademySessionViewModel, preselectedSession: ClassSession?) {
    val sessions = (vm.sessionsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val attendance = (vm.attendanceState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()
    val students = (vm.studentsState.collectAsStateWithLifecycle().value as? UiState.Success)?.data ?: emptyList()

    var selectedSession by remember(preselectedSession, sessions) {
        mutableStateOf(preselectedSession ?: sessions.firstOrNull())
    }
    var correctingRecord by remember { mutableStateOf<AttendanceRecord?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Control y Corrección de Asistencia", style = MaterialTheme.typography.titleLarge) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(sessions.sortedByDescending { it.sessionDate }.take(12), key = { it.id }) { s ->
                    FilterChip(
                        selected = selectedSession?.id == s.id,
                        onClick = { selectedSession = s },
                        label = { Text("${s.groupName} (${s.sessionDate})") }
                    )
                }
            }
        }

        val currentSess = selectedSession
        if (currentSess == null) {
            item { EmptyStateCard("Sin sesiones", "Selecciona o crea una sesión para revisar o corregir su asistencia.") }
        } else {
            val sessionRecords = attendance.filter { it.sessionId == currentSess.id }
            val rosterUids = (currentSess.participantUids + students.filter { it.groupId == currentSess.groupId }.map { it.userId }).distinct()

            items(rosterUids, key = { "${currentSess.id}_$it" }) { stuUid ->
                val stuName = students.firstOrNull { it.userId == stuUid }?.fullName ?: "Alumno $stuUid"
                val rec = sessionRecords.firstOrNull { it.studentUid == stuUid }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(stuName, style = MaterialTheme.typography.titleMedium)
                            StatusBadge(rec?.status ?: "SIN MARCAR", StatusScheduledBg, StatusScheduledFg)
                        }
                        if (rec != null) {
                            if (rec.sportObservation.isNotBlank()) Text("Obs.: ${rec.sportObservation}", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = { correctingRecord = rec }) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Corregir con Auditoría")
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(AttendanceStatus.PRESENT to "Presente", AttendanceStatus.ABSENT to "Ausente", AttendanceStatus.LATE to "Tardanza").forEach { (st, lbl) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { vm.recordAttendance(currentSess, stuUid, stuName, st, "") },
                                        label = { Text(lbl) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    correctingRecord?.let { rec ->
        var newStatus by remember { mutableStateOf(rec.parsedStatus) }
        var reason by remember { mutableStateOf("") }
        var obs by remember { mutableStateOf(rec.sportObservation) }
        AlertDialog(
            onDismissRequest = { correctingRecord = null },
            title = { Text("Corregir Asistencia · ${rec.studentName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AttendanceStatus.entries.forEach { st ->
                            FilterChip(selected = newStatus == st, onClick = { newStatus = st }, label = { Text(st.name.take(4)) })
                        }
                    }
                    OutlinedTextField(value = obs, onValueChange = { obs = it }, label = { Text("Observación deportiva") })
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Motivo obligatorio de corrección") })
                }
            },
            confirmButton = {
                val sess = selectedSession ?: ClassSession(id = rec.sessionId, sessionDate = rec.sessionDate, groupId = rec.groupId, coachUid = rec.coachUid)
                Button(
                    onClick = {
                        vm.recordAttendance(sess, rec.studentUid, rec.studentName, newStatus, obs, reason, rec.status)
                        correctingRecord = null
                    },
                    enabled = reason.trim().length >= 3
                ) { Text("Guardar Corrección") }
            },
            dismissButton = { TextButton(onClick = { correctingRecord = null }) { Text("Cancelar") } }
        )
    }
}
