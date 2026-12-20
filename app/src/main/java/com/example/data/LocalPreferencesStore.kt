package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.RankingHistorySnapshot
import com.example.model.VideoAnalysisProposalRecord
import com.example.security.MAX_SAVED_ACCOUNTS
import com.example.security.SavedAccountRecord
import com.example.security.SavedAccountsCodec
import com.example.util.ReportGenerationHistoryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class LocalPushDiagnosticsSnapshot(
    val installationId: String = "",
    val permissionAsked: Boolean = false,
    val lastTokenRegisteredAtIso: String = "",
    val lastTokenActiveAtIso: String = "",
    val tokenStatus: String = "UNREGISTERED",
    val tokenMasked: String = "",
    val appVersion: String = "",
    val receivedCount: Int = 0,
    val displayedCount: Int = 0,
    val openedCount: Int = 0,
    val dedupedCount: Int = 0,
    val lastReceivedAtIso: String = ""
)

private val Context.sportsPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "sports_athletic_prefs")

class LocalPreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.sportsPrefsDataStore

    val rememberedEmail: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_REMEMBERED_EMAIL].orEmpty()
    }

    val rememberEmailEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_REMEMBER_EMAIL_ENABLED] ?: true
    }

    val savedAccounts: Flow<List<SavedAccountRecord>> = dataStore.data.map { prefs ->
        SavedAccountsCodec.decodePreservingExtended(prefs[KEY_SAVED_ACCOUNTS_JSON])
    }

    val pendingInviteCode: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_PENDING_INVITE_CODE].orEmpty()
    }

    val sportsTvFavoriteIds: Flow<Set<String>> = dataStore.data.map { prefs ->
        parseCsvSet(prefs[KEY_SPORTSTV_FAVORITES_CSV])
    }

    val sportsTvHistoryIds: Flow<List<String>> = dataStore.data.map { prefs ->
        prefs[KEY_SPORTSTV_HISTORY_CSV]
            .orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    val mutedNotificationCategories: Flow<Set<String>> = dataStore.data.map { prefs ->
        parseCsvSet(prefs[KEY_MUTED_NOTIF_CATEGORIES_CSV])
    }

    val reportHistory: Flow<List<ReportGenerationHistoryItem>> = dataStore.data.map { prefs ->
        decodeReportHistory(prefs[KEY_REPORT_HISTORY_JSON])
    }

    val videoAnalysisProposals: Flow<List<VideoAnalysisProposalRecord>> = dataStore.data.map { prefs ->
        decodeVideoProposals(prefs[KEY_VIDEO_PROPOSALS_JSON])
    }

    val rankingSnapshots: Flow<List<RankingHistorySnapshot>> = dataStore.data.map { prefs ->
        decodeRankingSnapshots(prefs[KEY_RANKING_SNAPSHOTS_JSON])
    }

    val hasSeenCinematicIntro: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_HAS_SEEN_CINEMATIC_INTRO] ?: false
    }

    val notificationPermissionAsked: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_NOTIFICATION_PERMISSION_ASKED] ?: false
    }

    val installationId: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_INSTALLATION_ID].orEmpty()
    }

    val receivedPushDedupeKeys: Flow<Set<String>> = dataStore.data.map { prefs ->
        parseCsvSet(prefs[KEY_RECEIVED_PUSH_DEDUPE_CSV])
    }

    val localPushDiagnostics: Flow<LocalPushDiagnosticsSnapshot> = dataStore.data.map { prefs ->
        LocalPushDiagnosticsSnapshot(
            installationId = prefs[KEY_INSTALLATION_ID].orEmpty(),
            permissionAsked = prefs[KEY_NOTIFICATION_PERMISSION_ASKED] ?: false,
            lastTokenRegisteredAtIso = prefs[KEY_PUSH_TOKEN_REGISTERED_AT].orEmpty(),
            lastTokenActiveAtIso = prefs[KEY_PUSH_TOKEN_LAST_ACTIVE_AT].orEmpty(),
            tokenStatus = prefs[KEY_PUSH_TOKEN_STATUS].orEmpty().ifBlank { "UNREGISTERED" },
            tokenMasked = prefs[KEY_PUSH_TOKEN_MASKED].orEmpty(),
            appVersion = prefs[KEY_PUSH_APP_VERSION].orEmpty(),
            receivedCount = prefs[KEY_PUSH_RECEIVED_COUNT] ?: 0,
            displayedCount = prefs[KEY_PUSH_DISPLAYED_COUNT] ?: 0,
            openedCount = prefs[KEY_PUSH_OPENED_COUNT] ?: 0,
            dedupedCount = prefs[KEY_PUSH_DEDUPED_COUNT] ?: 0,
            lastReceivedAtIso = prefs[KEY_PUSH_LAST_RECEIVED_AT].orEmpty()
        )
    }

    suspend fun setRememberedEmail(email: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_REMEMBER_EMAIL_ENABLED] = enabled
            if (enabled && email.isNotBlank()) {
                prefs[KEY_REMEMBERED_EMAIL] = email.trim()
            } else if (!enabled) {
                prefs.remove(KEY_REMEMBERED_EMAIL)
            }
        }
    }

    suspend fun setPendingInviteCode(email: String, code: String) {
        dataStore.edit { prefs ->
            val cleanCode = code.trim()
            val cleanEmail = email.trim().lowercase()
            if (cleanCode.isNotBlank()) {
                prefs[KEY_PENDING_INVITE_CODE] = cleanCode
                prefs[KEY_PENDING_INVITE_EMAIL] = cleanEmail
            } else {
                prefs.remove(KEY_PENDING_INVITE_CODE)
                prefs.remove(KEY_PENDING_INVITE_EMAIL)
            }
        }
    }

    suspend fun getPendingInviteCodeForEmail(email: String): String? {
        var result: String? = null
        dataStore.edit { prefs ->
            val savedEmail = prefs[KEY_PENDING_INVITE_EMAIL].orEmpty()
            if (savedEmail.isNotBlank() && savedEmail.equals(email.trim(), ignoreCase = true)) {
                result = prefs[KEY_PENDING_INVITE_CODE]
            }
        }
        return result
    }

    suspend fun clearPendingInviteCode() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PENDING_INVITE_CODE)
            prefs.remove(KEY_PENDING_INVITE_EMAIL)
        }
    }

    suspend fun upsertSavedAccount(record: SavedAccountRecord, isSuperAdminActive: Boolean = false): Result<List<SavedAccountRecord>> {
        var result: Result<List<SavedAccountRecord>> = Result.success(emptyList())
        dataStore.edit { prefs ->
            val current = SavedAccountsCodec.decodePreservingExtended(prefs[KEY_SAVED_ACCOUNTS_JSON])
            val alreadyExists = SavedAccountsCodec.containsAccount(
                current,
                candidateUid = record.uid,
                candidateEmail = record.email
            )
            val preserveExtended = isSuperAdminActive || (alreadyExists && current.size > MAX_SAVED_ACCOUNTS)
            val updated = SavedAccountsCodec.upsertAccount(
                current,
                record,
                MAX_SAVED_ACCOUNTS,
                isSuperAdminActive = preserveExtended
            )
            result = updated
            updated.onSuccess { list ->
                prefs[KEY_SAVED_ACCOUNTS_JSON] = SavedAccountsCodec.encode(list, preserveExtended)
            }
        }
        return result
    }

    suspend fun updateSavedAccountIfPresent(record: SavedAccountRecord, isSuperAdminActive: Boolean = false): List<SavedAccountRecord> {
        var updatedList: List<SavedAccountRecord> = emptyList()
        dataStore.edit { prefs ->
            val current = SavedAccountsCodec.decodePreservingExtended(prefs[KEY_SAVED_ACCOUNTS_JSON])
            val preserveExtended = isSuperAdminActive || current.size > MAX_SAVED_ACCOUNTS
            updatedList = SavedAccountsCodec.updateIfPresent(
                current,
                record,
                MAX_SAVED_ACCOUNTS,
                isSuperAdminActive = preserveExtended
            )
            prefs[KEY_SAVED_ACCOUNTS_JSON] = SavedAccountsCodec.encode(updatedList, preserveExtended)
        }
        return updatedList
    }

    suspend fun removeSavedAccount(
        uidOrEmail: String,
        isSuperAdminActive: Boolean = false
    ): List<SavedAccountRecord> {
        var updatedList: List<SavedAccountRecord> = emptyList()
        val needle = uidOrEmail.trim().lowercase()
        dataStore.edit { prefs ->
            val current = SavedAccountsCodec.decodePreservingExtended(prefs[KEY_SAVED_ACCOUNTS_JSON])
            val removedRecords = current.filter {
                it.uid.trim().equals(uidOrEmail.trim(), ignoreCase = true) || it.normalizedEmail == needle
            }
            updatedList = SavedAccountsCodec.removeAccount(current, uidOrEmail)
            if (updatedList.isEmpty()) {
                prefs.remove(KEY_SAVED_ACCOUNTS_JSON)
            } else {
                // Preserve remaining records if they were legitimately saved under an authorized SUPER_ADMIN session.
                val preserveExtended = isSuperAdminActive || current.size > MAX_SAVED_ACCOUNTS
                prefs[KEY_SAVED_ACCOUNTS_JSON] = SavedAccountsCodec.encode(
                    updatedList,
                    isSuperAdminActive = preserveExtended
                )
            }
            val remembered = prefs[KEY_REMEMBERED_EMAIL].orEmpty().trim().lowercase()
            if (remembered.isNotBlank() && (remembered == needle || removedRecords.any { it.normalizedEmail == remembered })) {
                prefs.remove(KEY_REMEMBERED_EMAIL)
            }
        }
        return updatedList
    }

    suspend fun clearAllSavedAccounts() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SAVED_ACCOUNTS_JSON)
            prefs.remove(KEY_REMEMBERED_EMAIL)
        }
    }

    /**
     * Clears user-scoped local caches and temporary session artifacts on sign-out or account switch
     * so private data from one user never leaks to another user on the same device.
     * Deliberately preserves remembered account identity descriptors (up to 3, zero credentials)
     * and device-level UI flags (such as intro completion).
     */
    suspend fun clearTemporarySessionData() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PENDING_INVITE_CODE)
            prefs.remove(KEY_PENDING_INVITE_EMAIL)
            prefs.remove(KEY_SPORTSTV_FAVORITES_CSV)
            prefs.remove(KEY_SPORTSTV_HISTORY_CSV)
            prefs.remove(KEY_MUTED_NOTIF_CATEGORIES_CSV)
            prefs.remove(KEY_REPORT_HISTORY_JSON)
            prefs.remove(KEY_VIDEO_PROPOSALS_JSON)
            prefs.remove(KEY_RANKING_SNAPSHOTS_JSON)
            prefs.remove(KEY_RECEIVED_PUSH_DEDUPE_CSV)
            prefs.remove(KEY_PUSH_TOKEN_REGISTERED_AT)
            prefs.remove(KEY_PUSH_TOKEN_LAST_ACTIVE_AT)
            prefs.remove(KEY_PUSH_TOKEN_STATUS)
            prefs.remove(KEY_PUSH_TOKEN_MASKED)
            prefs.remove(KEY_PUSH_RECEIVED_COUNT)
            prefs.remove(KEY_PUSH_DISPLAYED_COUNT)
            prefs.remove(KEY_PUSH_OPENED_COUNT)
            prefs.remove(KEY_PUSH_DEDUPED_COUNT)
            prefs.remove(KEY_PUSH_LAST_RECEIVED_AT)
        }
    }

    val rawSavedAccountsJson: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_SAVED_ACCOUNTS_JSON].orEmpty()
    }

    suspend fun toggleSportsTvFavorite(itemId: String): Boolean {
        val clean = itemId.trim()
        if (clean.isBlank()) return false
        var added = false
        dataStore.edit { prefs ->
            val set = parseCsvSet(prefs[KEY_SPORTSTV_FAVORITES_CSV]).toMutableSet()
            added = if (clean in set) { set.remove(clean); false } else { set.add(clean); true }
            prefs[KEY_SPORTSTV_FAVORITES_CSV] = set.joinToString(",")
        }
        return added
    }

    suspend fun recordSportsTvView(itemId: String) {
        val clean = itemId.trim()
        if (clean.isBlank()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SPORTSTV_HISTORY_CSV]
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() && it != clean }
            prefs[KEY_SPORTSTV_HISTORY_CSV] = (listOf(clean) + current).take(30).joinToString(",")
        }
    }

    suspend fun toggleMutedNotificationCategory(categoryName: String) {
        val clean = categoryName.trim().uppercase()
        if (clean.isBlank()) return
        dataStore.edit { prefs ->
            val set = parseCsvSet(prefs[KEY_MUTED_NOTIF_CATEGORIES_CSV]).toMutableSet()
            if (clean in set) set.remove(clean) else set.add(clean)
            prefs[KEY_MUTED_NOTIF_CATEGORIES_CSV] = set.joinToString(",")
        }
    }

    suspend fun appendReportHistory(item: ReportGenerationHistoryItem) {
        dataStore.edit { prefs ->
            val current = decodeReportHistory(prefs[KEY_REPORT_HISTORY_JSON])
            val updated = (listOf(item) + current).take(25)
            val arr = JSONArray()
            updated.forEach { r ->
                arr.put(
                    JSONObject()
                        .put("id", r.id)
                        .put("reportType", r.reportType)
                        .put("reportLabel", r.reportLabel)
                        .put("format", r.format)
                        .put("filterSummary", r.filterSummary)
                        .put("rowCount", r.rowCount)
                        .put("generatedAtIso", r.generatedAtIso)
                )
            }
            prefs[KEY_REPORT_HISTORY_JSON] = arr.toString()
        }
    }

    suspend fun appendVideoAnalysisProposal(record: VideoAnalysisProposalRecord) {
        dataStore.edit { prefs ->
            val current = decodeVideoProposals(prefs[KEY_VIDEO_PROPOSALS_JSON])
            val updated = (listOf(record) + current).take(20)
            val arr = JSONArray()
            updated.forEach { v ->
                arr.put(
                    JSONObject()
                        .put("id", v.id)
                        .put("videoDraftId", v.videoDraftId)
                        .put("groupId", v.groupId)
                        .put("disciplineId", v.disciplineId)
                        .put("sessionId", v.sessionId)
                        .put("seasonLabel", v.seasonLabel)
                        .put("exerciseType", v.exerciseType)
                        .put("focusArea", v.focusArea)
                        .put("sourceOrigin", v.sourceOrigin)
                        .put("statusLabel", v.statusLabel)
                        .put("createdAtIso", v.createdAtIso)
                )
            }
            prefs[KEY_VIDEO_PROPOSALS_JSON] = arr.toString()
        }
    }

    suspend fun saveRankingSnapshots(snapshots: List<RankingHistorySnapshot>) {
        if (snapshots.isEmpty()) return
        dataStore.edit { prefs ->
            val existing = decodeRankingSnapshots(prefs[KEY_RANKING_SNAPSHOTS_JSON])
            val merged = (snapshots + existing).take(200)
            val arr = JSONArray()
            merged.forEach { s ->
                arr.put(
                    JSONObject()
                        .put("periodLabel", s.periodLabel)
                        .put("studentUid", s.studentUid)
                        .put("displayName", s.displayName)
                        .put("rank", s.rank)
                        .put("participationScore", s.participationScore)
                        .put("recordedAtIso", s.recordedAtIso)
                )
            }
            prefs[KEY_RANKING_SNAPSHOTS_JSON] = arr.toString()
        }
    }

    suspend fun markCinematicIntroSeen() {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_SEEN_CINEMATIC_INTRO] = true
        }
    }

    suspend fun markNotificationPermissionAsked() {
        dataStore.edit { prefs ->
            prefs[KEY_NOTIFICATION_PERMISSION_ASKED] = true
        }
    }

    suspend fun getOrCreateInstallationId(): String {
        var id = ""
        dataStore.edit { prefs ->
            val existing = prefs[KEY_INSTALLATION_ID].orEmpty().trim()
            if (existing.isNotBlank()) {
                id = existing
            } else {
                id = UUID.randomUUID().toString()
                prefs[KEY_INSTALLATION_ID] = id
            }
        }
        return id
    }

    /**
     * Records an incoming FCM logical dedupe key in a bounded ring buffer (max 120 keys).
     * Returns true if this is a NEW key (should display), false if already processed (suppress duplicate).
     */
    suspend fun recordPushReceivedIfNew(dedupeKey: String): Boolean {
        val clean = dedupeKey.trim().replace(",", "_")
        if (clean.isBlank()) return true
        var isNew = true
        dataStore.edit { prefs ->
            val list = prefs[KEY_RECEIVED_PUSH_DEDUPE_CSV]
                .orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toMutableList()
            if (clean in list) {
                isNew = false
                prefs[KEY_PUSH_DEDUPED_COUNT] = (prefs[KEY_PUSH_DEDUPED_COUNT] ?: 0) + 1
            } else {
                list.add(0, clean)
                prefs[KEY_RECEIVED_PUSH_DEDUPE_CSV] = list.take(120).joinToString(",")
                isNew = true
            }
        }
        return isNew
    }

    suspend fun recordPushTokenMetadata(
        tokenMasked: String,
        status: String,
        timestampIso: String,
        appVersion: String
    ) {
        dataStore.edit { prefs ->
            val existingRegistered = prefs[KEY_PUSH_TOKEN_REGISTERED_AT].orEmpty()
            if (status == "ACTIVE" && existingRegistered.isBlank()) {
                prefs[KEY_PUSH_TOKEN_REGISTERED_AT] = timestampIso
            }
            if (status == "ACTIVE") {
                prefs[KEY_PUSH_TOKEN_LAST_ACTIVE_AT] = timestampIso
            }
            prefs[KEY_PUSH_TOKEN_STATUS] = status.trim().uppercase()
            prefs[KEY_PUSH_TOKEN_MASKED] = tokenMasked.trim().take(24)
            if (appVersion.isNotBlank()) {
                prefs[KEY_PUSH_APP_VERSION] = appVersion.trim().take(32)
            }
        }
    }

    suspend fun incrementPushDiagnosticCounter(
        receivedDelta: Int = 0,
        displayedDelta: Int = 0,
        openedDelta: Int = 0,
        timestampIso: String = ""
    ) {
        dataStore.edit { prefs ->
            if (receivedDelta > 0) {
                prefs[KEY_PUSH_RECEIVED_COUNT] = (prefs[KEY_PUSH_RECEIVED_COUNT] ?: 0) + receivedDelta
            }
            if (displayedDelta > 0) {
                prefs[KEY_PUSH_DISPLAYED_COUNT] = (prefs[KEY_PUSH_DISPLAYED_COUNT] ?: 0) + displayedDelta
            }
            if (openedDelta > 0) {
                prefs[KEY_PUSH_OPENED_COUNT] = (prefs[KEY_PUSH_OPENED_COUNT] ?: 0) + openedDelta
            }
            if (timestampIso.isNotBlank() && receivedDelta > 0) {
                prefs[KEY_PUSH_LAST_RECEIVED_AT] = timestampIso.take(40)
            }
        }
    }

    private fun parseCsvSet(raw: String?): Set<String> =
        raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet()

    private fun decodeReportHistory(raw: String?): List<ReportGenerationHistoryItem> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    ReportGenerationHistoryItem(
                        id = o.optString("id"),
                        reportType = o.optString("reportType"),
                        reportLabel = o.optString("reportLabel"),
                        format = o.optString("format"),
                        filterSummary = o.optString("filterSummary"),
                        rowCount = o.optInt("rowCount"),
                        generatedAtIso = o.optString("generatedAtIso")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun decodeVideoProposals(raw: String?): List<VideoAnalysisProposalRecord> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    VideoAnalysisProposalRecord(
                        id = o.optString("id"),
                        videoDraftId = o.optString("videoDraftId"),
                        groupId = o.optString("groupId"),
                        disciplineId = o.optString("disciplineId"),
                        sessionId = o.optString("sessionId"),
                        seasonLabel = o.optString("seasonLabel"),
                        exerciseType = o.optString("exerciseType"),
                        focusArea = o.optString("focusArea"),
                        sourceOrigin = o.optString("sourceOrigin"),
                        statusLabel = o.optString("statusLabel"),
                        createdAtIso = o.optString("createdAtIso")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun decodeRankingSnapshots(raw: String?): List<RankingHistorySnapshot> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    RankingHistorySnapshot(
                        periodLabel = o.optString("periodLabel"),
                        studentUid = o.optString("studentUid"),
                        displayName = o.optString("displayName"),
                        rank = o.optInt("rank"),
                        participationScore = o.optDouble("participationScore"),
                        recordedAtIso = o.optString("recordedAtIso")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private companion object {
        val KEY_REMEMBERED_EMAIL = stringPreferencesKey("remembered_email")
        val KEY_REMEMBER_EMAIL_ENABLED = booleanPreferencesKey("remember_email_enabled")
        val KEY_SAVED_ACCOUNTS_JSON = stringPreferencesKey("saved_accounts_metadata_json")
        val KEY_PENDING_INVITE_CODE = stringPreferencesKey("pending_invite_code")
        val KEY_PENDING_INVITE_EMAIL = stringPreferencesKey("pending_invite_email")
        val KEY_SPORTSTV_FAVORITES_CSV = stringPreferencesKey("sportstv_favorites_csv")
        val KEY_SPORTSTV_HISTORY_CSV = stringPreferencesKey("sportstv_history_csv")
        val KEY_MUTED_NOTIF_CATEGORIES_CSV = stringPreferencesKey("muted_notif_categories_csv")
        val KEY_REPORT_HISTORY_JSON = stringPreferencesKey("report_history_json")
        val KEY_VIDEO_PROPOSALS_JSON = stringPreferencesKey("video_analysis_proposals_json")
        val KEY_RANKING_SNAPSHOTS_JSON = stringPreferencesKey("ranking_snapshots_json")
        val KEY_HAS_SEEN_CINEMATIC_INTRO = booleanPreferencesKey("has_seen_cinematic_intro")
        val KEY_NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
        val KEY_INSTALLATION_ID = stringPreferencesKey("device_installation_id")
        val KEY_RECEIVED_PUSH_DEDUPE_CSV = stringPreferencesKey("received_push_dedupe_csv")
        val KEY_PUSH_TOKEN_REGISTERED_AT = stringPreferencesKey("push_token_registered_at_iso")
        val KEY_PUSH_TOKEN_LAST_ACTIVE_AT = stringPreferencesKey("push_token_last_active_at_iso")
        val KEY_PUSH_TOKEN_STATUS = stringPreferencesKey("push_token_status")
        val KEY_PUSH_TOKEN_MASKED = stringPreferencesKey("push_token_masked")
        val KEY_PUSH_APP_VERSION = stringPreferencesKey("push_app_version")
        val KEY_PUSH_RECEIVED_COUNT = intPreferencesKey("push_received_count")
        val KEY_PUSH_DISPLAYED_COUNT = intPreferencesKey("push_displayed_count")
        val KEY_PUSH_OPENED_COUNT = intPreferencesKey("push_opened_count")
        val KEY_PUSH_DEDUPED_COUNT = intPreferencesKey("push_deduped_count")
        val KEY_PUSH_LAST_RECEIVED_AT = stringPreferencesKey("push_last_received_at_iso")
    }
}
