package com.example.util

import com.example.model.LiveRankingStatus
import com.example.model.NotificationCategory
import com.example.model.NotificationPreference
import com.example.model.PlayerRankingReport
import com.example.model.VideoAnalysisResult
import com.example.model.VideoAnalysisReviewStatus
import com.example.model.VideoAnalysisSafetyGuard
import com.example.network.BackendApiException
import com.example.security.PaymentOrderStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/**
 * Operational synchronization states for repository writes and UI badges.
 */
enum class SyncOperationState(val labelEs: String) {
    IDLE("Listo"),
    SYNCING("Sincronizando"),
    PENDING_OFFLINE("Pendiente de conexión"),
    SYNCED("Sincronizado"),
    CONFLICT("Conflicto detectado"),
    ERROR("Error de sincronización")
}

class OptimisticConflictException(message: String) : IllegalStateException(message)

class DuplicateOperationException(message: String) : IllegalStateException(message)

/**
 * Shared cross-module synchronization, deterministic ID, optimistic conflict, secret redaction,
 * and transient retry policy. Pure and JVM-testable without Android dependencies.
 */
object SyncAndConflictPolicy {

    private val UNSAFE_ID_CHARS = Regex("[^a-zA-Z0-9_\\-]")
    private val BEARER_REGEX = Regex("(?i)bearer\\s+[a-z0-9._\\-+/=]{8,}")
    private val JWT_REGEX = Regex("eyJ[a-zA-Z0-9_\\-]{8,}\\.[a-zA-Z0-9_\\-]{8,}(?:\\.[a-zA-Z0-9_\\-]+)?")
    private val SECRET_KV_REGEX = Regex(
        "(?i)(password|passwd|pwd|clave|secret|hmac|kr[-_]?hash|api[-_]?key|access[-_]?token|refresh[-_]?token|private[-_]?key|token)\\s*[:=]\\s*['\"]?([^\\s,;\"'&}]{3,})['\"]?"
    )
    private val DATA_URI_REGEX = Regex("(?i)^\\s*data\\s*:.*")

