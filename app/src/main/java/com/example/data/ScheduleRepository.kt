package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AccountStatus
import com.example.model.AnnouncementPriority
import com.example.model.Category
import com.example.model.ChangeRequestStatus
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.Facility
import com.example.model.PublicCatalog
import com.example.model.ScheduleChangeRequest
import com.example.model.ScheduleTemplate
import com.example.model.SessionStatus
import com.example.model.TargetAudience
import com.example.model.TrainingGroup
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.LimaTime
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class ScheduleConflict(
    val type: String,
    val description: String
)

object ScheduleConflictDetector {
    fun overlaps(startA: Int, endA: Int, startB: Int, endB: Int): Boolean =
        startA < endB && startB < endA

    fun validateTimeWindow(startMinutes: Int, endMinutes: Int): ScheduleConflict? {
        if (startMinutes < 0 || endMinutes > 1440 || startMinutes >= endMinutes) {
            return ScheduleConflict(
                type = "HORA_INVALIDA",
                description = "La hora de inicio debe ser anterior a la hora de finalización."
            )
        }
        return null
    }

    fun findTemplateConflicts(
        dayOfWeek: Int,
        startMinutes: Int,
        endMinutes: Int,
        coachUid: String,
        facilityId: String,
        groupId: String,
        existingTemplates: List<ScheduleTemplate>,
        ignoreTemplateId: String = ""
    ): List<ScheduleConflict> {
        val conflicts = mutableListOf<ScheduleConflict>()
        validateTimeWindow(startMinutes, endMinutes)?.let { conflicts.add(it) }
        existingTemplates
            .filter { it.id != ignoreTemplateId && it.status == "ACTIVE" && it.dayOfWeek.toInt() == dayOfWeek }
            .forEach { other ->
                if (overlaps(startMinutes, endMinutes, other.startMinutes.toInt(), other.endMinutes.toInt())) {
                    val range = LimaTime.formatRange12h(other.startMinutes.toInt(), other.endMinutes.toInt())
                    if (other.coachUid == coachUid) {
                        conflicts.add(ScheduleConflict("PROFESOR", "El profesor ${other.coachName} ya tiene clase con ${other.groupName} ($range)."))
                    }
                    if (other.facilityId == facilityId) {
                        conflicts.add(ScheduleConflict("INSTALACION", "La instalación ${other.facilityName} está ocupada por ${other.groupName} ($range)."))
                    }
                    if (other.groupId == groupId) {
                        conflicts.add(ScheduleConflict("GRUPO", "El grupo ${other.groupName} ya tiene otro entrenamiento en ese horario ($range)."))
                    }
                }
            }
        return conflicts
    }

    fun findSessionConflicts(
        sessionDate: String,
        startMinutes: Int,
        endMinutes: Int,
        coachUid: String,
        facilityId: String,
        groupId: String,
        existingSessions: List<ClassSession>,
        ignoreSessionId: String = ""
    ): List<ScheduleConflict> {
        val conflicts = mutableListOf<ScheduleConflict>()
        validateTimeWindow(startMinutes, endMinutes)?.let { conflicts.add(it) }
        existingSessions
            .filter {
                it.id != ignoreSessionId &&
                    it.sessionDate == sessionDate &&
                    it.parsedStatus != SessionStatus.CANCELLED
            }
            .forEach { other ->
                if (overlaps(startMinutes, endMinutes, other.startMinutes.toInt(), other.endMinutes.toInt())) {
                    val range = LimaTime.formatRange12h(other.startMinutes.toInt(), other.endMinutes.toInt())
                    if (other.coachUid == coachUid) {
                        conflicts.add(ScheduleConflict("PROFESOR", "El profesor ${other.coachName} ya dicta ${other.groupName} ese día ($range)."))
                    }
                    if (other.facilityId == facilityId) {
                        conflicts.add(ScheduleConflict("INSTALACION", "La instalación ${other.facilityName} ya está reservada para ${other.groupName} ($range)."))
                    }
                    if (other.groupId == groupId) {
                        conflicts.add(ScheduleConflict("GRUPO", "El grupo ${other.groupName} ya tiene sesión el $sessionDate ($range)."))
                    }
                }
            }
        return conflicts
    }
}

class ScheduleRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Sesión requerida.")

    private fun newId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"

    private inline fun <reified T> observeQuery(
        path: String,
        crossinline buildQuery: () -> com.google.firebase.firestore.Query
    ): Flow<List<T>> = flow {
        val uid = requireUid()
        emitAll(
            buildQuery().snapshots()
                .map { it.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeDisciplines(isAdmin: Boolean): Flow<List<Discipline>> = observeQuery("disciplines") {
        val col = db.collection("disciplines")
        if (isAdmin) col else col.whereEqualTo("status", AccountStatus.ACTIVE.name)
    }

    fun observeCategories(isAdmin: Boolean): Flow<List<Category>> = observeQuery("categories") {
        val col = db.collection("categories")
        if (isAdmin) col else col.whereEqualTo("status", AccountStatus.ACTIVE.name)
    }

    fun observeFacilities(isAdmin: Boolean): Flow<List<Facility>> = observeQuery("facilities") {
        val col = db.collection("facilities")
        if (isAdmin) col else col.whereEqualTo("status", AccountStatus.ACTIVE.name)
    }

    fun observeGroups(role: UserRole, uid: String): Flow<List<TrainingGroup>> = observeQuery("groups") {
        val col = db.collection("groups")
        when {
            role.isAdminAccess -> col
            role == UserRole.TEACHER -> col.whereEqualTo("coachUid", uid)
            else -> col.whereArrayContains("studentUids", uid)
        }
    }

    fun observeScheduleTemplates(role: UserRole, uid: String): Flow<List<ScheduleTemplate>> = observeQuery("scheduleTemplates") {
        val col = db.collection("scheduleTemplates")
        when {
            role.isAdminAccess -> col
            role == UserRole.TEACHER -> col.whereEqualTo("coachUid", uid)
            else -> col.whereEqualTo("status", "ACTIVE")
        }
    }

    fun observeClassSessions(role: UserRole, uid: String): Flow<List<ClassSession>> = observeQuery("classSessions") {
        val col = db.collection("classSessions")
        when {
            role.isAdminAccess -> col
            role == UserRole.TEACHER -> col.whereEqualTo("coachUid", uid)
            else -> col.whereArrayContains("participantUids", uid)
        }
    }

    fun observeScheduleChangeRequests(role: UserRole, uid: String): Flow<List<ScheduleChangeRequest>> =
        observeQuery("scheduleChangeRequests") {
            val col = db.collection("scheduleChangeRequests")
            if (role.isAdminAccess) col else col.whereEqualTo("requestedByUid", uid)
        }

    suspend fun saveDiscipline(name: String, description: String, publicInfo: String, existingId: String = ""): Result<Unit> {
        if (name.trim().length < 2) return Result.failure(IllegalArgumentException("Nombre muy corto."))
        val id = existingId.ifBlank { newId("disc") }
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            if (existingId.isBlank()) {
                batch.set(
                    db.collection("disciplines").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "description" to description.trim(),
                        "publicInfo" to publicInfo.trim(),
                        "status" to AccountStatus.ACTIVE.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    db.collection("disciplines").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "description" to description.trim(),
                        "publicInfo" to publicInfo.trim(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to actorEmail,
                    "action" to if (existingId.isBlank()) "CREATE_DISCIPLINE" else "UPDATE_DISCIPLINE",
                    "entityType" to "disciplines",
                    "entityId" to id,
                    "newSummary" to "Disciplina ${name.trim()}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "disciplines/$id")
            Result.failure(e)
        }
    }

    suspend fun saveCategory(name: String, ageRangeLabel: String, description: String, requirements: String, existingId: String = ""): Result<Unit> {
        if (name.trim().length < 2) return Result.failure(IllegalArgumentException("Nombre requerido."))
        val id = existingId.ifBlank { newId("cat") }
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            if (existingId.isBlank()) {
                batch.set(
                    db.collection("categories").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "ageRangeLabel" to ageRangeLabel.trim(),
                        "description" to description.trim(),
                        "requirements" to requirements.trim(),
                        "status" to AccountStatus.ACTIVE.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    db.collection("categories").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "ageRangeLabel" to ageRangeLabel.trim(),
                        "description" to description.trim(),
                        "requirements" to requirements.trim(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to actorEmail,
                    "action" to if (existingId.isBlank()) "CREATE_CATEGORY" else "UPDATE_CATEGORY",
                    "entityType" to "categories",
                    "entityId" to id,
                    "newSummary" to "Categoría ${name.trim()} (${ageRangeLabel.trim()})",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "categories/$id")
            Result.failure(e)
        }
    }

    suspend fun saveFacility(name: String, address: String, district: String, capacity: Long, existingId: String = ""): Result<Unit> {
        if (name.trim().length < 2 || address.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Nombre y dirección son obligatorios."))
        }
        val id = existingId.ifBlank { newId("fac") }
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val safeCapacity = capacity.coerceIn(1L, 5000L)
            val batch = db.batch()
            if (existingId.isBlank()) {
                batch.set(
                    db.collection("facilities").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "address" to address.trim(),
                        "district" to district.trim(),
                        "capacity" to safeCapacity,
                        "status" to AccountStatus.ACTIVE.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    db.collection("facilities").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "address" to address.trim(),
                        "district" to district.trim(),
                        "capacity" to safeCapacity,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to actorEmail,
                    "action" to if (existingId.isBlank()) "CREATE_FACILITY" else "UPDATE_FACILITY",
                    "entityType" to "facilities",
                    "entityId" to id,
                    "newSummary" to "Sede ${name.trim()} (Aforo $safeCapacity)",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "facilities/$id")
            Result.failure(e)
        }
    }

    suspend fun saveGroup(
        name: String,
        disciplineId: String,
        categoryId: String,
        coachUid: String,
        coachName: String,
        facilityId: String,
        facilityName: String,
        capacity: Long,
        studentUids: List<String> = emptyList(),
        existingId: String = ""
    ): Result<Unit> {
        if (name.trim().length < 2) return Result.failure(IllegalArgumentException("Nombre del grupo obligatorio."))
        val id = existingId.ifBlank { newId("grp") }
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            if (existingId.isBlank()) {
                batch.set(
                    db.collection("groups").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "disciplineId" to disciplineId,
                        "categoryId" to categoryId,
                        "coachUid" to coachUid,
                        "coachName" to coachName,
                        "facilityId" to facilityId,
                        "facilityName" to facilityName,
                        "capacity" to capacity.coerceIn(1L, 200L),
                        "studentUids" to studentUids.distinct(),
                        "status" to AccountStatus.ACTIVE.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    db.collection("groups").document(id),
                    mapOf(
                        "name" to name.trim(),
                        "disciplineId" to disciplineId,
                        "categoryId" to categoryId,
                        "coachUid" to coachUid,
                        "coachName" to coachName,
                        "facilityId" to facilityId,
                        "facilityName" to facilityName,
                        "capacity" to capacity.coerceIn(1L, 200L),
                        "studentUids" to studentUids.distinct(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to actorEmail,
                    "action" to if (existingId.isBlank()) "CREATE_GROUP" else "UPDATE_GROUP",
                    "entityType" to "groups",
                    "entityId" to id,
                    "newSummary" to "Grupo ${name.trim()} · Coach: $coachName",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "groups/$id")
            Result.failure(e)
        }
    }

    suspend fun saveScheduleTemplate(
        template: ScheduleTemplate,
        existingTemplates: List<ScheduleTemplate>,
        overrideWithJustification: String? = null
    ): Result<String> {
        val conflicts = ScheduleConflictDetector.findTemplateConflicts(
            dayOfWeek = template.dayOfWeek.toInt(),
            startMinutes = template.startMinutes.toInt(),
            endMinutes = template.endMinutes.toInt(),
            coachUid = template.coachUid,
            facilityId = template.facilityId,
            groupId = template.groupId,
            existingTemplates = existingTemplates,
            ignoreTemplateId = template.id
        )
        if (conflicts.isNotEmpty() && overrideWithJustification.isNullOrBlank()) {
            return Result.failure(IllegalStateException(conflicts.joinToString("\n") { "• ${it.description}" }))
        }
        val id = template.id.ifBlank { newId("tpl") }
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val notes = listOf(template.adminNotes, overrideWithJustification?.let { "Excepción autorizada: $it" })
                .filter { !it.isNullOrBlank() }
                .joinToString(" | ")
            val batch = db.batch()
            if (template.id.isBlank()) {
                batch.set(
                    db.collection("scheduleTemplates").document(id),
                    mapOf(
                        "disciplineId" to template.disciplineId,
                        "categoryId" to template.categoryId,
                        "groupId" to template.groupId,
                        "groupName" to template.groupName,
                        "coachUid" to template.coachUid,
                        "coachName" to template.coachName,
                        "facilityId" to template.facilityId,
                        "facilityName" to template.facilityName,
                        "dayOfWeek" to template.dayOfWeek,
                        "startMinutes" to template.startMinutes,
                        "endMinutes" to template.endMinutes,
                        "capacity" to template.capacity.coerceIn(1L, 200L),
                        "status" to template.status,
                        "adminNotes" to notes,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    db.collection("scheduleTemplates").document(id),
                    mapOf(
                        "disciplineId" to template.disciplineId,
                        "categoryId" to template.categoryId,
                        "groupId" to template.groupId,
                        "groupName" to template.groupName,
                        "coachUid" to template.coachUid,
                        "coachName" to template.coachName,
                        "facilityId" to template.facilityId,
                        "facilityName" to template.facilityName,
                        "dayOfWeek" to template.dayOfWeek,
                        "startMinutes" to template.startMinutes,
                        "endMinutes" to template.endMinutes,
                        "capacity" to template.capacity.coerceIn(1L, 200L),
                        "status" to template.status,
                        "adminNotes" to notes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to actorEmail,
                    "action" to if (template.id.isBlank()) "CREATE_SCHEDULE_TEMPLATE" else "UPDATE_SCHEDULE_TEMPLATE",
                    "entityType" to "scheduleTemplates",
                    "entityId" to id,
                    "newSummary" to "${template.groupName} · ${LimaTime.dayOfWeekName(template.dayOfWeek.toInt())}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "scheduleTemplates/$id")
            Result.failure(e)
        }
    }

    suspend fun saveClassSession(
        session: ClassSession,
        existingSessions: List<ClassSession>,
        overrideWithJustification: String? = null
    ): Result<String> {
        val conflicts = ScheduleConflictDetector.findSessionConflicts(
            sessionDate = session.sessionDate,
            startMinutes = session.startMinutes.toInt(),
            endMinutes = session.endMinutes.toInt(),
            coachUid = session.coachUid,
            facilityId = session.facilityId,
            groupId = session.groupId,
            existingSessions = existingSessions,
            ignoreSessionId = session.id
        )
        if (conflicts.isNotEmpty() && overrideWithJustification.isNullOrBlank()) {
            return Result.failure(IllegalStateException(conflicts.joinToString("\n") { "• ${it.description}" }))
        }
        val id = session.id.ifBlank { newId("sess") }
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val notes = listOf(session.notes, overrideWithJustification?.let { "Autorizado: $it" })
                .filter { !it.isNullOrBlank() }
                .joinToString(" | ")
            val batch = db.batch()
            if (session.id.isBlank()) {
                val payload = mutableMapOf<String, Any>(
                    "sessionDate" to session.sessionDate,
                    "startMinutes" to session.startMinutes,
                    "endMinutes" to session.endMinutes,
                    "groupId" to session.groupId,
                    "groupName" to session.groupName,
                    "coachUid" to session.coachUid,
                    "coachName" to session.coachName,
                    "facilityId" to session.facilityId,
                    "facilityName" to session.facilityName,
                    "participantUids" to session.participantUids.distinct(),
                    "status" to session.status,
                    "notes" to notes,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (session.templateId.isNotBlank()) payload["templateId"] = session.templateId
                if (session.disciplineId.isNotBlank()) payload["disciplineId"] = session.disciplineId
                if (session.categoryId.isNotBlank()) payload["categoryId"] = session.categoryId
                batch.set(db.collection("classSessions").document(id), payload)
            } else {
                batch.update(
                    db.collection("classSessions").document(id),
                    mapOf(
                        "sessionDate" to session.sessionDate,
                        "startMinutes" to session.startMinutes,
                        "endMinutes" to session.endMinutes,
                        "groupId" to session.groupId,
                        "groupName" to session.groupName,
                        "coachUid" to session.coachUid,
                        "coachName" to session.coachName,
                        "facilityId" to session.facilityId,
                        "facilityName" to session.facilityName,
                        "participantUids" to session.participantUids.distinct(),
                        "status" to session.status,
                        "notes" to notes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to actorEmail,
                    "action" to if (session.id.isBlank()) "CREATE_SESSION" else "UPDATE_SESSION",
                    "entityType" to "classSessions",
                    "entityId" to id,
                    "newSummary" to "${session.groupName} (${session.sessionDate})",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "classSessions/$id")
            Result.failure(e)
        }
    }

    /**
     * Generates concrete ClassSession instances for the next [daysAhead] days in America/Lima
     * from active ScheduleTemplates, without overwriting existing/modified/cancelled sessions.
     */
    suspend fun generateSessionsFromTemplates(
        templates: List<ScheduleTemplate>,
        groups: List<TrainingGroup>,
        existingSessions: List<ClassSession>,
        daysAhead: Int = 14
    ): Result<Int> {
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val groupById = groups.associateBy { it.id }
            val batch = db.batch()
            var createdCount = 0
            for (offset in 0 until daysAhead) {
                val dateStr = LimaTime.dateStrOffset(offset)
                val dayIso = LimaTime.dayOfWeekIso(dateStr)
                templates.filter { it.status == "ACTIVE" && it.dayOfWeek.toInt() == dayIso }.forEach { tpl ->
                    val alreadyExists = existingSessions.any {
                        it.templateId == tpl.id && it.sessionDate == dateStr
                    }
                    if (!alreadyExists) {
                        val sessionId = "sess_${tpl.id}_$dateStr"
                        val participants = groupById[tpl.groupId]?.studentUids ?: emptyList()
                        batch.set(
                            db.collection("classSessions").document(sessionId),
                            mapOf(
                                "templateId" to tpl.id,
                                "sessionDate" to dateStr,
                                "startMinutes" to tpl.startMinutes,
                                "endMinutes" to tpl.endMinutes,
                                "groupId" to tpl.groupId,
                                "groupName" to tpl.groupName,
                                "disciplineId" to tpl.disciplineId,
                                "categoryId" to tpl.categoryId,
                                "coachUid" to tpl.coachUid,
                                "coachName" to tpl.coachName,
                                "facilityId" to tpl.facilityId,
                                "facilityName" to tpl.facilityName,
                                "participantUids" to participants,
                                "status" to SessionStatus.SCHEDULED.name,
                                "notes" to tpl.adminNotes,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        createdCount++
                    }
                }
            }
            if (createdCount > 0) {
                batch.set(
                    db.collection("auditLogs").document(newId("log")),
                    mapOf(
                        "actorUid" to uid,
                        "actorEmail" to actorEmail,
                        "action" to "GENERATE_SESSIONS_BATCH",
                        "entityType" to "classSessions",
                        "entityId" to "batch_${LimaTime.todayDateStr()}",
                        "newSummary" to "Generadas $createdCount sesiones programadas para los próximos $daysAhead días",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            }
            Result.success(createdCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "classSessions")
            Result.failure(e)
        }
    }

    /**
     * Complete atomic class cancellation workflow:
     * 1) Updates affected ClassSessions to CANCELLED (preserving recurring ScheduleTemplates!)
     * 2) Records ScheduleException history
     * 3) Publishes official Announcement (+ version 1)
     * 4) Generates NotificationDeliveries ONLY for affected coaches & participants
     * 5) Appends immutable AuditLog
     */
    suspend fun cancelSessionsAtomically(
        sessions: List<ClassSession>,
        reason: String,
        additionalInfo: String,
        requiresMandatoryAck: Boolean,
        allUsers: List<UserAccount>
    ): Result<Int> {
        if (sessions.isEmpty()) return Result.failure(IllegalArgumentException("Selecciona al menos una sesión."))
        if (reason.trim().length < 2) return Result.failure(IllegalArgumentException("El motivo de cancelación es obligatorio."))
        return try {
            val adminUid = requireUid()
            val batch = db.batch()
            val announcementId = newId("ann")
            val affectedUids = mutableSetOf<String>()
            val groupNames = sessions.map { it.groupName }.distinct().joinToString(", ")
            val datesLabel = sessions.map { it.sessionDate }.distinct().joinToString(", ")

            sessions.forEach { sess ->
                batch.update(
                    db.collection("classSessions").document(sess.id),
                    mapOf(
                        "status" to SessionStatus.CANCELLED.name,
                        "cancelReason" to reason.trim(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val excId = newId("exc")
                val excPayload = mutableMapOf<String, Any>(
                    "sessionId" to sess.id,
                    "affectedDate" to sess.sessionDate,
                    "exceptionType" to "CANCELLED",
                    "reason" to reason.trim(),
                    "additionalInfo" to additionalInfo.trim(),
                    "createdByUid" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (sess.templateId.isNotBlank()) excPayload["templateId"] = sess.templateId
                batch.set(db.collection("scheduleExceptions").document(excId), excPayload)

                if (sess.coachUid.isNotBlank()) affectedUids.add(sess.coachUid)
                affectedUids.addAll(sess.participantUids)
            }

            val title = "Suspensión de clase: $groupNames"
            val body = buildString {
                append("Se informa la suspensión de entrenamiento(s) para $groupNames en fecha(s): $datesLabel.\n\n")
                append("Motivo: ${reason.trim()}.\n")
                if (additionalInfo.isNotBlank()) {
                    append("\nInformación adicional: ${additionalInfo.trim()}")
                }
            }
            val priority = if (requiresMandatoryAck) AnnouncementPriority.MANDATORY.name else AnnouncementPriority.IMPORTANT.name
            val targetUidsList = affectedUids.toList().take(200)

            batch.set(
                db.collection("announcements").document(announcementId),
                mapOf(
                    "title" to title.take(160),
                    "body" to body.take(4000),
                    "reason" to reason.trim(),
                    "instructions" to "Revisa el horario actualizado en tu calendario institucional.",
                    "additionalInfo" to additionalInfo.trim(),
                    "priority" to priority,
                    "requiresAck" to requiresMandatoryAck,
                    "targetAudience" to TargetAudience.GROUP.name,
                    "targetUids" to targetUidsList,
                    "affectedDate" to datesLabel.take(80),
                    "affectedGroupsLabel" to groupNames.take(240),
                    "version" to 1L,
                    "active" to true,
                    "createdByUid" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("announcements").document(announcementId).collection("versions").document("v1"),
                mapOf(
                    "announcementId" to announcementId,
                    "version" to 1L,
                    "title" to title.take(160),
                    "body" to body.take(4000),
                    "editReason" to "Publicación por cancelación de sesión",
                    "editedByUid" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            val usersById = allUsers.associateBy { it.userId }
            targetUidsList.forEach { targetUid ->
                val user = usersById[targetUid]
                val deliveryId = "${announcementId}_v1_$targetUid"
                batch.set(
                    db.collection("notificationDeliveries").document(deliveryId),
                    mapOf(
                        "announcementId" to announcementId,
                        "announcementTitle" to title.take(160),
                        "version" to 1L,
                        "userId" to targetUid,
                        "userName" to (user?.fullName ?: "Miembro"),
                        "userEmail" to (user?.email ?: ""),
                        "userRole" to (user?.role ?: UserRole.STUDENT.name),
                        "groupId" to (user?.groupId ?: ""),
                        "requiresAck" to requiresMandatoryAck,
                        "status" to "DELIVERED",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
                    "action" to "CANCEL_SESSIONS",
                    "entityType" to "classSessions",
                    "entityId" to announcementId,
                    "newSummary" to "Canceladas ${sessions.size} sesión(es) de $groupNames ($datesLabel)",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            Result.success(sessions.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "classSessions")
            Result.failure(e)
        }
    }

    suspend fun requestScheduleChange(
        session: ClassSession,
        proposedDate: String,
        proposedStartMinutes: Int,
        proposedEndMinutes: Int,
        reason: String,
        coachName: String
    ): Result<Unit> {
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Describe el motivo del cambio."))
        if (proposedStartMinutes >= proposedEndMinutes) return Result.failure(IllegalArgumentException("Horario inválido."))
        val id = newId("reqchg")
        return try {
            val uid = requireUid()
            db.collection("scheduleChangeRequests").document(id).set(
                mapOf(
                    "sessionId" to session.id,
                    "groupId" to session.groupId,
                    "requestedByUid" to uid,
                    "requestedByName" to coachName.ifBlank { "Profesor" },
                    "proposedDate" to proposedDate,
                    "proposedStartMinutes" to proposedStartMinutes.toLong(),
                    "proposedEndMinutes" to proposedEndMinutes.toLong(),
                    "reason" to reason.trim(),
                    "status" to ChangeRequestStatus.PENDING.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "scheduleChangeRequests/$id")
            Result.failure(e)
        }
    }

    suspend fun reviewScheduleChangeRequest(request: ScheduleChangeRequest, approve: Boolean): Result<Unit> {
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            batch.update(
                db.collection("scheduleChangeRequests").document(request.id),
                mapOf(
                    "status" to if (approve) ChangeRequestStatus.APPROVED.name else ChangeRequestStatus.REJECTED.name,
                    "reviewedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (approve) {
                batch.update(
                    db.collection("classSessions").document(request.sessionId),
                    mapOf(
                        "sessionDate" to request.proposedDate,
                        "startMinutes" to request.proposedStartMinutes,
                        "endMinutes" to request.proposedEndMinutes,
                        "status" to SessionStatus.MODIFIED.name,
                        "notes" to "Cambio aprobado: ${request.reason}",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to actorEmail,
                    "action" to if (approve) "APPROVE_SCHEDULE_CHANGE" else "REJECT_SCHEDULE_CHANGE",
                    "entityType" to "scheduleChangeRequests",
                    "entityId" to request.id,
                    "newSummary" to "Solicitud de ${request.requestedByName} para ${request.proposedDate}: ${if (approve) "APROBADA" else "RECHAZADA"}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "scheduleChangeRequests/${request.id}")
            Result.failure(e)
        }
    }

    /**
     * Initializes official Sports Athletic Lambayeque baseline catalog
     * (Basketball discipline, 5 categories from official flyers, Coliseo Juan Fanning García)
     * in Firestore atomically, preserving existing appSettings/main maintenance and WhatsApp settings
     * and preserving customized websiteContent/main when already initialized.
     */
    suspend fun initializeOfficialAcademyCatalog(): Result<Unit> {
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val appSettingsRef = db.collection("appSettings").document("main")
            val webContentRef = db.collection("websiteContent").document("main")
            val auditRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { transaction ->
                val existingAppSnap = transaction.get(appSettingsRef)
                val existingWebSnap = transaction.get(webContentRef)

                transaction.set(
                    db.collection("disciplines").document("disc_basquetbol"),
                    mapOf(
                        "name" to "Básquetbol",
                        "description" to "Formación integral en básquetbol: técnica, condición física, táctica y valores.",
                        "publicInfo" to "Niveles formativo y competitivo en Lambayeque.",
                        "status" to AccountStatus.ACTIVE.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                transaction.set(
                    db.collection("facilities").document("fac_juan_fanning"),
                    mapOf(
                        "name" to PublicCatalog.VENUE_NAME,
                        "address" to "Lambayeque",
                        "district" to "Lambayeque",
                        "capacity" to 120L,
                        "status" to AccountStatus.ACTIVE.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val catIds = listOf("cat_baby_basket", "cat_mini_basket", "cat_infantiles", "cat_cadetes", "cat_u21_u23")
                PublicCatalog.categories.forEachIndexed { index, cat ->
                    transaction.set(
                        db.collection("categories").document(catIds[index]),
                        mapOf(
                            "name" to cat.name,
                            "ageRangeLabel" to cat.ageRange,
                            "description" to cat.highlight,
                            "requirements" to cat.scheduleInfo,
                            "status" to AccountStatus.ACTIVE.name,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                // Preserve existing maintenance/WhatsApp configuration if appSettings/main already exists
                val mergedSettings = mutableMapOf<String, Any>(
                    "timezone" to (existingAppSnap.getString("timezone")?.takeIf { it.isNotBlank() } ?: LimaTime.ZONE_ID),
                    "academyName" to (existingAppSnap.getString("academyName")?.takeIf { it.isNotBlank() } ?: PublicCatalog.SHORT_NAME),
                    "primaryPhone" to (existingAppSnap.getString("primaryPhone")?.takeIf { it.isNotBlank() } ?: PublicCatalog.WHATSAPP_NUMBER_DISPLAY),
                    "pushConfigured" to (existingAppSnap.getBoolean("pushConfigured") ?: false),
                    "emailConfigured" to (existingAppSnap.getBoolean("emailConfigured") ?: false),
                    "maintenanceEnabled" to (existingAppSnap.getBoolean("maintenanceEnabled") ?: false),
                    "maintenanceMessage" to existingAppSnap.getString("maintenanceMessage").orEmpty(),
                    "maintenanceEstimatedReturn" to existingAppSnap.getString("maintenanceEstimatedReturn").orEmpty(),
                    "maintenanceUpdatedByUid" to existingAppSnap.getString("maintenanceUpdatedByUid").orEmpty(),
                    "maintenanceUpdatedByName" to existingAppSnap.getString("maintenanceUpdatedByName").orEmpty(),
                    "whatsappNumber" to existingAppSnap.getString("whatsappNumber").orEmpty(),
                    "whatsappInitialMessage" to existingAppSnap.getString("whatsappInitialMessage").orEmpty(),
                    "officialContactInfo" to existingAppSnap.getString("officialContactInfo").orEmpty(),
                    "updatedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                existingAppSnap.getTimestamp("maintenanceUpdatedAt")?.let { ts ->
                    mergedSettings["maintenanceUpdatedAt"] = ts
                }
                transaction.set(appSettingsRef, mergedSettings)

                if (!existingWebSnap.exists()) {
                    transaction.set(
                        webContentRef,
                        mapOf(
                            "headline" to PublicCatalog.ACADEMY_NAME,
                            "motto" to PublicCatalog.MOTTO,
                            "aboutText" to PublicCatalog.SUB_MOTTO,
                            "contactPhone" to PublicCatalog.WHATSAPP_NUMBER_DISPLAY,
                            "instagramHandle" to PublicCatalog.INSTAGRAM_HANDLE,
                            "venueName" to PublicCatalog.VENUE_NAME,
                            "venueAddress" to PublicCatalog.VENUE_CITY,
                            "scheduleSummary" to PublicCatalog.TRAINING_DAYS,
                            "faqSummary" to PublicCatalog.faqs.joinToString("\n\n") { "${it.question}\n${it.answer}" },
                            "newsSummary" to "Participación en I Cuadrangular Basket Trilce 2024 - Categoría Sub 14.",
                            "published" to true,
                            "updatedByUid" to adminUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                transaction.set(
                    auditRef,
                    mapOf(
                        "actorUid" to adminUid,
                        "actorEmail" to actorEmail,
                        "action" to "INITIALIZE_OFFICIAL_CATALOG",
                        "entityType" to "disciplines",
                        "entityId" to "disc_basquetbol",
                        "previousSummary" to if (existingAppSnap.exists()) "appSettings/main preservado" else "Sin catálogo previo",
                        "newSummary" to "Catálogo oficial inicializado (Básquetbol, 5 categorías, Coliseo Juan Fanning) preservando mantenimiento/WhatsApp",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "disciplines")
            Result.failure(e)
        }
    }
}
