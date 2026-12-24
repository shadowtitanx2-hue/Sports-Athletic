package com.example.data

import android.content.Context
import com.example.model.AttendanceRecord
import com.example.model.ClassSession
import com.example.model.GuardianConsent
import com.example.model.GuardianLink
import com.example.model.GuardianLinkStatus
import com.example.model.IzipayTransaction
import com.example.model.PlayerRankingReport
import com.example.model.SportEvaluation
import com.example.model.SportsTvItem
import com.example.model.StudentAchievement
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TrainingPlan
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.util.GuardianPolicy
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * REST API v1 repository for Phase 4 PARENT/GUARDIAN links, consent records, and strictly scoped
 * read-only queries for a verified linked minor. All authorization & ownership enforced in backend PostgreSQL.
 */
class GuardianRepository(
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeLinksForGuardian(guardianUid: String): Flow<List<GuardianLink>> {
        if (guardianUid.isBlank()) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("guardians") {
            FirestoreRepoHelpers.callApi { apiProvider().getGuardianLinks() }.items
                .map(BackendMappers::toGuardianLink)
                .filter { it.guardianUid == guardianUid }
                .sortedBy { it.studentName }
        }
    }

    fun observeAllLinks(): Flow<List<GuardianLink>> =
        FirestoreRepoHelpers.observeRest("guardians") {
            FirestoreRepoHelpers.callApi { apiProvider().getGuardianLinks() }.items
                .map(BackendMappers::toGuardianLink)
                .sortedByDescending { it.updatedAt?.seconds ?: 0L }
        }

    private val sessionRecordedConsents = java.util.concurrent.ConcurrentHashMap<String, GuardianConsent>()

    private fun toBackendLinkStatus(status: GuardianLinkStatus): String = when (status) {
        GuardianLinkStatus.PENDING_VERIFICATION -> "PENDING"
        GuardianLinkStatus.ACTIVE -> "ACTIVE"
        GuardianLinkStatus.REVOKED -> "REVOKED"
    }

    fun observeConsentsForGuardian(guardianUid: String): Flow<List<GuardianConsent>> {
        if (guardianUid.isBlank()) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeRest("guardians") {
            sessionRecordedConsents.values
                .filter { it.guardianUid == guardianUid }
                .sortedBy { it.studentUid }
        }
    }

    fun observeLinkedStudentProfile(studentUid: String): Flow<StudentProfile?> {
        if (studentUid.isBlank()) return flowOf(null)
        return FirestoreRepoHelpers.observeRest("students", "guardians") {
            val resp = apiProvider().getStudent(studentUid)
            if (resp.code() == 404 || resp.code() == 403) null
            else BackendMappers.toStudentProfile(FirestoreRepoHelpers.callApi { resp }.item)
        }
    }

    fun observeLinkedAttendance(studentUid: String): Flow<List<AttendanceRecord>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("attendance") {
            FirestoreRepoHelpers.callApi { apiProvider().getAttendanceRecords(studentUid = studentUid) }.items
                .map(BackendMappers::toAttendanceRecord)
        }

    fun observeLinkedEvaluations(studentUid: String): Flow<List<SportEvaluation>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("evaluations") {
            FirestoreRepoHelpers.callApi { apiProvider().getEvaluations(studentUid = studentUid) }.items
                .map(BackendMappers::toSportEvaluation)
        }

    fun observeLinkedAchievements(studentUid: String): Flow<List<StudentAchievement>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("achievements") {
            FirestoreRepoHelpers.callApi { apiProvider().getAchievements(studentUid = studentUid) }.items
                .map(BackendMappers::toStudentAchievement)
        }

    fun observeLinkedFees(studentUid: String): Flow<List<StudentFee>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("finance") {
            FirestoreRepoHelpers.callApi { apiProvider().getStudentFees(studentUid = studentUid) }.items
                .map(BackendMappers::toStudentFee)
        }

    fun observeLinkedIzipayTransactions(studentUid: String): Flow<List<IzipayTransaction>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("finance") {
            FirestoreRepoHelpers.callApi { apiProvider().getIzipayTransactions() }.items
                .map(BackendMappers::toIzipayTransaction)
                .filter { it.studentUid == studentUid }
        }

    fun observeLinkedAuthorizedVideos(groupId: String): Flow<List<SportsTvItem>> =
        if (groupId.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("sports_tv") {
            FirestoreRepoHelpers.callApi { apiProvider().getSportsTv() }.items
                .map(BackendMappers::toSportsTvItem)
                .filter { it.published && it.groupId.isBlank() || it.groupId == groupId }
        }

    fun observeLinkedSessions(studentUid: String): Flow<List<ClassSession>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("schedules") {
            FirestoreRepoHelpers.callApi { apiProvider().getClassSessions() }.items
                .map(BackendMappers::toClassSession)
        }

    fun observeLinkedRankings(studentUid: String): Flow<List<PlayerRankingReport>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("rankings") {
            FirestoreRepoHelpers.callApi { apiProvider().getPlayerRankings() }.items
                .map(BackendMappers::toPlayerRankingReport)
        }

    fun observeLinkedTrainingPlans(groupId: String): Flow<List<TrainingPlan>> =
        if (groupId.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeRest("training_plans") {
            FirestoreRepoHelpers.callApi { apiProvider().getTrainingPlans() }.items
                .map(BackendMappers::toTrainingPlan)
                .filter { it.groupId == groupId }
        }

    suspend fun createOrVerifyLink(
        guardianUid: String,
        guardianName: String,
        guardianEmail: String,
        studentUid: String,
        studentName: String,
        relationship: String,
        notes: String,
        verifyImmediately: Boolean,
        adminName: String
    ): Result<String> {
        val err = GuardianPolicy.validateLinkCreation(guardianUid, studentUid, relationship)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        val docId = GuardianPolicy.buildLinkDocId(guardianUid, studentUid)
        return try {
            FirestoreRepoHelpers.requireUid(auth)
            val status = toBackendLinkStatus(
                if (verifyImmediately) GuardianLinkStatus.ACTIVE else GuardianLinkStatus.PENDING_VERIFICATION
            )
            val res = FirestoreRepoHelpers.callApi("guardians") {
                apiProvider().upsertGuardianLink(
                    mapOf(
                        "id" to docId,
                        "parentUid" to guardianUid.trim(),
                        "studentUid" to studentUid.trim(),
                        "relationship" to relationship.trim().take(80),
                        "status" to status,
                        "canViewFinance" to true,
                        "canViewMedia" to true,
                        "notes" to "$guardianName -> $studentName ($notes)".trim().take(400)
                    )
                )
            }
            Result.success(BackendMappers.str(res.item, "id", default = docId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setLinkStatus(
        link: GuardianLink,
        status: GuardianLinkStatus,
        reason: String,
        adminName: String
    ): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        FirestoreRepoHelpers.callApi("guardians") {
            apiProvider().upsertGuardianLink(
                mapOf(
                    "id" to link.id,
                    "parentUid" to link.guardianUid,
                    "studentUid" to link.studentUid,
                    "relationship" to link.relationship.ifBlank { "PADRE_MADRE" },
                    "status" to toBackendLinkStatus(status),
                    "canViewFinance" to true,
                    "canViewMedia" to true
                )
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun recordConsent(
        studentUid: String,
        consentVersion: String,
        consentSummary: String
    ): Result<String> {
        if (studentUid.isBlank()) return Result.failure(IllegalArgumentException("Alumno inválido."))
        return try {
            val guardianUid = FirestoreRepoHelpers.requireUid(auth)
            val cleanStudentUid = studentUid.trim()
            val cleanVersion = consentVersion.trim().ifBlank { "v1" }.take(32)
            val res = FirestoreRepoHelpers.callApi("guardians") {
                apiProvider().recordGuardianConsent(
                    mapOf(
                        "studentUid" to cleanStudentUid,
                        "consentVersion" to cleanVersion,
                        "accepted" to true
                    )
                )
            }
            val consentId = BackendMappers.str(res.item, "id", default = FirestoreRepoHelpers.newId("gcon"))
            sessionRecordedConsents["${guardianUid}_$cleanStudentUid"] = GuardianConsent(
                id = consentId,
                guardianUid = guardianUid,
                studentUid = cleanStudentUid,
                consentVersion = cleanVersion,
                consentSummary = consentSummary.trim(),
                accepted = true
            )
            com.example.network.RealtimeSyncBus.notifyChanged("guardians")
            Result.success(consentId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateParentPortalRemoteFlag(enabled: Boolean): Result<Unit> = try {
        FirestoreRepoHelpers.requireUid(auth)
        val current = FirestoreRepoHelpers.callApi { apiProvider().getAdminSettings() }.settings
            .let(BackendMappers::toAcademySettings)
        FirestoreRepoHelpers.callApi("settings") {
            apiProvider().updateAdminSettings(
                mapOf(
                    "academyName" to current.academyName,
                    "timezone" to current.timezone,
                    "primaryPhone" to current.primaryPhone,
                    "whatsappNumber" to current.whatsappNumber,
                    "whatsappInitialMessage" to current.whatsappInitialMessage,
                    "officialContactInfo" to current.officialContactInfo,
                    "maintenanceEnabled" to current.maintenanceEnabled,
                    "maintenanceMessage" to current.maintenanceMessage,
                    "maintenanceEstimatedReturn" to current.maintenanceEstimatedReturn,
                    "defaultMonthlyFeePen" to current.defaultMonthlyFeePen,
                    "defaultFeeDueDay" to current.defaultFeeDueDay,
                    "sportsTopsVisibleToStudents" to current.sportsTopsVisibleToStudents,
                    "sportsTopsVisibleToTeachers" to current.sportsTopsVisibleToTeachers,
                    "parentPortalEnabled" to enabled,
                    "parentConsentVersion" to current.parentConsentVersion,
                    "parentConsentSummary" to current.parentConsentSummary
                )
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
