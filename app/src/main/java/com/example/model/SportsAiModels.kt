package com.example.model

enum class SportsAiAudience {
    TEACHER,
    ADMIN,
    STUDENT,
    ALL
}

enum class SportsAiTaskType(
    val spanishLabel: String,
    val helper: String,
    val allowedRoles: Set<UserRole>,
    val audience: SportsAiAudience = SportsAiAudience.TEACHER
) {
    // Teacher & coaching staff
    SESSION_SUMMARY(
        "Resumen de sesión",
        "Resume indicadores objetivos y foco formativo.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    DRILL_SUGGESTIONS(
        "Sugerencias de ejercicios",
        "Propone progresiones prácticas sin riesgo.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    EVALUATION_FEEDBACK(
        "Feedback de evaluación",
        "Borrador constructivo y respetuoso para revisar.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    WEEKLY_MESSAGE(
        "Mensaje semanal a grupo",
        "Comunicado borrador claro para el grupo.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    TOURNAMENT_PREP(
        "Plan de torneo",
        "Checklist organizativo y enfoque táctico básico.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    CHALLENGE_IDEAS(
        "Ideas de retos",
        "Retos saludables de asistencia y constancia.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    SESSION_PLAN_STRUCTURE(
        "Organizar sesión",
        "Propone estructura pedagógica de calentamiento, drills y descansos.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    CALL_UP_PREP(
        "Preparar convocatoria",
        "Borrador informativo de convocatoria y recomendaciones logísticas.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),
    STATS_REPORT(
        "Reporte estadístico",
        "Interpreta cifras reales entregadas sin inventar valores.",
        setOf(UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.TEACHER
    ),

    // Admin advisory (never mutates roles, permissions, or payments)
    ADMIN_STATS_SUMMARY(
        "Resumen de indicadores",
        "Lectura ejecutiva basada exclusivamente en métricas reales.",
        setOf(UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ADMIN
    ),
    ADMIN_ATTENDANCE_SUMMARY(
        "Resumen de asistencia",
        "Sintetiza asistencia real y alertas de seguimiento.",
        setOf(UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ADMIN
    ),
    ADMIN_ANNOUNCEMENT(
        "Redactar comunicado",
        "Borrador institucional claro para revisión humana.",
        setOf(UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ADMIN
    ),
    ADMIN_CALENDAR_ORG(
        "Organizar calendario",
        "Sugiere coordinación de fechas sin modificar el horario.",
        setOf(UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ADMIN
    ),
    ADMIN_TOURNAMENT_SUMMARY(
        "Resumen de torneos",
        "Síntesis de partidos, resultados y estado del campeonato.",
        setOf(UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ADMIN
    ),
    ADMIN_INCONSISTENCY_CHECK(
        "Revisión de inconsistencias",
        "Propone pasos para corregir registros incompletos detectados.",
        setOf(UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ADMIN
    ),
    ADMIN_REPORT(
        "Borrador de informe",
        "Estructura texto para reporte administrativo (sin PII).",
        setOf(UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ADMIN
    ),

    // Student educational assistant (age-appropriate, never replaces coach)
    STUDENT_CONCEPT_HELP(
        "Conceptos deportivos",
        "Explicaciones claras y educativas para tu edad.",
        setOf(UserRole.STUDENT),
        SportsAiAudience.STUDENT
    ),
    STUDENT_RULES(
        "Reglas del juego",
        "Consulta reglas básicas del baloncesto y fair play.",
        setOf(UserRole.STUDENT),
        SportsAiAudience.STUDENT
    ),
    STUDENT_BASKETBALL_FUNDAMENTALS(
        "Fundamentos básicos",
        "Tips educativos de bote, pase, tiro y postura (sin reemplazar al profesor).",
        setOf(UserRole.STUDENT),
        SportsAiAudience.STUDENT
    ),
    STUDENT_PLAN_EXPLAIN(
        "Entender mi plan",
        "Explica en palabras sencillas los bloques de tu entrenamiento.",
        setOf(UserRole.STUDENT),
        SportsAiAudience.STUDENT
    ),
    STUDENT_STATS_GUIDE(
        "Entender mis estadísticas",
        "Aprende qué significan tus indicadores de asistencia y progreso.",
        setOf(UserRole.STUDENT),
        SportsAiAudience.STUDENT
    ),

    // General app help
    APP_HELP(
        "Ayuda de la app",
        "Guía rápida sobre cómo usar los módulos de la academia.",
        setOf(UserRole.STUDENT, UserRole.TEACHER, UserRole.ADMIN, UserRole.SUPER_ADMIN),
        SportsAiAudience.ALL
    );

    fun isAllowedFor(role: UserRole): Boolean = role in allowedRoles

    companion object {
        fun allowedFor(role: UserRole): List<SportsAiTaskType> = entries.filter { it.isAllowedFor(role) }
    }
}

data class SportsAiStructuredDraft(
    val taskType: SportsAiTaskType,
    val title: String,
    val summary: String,
    val bulletPoints: List<String>,
    val cautions: String,
    val disclaimer: String,
    val modelUsed: String
)

sealed interface SportsAiHubUiState {
    data object Idle : SportsAiHubUiState
    data object Loading : SportsAiHubUiState
    data class Success(val draft: SportsAiStructuredDraft) : SportsAiHubUiState
    data class Error(val message: String) : SportsAiHubUiState
}

sealed interface AiSessionPlanDraftUiState {
    data object Idle : AiSessionPlanDraftUiState
    data object Loading : AiSessionPlanDraftUiState
    data class Ready(val proposal: AiTrainingPlanProposal) : AiSessionPlanDraftUiState
    data class Error(val message: String) : AiSessionPlanDraftUiState
}

data class TrainingIntelligenceSummary(
    val sessionId: String,
    val sessionDate: String,
    val groupName: String,
    val statusLabel: String,
    val durationMinutes: Long,
    val planTitle: String,
    val objective: String,
    val plannedActivities: List<String>,
    val totalAttendanceRecords: Int,
    val presentCount: Int,
    val lateCount: Int,
    val excusedCount: Int,
    val absentCount: Int,
    val attendanceRatePct: Double?,
    val evaluationCount: Int,
    val averageEvaluationScore: Double?,
    val linkedVideoCount: Int,
    val teacherObservations: List<String>,
    val missingDataNotes: List<String>
)

sealed interface TrainingAnalysisUiState {
    data object Idle : TrainingAnalysisUiState
    data class Computed(
        val summary: TrainingIntelligenceSummary,
        val aiLoading: Boolean = false,
        val aiDraft: SportsAiStructuredDraft? = null,
        val aiError: String? = null
    ) : TrainingAnalysisUiState
}