    /**
     * Produces a Firestore-safe deterministic document ID matching `^[a-zA-Z0-9_-]{1,maxLen}$`
     * (strictly <= 128 chars required by `firestore.rules:isValidId`).
     * Appends a SHA-256 hex suffix whenever truncation or sanitization occurs so distinct inputs
     * never collide silently.
     */
    fun safeDeterministicDocId(
        prefix: String,
        vararg parts: String,
        maxLen: Int = 120
    ): String {
        val safeMax = maxLen.coerceIn(16, 128)
        val cleanPrefix = prefix.trim().replace(UNSAFE_ID_CHARS, "_").trim('_').ifBlank { "doc" }
        val cleanParts = parts.map { it.trim() }.filter { it.isNotEmpty() }
        val rawCanonical = (listOf(cleanPrefix) + cleanParts).joinToString("|")
        val sanitizedBody = (listOf(cleanPrefix) + cleanParts.map {
            it.replace(UNSAFE_ID_CHARS, "_")
        }).joinToString("_").replace(Regex("_+"), "_").trim('_').ifBlank { cleanPrefix }

        val needsHash = sanitizedBody.length > safeMax ||
            cleanParts.any { UNSAFE_ID_CHARS.containsMatchIn(it) || it.contains('_') }
        if (!needsHash) {
            return sanitizedBody.take(safeMax)
        }
        val suffix = sha256Hex(rawCanonical).take(12)
        val headMax = (safeMax - suffix.length - 1).coerceAtLeast(3)
        val head = sanitizedBody.take(headMax).trimEnd('_').ifBlank { cleanPrefix.take(headMax) }
        return "${head}_${suffix}".take(safeMax)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Redacts passwords, bearer tokens, JWTs, API/HMAC keys, and private keys before
     * appending any summary to immutable `auditLogs`.
     */
    fun sanitizeAuditText(raw: String, maxLen: Int = 480): String {
        if (raw.isBlank()) return ""
        val scrubbed = raw.trim()
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
            .replace(JWT_REGEX, "[REDACTED_JWT]")
            .replace(SECRET_KV_REGEX) { match -> "${match.groupValues[1]}=[REDACTED]" }
        return scrubbed.take(maxLen.coerceAtLeast(16))
    }

    fun isBase64OrDataUri(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return DATA_URI_REGEX.matches(trimmed) || trimmed.contains(";base64,", ignoreCase = true)
    }

    fun hasVersionConflict(expectedVersion: Long?, actualVersion: Long): Boolean =
        expectedVersion != null && actualVersion != expectedVersion

    fun hasTimestampConflict(expectedSeconds: Long?, actualSeconds: Long?): Boolean {
        if (expectedSeconds == null || actualSeconds == null) return false
        return actualSeconds != expectedSeconds
    }

    fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    fun unwrapBackendException(error: Throwable): BackendApiException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<BackendApiException>()
            .firstOrNull()

    fun isTransientBackendHttpCode(httpStatus: Int): Boolean =
        httpStatus == 408 || httpStatus == 429 || httpStatus == 502 || httpStatus == 503 || httpStatus == 504

    fun isTransientFirestoreCode(code: FirebaseFirestoreException.Code): Boolean = when (code) {
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        FirebaseFirestoreException.Code.ABORTED,
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> true
        else -> false
    }

    fun isAuthExpiredError(error: Throwable): Boolean {
        val be = unwrapBackendException(error)
        if (be != null && be.httpStatus == 401) return true
        val fs = unwrapFirestoreException(error)
        if (fs != null && fs.code == FirebaseFirestoreException.Code.UNAUTHENTICATED) return true
        val msg = error.message.orEmpty().lowercase(Locale.ROOT)
        return "unauthenticated" in msg ||
            "sesión requerida" in msg ||
            "sesión no iniciada" in msg ||
            "token expired" in msg ||
            "id token has expired" in msg
    }

    fun isOfflineError(error: Throwable): Boolean {
        val be = unwrapBackendException(error)
        if (be != null && (be.httpStatus == 502 || be.httpStatus == 503 || be.httpStatus == 504)) return true
        if (error is IOException && be == null) return true
        val fs = unwrapFirestoreException(error)
        if (fs != null && (
                fs.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                fs.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
            )
        ) return true
        val msg = error.message.orEmpty().lowercase(Locale.ROOT)
        return "offline" in msg || "unable to resolve host" in msg || "network" in msg
    }

    /**
     * Retries ONLY transient network / REST / Firestore failures with bounded exponential backoff.
     * Always re-throws coroutine [CancellationException] and never retries conflicts or 4xx denials.
     */
    suspend fun <T> runWithSafeRetry(
        maxAttempts: Int = 3,
        initialDelayMs: Long = 150L,
        block: suspend (attempt: Int) -> T
    ): T {
        val attempts = maxAttempts.coerceIn(1, 5)
        var lastError: Throwable? = null
        for (attempt in 1..attempts) {
            try {
                return block(attempt)
            } catch (e: Throwable) {
                val fs = unwrapFirestoreException(e)
                val be = unwrapBackendException(e)
                if (fs == null && be == null && e is CancellationException) throw e
                if (e is OptimisticConflictException || e is DuplicateOperationException) throw e
                lastError = e
                val retryable = (fs != null && isTransientFirestoreCode(fs.code)) ||
                    (be != null && isTransientBackendHttpCode(be.httpStatus)) ||
                    (be == null && e is IOException)
                if (!retryable || attempt >= attempts) throw e
                val backoff = initialDelayMs * (1L shl (attempt - 1))
                delay(backoff.coerceAtMost(2000L))
            }
        }
        throw lastError ?: IllegalStateException("Operación interrumpida.")
    }

    /**
     * Checks whether an internal in-app notification should be delivered to a user according to
     * their stored [NotificationPreference]. Mandatory/security alerts bypass the mute switch.
     */
    fun canDeliverNotificationForPreference(
        pref: NotificationPreference?,
        category: NotificationCategory,
        isMandatory: Boolean = false
    ): Boolean {
        if (isMandatory) return true
        if (category == NotificationCategory.PAYMENT_CONFIRMATION ||
            category == NotificationCategory.SCHEDULE_CHANGE
        ) {
            return true
        }
        return pref?.allowNormalInternal ?: true
    }

    fun buildAttendanceCandidateIds(sessionId: String, studentUid: String): Pair<String, String> {
        val s = sessionId.trim()
        val u = studentUid.trim()
        return "att_${s}_$u" to "${s}_$u"
    }
}

/**
 * Canonical payment lifecycle transition policy for Izipay/online orders.
 * Enforces that transitioning to [PaymentOrderStatus.PAID] requires a verified backend HMAC/IPN.
 */
object PaymentLifecyclePolicy {
    fun canTransition(
        from: PaymentOrderStatus,
        to: PaymentOrderStatus,
        isVerifiedBackend: Boolean
    ): Boolean {
        if (from == to) return false
        if (to == PaymentOrderStatus.PAID && !isVerifiedBackend) return false
        if ((to == PaymentOrderStatus.REFUNDED || to == PaymentOrderStatus.REFUND_PENDING) && !isVerifiedBackend) {
            return false
        }
        return when (from) {
            PaymentOrderStatus.PENDING -> to in setOf(
                PaymentOrderStatus.PROCESSING,
                PaymentOrderStatus.UNDER_REVIEW,
                PaymentOrderStatus.OVERDUE,
                PaymentOrderStatus.CANCELLED,
                PaymentOrderStatus.FAILED,
                PaymentOrderStatus.PAID
            )
            PaymentOrderStatus.PROCESSING -> to in setOf(
                PaymentOrderStatus.PAID,
                PaymentOrderStatus.FAILED,
                PaymentOrderStatus.CANCELLED,
                PaymentOrderStatus.UNDER_REVIEW
            )
            PaymentOrderStatus.OVERDUE -> to in setOf(
                PaymentOrderStatus.PROCESSING,
                PaymentOrderStatus.UNDER_REVIEW,
                PaymentOrderStatus.CANCELLED,
                PaymentOrderStatus.PAID
            )
            PaymentOrderStatus.UNDER_REVIEW -> to in setOf(
                PaymentOrderStatus.PROCESSING,
                PaymentOrderStatus.PAID,
                PaymentOrderStatus.FAILED,
                PaymentOrderStatus.PENDING,
                PaymentOrderStatus.CANCELLED
            )
            PaymentOrderStatus.FAILED -> to in setOf(
                PaymentOrderStatus.PROCESSING,
                PaymentOrderStatus.UNDER_REVIEW,
                PaymentOrderStatus.CANCELLED
            )
            PaymentOrderStatus.PAID -> to in setOf(
                PaymentOrderStatus.REFUND_PENDING,
                PaymentOrderStatus.REFUNDED
            )
            PaymentOrderStatus.REFUND_PENDING -> to in setOf(
                PaymentOrderStatus.REFUNDED,
                PaymentOrderStatus.PAID
            )
            PaymentOrderStatus.CANCELLED,
            PaymentOrderStatus.REFUNDED -> false
        }
    }
}

/**
 * Pure policy verifying that AI proposals (rankings, video analysis, evaluations) never contain
 * prohibited biometric/facial/weight/appearance/medical criteria and can NEVER enter official
 * statistics without explicit teacher review and approval.
 */
object AiProposalApprovalPolicy {

