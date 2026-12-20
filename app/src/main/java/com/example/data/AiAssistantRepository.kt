package com.example.data

import android.util.Log
import com.example.model.AiLiveAnalysisOutput
import com.example.model.AiPlayerRankingNote
import com.example.model.AiTrainingPlanProposal
import com.example.model.AiTrainingPlanRequest
import com.example.model.ComputedParticipantStats
import com.example.model.ExerciseDifficulty
import com.example.model.LiveSportsSession
import com.example.model.SportsAiStructuredDraft
import com.example.model.SportsAiTaskType
import com.example.model.TrainingBlock
import com.example.model.TrainingBlockType
import com.example.model.TrainingIntelligenceSummary
import com.example.model.TrainingPlannerCatalog
import com.example.model.UserRole
import com.example.model.safeEnum
import com.example.util.AiPiiSanitizer
import com.example.util.LiveSportsEngine
import com.example.util.TrainingPlannerEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Optional drafting & LIVE SPORTS statistical analysis assistant powered by Firebase AI Logic.
 * Strictly draft/provisional-only: never publishes announcements, assigns roles, invents stats,
 * evaluates physical appearance/body traits of minors, or generates passwords.
 */
class AiAssistantRepository {

    private val systemPrompt = content {
        text(
            """
            Eres el asistente de redacción administrativa de la Escuela de Básquetbol Sports Athletic Lambayeque (Lambayeque, Perú).
            Reglas obligatorias:
            - Responde siempre en español peruano claro, respetuoso y profesional.
            - Tu salida es únicamente un BORRADOR para revisión de un administrador humano.
            - Nunca inventes horarios, resultados deportivos, teléfonos, nombres de alumnos o fechas que no se te hayan proporcionado en el prompt.
            - Nunca sugieras contraseñas ni cambies roles o permisos.
            """.trimIndent()
        )
    }

    private val liveSportsSystemPrompt = content {
        text(
            """
            Eres un analista deportivo formativo de Sports Athletic Lambayeque (Lambayeque, Perú).
            Analizas ÚNICAMENTE estadísticas estructuradas y verificables registradas manualmente por el profesor.
            NO estás viendo video ni audio.
            Reglas estrictas de seguridad y veracidad:
            - Responde siempre en español peruano claro, constructivo, respetuoso y formativo (muchos deportistas son menores de edad).
            - NUNCA inventes ni alteres cifras, puntos, jugadas, tiempos ni participantes que no aparezcan en el JSON de entrada.
            - NUNCA menciones ni evalúes apariencia física, peso, estatura, talla corporal, IMC, rostro, piel, cabello ni rasgos biométricos.
            - Tu propuesta de TOP es estrictamente PROVISIONAL y quedará pendiente de aprobación del profesor humano.
            - Usa exactamente el campo studentUid recibido para cada participante en playerNotes.
            - Justifica cada posición exclusivamente con los indicadores objetivos entregados.
            """.trimIndent()
        )
    }

