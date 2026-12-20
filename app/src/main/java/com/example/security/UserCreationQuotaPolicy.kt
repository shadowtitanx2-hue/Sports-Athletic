package com.example.security

import com.example.model.UserRole

data class UserCreationQuotaSummary(
    val creatorUid: String,
    val creatorRole: UserRole,
    val maximumUsers: Int, // -1 = unlimited (ADMIN / SUPER_ADMIN), 3 = limited roles
    val currentUsers: Int,
    val remainingUsers: Int, // -1 = unlimited
    val allowedTargetRoles: List<UserRole>,
    val canCreateMore: Boolean,
    val limitReason: String? = null
) {
    val isUnlimited: Boolean get() = maximumUsers == UserCreationQuotaPolicy.UNLIMITED_MAX

    val ratioLabel: String
        get() = if (isUnlimited) "Ilimitado" else "${currentUsers.coerceAtLeast(0)}/$maximumUsers"

    val remainingLabel: String
        get() = if (isUnlimited) "Ilimitadas" else remainingUsers.coerceAtLeast(0).toString()
}

/**
 * Single source of truth for institutional user-creation limits and role authorization.
 * Mirrors `firestore.rules` (`userCreationQuotas` + `invites`) and `backend-functions/index.js`.
 */
object UserCreationQuotaPolicy {
    const val UNLIMITED_MAX = -1
    const val STANDARD_CREATOR_LIMIT = 3

    fun maxUsersFor(role: UserRole): Int = when (role) {
        UserRole.SUPER_ADMIN, UserRole.ADMIN -> UNLIMITED_MAX
        UserRole.TEACHER, UserRole.STUDENT, UserRole.PARENT -> STANDARD_CREATOR_LIMIT
        UserRole.GUEST -> 0
    }

    fun isUnlimited(role: UserRole): Boolean = maxUsersFor(role) == UNLIMITED_MAX

    fun isLimitedCreator(role: UserRole): Boolean = maxUsersFor(role) == STANDARD_CREATOR_LIMIT

    fun allowedTargetRoles(
        creatorRole: UserRole,
        parentPortalEnabled: Boolean
    ): List<UserRole> = when (creatorRole) {
        UserRole.SUPER_ADMIN -> listOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.PARENT, UserRole.ADMIN)
        UserRole.ADMIN -> listOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.PARENT)
        UserRole.TEACHER, UserRole.STUDENT -> buildList {
            add(UserRole.STUDENT)
            if (parentPortalEnabled) add(UserRole.PARENT)
        }
        UserRole.PARENT -> if (parentPortalEnabled) {
            listOf(UserRole.STUDENT, UserRole.PARENT)
        } else {
            emptyList()
        }
        UserRole.GUEST -> emptyList()
    }

    fun canCreateRole(
        creatorRole: UserRole,
        targetRole: UserRole,
        parentPortalEnabled: Boolean
    ): Boolean = targetRole in allowedTargetRoles(creatorRole, parentPortalEnabled)

    fun buildSummary(
        creatorUid: String,
        creatorRole: UserRole,
        currentUsers: Int,
        parentPortalEnabled: Boolean
    ): UserCreationQuotaSummary {
        val max = maxUsersFor(creatorRole)
        val allowed = allowedTargetRoles(creatorRole, parentPortalEnabled)
        val safeCurrent = currentUsers.coerceAtLeast(0)
        return when {
            max == UNLIMITED_MAX -> UserCreationQuotaSummary(
                creatorUid = creatorUid,
                creatorRole = creatorRole,
                maximumUsers = UNLIMITED_MAX,
                currentUsers = safeCurrent,
                remainingUsers = UNLIMITED_MAX,
                allowedTargetRoles = allowed,
                canCreateMore = allowed.isNotEmpty(),
                limitReason = null
            )
            max == 0 -> UserCreationQuotaSummary(
                creatorUid = creatorUid,
                creatorRole = creatorRole,
                maximumUsers = 0,
                currentUsers = 0,
                remainingUsers = 0,
                allowedTargetRoles = emptyList(),
                canCreateMore = false,
                limitReason = "Tu cuenta no tiene permisos para crear usuarios."
            )
            creatorRole == UserRole.PARENT && !parentPortalEnabled -> UserCreationQuotaSummary(
                creatorUid = creatorUid,
                creatorRole = creatorRole,
                maximumUsers = max,
                currentUsers = safeCurrent.coerceAtMost(max),
                remainingUsers = (max - safeCurrent).coerceAtLeast(0),
                allowedTargetRoles = emptyList(),
                canCreateMore = false,
                limitReason = "El portal de padres/apoderados está deshabilitado actualmente por administración."
            )
            safeCurrent >= max -> UserCreationQuotaSummary(
                creatorUid = creatorUid,
                creatorRole = creatorRole,
                maximumUsers = max,
                currentUsers = max,
                remainingUsers = 0,
                allowedTargetRoles = allowed,
                canCreateMore = false,
                limitReason = "Alcanzaste el límite global de $max/$max usuarios creados para tu cuenta."
            )
            else -> UserCreationQuotaSummary(
                creatorUid = creatorUid,
                creatorRole = creatorRole,
                maximumUsers = max,
                currentUsers = safeCurrent,
                remainingUsers = max - safeCurrent,
                allowedTargetRoles = allowed,
                canCreateMore = allowed.isNotEmpty(),
                limitReason = null
            )
        }
    }

    /**
     * Checks whether transitioning an invite's status changes the reserved slot count:
     * - New PENDING invite: +1
     * - PENDING -> CLAIMED: 0 (reuses reserved slot, never double-counts)
     * - PENDING -> REVOKED: -1 (releases reserved slot)
     * - Any other transition: 0
     */
    fun slotDeltaForTransition(previousStatus: String?, nextStatus: String): Int {
        val prev = previousStatus?.trim()?.uppercase()
        val next = nextStatus.trim().uppercase()
        return when {
            prev == null && next == "PENDING" -> 1
            prev == "PENDING" && next == "CLAIMED" -> 0
            prev == "PENDING" && next == "REVOKED" -> -1
            else -> 0
        }
    }
}