    private val COMBINING_MARKS = Regex("\\p{M}+")

    private val BIOMETRIC_AND_BODY_TERMS = listOf(
        "reconocimiento facial",
        "face id",
        "biometr",
        "identificar rostro",
        "huella dactilar",
        "peso corporal",
        "bajar de peso",
        "perder peso",
        "imc",
        "bmi",
        "porcentaje de grasa",
        "apariencia fisica",
        "atractivo fisico",
        "diagnostico medico",
        "historia clinica",
        "prescripcion medica",
        "medicamento"
    )

    private fun foldAccents(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")

    fun containsProhibitedMinorOrBodyCriteria(vararg texts: String): String? {
        val joined = foldAccents(texts.joinToString(" "))
        if (joined.isBlank()) return null
        val hit = BIOMETRIC_AND_BODY_TERMS.firstOrNull { it in joined }
        if (hit != null) return hit
        return if (EngagementEngine.containsUnsafeContent(*texts, joined)) "criterio físico/médico no permitido" else null
    }

    fun validateProvisionalRanking(report: PlayerRankingReport): String? {
        if (report.groupId.isBlank()) return "El ranking provisional requiere un grupo válido."
        if (report.entries.isEmpty()) return "El ranking provisional debe contener al menos un deportista con registros reales."
        val texts = buildList {
            add(report.overallSummary)
            addAll(report.trends)
            addAll(report.improvements)
            report.entries.forEach { entry ->
                add(entry.performanceSummary)
                add(entry.positionExplanation)
            }
        }
        val violation = containsProhibitedMinorOrBodyCriteria(*texts.toTypedArray())
        if (violation != null) {
            return "Propuesta IA bloqueada por política institucional: contiene criterio no permitido ($violation)."
        }
        val invalidScore = report.entries.firstOrNull { it.score.isNaN() || it.score.isInfinite() || it.score < 0.0 }
        if (invalidScore != null) {
            return "Puntaje fuera de rango en la propuesta para ${invalidScore.participantName}."
        }
        val invalidPct = report.entries.firstOrNull { it.effectivenessPct < 0.0 || it.effectivenessPct > 100.0 }
        if (invalidPct != null) {
            return "Efectividad fuera de rango (0–100%) en la propuesta para ${invalidPct.participantName}."
        }
        return null
    }

    fun canEnterOfficialStats(report: PlayerRankingReport): Boolean =
        report.parsedStatus == LiveRankingStatus.APPROVED_PUBLISHED &&
            report.approvedByUid.isNotBlank() &&
            validateProvisionalRanking(report) == null

    fun canTransitionRankingStatus(from: LiveRankingStatus, to: LiveRankingStatus): Boolean = when (from) {
        LiveRankingStatus.PENDING_APPROVAL ->
            to == LiveRankingStatus.APPROVED_PUBLISHED || to == LiveRankingStatus.REJECTED
        LiveRankingStatus.APPROVED_PUBLISHED,
        LiveRankingStatus.REJECTED -> false
    }

    fun canEnterOfficialStats(result: VideoAnalysisResult): Boolean =
        result.status == VideoAnalysisReviewStatus.TEACHER_APPROVED &&
            result.reviewerUid.isNotBlank() &&
            containsProhibitedMinorOrBodyCriteria(
                result.sessionSummary,
                *result.technicalObservations.toTypedArray(),
                *result.suggestedDrills.toTypedArray(),
                *result.practiceRecommendations.toTypedArray()
            ) == null

    fun validateVideoAnalysisOutput(result: VideoAnalysisResult): String? {
        if (result.sourceOrigin.isBlank()) return "Origen de análisis no declarado."
        if (result.confidenceScore != null && (result.confidenceScore !in 0.0..1.0)) {
            return "Nivel de confianza fuera de rango (0.0–1.0)."
        }
        val negativeCount = result.verifiableCounts.entries.firstOrNull { it.value < 0 }
        if (negativeCount != null) {
            return "Conteo negativo inválido (${negativeCount.key}=${negativeCount.value})."
        }
        val violation = containsProhibitedMinorOrBodyCriteria(
            result.sessionSummary,
            *result.technicalObservations.toTypedArray(),
            *result.suggestedDrills.toTypedArray(),
            *result.practiceRecommendations.toTypedArray()
        )
        if (violation != null) {
            return "Resultado IA bloqueado por política institucional ($violation)."
        }
        if (result.status == VideoAnalysisReviewStatus.AI_GENERATED && result.canMutateOfficialStats) {
            return "Bloqueado: una salida IA sin revisión docente no puede modificar estadísticas oficiales."
        }
        return null
    }

    fun approveVideoAnalysis(
        result: VideoAnalysisResult,
        reviewerUid: String,
        reviewerName: String,
        approvedAtIso: String,
        correctedObservations: List<String>? = null
    ): Result<VideoAnalysisResult> {
        if (reviewerUid.isBlank()) return Result.failure(IllegalArgumentException("Revisor docente obligatorio."))
        if (!VideoAnalysisSafetyGuard.canTransitionReviewStatus(result.status, VideoAnalysisReviewStatus.TEACHER_APPROVED)) {
            return Result.failure(IllegalStateException("El análisis ya fue revisado (${result.status.labelEs})."))
        }
        val candidate = result.copy(
            technicalObservations = correctedObservations?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?: result.technicalObservations,
            status = VideoAnalysisReviewStatus.TEACHER_APPROVED,
            reviewerUid = reviewerUid.trim(),
            reviewerName = reviewerName.trim(),
            approvedAtIso = approvedAtIso.trim(),
            canMutateOfficialStats = false // Always explicit formative archive; rankings recalculated separately
        )
        val err = validateVideoAnalysisOutput(candidate)
        if (err != null) return Result.failure(IllegalArgumentException(err))
        return Result.success(candidate)
    }

    fun rejectVideoAnalysis(
        result: VideoAnalysisResult,
        reviewerUid: String,
        reviewerName: String
    ): Result<VideoAnalysisResult> {
        if (reviewerUid.isBlank()) return Result.failure(IllegalArgumentException("Revisor docente obligatorio."))
        if (!VideoAnalysisSafetyGuard.canTransitionReviewStatus(result.status, VideoAnalysisReviewStatus.REJECTED)) {
            return Result.failure(IllegalStateException("El análisis ya fue revisado (${result.status.labelEs})."))
        }
        return Result.success(
            result.copy(
                status = VideoAnalysisReviewStatus.REJECTED,
                reviewerUid = reviewerUid.trim(),
                reviewerName = reviewerName.trim(),
                canMutateOfficialStats = false
            )
        )
    }
}
