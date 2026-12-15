package com.example

import com.example.data.ScheduleConflictDetector
import com.example.model.AcademySettings
import com.example.model.AccountStatus
import com.example.model.ClassSession
import com.example.model.ScheduleTemplate
import com.example.model.SessionStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.model.PublicCatalog
import com.example.security.AuthSecurityHelpers
import com.example.security.CryptoAccessGenerator
import com.example.security.PortalDestination
import com.example.ui.publicsite.PublicMotionSpec
import com.example.util.LimaTime
import com.example.util.MaintenancePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsCoreUnitTest {

    @Test
    fun `cryptographic generator enforces minimum 20 chars and all character classes`() {
        val c1 = CryptoAccessGenerator.generateSecureCode(12) // clamped to 20
        val c2 = CryptoAccessGenerator.generateSecureCode(22)

        assertEquals(20, c1.length)
        assertEquals(22, c2.length)
        assertNotEquals(c1, c2)
        assertTrue(c2.any { it.isUpperCase() })
        assertTrue(c2.any { it.isLowerCase() })
        assertTrue(c2.any { it.isDigit() })
        assertTrue(c2.any { !it.isLetterOrDigit() })

        val hash1 = CryptoAccessGenerator.sha256Hex(c1)
        val hash2 = CryptoAccessGenerator.sha256Hex(c2)
        assertEquals(64, hash1.length)
        assertNotEquals(hash1, hash2)
    }

    @Test
    fun `schedule conflict detector identifies coach facility and group overlaps`() {
        val existingTemplate = ScheduleTemplate(
            id = "tpl_1",
            groupId = "grp_cadetes",
            groupName = "Cadetes",
            coachUid = "coach_1",
            coachName = "Carlos",
            facilityId = "fac_1",
            facilityName = "Coliseo Juan Fanning",
            dayOfWeek = 1L,
            startMinutes = 1080L, // 6:00 p. m.
            endMinutes = 1140L,   // 7:00 p. m.
            status = "ACTIVE"
        )

        val conflicts = ScheduleConflictDetector.findTemplateConflicts(
            dayOfWeek = 1,
            startMinutes = 1110, // 6:30 p. m. (overlaps)
            endMinutes = 1170,
            coachUid = "coach_1",
            facilityId = "fac_1",
            groupId = "grp_cadetes",
            existingTemplates = listOf(existingTemplate)
        )
        assertEquals(3, conflicts.size)

        val nonOverlapping = ScheduleConflictDetector.findTemplateConflicts(
            dayOfWeek = 1,
            startMinutes = 1140, // 7:00 p. m. (adjacent, non-overlapping)
            endMinutes = 1200,
            coachUid = "coach_1",
            facilityId = "fac_1",
            groupId = "grp_cadetes",
            existingTemplates = listOf(existingTemplate)
        )
        assertTrue(nonOverlapping.isEmpty())
    }

    @Test
    fun `cancelled sessions do not block rescheduling in session conflict detector`() {
        val cancelled = ClassSession(
            id = "sess_cancelled",
            sessionDate = "2026-12-16",
            startMinutes = 1080L,
            endMinutes = 1140L,
            coachUid = "coach_1",
            facilityId = "fac_1",
            groupId = "grp_infantiles",
            status = SessionStatus.CANCELLED.name
        )
        val conflicts = ScheduleConflictDetector.findSessionConflicts(
            sessionDate = "2026-12-16",
            startMinutes = 1080,
            endMinutes = 1140,
            coachUid = "coach_1",
            facilityId = "fac_1",
            groupId = "grp_infantiles",
            existingSessions = listOf(cancelled)
        )
        assertTrue(conflicts.isEmpty())
    }

    @Test
    fun `lima time formats 12h clock correctly`() {
        assertEquals("6:00 p. m. – 7:00 p. m.", LimaTime.formatRange12h(1080, 1140))
        assertEquals("9:30 a. m.", LimaTime.formatMinutes12h(570))
        assertEquals(3, LimaTime.dayOfWeekIso("2026-12-16")) // Wednesday
    }

    @Test
    fun `super admin role privileges, protection flag, and display name fallback behave securely`() {
        assertTrue(UserRole.SUPER_ADMIN.isAdminAccess)
        assertTrue(UserRole.SUPER_ADMIN.isSuperAdmin)
        assertTrue(UserRole.ADMIN.isAdminAccess)
        assertFalse(UserRole.ADMIN.isSuperAdmin)
        assertFalse(UserRole.TEACHER.isAdminAccess)

        val principal = UserAccount(
            userId = "uid_super",
            email = "eltails9000@gmail.com",
            role = UserRole.SUPER_ADMIN.name,
            status = AccountStatus.ACTIVE.name
        )
        assertTrue(principal.isSuperAdminAccount)
        assertEquals("Administrador principal", principal.fullName)
        assertFalse(principal.isPendingActivation)

        val pendingTeacher = UserAccount(
            userId = "uid_teacher",
            email = "prof@sportsathletic.pe",
            nombres = "Carlos",
            apellidos = "Díaz",
            role = UserRole.TEACHER.name,
            status = AccountStatus.SUSPENDED.name,
            activationStatus = "PENDING_ACTIVATION",
            mustResetAccessCode = true
        )
        assertFalse(pendingTeacher.isSuperAdminAccount)
        assertTrue(pendingTeacher.isPendingActivation)
        assertEquals(AccountStatus.SUSPENDED, pendingTeacher.parsedStatus)
    }

    @Test
    fun `public motion spec honors reduced motion and verified catalog stays intact`() {
        assertEquals(560, PublicMotionSpec.resolveDuration(560, reducedMotion = false))
        assertEquals(180, PublicMotionSpec.resolveDelay(180, reducedMotion = false))
        assertEquals(24f, PublicMotionSpec.resolveTranslationPx(24f, reducedMotion = false))
        assertEquals(0.86f, PublicMotionSpec.resolveScale(0.86f, reducedMotion = false))

        assertEquals(80, PublicMotionSpec.resolveDuration(560, reducedMotion = true))
        assertEquals(0, PublicMotionSpec.resolveDelay(180, reducedMotion = true))
        assertEquals(0f, PublicMotionSpec.resolveTranslationPx(24f, reducedMotion = true))
        assertEquals(1f, PublicMotionSpec.resolveScale(0.86f, reducedMotion = true))

        assertEquals(5, PublicCatalog.categories.size)
        assertEquals(4, PublicCatalog.sponsors.size)
        assertEquals(9, PublicCatalog.galleryPhotos.size)
        assertEquals("934 349 867", PublicCatalog.WHATSAPP_NUMBER_DISPLAY)
    }

    @Test
    fun `email hint validation accepts blank or valid email and rejects malformed inputs`() {
        assertNull(AuthSecurityHelpers.validateOptionalEmailHint(""))
        assertNull(AuthSecurityHelpers.validateOptionalEmailHint("   "))
        assertNull(AuthSecurityHelpers.validateOptionalEmailHint("jugador@sportsathletic.pe"))
        assertNotNull(AuthSecurityHelpers.validateOptionalEmailHint("correo-invalido"))
        assertNotNull(AuthSecurityHelpers.validateOptionalEmailHint("sin_dominio@"))

        assertNotNull(AuthSecurityHelpers.validateRequiredEmail(""))
        assertNotNull(AuthSecurityHelpers.validateRequiredEmail("abc@bad"))
        assertNull(AuthSecurityHelpers.validateRequiredEmail("eltails9000@gmail.com"))
    }

    @Test
    fun `role based destination routing blocks disabled accounts and routes active roles accurately`() {
        val superAdmin = UserAccount(userId = "u1", email = "eltails9000@gmail.com", role = UserRole.SUPER_ADMIN.name, status = AccountStatus.ACTIVE.name)
        val admin = UserAccount(userId = "u2", email = "admin@club.pe", role = UserRole.ADMIN.name, status = AccountStatus.ACTIVE.name)
        val teacher = UserAccount(userId = "u3", email = "prof@club.pe", role = UserRole.TEACHER.name, status = AccountStatus.ACTIVE.name)
        val student = UserAccount(userId = "u4", email = "alumno@club.pe", role = UserRole.STUDENT.name, status = AccountStatus.ACTIVE.name)
        val guest = UserAccount(userId = "u5", email = "nuevo@club.pe", role = UserRole.GUEST.name, status = AccountStatus.ACTIVE.name)

        assertEquals(PortalDestination.SUPER_ADMIN_DASHBOARD, AuthSecurityHelpers.resolveAuthorizedDestination(superAdmin))
        assertEquals(PortalDestination.ADMIN_DASHBOARD, AuthSecurityHelpers.resolveAuthorizedDestination(admin))
        assertEquals(PortalDestination.TEACHER_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(teacher))
        assertEquals(PortalDestination.STUDENT_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(student))
        assertEquals(PortalDestination.GUEST_ENROLLMENT_PORTAL, AuthSecurityHelpers.resolveAuthorizedDestination(guest, tokenRoleClaim = null))

        // Disabled / suspended accounts are blocked even if role is ADMIN or TEACHER
        val inactiveAdmin = admin.copy(status = AccountStatus.INACTIVE.name)
        val suspendedTeacher = teacher.copy(status = AccountStatus.SUSPENDED.name)
        assertEquals(PortalDestination.BLOCKED_INACTIVE, AuthSecurityHelpers.resolveAuthorizedDestination(inactiveAdmin, tokenRoleClaim = UserRole.ADMIN.name))
        assertEquals(PortalDestination.BLOCKED_SUSPENDED, AuthSecurityHelpers.resolveAuthorizedDestination(suspendedTeacher))

        // Unverified email accounts must never reach SUPER_ADMIN, ADMIN, TEACHER, or STUDENT portals
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(superAdmin, tokenRoleClaim = UserRole.SUPER_ADMIN.name, emailVerified = false)
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(admin, tokenRoleClaim = UserRole.ADMIN.name, emailVerified = false)
        )
        assertEquals(
            PortalDestination.GUEST_ENROLLMENT_PORTAL,
            AuthSecurityHelpers.resolveAuthorizedDestination(teacher, emailVerified = false)
        )
    }

    @Test
    fun `admin access code validation and deterministic doc ids work securely`() {
        assertNull(AuthSecurityHelpers.validateOptionalAccessCode(""))
        assertNotNull(AuthSecurityHelpers.validateOptionalAccessCode("short"))
        assertNull(AuthSecurityHelpers.validateOptionalAccessCode("AdminClave2026!"))

        assertNotNull(AuthSecurityHelpers.validateNewAccessCode("1234567", "1234567"))
        assertNotNull(AuthSecurityHelpers.validateNewAccessCode("AdminClave2026!", "OtroCodigo2026!"))
        assertNull(AuthSecurityHelpers.validateNewAccessCode("AdminClave2026!", "AdminClave2026!"))

        assertEquals("principal_super_admin", AuthSecurityHelpers.adminAccessCodeDocId("  ELTAILS9000@GMAIL.COM "))
        val secondaryDocId = AuthSecurityHelpers.adminAccessCodeDocId("shadowtitanx2@gmail.com")
        assertTrue(secondaryDocId.startsWith("admin_"))
        assertEquals(secondaryDocId, AuthSecurityHelpers.adminAccessCodeDocId("SHADOWTITANX2@gmail.com"))

        val storedHash = CryptoAccessGenerator.sha256Hex("AdminClave2026!")
        assertEquals(storedHash, CryptoAccessGenerator.sha256Hex("AdminClave2026!"))
        assertNotEquals(storedHash, CryptoAccessGenerator.sha256Hex("WrongCode2026!"))
    }

    @Test
    fun `maintenance policy blocks non-admin users and allows admins through`() {
        assertFalse(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = false, role = null))
        assertFalse(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = false, role = UserRole.STUDENT))
        assertFalse(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = false, role = UserRole.ADMIN))

        // While maintenance is active, visitors, guests, students and teachers must see maintenance screen
        assertTrue(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = true, role = null))
        assertTrue(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = true, role = UserRole.GUEST))
        assertTrue(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = true, role = UserRole.STUDENT))
        assertTrue(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = true, role = UserRole.TEACHER))

        // Authorized admins and super-admin continue to access Admin Panel
        assertFalse(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = true, role = UserRole.ADMIN))
        assertFalse(MaintenancePolicy.shouldShowMaintenance(maintenanceEnabled = true, role = UserRole.SUPER_ADMIN))
    }

    @Test
    fun `whatsapp enrollment config never generates fake links and properly encodes configured numbers`() {
        val emptySettings = AcademySettings()
        val unconfigured = MaintenancePolicy.evaluateWhatsAppConfig(emptySettings)
        assertFalse(unconfigured.isConfigured)
        assertNull(unconfigured.uriString)
        assertEquals("", unconfigured.normalizedDigits)

        val invalidShort = MaintenancePolicy.evaluateWhatsAppConfig(emptySettings.copy(whatsappNumber = "12345"))
        assertFalse(invalidShort.isConfigured)
        assertNull(invalidShort.uriString)

        // 9-digit Peruvian mobile number auto-prefixes 51 and uses default message when blank
        val peruMobile = MaintenancePolicy.evaluateWhatsAppConfig(emptySettings.copy(whatsappNumber = "934 349 867"))
        assertTrue(peruMobile.isConfigured)
        assertEquals("51934349867", peruMobile.normalizedDigits)
        val peruUri = peruMobile.uriString
        assertNotNull(peruUri)
        assertTrue(peruUri!!.startsWith("https://wa.me/51934349867?text="))
        assertTrue(peruUri.contains("SPORTS%20ATHLETIC%20LAMBAYEQUE"))

        // Explicit country code + custom message URL encoding
        val intl = MaintenancePolicy.buildWhatsAppEnrollmentUri("+51 987-654-321", "Hola academia, quiero info")
        assertEquals("https://wa.me/51987654321?text=Hola%20academia%2C%20quiero%20info", intl)
    }

    @Test
    fun `pagination helper slices lists accurately and clamps out-of-range pages`() {
        val empty = MaintenancePolicy.paginate(emptyList<String>(), requestedPage = 3, pageSize = 8)
        assertEquals(0, empty.totalItems)
        assertEquals(1, empty.totalPages)
        assertEquals(0, empty.currentPage)
        assertTrue(empty.items.isEmpty())

        val items = (1..19).map { "Item $it" }
        val page0 = MaintenancePolicy.paginate(items, requestedPage = 0, pageSize = 8)
        assertEquals(3, page0.totalPages)
        assertEquals(1, page0.startIndex)
        assertEquals(8, page0.endIndex)
        assertEquals(8, page0.items.size)

        val lastPageClamped = MaintenancePolicy.paginate(items, requestedPage = 99, pageSize = 8)
        assertEquals(2, lastPageClamped.currentPage)
        assertEquals(17, lastPageClamped.startIndex)
        assertEquals(19, lastPageClamped.endIndex)
        assertEquals(listOf("Item 17", "Item 18", "Item 19"), lastPageClamped.items)
    }
}
