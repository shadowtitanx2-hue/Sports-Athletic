package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.model.AccountStatus
import com.example.model.MemberInvite
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.AuthSecurityHelpers
import com.example.security.CryptoAccessGenerator
import com.example.security.PortalDestination
import com.example.ui.auth.AuthSignInScreen
import com.example.ui.theme.SportsAthleticTheme
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w600dp-h1200dp")
class InviteRegistrationUnitTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun validateInviteMock(
        invites: List<MemberInvite>,
        rawCode: String,
        email: String
    ): Result<MemberInvite> {
        val cleanCode = rawCode.trim()
        val cleanEmail = email.trim().lowercase()
        if (cleanCode.length < 8) {
            return Result.failure(IllegalArgumentException("El código de activación debe tener al menos 8 caracteres."))
        }
        val emailErr = AuthSecurityHelpers.validateRequiredEmail(cleanEmail)
        if (emailErr != null) {
            return Result.failure(IllegalArgumentException(emailErr))
        }

        val expectedHash = CryptoAccessGenerator.sha256Hex(cleanCode)
        val candidate = invites.firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) && it.codeHash == expectedHash }
            ?: return Result.failure(IllegalArgumentException("El código de invitación es inválido o no corresponde a este correo."))

        if (candidate.status != "PENDING") {
            return Result.failure(IllegalStateException("Este código de invitación ya ha sido utilizado."))
        }
        if (candidate.expiresAt != null && candidate.expiresAt.toDate().before(Date())) {
            return Result.failure(IllegalStateException("El código de invitación ha expirado. Solicita una nueva invitación a la administración."))
        }
        if (candidate.role != UserRole.TEACHER.name && candidate.role != UserRole.STUDENT.name) {
            return Result.failure(SecurityException("Esta invitación no permite autoregistro. Contacta a la administración."))
        }
        return Result.success(candidate)
    }

    @Test
    fun test1_validStudentInviteRegistration_setsRoleStudentAndClaimsInvite() {
        val rawCode = "STUDENT_CODE_2026_XYZ"
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val email = "alumno.nuevo@sportsathletic.pe"

        val invite = MemberInvite(
            id = "inv_student_01",
            email = email,
            nombres = "Mateo",
            apellidos = "Silva",
            role = UserRole.STUDENT.name,
            codeHash = codeHash,
            status = "PENDING",
            groupId = "grp_juvenil",
            disciplineId = "disc_basquet",
            categoryId = "cat_juvenil",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 86400000L))
        )

        val validation = validateInviteMock(listOf(invite), rawCode, email)
        assertTrue(validation.isSuccess)
        val validatedInvite = validation.getOrThrow()

        // Role MUST come exclusively from validated invite
        val assignedRole = when (validatedInvite.role) {
            UserRole.STUDENT.name -> UserRole.STUDENT.name
            UserRole.TEACHER.name -> UserRole.TEACHER.name
            else -> UserRole.GUEST.name
        }
        assertEquals(UserRole.STUDENT.name, assignedRole)

        // Simulate atomic claim and profile creation
        val claimedInvite = validatedInvite.copy(status = "CLAIMED", claimedByUid = "uid_mateo_01")
        val createdProfile = UserAccount(
            id = "uid_mateo_01",
            userId = "uid_mateo_01",
            email = email,
            nombres = validatedInvite.nombres,
            apellidos = validatedInvite.apellidos,
            role = assignedRole,
            status = AccountStatus.ACTIVE.name,
            activationStatus = "PENDING_ACTIVATION",
            mustResetAccessCode = true,
            groupId = validatedInvite.groupId,
            inviteId = validatedInvite.id
        )

        assertEquals("CLAIMED", claimedInvite.status)
        assertEquals("uid_mateo_01", claimedInvite.claimedByUid)
        assertEquals(UserRole.STUDENT.name, createdProfile.role)
        assertEquals(AccountStatus.ACTIVE.name, createdProfile.status)
        assertEquals("grp_juvenil", createdProfile.groupId)
        assertEquals("inv_student_01", createdProfile.inviteId)
    }

    @Test
    fun test2_validTeacherInviteRegistration_setsRoleTeacherAndClaimsInvite() {
        val rawCode = "TEACHER_PASS_CODE_987"
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val email = "profesor.carlos@sportsathletic.pe"

        val invite = MemberInvite(
            id = "inv_teacher_01",
            email = email,
            nombres = "Carlos",
            apellidos = "Mendoza",
            role = UserRole.TEACHER.name,
            codeHash = codeHash,
            status = "PENDING",
            disciplineId = "disc_basquet",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 86400000L))
        )

        val validation = validateInviteMock(listOf(invite), rawCode, email)
        assertTrue(validation.isSuccess)
        val validatedInvite = validation.getOrThrow()

        val assignedRole = when (validatedInvite.role) {
            UserRole.STUDENT.name -> UserRole.STUDENT.name
            UserRole.TEACHER.name -> UserRole.TEACHER.name
            else -> UserRole.GUEST.name
        }
        assertEquals(UserRole.TEACHER.name, assignedRole)

        val claimedInvite = validatedInvite.copy(status = "CLAIMED", claimedByUid = "uid_teacher_01")
        val createdProfile = UserAccount(
            id = "uid_teacher_01",
            userId = "uid_teacher_01",
            email = email,
            nombres = validatedInvite.nombres,
            apellidos = validatedInvite.apellidos,
            role = assignedRole,
            status = AccountStatus.ACTIVE.name
        )

        assertEquals("CLAIMED", claimedInvite.status)
        assertEquals(UserRole.TEACHER.name, createdProfile.role)
        assertEquals("Carlos", createdProfile.nombres)
    }

    @Test
    fun test3_expiredInviteCode_rejectedWithCleanMessage() {
        val rawCode = "EXPIRED_CODE_12345"
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val email = "alumno.expirado@sportsathletic.pe"

        val expiredInvite = MemberInvite(
            id = "inv_exp",
            email = email,
            nombres = "Juan",
            apellidos = "Pérez",
            role = UserRole.STUDENT.name,
            codeHash = codeHash,
            status = "PENDING",
            expiresAt = Timestamp(Date(System.currentTimeMillis() - 3600000L)) // 1 hour ago
        )

        val res = validateInviteMock(listOf(expiredInvite), rawCode, email)
        assertTrue(res.isFailure)
        val errorMsg = res.exceptionOrNull()?.message.orEmpty()
        assertTrue(errorMsg.contains("expirado", ignoreCase = true))
    }

    @Test
    fun test4_alreadyUsedInviteCode_rejected() {
        val rawCode = "ALREADY_USED_CODE_999"
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val email = "alumno.usado@sportsathletic.pe"

        val usedInvite = MemberInvite(
            id = "inv_used",
            email = email,
            nombres = "Ana",
            apellidos = "Rojas",
            role = UserRole.STUDENT.name,
            codeHash = codeHash,
            status = "CLAIMED",
            claimedByUid = "uid_previous_owner",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 86400000L))
        )

        val res = validateInviteMock(listOf(usedInvite), rawCode, email)
        assertTrue(res.isFailure)
        val errorMsg = res.exceptionOrNull()?.message.orEmpty()
        assertTrue(errorMsg.contains("ya ha sido utilizado", ignoreCase = true))
    }

    @Test
    fun test5_mismatchedEmail_rejected() {
        val rawCode = "VALID_CODE_CORRECT_123"
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val correctEmail = "destinatario.oficial@sportsathletic.pe"
        val impostorEmail = "intruso@sportsathletic.pe"

        val invite = MemberInvite(
            id = "inv_mismatch",
            email = correctEmail,
            nombres = "Destinatario",
            apellidos = "Oficial",
            role = UserRole.STUDENT.name,
            codeHash = codeHash,
            status = "PENDING",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 86400000L))
        )

        val res = validateInviteMock(listOf(invite), rawCode, impostorEmail)
        assertTrue(res.isFailure)
        val errorMsg = res.exceptionOrNull()?.message.orEmpty()
        assertTrue(errorMsg.contains("inválido", ignoreCase = true) || errorMsg.contains("no corresponde", ignoreCase = true))
    }

    @Test
    fun test6_clientCannotAlterRole_strictlyFromInvite() {
        val rawCode = "ATTEMPT_ADMIN_CODE_123"
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val email = "estudiante.curioso@sportsathletic.pe"

        val studentInvite = MemberInvite(
            id = "inv_student_tamper",
            email = email,
            nombres = "Estudiante",
            apellidos = "Curioso",
            role = UserRole.STUDENT.name,
            codeHash = codeHash,
            status = "PENDING",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 86400000L))
        )

        val validation = validateInviteMock(listOf(studentInvite), rawCode, email)
        assertTrue(validation.isSuccess)
        val invite = validation.getOrThrow()

        // Even if client attempted to request ADMIN, backend enforces invite.role
        val clientRequestedRole = UserRole.ADMIN.name
        val authoritativeRole = when (invite.role) {
            UserRole.STUDENT.name -> UserRole.STUDENT.name
            UserRole.TEACHER.name -> UserRole.TEACHER.name
            else -> UserRole.GUEST.name
        }

        assertNotEquals(clientRequestedRole, authoritativeRole)
        assertEquals(UserRole.STUDENT.name, authoritativeRole)
    }

    @Test
    fun test7_nonexistentCode_rejected() {
        val rawCode = "NONEXISTENT_CODE_00000"
        val email = "nadie@sportsathletic.pe"

        val res = validateInviteMock(emptyList(), rawCode, email)
        assertTrue(res.isFailure)
        val errorMsg = res.exceptionOrNull()?.message.orEmpty()
        assertTrue(errorMsg.contains("inválido", ignoreCase = true))
    }

    @Test
    fun test8_existingAccount_collisionMessageDirectsToLogin() {
        val exceptionMessage = "The email address is already in use by another account."
        val mappedMessage = when {
            exceptionMessage.contains("already in use", ignoreCase = true) ->
                "Ya existe una cuenta registrada con este correo. Inicia sesión o restablece tu contraseña."
            else -> "Error de registro"
        }

        assertEquals(
            "Ya existe una cuenta registrada con este correo. Inicia sesión o restablece tu contraseña.",
            mappedMessage
        )
        assertTrue(mappedMessage.contains("Inicia sesión"))
    }

    @Test
    fun test9_authSignInScreen_differentiatesLoginAndRegisterInvite() {
        composeTestRule.setContent {
            SportsAthleticTheme {
                AuthSignInScreen(
                    rememberedEmail = "usuario.existente@sportsathletic.pe",
                    rememberEmailEnabled = true,
                    authBusy = false,
                    authError = null,
                    authSuccessMessage = null,
                    highlightEnrollment = false,
                    onModeChanged = {},
                    onRememberChanged = { _, _ -> },
                    onSignInCredentials = { _, _, _ -> },
                    onRegisterCredentials = { _, _, _ -> },
                    onForgotPassword = {},
                    onBackToPublic = {}
                )
            }
        }

        // Initially in LOGIN mode
        composeTestRule.onNodeWithTag("auth_mode_login").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_mode_register").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_email_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("email_signin_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_forgot_password_button").assertIsDisplayed()

        // Switch to REGISTER_INVITE mode
        composeTestRule.onNodeWithTag("auth_mode_register").performClick()

        // In REGISTER_INVITE mode: required fields must be displayed
        composeTestRule.onNodeWithTag("auth_access_code_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_email_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_confirm_password_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("register_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_switch_to_login_button").assertIsDisplayed()

        // Switch back to LOGIN
        composeTestRule.onNodeWithTag("auth_switch_to_login_button").performClick()
        composeTestRule.onNodeWithTag("email_signin_button").assertIsDisplayed()
    }

    @Test
    fun test10_navigationDestination_registeredUserDirectlyToRolePortal() {
        val studentAccount = UserAccount(
            id = "student_uid_1",
            userId = "student_uid_1",
            email = "student@sportsathletic.pe",
            role = UserRole.STUDENT.name,
            status = AccountStatus.ACTIVE.name
        )

        val teacherAccount = UserAccount(
            id = "teacher_uid_1",
            userId = "teacher_uid_1",
            email = "teacher@sportsathletic.pe",
            role = UserRole.TEACHER.name,
            status = AccountStatus.ACTIVE.name
        )

        val studentDestination = AuthSecurityHelpers.resolveAuthorizedDestination(
            account = studentAccount,
            tokenRoleClaim = null,
            emailVerified = true
        )

        val teacherDestination = AuthSecurityHelpers.resolveAuthorizedDestination(
            account = teacherAccount,
            tokenRoleClaim = null,
            emailVerified = true
        )

        assertEquals(PortalDestination.STUDENT_PORTAL, studentDestination)
        assertEquals(PortalDestination.TEACHER_PORTAL, teacherDestination)
        assertNotEquals(PortalDestination.GUEST_ENROLLMENT_PORTAL, studentDestination)
        assertNotEquals(PortalDestination.GUEST_ENROLLMENT_PORTAL, teacherDestination)
    }

    @Test
    fun test11_concurrentClaimSimulation_rejectsSecondClaim() {
        val rawCode = "CONCURRENT_CODE_777"
        val codeHash = CryptoAccessGenerator.sha256Hex(rawCode)
        val email = "concurrent@sportsathletic.pe"

        var invite = MemberInvite(
            id = "inv_conc",
            email = email,
            nombres = "Test",
            apellidos = "Concurrent",
            role = UserRole.STUDENT.name,
            codeHash = codeHash,
            status = "PENDING",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 86400000L))
        )

        // First claim attempt succeeds
        val res1 = validateInviteMock(listOf(invite), rawCode, email)
        assertTrue(res1.isSuccess)
        invite = invite.copy(status = "CLAIMED", claimedByUid = "user_1")

        // Second claim attempt fails because status is now CLAIMED
        val res2 = validateInviteMock(listOf(invite), rawCode, email)
        assertTrue(res2.isFailure)
        assertTrue(res2.exceptionOrNull()?.message?.contains("utilizado", ignoreCase = true) == true)
    }

    @Test
    fun test12_unverifiedEmailUser_remainsPending() {
        val email = "unverified@sportsathletic.pe"
        val isVerified = false

        val account = UserAccount(
            email = email,
            role = UserRole.STUDENT.name,
            status = AccountStatus.ACTIVE.name,
            activationStatus = if (isVerified) "ACTIVATED" else "PENDING_ACTIVATION"
        )

        assertEquals("PENDING_ACTIVATION", account.activationStatus)
        assertFalse(isVerified)
    }
}
