package com.example.data

import android.content.Context
import com.example.model.InstitutionalRepository

/**
 * Lightweight repository bundle for platform expansion phases (2–14) so `AcademySessionViewModel`
 * and `MainActivity` stay clean without long positional argument lists.
 */
class AcademyExpansionRepos(
    val tournamentsRepo: TournamentsRepository,
    val lineupsRepo: LineupsRepository,
    val guardianRepo: GuardianRepository,
    val engagementRepo: EngagementRepository,
    val inventoryRepo: InventoryRepository,
    val qrRepo: QrAttendanceRepository,
    val institutionalRepo: InstitutionalRepository,
    val eventDispatcher: CrossModuleEventDispatcher? = null
) {
    constructor(context: Context) : this(
        tournamentsRepo = TournamentsRepository(context),
        lineupsRepo = LineupsRepository(context),
        guardianRepo = GuardianRepository(context),
        engagementRepo = EngagementRepository(context),
        inventoryRepo = InventoryRepository(context),
        qrRepo = QrAttendanceRepository(context),
        institutionalRepo = InstitutionalRepository(context),
        eventDispatcher = CrossModuleEventDispatcher(context)
    )
}
