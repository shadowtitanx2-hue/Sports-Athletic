package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.AccountStatus
import com.example.model.Announcement
import com.example.model.TargetAudience
import com.example.model.TrainingGroup
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanApprovalStatus
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.notifications.FcmNotificationManager
import com.example.security.FeatureFlags
import com.example.util.TrainingPlannerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlatformExpansionPart7RegressionTest {

    @Test
    fun `sensitive feature flags remain disabled by default even when remote flags are true`() {
        assertFalse(FeatureFlags.PARENT_PORTAL_ENABLED)
        assertFalse(FeatureFlags.IZIPAY_LIVE_ENABLED)
        assertFalse(FeatureFlags.AI_VIDEO_ANALYSIS_ENABLED)
        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = false))
        assertFalse(FeatureFlags.isParentPortalEffectivelyEnabled(remoteSettingEnabled = true))
        assertFalse(FeatureFlags.isIzipayLiveEffectivelyEnabled(backendEnabled = true))
        assertFalse(FeatureFlags.isAiVideoAnalysisEffectivelyEnabled(backendConfigured = true))
    }

    @Test
    fun `student effective groupId resolves from group roster when user profile groupId is blank`() {
        val student = UserAccount(
            id = "stu_1",
            userId = "stu_1",
            nombres = "Mateo",
            apellidos = "Salas",
            role = UserRole.STUDENT.name,
            status = AccountStatus.ACTIVE.name,
            groupId = ""
        )
        val groups = listOf(
            TrainingGroup(id = "grp_a", name = "Cadetes A", studentUids = listOf("other_stu")),
            TrainingGroup(id = "grp_b", name = "Cadetes B", studentUids = listOf("stu_1", "stu_2"))
        )
        val resolved = student.groupId.trim().ifBlank {
            groups.firstOrNull { student.userId in it.studentUids }?.id.orEmpty().trim()
        }
        assertEquals("grp_b", resolved)

        val ann = Announcement(
            id = "ann_grp_b",
            title = "Cambio de horario",
            body = "Entrenamos 6pm",
            targetAudience = TargetAudience.GROUP.name,
            targetGroupId = "grp_b",
            publishStatus = "PUBLISHED",
            active = true
        )
        assertEquals(ann.targetGroupId, resolved)
    }

    @Test
    fun `active coach selector includes active teacher and admin accounts while excluding inactive or student accounts`() {
        val accounts = listOf(
            UserAccount(userId = "u_t_act", role = UserRole.TEACHER.name, status = AccountStatus.ACTIVE.name),
            UserAccount(userId = "u_t_sus", role = UserRole.TEACHER.name, status = AccountStatus.SUSPENDED.name),
            UserAccount(userId = "u_a_act", role = UserRole.ADMIN.name, status = AccountStatus.ACTIVE.name),
            UserAccount(userId = "u_s_act", role = UserRole.SUPER_ADMIN.name, status = AccountStatus.ACTIVE.name),
            UserAccount(userId = "u_st", role = UserRole.STUDENT.name, status = AccountStatus.ACTIVE.name)
        )
        val coaches = accounts.filter {
            it.parsedStatus == AccountStatus.ACTIVE &&
                (it.parsedRole == UserRole.TEACHER || it.parsedRole.isAdminAccess)
        }.map { it.userId }
        assertEquals(listOf("u_t_act", "u_a_act", "u_s_act"), coaches)
    }

    @Test
    fun `training plan defaults mark non-template approved plans safe for student visibility while drafts stay hidden`() {
        val activePlan = TrainingPlan(
            id = "tp_1",
            groupId = "grp_1",
            title = "Táctica defensiva",
            objective = "Press alto",
            status = "ACTIVE",
            isTemplate = false,
            approvalStatus = TrainingPlanApprovalStatus.APPROVED.name
        )
        val pendingPlan = activePlan.copy(
            id = "tp_2",
            approvalStatus = TrainingPlanApprovalStatus.PENDING_REVIEW.name
        )
        val templatePlan = activePlan.copy(
            id = "tp_3",
            isTemplate = true
        )
        assertTrue(TrainingPlannerEngine.canStudentViewPlan("grp_1", activePlan))
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("grp_1", pendingPlan))
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("grp_1", templatePlan))
        assertFalse(TrainingPlannerEngine.canStudentViewPlan("", activePlan))
    }

    @Test
    fun `fcm showNotification returns safely without throwing when POST_NOTIFICATIONS is not granted`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FcmNotificationManager.showNotification(
            context = context,
            title = "Prueba",
            body = "Mensaje de prueba",
            category = "SPORTS",
            targetTab = "agenda",
            entityId = "evt_1",
            targetUid = "stu_1",
            isSensitiveFee = false
        )
    }
}
