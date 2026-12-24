package com.example.data

import android.content.Context
import com.example.model.AccountStatus
import com.example.model.Category
import com.example.model.ClassSession
import com.example.model.Discipline
import com.example.model.Facility
import com.example.model.PublicCatalog
import com.example.model.ScheduleChangeRequest
import com.example.model.ScheduleTemplate
import com.example.model.SessionStatus
import com.example.model.TrainingGroup
import com.example.model.UserAccount
import com.example.model.UserRole
import com.example.network.BackendApiClient
import com.example.network.BackendApiService
import com.example.network.BackendMappers
import com.example.util.LimaTime
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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
    @Suppress("unused") private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val apiProvider: () -> BackendApiService = { BackendApiClient.service() }
) {
    constructor(context: Context) : this(FirestoreRepoHelpers.openNamedDb(context))

    private fun requireUid(): String = FirestoreRepoHelpers.requireUid(auth)

    private fun parseAgeBounds(ageRangeLabel: String): Pair<Int, Int> {
        val nums = Regex("\\d+").findAll(ageRangeLabel).mapNotNull { it.value.toIntOrNull() }.toList()
        val min = (nums.getOrNull(0) ?: 5).coerceIn(3, 99)
        val max = (nums.getOrNull(1) ?: (min + 4)).coerceIn(min, 99)
        return min to max
    }

    fun observeDisciplines(isAdmin: Boolean): Flow<List<Discipline>> =
        FirestoreRepoHelpers.observeRest("academy", "disciplines") {
            val res = if (auth.currentUser == null) {
                FirestoreRepoHelpers.callApi { apiProvider().getPublicDisciplines() }
            } else {
                FirestoreRepoHelpers.callApi { apiProvider().getDisciplines() }
            }
            val list = res.items.map(BackendMappers::toDiscipline)
            if (isAdmin) list else list.filter { it.status == AccountStatus.ACTIVE.name }
        }

    fun observeCategories(isAdmin: Boolean): Flow<List<Category>> =
        FirestoreRepoHelpers.observeRest("academy", "categories") {
            val res = if (auth.currentUser == null) {
                FirestoreRepoHelpers.callApi { apiProvider().getPublicCategories() }
            } else {
                FirestoreRepoHelpers.callApi { apiProvider().getCategories() }
            }
            val list = res.items.map(BackendMappers::toCategory)
            if (isAdmin) list else list.filter { it.status == AccountStatus.ACTIVE.name }
        }

    fun observeFacilities(isAdmin: Boolean): Flow<List<Facility>> =
        FirestoreRepoHelpers.observeRest("academy", "facilities") {
            val res = if (auth.currentUser == null) {
                FirestoreRepoHelpers.callApi { apiProvider().getPublicFacilities() }
            } else {
                FirestoreRepoHelpers.callApi { apiProvider().getFacilities() }
            }
            val list = res.items.map(BackendMappers::toFacility)
            if (isAdmin) list else list.filter { it.status == AccountStatus.ACTIVE.name }
        }

    fun observeGroups(role: UserRole, @Suppress("unused") uid: String): Flow<List<TrainingGroup>> = when {
        role == UserRole.GUEST -> flowOf(emptyList())
        else -> FirestoreRepoHelpers.observeRest("academy", "groups") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getGroups() }.items.map(BackendMappers::toTrainingGroup)
        }
    }

    fun observeScheduleTemplates(role: UserRole, @Suppress("unused") uid: String): Flow<List<ScheduleTemplate>> = when {
        role == UserRole.GUEST -> flowOf(emptyList())
        else -> FirestoreRepoHelpers.observeRest("schedules", "templates") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getScheduleTemplates() }
                .items
                .map(BackendMappers::toScheduleTemplate)
                .let { list -> if (role.isAdminAccess) list else list.filter { it.status == "ACTIVE" } }
        }
    }

    fun observeClassSessions(role: UserRole, @Suppress("unused") uid: String): Flow<List<ClassSession>> = when {
        role == UserRole.GUEST -> flowOf(emptyList())
        else -> FirestoreRepoHelpers.observeRest("schedules", "sessions") {
            requireUid()
            FirestoreRepoHelpers.callApi { apiProvider().getClassSessions() }.items.map(BackendMappers::toClassSession)
        }
    }

    fun observeScheduleChangeRequests(role: UserRole, @Suppress("unused") uid: String): Flow<List<ScheduleChangeRequest>> =
        if (!role.isAdminAccess && role != UserRole.TEACHER) {
            flowOf(emptyList())
        } else {
            FirestoreRepoHelpers.observeRest("schedules", "change_requests") {
                requireUid()
                FirestoreRepoHelpers.callApi { apiProvider().getScheduleChangeRequests() }
                    .items
                    .map(BackendMappers::toScheduleChangeRequest)
            }
        }

    suspend fun saveDiscipline(
        name: String,
        description: String,
        publicInfo: String,
        existingId: String = ""
    ): Result<Unit> {
        if (name.trim().length < 2) return Result.failure(IllegalArgumentException("Nombre muy corto."))
        val id = existingId.ifBlank { FirestoreRepoHelpers.newId("disc") }
        return try {
            requireUid()
            val mergedDesc = listOf(description.trim(), publicInfo.trim())
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" · ")
                .take(1000)
            val cleanName = name.trim().take(120)
            FirestoreRepoHelpers.callApi("academy", "disciplines") {
                apiProvider().upsertDiscipline(
                    mapOf(
                        "id" to id,
                        "name" to cleanName,
                        "slug" to buildDisciplineSlug(cleanName, id),
                        "description" to mergedDesc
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

    suspend fun saveCategory(
        name: String,
        ageRangeLabel: String,
        description: String,
        @Suppress("unused") requirements: String,
        existingId: String = ""
    ): Result<Unit> {
        if (name.trim().length < 2) return Result.failure(IllegalArgumentException("Nombre requerido."))
        val id = existingId.ifBlank { FirestoreRepoHelpers.newId("cat") }
        return try {
            requireUid()
            val (minAge, maxAge) = parseAgeBounds(ageRangeLabel)
            val gender = when {
                description.contains("FEM", ignoreCase = true) -> "FEMENINO"
                description.contains("MASC", ignoreCase = true) -> "MASCULINO"
                else -> "MIXTO"
            }
            FirestoreRepoHelpers.callApi("academy", "categories") {
                apiProvider().createCategory(
                    mapOf(
                        "id" to id,
                        "name" to name.trim().take(120),
                        "minAge" to minAge,
                        "maxAge" to maxAge,
                        "gender" to gender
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

    suspend fun saveFacility(
        name: String,
        address: String,
        district: String,
        capacity: Long,
        existingId: String = ""
    ): Result<Unit> {
        if (name.trim().length < 2 || address.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Nombre y dirección son obligatorios."))
        }
        val id = existingId.ifBlank { FirestoreRepoHelpers.newId("fac") }
        return try {
            requireUid()
            val safeCapacity = capacity.coerceIn(1L, 5000L).toInt()
            FirestoreRepoHelpers.callApi("academy", "facilities") {
                apiProvider().createFacility(
                    mapOf(
                        "id" to id,
                        "name" to name.trim().take(140),
                        "address" to address.trim().take(240),
                        "city" to district.trim().ifBlank { "Lambayeque" }.take(80),
                        "capacity" to safeCapacity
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

    suspend fun saveGroup(
        name: String,
        disciplineId: String,
        categoryId: String,
        coachUid: String,
        @Suppress("unused") coachName: String,
        facilityId: String,
        @Suppress("unused") facilityName: String,
        capacity: Long,
        @Suppress("unused") studentUids: List<String> = emptyList(),
        existingId: String = "",
        status: String = AccountStatus.ACTIVE.name,
        @Suppress("unused") expectedUpdatedAtSeconds: Long? = null
    ): Result<Unit> {
        val cleanName = name.trim()
        val cleanDiscId = disciplineId.trim()
        val cleanCatId = categoryId.trim()
        val cleanCoachUid = coachUid.trim()
        val cleanFacilityId = facilityId.trim()
        val isInactive = status.trim().equals("INACTIVE", ignoreCase = true)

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
        val safeCapacity = capacity.coerceIn(1L, 200L).toInt()
        val id = existingId.ifBlank { FirestoreRepoHelpers.newId("grp") }
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("academy", "groups") {
                apiProvider().createGroup(
                    mapOf(
                        "id" to id,
                        "name" to cleanName,
                        "disciplineId" to cleanDiscId,
                        "categoryId" to cleanCatId,
                        "facilityId" to cleanFacilityId,
                        "teacherUid" to cleanCoachUid,
                        "maxCapacity" to safeCapacity
                    )
                )
            }
            if (isInactive) {
                FirestoreRepoHelpers.callApi("academy", "groups") {
                    apiProvider().updateGroupStatus(id, mapOf("active" to false))
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setGroupStatus(groupId: String, @Suppress("unused") groupName: String, active: Boolean): Result<Unit> {
        val cleanId = groupId.trim()
        if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("ID de grupo inválido."))
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("academy", "groups") {
                apiProvider().updateGroupStatus(cleanId, mapOf("active" to active))
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
        val id = template.id.ifBlank { FirestoreRepoHelpers.newId("tpl") }
        return try {
            requireUid()
            val body = mutableMapOf<String, Any?>(
                "id" to id,
                "groupId" to template.groupId,
                "dayOfWeek" to template.dayOfWeek.toInt().coerceIn(1, 7),
                "startTime" to BackendMappers.formatMinutesHhMm(template.startMinutes),
                "endTime" to BackendMappers.formatMinutesHhMm(template.endMinutes)
            )
            if (template.facilityId.isNotBlank()) body["facilityId"] = template.facilityId
            if (template.coachUid.isNotBlank()) body["teacherUid"] = template.coachUid
            FirestoreRepoHelpers.callApi("schedules", "templates") {
                apiProvider().createScheduleTemplate(body)
            }
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveClassSession(
        session: ClassSession,
        existingSessions: List<ClassSession>,
        overrideWithJustification: String? = null,
        @Suppress("unused") expectedUpdatedAtSeconds: Long? = null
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
        return try {
            requireUid()
            val startStr = BackendMappers.formatMinutesHhMm(session.startMinutes)
            val endStr = BackendMappers.formatMinutesHhMm(session.endMinutes)
            if (session.id.isBlank()) {
                val notes = listOf(session.notes, overrideWithJustification?.let { "Autorizado: $it" })
                    .filter { !it.isNullOrBlank() }
                    .joinToString(" | ")
                    .take(200)
                val body = mutableMapOf<String, Any?>(
                    "groupId" to session.groupId,
                    "sessionDate" to session.sessionDate.take(10),
                    "startTime" to startStr,
                    "endTime" to endStr,
                    "topic" to notes
                )
                if (session.facilityId.isNotBlank()) body["facilityId"] = session.facilityId
                val resp = FirestoreRepoHelpers.callApi("schedules", "sessions") {
                    apiProvider().createClassSession(body)
                }
                Result.success(BackendMappers.str(resp.item, "id").ifBlank { "sess_created" })
            } else {
                val reason = (overrideWithJustification?.trim().orEmpty().ifBlank { session.notes.trim() })
                    .ifBlank { "Actualización de sesión" }
                    .take(300)
                FirestoreRepoHelpers.callApi("schedules", "sessions") {
                    apiProvider().rescheduleClassSession(
                        session.id,
                        mapOf(
                            "sessionDate" to session.sessionDate.take(10),
                            "startTime" to startStr,
                            "endTime" to endStr,
                            "reason" to if (reason.length >= 3) reason else "Actualización administrativa"
                        )
                    )
                }
                if (session.parsedStatus == SessionStatus.CANCELLED) {
                    FirestoreRepoHelpers.callApi("schedules", "sessions") {
                        apiProvider().cancelClassSession(
                            session.id,
                            mapOf("reason" to session.cancelReason.trim().ifBlank { reason }.padEnd(3, '.'))
                        )
                    }
                } else if (session.parsedStatus in listOf(SessionStatus.IN_PROGRESS, SessionStatus.FINISHED)) {
                    val apiStatus = if (session.parsedStatus == SessionStatus.FINISHED) "COMPLETED" else session.parsedStatus.name
                    FirestoreRepoHelpers.callApi("schedules", "sessions") {
                        apiProvider().updateClassSessionStatus(
                            session.id,
                            mapOf("status" to apiStatus)
                        )
                    }
                }
                Result.success(session.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateSessionsFromTemplates(
        templates: List<ScheduleTemplate>,
        @Suppress("unused") groups: List<TrainingGroup>,
        existingSessions: List<ClassSession>,
        daysAhead: Int = 14
    ): Result<Int> {
        return try {
            requireUid()
            val pending = mutableListOf<Map<String, Any?>>()
            for (offset in 0 until daysAhead) {
                val dateStr = LimaTime.dateStrOffset(offset)
                val dayIso = LimaTime.dayOfWeekIso(dateStr)
                templates.filter { it.status == "ACTIVE" && it.dayOfWeek.toInt() == dayIso }.forEach { tpl ->
                    val alreadyExists = existingSessions.any {
                        (it.templateId == tpl.id || it.groupId == tpl.groupId) &&
                            it.sessionDate == dateStr &&
                            it.startMinutes == tpl.startMinutes
                    }
                    if (!alreadyExists) {
                        val entry = mutableMapOf<String, Any?>(
                            "templateId" to tpl.id,
                            "groupId" to tpl.groupId,
                            "sessionDate" to dateStr,
                            "startTime" to BackendMappers.formatMinutesHhMm(tpl.startMinutes),
                            "endTime" to BackendMappers.formatMinutesHhMm(tpl.endMinutes)
                        )
                        if (tpl.facilityId.isNotBlank()) entry["facilityId"] = tpl.facilityId
                        if (tpl.coachUid.isNotBlank()) entry["teacherUid"] = tpl.coachUid
                        pending += entry
                    }
                }
            }
            var totalCreated = 0
            pending.chunked(200).forEach { chunk ->
                val resp = FirestoreRepoHelpers.callApi("schedules", "sessions") {
                    apiProvider().generateClassSessions(mapOf("sessions" to chunk))
                }
                totalCreated += BackendMappers.lng(resp, "created", default = 0L).toInt()
            }
            Result.success(totalCreated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cancelSessionsAtomically(
        sessions: List<ClassSession>,
        reason: String,
        additionalInfo: String,
        requiresMandatoryAck: Boolean,
        @Suppress("unused") allUsers: List<UserAccount>
    ): Result<Int> {
        if (sessions.isEmpty()) return Result.failure(IllegalArgumentException("Selecciona al menos una sesión."))
        if (reason.trim().length < 2) return Result.failure(IllegalArgumentException("El motivo de cancelación es obligatorio."))
        val safeReason = reason.trim().let { if (it.length >= 3) it else "$it." }.take(300)
        return try {
            requireUid()
            val affectedUids = linkedSetOf<String>()
            val groupNames = sessions.map { it.groupName }.filter { it.isNotBlank() }.distinct().joinToString(", ").ifBlank { "Grupo" }
            val datesLabel = sessions.map { it.sessionDate }.filter { it.isNotBlank() }.distinct().joinToString(", ")

            sessions.forEach { sess ->
                FirestoreRepoHelpers.callApi("schedules", "sessions") {
                    apiProvider().cancelClassSession(sess.id, mapOf("reason" to safeReason))
                }
                if (sess.coachUid.isNotBlank()) affectedUids.add(sess.coachUid)
                affectedUids.addAll(sess.participantUids.filter { it.isNotBlank() })
            }

            val title = "Suspensión de clase: $groupNames".take(160)
            val body = buildString {
                append("Se informa la suspensión de entrenamiento(s) para $groupNames en fecha(s): $datesLabel.\n\n")
                append("Motivo: ${reason.trim()}.\n")
                if (additionalInfo.isNotBlank()) {
                    append("\nInformación adicional: ${additionalInfo.trim()}")
                }
            }.take(4000)

            runCatching {
                FirestoreRepoHelpers.callApi("notifications", "announcements") {
                    apiProvider().createAnnouncement(
                        mapOf(
                            "title" to title,
                            "body" to body,
                            "audienceRole" to "ALL",
                            "groupId" to sessions.first().groupId.ifBlank { null },
                            "priority" to if (requiresMandatoryAck) "URGENT" else "HIGH",
                            "requireAcknowledgement" to requiresMandatoryAck
                        )
                    )
                }
            }

            if (affectedUids.isNotEmpty()) {
                runCatching {
                    FirestoreRepoHelpers.callApi("notifications", "inbox") {
                        apiProvider().dispatchNotifications(
                            mapOf(
                                "targetUids" to affectedUids.toList().take(200),
                                "category" to "SCHEDULE",
                                "title" to title,
                                "body" to "Se canceló únicamente la sesión de $groupNames ($datesLabel). Motivo: $safeReason".take(1000),
                                "referenceType" to "classSessions",
                                "referenceId" to sessions.first().id
                            )
                        )
                    }
                }
            }

            Result.success(sessions.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun requestScheduleChange(
        session: ClassSession,
        proposedDate: String,
        proposedStartMinutes: Int,
        proposedEndMinutes: Int,
        reason: String,
        @Suppress("unused") coachName: String
    ): Result<Unit> {
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Describe el motivo del cambio."))
        if (proposedStartMinutes >= proposedEndMinutes) return Result.failure(IllegalArgumentException("Horario inválido."))
        return try {
            requireUid()
            val body = mutableMapOf<String, Any?>(
                "sessionId" to session.id,
                "requestedStartTime" to BackendMappers.formatMinutesHhMm(proposedStartMinutes.toLong()),
                "reason" to reason.trim().take(300)
            )
            if (proposedDate.trim().length >= 10) {
                body["requestedDate"] = proposedDate.trim().take(10)
            }
            FirestoreRepoHelpers.callApi("schedules", "change_requests") {
                apiProvider().createScheduleChangeRequest(body)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateSessionStatus(
        session: ClassSession,
        newStatus: SessionStatus,
        @Suppress("unused") notes: String = session.notes,
        cancelReason: String = session.cancelReason
    ): Result<Unit> {
        if (session.id.isBlank()) return Result.failure(IllegalArgumentException("Sesión inválida."))
        if (newStatus == SessionStatus.CANCELLED && cancelReason.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Indica un motivo para cancelar la sesión."))
        }
        return try {
            requireUid()
            if (newStatus == SessionStatus.CANCELLED) {
                val safeReason = cancelReason.trim().let { if (it.length >= 3) it else "$it." }.take(300)
                FirestoreRepoHelpers.callApi("schedules", "sessions") {
                    apiProvider().cancelClassSession(session.id, mapOf("reason" to safeReason))
                }
            } else {
                val apiStatus = when (newStatus) {
                    SessionStatus.MODIFIED -> "SCHEDULED"
                    SessionStatus.FINISHED -> "COMPLETED"
                    SessionStatus.SCHEDULED,
                    SessionStatus.IN_PROGRESS,
                    SessionStatus.CANCELLED -> newStatus.name
                }
                FirestoreRepoHelpers.callApi("schedules", "sessions") {
                    apiProvider().updateClassSessionStatus(session.id, mapOf("status" to apiStatus))
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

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
            requireUid()
            val cleanDate = newDate.trim()
            val cleanReason = reason.trim().take(280)
            FirestoreRepoHelpers.callApi("schedules", "sessions") {
                apiProvider().rescheduleClassSession(
                    original.id,
                    mapOf(
                        "sessionDate" to cleanDate,
                        "startTime" to BackendMappers.formatMinutesHhMm(newStartMinutes.toLong()),
                        "endTime" to BackendMappers.formatMinutesHhMm(newEndMinutes.toLong()),
                        "reason" to cleanReason
                    )
                )
            }
            val recipients = buildSet {
                if (original.coachUid.isNotBlank()) add(original.coachUid)
                addAll(original.participantUids.filter { it.isNotBlank() })
            }.toList().take(100)
            if (recipients.isNotEmpty()) {
                runCatching {
                    FirestoreRepoHelpers.callApi("notifications", "inbox") {
                        apiProvider().dispatchNotifications(
                            mapOf(
                                "targetUids" to recipients,
                                "category" to "SCHEDULE",
                                "title" to "Sesión reprogramada: ${original.groupName}".take(160),
                                "body" to "La sesión del ${original.sessionDate} pasó al $cleanDate (${LimaTime.formatRange12h(newStartMinutes, newEndMinutes)}). Motivo: $cleanReason".take(1000),
                                "referenceType" to "classSessions",
                                "referenceId" to original.id
                            )
                        )
                    }
                }
            }
            Result.success(original.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reviewScheduleChangeRequest(request: ScheduleChangeRequest, approve: Boolean): Result<Unit> {
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("schedules", "change_requests", "sessions") {
                apiProvider().reviewScheduleChangeRequest(request.id, mapOf("approve" to approve))
            }
            if (approve && request.sessionId.isNotBlank() && request.proposedDate.trim().length >= 10) {
                val endMin = if (request.proposedEndMinutes > request.proposedStartMinutes) {
                    request.proposedEndMinutes
                } else {
                    (request.proposedStartMinutes + 60L).coerceAtMost(1439L)
                }
                runCatching {
                    FirestoreRepoHelpers.callApi("schedules", "sessions") {
                        apiProvider().rescheduleClassSession(
                            request.sessionId,
                            mapOf(
                                "sessionDate" to request.proposedDate.trim().take(10),
                                "startTime" to BackendMappers.formatMinutesHhMm(request.proposedStartMinutes),
                                "endTime" to BackendMappers.formatMinutesHhMm(endMin),
                                "reason" to request.reason.trim().ifBlank { "Solicitud de cambio aprobada" }.padEnd(3, '.').take(300)
                            )
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun initializeOfficialAcademyCatalog(): Result<Unit> {
        return try {
            requireUid()
            FirestoreRepoHelpers.callApi("academy", "disciplines", "categories") {
                apiProvider().initCatalog()
            }
            runCatching {
                FirestoreRepoHelpers.callApi("academy", "disciplines") {
                    apiProvider().upsertDiscipline(
                        mapOf(
                            "id" to "disc_basquetbol",
                            "name" to "Básquetbol",
                            "slug" to "basquetbol",
                            "description" to "Formación integral en básquetbol: técnica, condición física, táctica y valores."
                        )
                    )
                }
                FirestoreRepoHelpers.callApi("academy", "facilities") {
                    apiProvider().createFacility(
                        mapOf(
                            "id" to "fac_juan_fanning",
                            "name" to PublicCatalog.VENUE_NAME,
                            "address" to "Lambayeque",
                            "city" to "Lambayeque",
                            "capacity" to 120
                        )
                    )
                }
                val catIds = listOf("cat_baby_basket", "cat_mini_basket", "cat_infantiles", "cat_cadetes", "cat_u21_u23")
                PublicCatalog.categories.forEachIndexed { index, cat ->
                    val (minAge, maxAge) = parseAgeBounds(cat.ageRange)
                    val _cat = FirestoreRepoHelpers.callApi("academy", "categories") {
                        apiProvider().createCategory(
                            mapOf(
                                "id" to catIds[index],
                                "disciplineId" to "disc_basquetbol",
                                "name" to cat.name,
                                "minAge" to minAge,
                                "maxAge" to maxAge,
                                "gender" to "MIXTO"
                            )
                        )
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")

        internal fun buildDisciplineSlug(name: String, fallbackId: String = ""): String {
            fun normalizeCandidate(raw: String): String {
                val decomposed = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
                val ascii = DIACRITICS_REGEX.replace(decomposed, "").lowercase()
                return NON_ALNUM_REGEX.replace(ascii, "-").trim('-')
            }
            val fromName = normalizeCandidate(name)
            val candidate = if (fromName.length >= 2) fromName else normalizeCandidate(fallbackId)
            return candidate.ifBlank { "disciplina" }.padEnd(2, 'x').take(80)
        }
    }
}
