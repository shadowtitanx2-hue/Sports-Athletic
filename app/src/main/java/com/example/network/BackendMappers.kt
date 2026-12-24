package com.example.network

import com.example.model.*
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal object BackendMappers {
    private val isoMillis = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val isoSec = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val dateOnly = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun str(map: Map<String, Any?>, vararg keys: String, default: String = ""): String {
        for (k in keys) {
            val v = map[k]
            if (v is String) return v
            if (v != null) return v.toString()
        }
        return default
    }

    fun bool(map: Map<String, Any?>, vararg keys: String, default: Boolean = false): Boolean {
        for (k in keys) {
            when (val v = map[k]) {
                is Boolean -> return v
                is Number -> return v.toInt() != 0
                is String -> return v.equals("true", ignoreCase = true) || v == "1"
            }
        }
        return default
    }

    fun lng(map: Map<String, Any?>, vararg keys: String, default: Long = 0L): Long {
        for (k in keys) {
            when (val v = map[k]) {
                is Number -> return v.toLong()
                is String -> v.toLongOrNull()?.let { return it }
            }
        }
        return default
    }

    fun dbl(map: Map<String, Any?>, vararg keys: String, default: Double = 0.0): Double {
        for (k in keys) {
            when (val v = map[k]) {
                is Number -> return v.toDouble()
                is String -> v.toDoubleOrNull()?.let { return it }
            }
        }
        return default
    }

    @Suppress("UNCHECKED_CAST")
    fun strList(map: Map<String, Any?>, vararg keys: String): List<String> {
        for (k in keys) {
            val v = map[k]
            if (v is List<*>) return v.mapNotNull { it?.toString() }
        }
        return emptyList()
    }

    fun ts(map: Map<String, Any?>, vararg keys: String): Timestamp? {
        for (k in keys) {
            val v = map[k] ?: continue
            if (v is Timestamp) return v
            if (v is String && v.isNotBlank()) {
                val clean = v.trim()
                val d = runCatching { synchronized(isoMillis) { isoMillis.parse(clean) } }.getOrNull()
                    ?: runCatching { synchronized(isoSec) { isoSec.parse(clean) } }.getOrNull()
                    ?: runCatching { synchronized(dateOnly) { dateOnly.parse(clean.take(10)) } }.getOrNull()
                if (d != null) return Timestamp(d)
            }
        }
        return null
    }

    fun splitFullName(fullName: String): Pair<String, String> {
        val parts = fullName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return (parts.firstOrNull().orEmpty()) to parts.drop(1).joinToString(" ")
    }

    fun parseMinutesFromHhMm(hhMm: String, fallback: Long = 1080L): Long {
        val parts = hhMm.trim().split(":")
        val h = parts.getOrNull(0)?.toLongOrNull() ?: return fallback
        val m = parts.getOrNull(1)?.toLongOrNull() ?: 0L
        return h * 60L + m
    }

    fun formatMinutesHhMm(minutes: Long): String {
        val clamped = minutes.coerceIn(0L, 1439L)
        return "%02d:%02d".format(clamped / 60L, clamped % 60L)
    }

    fun toUserAccount(m: Map<String, Any?>): UserAccount {
        val uid = str(m, "uid", "userId", "id")
        val display = str(m, "display_name", "displayName")
        val (nFromDisplay, aFromDisplay) = splitFullName(display)
        return UserAccount(
            id = uid,
            userId = uid,
            email = str(m, "email"),
            nombres = str(m, "nombres", default = nFromDisplay),
            apellidos = str(m, "apellidos", default = aFromDisplay),
            phone = str(m, "phone"),
            role = str(m, "role", default = UserRole.GUEST.name),
            status = str(m, "status", default = AccountStatus.ACTIVE.name),
            activationStatus = if (bool(m, "needsActivation")) "PENDING_ACTIVATION" else str(m, "activationStatus", default = "ACTIVATED"),
            groupId = str(m, "group_id", "groupId"),
            disciplineId = str(m, "discipline_id", "disciplineId"),
            categoryId = str(m, "category_id", "categoryId"),
            mustResetAccessCode = bool(m, "mustResetAccessCode", "must_reset_access_code"),
            lastLoginAt = ts(m, "last_login_at", "lastLoginAt"),
            createdAt = ts(m, "created_at", "createdAt"),
            updatedAt = ts(m, "updated_at", "updatedAt")
        )
    }

    fun toAcademySettings(m: Map<String, Any?>): AcademySettings {
        val def = AcademySettings()
        return AcademySettings(
            id = str(m, "id", default = "main"),
            timezone = str(m, "timezone", default = def.timezone),
            academyName = str(m, "academy_name", "academyName", default = def.academyName),
            primaryPhone = str(m, "primary_phone", "primaryPhone"),
            pushConfigured = bool(m, "push_configured", "pushConfigured", default = def.pushConfigured),
            emailConfigured = bool(m, "email_configured", "emailConfigured", default = def.emailConfigured),
            maintenanceEnabled = bool(m, "maintenance_enabled", "maintenanceEnabled", default = def.maintenanceEnabled),
            maintenanceMessage = str(m, "maintenance_message", "maintenanceMessage", default = def.maintenanceMessage),
            maintenanceEstimatedReturn = str(m, "maintenance_estimated_return", "maintenanceEstimatedReturn"),
            maintenanceUpdatedByUid = str(m, "maintenance_updated_by_uid", "maintenanceUpdatedByUid"),
            maintenanceUpdatedByName = str(m, "maintenance_updated_by_name", "maintenanceUpdatedByName"),
            maintenanceUpdatedAt = ts(m, "maintenance_updated_at", "maintenanceUpdatedAt"),
            whatsappNumber = str(m, "whatsapp_number", "whatsappNumber"),
            whatsappInitialMessage = str(m, "whatsapp_initial_message", "whatsappInitialMessage", default = def.whatsappInitialMessage),
            officialContactInfo = str(m, "official_contact_info", "officialContactInfo"),
            defaultMonthlyFeePen = dbl(m, "default_monthly_fee_pen", "defaultMonthlyFeePen", default = def.defaultMonthlyFeePen),
            defaultFeeDueDay = lng(m, "default_fee_due_day", "defaultFeeDueDay", default = def.defaultFeeDueDay),
            sportsTopsVisibleToStudents = bool(m, "sports_tops_visible_to_students", "sportsTopsVisibleToStudents", default = def.sportsTopsVisibleToStudents),
            sportsTopsVisibleToTeachers = bool(m, "sports_tops_visible_to_teachers", "sportsTopsVisibleToTeachers", default = def.sportsTopsVisibleToTeachers),
            izipayEnabled = bool(m, "izipay_enabled", "izipayEnabled", default = false),
            izipayEnvironment = str(m, "izipay_environment", "izipayEnvironment", default = "TEST"),
            izipayMerchantId = str(m, "izipay_merchant_id", "izipayMerchantId"),
            izipayPublicKey = str(m, "izipay_public_key", "izipayPublicKey"),
            izipayEndpoint = str(m, "izipay_endpoint", "izipayEndpoint", default = def.izipayEndpoint),
            feeRemindersEnabled = bool(m, "fee_reminders_enabled", "feeRemindersEnabled", default = def.feeRemindersEnabled),
            reminderDaysBeforeDue = lng(m, "reminder_days_before_due", "reminderDaysBeforeDue", default = def.reminderDaysBeforeDue),
            overdueRemindersEnabled = bool(m, "overdue_reminders_enabled", "overdueRemindersEnabled", default = def.overdueRemindersEnabled),
            announcementPushDefaultEnabled = bool(m, "announcement_push_default_enabled", "announcementPushDefaultEnabled", default = def.announcementPushDefaultEnabled),
            parentPortalEnabled = bool(m, "parent_portal_enabled", "parentPortalEnabled", default = false),
            parentConsentVersion = str(m, "parent_consent_version", "parentConsentVersion", default = def.parentConsentVersion),
            parentConsentSummary = str(m, "parent_consent_summary", "parentConsentSummary", default = def.parentConsentSummary),
            updatedByUid = str(m, "updated_by_uid", "updatedByUid"),
            updatedAt = ts(m, "updated_at", "updatedAt")
        )
    }

    fun toMemberInvite(m: Map<String, Any?>): MemberInvite {
        val (nom, ape) = splitFullName(str(m, "invited_name", "invitedName"))
        return MemberInvite(
            id = str(m, "id"),
            email = str(m, "invited_email", "email"),
            nombres = str(m, "nombres", default = nom),
            apellidos = str(m, "apellidos", default = ape),
            role = str(m, "role", default = UserRole.STUDENT.name),
            groupId = str(m, "group_id", "groupId"),
            disciplineId = str(m, "discipline_id", "disciplineId"),
            categoryId = str(m, "category_id", "categoryId"),
            codeHash = str(m, "token_hash", "codeHash"),
            status = str(m, "status", default = "PENDING"),
            claimedByUid = str(m, "accepted_by_uid", "claimedByUid"),
            createdByUid = str(m, "created_by_uid", "createdByUid"),
            expiresAt = ts(m, "expires_at", "expiresAt"),
            createdAt = ts(m, "created_at", "createdAt")
        )
    }

    fun toAdminAccessCode(m: Map<String, Any?>): AdminAccessCode = AdminAccessCode(
        id = str(m, "id"),
        email = str(m, "target_email", "email"),
        codeHash = str(m, "code_hash", "codeHash"),
        requireOnLogin = true,
        lockedBySuperAdmin = str(m, "role") == "ADMIN",
        updatedByUid = str(m, "created_by_uid", "updatedByUid"),
        createdAt = ts(m, "created_at", "createdAt")
    )

    fun toStudentProfile(m: Map<String, Any?>): StudentProfile {
        val uid = str(m, "uid", "userId", "id")
        val (nom, ape) = splitFullName(str(m, "full_name", "fullName"))
        return StudentProfile(
            id = uid,
            userId = uid,
            nombres = str(m, "nombres", default = nom),
            apellidos = str(m, "apellidos", default = ape),
            groupId = str(m, "group_id", "groupId"),
            disciplineId = str(m, "discipline_id", "disciplineId"),
            categoryId = str(m, "category_id", "categoryId"),
            status = str(m, "enrollment_status", "status", default = AccountStatus.ACTIVE.name),
            createdAt = ts(m, "joined_at", "created_at"),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toTeacherProfile(m: Map<String, Any?>): TeacherProfile {
        val uid = str(m, "uid", "userId", "id")
        val (nom, ape) = splitFullName(str(m, "full_name", "fullName"))
        return TeacherProfile(
            id = uid,
            userId = uid,
            nombres = str(m, "nombres", default = nom),
            apellidos = str(m, "apellidos", default = ape),
            specialty = str(m, "specialty"),
            status = if (bool(m, "active", default = true)) AccountStatus.ACTIVE.name else AccountStatus.INACTIVE.name,
            createdAt = ts(m, "created_at"),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toDiscipline(m: Map<String, Any?>): Discipline = Discipline(
        id = str(m, "id"),
        name = str(m, "name"),
        description = str(m, "description"),
        publicInfo = str(m, "description"),
        status = if (bool(m, "active", default = true)) AccountStatus.ACTIVE.name else AccountStatus.INACTIVE.name,
        createdAt = ts(m, "created_at"),
        updatedAt = ts(m, "updated_at")
    )

    fun toCategory(m: Map<String, Any?>): Category {
        val minAge = lng(m, "min_age", "minAge", default = 5)
        val maxAge = lng(m, "max_age", "maxAge", default = 18)
        return Category(
            id = str(m, "id"),
            name = str(m, "name"),
            ageRangeLabel = "$minAge-$maxAge años",
            description = str(m, "gender", default = "MIXTO"),
            status = if (bool(m, "active", default = true)) AccountStatus.ACTIVE.name else AccountStatus.INACTIVE.name,
            createdAt = ts(m, "created_at")
        )
    }

    fun toFacility(m: Map<String, Any?>): Facility = Facility(
        id = str(m, "id"),
        name = str(m, "name"),
        address = str(m, "address"),
        district = str(m, "city", "district"),
        capacity = lng(m, "capacity", default = 30),
        status = if (bool(m, "active", default = true)) AccountStatus.ACTIVE.name else AccountStatus.INACTIVE.name,
        createdAt = ts(m, "created_at")
    )

    fun toTrainingGroup(m: Map<String, Any?>): TrainingGroup = TrainingGroup(
        id = str(m, "id"),
        name = str(m, "name"),
        description = str(m, "schedule_summary", "description"),
        disciplineId = str(m, "discipline_id", "disciplineId"),
        categoryId = str(m, "category_id", "categoryId"),
        coachUid = str(m, "teacher_uid", "coachUid"),
        facilityId = str(m, "facility_id", "facilityId"),
        capacity = lng(m, "max_capacity", "capacity", default = 25),
        status = if (bool(m, "active", default = true)) AccountStatus.ACTIVE.name else AccountStatus.INACTIVE.name,
        createdAt = ts(m, "created_at"),
        updatedAt = ts(m, "updated_at")
    )

    fun toScheduleTemplate(m: Map<String, Any?>): ScheduleTemplate = ScheduleTemplate(
        id = str(m, "id"),
        groupId = str(m, "group_id", "groupId"),
        facilityId = str(m, "facility_id", "facilityId"),
        coachUid = str(m, "teacher_uid", "coachUid"),
        dayOfWeek = lng(m, "day_of_week", "dayOfWeek", default = 1L),
        startMinutes = parseMinutesFromHhMm(str(m, "start_time", "startTime", default = "18:00"), 1080L),
        endMinutes = parseMinutesFromHhMm(str(m, "end_time", "endTime", default = "19:00"), 1140L),
        status = if (bool(m, "active", default = true)) "ACTIVE" else "INACTIVE",
        createdAt = ts(m, "created_at")
    )

    fun toClassSession(m: Map<String, Any?>): ClassSession = ClassSession(
        id = str(m, "id"),
        templateId = str(m, "template_id", "templateId"),
        sessionDate = str(m, "session_date", "sessionDate").take(10),
        startMinutes = parseMinutesFromHhMm(str(m, "start_time", "startTime", default = "18:00"), 1080L),
        endMinutes = parseMinutesFromHhMm(str(m, "end_time", "endTime", default = "19:00"), 1140L),
        groupId = str(m, "group_id", "groupId"),
        coachUid = str(m, "teacher_uid", "coachUid"),
        facilityId = str(m, "facility_id", "facilityId"),
        status = when (val raw = str(m, "status", default = SessionStatus.SCHEDULED.name)) {
            "COMPLETED" -> SessionStatus.FINISHED.name
            else -> raw
        },
        cancelReason = str(m, "cancellation_reason", "cancelReason"),
        notes = str(m, "topic", "notes"),
        createdAt = ts(m, "created_at"),
        updatedAt = ts(m, "updated_at")
    )

    fun toScheduleChangeRequest(m: Map<String, Any?>): ScheduleChangeRequest = ScheduleChangeRequest(
        id = str(m, "id"),
        sessionId = str(m, "session_id", "sessionId"),
        groupId = str(m, "group_id", "groupId"),
        requestedByUid = str(m, "requested_by_uid", "requestedByUid"),
        proposedDate = str(m, "requested_date", "proposedDate").take(10),
        proposedStartMinutes = parseMinutesFromHhMm(str(m, "requested_start_time", default = "18:00"), 1080L),
        reason = str(m, "reason"),
        status = str(m, "status", default = ChangeRequestStatus.PENDING.name),
        reviewedByUid = str(m, "decided_by_uid", "reviewedByUid"),
        createdAt = ts(m, "created_at")
    )

    fun toAttendanceRecord(m: Map<String, Any?>): AttendanceRecord = AttendanceRecord(
        id = str(m, "id"),
        sessionId = str(m, "session_id", "sessionId"),
        groupId = str(m, "group_id", "groupId"),
        studentUid = str(m, "student_uid", "studentUid"),
        status = str(m, "status", default = AttendanceStatus.PRESENT.name),
        sportObservation = str(m, "notes", "sportObservation"),
        recordedByUid = str(m, "recorded_by_uid", "recordedByUid"),
        checkInSource = str(m, "method", "checkInSource", default = "MANUAL"),
        qrTokenId = str(m, "qr_token_id", "qrTokenId"),
        createdAt = ts(m, "recorded_at", "created_at"),
        updatedAt = ts(m, "updated_at")
    )

    fun toAttendanceQrToken(m: Map<String, Any?>): AttendanceQrToken {
        val tokenId = str(m, "token_id", "tokenId", "id")
        return AttendanceQrToken(
            id = tokenId,
            tokenId = tokenId,
            sessionId = str(m, "session_id", "sessionId"),
            groupId = str(m, "group_id", "groupId"),
            coachUid = str(m, "issued_by_uid", "coachUid"),
            expiresAt = ts(m, "expires_at", "expiresAt"),
            revoked = bool(m, "revoked", default = false),
            nonce = str(m, "nonce"),
            signature = str(m, "signature"),
            createdAt = ts(m, "created_at")
        )
    }

    fun toStudentFee(m: Map<String, Any?>): StudentFee {
        val period = str(m, "period_key", "periodKey")
        val yearVal = period.substringBefore("-", "2026").toLongOrNull() ?: 2026L
        val monthVal = period.substringAfter("-", "1").toLongOrNull() ?: 1L
        val amount = dbl(m, "amount_pen", "finalAmountPen", default = 70.0)
        return StudentFee(
            id = str(m, "id"),
            studentUid = str(m, "student_uid", "studentUid"),
            groupId = str(m, "group_id", "groupId"),
            month = monthVal,
            year = yearVal,
            originalAmountPen = amount,
            finalAmountPen = amount,
            dueDate = str(m, "due_date", "dueDate").take(10),
            status = str(m, "status", default = FeeStatus.PENDIENTE.name),
            paymentMethod = str(m, "payment_method", "paymentMethod", default = PaymentMethodType.NONE.name),
            transactionRef = str(m, "receipt_reference", "transactionRef"),
            receiptNote = str(m, "concept", "receiptNote"),
            confirmedByUid = str(m, "reviewed_by_uid", "confirmedByUid"),
            rejectionReason = str(m, "rejection_reason", "rejectionReason"),
            createdAt = ts(m, "created_at"),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toIzipayTransaction(m: Map<String, Any?>): IzipayTransaction = IzipayTransaction(
        id = str(m, "id"),
        feeId = str(m, "fee_id", "feeId"),
        studentUid = str(m, "student_uid", "studentUid"),
        orderId = str(m, "external_order_id", "orderId"),
        amountPen = dbl(m, "amount_pen", "amountPen"),
        currency = str(m, "currency", default = "PEN"),
        status = str(m, "status", default = IzipayTxStatus.INITIATED.name),
        externalTransactionId = str(m, "external_tx_id", "externalTransactionId"),
        krHashVerified = bool(m, "verified_hmac", "krHashVerified"),
        createdAt = ts(m, "created_at"),
        updatedAt = ts(m, "updated_at")
    )

    fun toAnnouncement(m: Map<String, Any?>): Announcement {
        val rawGroupId = str(m, "group_id", "targetGroupId")
        val rawDisciplineId = str(m, "discipline_id", "disciplineId", "targetDisciplineId")
        val rawCategoryId = str(m, "category_id", "categoryId", "targetCategoryId")
        val explicitTargetAudience = str(m, "target_audience", "targetAudience")
        val rawAudienceRole = str(m, "audience_role")
        val mappedAudience = when {
            explicitTargetAudience.isNotBlank() -> when (explicitTargetAudience.uppercase()) {
                "STUDENT" -> TargetAudience.STUDENTS.name
                "TEACHER" -> TargetAudience.TEACHERS.name
                else -> explicitTargetAudience.uppercase()
            }
            rawAudienceRole.equals("STUDENT", ignoreCase = true) -> TargetAudience.STUDENTS.name
            rawAudienceRole.equals("TEACHER", ignoreCase = true) -> TargetAudience.TEACHERS.name
            rawGroupId.isNotBlank() -> TargetAudience.GROUP.name
            rawCategoryId.isNotBlank() -> TargetAudience.CATEGORY.name
            rawDisciplineId.isNotBlank() -> TargetAudience.DISCIPLINE.name
            else -> rawAudienceRole.ifBlank { TargetAudience.ALL.name }
        }
        return Announcement(
            id = str(m, "id"),
            title = str(m, "title"),
            body = str(m, "body"),
            priority = str(m, "priority", default = AnnouncementPriority.INFO.name),
            requiresAck = bool(m, "require_acknowledgement", "requiresAck"),
            targetAudience = mappedAudience,
            targetGroupId = rawGroupId,
            targetDisciplineId = rawDisciplineId,
            targetCategoryId = rawCategoryId,
            version = lng(m, "version", default = 1L),
            createdByUid = str(m, "published_by_uid", "createdByUid"),
            createdAt = ts(m, "published_at", "created_at"),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toNotificationDelivery(m: Map<String, Any?>): NotificationDelivery = NotificationDelivery(
        id = str(m, "id"),
        announcementId = str(m, "announcement_id", "announcementId"),
        userId = str(m, "recipient_uid", "userId"),
        status = str(m, "status", default = DeliveryStatus.PENDING.name),
        openedAt = ts(m, "opened_at", "openedAt"),
        confirmedAt = ts(m, "acknowledged_at", "confirmedAt"),
        createdAt = ts(m, "created_at")
    )

    fun toNotificationAcknowledgement(m: Map<String, Any?>): NotificationAcknowledgement = NotificationAcknowledgement(
        id = str(m, "id"),
        announcementId = str(m, "announcement_id", "announcementId"),
        version = lng(m, "announcement_version", "version", default = 1L),
        userId = str(m, "user_uid", "userId"),
        confirmedAt = ts(m, "acknowledged_at", "confirmedAt")
    )

    fun toNotificationPreference(m: Map<String, Any?>): NotificationPreference {
        val uid = str(m, "uid", "userId", "id")
        return NotificationPreference(
            id = uid,
            userId = uid,
            allowNormalInternal = bool(m, "announcements_push", "allowNormalInternal", default = true),
            allowPush = bool(m, "announcements_push", "allowPush", default = true),
            allowEmail = bool(m, "email_digest", "allowEmail", default = false),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toAcademyEvent(m: Map<String, Any?>): AcademyEvent = AcademyEvent(
        id = str(m, "id"),
        title = str(m, "title"),
        description = str(m, "description"),
        eventDate = str(m, "event_date", "eventDate").take(10),
        location = str(m, "location"),
        publicVisible = bool(m, "public_visible", "publicVisible", default = true),
        createdAt = ts(m, "created_at"),
        updatedAt = ts(m, "updated_at")
    )

    fun toEnrollmentRequest(m: Map<String, Any?>): EnrollmentRequest {
        val (nom, ape) = splitFullName(str(m, "applicant_name", "applicantName"))
        return EnrollmentRequest(
            id = str(m, "id"),
            nombres = nom,
            apellidos = ape,
            contactEmail = str(m, "applicant_email", "contactEmail"),
            contactPhone = str(m, "applicant_phone", "contactPhone"),
            disciplineName = str(m, "discipline_id", "disciplineName"),
            message = str(m, "notes", "message"),
            status = str(m, "status", default = EnrollmentStatus.NEW.name),
            createdAt = ts(m, "created_at")
        )
    }

    fun toWebsiteContent(items: List<Map<String, Any?>>): WebsiteContent {
        val first = items.firstOrNull() ?: return WebsiteContent(id = "main")
        return WebsiteContent(
            id = str(first, "id", default = "main"),
            headline = str(first, "title", "headline"),
            motto = str(first, "subtitle", "motto"),
            aboutText = str(first, "body", "aboutText"),
            published = bool(first, "published", default = true),
            updatedAt = ts(first, "updated_at")
        )
    }

    fun toAuditLogEntry(m: Map<String, Any?>): AuditLogEntry = AuditLogEntry(
        id = str(m, "id"),
        actorUid = str(m, "actor_uid", "actorUid"),
        actorEmail = str(m, "actor_email", "actorEmail"),
        action = str(m, "action"),
        entityType = str(m, "entity_type", "entityType"),
        entityId = str(m, "entity_id", "entityId"),
        previousSummary = str(m, "previous_summary", "previousSummary"),
        newSummary = str(m, "new_summary", "newSummary"),
        outcome = str(m, "outcome", default = "SUCCESS"),
        createdAt = ts(m, "created_at")
    )

    fun toGuardianLink(m: Map<String, Any?>): GuardianLink {
        val rawStatus = str(m, "status", default = GuardianLinkStatus.PENDING_VERIFICATION.name).trim().uppercase()
        val mappedStatus = when (rawStatus) {
            "PENDING" -> GuardianLinkStatus.PENDING_VERIFICATION.name
            "ACTIVE", "REVOKED", "PENDING_VERIFICATION" -> rawStatus
            else -> GuardianLinkStatus.PENDING_VERIFICATION.name
        }
        return GuardianLink(
            id = str(m, "id"),
            guardianUid = str(m, "parent_uid", "guardianUid"),
            studentUid = str(m, "student_uid", "studentUid"),
            relationship = str(m, "relationship", default = "PADRE_MADRE"),
            status = mappedStatus,
            verifiedByUid = str(m, "approved_by_uid", "verifiedByUid"),
            createdAt = ts(m, "created_at"),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toGuardianConsent(m: Map<String, Any?>): GuardianConsent = GuardianConsent(
        id = str(m, "id"),
        guardianUid = str(m, "parent_uid", "guardianUid"),
        studentUid = str(m, "student_uid", "studentUid"),
        consentVersion = str(m, "consent_version", "consentVersion", default = "v1"),
        accepted = bool(m, "accepted", default = true),
        acceptedAt = ts(m, "accepted_at")
    )

    fun toTrainingPlan(m: Map<String, Any?>): TrainingPlan = TrainingPlan(
        id = str(m, "id"),
        groupId = str(m, "group_id", "groupId"),
        coachUid = str(m, "teacher_uid", "coachUid"),
        planDate = str(m, "session_date", "planDate").take(10),
        title = str(m, "title"),
        objective = str(m, "objective"),
        status = str(m, "status", default = "PUBLISHED"),
        createdAt = ts(m, "created_at"),
        updatedAt = ts(m, "updated_at")
    )

    fun toSportEvaluation(m: Map<String, Any?>): SportEvaluation = SportEvaluation(
        id = str(m, "id"),
        studentUid = str(m, "student_uid", "studentUid"),
        groupId = str(m, "group_id", "groupId"),
        coachUid = str(m, "teacher_uid", "coachUid"),
        evaluationDate = str(m, "evaluated_at", "evaluationDate").take(10),
        technicalScore = dbl(m, "technical_score", "technicalScore"),
        tacticalScore = dbl(m, "tactical_score", "tacticalScore"),
        physicalScore = dbl(m, "physical_score", "physicalScore"),
        attitudeScore = dbl(m, "attitude_score", "attitudeScore"),
        overallScore = dbl(m, "overall_score", "overallScore"),
        observations = str(m, "comments", "observations"),
        createdAt = ts(m, "created_at")
    )

    fun toSportIncident(m: Map<String, Any?>): SportIncident = SportIncident(
        id = str(m, "id"),
        groupId = str(m, "group_id", "groupId"),
        studentUid = str(m, "student_uid", "studentUid"),
        coachUid = str(m, "reported_by_uid", "coachUid"),
        title = str(m, "category", "title"),
        description = str(m, "description"),
        severity = str(m, "severity", default = IncidentSeverity.LOW.name),
        status = if (bool(m, "resolved", default = false)) IncidentStatus.RESOLVED.name else IncidentStatus.OPEN.name,
        createdAt = ts(m, "created_at")
    )

    fun toStudentAchievement(m: Map<String, Any?>): StudentAchievement = StudentAchievement(
        id = str(m, "id"),
        studentUid = str(m, "student_uid", "studentUid"),
        title = str(m, "title"),
        description = str(m, "description"),
        awardedByUid = str(m, "awarded_by_uid", "awardedByUid"),
        createdAt = ts(m, "awarded_at", "created_at")
    )

    fun toStudentRequest(m: Map<String, Any?>): StudentRequest = StudentRequest(
        id = str(m, "id"),
        studentUid = str(m, "student_uid", "studentUid"),
        requestType = str(m, "request_type", "requestType", default = StudentRequestType.ADMIN_INQUIRY.name),
        subject = str(m, "subject"),
        details = str(m, "description", "details"),
        status = str(m, "status", default = StudentRequestStatus.PENDING.name),
        resolutionNotes = str(m, "response_notes", "resolutionNotes"),
        reviewedByUid = str(m, "handled_by_uid", "reviewedByUid"),
        createdAt = ts(m, "created_at")
    )

    fun toInstitutionalDocument(m: Map<String, Any?>): InstitutionalDocument = InstitutionalDocument(
        id = str(m, "id"),
        title = str(m, "title"),
        contentBody = str(m, "content", "contentBody"),
        category = str(m, "category", default = DocumentCategory.REGULATION.name),
        audience = str(m, "audience", default = TargetAudience.ALL.name),
        externalUrl = str(m, "document_url", "externalUrl"),
        versionLabel = str(m, "version", "versionLabel", default = "1.0"),
        active = bool(m, "published", default = true),
        uploadedByUid = str(m, "updated_by_uid"),
        updatedAt = ts(m, "updated_at")
    )

    fun toUserNotification(m: Map<String, Any?>): UserNotification = UserNotification(
        id = str(m, "id"),
        recipientUid = str(m, "user_uid", "recipientUid"),
        title = str(m, "title"),
        message = str(m, "body", "message"),
        category = str(m, "category", default = NotificationCategory.ADMINISTRATIVE.name),
        isRead = str(m, "read_at").isNotBlank(),
        relatedEntityType = str(m, "reference_type"),
        relatedEntityId = str(m, "reference_id"),
        createdAt = ts(m, "created_at")
    )

    fun toSportsTopEntry(m: Map<String, Any?>): SportsTopEntry = SportsTopEntry(
        id = str(m, "id"),
        studentUid = str(m, "student_uid", "studentUid"),
        displayName = str(m, "student_name", "displayName"),
        disciplineId = str(m, "discipline_id", "disciplineId"),
        periodLabel = str(m, "period_key", "periodLabel"),
        participationScore = dbl(m, "metric_value", "participationScore"),
        createdAtTimestamp = ts(m, "created_at")
    )

    private fun SportsTopEntry(
        id: String,
        studentUid: String,
        displayName: String,
        disciplineId: String,
        periodLabel: String,
        participationScore: Double,
        createdAtTimestamp: Timestamp?
    ) = SportsTopEntry(
        id = id,
        studentUid = studentUid,
        displayName = displayName,
        disciplineId = disciplineId,
        periodLabel = periodLabel,
        participationScore = participationScore,
        updatedAt = createdAtTimestamp
    )

    fun toInventoryItem(m: Map<String, Any?>): InventoryItem {
        val total = lng(m, "total_qty", "quantity", default = 0L)
        val avail = lng(m, "available_qty", default = total)
        return InventoryItem(
            id = str(m, "id"),
            name = str(m, "name"),
            category = str(m, "category", default = "EQUIPAMIENTO"),
            location = str(m, "facility_id", "location"),
            quantity = total,
            loanedQuantity = (total - avail).coerceAtLeast(0L),
            minStock = lng(m, "min_threshold", "minStock", default = 2L),
            condition = str(m, "condition", default = InventoryCondition.GOOD.name),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toInventoryMovement(m: Map<String, Any?>): InventoryMovement = InventoryMovement(
        id = str(m, "id"),
        itemId = str(m, "item_id", "itemId"),
        movementType = str(m, "movement_type", "movementType", default = InventoryMovementType.ENTRY.name),
        quantityDelta = lng(m, "quantity", "quantityDelta"),
        responsibleName = str(m, "borrower_uid", "responsibleName"),
        reason = str(m, "notes", "reason"),
        actorUid = str(m, "actor_uid", "actorUid"),
        createdAt = ts(m, "created_at")
    )

    fun toLiveSportsSession(m: Map<String, Any?>): LiveSportsSession = LiveSportsSession(
        id = str(m, "id"),
        title = str(m, "title"),
        disciplineId = str(m, "discipline_id", "disciplineId"),
        groupId = str(m, "group_id", "groupId"),
        coachUid = str(m, "created_by_uid", "coachUid"),
        status = str(m, "status", default = LiveSessionStatus.DRAFT.name),
        startedAt = ts(m, "started_at"),
        updatedAt = ts(m, "updated_at")
    )

    @Suppress("UNCHECKED_CAST")
    fun toPlayerRankingReport(m: Map<String, Any?>): PlayerRankingReport {
        val studentUid = str(m, "student_uid", "studentUid")
        val points = lng(m, "points")
        val matches = lng(m, "matches_played", "matchesPlayed")
        val goals = lng(m, "goals_or_scores", "goalsOrScores")
        val assists = lng(m, "assists")
        val rankPos = lng(m, "rank_position", "rankPosition", default = 1L).coerceAtLeast(1L)
        val rawEntries = (m["entries"] as? List<*>)?.mapNotNull { entryAny ->
            val em = entryAny as? Map<String, Any?> ?: return@mapNotNull null
            PlayerRankingEntry(
                position = lng(em, "position", default = 1L).coerceAtLeast(1L),
                studentUid = str(em, "student_uid", "studentUid"),
                studentId = str(em, "student_id", "studentId", default = str(em, "student_uid", "studentUid")),
                participantName = str(em, "participant_name", "participantName", "student_name"),
                jerseyNumber = str(em, "jersey_number", "jerseyNumber"),
                score = dbl(em, "score"),
                participationCount = lng(em, "participation_count", "participationCount"),
                performanceSummary = str(em, "performance_summary", "performanceSummary")
            )
        }.orEmpty()
        val entries = if (rawEntries.isNotEmpty()) {
            rawEntries
        } else if (studentUid.isNotBlank() || points != 0L || matches != 0L || goals != 0L || assists != 0L) {
            listOf(
                PlayerRankingEntry(
                    position = rankPos,
                    studentUid = studentUid,
                    studentId = studentUid,
                    participantName = str(m, "student_name", "participantName", default = studentUid.ifBlank { "Deportista" }),
                    score = points.toDouble(),
                    indicators = buildMap {
                        put("points", points)
                        if (goals != 0L) put("goals_or_scores", goals)
                        if (assists != 0L) put("assists", assists)
                    },
                    participationCount = matches,
                    performanceSummary = "Puntos: $points · Partidos: $matches"
                )
            )
        } else {
            emptyList()
        }
        val participantUids = strList(m, "participantUids").ifEmpty {
            listOfNotNull(studentUid.takeIf { it.isNotBlank() })
        }
        return PlayerRankingReport(
            id = str(m, "id"),
            periodKey = str(m, "season", "periodKey"),
            disciplineId = str(m, "discipline_id", "disciplineId"),
            groupId = str(m, "group_id", "groupId"),
            participantUids = participantUids,
            overallSummary = str(m, "overallSummary", default = "Puntos: $points · Partidos: $matches"),
            entries = entries,
            status = str(m, "status", default = LiveRankingStatus.APPROVED_PUBLISHED.name),
            publicVisibility = bool(m, "public_visible", "publicVisibility", default = false),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toTournament(m: Map<String, Any?>): Tournament {
        val rawStatus = str(m, "status", default = TournamentStatus.OPEN.name).trim().uppercase()
        val mappedStatus = when (rawStatus) {
            "UPCOMING" -> TournamentStatus.OPEN.name
            "ACTIVE" -> TournamentStatus.IN_PROGRESS.name
            "FINISHED" -> TournamentStatus.COMPLETED.name
            "CANCELLED" -> TournamentStatus.CANCELLED.name
            else -> rawStatus
        }
        return Tournament(
            id = str(m, "id"),
            name = str(m, "name"),
            disciplineId = str(m, "discipline_id", "disciplineId"),
            categoryId = str(m, "category_id", "categoryId"),
            startDate = str(m, "start_date", "startDate").take(10),
            endDate = str(m, "end_date", "endDate").take(10),
            venue = str(m, "location", "venue"),
            status = mappedStatus,
            publicVisible = bool(m, "public_visible", "publicVisible", default = true),
            createdByUid = str(m, "created_by_uid"),
            createdAt = ts(m, "created_at")
        )
    }

    fun toTournamentTeam(m: Map<String, Any?>): TournamentTeam = TournamentTeam(
        id = str(m, "id"),
        tournamentId = str(m, "tournament_id", "tournamentId"),
        name = str(m, "name"),
        groupId = str(m, "group_id", "groupId"),
        coachName = str(m, "coach_name", "coachName")
    )

    fun toTournamentMatch(m: Map<String, Any?>): TournamentMatch = TournamentMatch(
        id = str(m, "id"),
        tournamentId = str(m, "tournament_id", "tournamentId"),
        homeTeamId = str(m, "home_team_id", "homeTeamId"),
        awayTeamId = str(m, "away_team_id", "awayTeamId"),
        matchDate = str(m, "match_date", "matchDate").take(10),
        venue = str(m, "venue"),
        status = str(m, "status", default = MatchStatus.SCHEDULED.name),
        homeScore = lng(m, "home_score", "homeScore"),
        awayScore = lng(m, "away_score", "awayScore"),
        resultVersion = lng(m, "result_version", "resultVersion", default = 1L),
        updatedAt = ts(m, "updated_at")
    )

    fun toTeamCallUp(m: Map<String, Any?>): TeamCallUp = TeamCallUp(
        id = str(m, "id"),
        title = str(m, "title"),
        groupId = str(m, "group_id", "groupId"),
        matchId = str(m, "match_id", "matchId"),
        eventDate = str(m, "event_date", "eventDate").take(10),
        venue = str(m, "location", "venue"),
        participantUids = strList(m, "player_uids", "participantUids"),
        status = CallUpStatus.PUBLISHED.name,
        createdAt = ts(m, "created_at")
    )

    fun toTeamLineup(m: Map<String, Any?>): TeamLineup = TeamLineup(
        id = str(m, "id"),
        groupId = str(m, "group_id", "groupId"),
        callUpId = str(m, "call_up_id", "callUpId"),
        formationLabel = str(m, "formation", "formationLabel", default = "4-3-3"),
        notes = str(m, "notes"),
        status = LineupStatus.PUBLISHED.name,
        updatedAt = ts(m, "updated_at")
    )

    fun toChallenge(m: Map<String, Any?>): AcademyChallenge = AcademyChallenge(
        id = str(m, "id"),
        title = str(m, "title"),
        description = str(m, "description"),
        disciplineId = str(m, "discipline_id", "disciplineId"),
        status = if (bool(m, "active", default = true)) ChallengeStatus.ACTIVE.name else ChallengeStatus.COMPLETED.name,
        endDate = str(m, "ends_at", "endDate").take(10),
        createdByUid = str(m, "created_by_uid"),
        createdAt = ts(m, "created_at")
    )

    fun toSportsTvItem(m: Map<String, Any?>): SportsTvItem = SportsTvItem(
        id = str(m, "id"),
        title = str(m, "title"),
        summary = str(m, "description", "summary"),
        externalUrl = str(m, "video_url", "externalUrl"),
        thumbnailUrl = str(m, "thumbnail_url", "thumbnailUrl"),
        disciplineId = str(m, "discipline_id", "disciplineId"),
        published = bool(m, "public_visible", "published", default = true),
        createdByUid = str(m, "created_by_uid"),
        createdAt = ts(m, "created_at")
    )

    fun toReview(m: Map<String, Any?>): Review = Review(
        id = str(m, "id"),
        authorUid = str(m, "author_uid", "authorUid"),
        authorName = str(m, "author_name", "authorName"),
        rating = lng(m, "rating", default = 5).toInt(),
        comment = str(m, "comment"),
        status = if (bool(m, "published", default = true)) ReviewStatus.APPROVED.name else ReviewStatus.PENDING_MODERATION.name,
        createdAt = ts(m, "created_at")
    )

    fun toComplaint(m: Map<String, Any?>): Complaint {
        val rawStatus = str(m, "status", default = ComplaintStatus.RECEIVED.name).trim().uppercase()
        val mappedStatus = when (rawStatus) {
            "OPEN" -> ComplaintStatus.RECEIVED.name
            "IN_PROGRESS" -> ComplaintStatus.UNDER_INVESTIGATION.name
            "RESOLVED" -> ComplaintStatus.RESOLVED.name
            "CLOSED" -> ComplaintStatus.CLOSED.name
            else -> rawStatus
        }
        return Complaint(
            id = str(m, "id"),
            authorUid = str(m, "reporter_uid", "authorUid"),
            authorName = str(m, "reporter_name", "authorName"),
            contactMedium = str(m, "reporter_email", "contactMedium"),
            complaintType = str(m, "category", "complaintType", default = ComplaintType.CLAIM.name),
            problemDescription = str(m, "detail", "problemDescription"),
            status = mappedStatus,
            officialResponse = str(m, "resolution_notes", "officialResponse"),
            createdAt = ts(m, "created_at")
        )
    }

    fun toPrivacyRequest(m: Map<String, Any?>): PrivacyRequest = PrivacyRequest(
        id = str(m, "id"),
        userUid = str(m, "user_uid", "userUid"),
        requestType = str(m, "request_type", "requestType", default = PrivacyRequestType.DELETE_DATA.name),
        details = str(m, "reason", "details"),
        status = str(m, "status", default = PrivacyRequestStatus.PENDING.name),
        handledByUid = str(m, "handled_by_uid", "handledByUid"),
        createdAt = ts(m, "created_at")
    )

    fun toAnnouncementVersion(m: Map<String, Any?>): AnnouncementVersion = AnnouncementVersion(
        id = str(m, "id"),
        announcementId = str(m, "announcement_id", "announcementId"),
        version = lng(m, "version", default = 1L),
        title = str(m, "title"),
        body = str(m, "body"),
        editedByUid = str(m, "edited_by_uid", "editedByUid"),
        createdAt = ts(m, "created_at")
    )

    fun toNotificationDispatchLog(m: Map<String, Any?>): NotificationDispatchLog = NotificationDispatchLog(
        id = str(m, "id"),
        type = str(m, "channel", "type", default = "IN_APP"),
        targetUid = str(m, "target_uid", "targetUid"),
        recipientUid = str(m, "target_uid", "recipientUid"),
        status = str(m, "status", default = "SENT"),
        channel = str(m, "channel", default = "IN_APP"),
        title = str(m, "error_code", "title"),
        createdAt = ts(m, "dispatched_at", "created_at")
    )

    fun toChallengeParticipation(m: Map<String, Any?>): ChallengeParticipation {
        val statusStr = str(m, "status", default = "JOINED")
        return ChallengeParticipation(
            id = str(m, "id"),
            challengeId = str(m, "challenge_id", "challengeId"),
            studentUid = str(m, "student_uid", "studentUid"),
            progressValue = when (statusStr) {
                "VERIFIED" -> 100.0
                "SUBMITTED" -> 75.0
                "JOINED" -> 25.0
                else -> 0.0
            },
            completed = statusStr == "VERIFIED",
            note = str(m, "evidence_note", "note"),
            updatedAt = ts(m, "updated_at")
        )
    }

    fun toLiveSportsEvent(m: Map<String, Any?>): LiveSportsEvent = LiveSportsEvent(
        id = str(m, "id"),
        sessionId = str(m, "session_id", "sessionId"),
        studentUid = str(m, "player_uid", "studentUid"),
        participantName = str(m, "player_name", "participantName"),
        metricKey = str(m, "event_type", "metricKey"),
        metricLabel = str(m, "event_type", "metricLabel"),
        valueDelta = 1L,
        note = str(m, "detail", "note"),
        recordedByUid = str(m, "created_by_uid", "recordedByUid"),
        recordedAt = ts(m, "created_at")
    )

    @Suppress("UNCHECKED_CAST")
    fun toUserCreationQuota(m: Map<String, Any?>, uid: String): UserCreationQuota {
        val personalMap = (m["creatorUsage"] as? Map<String, Any?>)
            ?: m.takeIf { it["currentUsers"] != null }
        if (personalMap != null) {
            val used = lng(personalMap, "currentUsers").toInt().coerceAtLeast(0)
            val max = lng(personalMap, "maximumUsers", default = 3L).toInt()
            val remaining = if (max < 0) -1 else lng(
                personalMap,
                "remainingUsers",
                default = (max - used).coerceAtLeast(0).toLong()
            ).toInt().coerceAtLeast(0)
            return UserCreationQuota(
                id = str(personalMap, "scope", default = str(m, "scope", default = uid)),
                creatorUid = uid,
                maximumUsers = max,
                currentUsers = used,
                remainingUsers = remaining,
                updatedAt = ts(personalMap, "updated_at") ?: ts(m, "updated_at")
            )
        }
        val usageMap = (m["usage"] as? Map<String, Any?>) ?: m
        val limitsMap = m["limits"] as? Map<String, Any?>
        val used = (
            lng(usageMap, "admins_created") +
                lng(usageMap, "teachers_created") +
                lng(usageMap, "students_created") +
                lng(usageMap, "parents_created")
            ).toInt()
        val maxFromLimits = limitsMap?.let {
            (
                lng(it, "ADMIN") +
                    lng(it, "TEACHER") +
                    lng(it, "STUDENT") +
                    lng(it, "PARENT")
                ).toInt()
        }?.takeIf { it > 0 } ?: 100
        return UserCreationQuota(
            id = str(usageMap, "scope", default = str(m, "scope", default = "GLOBAL")),
            creatorUid = uid,
            maximumUsers = maxFromLimits,
            currentUsers = used,
            remainingUsers = (maxFromLimits - used).coerceAtLeast(0),
            updatedAt = ts(usageMap, "updated_at") ?: ts(m, "updated_at")
        )
    }
}
