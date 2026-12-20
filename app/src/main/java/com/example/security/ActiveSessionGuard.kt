package com.example.security

import com.example.model.AccountStatus
import com.example.model.UserAccount
import com.example.model.UserRole

enum class SessionProfileLoadState {
    IDLE,
    LOADING,
    LOADED,
    ERROR
}

enum class SessionAction {
    // Admin / Super Admin actions
    CREATE_INVITE,
    MANAGE_USERS,
    MANAGE_GROUPS,
    MANAGE_TEACHERS_STUDENTS,
    MANAGE_ATTENDANCE_ADMIN,
    MANAGE_PAYMENTS_SETTINGS,
    PUBLISH_ANNOUNCEMENT_ADMIN,
    ACCESS_ADMIN_TOOLS,
    MANAGE_ADMIN_CODES,
    VIEW_AUDIT_LOGS,
    MANAGE_SUPER_ADMIN_ONLY,

    // Teacher actions
    TEACHER_VIEW_ASSIGNED_GROUPS,
    TEACHER_RECORD_ATTENDANCE,
    TEACHER_MANAGE_TRAINING_PLANS,
    TEACHER_PUBLISH_GROUP_NOTICE,

    // Student actions
    STUDENT_VIEW_OWN_PROFILE,
    STUDENT_VIEW_OWN_ATTENDANCE,
    STUDENT_VIEW_OWN_FEES,

    // Self-service profile
    UPDATE_OWN_PROFILE
}

/**
 * Pure representation of the currently active Firebase Authentication session and its
 * server-loaded institutional profile.
 *
 * Security invariant: Intentionally contains NO savedAccounts, rememberedEmail, or local
 * preference fields so inactive/remembered accounts can NEVER influence authorization.
 */
data class ActiveSessionSnapshot(
    val authUid: String?,
    val authEmail: String?,
    val emailVerified: Boolean,
    val isSessionTransitioning: Boolean,
    val profileLoadState: SessionProfileLoadState,
    val loadedAccount: UserAccount?,
    val databaseId: String = ""
)

sealed interface SessionAuthDecision {
    val isAllowed: Boolean

    data class Allowed(
        val activeUid: String,
        val role: UserRole,
        val reason: String
    ) : SessionAuthDecision {
        override val isAllowed: Boolean = true
    }

    data class Denied(
        val code: String,
        val reason: String
    ) : SessionAuthDecision {
        override val isAllowed: Boolean = false
    }
}

/**
 * Single fail-closed authorization authority evaluating ONLY the active Firebase Auth session
 * and its matching institutional profile.
 */
object ActiveSessionGuard {

