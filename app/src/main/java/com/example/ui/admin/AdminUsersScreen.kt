package com.example.ui.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AuthProfileRepository
import com.example.model.AccountStatus
import com.example.model.UiState
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.currentUserReauthProviderMode
import com.example.security.reauthenticateWithEmailPassword
import com.example.security.reauthenticateWithGoogle
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.UserCreationQuotaBanner
import com.example.ui.theme.BasketballOrange
import com.example.util.ExternalIntentResult
import com.example.util.MaintenancePolicy
import com.example.viewmodel.AcademySessionViewModel

private enum class UserStatusFilter(val label: String) {
    ALL("Todos"),
    ACTIVE("Activos"),
    SUSPENDED("Suspendidos"),
    INACTIVE("Desactivados"),
    PENDING_ACTIVATION("Pend. Activación")
}

private data class SensitiveReauthRequest(
    val title: String,
    val description: String,
    val execute: () -> Unit
)

@Composable
fun AdminUsersTab(vm: AcademySessionViewModel) {
    val usersState by vm.allUsersState.collectAsStateWithLifecycle()
    val invitesState by vm.invitesState.collectAsStateWithLifecycle()
    val groupsState by vm.groupsState.collectAsStateWithLifecycle()
    val disciplinesState by vm.disciplinesState.collectAsStateWithLifecycle()
    val categoriesState by vm.categoriesState.collectAsStateWithLifecycle()
    val adminAccessCodesState by vm.adminAccessCodesState.collectAsStateWithLifecycle()
    val lastCreatedInvite by vm.lastCreatedInvite.collectAsStateWithLifecycle()
    val lastResetAccess by vm.lastResetAccess.collectAsStateWithLifecycle()
    val lastConfiguredAdminCode by vm.lastConfiguredAdminCode.collectAsStateWithLifecycle()
    val quotaSummary by vm.userCreationQuotaSummary.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val users = (usersState as? UiState.Success)?.data ?: emptyList()
    val invites = (invitesState as? UiState.Success)?.data ?: emptyList()
    val groups = (groupsState as? UiState.Success)?.data ?: emptyList()
    val disciplines = (disciplinesState as? UiState.Success)?.data ?: emptyList()
    val categories = (categoriesState as? UiState.Success)?.data ?: emptyList()
    val adminAccessCodes = (adminAccessCodesState as? UiState.Success)?.data ?: emptyList()

    var searchQuery by remember { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf<UserRole?>(null) }
    var statusFilter by remember { mutableStateOf(UserStatusFilter.ALL) }
    var usersPage by remember { mutableIntStateOf(0) }

    LaunchedEffect(searchQuery, roleFilter, statusFilter) {
        usersPage = 0
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<UserAccount?>(null) }
    var statusChangeRequest by remember { mutableStateOf<Pair<UserAccount, AccountStatus>?>(null) }
    var accessCodeTargetEmail by remember { mutableStateOf<String?>(null) }
    var allowEditCodeEmail by remember { mutableStateOf(false) }

    var pendingReauth by remember { mutableStateOf<SensitiveReauthRequest?>(null) }
    var reauthBusy by remember { mutableStateOf(false) }
    var reauthError by remember { mutableStateOf<String?>(null) }

    val callerEmail = remember(vm.currentUser.email) { vm.currentUser.email.trim().lowercase() }
    val principalUser = remember(users) {
        users.firstOrNull { it.isSuperAdminAccount }
    }
    val principalAccessCode = remember(adminAccessCodes) {
        adminAccessCodes.firstOrNull { it.email.trim().lowercase() == AuthProfileRepository.SUPER_ADMIN_EMAIL }
    }
    val callerIsActiveAdmin = vm.currentUser.parsedStatus == AccountStatus.ACTIVE &&
        vm.currentUser.parsedRole.isAdminAccess
    val canManagePrincipalCode = (vm.isSuperAdmin && vm.currentUser.parsedStatus == AccountStatus.ACTIVE) ||
        (callerIsActiveAdmin && callerEmail == AuthProfileRepository.BOOTSTRAPPED_ADMIN_EMAIL && principalAccessCode?.lockedBySuperAdmin != true)

    val filteredUsers = remember(users, searchQuery, roleFilter, statusFilter) {
        val q = searchQuery.trim().lowercase()
        users.filter { u ->
            val matchesQuery = q.isBlank() ||
                u.fullName.lowercase().contains(q) ||
                u.email.lowercase().contains(q)
            val matchesRole = roleFilter == null || u.parsedRole == roleFilter
            val matchesStatus = when (statusFilter) {
                UserStatusFilter.ALL -> true
                UserStatusFilter.ACTIVE -> u.parsedStatus == AccountStatus.ACTIVE
                UserStatusFilter.SUSPENDED -> u.parsedStatus == AccountStatus.SUSPENDED
                UserStatusFilter.INACTIVE -> u.parsedStatus == AccountStatus.INACTIVE
                UserStatusFilter.PENDING_ACTIVATION -> u.isPendingActivation
            }
            matchesQuery && matchesRole && matchesStatus
        }.sortedWith(
            compareBy<UserAccount>(
                { !it.isSuperAdminAccount },
                { it.parsedRole.ordinal },
                { it.fullName.lowercase() }
            )
        )
    }

    val paginatedUsers = remember(filteredUsers, usersPage) {
        MaintenancePolicy.paginate(filteredUsers, usersPage, pageSize = 8)
    }

    val filteredInvites = remember(invites, searchQuery, roleFilter) {
        val q = searchQuery.trim().lowercase()
        invites.filter { inv ->
            inv.status != "CLAIMED" &&
                (q.isBlank() || inv.email.lowercase().contains(q) || "${inv.nombres} ${inv.apellidos}".lowercase().contains(q)) &&
                (roleFilter == null || inv.role == roleFilter?.name)
        }
    }

    fun requestSensitiveAction(title: String, description: String, action: () -> Unit) {
        reauthError = null
        pendingReauth = SensitiveReauthRequest(title, description, action)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            PrincipalAdminStatusBanner(
                principal = principalUser,
                principalAccessCode = principalAccessCode,
                canManagePrincipalCode = canManagePrincipalCode,
                onConfigureAccessCode = {
                    allowEditCodeEmail = false
                    accessCodeTargetEmail = AuthProfileRepository.SUPER_ADMIN_EMAIL
                },
                onCopyCommand = {
                    copyToClipboard(context, "Bootstrap SUPER_ADMIN", "node backend-functions/bootstrap-super-admin.js")
                }
            )
        }

        item {
            UserCreationQuotaBanner(summary = quotaSummary)
        }

        item {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("open_create_invite_button"),
                colors = ButtonDefaults.buttonColors(containerColor = BasketballOrange, contentColor = Color.White)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Crear Usuario / Invitación Segura", fontWeight = FontWeight.Bold)
            }
        }

        lastCreatedInvite?.let { created ->
            item {
                OneTimeSecurityCodeCard(
                    title = "Invitación creada: ${created.email} (${created.role.spanishLabel})",
                    subtitle = "Código temporal criptográfico (>=20 chars). Solo se almacena su hash SHA-256 en Firestore:",
                    code = created.oneTimeAccessCode,
                    onCopy = {
                        copyToClipboard(context, "Código Sports Athletic", created.oneTimeAccessCode)
                    },
                    onSendEmail = {
                        val res = launchInviteEmail(
                            context = context,
                            recipientEmail = created.email,
                            recipientName = "${created.nombres} ${created.apellidos}",
                            roleLabel = created.role.spanishLabel,
                            code = created.oneTimeAccessCode,
                            onError = { err -> vm.reportActionMessage(err) }
                        )
                        if (res is ExternalIntentResult.Launched) {
                            vm.logSecurityAudit(
                                action = "SEND_INVITE_EMAIL",
                                entityType = "invites",
                                entityId = created.inviteId,
                                summary = "Correo de invitación abierto para ${created.email}"
                            )
                        }
                    },
                    onDismiss = { vm.dismissCreatedInvite() }
                )
            }
        }

        lastResetAccess?.let { reset ->
            item {
                OneTimeSecurityCodeCard(
                    title = "Acceso restablecido: ${reset.fullName}",
                    subtitle = "Entrega este código temporal a ${reset.email}. Al ingresar deberá establecer su clave de confirmación:",
                    code = reset.temporaryAccessCode,
                    onCopy = {
                        copyToClipboard(context, "Código de restablecimiento", reset.temporaryAccessCode)
                    },
                    onSendEmail = {
                        val res = launchResetEmail(
                            context = context,
                            recipientEmail = reset.email,
                            recipientName = reset.fullName,
                            code = reset.temporaryAccessCode,
                            onError = { err -> vm.reportActionMessage(err) }
                        )
                        if (res is ExternalIntentResult.Launched) {
                            vm.logSecurityAudit(
                                action = "SEND_RESET_EMAIL",
                                entityType = "users",
                                entityId = reset.userId,
                                summary = "Correo de restablecimiento enviado a ${reset.email}"
                            )
                        }
                    },
                    onDismiss = { vm.dismissResetAccess() }
                )
            }
        }

        lastConfiguredAdminCode?.let { configured ->
            item {
                OneTimeSecurityCodeCard(
                    title = "Código administrativo guardado: ${configured.email}",
                    subtitle = if (configured.requireOnLogin) {
                        "Se exigirá este código al iniciar sesión en la pantalla de ingreso. Solo su hash SHA-256 quedó almacenado en Firestore:"
                    } else {
                        "Código administrativo configurado (verificación opcional). Solo su hash SHA-256 quedó almacenado en Firestore:"
                    },
                    code = configured.accessCode,
                    onCopy = {
                        copyToClipboard(context, "Código Admin Sports Athletic", configured.accessCode)
                    },
                    onSendEmail = {
                        launchInviteEmail(
                            context = context,
                            recipientEmail = configured.email,
                            recipientName = "Administrador",
                            roleLabel = if (configured.email == AuthProfileRepository.SUPER_ADMIN_EMAIL) "SUPER_ADMIN" else "ADMIN",
                            code = configured.accessCode
                        )
                        vm.logSecurityAudit(
                            action = "SEND_ADMIN_ACCESS_CODE_EMAIL",
                            entityType = "adminAccessCodes",
                            entityId = configured.codeId,
                            summary = "Correo con código administrativo abierto para ${configured.email}"
                        )
                    },
                    onDismiss = { vm.dismissConfiguredAdminCode() }
                )
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        label = { Text("Buscar por nombre o correo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("users_search_input")
                    )
                    Text("Filtrar por rol:", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = roleFilter == null,
                            onClick = { roleFilter = null },
                            label = { Text("Todos") }
                        )
                        UserRole.entries.forEach { role ->
                            FilterChip(
                                selected = roleFilter == role,
                                onClick = { roleFilter = if (roleFilter == role) null else role },
                                label = { Text(role.spanishLabel) },
                                modifier = Modifier.testTag("filter_role_${role.name.lowercase()}")
                            )
                        }
                    }
                    Text("Estado / Activación:", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        UserStatusFilter.entries.forEach { st ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = st },
                                label = { Text(st.label) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Invitaciones Pendientes de Activación (${filteredInvites.size})",
                style = MaterialTheme.typography.titleLarge
            )
        }
        if (filteredInvites.isEmpty()) {
            item {
                Text(
                    "No hay invitaciones pendientes con los filtros actuales.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(filteredInvites, key = { it.id }) { inv ->
                PendingInviteCard(
                    invite = inv,
                    callerIsSuperAdmin = vm.isSuperAdmin,
                    onSendReminder = {
                        launchInviteEmail(
                            context = context,
                            recipientEmail = inv.email,
                            recipientName = "${inv.nombres} ${inv.apellidos}".trim(),
                            roleLabel = inv.role,
                            code = "(Usa el código temporal entregado o solicita uno nuevo)"
                        )
                        vm.logSecurityAudit("RESEND_INVITE_EMAIL", "invites", inv.id, "Recordatorio abierto para ${inv.email}")
                    },
                    onRegenerate = {
                        requestSensitiveAction(
                            title = "Regenerar código de invitación",
                            description = "Se invalidará el código anterior de ${inv.email} y se generará uno nuevo."
                        ) { vm.regenerateInviteCode(inv.id) }
                    },
                    onRevoke = {
                        requestSensitiveAction(
                            title = "Revocar invitación",
                            description = "Se revocará el acceso pendiente para ${inv.email}."
                        ) { vm.revokeInvite(inv.id) }
                    }
                )
            }
        }

        item {
            Text("Cuentas Registradas (${filteredUsers.size})", style = MaterialTheme.typography.titleLarge)
        }
        if (filteredUsers.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Sin usuarios coincidentes",
                    subtitle = "Ajusta la búsqueda o los filtros de rol y estado."
                )
            }
        } else {
            items(paginatedUsers.items, key = { it.userId }) { user ->
                val userNormalizedEmail = user.email.trim().lowercase()
                val existingAdminCode = adminAccessCodes.firstOrNull { it.email.trim().lowercase() == userNormalizedEmail }
                val canManageUserAdminCode = when {
                    !user.parsedRole.isAdminAccess && !user.isSuperAdminAccount -> false
                    vm.isSuperAdmin -> true
                    callerIsActiveAdmin && callerEmail == AuthProfileRepository.BOOTSTRAPPED_ADMIN_EMAIL && user.isSuperAdminAccount ->
                        existingAdminCode?.lockedBySuperAdmin != true
                    else -> callerIsActiveAdmin && callerEmail == AuthProfileRepository.BOOTSTRAPPED_ADMIN_EMAIL && user.userId == vm.currentUser.userId
                }
                UserAccountManagementCard(
                    user = user,
                    callerUid = vm.currentUser.userId,
                    callerIsSuperAdmin = vm.isSuperAdmin,
                    groups = groups,
                    onEdit = { editingUser = user },
                    onSuspend = { statusChangeRequest = user to AccountStatus.SUSPENDED },
                    onDeactivate = { statusChangeRequest = user to AccountStatus.INACTIVE },
                    onActivate = {
                        requestSensitiveAction(
                            title = "Reactivar cuenta",
                            description = "Se habilitará nuevamente el acceso para ${user.email}."
                        ) { vm.toggleUserStatus(user.userId, AccountStatus.ACTIVE, "") }
                    },
                    onResetAccess = {
                        requestSensitiveAction(
                            title = "Restablecer acceso de usuario",
                            description = "Se generará un nuevo código temporal para ${user.email} y se marcará como pendiente de activación."
                        ) { vm.resetUserAccess(user.userId) }
                    },
                    onConfigureAdminCode = if (canManageUserAdminCode) {
                        {
                            allowEditCodeEmail = false
                            accessCodeTargetEmail = userNormalizedEmail
                        }
                    } else null
                )
            }
            item {
                AdminPaginationBar(
                    slice = paginatedUsers,
                    onPageChange = { usersPage = it },
                    itemLabel = "cuentas"
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateUserInviteDialog(
            isSuperAdmin = vm.isSuperAdmin,
            groups = groups,
            disciplines = disciplines,
            categories = categories,
            onDismiss = { showCreateDialog = false },
            onConfirm = { email, nombres, apellidos, roleToAssign, groupId, disciplineId, categoryId ->
                showCreateDialog = false
                if (roleToAssign == UserRole.ADMIN) {
                    requestSensitiveAction(
                        title = "Crear Administrador adicional",
                        description = "Vas a otorgar privilegios ADMIN a $email."
                    ) {
                        vm.createInvite(email, nombres, apellidos, roleToAssign, groupId, disciplineId, categoryId)
                    }
                } else {
                    vm.createInvite(email, nombres, apellidos, roleToAssign, groupId, disciplineId, categoryId)
                }
            }
        )
    }

    editingUser?.let { target ->
        EditUserAccountDialog(
            targetUser = target,
            callerIsSuperAdmin = vm.isSuperAdmin,
            groups = groups,
            onDismiss = { editingUser = null },
            onSave = { nombres, apellidos, phone, newRole, groupId, disciplineId, categoryId, specialty ->
                editingUser = null
                val sensitiveRoleChange = newRole != target.parsedRole &&
                    (newRole == UserRole.ADMIN || target.parsedRole == UserRole.ADMIN)
                val commitEdit = {
                    vm.updateUserDetails(
                        targetUid = target.userId,
                        nombres = nombres,
                        apellidos = apellidos,
                        phone = phone,
                        newRole = newRole,
                        groupId = groupId,
                        disciplineId = disciplineId,
                        categoryId = categoryId,
                        specialty = specialty
                    )
                }
                if (sensitiveRoleChange) {
                    requestSensitiveAction(
                        title = "Modificar privilegios administrativos",
                        description = "Se cambiará el rol de ${target.email} de ${target.role} a ${newRole.name}."
                    ) { commitEdit() }
                } else {
                    commitEdit()
                }
            }
        )
    }

    statusChangeRequest?.let { (target, desiredStatus) ->
        SuspendOrDeactivateDialog(
            targetUser = target,
            targetStatusLabel = if (desiredStatus == AccountStatus.SUSPENDED) "Suspender" else "Desactivar",
            onDismiss = { statusChangeRequest = null },
            onConfirm = { reason ->
                statusChangeRequest = null
                requestSensitiveAction(
                    title = if (desiredStatus == AccountStatus.SUSPENDED) "Confirmar suspensión" else "Confirmar desactivación",
                    description = "Se cambiará el estado de ${target.email} a ${desiredStatus.spanishLabel}."
                ) {
                    vm.toggleUserStatus(target.userId, desiredStatus, reason)
                }
            }
        )
    }

    accessCodeTargetEmail?.let { targetEmail ->
        val existingCode = adminAccessCodes.firstOrNull {
            it.email.trim().lowercase() == targetEmail.trim().lowercase()
        }
        ConfigureAdminAccessCodeDialog(
            initialEmail = targetEmail,
            allowEmailEdit = allowEditCodeEmail,
            existingCode = existingCode,
            onDismiss = { accessCodeTargetEmail = null },
            onConfirm = { email, rawCode, requireOnLogin ->
                accessCodeTargetEmail = null
                requestSensitiveAction(
                    title = "Guardar código de acceso administrativo",
                    description = "Se configurará el código de acceso para $email (almacenado con hash SHA-256)."
                ) {
                    vm.configureAdminAccessCode(email, rawCode, requireOnLogin)
                }
            }
        )
    }

    pendingReauth?.let { req ->
        val providerMode = remember(req) { currentUserReauthProviderMode() }
        ReauthRequiredDialog(
            title = req.title,
            description = req.description,
            actorEmail = vm.currentUser.email,
            providerMode = providerMode,
            busy = reauthBusy,
            errorText = reauthError,
            onDismiss = {
                pendingReauth = null
                reauthError = null
            },
            onConfirmPasswordReauth = { password ->
                reauthBusy = true
                reauthError = null
                reauthenticateWithEmailPassword(
                    password = password,
                    scope = scope,
                    onSuccess = {
                        reauthBusy = false
                        val action = req.execute
                        pendingReauth = null
                        action()
                    },
                    onError = { err ->
                        reauthBusy = false
                        reauthError = err
                    }
                )
            },
            onConfirmGoogleReauth = {
                reauthBusy = true
                reauthError = null
                reauthenticateWithGoogle(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onSuccess = {
                        reauthBusy = false
                        val action = req.execute
                        pendingReauth = null
                        action()
                    },
                    onError = { err ->
                        reauthBusy = false
                        reauthError = err
                    },
                    onCancelled = {
                        reauthBusy = false
                    }
                )
            }
        )
    }
}
