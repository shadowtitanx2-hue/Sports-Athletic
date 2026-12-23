package com.example.network

import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = false)
data class ApiItemsResponse(
    val items: List<Map<String, Any?>> = emptyList()
)

@JsonClass(generateAdapter = false)
data class ApiSingleItemResponse(
    val item: Map<String, Any?> = emptyMap()
)

@JsonClass(generateAdapter = false)
data class ApiHealthResponse(
    val status: String = "",
    val database: String = "",
    val apiVersion: String = ""
)

@JsonClass(generateAdapter = false)
data class ApiPublicAppStatusDto(
    val academyName: String = "Sports Athletic Lambayeque",
    val timezone: String = "America/Lima",
    val primaryPhone: String = "",
    val maintenanceEnabled: Boolean = false,
    val maintenanceMessage: String = "",
    val maintenanceEstimatedReturn: String = "",
    val whatsappNumber: String = "",
    val whatsappInitialMessage: String = "",
    val officialContactInfo: String = "",
    val sportsTopsVisibleToStudents: Boolean = true,
    val sportsTopsVisibleToTeachers: Boolean = true
)

@JsonClass(generateAdapter = false)
data class ApiAuthSessionResponse(
    val needsActivation: Boolean = false,
    val mustResetAccessCode: Boolean = false,
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val phone: String = "",
    val photoUrl: String = "",
    val role: String = "GUEST",
    val status: String = "PENDING",
    val emailVerified: Boolean = false
)

@JsonClass(generateAdapter = false)
data class ApiSettingsWrapper(
    val settings: Map<String, Any?> = emptyMap()
)

@JsonClass(generateAdapter = false)
data class ApiUserWrapper(
    val user: Map<String, Any?> = emptyMap()
)

@JsonClass(generateAdapter = false)
data class ApiQrTokenResponse(
    val tokenId: String = "",
    val sessionId: String = "",
    val groupId: String = "",
    val nonce: String = "",
    val signature: String = "",
    val expiresAt: String = ""
)

@JsonClass(generateAdapter = false)
data class ApiIzipayStatusDto(
    val liveEnabled: Boolean = false,
    val environment: String = "TEST",
    val available: Boolean = false,
    val reason: String = ""
)

@JsonClass(generateAdapter = false)
data class ApiIzipaySessionDto(
    val transactionId: String = "",
    val orderId: String = "",
    val amountPen: Double = 0.0,
    val currency: String = "PEN"
)

@JsonClass(generateAdapter = false)
data class ApiIzipayVerifyDto(
    val verified: Boolean = false,
    val transactionId: String = ""
)

interface BackendApiService {

    // -------- PUBLIC --------
    @GET("api/v1/health")
    suspend fun health(): Response<ApiHealthResponse>

    @GET("api/v1/public/app-status")
    suspend fun getPublicAppStatus(): Response<ApiPublicAppStatusDto>

    @GET("api/v1/public/website-content")
    suspend fun getPublicWebsiteContent(): Response<ApiItemsResponse>

    @GET("api/v1/public/disciplines")
    suspend fun getPublicDisciplines(): Response<ApiItemsResponse>

    @GET("api/v1/public/categories")
    suspend fun getPublicCategories(): Response<ApiItemsResponse>

    @GET("api/v1/public/facilities")
    suspend fun getPublicFacilities(): Response<ApiItemsResponse>

    @GET("api/v1/public/events")
    suspend fun getPublicEvents(): Response<ApiItemsResponse>

    @GET("api/v1/public/tournaments")
    suspend fun getPublicTournaments(): Response<ApiItemsResponse>

    @GET("api/v1/public/reviews")
    suspend fun getPublicReviews(): Response<ApiItemsResponse>

    @GET("api/v1/public/sports-tv")
    suspend fun getPublicSportsTv(): Response<ApiItemsResponse>

    @GET("api/v1/public/sports-tops")
    suspend fun getPublicSportsTops(): Response<ApiItemsResponse>

