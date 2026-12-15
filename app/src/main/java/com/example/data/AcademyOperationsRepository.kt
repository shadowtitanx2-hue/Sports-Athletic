package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AcademyEvent
import com.example.model.AcademySettings
import com.example.model.AccountStatus
import com.example.model.AttendanceRecord
import com.example.model.AttendanceStatus
import com.example.model.ClassSession
import com.example.model.EnrollmentRequest
import com.example.model.EnrollmentStatus
import com.example.model.EventStatus
import com.example.model.StudentProfile
import com.example.model.TeacherProfile
import com.example.model.UserRole
import com.example.model.WebsiteContent
import com.example.security.OperationType
import com.example.security.handleFirestoreError
import com.example.util.MaintenancePolicy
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

class AcademyOperationsRepository(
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

    fun observeStudents(role: UserRole, uid: String): Flow<List<StudentProfile>> = observeQuery("students") {
        val col = db.collection("students")
        when {
            role.isAdminAccess -> col
            role == UserRole.TEACHER -> col.whereEqualTo("coachUid", uid)
            else -> col.whereEqualTo("userId", uid)
        }
    }

    fun observeTeachers(isAdmin: Boolean): Flow<List<TeacherProfile>> = observeQuery("teachers") {
        val col = db.collection("teachers")
        if (isAdmin) col else col.whereEqualTo("status", AccountStatus.ACTIVE.name)
    }

    fun observeAttendance(role: UserRole, uid: String): Flow<List<AttendanceRecord>> = observeQuery("attendance") {
        val col = db.collection("attendance")
        when {
            role.isAdminAccess -> col
            role == UserRole.TEACHER -> col.whereEqualTo("coachUid", uid)
            else -> col.whereEqualTo("studentUid", uid)
        }
    }

    fun observeEvents(role: UserRole): Flow<List<AcademyEvent>> = observeQuery("events") {
        val col = db.collection("events")
        if (role.isAdminAccess) col else col.whereEqualTo("publicVisible", true)
    }

    fun observeEnrollmentRequests(role: UserRole, uid: String): Flow<List<EnrollmentRequest>> =
        observeQuery("enrollmentRequests") {
            val col = db.collection("enrollmentRequests")
            if (role.isAdminAccess) col else col.whereEqualTo("submittedByUid", uid)
        }

    fun observeWebsiteContent(): Flow<WebsiteContent?> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("websiteContent").document("main")
                .snapshots()
                .map { it.toObject(WebsiteContent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, "websiteContent/main")
                    }
                    throw error
                }
        )
    }

    fun observePublicAppStatus(): Flow<AcademySettings?> =
        db.collection("appSettings").document("main")
            .snapshots()
            .map { it.toObject(AcademySettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(null)
            }

    fun observeAppSettings(): Flow<AcademySettings?> = flow {
        val uid = requireUid()
        emitAll(
            db.collection("appSettings").document("main")
                .snapshots()
                .map { it.toObject(AcademySettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, "appSettings/main")
                    }
                    throw error
                }
        )
    }

    suspend fun saveStudentProfile(
        studentUid: String,
        nombres: String,
        apellidos: String,
        groupId: String,
        groupName: String,
        disciplineId: String,
        categoryId: String,
        coachUid: String,
        guardianSummary: String,
        existingId: String = ""
    ): Result<Unit> {
        if (nombres.trim().isBlank() || apellidos.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("Nombre y apellido del alumno son obligatorios."))
        }
        val id = existingId.ifBlank { studentUid.ifBlank { newId("stu") } }
        return try {
            val adminUid = requireUid()
            val payload = mutableMapOf<String, Any>(
                "userId" to studentUid.ifBlank { id },
                "nombres" to nombres.trim(),
                "apellidos" to apellidos.trim(),
                "groupId" to groupId,
                "groupName" to groupName,
                "disciplineId" to disciplineId,
                "categoryId" to categoryId,
                "coachUid" to coachUid,
                "guardianSummary" to guardianSummary.trim(),
                "status" to AccountStatus.ACTIVE.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            if (existingId.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                batch.set(db.collection("students").document(id), payload)
            } else {
                batch.update(db.collection("students").document(id), payload)
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to actorEmail,
                    "action" to if (existingId.isBlank()) "CREATE_STUDENT" else "TRANSFER_OR_UPDATE_STUDENT",
                    "entityType" to "students",
                    "entityId" to id,
                    "newSummary" to "$nombres $apellidos -> Grupo $groupName",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "students/$id")
            Result.failure(e)
        }
    }

    suspend fun recordAttendance(
        session: ClassSession,
        studentUid: String,
        studentName: String,
        status: AttendanceStatus,
        sportObservation: String,
        correctionReason: String = "",
        previousStatus: String = ""
    ): Result<Unit> {
        val docId = "${session.id}_$studentUid"
        return try {
            val uid = requireUid()
            val docRef = db.collection("attendance").document(docId)
            val exists = docRef.get().await().exists()
            val batch = db.batch()
            if (!exists) {
                batch.set(
                    docRef,
                    mapOf(
                        "sessionId" to session.id,
                        "sessionDate" to session.sessionDate,
                        "groupId" to session.groupId,
                        "studentUid" to studentUid,
                        "studentName" to studentName,
                        "coachUid" to session.coachUid,
                        "status" to status.name,
                        "sportObservation" to sportObservation.trim().take(500),
                        "recordedByUid" to uid,
                        "correctionReason" to correctionReason.trim().take(300),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                val updateMap = mutableMapOf<String, Any>(
                    "status" to status.name,
                    "sportObservation" to sportObservation.trim().take(500),
                    "recordedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (correctionReason.isNotBlank()) {
                    updateMap["correctionReason"] = correctionReason.trim().take(300)
                }
                batch.update(docRef, updateMap)
            }
            if (correctionReason.isNotBlank()) {
                batch.set(
                    db.collection("auditLogs").document(newId("log")),
                    mapOf(
                        "actorUid" to uid,
                        "actorEmail" to auth.currentUser?.email.orEmpty(),
                        "action" to "CORRECT_ATTENDANCE",
                        "entityType" to "attendance",
                        "entityId" to docId,
                        "previousSummary" to previousStatus,
                        "newSummary" to "${status.name} ($correctionReason)",
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "attendance/$docId")
            Result.failure(e)
        }
    }

    suspend fun saveEvent(
        title: String,
        description: String,
        eventDate: String,
        location: String,
        authorizedResults: String,
        status: EventStatus,
        publicVisible: Boolean,
        existingId: String = ""
    ): Result<Unit> {
        if (title.trim().length < 2 || location.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Título y ubicación son obligatorios."))
        }
        val id = existingId.ifBlank { newId("evt") }
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val batch = db.batch()
            if (existingId.isBlank()) {
                batch.set(
                    db.collection("events").document(id),
                    mapOf(
                        "title" to title.trim(),
                        "description" to description.trim(),
                        "eventDate" to eventDate.trim(),
                        "location" to location.trim(),
                        "authorizedResults" to authorizedResults.trim(),
                        "status" to status.name,
                        "publicVisible" to publicVisible,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    db.collection("events").document(id),
                    mapOf(
                        "title" to title.trim(),
                        "description" to description.trim(),
                        "eventDate" to eventDate.trim(),
                        "location" to location.trim(),
                        "authorizedResults" to authorizedResults.trim(),
                        "status" to status.name,
                        "publicVisible" to publicVisible,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to actorEmail,
                    "action" to if (existingId.isBlank()) "CREATE_EVENT" else "UPDATE_EVENT",
                    "entityType" to "events",
                    "entityId" to id,
                    "newSummary" to "${title.trim()} (${status.name}) · ${eventDate.trim()}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "events/$id")
            Result.failure(e)
        }
    }

    suspend fun submitEnrollmentRequest(
        nombres: String,
        apellidos: String,
        contactEmail: String,
        contactPhone: String,
        disciplineName: String,
        categoryName: String,
        minorApplicant: Boolean,
        guardianName: String,
        guardianConsent: Boolean,
        message: String
    ): Result<String> {
        if (nombres.trim().isBlank() || apellidos.trim().isBlank()) {
            return Result.failure(IllegalArgumentException("Nombres y apellidos son obligatorios."))
        }
        if (contactPhone.trim().length < 6) {
            return Result.failure(IllegalArgumentException("Ingresa un teléfono o WhatsApp válido."))
        }
        if (minorApplicant && (guardianName.trim().length < 2 || !guardianConsent)) {
            return Result.failure(IllegalArgumentException("Para menores de edad, se requiere el nombre y autorización del padre, madre o tutor."))
        }
        val id = newId("enr")
        return try {
            val uid = requireUid()
            val settingsSnap = db.collection("appSettings").document("main").get().await()
            val maintenanceActive = settingsSnap.getBoolean("maintenanceEnabled") == true
            if (maintenanceActive) {
                return Result.failure(
                    IllegalStateException(
                        "Las inscripciones en línea están pausadas por mantenimiento. Utiliza el enlace de WhatsApp."
                    )
                )
            }
            val payload = mutableMapOf<String, Any>(
                "submittedByUid" to uid,
                "nombres" to nombres.trim(),
                "apellidos" to apellidos.trim(),
                "contactEmail" to contactEmail.trim(),
                "contactPhone" to contactPhone.trim(),
                "disciplineName" to disciplineName.trim(),
                "categoryName" to categoryName.trim(),
                "minorApplicant" to minorApplicant,
                "guardianName" to guardianName.trim(),
                "guardianConsent" to guardianConsent,
                "message" to message.trim().take(800),
                "status" to EnrollmentStatus.NEW.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("enrollmentRequests").document(id).set(payload).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "enrollmentRequests/$id")
            Result.failure(e)
        }
    }

    suspend fun updateEnrollmentStatus(requestId: String, status: EnrollmentStatus): Result<Unit> {
        return try {
            val adminUid = requireUid()
            val batch = db.batch()
            batch.update(
                db.collection("enrollmentRequests").document(requestId),
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to auth.currentUser?.email.orEmpty(),
                    "action" to "UPDATE_ENROLLMENT_STATUS",
                    "entityType" to "enrollmentRequests",
                    "entityId" to requestId,
                    "newSummary" to "Estado -> ${status.name}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "enrollmentRequests/$requestId")
            Result.failure(e)
        }
    }

    suspend fun saveWebsiteContent(content: WebsiteContent): Result<Unit> {
        val cleanPhone = content.contactPhone.trim().ifBlank { "934 349 867" }
        val phoneValidation = MaintenancePolicy.validateWhatsAppInput(cleanPhone)
        if (!phoneValidation.isValid) {
            return Result.failure(
                IllegalArgumentException(
                    phoneValidation.errorMessage ?: "El teléfono de contacto web debe ser válido."
                )
            )
        }
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val cleanMotto = content.motto.trim().ifBlank { "Formamos personas, vivimos basketball" }
            val batch = db.batch()
            batch.set(
                db.collection("websiteContent").document("main"),
                mapOf(
                    "headline" to content.headline.trim().ifBlank { "Sports Athletic Lambayeque" },
                    "motto" to cleanMotto,
                    "aboutText" to content.aboutText.trim().ifBlank { "Escuela de Básquetbol en Lambayeque." },
                    "contactPhone" to cleanPhone,
                    "instagramHandle" to content.instagramHandle.trim().ifBlank { "@sports.athleticlambayeque" },
                    "venueName" to content.venueName.trim().ifBlank { "Coliseo Deportivo I.E. N° 10104 Juan Fanning García" },
                    "venueAddress" to content.venueAddress.trim(),
                    "scheduleSummary" to content.scheduleSummary.trim(),
                    "faqSummary" to content.faqSummary.trim(),
                    "newsSummary" to content.newsSummary.trim(),
                    "published" to content.published,
                    "updatedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("auditLogs").document(newId("log")),
                mapOf(
                    "actorUid" to adminUid,
                    "actorEmail" to actorEmail,
                    "action" to "UPDATE_WEBSITE_CONTENT",
                    "entityType" to "websiteContent",
                    "entityId" to "main",
                    "newSummary" to "CMS actualizado · Tel: $cleanPhone · Lema: ${cleanMotto.take(60)}",
                    "outcome" to "SUCCESS",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "websiteContent/main")
            Result.failure(e)
        }
    }

    suspend fun saveAppSettings(
        settings: AcademySettings,
        previousSettings: AcademySettings? = null,
        actorName: String = ""
    ): Result<Unit> {
        val cleanWhatsapp = settings.whatsappNumber.trim().take(40)
        if (cleanWhatsapp.isNotBlank()) {
            val validation = MaintenancePolicy.validateWhatsAppInput(cleanWhatsapp)
            if (!validation.isValid) {
                return Result.failure(
                    IllegalArgumentException(
                        validation.errorMessage ?: "El número de WhatsApp ingresado no es válido."
                    )
                )
            }
        }
        return try {
            val adminUid = requireUid()
            val actorEmail = auth.currentUser?.email.orEmpty().trim().lowercase()
            val resolvedActorName = actorName.trim().ifBlank {
                auth.currentUser?.displayName?.trim().orEmpty().ifBlank { "Administración" }
            }
            val cleanWhatsappMsg = settings.whatsappInitialMessage.trim().take(500)
            val cleanMaintMsg = settings.maintenanceMessage.trim().take(800)
            val cleanReturn = settings.maintenanceEstimatedReturn.trim().take(120)
            val cleanContact = settings.officialContactInfo.trim().take(300)

            val settingsRef = db.collection("appSettings").document("main")
            val auditRef = db.collection("auditLogs").document(newId("log"))

            db.runTransaction { transaction ->
                val serverSnap = transaction.get(settingsRef)
                val serverExists = serverSnap.exists()
                val serverSettings = if (serverExists) {
                    serverSnap.toObject(AcademySettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    previousSettings
                }

                val prevMaint = serverSettings?.maintenanceEnabled == true
                val prevWhatsapp = serverSettings?.whatsappNumber.orEmpty()
                val maintenanceChangedOrFirst = !serverExists ||
                    prevMaint != settings.maintenanceEnabled ||
                    serverSettings?.maintenanceMessage != cleanMaintMsg ||
                    serverSettings?.maintenanceEstimatedReturn != cleanReturn

                val resolvedTimezone = settings.timezone.trim().ifBlank {
                    serverSettings?.timezone?.ifBlank { "America/Lima" } ?: "America/Lima"
                }
                val resolvedAcademyName = settings.academyName.trim().ifBlank {
                    serverSettings?.academyName?.ifBlank { "Sports Athletic Lambayeque" } ?: "Sports Athletic Lambayeque"
                }
                val resolvedPrimaryPhone = settings.primaryPhone.trim().ifBlank {
                    serverSettings?.primaryPhone.orEmpty()
                }.take(40)
                val resolvedPush = settings.pushConfigured || (serverSettings?.pushConfigured == true)
                val resolvedEmail = settings.emailConfigured || (serverSettings?.emailConfigured == true)

                val payload = mutableMapOf<String, Any>(
                    "timezone" to resolvedTimezone,
                    "academyName" to resolvedAcademyName,
                    "primaryPhone" to resolvedPrimaryPhone,
                    "pushConfigured" to resolvedPush,
                    "emailConfigured" to resolvedEmail,
                    "maintenanceEnabled" to settings.maintenanceEnabled,
                    "maintenanceMessage" to cleanMaintMsg,
                    "maintenanceEstimatedReturn" to cleanReturn,
                    "maintenanceUpdatedByUid" to if (maintenanceChangedOrFirst) {
                        adminUid
                    } else {
                        serverSettings?.maintenanceUpdatedByUid?.ifBlank { adminUid } ?: adminUid
                    },
                    "maintenanceUpdatedByName" to if (maintenanceChangedOrFirst) {
                        resolvedActorName
                    } else {
                        serverSettings?.maintenanceUpdatedByName?.ifBlank { resolvedActorName } ?: resolvedActorName
                    },
                    "whatsappNumber" to cleanWhatsapp,
                    "whatsappInitialMessage" to cleanWhatsappMsg,
                    "officialContactInfo" to cleanContact,
                    "updatedByUid" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (maintenanceChangedOrFirst || serverSettings?.maintenanceUpdatedAt == null) {
                    payload["maintenanceUpdatedAt"] = FieldValue.serverTimestamp()
                } else {
                    payload["maintenanceUpdatedAt"] = serverSettings.maintenanceUpdatedAt!!
                }

                val action = when {
                    !prevMaint && settings.maintenanceEnabled -> "ENABLE_MAINTENANCE_MODE"
                    prevMaint && !settings.maintenanceEnabled -> "DISABLE_MAINTENANCE_MODE"
                    else -> "UPDATE_APP_STATUS"
                }
                val prevSummary = if (!serverExists && previousSettings == null) {
                    "Sin configuración previa"
                } else {
                    "Mantenimiento=$prevMaint, WhatsApp=${prevWhatsapp.ifBlank { "sin configurar" }}"
                }
                val newSummary = "Mantenimiento=${settings.maintenanceEnabled}, Retorno=${cleanReturn.ifBlank { "no definido" }}, WhatsApp=${cleanWhatsapp.ifBlank { "sin configurar" }}"

                transaction.set(settingsRef, payload)
                transaction.set(
                    auditRef,
                    mapOf(
                        "actorUid" to adminUid,
                        "actorEmail" to actorEmail,
                        "action" to action,
                        "entityType" to "appSettings",
                        "entityId" to "main",
                        "previousSummary" to prevSummary.take(500),
                        "newSummary" to newSummary.take(500),
                        "outcome" to "SUCCESS",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "appSettings/main")
            Result.failure(e)
        }
    }
}
