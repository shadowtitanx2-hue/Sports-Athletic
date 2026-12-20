package com.example

import com.example.model.UserRole
import com.example.security.UserCreationQuotaPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserCreationQuotaTest {

    @Test
    fun creationLimitMatrix_matchesInstitutionalSpec() {
        assertEquals(UserCreationQuotaPolicy.UNLIMITED_MAX, UserCreationQuotaPolicy.maxUsersFor(UserRole.SUPER_ADMIN))
        assertEquals(UserCreationQuotaPolicy.UNLIMITED_MAX, UserCreationQuotaPolicy.maxUsersFor(UserRole.ADMIN))
        assertEquals(3, UserCreationQuotaPolicy.maxUsersFor(UserRole.TEACHER))
        assertEquals(3, UserCreationQuotaPolicy.maxUsersFor(UserRole.STUDENT))
        assertEquals(3, UserCreationQuotaPolicy.maxUsersFor(UserRole.PARENT))
        assertEquals(0, UserCreationQuotaPolicy.maxUsersFor(UserRole.GUEST))

        assertTrue(UserCreationQuotaPolicy.isUnlimited(UserRole.SUPER_ADMIN))
        assertTrue(UserCreationQuotaPolicy.isUnlimited(UserRole.ADMIN))
        assertFalse(UserCreationQuotaPolicy.isUnlimited(UserRole.TEACHER))
        assertTrue(UserCreationQuotaPolicy.isLimitedCreator(UserRole.TEACHER))
        assertTrue(UserCreationQuotaPolicy.isLimitedCreator(UserRole.STUDENT))
        assertTrue(UserCreationQuotaPolicy.isLimitedCreator(UserRole.PARENT))
        assertFalse(UserCreationQuotaPolicy.isLimitedCreator(UserRole.GUEST))
    }

    @Test
    fun roleAuthorizationMatrix_enforcesParentPortalFlagAndPreventsEscalation() {
        // SUPER_ADMIN can create ADMIN/TEACHER/STUDENT/PARENT, never second SUPER_ADMIN
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.ADMIN, true))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.TEACHER, true))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.STUDENT, true))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.PARENT, true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.SUPER_ADMIN, UserRole.SUPER_ADMIN, true))

        // ADMIN cannot create ADMIN or SUPER_ADMIN
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.ADMIN, true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.SUPER_ADMIN, true))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.TEACHER, true))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.STUDENT, true))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.ADMIN, UserRole.PARENT, true))

        // TEACHER & STUDENT: STUDENT always, PARENT only when portal enabled, never ADMIN/SUPER_ADMIN/TEACHER
        listOf(UserRole.TEACHER, UserRole.STUDENT).forEach { role ->
            assertTrue(UserCreationQuotaPolicy.canCreateRole(role, UserRole.STUDENT, false))
            assertFalse(UserCreationQuotaPolicy.canCreateRole(role, UserRole.PARENT, false))
            assertTrue(UserCreationQuotaPolicy.canCreateRole(role, UserRole.PARENT, true))
            assertFalse(UserCreationQuotaPolicy.canCreateRole(role, UserRole.TEACHER, true))
            assertFalse(UserCreationQuotaPolicy.canCreateRole(role, UserRole.ADMIN, true))
            assertFalse(UserCreationQuotaPolicy.canCreateRole(role, UserRole.SUPER_ADMIN, true))
        }

        // PARENT: only when portal enabled, and only STUDENT/PARENT
        assertTrue(UserCreationQuotaPolicy.allowedTargetRoles(UserRole.PARENT, false).isEmpty())
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.STUDENT, true))
        assertTrue(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.PARENT, true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.TEACHER, true))
        assertFalse(UserCreationQuotaPolicy.canCreateRole(UserRole.PARENT, UserRole.ADMIN, true))

        // GUEST cannot create anything
        assertTrue(UserCreationQuotaPolicy.allowedTargetRoles(UserRole.GUEST, true).isEmpty())
    }

    @Test
    fun buildSummary_tracksRemainingUsersAndBlocksAtThree() {
        val admin = UserCreationQuotaPolicy.buildSummary("adm1", UserRole.ADMIN, currentUsers = 25, parentPortalEnabled = true)
        assertTrue(admin.isUnlimited)
        assertTrue(admin.canCreateMore)
        assertEquals("Ilimitado", admin.ratioLabel)
        assertEquals("Ilimitadas", admin.remainingLabel)
        assertNull(admin.limitReason)

        val teacher0 = UserCreationQuotaPolicy.buildSummary("t1", UserRole.TEACHER, currentUsers = 0, parentPortalEnabled = true)
        assertEquals("0/3", teacher0.ratioLabel)
        assertEquals(3, teacher0.remainingUsers)
        assertTrue(teacher0.canCreateMore)

        val teacher2 = UserCreationQuotaPolicy.buildSummary("t1", UserRole.TEACHER, currentUsers = 2, parentPortalEnabled = true)
        assertEquals("2/3", teacher2.ratioLabel)
        assertEquals(1, teacher2.remainingUsers)
        assertTrue(teacher2.canCreateMore)

        val teacher3 = UserCreationQuotaPolicy.buildSummary("t1", UserRole.TEACHER, currentUsers = 3, parentPortalEnabled = true)
        assertEquals("3/3", teacher3.ratioLabel)
        assertEquals(0, teacher3.remainingUsers)
        assertFalse(teacher3.canCreateMore)
        assertNotNull(teacher3.limitReason)

        val parentOff = UserCreationQuotaPolicy.buildSummary("p1", UserRole.PARENT, currentUsers = 0, parentPortalEnabled = false)
        assertFalse(parentOff.canCreateMore)
        assertNotNull(parentOff.limitReason)
        assertTrue(parentOff.allowedTargetRoles.isEmpty())

        val parentOn = UserCreationQuotaPolicy.buildSummary("p1", UserRole.PARENT, currentUsers = 1, parentPortalEnabled = true)
        assertTrue(parentOn.canCreateMore)
        assertEquals(2, parentOn.remainingUsers)
    }

    @Test
    fun slotDeltaForTransition_preventsDoubleCountAndAllowsSingleRelease() {
        assertEquals(1, UserCreationQuotaPolicy.slotDeltaForTransition(null, "PENDING"))
        assertEquals(0, UserCreationQuotaPolicy.slotDeltaForTransition("PENDING", "CLAIMED"))
        assertEquals(-1, UserCreationQuotaPolicy.slotDeltaForTransition("PENDING", "REVOKED"))
        assertEquals(0, UserCreationQuotaPolicy.slotDeltaForTransition("REVOKED", "REVOKED"))
        assertEquals(0, UserCreationQuotaPolicy.slotDeltaForTransition("CLAIMED", "REVOKED"))
        assertEquals(0, UserCreationQuotaPolicy.slotDeltaForTransition("PENDING", "PENDING"))
    }
}
