package com.example.util

import com.example.model.CallUpStatus
import com.example.model.InternalSquadSplit
import com.example.model.LineupSlot
import com.example.model.LineupStatus
import com.example.model.StudentProfile
import com.example.model.TeamCallUp
import com.example.model.TeamLineup
import com.example.model.TrainingGroup
import com.example.model.UserRole
import java.util.Locale

/**
 * Pure deterministic rules for Phase 3 TEAM MANAGEMENT (call-ups, lineups, positions, and
 * balanced internal squad splits).
 */
object LineupEngine {
    fun positionsForDiscipline(disciplineName: String): List<String> {
        val lower = disciplineName.lowercase(Locale.ROOT)
        return when {
            "básquet" in lower || "basquet" in lower || "basket" in lower ->
                listOf("Base", "Escolta", "Alero", "Ala-Pívot", "Pívot")
            "vóley" in lower || "voley" in lower || "volei" in lower || "volley" in lower ->
                listOf("Armador", "Opuesto", "Punta", "Central", "Líbero")
            "futsal" in lower || "fútbol" in lower || "futbol" in lower ->
                listOf("Arquero", "Cierre", "Ala Izquierda", "Ala Derecha", "Pívot")
            else ->
                listOf("Titular 1", "Titular 2", "Titular 3", "Polifuncional", "Apoyo")
        }
    }

    fun defaultMaxStarters(disciplineName: String): Long {
        val lower = disciplineName.lowercase(Locale.ROOT)
        return when {
            "vóley" in lower || "voley" in lower || "volei" in lower || "volley" in lower -> 6L
            "básquet" in lower || "basquet" in lower || "basket" in lower -> 5L
            "futsal" in lower -> 5L
            else -> 5L
        }
    }

    fun validateCallUp(callUp: TeamCallUp, group: TrainingGroup?): String? {
        if (callUp.title.trim().length < 3) return "Indica un título para la convocatoria (mínimo 3 caracteres)."
        if (callUp.groupId.isBlank() || group == null) return "Selecciona un grupo válido."
        if (callUp.participantUids.isEmpty()) return "Selecciona al menos un deportista convocado."
        val distinct = callUp.participantUids.distinct()
        if (distinct.size != callUp.participantUids.size) return "Hay deportistas duplicados en la convocatoria."
        val invalid = callUp.participantUids.firstOrNull { it !in group.studentUids }
        if (invalid != null) return "Solo puedes convocar deportistas pertenecientes al grupo seleccionado."
        return null
    }

    fun validateLineup(lineup: TeamLineup, group: TrainingGroup?): String? {
        if (lineup.title.trim().length < 3) return "Indica un título para la alineación (mínimo 3 caracteres)."
        if (lineup.groupId.isBlank() || group == null) return "Selecciona un grupo válido."
        if (lineup.slots.isEmpty()) return "Agrega al menos un deportista a la alineación."
        val uids = lineup.slots.map { it.studentUid.trim() }
        if (uids.any { it.isBlank() }) return "Todos los espacios de la alineación deben tener un deportista válido."
        if (uids.distinct().size != uids.size) return "Un deportista no puede estar repetido entre titulares y suplentes."
        val max = lineup.maxStarters.coerceIn(1L, 15L)
        val startersCount = lineup.slots.count { it.isStarter }.toLong()
        if (startersCount < 1L) return "Debes asignar al menos 1 titular."
        if (startersCount > max) return "No puedes superar el máximo de $max titulares."
        val outOfGroup = uids.firstOrNull { it !in group.studentUids }
        if (outOfGroup != null) return "Todos los deportistas deben pertenecer al grupo seleccionado."
        return null
    }

    fun toggleStarter(slots: List<LineupSlot>, studentUid: String, maxStarters: Long): List<LineupSlot> {
        val target = slots.firstOrNull { it.studentUid == studentUid } ?: return slots
        val startersNow = slots.count { it.isStarter }.toLong()
        if (!target.isStarter && startersNow >= maxStarters.coerceAtLeast(1L)) {
            return slots
        }
        return slots.map {
            if (it.studentUid == studentUid) it.copy(isStarter = !it.isStarter) else it
        }
    }

    fun splitIntoInternalSquads(students: List<StudentProfile>): InternalSquadSplit {
        val ordered = students.distinctBy { it.userId.ifBlank { it.id } }
            .sortedBy { it.fullName.lowercase(Locale.ROOT) }
        val squadA = mutableListOf<StudentProfile>()
        val squadB = mutableListOf<StudentProfile>()
        // Snake order (0->A, 1->B, 2->B, 3->A) balances pairs evenly.
        ordered.forEachIndexed { idx, s ->
            val mod = idx % 4
            if (mod == 0 || mod == 3) squadA.add(s) else squadB.add(s)
        }
        return InternalSquadSplit(squadA, squadB)
    }

    fun canStudentViewCallUp(role: UserRole, uid: String, callUp: TeamCallUp): Boolean =
        role == UserRole.STUDENT &&
            (callUp.parsedStatus == CallUpStatus.PUBLISHED ||
                callUp.parsedStatus == CallUpStatus.CONFIRMED ||
                callUp.parsedStatus == CallUpStatus.COMPLETED) &&
            uid in callUp.participantUids

    fun canStudentViewLineup(role: UserRole, uid: String, lineup: TeamLineup): Boolean =
        role == UserRole.STUDENT &&
            lineup.parsedStatus == LineupStatus.PUBLISHED &&
            uid in lineup.participantUids
}
