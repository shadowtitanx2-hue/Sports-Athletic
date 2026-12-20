package com.example.data

import android.content.Context
import com.example.model.AttendanceRecord
import com.example.model.ClassSession
import com.example.model.GuardianConsent
import com.example.model.GuardianLink
import com.example.model.GuardianLinkStatus
import com.example.model.PlayerRankingReport
import com.example.model.SportEvaluation
import com.example.model.StudentAchievement
import com.example.model.StudentFee
import com.example.model.StudentProfile
import com.example.model.TrainingPlan
import com.example.model.TrainingPlanStatus
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.GuardianPolicy
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Firestore repository for Phase 4 PARENT/GUARDIAN links, consent records, and strictly scoped
 * read-only queries for a verified linked minor. All writes to `guardianLinks` are admin-only.
 */
class GuardianRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    fun observeLinksForGuardian(guardianUid: String): Flow<List<GuardianLink>> {
        if (guardianUid.isBlank()) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeQuery<GuardianLink>(
            db.collection("guardianLinks").whereEqualTo("guardianUid", guardianUid)
        ).map { list -> list.sortedBy { it.studentName } }
    }

    fun observeAllLinks(): Flow<List<GuardianLink>> =
        FirestoreRepoHelpers.observeQuery<GuardianLink>(db.collection("guardianLinks"))
            .map { list -> list.sortedByDescending { it.updatedAt?.seconds ?: 0L } }

    fun observeConsentsForGuardian(guardianUid: String): Flow<List<GuardianConsent>> {
        if (guardianUid.isBlank()) return flowOf(emptyList())
        return FirestoreRepoHelpers.observeQuery<GuardianConsent>(
            db.collection("guardianConsents").whereEqualTo("guardianUid", guardianUid)
        )
    }

    fun observeLinkedStudentProfile(studentUid: String): Flow<StudentProfile?> {
        if (studentUid.isBlank()) return flowOf(null)
        return FirestoreRepoHelpers.observeQuery<StudentProfile>(
            db.collection("students").whereEqualTo("userId", studentUid).limit(1)
        ).map { it.firstOrNull() }
    }

    fun observeLinkedAttendance(studentUid: String): Flow<List<AttendanceRecord>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery(
            db.collection("attendance").whereEqualTo("studentUid", studentUid)
        )

    fun observeLinkedEvaluations(studentUid: String): Flow<List<SportEvaluation>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery(
            db.collection("sportEvaluations").whereEqualTo("studentUid", studentUid)
        )

    fun observeLinkedAchievements(studentUid: String): Flow<List<StudentAchievement>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery(
            db.collection("studentAchievements").whereEqualTo("studentUid", studentUid)
        )

    fun observeLinkedFees(studentUid: String): Flow<List<StudentFee>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery(
            db.collection("studentFees").whereEqualTo("studentUid", studentUid)
        )

    fun observeLinkedIzipayTransactions(studentUid: String): Flow<List<com.example.model.IzipayTransaction>> =
        if (studentUid.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery(
            db.collection("izipayTransactions").whereEqualTo("studentUid", studentUid)
        )

    fun observeLinkedAuthorizedVideos(groupId: String): Flow<List<com.example.model.SportsTvItem>> =
        if (groupId.isBlank()) flowOf(emptyList())
        else FirestoreRepoHelpers.observeQuery(
            db.collection("sportsTvItems")
                .whereEqualTo("published", true)
                .whereEqualTo("groupId", groupId)
                .whereEqualTo("guardianVisible", true)
                .whereEqualTo("consentVerified", true)
        )

    /**
     * Firestore security rules cannot statically prove `hasActiveGuardianLink` across arbitrary
     * `array-contains` queries on `classSessions` or `playerRankings` without a backend callable.
     * Kept empty while `PARENT_PORTAL_ENABLED = false` and `ENABLE_BACKEND_CALLABLES = false`
     * rather than widening rules or triggering deterministic `PERMISSION_DENIED` failures.
     */
    fun observeLinkedSessions(studentUid: String): Flow<List<ClassSession>> = flowOf(emptyList())

    fun observeLinkedRankings(studentUid: String): Flow<List<PlayerRankingReport>> = flowOf(emptyList())

    fun observeLinkedTrainingPlans(groupId: String): Flow<List<TrainingPlan>> = flowOf(emptyList())

    /**
     * Admin-only creation or verification of a deterministic `gl_{guardianUid}_{studentUid}` link.
     */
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
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val status = if (verifyImmediately) GuardianLinkStatus.ACTIVE.name else GuardianLinkStatus.PENDING_VERIFICATION.name
            val payload = mapOf(
                "guardianUid" to guardianUid.trim(),
                "guardianName" to guardianName.trim().take(140),
                "guardianEmail" to guardianEmail.trim().lowercase().take(160),
                "studentUid" to studentUid.trim(),
                "studentName" to studentName.trim().take(140),
                "relationship" to relationship.trim().take(80),
                "status" to status,
                "verifiedByUid" to if (verifyImmediately) actorUid else "",
                "verifiedByName" to if (verifyImmediately) adminName.trim().take(140) else "",
                "revokedByUid" to "",
                "revokedReason" to "",
                "notes" to notes.trim().take(400),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val batch = db.batch()
            batch.set(db.collection("guardianLinks").document(docId), payload)
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, actorUid, "UPSERT_GUARDIAN_LINK", "guardianLinks", docId,
                    "$guardianName -> $studentName [$status]"
                )
            )
            batch.commit().await()
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "guardianLinks/$docId")
            Result.failure(e)
        }
    }

    suspend fun setLinkStatus(
        link: GuardianLink,
        status: GuardianLinkStatus,
        reason: String,
        adminName: String
    ): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val updates = mutableMapOf<String, Any>(
            "status" to status.name,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (status == GuardianLinkStatus.ACTIVE) {
            updates["verifiedByUid"] = actorUid
            updates["verifiedByName"] = adminName.trim().take(140)
            updates["revokedByUid"] = ""
            updates["revokedReason"] = ""
        } else if (status == GuardianLinkStatus.REVOKED) {
            updates["revokedByUid"] = actorUid
            updates["revokedReason"] = reason.trim().take(300)
        }
        val batch = db.batch()
        batch.update(db.collection("guardianLinks").document(link.id), updates)
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(
                auth, actorUid, "UPDATE_GUARDIAN_LINK_STATUS", "guardianLinks", link.id,
                "${link.guardianName} -> ${link.studentName}: ${status.name}"
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "guardianLinks/${link.id}")
        Result.failure(e)
    }

    suspend fun recordConsent(
        studentUid: String,
        consentVersion: String,
        consentSummary: String
    ): Result<String> {
        if (studentUid.isBlank()) return Result.failure(IllegalArgumentException("Alumno inválido."))
        val id = FirestoreRepoHelpers.newId("gcon")
        return try {
            val actorUid = FirestoreRepoHelpers.requireUid(auth)
            val batch = db.batch()
            batch.set(
                db.collection("guardianConsents").document(id),
                mapOf(
                    "guardianUid" to actorUid,
                    "guardianEmail" to auth.currentUser?.email.orEmpty().trim().lowercase().take(160),
                    "studentUid" to studentUid.trim(),
                    "consentVersion" to consentVersion.trim().take(32),
                    "consentSummary" to consentSummary.trim().take(600),
                    "accepted" to true,
                    "acceptedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth, actorUid, "ACCEPT_GUARDIAN_CONSENT", "guardianConsents", id,
                    "Consentimiento v$consentVersion aceptado para $studentUid"
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "guardianConsents/$id")
            Result.failure(e)
        }
    }

    suspend fun updateParentPortalRemoteFlag(enabled: Boolean): Result<Unit> = try {
        val actorUid = FirestoreRepoHelpers.requireUid(auth)
        val batch = db.batch()
        batch.update(
            db.collection("appSettings").document("main"),
            mapOf(
                "parentPortalEnabled" to enabled,
                "updatedByUid" to actorUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.set(
            db.collection("auditLogs").document(FirestoreRepoHelpers.newId("log")),
            FirestoreRepoHelpers.auditPayload(
                auth, actorUid, "TOGGLE_PARENT_PORTAL_FLAG", "appSettings", "main",
                "parentPortalEnabled=$enabled"
            )
        )
        batch.commit().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "appSettings/main")
        Result.failure(e)
    }
}