    private val liveAnalysisSchema: Schema = Schema.obj(
        properties = mapOf(
            "overallSummary" to Schema.string(
                description = "Resumen general objetivo y breve de la sesión deportiva basado solo en los datos recibidos."
            ),
            "trends" to Schema.array(
                items = Schema.string(),
                description = "Entre 1 y 4 tendencias observables en las estadísticas registradas."
            ),
            "improvements" to Schema.array(
                items = Schema.string(),
                description = "Entre 1 y 4 oportunidades concretas de mejora formativa basadas en los datos."
            ),
            "playerNotes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "studentUid" to Schema.string(description = "studentUid exacto del participante recibido en la entrada."),
                        "proposedPosition" to Schema.integer(description = "Posición provisional sugerida (1 = mayor rendimiento objetivo)."),
                        "performanceSummary" to Schema.string(description = "Resumen breve del desempeño objetivo del participante."),
                        "positionExplanation" to Schema.string(description = "Explicación clara de por qué ocupa esa posición según indicadores reales.")
                    )
                ),
                description = "Análisis por cada participante presente en la entrada."
            )
        )
    )

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun createLiveSportsModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = liveSportsSystemPrompt,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = liveAnalysisSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val trainingPlannerSystemPrompt = content {
        text(
            """
            Eres un asistente pedagógico de planificación deportiva formativa para Sports Athletic Lambayeque (Lambayeque, Perú).
            Diseñas propuestas de sesiones de entrenamiento estructuradas para niños, jóvenes y deportistas en formación.
            Reglas obligatorias de seguridad:
            - Responde siempre en español peruano claro, práctico y respetuoso.
            - Tu salida es únicamente una PROPUESTA BORRADOR que el profesor humano revisará y aprobará antes de publicarla.
            - NUNCA incluyas indicaciones médicas, diagnósticos, prescripciones, medicamentos, suplementos, inyecciones ni rehabilitación clínica.
            - NUNCA promuevas dietas extremas, restricción calórica, deshidratación, entrenar con fiebre/fractura ni ignorar el dolor.
            - NUNCA incluyas ni inventes nombres de personas, apellidos, correos, teléfonos, direcciones ni datos personales de menores.
            - Organiza la sesión en bloques ordenados usando SOLO los tipos: WARMUP (calentamiento), DRILL (ejercicio) y REST (descanso/hidratación).
            - Incluye siempre al menos 1 calentamiento inicial, 2 o más ejercicios progresivos y 1 pausa de hidratación o recuperación.
            - Usa SOLO dificultades válidas: BASIC, INTERMEDIATE o ADVANCED.
            - Usa SOLO imageKey válido entre: ${TrainingPlannerCatalog.VALID_ARTWORK_KEYS.sorted().joinToString(", ")}.
            - No devuelvas URLs externas.
            - Ajusta la suma de duraciones (en minutos) de los bloques para aproximarse fielmente a durationMinutes solicitado.
            """.trimIndent()
        )
    }

    private val trainingPlanSchema: Schema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Título claro y motivador de la sesión deportiva (máx. 120 caracteres)."),
            "objective" to Schema.string(description = "Objetivo pedagógico y deportivo principal de la sesión."),
            "instructions" to Schema.string(description = "Indicaciones generales de seguridad, hidratación y organización para el profesor."),
            "disclaimer" to Schema.string(description = "Aviso breve indicando que la propuesta no es instrucción médica y requiere revisión del profesor."),
            "blocks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.string(description = "Tipo exacto del bloque: WARMUP, DRILL o REST."),
                        "name" to Schema.string(description = "Nombre breve del ejercicio o bloque."),
                        "description" to Schema.string(description = "Descripción clara de la dinámica del bloque."),
                        "objective" to Schema.string(description = "Objetivo técnico o formativo específico del bloque."),
                        "durationMinutes" to Schema.integer(description = "Duración en minutos (entero entre 1 y 90)."),
                        "material" to Schema.string(description = "Material requerido (balones, conos, aros, ninguno, etc.)."),
                        "instructions" to Schema.string(description = "Consignas prácticas de ejecución y cuidado postural."),
                        "difficulty" to Schema.string(description = "Nivel exacto: BASIC, INTERMEDIATE o ADVANCED."),
                        "imageKey" to Schema.string(
                            description = "Clave de ilustración local permitida: ${TrainingPlannerCatalog.VALID_ARTWORK_KEYS.sorted().joinToString(", ")}."
                        )
                    )
                ),
                description = "Lista ordenada de bloques (calentamiento, ejercicios y descansos)."
            )
        )
    )

    private fun createTrainingPlannerModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = trainingPlannerSystemPrompt,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = trainingPlanSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val primaryLiveModel by lazy {
        createLiveSportsModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackLiveModel by lazy {
        createLiveSportsModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val primaryPlannerModel by lazy {
        createTrainingPlannerModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackPlannerModel by lazy {
        createTrainingPlannerModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    fun draftStream(prompt: String): Flow<String> = flow {
        val sanitizedPrompt = AiPiiSanitizer.stripContactPii(prompt).trim().take(2000)
        if (sanitizedPrompt.length < 3) {
            throw IllegalArgumentException("Describe tu solicitud con al menos 3 caracteres.")
        }
        if (AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms(sanitizedPrompt)) {
            throw IllegalArgumentException("Por seguridad de menores, no se procesan solicitudes médicas, diagnósticos ni evaluación corporal.")
        }
        val fullText = StringBuilder()
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContentStream(sanitizedPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        fullText.append(delta)
                        emit(fullText.toString())
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to flash-lite")
            emitFallback(sanitizedPrompt, fullText).collect { emit(it) }
            return@flow
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over to flash-lite")
            emitFallback(sanitizedPrompt, fullText).collect { emit(it) }
            return@flow
        }
        if (fullText.isBlank()) {
            throw IllegalStateException("El asistente no devolvió contenido. Intenta nuevamente.")
        }
    }

    private val sportsAiSystemPrompt = content {
        text(
            """
            Eres el asistente deportivo formativo de Sports Athletic Lambayeque (Lambayeque, Perú).
            Reglas obligatorias:
            - Responde siempre en español peruano claro, respetuoso, motivador y profesional.
            - Toda salida es estrictamente un BORRADOR que requiere revisión y aprobación humana antes de usarse.
            - NUNCA emitas diagnósticos médicos, recetas, suplementos, dietas restrictivas ni indicaciones clínicas.
            - NUNCA comentes apariencia física, peso, estatura, IMC, rostro, piel ni rasgos biométricos.
            - NUNCA solicites ni inventes nombres reales, correos, teléfonos, DNI ni direcciones de menores; mantén los alias (p. ej. "Deportista A") exactamente como llegan.
            """.trimIndent()
        )
    }

    private val sportsAiSchema: Schema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Título claro y breve del borrador."),
            "summary" to Schema.string(description = "Resumen principal práctico y formativo."),
            "bulletPoints" to Schema.array(
                items = Schema.string(),
                description = "Entre 2 y 6 recomendaciones, pasos o puntos concretos."
            ),
            "cautions" to Schema.string(description = "Precauciones de seguridad deportiva, hidratación y supervisión humana."),
            "disclaimer" to Schema.string(description = "Aviso indicando que es un borrador no médico que requiere revisión docente.")
        )
    )

    private fun createSportsAiModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = sportsAiSystemPrompt,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = sportsAiSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primarySportsAiModel by lazy { createSportsAiModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW) }
    private val fallbackSportsAiModel by lazy { createSportsAiModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL) }

    private val studentSportsSystemPrompt = content {
        text(
            """
            Eres el asistente educativo deportivo de Sports Athletic Lambayeque (Lambayeque, Perú), dirigido a estudiantes y jóvenes deportistas.
            Reglas obligatorias:
            - Usa lenguaje cercano, respetuoso, motivador y apropiado para la edad escolar/juvenil en español peruano.
            - Explica conceptos deportivos, reglas del juego, fundamentos básicos y cómo entender planes o estadísticas propias.
            - NUNCA reemplaces al profesor ni des órdenes de entrenamiento extenuante o ejercicios peligrosos sin supervisión.
            - NUNCA emitas diagnósticos médicos, consejos de dietas restrictivas, suplementos ni comentarios sobre peso, estatura o apariencia física.
            - NUNCA pidas ni muestres datos personales (nombres completos, teléfonos, correos, direcciones, DNI) ni información de otros alumnos.
            """.trimIndent()
        )
    }

    private val adminAdvisorySystemPrompt = content {
        text(
            """
            Eres el asistente consultivo de gestión deportiva para administradores de Sports Athletic Lambayeque (Lambayeque, Perú).
            Reglas obligatorias:
            - Toda salida es estrictamente una RECOMENDACIÓN o BORRADOR sujeto a revisión humana.
            - NUNCA afirmes haber cambiado roles, permisos, pagos, estados de cuotas ni registros en la base de datos.
            - Cita únicamente las métricas y hallazgos reales recibidos en el JSON; si falta un dato, indícalo explícitamente y jamás lo inventes.
            - Minimiza datos personales; no solicites ni inventes correos, teléfonos, DNI ni contraseñas.
            """.trimIndent()
        )
    }

    private fun createRoleSportsAiModel(
        modelName: String,
        level: ThinkingLevel,
        instruction: com.google.firebase.ai.type.Content
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = instruction,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = sportsAiSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryStudentAiModel by lazy { createRoleSportsAiModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, studentSportsSystemPrompt) }
    private val fallbackStudentAiModel by lazy { createRoleSportsAiModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, studentSportsSystemPrompt) }
    private val primaryAdminAiModel by lazy { createRoleSportsAiModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, adminAdvisorySystemPrompt) }
    private val fallbackAdminAiModel by lazy { createRoleSportsAiModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, adminAdvisorySystemPrompt) }

    suspend fun generateSportsAssistantDraft(
        taskType: SportsAiTaskType,
        disciplineLabel: String,
        groupLabel: String,
        sanitizedPrompt: String
    ): Result<SportsAiStructuredDraft> = generateRoleAwareDraft(
        role = UserRole.TEACHER,
        taskType = taskType,
        disciplineLabel = disciplineLabel,
        groupLabel = groupLabel,
        sanitizedPrompt = sanitizedPrompt
    )

    suspend fun generateRoleAwareDraft(
        role: UserRole,
        taskType: SportsAiTaskType,
        disciplineLabel: String,
        groupLabel: String,
        sanitizedPrompt: String,
        contextJson: String = ""
    ): Result<SportsAiStructuredDraft> {
        if (!taskType.isAllowedFor(role)) {
            return Result.failure(
                SecurityException("Tu rol (${role.name}) no tiene autorización para la tarea \"${taskType.spanishLabel}\".")
            )
        }
        val clean = AiPiiSanitizer.stripContactPii(sanitizedPrompt).trim().take(1500)
        if (clean.length < 5) {
            return Result.failure(IllegalArgumentException("Describe tu solicitud con al menos 5 caracteres."))
        }
        if (AiPiiSanitizer.containsProhibitedBodyOrMedicalTerms(clean)) {
            return Result.failure(
                IllegalArgumentException("Por seguridad de menores, no se procesan solicitudes médicas, de diagnóstico, dietas extremas o evaluación física corporal.")
            )
        }
        val payload = JSONObject().apply {
            put("role", role.name)
            put("task", taskType.name)
            put("taskLabel", taskType.spanishLabel)
            put("discipline", disciplineLabel.ifBlank { "Baloncesto formativo" }.take(80))
            put("group", groupLabel.ifBlank { "General" }.take(80))
            put("request", clean)
            if (contextJson.isNotBlank()) {
                put("realContext", AiPiiSanitizer.stripContactPii(contextJson).take(2500))
            }
        }
        val (primary, fallback) = when {
            role == UserRole.STUDENT -> primaryStudentAiModel to fallbackStudentAiModel
            taskType.audience == com.example.model.SportsAiAudience.ADMIN && role.isAdminAccess ->
                primaryAdminAiModel to fallbackAdminAiModel
            else -> primarySportsAiModel to fallbackSportsAiModel
        }
        val prompt = "Genera el borrador estructurado en JSON para esta solicitud ya seudonimizada (sin PII ni temas médicos; no inventes datos faltantes):\n$payload"
        return try {
            val (rawJson, modelUsed) = collectStructuredWithFallback(primary, fallback, prompt)
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("El asistente devolvió una respuesta vacía."))
            }
            Result.success(parseSportsAssistantJson(taskType, rawJson, modelUsed))
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Tiempo de espera agotado al consultar Firebase AI Logic."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Sports AI assistant request failed: ${e.javaClass.simpleName}")
            Result.failure(IllegalStateException("No se pudo consultar el asistente de IA. Intenta nuevamente más tarde."))
        }
    }

    suspend fun summarizeTrainingSessionWithAi(
        role: UserRole,
        summary: TrainingIntelligenceSummary
    ): Result<SportsAiStructuredDraft> {
        val ctx = JSONObject().apply {
            put("sessionDate", summary.sessionDate)
            put("groupName", summary.groupName)
            put("status", summary.statusLabel)
            put("durationMinutes", summary.durationMinutes)
            put("planTitle", summary.planTitle)
            put("objective", summary.objective)
            put("plannedActivities", JSONArray(summary.plannedActivities.take(15)))
            put("totalAttendanceRecords", summary.totalAttendanceRecords)
            put("presentCount", summary.presentCount)
            put("lateCount", summary.lateCount)
            put("excusedCount", summary.excusedCount)
            put("absentCount", summary.absentCount)
            put("attendanceRatePct", summary.attendanceRatePct ?: JSONObject.NULL)
            put("evaluationCount", summary.evaluationCount)
            put("averageEvaluationScore", summary.averageEvaluationScore ?: JSONObject.NULL)
            put("linkedVideoCount", summary.linkedVideoCount)
            put("missingDataNotes", JSONArray(summary.missingDataNotes))
        }
        return generateRoleAwareDraft(
            role = role,
            taskType = SportsAiTaskType.SESSION_SUMMARY,
            disciplineLabel = "Baloncesto",
            groupLabel = summary.groupName,
            sanitizedPrompt = "Redacta un resumen pedagógico breve de esta sesión real. Menciona explícitamente los datos faltantes indicados en missingDataNotes y jamás inventes cifras o actividades.",
            contextJson = ctx.toString()
        )
    }

    private fun emitFallback(prompt: String, buffer: StringBuilder): Flow<String> = flow {
        buffer.clear()
        withTimeout(FALLBACK_TIMEOUT_MS) {
            fallbackModel.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    emit(buffer.toString())
                }
            }
        }
        if (buffer.isBlank()) {
            throw IllegalStateException("El asistente de respaldo devolvió una respuesta vacía.")
        }
    }

    /**
     * Generates structured sports analysis and provisional ranking explanations via Firebase AI Logic.
     * Uses generateContentStream() with split timeouts and transient-only failover.
     * Never falls back to mock or fabricated data on error.
     */
    suspend fun analyzeLiveSportsSession(
        session: LiveSportsSession,
        computedStats: List<ComputedParticipantStats>,
        isFinalRanking: Boolean
    ): Result<AiLiveAnalysisOutput> {
        if (computedStats.isEmpty()) {
            return Result.failure(IllegalArgumentException("Agrega al menos un participante antes de analizar con IA."))
        }
        val totalActions = computedStats.sumOf { it.participationCount }
        if (totalActions == 0L) {
            return Result.failure(IllegalArgumentException("Registra al menos una estadística deportiva real antes de solicitar el análisis con IA."))
        }

        val payloadJson = buildLiveAnalysisPayload(session, computedStats, isFinalRanking)
        return try {
            val (rawJson, modelUsed) = collectStructuredWithFallback(primaryLiveModel, fallbackLiveModel, payloadJson)
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("El servicio de IA devolvió una respuesta vacía."))
            }
            Result.success(parseLiveAnalysisJson(rawJson, modelUsed))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "LIVE SPORTS AI analysis timed out after failover", e)
            Result.failure(IllegalStateException("El análisis con IA excedió el tiempo de espera. Intenta nuevamente."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "LIVE SPORTS AI analysis failed: ${e.javaClass.simpleName}")
            Result.failure(IllegalStateException("No se pudo generar el análisis con IA. Intenta nuevamente más tarde."))
        }
    }

    /**
     * Proposes a structured youth training plan via Firebase AI Logic using strictly non-personal
     * sports parameters. Returned proposal must always be saved as DRAFT + PENDING_REVIEW.
     * Never falls back to mock or fabricated plans on error.
     */
    suspend fun proposeTrainingPlan(request: AiTrainingPlanRequest): Result<AiTrainingPlanProposal> {
        if (request.durationMinutes !in TrainingPlannerEngine.MIN_DURATION_MINUTES..TrainingPlannerEngine.MAX_DURATION_MINUTES) {
            return Result.failure(
                IllegalArgumentException(
                    "La duración debe estar entre ${TrainingPlannerEngine.MIN_DURATION_MINUTES} y ${TrainingPlannerEngine.MAX_DURATION_MINUTES} minutos."
                )
            )
        }
        val cleanObjective = TrainingPlannerEngine.stripPersonalDataForAi(request.focusObjective, 280)
        if (cleanObjective.length < 3) {
            return Result.failure(IllegalArgumentException("Describe el objetivo principal (mínimo 3 caracteres)."))
        }
        if (TrainingPlannerEngine.hasMedicalOrUnsafeContent(cleanObjective) ||
            TrainingPlannerEngine.hasMedicalOrUnsafeContent(request.extraNotes)
        ) {
            return Result.failure(
                IllegalArgumentException(
                    "Este asistente no genera indicaciones médicas, rehabilitación clínica ni prácticas de riesgo."
                )
            )
        }

        val payload = JSONObject().apply {
            put("disciplineName", TrainingPlannerEngine.stripPersonalDataForAi(request.disciplineName.ifBlank { "Deporte formativo" }, 80))
            put("categoryLabel", TrainingPlannerEngine.stripPersonalDataForAi(request.categoryLabel.ifBlank { "General formativa" }, 80))
            put("ageRangeLabel", TrainingPlannerEngine.stripPersonalDataForAi(request.ageRangeLabel.ifBlank { "Formativa" }, 40))
            put("durationMinutes", request.durationMinutes)
            put("focusObjective", cleanObjective)
            put("difficulty", request.difficulty.name)
            put("availableMaterial", TrainingPlannerEngine.stripPersonalDataForAi(request.availableMaterial.ifBlank { "Conos y balones básicos" }, 220))
            put("groupSizeApprox", request.groupSizeApprox.coerceIn(1, 60))
            val cleanNotes = TrainingPlannerEngine.stripPersonalDataForAi(request.extraNotes, 260)
            if (cleanNotes.isNotBlank()) put("extraNotes", cleanNotes)
        }
        val prompt = "Diseña una propuesta formativa de entrenamiento basada únicamente en estos parámetros (sin datos personales ni indicaciones médicas) y devuelve el JSON solicitado:\n$payload"

        return try {
            val (rawJson, modelUsed) = collectStructuredWithFallback(primaryPlannerModel, fallbackPlannerModel, prompt)
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("El servicio de IA devolvió una respuesta vacía."))
            }
            val parsed = parseTrainingPlanProposalJson(rawJson, modelUsed)
            if (parsed.blocks.isEmpty()) {
                return Result.failure(IllegalStateException("La IA no devolvió bloques de entrenamiento. Intenta nuevamente."))
            }
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Training planner AI request timed out after failover", e)
            Result.failure(IllegalStateException("La generación con IA excedió el tiempo de espera. Intenta nuevamente."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Training planner AI request failed: ${e.javaClass.simpleName}")
            Result.failure(IllegalStateException("No se pudo generar la propuesta con IA. Intenta nuevamente más tarde."))
        }
    }

    private suspend fun collectStructuredWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String
    ): Pair<String, String> {
        try {
            val text = withTimeout(PRIMARY_TIMEOUT_MS) {
                collectStreamText(primary, prompt)
            }
            return text to PRIMARY_MODEL_NAME
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary structured model timed out; failing over to $FALLBACK_MODEL_NAME", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary structured model transient failure; failing over to $FALLBACK_MODEL_NAME", e)
        }
        val fallbackText = withTimeout(FALLBACK_TIMEOUT_MS) {
            collectStreamText(fallback, prompt)
        }
        return fallbackText to FALLBACK_MODEL_NAME
    }

    private suspend fun collectStreamText(model: GenerativeModel, prompt: String): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private fun buildLiveAnalysisPayload(
        session: LiveSportsSession,
        computedStats: List<ComputedParticipantStats>,
        isFinalRanking: Boolean
    ): String {
        val root = JSONObject()
        root.put("analysisStage", if (isFinalRanking) "FINAL_PROVISIONAL_TOP" else "IN_SESSION_INSIGHT")
        root.put("eventTitle", session.title)
        root.put("activityType", session.parsedActivityType.spanishLabel)
        root.put("discipline", session.disciplineName.ifBlank { session.disciplineId })
        root.put("groupName", session.groupName)
        root.put("durationFormatted", LiveSportsEngine.formatDuration(session.elapsedSeconds))
        root.put("trackingMode", "STATISTICAL_ONLY_NO_VIDEO")

        val players = JSONArray()
        computedStats.forEachIndexed { idx, st ->
            val pObj = JSONObject()
            val alias = if (st.participant.jerseyNumber.isNotBlank()) {
                "Deportista #${st.participant.jerseyNumber.trim().take(6)}"
            } else {
                val letter = if (idx < 26) ('A' + idx).toString() else "N${idx + 1}"
                "Deportista $letter"
            }
            pObj.put("studentUid", st.participant.studentUid)
            pObj.put("displayName", alias)
            pObj.put("jerseyNumber", st.participant.jerseyNumber)
            pObj.put("participationCount", st.participationCount)
            pObj.put("effectivenessPct", st.effectivenessPct)
            pObj.put("objectiveScore", st.objectiveScore)
            val indObj = JSONObject()
            st.indicators.forEach { (k, v) -> indObj.put(k, v) }
            pObj.put("indicators", indObj)
            players.put(pObj)
        }
        root.put("participants", players)

        return "Analiza estos datos deportivos reales seudonimizados (sin nombres reales de menores ni criterios físicos/corporales) y devuelve el JSON solicitado:\n${root}"
    }

    companion object {
        private const val TAG = "AiAssistantRepo"
        const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
        const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable", "overloaded", "high demand",
            "resource exhausted", "resource_exhausted",
            "quota", "rate limit", "too many requests", "deadline exceeded"
        )

        /**
         * Parses raw JSON directly (no markdown fence stripping — guaranteed by responseSchema).
         */
        internal fun sanitizeAiText(raw: String, maxLen: Int): String =
            raw.replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
                .replace(Regex("(?i)javascript\\s*:"), "")
                .replace(Regex("(?i)data\\s*:"), "")
                .replace(Regex("<[^>]+>"), "")
                .trim()
                .take(maxLen)

        internal fun parseLiveAnalysisJson(rawJson: String, modelUsed: String): AiLiveAnalysisOutput {
            val obj = JSONObject(rawJson)
            val overall = sanitizeAiText(obj.optString("overallSummary", ""), 1200)
            val trends = readStringList(obj.optJSONArray("trends"), maxItems = 6, maxItemLen = 300)
            val improvements = readStringList(obj.optJSONArray("improvements"), maxItems = 6, maxItemLen = 300)
            val notesArray = obj.optJSONArray("playerNotes") ?: JSONArray()
            val notes = mutableListOf<AiPlayerRankingNote>()
            for (i in 0 until notesArray.length().coerceAtMost(60)) {
                val item = notesArray.optJSONObject(i) ?: continue
                val uid = item.optString("studentUid", "").trim().take(128)
                if (uid.isBlank()) continue
                notes += AiPlayerRankingNote(
                    studentUid = uid,
                    proposedPosition = item.optInt("proposedPosition", i + 1).coerceIn(1, 60),
                    performanceSummary = sanitizeAiText(item.optString("performanceSummary", ""), 500),
                    positionExplanation = sanitizeAiText(item.optString("positionExplanation", ""), 500)
                )
            }
            return AiLiveAnalysisOutput(
                overallSummary = overall,
                trends = trends,
                improvements = improvements,
                playerNotes = notes,
                modelUsed = sanitizeAiText(modelUsed, 80)
            )
        }

        internal fun parseTrainingPlanProposalJson(rawJson: String, modelUsed: String): AiTrainingPlanProposal {
            val obj = JSONObject(rawJson)
            val title = sanitizeAiText(obj.optString("title", ""), 140)
            val objective = sanitizeAiText(obj.optString("objective", ""), 500)
            val instructions = sanitizeAiText(obj.optString("instructions", ""), 1200)
            val disclaimer = sanitizeAiText(obj.optString("disclaimer", ""), 300)
                .ifBlank { TrainingPlannerEngine.NON_MEDICAL_DISCLAIMER }
            val blocksArray = obj.optJSONArray("blocks") ?: JSONArray()
            val blocks = mutableListOf<TrainingBlock>()
            for (i in 0 until blocksArray.length().coerceAtMost(TrainingPlannerEngine.MAX_BLOCKS_PER_PLAN)) {
                val item = blocksArray.optJSONObject(i) ?: continue
                val type = safeEnum(item.optString("type", "").trim().uppercase(), TrainingBlockType.DRILL)
                val difficulty = safeEnum(item.optString("difficulty", "").trim().uppercase(), ExerciseDifficulty.BASIC)
                val duration = item.optLong("durationMinutes", if (type == TrainingBlockType.REST) 5L else 12L)
                    .coerceIn(1L, 180L)
                blocks += TrainingBlock(
                    id = "",
                    order = blocks.size.toLong(),
                    type = type.name,
                    name = sanitizeAiText(item.optString("name", ""), 120),
                    description = sanitizeAiText(item.optString("description", ""), 600),
                    objective = sanitizeAiText(item.optString("objective", ""), 400),
                    durationMinutes = duration,
                    material = sanitizeAiText(item.optString("material", ""), 200),
                    instructions = sanitizeAiText(item.optString("instructions", ""), 800),
                    difficulty = difficulty.name,
                    imageKey = TrainingPlannerEngine.sanitizeOptionalImageKey(item.optString("imageKey", "")),
                    imageUrl = ""
                )
            }
            return AiTrainingPlanProposal(
                title = title,
                objective = objective,
                instructions = instructions,
                disclaimer = disclaimer,
                blocks = blocks,
                modelUsed = sanitizeAiText(modelUsed, 80)
            )
        }

        internal fun parseSportsAssistantJson(
            taskType: SportsAiTaskType,
            rawJson: String,
            modelUsed: String
        ): SportsAiStructuredDraft {
            val trimmed = rawJson.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val obj = JSONObject(trimmed)
            return SportsAiStructuredDraft(
                taskType = taskType,
                title = sanitizeAiText(obj.optString("title", taskType.spanishLabel), 140).ifBlank { taskType.spanishLabel },
                summary = sanitizeAiText(obj.optString("summary", ""), 1500),
                bulletPoints = readStringList(obj.optJSONArray("bulletPoints"), maxItems = 8, maxItemLen = 400),
                cautions = sanitizeAiText(obj.optString("cautions", "Supervisar hidratación, descanso y técnica adecuada."), 500),
                disclaimer = sanitizeAiText(
                    obj.optString(
                        "disclaimer",
                        "Borrador generado con IA. No constituye indicación médica; requiere revisión y aprobación humana."
                    ),
                    300
                ),
                modelUsed = sanitizeAiText(modelUsed, 80)
            )
        }

        private fun readStringList(array: JSONArray?, maxItems: Int = 10, maxItemLen: Int = 400): List<String> {
            if (array == null) return emptyList()
            val out = mutableListOf<String>()
            for (i in 0 until array.length().coerceAtMost(maxItems)) {
                val v = sanitizeAiText(array.optString(i, ""), maxItemLen)
                if (v.isNotBlank()) out += v
            }
            return out
        }
    }
}
