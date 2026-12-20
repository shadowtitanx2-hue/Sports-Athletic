package com.example.util

import com.example.model.AcademyChallenge
import com.example.model.SportsTvContentType
import com.example.model.SportsTvItem
import com.example.model.SportsTvVisibility
import com.example.model.StudentAchievement
import com.example.model.UserRole
import java.util.Locale

/**
 * Pure deterministic safety and visibility engine for Phase 5 (Achievements & Hall of Fame),
 * Phase 6 (Academy Challenge), and Phase 7 (SPORTS TV).
 * Strictly blocks physical-trait / appearance scoring, dangerous diets, extreme weight-loss,
 * medical claims, and real audiovisual streaming of minors.
 */
object EngagementEngine {
    private val prohibitedTerms = listOf(
        "dieta extrema", "ayuno", "sin comer", "bajar de peso", "perder peso", "adelgazar",
        "gordo", "gorda", "flaco", "flaca", "obeso", "obesa", "imc", "bmi",
        "guapo", "guapa", "bonito", "bonita", "feo", "fea", "piel", "moreno", "blanco",
        "altura", "estatura", "enano", "cabello", "cuerpo perfecto", "aspecto físico",
        "quemagrasa", "pastilla", "suplemento", "esteroides", "deshidrat", "no tomar agua",
        "sin descanso", "hasta desmayar", "diagnóstico", "receta", "medicamento"
    )

    fun containsUnsafeContent(vararg texts: String): Boolean {
        val joined = texts.joinToString(" ").lowercase(Locale.ROOT)
        return prohibitedTerms.any { it in joined }
    }

    fun validateAchievementProposal(title: String, description: String): String? {
        if (title.trim().length < 3) return "El título del logro debe tener al menos 3 caracteres."
        if (containsUnsafeContent(title, description)) {
            return "Por seguridad y ética deportiva, los logros solo pueden reconocer mérito deportivo, asistencia, constancia u objetivos formativos (no rasgos físicos ni temas médicos)."
        }
        return null
    }

    fun validateChallenge(c: AcademyChallenge): String? {
        if (c.title.trim().length < 3) return "El título del reto debe tener al menos 3 caracteres."
        if (c.targetValue <= 0.0) return "La meta del reto debe ser mayor a 0."
        if (containsUnsafeContent(c.title, c.description, c.targetMetric, c.rewardTitle)) {
            return "Por protección de menores, no se permiten retos con dietas restrictivas, pérdida de peso, privación de descanso o rasgos físicos."
        }
        return null
    }

    fun isSafeHttpsUrl(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty()) return true
        if (SyncAndConflictPolicy.isBase64OrDataUri(clean)) return false
        return clean.startsWith("https://", ignoreCase = true) && clean.length >= 12 && !clean.contains(" ")
    }

    fun validateSportsTvItem(item: SportsTvItem, isAdmin: Boolean): String? {
        if (item.title.trim().length < 3) return "El título debe tener al menos 3 caracteres."
        if (SyncAndConflictPolicy.isBase64OrDataUri(item.externalUrl) ||
            SyncAndConflictPolicy.isBase64OrDataUri(item.thumbnailUrl)
        ) {
            return "Bloqueado: los vídeos e imágenes no se almacenan en Base64 dentro de Firestore."
        }
        if (!isSafeHttpsUrl(item.externalUrl)) return "La URL externa debe usar HTTPS válido."
        if (!isSafeHttpsUrl(item.thumbnailUrl)) return "La miniatura externa debe usar HTTPS válido."
        if (item.parsedType == SportsTvContentType.REAL_STREAM) {
            if (!isAdmin) return "Solo administración puede registrar transmisiones audiovisuales."
            if (item.containsMinors) {
                return "Bloqueado por seguridad: no se permite transmisión audiovisual en vivo de menores sin plataforma externa autorizada y verificación legal."
            }
            if (!item.consentVerified) {
                return "Se requiere verificación de consentimiento antes de habilitar una transmisión audiovisual."
            }
        }
        return null
    }

    fun canUserViewSportsTvItem(role: UserRole, userGroupId: String, item: SportsTvItem): Boolean {
        if (!item.published && !role.isAdminAccess) return false
        if (role == UserRole.PARENT) {
            if (item.parsedVisibility == SportsTvVisibility.PUBLIC && (!item.containsMinors || item.consentVerified)) {
                return true
            }
            if (!item.guardianVisible) return false
            if (item.containsMinors && !item.consentVerified) return false
            return item.parsedVisibility == SportsTvVisibility.MEMBERS ||
                (item.parsedVisibility == SportsTvVisibility.GROUP && item.groupId.isNotBlank() && item.groupId == userGroupId)
        }
        return when (item.parsedVisibility) {
            SportsTvVisibility.PUBLIC -> true
            SportsTvVisibility.MEMBERS -> role != UserRole.GUEST
            SportsTvVisibility.GROUP -> role.isAdminAccess || role == UserRole.TEACHER ||
                (role == UserRole.STUDENT && item.groupId.isNotBlank() && item.groupId == userGroupId)
        }
    }

    fun filterHallOfFame(achievements: List<StudentAchievement>): List<StudentAchievement> =
        achievements.filter { it.hallOfFame && it.published && it.approvalStatus == "APPROVED" }
            .sortedByDescending { it.awardedDate }

    fun canStudentSeeAchievement(uid: String, a: StudentAchievement): Boolean {
        val approved = a.approvalStatus == "APPROVED" && a.published
        if (a.hallOfFame && approved) return true
        return a.studentUid == uid && approved
    }
}
