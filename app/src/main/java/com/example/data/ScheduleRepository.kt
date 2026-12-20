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
import com.example.model.NotificationCategory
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

    fun observeGroups(role: UserRole, uid: String): Flow<List<TrainingGroup>> = when {
        role.isAdminAccess -> observeQuery("groups") { db.collection("groups") }
        role == UserRole.TEACHER -> observeQuery("groups") { db.collection("groups").whereEqualTo("coachUid", uid) }
        role == UserRole.STUDENT -> observeQuery("groups") { db.collection("groups").whereArrayContains("studentUids", uid) }
        else -> kotlinx.coroutines.flow.flowOf(emptyList())
    }

    fun observeScheduleTemplates(role: UserRole, uid: String): Flow<List<ScheduleTemplate>> = when {
        role.isAdminAccess -> observeQuery("scheduleTemplates") { db.collection("scheduleTemplates") }
        role == UserRole.TEACHER -> observeQuery("scheduleTemplates") { db.collection("scheduleTemplates").whereEqualTo("coachUid", uid) }
        role == UserRole.STUDENT -> observeQuery("scheduleTemplates") { db.collection("scheduleTemplates").whereEqualTo("status", "ACTIVE") }
        else -> kotlinx.coroutines.flow.flowOf(emptyList())
    }

    fun observeClassSessions(role: UserRole, uid: String): Flow<List<ClassSession>> = when {
        role.isAdminAccess -> observeQuery("classSessions") { db.collection("classSessions") }
        role == UserRole.TEACHER -> observeQuery("classSessions") { db.collection("classSessions").whereEqualTo("coachUid", uid) }
        role == UserRole.STUDENT -> observeQuery("classSessions") { db.collection("classSessions").whereArrayContains("participantUids", uid) }
        else -> kotlinx.coroutines.flow.flowOf(emptyList())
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
        existingId: String = "",
        status: String = AccountStatus.ACTIVE.name,
        expectedUpdatedAtSeconds: Long? = null
    ): Result<Unit> {
        val cleanName = name.trim()
        val cleanDiscId = disciplineId.trim()
        val cleanCatId = categoryId.trim()
        val cleanCoachUid = coachUid.trim()
        val cleanFacilityId = facilityId.trim()
        val normalizedStatus = if (status.trim().uppercase() == "INACTIVE") "INACTIVE" else AccountStatus.ACTIVE.name

        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("El nombre del grupo debe tener al menos 2 caracteres."))
        }
        if (cleanDiscId.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes seleccionar una disciplina (inicializa el catálogo oficial si está vacío)."))
        }
        if (cleanCatId.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes seleccionar una categoría."))
        }
        if (cleanCoachUid.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes asignar un profesor responsable."))
        }
        if (cleanFacilityId.isBlank()) {
            return Result.failure(IllegalArgumentException("Debes seleccionar una instalación / cancha."))
        }
        val safeCapacity = capacity.coerceIn(1L, 200L)
        val safeStudents = studentUids.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(100)

        val id = existingId.ifBlank { newId("grp") }
        return try {
            val uid = requireUid()
            val groupRef = db.collection("groups").document(id)
            val logRef = db.collection("auditLogs").document(newId("log"))
            if (existingId.isBlank()) {
                val batch = db.batch()
                batch.set(
                    groupRef,
                    mapOf(
                        "name" to cleanName,
                        "disciplineId" to cleanDiscId,
                        "categoryId" to cleanCatId,
                        "coachUid" to cleanCoachUid,
                        "coachName" to coachName.trim(),
                        "facilityId" to cleanFacilityId,
                        "facilityName" to facilityName.trim(),
                        "capacity" to safeCapacity,
                        "studentUids" to safeStudents,
                        "status" to normalizedStatus,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = uid,
                        action = "CREATE_GROUP",
                        entityType = "groups",
                        entityId = id,
                        newSummary = "Grupo $cleanName ($normalizedStatus) · Coach: ${coachName.trim()}"
                    )
                )
                batch.commit().await()
            } else {
                db.runTransaction { tx ->
                    val snap = tx.get(groupRef)
                    if (!snap.exists()) throw IllegalStateException("El grupo ya no existe.")
                    val actualSeconds = snap.getTimestamp("updatedAt")?.seconds
                    if (com.example.util.SyncAndConflictPolicy.hasTimestampConflict(expectedUpdatedAtSeconds, actualSeconds)) {
                        throw com.example.util.OptimisticConflictException(
                            "El grupo fue modificado por otro administrador. Recarga los datos antes de guardar."
                        )
                    }
                    val prevName = snap.getString("name").orEmpty()
                    val prevStatus = snap.getString("status").orEmpty()
                    val prevCoach = snap.getString("coachName").orEmpty()
                    tx.update(
                        groupRef,
                        mapOf(
                            "name" to cleanName,
                            "disciplineId" to cleanDiscId,
                            "categoryId" to cleanCatId,
                            "coachUid" to cleanCoachUid,
                            "coachName" to coachName.trim(),
                            "facilityId" to cleanFacilityId,
                            "facilityName" to facilityName.trim(),
                            "capacity" to safeCapacity,
                            "studentUids" to safeStudents,
                            "status" to normalizedStatus,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        logRef,
                        FirestoreRepoHelpers.auditPayload(
                            auth = auth,
                            actorUid = uid,
                            action = "UPDATE_GROUP",
                            entityType = "groups",
                            entityId = id,
                            previousSummary = "$prevName · $prevStatus · $prevCoach",
                            newSummary = "Grupo $cleanName ($normalizedStatus) · Coach: ${coachName.trim()}"
                        )
                    )
                }.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "groups/$id")
            Result.failure(e)
        }
    }

    suspend fun setGroupStatus(groupId: String, groupName: String, active: Boolean): Result<Unit> {
        val cleanId = groupId.trim()
        if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("ID de grupo inválido."))
        val newStatus = if (active) AccountStatus.ACTIVE.name else "INACTIVE"
        return try {
            val uid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            batch.update(
                db.collection("groups").document(cleanId),
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to uid,
                    "actorEmail" to actorEmail,
                    "action" to "SET_GROUP_STATUS",
                    "entityType" to "groups",
                    "entityId" to cleanId,
                    "newSummary" to "Grupo ${groupName.trim()} -> $newStatus",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "groups/$cleanId")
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
        overrideWithJustification: String? = null,
        expectedUpdatedAtSeconds: Long? = null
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
            val notes = listOf(session.notes, overrideWithJustification?.let { "Autorizado: $it" })
                .filter { !it.isNullOrBlank() }
                .joinToString(" | ")
            val sessRef = db.collection("classSessions").document(id)
            val logRef = db.collection("auditLogs").document(newId("log"))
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
                val batch = db.batch()
                batch.set(sessRef, payload)
                batch.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = uid,
                        action = "CREATE_SESSION",
                        entityType = "classSessions",
                        entityId = id,
                        newSummary = "${session.groupName} (${session.sessionDate})"
                    )
                )
                batch.commit().await()
            } else {
                val excRef = db.collection("scheduleExceptions").document(newId("exc"))
                db.runTransaction { tx ->
                    val snap = tx.get(sessRef)
                    if (!snap.exists()) throw IllegalStateException("La sesión ya no existe.")
                    val actualSeconds = snap.getTimestamp("updatedAt")?.seconds
                    if (com.example.util.SyncAndConflictPolicy.hasTimestampConflict(expectedUpdatedAtSeconds, actualSeconds)) {
                        throw com.example.util.OptimisticConflictException(
                            "La sesión fue actualizada por otro usuario. Recarga el calendario antes de guardar."
                        )
                    }
                    val oldDate = snap.getString("sessionDate").orEmpty()
                    val oldStart = (snap.getLong("startMinutes") ?: 0L).toInt()
                    val oldEnd = (snap.getLong("endMinutes") ?: 0L).toInt()
                    val oldFacilityId = snap.getString("facilityId").orEmpty()
                    val oldFacilityName = snap.getString("facilityName").orEmpty()
                    val oldStatus = snap.getString("status").orEmpty()
                    val oldRange = LimaTime.formatRange12h(oldStart, oldEnd)
                    val dateOrTimeChanged = oldDate != session.sessionDate ||
                        oldStart.toLong() != session.startMinutes ||
                        oldEnd.toLong() != session.endMinutes
                    val facilityChanged = oldFacilityId != session.facilityId

                    tx.update(
                        sessRef,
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
                    if (dateOrTimeChanged || facilityChanged) {
                        val excType = if (dateOrTimeChanged) "RESCHEDULED" else "RELOCATED"
                        val excReason = (overrideWithJustification?.trim().orEmpty().ifBlank { notes.trim() })
                            .takeIf { it.length >= 2 }
                            ?.take(300)
                            ?: "Actualización administrativa de sesión"
                        val newRange = LimaTime.formatRange12h(session.startMinutes.toInt(), session.endMinutes.toInt())
                        val excPayload = mutableMapOf<String, Any>(
                            "sessionId" to id,
                            "affectedDate" to oldDate.ifBlank { session.sessionDate },
                            "exceptionType" to excType,
                            "reason" to excReason,
                            "additionalInfo" to "Anterior: $oldDate $oldRange ($oldFacilityName) -> Nuevo: ${session.sessionDate} $newRange (${session.facilityName})".take(400),
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                        val tplId = snap.getString("templateId").orEmpty().ifBlank { session.templateId }
                        if (tplId.isNotBlank()) excPayload["templateId"] = tplId
                        tx.set(excRef, excPayload)
                    }
                    tx.set(
                        logRef,
                        FirestoreRepoHelpers.auditPayload(
                            auth = auth,
                            actorUid = uid,
                            action = "UPDATE_SESSION",
                            entityType = "classSessions",
                            entityId = id,
                            previousSummary = "$oldDate $oldRange $oldFacilityName $oldStatus",
                            newSummary = "${session.groupName} (${session.sessionDate})"
                        )
                    )
                }.await()
            }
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
            val groupById = groups.associateBy { it.id }
            val pending = mutableListOf<Pair<String, Map<String, Any>>>()
            for (offset in 0 until daysAhead) {
                val dateStr = LimaTime.dateStrOffset(offset)
                val dayIso = LimaTime.dayOfWeekIso(dateStr)
                templates.filter { it.status == "ACTIVE" && it.dayOfWeek.toInt() == dayIso }.forEach { tpl ->
                    val alreadyExists = existingSessions.any {
                        it.templateId == tpl.id && it.sessionDate == dateStr
                    }
                    if (!alreadyExists) {
                        val sessionId = FirestoreRepoHelpers.safeDocId("sess", tpl.id, dateStr)
                        val participants = groupById[tpl.groupId]?.studentUids ?: emptyList()
                        pending += sessionId to mapOf(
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
                    }
                }
            }
            val createdCount = pending.size
            if (createdCount > 0) {
                val chunks = pending.chunked(450)
                chunks.forEachIndexed { idx, chunk ->
                    val batch = db.batch()
                    chunk.forEach { (sessionId, payload) ->
                        batch.set(db.collection("classSessions").document(sessionId), payload)
                    }
                    if (idx == chunks.lastIndex) {
                        batch.set(
                            db.collection("auditLogs").document(newId("log")),
                            FirestoreRepoHelpers.auditPayload(
                                auth = auth,
                                actorUid = uid,
                                action = "GENERATE_SESSIONS_BATCH",
                                entityType = "classSessions",
                                entityId = "batch_${LimaTime.todayDateStr()}",
                                newSummary = "Generadas $createdCount sesiones programadas para los próximos $daysAhead días"
                            )
                        )
                    }
                    batch.commit().await()
                }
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

            // Emit deduplicated in-app userNotifications while keeping batch safely below 500 writes
            val primarySession = sessions.first()
            val notifBudget = (460 - sessions.size * 2 - targetUidsList.size - 4).coerceAtLeast(0)
            targetUidsList.take(notifBudget).forEach { targetUid ->
                val dedupeKey = com.example.util.InstitutionalAutomationEngine.buildDedupeKey(
                    com.example.util.InstitutionalEventType.TRAINING_CANCELLED,
                    primarySession.id,
                    targetUid
                )
                batch.set(
                    db.collection("userNotifications").document(dedupeKey),
                    mapOf(
                        "recipientUid" to targetUid,
                        "title" to title.take(160),
                        "message" to "Se canceló únicamente la sesión de $groupNames ($datesLabel). Los demás días no cambian. Motivo: ${reason.trim()}.".take(1000),
                        "category" to NotificationCategory.SCHEDULE_CHANGE.name,
                        "isRead" to false,
                        "relatedEntityType" to "classSessions",
                        "relatedEntityId" to primarySession.id,
                        "eventDateLabel" to primarySession.sessionDate.take(40),
                        "dedupeKey" to dedupeKey,
                        "targetTab" to "agenda",
                        "deepLinkEntityId" to primarySession.id,
                        "createdAt" to FieldValue.serverTimestamp()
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

    suspend fun updateSessionStatus(
        session: ClassSession,
        newStatus: SessionStatus,
        notes: String = session.notes,
        cancelReason: String = session.cancelReason
    ): Result<Unit> {
        if (session.id.isBlank()) return Result.failure(IllegalArgumentException("Sesión inválida."))
        if (newStatus == SessionStatus.CANCELLED && cancelReason.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Indica un motivo para cancelar la sesión."))
        }
        return try {
            val actorUid = requireUid()
            val payload = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "notes" to notes.trim().take(500),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newStatus == SessionStatus.CANCELLED) {
                payload["cancelReason"] = cancelReason.trim().take(300)
            }
            val batch = db.batch()
            batch.update(db.collection("classSessions").document(session.id), payload)
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                FirestoreRepoHelpers.auditPayload(
                    auth = auth,
                    actorUid = actorUid,
                    action = "UPDATE_SESSION_STATUS_${newStatus.name}",
                    entityType = "classSessions",
                    entityId = session.id,
                    previousSummary = session.status,
                    newSummary = "${session.groupName} (${session.sessionDate}) → ${newStatus.spanishLabel}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "classSessions/${session.id}")
            Result.failure(e)
        }
    }

    /**
     * Reschedules a session without deleting the historical record:
     * 1) Marks the original session as MODIFIED with traceability note.
     * 2) Creates a new SCHEDULED session referencing the original session ID inside notes
     *    (keeping Firestore `hasOnly` schema keys compatible) and records a ScheduleException.
     * 3) Dispatches deduplicated `userNotifications` to affected coach and participants.
     */
    suspend fun rescheduleSessionPreservingHistory(
        original: ClassSession,
        newDate: String,
        newStartMinutes: Int,
        newEndMinutes: Int,
        reason: String
    ): Result<String> {
        if (original.id.isBlank()) return Result.failure(IllegalArgumentException("Sesión original inválida."))
        if (newDate.trim().length != 10) return Result.failure(IllegalArgumentException("Fecha inválida (usa YYYY-MM-DD)."))
        if (newStartMinutes !in 0 until 1440 || newEndMinutes !in (newStartMinutes + 1)..1440) {
            return Result.failure(IllegalArgumentException("Horario inválido."))
        }
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Indica el motivo de reprogramación."))
        return try {
            val adminUid = requireUid()
            val newSessionId = newId("sess")
            val cleanDate = newDate.trim()
            val cleanReason = reason.trim().take(280)
            val originalNote = "Reprogramada hacia $cleanDate (ref: $newSessionId). Motivo: $cleanReason".take(500)
            val newNote = "Reprogramada desde ${original.sessionDate} (orig: ${original.id}). $cleanReason".take(500)
            val originalRef = db.collection("classSessions").document(original.id)
            val newRef = db.collection("classSessions").document(newSessionId)
            val excRef = db.collection("scheduleExceptions").document(newId("exc"))
            val logRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                val origSnap = tx.get(originalRef)
                if (!origSnap.exists()) throw IllegalStateException("La sesión original ya no existe.")
                val currentStatus = origSnap.getString("status").orEmpty()
                if (currentStatus == SessionStatus.CANCELLED.name || currentStatus == SessionStatus.MODIFIED.name) {
                    throw com.example.util.OptimisticConflictException(
                        "La sesión ya fue ${if (currentStatus == SessionStatus.CANCELLED.name) "cancelada" else "reprogramada"} previamente."
                    )
                }

                tx.update(
                    originalRef,
                    mapOf(
                        "status" to SessionStatus.MODIFIED.name,
                        "notes" to originalNote,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val newPayload = mutableMapOf<String, Any>(
                    "sessionDate" to cleanDate,
                    "startMinutes" to newStartMinutes.toLong(),
                    "endMinutes" to newEndMinutes.toLong(),
                    "groupId" to original.groupId,
                    "groupName" to original.groupName,
                    "disciplineId" to original.disciplineId,
                    "categoryId" to original.categoryId,
                    "coachUid" to original.coachUid,
                    "coachName" to original.coachName,
                    "facilityId" to original.facilityId,
                    "facilityName" to original.facilityName,
                    "participantUids" to original.participantUids.take(100),
                    "status" to SessionStatus.SCHEDULED.name,
                    "notes" to newNote,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (original.templateId.isNotBlank()) newPayload["templateId"] = original.templateId
                tx.set(newRef, newPayload)

                val excPayload = mutableMapOf<String, Any>(
                    "sessionId" to original.id,
                    "affectedDate" to original.sessionDate,
                    "exceptionType" to "RESCHEDULED",
                    "reason" to cleanReason,
                    "additionalInfo" to "Nueva sesión: $newSessionId · Fecha: $cleanDate · Horario: ${LimaTime.formatRange12h(newStartMinutes, newEndMinutes)}",
                    "createdByUid" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (original.templateId.isNotBlank()) excPayload["templateId"] = original.templateId
                tx.set(excRef, excPayload)

                val recipients = buildSet {
                    if (original.coachUid.isNotBlank()) add(original.coachUid)
                    addAll(original.participantUids)
                }.take(100)
                recipients.forEach { recipientUid ->
                    val dedupeKey = FirestoreRepoHelpers.safeDocId("resched", original.id, newSessionId, recipientUid)
                    tx.set(
                        db.collection("userNotifications").document(dedupeKey),
                        mapOf(
                            "recipientUid" to recipientUid,
                            "title" to "Sesión reprogramada: ${original.groupName}".take(160),
                            "message" to "La sesión del ${original.sessionDate} pasó al $cleanDate (${LimaTime.formatRange12h(newStartMinutes, newEndMinutes)}). Motivo: $cleanReason".take(1000),
                            "category" to NotificationCategory.SCHEDULE_CHANGE.name,
                            "isRead" to false,
                            "relatedEntityType" to "classSessions",
                            "relatedEntityId" to newSessionId,
                            "eventDateLabel" to cleanDate,
                            "dedupeKey" to dedupeKey,
                            "targetTab" to "agenda",
                            "deepLinkEntityId" to newSessionId,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = adminUid,
                        action = "RESCHEDULE_SESSION",
                        entityType = "classSessions",
                        entityId = original.id,
                        previousSummary = "${original.sessionDate} (${currentStatus.ifBlank { original.status }})",
                        newSummary = "Reprogramada ${original.groupName}: ${original.sessionDate} → $cleanDate (nueva $newSessionId)"
                    )
                )
            }.await()
            Result.success(newSessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "classSessions/${original.id}")
            Result.failure(e)
        }
    }

    suspend fun reviewScheduleChangeRequest(request: ScheduleChangeRequest, approve: Boolean): Result<Unit> {
        return try {
            val adminUid = requireUid()
            val reqRef = db.collection("scheduleChangeRequests").document(request.id)
            val sessRef = if (approve) db.collection("classSessions").document(request.sessionId) else null
            val excRef = if (approve) db.collection("scheduleExceptions").document(newId("exc")) else null
            val logRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { tx ->
                val reqSnap = tx.get(reqRef)
                if (!reqSnap.exists()) throw IllegalStateException("La solicitud de cambio ya no existe.")
                val currentReqStatus = reqSnap.getString("status").orEmpty()
                if (currentReqStatus != ChangeRequestStatus.PENDING.name) {
                    throw com.example.util.OptimisticConflictException(
                        "Esta solicitud ya fue revisada ($currentReqStatus)."
                    )
                }
                val sessSnap = sessRef?.let { tx.get(it) }
                if (approve && (sessSnap == null || !sessSnap.exists())) {
                    throw IllegalStateException("La sesión asociada a la solicitud ya no existe.")
                }

                tx.update(
                    reqRef,
                    mapOf(
                        "status" to if (approve) ChangeRequestStatus.APPROVED.name else ChangeRequestStatus.REJECTED.name,
                        "reviewedByUid" to adminUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (approve && sessRef != null && sessSnap != null) {
                    val existingParticipants = (sessSnap.get("participantUids") as? List<*>)
                        ?.mapNotNull { it as? String }
                        .orEmpty()
                    val coachUid = sessSnap.getString("coachUid").orEmpty()
                    val groupName = sessSnap.getString("groupName").orEmpty().ifBlank { "Grupo" }
                    val oldDate = sessSnap.getString("sessionDate").orEmpty()
                    val oldRange = LimaTime.formatRange12h(
                        (sessSnap.getLong("startMinutes") ?: 0L).toInt(),
                        (sessSnap.getLong("endMinutes") ?: 0L).toInt()
                    )
                    val timeRange = LimaTime.formatRange12h(
                        request.proposedStartMinutes.toInt(),
                        request.proposedEndMinutes.toInt()
                    )
                    tx.update(
                        sessRef,
                        mapOf(
                            "sessionDate" to request.proposedDate,
                            "startMinutes" to request.proposedStartMinutes,
                            "endMinutes" to request.proposedEndMinutes,
                            "status" to SessionStatus.MODIFIED.name,
                            "notes" to "Cambio aprobado: ${request.reason}".take(500),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (excRef != null) {
                        val excPayload = mutableMapOf<String, Any>(
                            "sessionId" to request.sessionId,
                            "affectedDate" to oldDate.ifBlank { request.proposedDate },
                            "exceptionType" to "RESCHEDULED",
                            "reason" to request.reason.trim().ifBlank { "Solicitud de cambio aprobada" }.take(300),
                            "additionalInfo" to "Anterior: $oldDate $oldRange -> Nuevo: ${request.proposedDate} $timeRange".take(400),
                            "createdByUid" to adminUid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                        val tplId = sessSnap.getString("templateId").orEmpty()
                        if (tplId.isNotBlank()) excPayload["templateId"] = tplId
                        tx.set(excRef, excPayload)
                    }
                    val recipients = buildSet {
                        if (coachUid.isNotBlank()) add(coachUid)
                        if (request.requestedByUid.isNotBlank()) add(request.requestedByUid)
                        addAll(existingParticipants)
                    }.take(100)
                    recipients.forEach { recipientUid ->
                        val dedupeKey = FirestoreRepoHelpers.safeDocId("chgreq", request.id, recipientUid)
                        tx.set(
                            db.collection("userNotifications").document(dedupeKey),
                            mapOf(
                                "recipientUid" to recipientUid,
                                "title" to "Cambio de horario aprobado: $groupName".take(160),
                                "message" to "Nueva fecha: ${request.proposedDate} ($timeRange). Motivo: ${request.reason}".take(1000),
                                "category" to NotificationCategory.SCHEDULE_CHANGE.name,
                                "isRead" to false,
                                "relatedEntityType" to "classSessions",
                                "relatedEntityId" to request.sessionId,
                                "eventDateLabel" to request.proposedDate.take(40),
                                "dedupeKey" to dedupeKey,
                                "targetTab" to "agenda",
                                "deepLinkEntityId" to request.sessionId,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                } else if (request.requestedByUid.isNotBlank()) {
                    val dedupeKey = FirestoreRepoHelpers.safeDocId("chgreq_rej", request.id, request.requestedByUid)
                    tx.set(
                        db.collection("userNotifications").document(dedupeKey),
                        mapOf(
                            "recipientUid" to request.requestedByUid,
                            "title" to "Solicitud de cambio rechazada",
                            "message" to "La solicitud para ${request.proposedDate} no fue aprobada por administración.",
                            "category" to NotificationCategory.SCHEDULE_CHANGE.name,
                            "isRead" to false,
                            "relatedEntityType" to "scheduleChangeRequests",
                            "relatedEntityId" to request.id,
                            "eventDateLabel" to request.proposedDate.take(40),
                            "dedupeKey" to dedupeKey,
                            "targetTab" to "agenda",
                            "deepLinkEntityId" to request.sessionId,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    logRef,
                    FirestoreRepoHelpers.auditPayload(
                        auth = auth,
                        actorUid = adminUid,
                        action = if (approve) "APPROVE_SCHEDULE_CHANGE" else "REJECT_SCHEDULE_CHANGE",
                        entityType = "scheduleChangeRequests",
                        entityId = request.id,
                        previousSummary = currentReqStatus,
                        newSummary = "Solicitud de ${request.requestedByName} para ${request.proposedDate}: ${if (approve) "APROBADA" else "RECHAZADA"}"
                    )
                )
            }.await()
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
                FirestoreRepoHelpers.preserveAppSettingsExtras(existingAppSnap, mergedSettings)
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