    @POST("api/v1/public/enrollment-requests")
    suspend fun submitPublicEnrollmentRequest(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    // -------- AUTH & USERS --------
    @POST("api/v1/auth/session/ensure")
    suspend fun ensureSession(): Response<ApiAuthSessionResponse>

    @POST("api/v1/auth/first-access-setup")
    suspend fun activateWithAccessCode(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @POST("api/v1/auth/recovery-code/verify")
    suspend fun verifyRecoveryCode(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @POST("api/v1/auth/super-admin-recovery/verify")
    suspend fun verifySuperAdminRecoveryCode(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @GET("api/v1/auth/profile")
    suspend fun getOwnProfile(): Response<ApiUserWrapper>

    @PATCH("api/v1/auth/profile")
    suspend fun updateOwnProfile(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiUserWrapper>

    @GET("api/v1/users")
    suspend fun getUsers(): Response<ApiItemsResponse>

    @GET("api/v1/users/{uid}")
    suspend fun getUser(@Path("uid") uid: String): Response<ApiUserWrapper>

    @POST("api/v1/users")
    suspend fun createUser(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @PUT("api/v1/users/{uid}")
    suspend fun updateUser(
        @Path("uid") uid: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiUserWrapper>

    @PATCH("api/v1/users/{uid}/status")
    suspend fun updateUserStatus(
        @Path("uid") uid: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<Map<String, Any?>>

    @POST("api/v1/users/{uid}/reset-access")
    suspend fun resetUserAccess(@Path("uid") uid: String): Response<Map<String, Any?>>

    @GET("api/v1/auth/invites")
    suspend fun getInvites(): Response<ApiItemsResponse>

    @POST("api/v1/auth/invites")
    suspend fun createInvite(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @POST("api/v1/auth/invites/validate")
    suspend fun validateInvite(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @POST("api/v1/auth/invites/claim")
    suspend fun claimInvite(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiUserWrapper>

    @POST("api/v1/auth/invites/{id}/regenerate")
    suspend fun regenerateInvite(@Path("id") id: String): Response<Map<String, Any?>>

    @POST("api/v1/auth/invites/{id}/revoke")
    suspend fun revokeInvite(@Path("id") id: String): Response<Map<String, Any?>>

    @GET("api/v1/auth/admin-access-codes")
    suspend fun getAdminAccessCodes(): Response<ApiItemsResponse>

    @POST("api/v1/auth/admin-access-codes")
    suspend fun createAdminAccessCode(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @POST("api/v1/auth/admin-access-codes/verify")
    suspend fun verifyAdminAccessCode(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @GET("api/v1/auth/quotas")
    suspend fun getQuotas(): Response<Map<String, Any?>>

    // -------- ACADEMY & GUARDIANS --------
    @GET("api/v1/academy/settings")
    suspend fun getAdminSettings(): Response<ApiSettingsWrapper>

    @PUT("api/v1/academy/settings")
    suspend fun updateAdminSettings(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSettingsWrapper>

    @GET("api/v1/academy/disciplines")
    suspend fun getDisciplines(): Response<ApiItemsResponse>

    @POST("api/v1/academy/disciplines")
    suspend fun upsertDiscipline(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/academy/categories")
    suspend fun getCategories(): Response<ApiItemsResponse>

    @POST("api/v1/academy/categories")
    suspend fun createCategory(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/academy/facilities")
    suspend fun getFacilities(): Response<ApiItemsResponse>

    @POST("api/v1/academy/facilities")
    suspend fun createFacility(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/academy/groups")
    suspend fun getGroups(): Response<ApiItemsResponse>

    @POST("api/v1/academy/groups")
    suspend fun createGroup(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @PATCH("api/v1/academy/groups/{id}/status")
    suspend fun updateGroupStatus(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @POST("api/v1/academy/catalog/init")
    suspend fun initCatalog(): Response<Map<String, Any?>>

    @GET("api/v1/academy/website-content")
    suspend fun getWebsiteContent(): Response<ApiItemsResponse>

    @PUT("api/v1/academy/website-content")
    suspend fun updateWebsiteContent(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/academy/students")
    suspend fun getStudents(): Response<ApiItemsResponse>

    @POST("api/v1/academy/students")
    suspend fun upsertStudentProfile(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/academy/students/{uid}")
    suspend fun getStudent(@Path("uid") uid: String): Response<ApiSingleItemResponse>

    @GET("api/v1/academy/teachers")
    suspend fun getTeachers(): Response<ApiItemsResponse>

    @GET("api/v1/academy/events")
    suspend fun getEvents(): Response<ApiItemsResponse>

    @POST("api/v1/academy/events")
    suspend fun upsertEvent(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/academy/enrollment-requests")
    suspend fun getEnrollmentRequests(): Response<ApiItemsResponse>

    @PATCH("api/v1/academy/enrollment-requests/{id}")
    suspend fun updateEnrollmentRequestStatus(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/guardians/links")
    suspend fun getGuardianLinks(): Response<ApiItemsResponse>

    @POST("api/v1/guardians/links")
    suspend fun upsertGuardianLink(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @POST("api/v1/guardians/consents")
    suspend fun recordGuardianConsent(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    // -------- SCHEDULES & ATTENDANCE --------
    @GET("api/v1/schedules/templates")
    suspend fun getScheduleTemplates(): Response<ApiItemsResponse>

    @POST("api/v1/schedules/templates")
    suspend fun createScheduleTemplate(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/schedules/sessions")
    suspend fun getClassSessions(): Response<ApiItemsResponse>

    @POST("api/v1/schedules/sessions")
    suspend fun createClassSession(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @POST("api/v1/schedules/sessions/generate")
    suspend fun generateClassSessions(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @POST("api/v1/schedules/sessions/{id}/reschedule")
    suspend fun rescheduleClassSession(
        @Path("id") sessionId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @PATCH("api/v1/schedules/sessions/{id}/status")
    suspend fun updateClassSessionStatus(
        @Path("id") sessionId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @POST("api/v1/schedules/sessions/{id}/cancel")
    suspend fun cancelClassSession(
        @Path("id") sessionId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/schedules/change-requests")
    suspend fun getScheduleChangeRequests(): Response<ApiItemsResponse>

    @POST("api/v1/schedules/change-requests")
    suspend fun createScheduleChangeRequest(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @POST("api/v1/schedules/change-requests/{id}/review")
    suspend fun reviewScheduleChangeRequest(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/attendance/records")
    suspend fun getAttendanceRecords(@Query("studentUid") studentUid: String? = null): Response<ApiItemsResponse>

    @POST("api/v1/attendance/records")
    suspend fun recordManualAttendance(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/attendance/qr-tokens")
    suspend fun getQrTokens(): Response<ApiItemsResponse>

    @POST("api/v1/attendance/qr-tokens")
    suspend fun issueQrToken(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiQrTokenResponse>

    @POST("api/v1/attendance/qr-tokens/{tokenId}/revoke")
    suspend fun revokeQrToken(@Path("tokenId") tokenId: String): Response<Map<String, Any?>>

    @POST("api/v1/attendance/qr-checkin")
    suspend fun checkInWithQr(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    // -------- FINANCE & IZIPAY --------
    @GET("api/v1/finance/fees")
    suspend fun getStudentFees(@Query("studentUid") studentUid: String? = null): Response<ApiItemsResponse>

    @POST("api/v1/finance/fees")
    suspend fun createStudentFee(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @POST("api/v1/finance/fees/batch")
    suspend fun createFeesBatch(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @PATCH("api/v1/finance/fees/{feeId}/terms")
    suspend fun updateFeeTerms(
        @Path("feeId") feeId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @POST("api/v1/finance/fees/{feeId}/receipt")
    suspend fun submitFeeReceipt(
        @Path("feeId") feeId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @POST("api/v1/finance/fees/{feeId}/decision")
    suspend fun decideFeePayment(
        @Path("feeId") feeId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/finance/izipay/status")
    suspend fun getIzipayStatus(): Response<ApiIzipayStatusDto>

    @GET("api/v1/finance/izipay/transactions")
    suspend fun getIzipayTransactions(): Response<ApiItemsResponse>

    @POST("api/v1/finance/izipay/sessions")
    suspend fun createIzipaySession(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiIzipaySessionDto>

    @POST("api/v1/finance/izipay/verify")
    suspend fun verifyIzipayPayment(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiIzipayVerifyDto>

    // -------- SPORTS --------
    @GET("api/v1/sports/training-plans")
    suspend fun getTrainingPlans(): Response<ApiItemsResponse>

    @POST("api/v1/sports/training-plans")
    suspend fun createTrainingPlan(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @PUT("api/v1/sports/training-plans/{id}")
    suspend fun updateTrainingPlan(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @PATCH("api/v1/sports/training-plans/{id}/status")
    suspend fun updateTrainingPlanStatus(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @DELETE("api/v1/sports/training-plans/{id}")
    suspend fun deleteTrainingPlan(@Path("id") id: String): Response<Map<String, Any?>>

    @GET("api/v1/sports/evaluations")
    suspend fun getEvaluations(@Query("studentUid") studentUid: String? = null): Response<ApiItemsResponse>

    @POST("api/v1/sports/evaluations")
    suspend fun createEvaluation(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/incidents")
    suspend fun getIncidents(): Response<ApiItemsResponse>

    @POST("api/v1/sports/incidents")
    suspend fun createIncident(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/achievements")
    suspend fun getAchievements(@Query("studentUid") studentUid: String? = null): Response<ApiItemsResponse>

    @POST("api/v1/sports/achievements")
    suspend fun createAchievement(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/tops")
    suspend fun getSportsTops(): Response<ApiItemsResponse>

    @POST("api/v1/sports/tops/recompute")
    suspend fun recomputeSportsTops(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @GET("api/v1/sports/live-sessions")
    suspend fun getLiveSportsSessions(): Response<ApiItemsResponse>

    @POST("api/v1/sports/live-sessions")
    suspend fun createLiveSportsSession(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @PATCH("api/v1/sports/live-sessions/{id}/status")
    suspend fun updateLiveSportsSessionStatus(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/live-sessions/{id}/events")
    suspend fun getLiveSportsEvents(@Path("id") id: String): Response<ApiItemsResponse>

    @POST("api/v1/sports/live-sessions/{id}/events")
    suspend fun createLiveSportsEvent(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/rankings")
    suspend fun getPlayerRankings(): Response<ApiItemsResponse>

    @POST("api/v1/sports/rankings")
    suspend fun upsertPlayerRanking(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/tournaments")
    suspend fun getTournaments(): Response<ApiItemsResponse>

    @POST("api/v1/sports/tournaments")
    suspend fun upsertTournament(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/tournaments/{id}/teams")
    suspend fun getTournamentTeams(@Path("id") id: String): Response<ApiItemsResponse>

    @POST("api/v1/sports/tournaments/{id}/teams")
    suspend fun createTournamentTeam(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @DELETE("api/v1/sports/tournament-teams/{teamId}")
    suspend fun deleteTournamentTeam(@Path("teamId") teamId: String): Response<Map<String, Any?>>

    @GET("api/v1/sports/tournament-matches")
    suspend fun getTournamentMatches(@Query("tournamentId") tournamentId: String? = null): Response<ApiItemsResponse>

    @POST("api/v1/sports/tournament-matches/batch")
    suspend fun createTournamentMatchesBatch(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @PATCH("api/v1/sports/tournament-matches/{matchId}/score")
    suspend fun updateMatchScore(
        @Path("matchId") matchId: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/call-ups")
    suspend fun getTeamCallUps(): Response<ApiItemsResponse>

    @POST("api/v1/sports/call-ups")
    suspend fun upsertTeamCallUp(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/lineups")
    suspend fun getTeamLineups(): Response<ApiItemsResponse>

    @POST("api/v1/sports/lineups")
    suspend fun upsertTeamLineup(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @DELETE("api/v1/sports/lineups/{id}")
    suspend fun deleteTeamLineup(@Path("id") id: String): Response<Map<String, Any?>>

    @GET("api/v1/sports/challenges")
    suspend fun getChallenges(): Response<ApiItemsResponse>

    @POST("api/v1/sports/challenges")
    suspend fun upsertChallenge(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/challenges/participations")
    suspend fun getChallengeParticipations(): Response<ApiItemsResponse>

    @PATCH("api/v1/sports/challenges/{id}/progress")
    suspend fun updateChallengeProgress(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/sports/sports-tv")
    suspend fun getSportsTv(): Response<ApiItemsResponse>

    @POST("api/v1/sports/sports-tv")
    suspend fun upsertSportsTvItem(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    // -------- NOTIFICATIONS, INVENTORY & INSTITUTIONAL --------
    @GET("api/v1/notifications/announcements")
    suspend fun getAnnouncements(): Response<ApiItemsResponse>

    @POST("api/v1/notifications/announcements")
    suspend fun createAnnouncement(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/notifications/announcements/{id}/versions")
    suspend fun getAnnouncementVersions(@Path("id") id: String): Response<ApiItemsResponse>

    @POST("api/v1/notifications/announcements/{id}/versions")
    suspend fun createAnnouncementNewVersion(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<Map<String, Any?>>

    @POST("api/v1/notifications/announcements/{id}/opened")
    suspend fun markAnnouncementOpened(@Path("id") id: String): Response<Map<String, Any?>>

    @POST("api/v1/notifications/announcements/{id}/acknowledge")
    suspend fun acknowledgeAnnouncement(@Path("id") id: String): Response<Map<String, Any?>>

    @GET("api/v1/notifications/deliveries")
    suspend fun getNotificationDeliveries(): Response<ApiItemsResponse>

    @GET("api/v1/notifications/acknowledgements")
    suspend fun getNotificationAcknowledgements(): Response<ApiItemsResponse>

    @GET("api/v1/notifications/inbox")
    suspend fun getUserNotifications(): Response<ApiItemsResponse>

    @POST("api/v1/notifications/inbox/{id}/read")
    suspend fun markUserNotificationRead(@Path("id") id: String): Response<Map<String, Any?>>

    @POST("api/v1/notifications/dispatch")
    suspend fun dispatchNotifications(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @GET("api/v1/notifications/dispatch-logs")
    suspend fun getNotificationDispatchLogs(): Response<ApiItemsResponse>

    @GET("api/v1/notifications/preferences")
    suspend fun getNotificationPreferences(): Response<Map<String, Any?>>

    @PUT("api/v1/notifications/preferences")
    suspend fun updateNotificationPreferences(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @POST("api/v1/notifications/fcm-tokens")
    suspend fun registerFcmToken(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @DELETE("api/v1/notifications/fcm-tokens")
    suspend fun deactivateFcmTokens(): Response<Map<String, Any?>>

    @GET("api/v1/inventory/items")
    suspend fun getInventoryItems(): Response<ApiItemsResponse>

    @POST("api/v1/inventory/items")
    suspend fun createInventoryItem(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/inventory/movements")
    suspend fun getInventoryMovements(): Response<ApiItemsResponse>

    @POST("api/v1/inventory/movements")
    suspend fun recordInventoryMovement(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<Map<String, Any?>>

    @GET("api/v1/institutional/documents")
    suspend fun getInstitutionalDocuments(): Response<ApiItemsResponse>

    @POST("api/v1/institutional/documents")
    suspend fun upsertInstitutionalDocument(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @GET("api/v1/institutional/student-requests")
    suspend fun getStudentRequests(): Response<ApiItemsResponse>

    @POST("api/v1/institutional/student-requests")
    suspend fun createStudentRequest(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @PATCH("api/v1/institutional/student-requests/{id}")
    suspend fun reviewStudentRequest(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/institutional/reviews")
    suspend fun getReviews(): Response<ApiItemsResponse>

    @POST("api/v1/institutional/reviews")
    suspend fun createReview(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @PATCH("api/v1/institutional/reviews/{id}")
    suspend fun moderateReview(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/institutional/complaints")
    suspend fun getComplaints(): Response<ApiItemsResponse>

    @POST("api/v1/institutional/complaints")
    suspend fun createComplaint(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @PATCH("api/v1/institutional/complaints/{id}")
    suspend fun updateComplaint(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/institutional/privacy-requests")
    suspend fun getPrivacyRequests(): Response<ApiItemsResponse>

    @POST("api/v1/institutional/privacy-requests")
    suspend fun createPrivacyRequest(@Body body: Map<String, @JvmSuppressWildcards Any?>): Response<ApiSingleItemResponse>

    @PATCH("api/v1/institutional/privacy-requests/{id}")
    suspend fun updatePrivacyRequest(
        @Path("id") id: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<ApiSingleItemResponse>

    @GET("api/v1/institutional/audit-logs")
    suspend fun getAuditLogs(@Query("limit") limit: Int = 100): Response<ApiItemsResponse>
}