    fun authorize(
        snapshot: ActiveSessionSnapshot,
        action: SessionAction,
        logDecision: Boolean = true
    ): SessionAuthDecision {
        val cleanAuthUid = snapshot.authUid?.trim().orEmpty()
        val authState = if (cleanAuthUid.isBlank()) "SIGNED_OUT" else "AUTHENTICATED"
        val loaded = snapshot.loadedAccount
        val loadedRole = loaded?.parsedRole?.name ?: "UNKNOWN"
        val accountStatus = loaded?.parsedStatus?.name ?: "UNKNOWN"

        fun finish(decision: SessionAuthDecision): SessionAuthDecision {
            if (logDecision) {
                val (allowed, code, reason) = when (decision) {
                    is SessionAuthDecision.Allowed -> Triple(true, "ALLOWED", decision.reason)
                    is SessionAuthDecision.Denied -> Triple(false, decision.code, decision.reason)
                }
                AuthAuditTracer.logAuthorizationDecision(
                    action = action.name,
                    allowed = allowed,
                    code = code,
                    uid = cleanAuthUid.ifBlank { null },
                    role = if (decision is SessionAuthDecision.Allowed) decision.role.name else loadedRole,
                    accountStatus = accountStatus,
                    authState = authState,
                    profileLoadState = snapshot.profileLoadState.name,
                    databaseId = snapshot.databaseId,
                    reason = reason
                )
            }
            return decision
        }

        // 1. Active Firebase Auth session is required.
        if (cleanAuthUid.isBlank()) {
            return finish(
                SessionAuthDecision.Denied(
                    code = "SIGNED_OUT",
                    reason = "No hay sesión activa en Firebase Authentication."
                )
            )
        }

        // 2. Reject any action while signing out or switching accounts.
        if (snapshot.isSessionTransitioning) {
            return finish(
                SessionAuthDecision.Denied(
                    code = "SESSION_TRANSITIONING",
                    reason = "Cambio de sesión en curso. Espera a que se confirme la nueva cuenta."
                )
            )
        }

        // 3. Reject any action until the institutional profile is fully loaded.
        if (snapshot.profileLoadState != SessionProfileLoadState.LOADED || loaded == null) {
            val code = if (snapshot.profileLoadState == SessionProfileLoadState.ERROR) {
                "PROFILE_ERROR"
            } else {
                "PROFILE_LOADING"
            }
            return finish(
                SessionAuthDecision.Denied(
                    code = code,
                    reason = "El perfil institucional de la sesión activa aún no está confirmado."
                )
            )
        }

        // 4. Reject cached/stale profile belonging to another UID.
        val profileUid = loaded.userId.trim()
        if (profileUid.isBlank() || profileUid != cleanAuthUid) {
            return finish(
                SessionAuthDecision.Denied(
                    code = "UID_MISMATCH",
                    reason = "El perfil cargado no coincide con la sesión activa."
                )
            )
        }

        // 5. Verified email is mandatory.
        if (!snapshot.emailVerified) {
            return finish(
                SessionAuthDecision.Denied(
                    code = "EMAIL_UNVERIFIED",
                    reason = "Debes verificar tu correo electrónico antes de ejecutar esta acción."
                )
            )
        }

        // 6. Account status must be strictly ACTIVE.
        if (loaded.parsedStatus != AccountStatus.ACTIVE) {
            return finish(
                SessionAuthDecision.Denied(
                    code = "ACCOUNT_${loaded.parsedStatus.name}",
                    reason = "La cuenta activa no se encuentra habilitada (${loaded.parsedStatus.name})."
                )
            )
        }

        // 7. Strict institutional role check (never derived from saved accounts or email alone).
        val activeRole = loaded.parsedRole
        val activeEmail = snapshot.authEmail?.trim()?.lowercase()
            ?.takeIf { it.isNotBlank() }
            ?: loaded.email.trim().lowercase()
        val verifiedPrincipalSuperAdmin = isAuthorizedSuperAdminSession(
            isSignedIn = true,
            email = activeEmail,
            emailVerified = snapshot.emailVerified,
            status = loaded.parsedStatus,
            role = activeRole
        )

        val isAllowedForRole = when (action) {
            SessionAction.MANAGE_SUPER_ADMIN_ONLY -> verifiedPrincipalSuperAdmin

            SessionAction.CREATE_INVITE,
            SessionAction.MANAGE_USERS,
            SessionAction.MANAGE_GROUPS,
            SessionAction.MANAGE_TEACHERS_STUDENTS,
            SessionAction.MANAGE_ATTENDANCE_ADMIN,
            SessionAction.MANAGE_PAYMENTS_SETTINGS,
            SessionAction.PUBLISH_ANNOUNCEMENT_ADMIN,
            SessionAction.ACCESS_ADMIN_TOOLS,
            SessionAction.MANAGE_ADMIN_CODES,
            SessionAction.VIEW_AUDIT_LOGS ->
                activeRole == UserRole.ADMIN || verifiedPrincipalSuperAdmin

            SessionAction.TEACHER_VIEW_ASSIGNED_GROUPS,
            SessionAction.TEACHER_RECORD_ATTENDANCE,
            SessionAction.TEACHER_MANAGE_TRAINING_PLANS,
            SessionAction.TEACHER_PUBLISH_GROUP_NOTICE ->
                activeRole == UserRole.TEACHER || activeRole == UserRole.ADMIN || verifiedPrincipalSuperAdmin

            SessionAction.STUDENT_VIEW_OWN_PROFILE,
            SessionAction.STUDENT_VIEW_OWN_ATTENDANCE,
            SessionAction.STUDENT_VIEW_OWN_FEES ->
                activeRole == UserRole.STUDENT || activeRole == UserRole.ADMIN || verifiedPrincipalSuperAdmin

            SessionAction.UPDATE_OWN_PROFILE -> true
        }

        return if (isAllowedForRole) {
            finish(
                SessionAuthDecision.Allowed(
                    activeUid = cleanAuthUid,
                    role = activeRole,
                    reason = "Autorizado para rol ${activeRole.name}."
                )
            )
        } else {
            finish(
                SessionAuthDecision.Denied(
                    code = "ROLE_DENIED",
                    reason = "El rol activo (${activeRole.name}) no tiene permiso para ${action.name}."
                )
            )
        }
    }
}
