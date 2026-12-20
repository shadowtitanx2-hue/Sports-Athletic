package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.model.UserAccount
import com.example.ui.components.SalContextualLoadingView
import com.example.ui.components.SalErrorStateCard
import com.example.ui.components.SalExpandableSection
import com.example.ui.components.SalLoadingContext
import com.example.ui.components.SalMetricTile
import com.example.ui.components.SalPaginatedListFooter
import com.example.ui.components.SalPermissionDeniedCard
import com.example.ui.components.SalSemanticBadge
import com.example.ui.components.SalSemanticStatus
import com.example.ui.components.SalSkeletonList
import com.example.ui.parent.ParentPortalDisabledScreen
import com.example.ui.theme.SportsAthleticTheme
import com.example.util.ConnectivityStatusBanner
import com.example.util.SalErrorClassifier
import com.example.widget.QuickRecordWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric Compose and widget tests covering Part 4 dark theme components, honest loading
 * progress, expandable accessibility sections, connectivity states, disabled parent portal,
 * narrow/large-font rendering, and RemoteViews widget safety.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformExpansionPart4RobolectricUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun darkTheme_rendersSemanticBadges_andErrorCardRetryCallback() {
        var retried = false
        val error = SalErrorClassifier.classify("DEADLINE_EXCEEDED", subject = "los horarios")
        composeRule.setContent {
            SportsAthleticTheme {
                Column(modifier = Modifier.padding(12.dp)) {
                    SalSemanticBadge(status = SalSemanticStatus.ACTIVE)
                    SalSemanticBadge(status = SalSemanticStatus.LOCKED)
                    SalErrorStateCard(error = error, onRetry = { retried = true })
                }
            }
        }
        composeRule.onNodeWithText("Activo").assertIsDisplayed()
        composeRule.onNodeWithText("Bloqueado").assertIsDisplayed()
        composeRule.onNodeWithTag("sal_error_state_card").assertIsDisplayed()
        composeRule.onNodeWithTag("sal_error_retry_button").performClick()
        assertTrue(retried)
    }

    @Test
    fun contextualLoading_hidesPercentageWhenIndeterminate() {
        composeRule.setContent {
            SportsAthleticTheme {
                SalContextualLoadingView(
                    context = SalLoadingContext.PROFILE,
                    progress = null,
                    showSkeleton = true,
                    reducedMotion = true
                )
            }
        }
        composeRule.onNodeWithTag("sal_loading_profile").assertIsDisplayed()
        composeRule.onNodeWithTag("sal_skeleton_list", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sal_loading_progress_pct", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("En proceso...", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun contextualLoading_showsExactPercentageWhenDeterminate() {
        composeRule.setContent {
            SportsAthleticTheme {
                SalContextualLoadingView(
                    context = SalLoadingContext.VIDEO_UPLOAD,
                    progress = 0.6f,
                    showSkeleton = false,
                    reducedMotion = true
                )
            }
        }
        composeRule.onNodeWithTag("sal_loading_video_upload").assertIsDisplayed()
        composeRule.onNodeWithTag("sal_loading_progress_pct", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("60%", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun skeletonList_rendersSafelyWithAnimationEnabled() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            SportsAthleticTheme {
                SalSkeletonList(count = 2, reducedMotion = false)
            }
        }
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.onNodeWithTag("sal_skeleton_list").assertIsDisplayed()
    }

    @Test
    fun expandableSection_togglesContent_andPermissionDeniedCardTriggersBack() {
        var backClicked = false
        composeRule.setContent {
            SportsAthleticTheme {
                Column(modifier = Modifier.padding(12.dp)) {
                    SalExpandableSection(
                        title = "Detalles de sesión",
                        initiallyExpanded = false,
                        testTag = "test_expandable",
                        reducedMotion = true
                    ) {
                        Text("Contenido técnico expandido")
                    }
                    SalPermissionDeniedCard(onBack = { backClicked = true })
                }
            }
        }
        composeRule.onNodeWithText("Contenido técnico expandido").assertDoesNotExist()
        composeRule.onNodeWithTag("test_expandable").performClick()
        composeRule.onNodeWithText("Contenido técnico expandido").assertIsDisplayed()

        composeRule.onNodeWithTag("sal_permission_denied_card").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_denied_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun connectivityBanner_displaysOfflineSlowAndSyncingStates() {
        composeRule.setContent {
            SportsAthleticTheme {
                Column {
                    ConnectivityStatusBanner(isOnline = false, reducedMotion = true)
                    ConnectivityStatusBanner(isOnline = true, isSlowConnection = true, reducedMotion = true)
                    ConnectivityStatusBanner(isOnline = true, hasPendingSync = true, reducedMotion = true)
                }
            }
        }
        composeRule.onNodeWithTag("connectivity_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("connectivity_slow_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("connectivity_syncing_banner").assertIsDisplayed()
    }

    @Test
    fun parentPortalDisabledScreen_rendersLockedBadgeWithoutChildRecords() {
        composeRule.setContent {
            SportsAthleticTheme {
                ParentPortalDisabledScreen(
                    user = UserAccount(userId = "parent_1", nombres = "Tutor", apellidos = "Prueba"),
                    onOpenPublicSite = {},
                    onSignOut = {}
                )
            }
        }
        composeRule.onNodeWithText("Módulo desactivado", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("PARENT_PORTAL_ENABLED=false", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("parent_disabled_public_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("parent_disabled_signout_btn").assertIsDisplayed()
    }

    @Test
    fun paginatedListFooter_showsRemainingBatchAndInvokesLoadMore() {
        var loadedMore = false
        composeRule.setContent {
            SportsAthleticTheme {
                SalPaginatedListFooter(
                    shownCount = 15,
                    totalCount = 24,
                    pageSize = 15,
                    itemLabel = "notificaciones",
                    onLoadMore = { loadedMore = true }
                )
            }
        }
        composeRule.onNodeWithText("Mostrando 15 de 24 notificaciones").assertIsDisplayed()
        composeRule.onNodeWithText("Cargar 9 más").assertIsDisplayed()
        composeRule.onNodeWithTag("sal_paginated_load_more").performClick()
        assertTrue(loadedMore)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w320dp-h640dp")
    fun compactWidthAndLargeFontScale_renderCoreCardsWithoutError() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)) {
                SportsAthleticTheme {
                    Column(modifier = Modifier.padding(8.dp)) {
                        SalMetricTile(label = "Mi posición en TOP", value = "#3", helper = "de 18 en TOP")
                        SalSemanticBadge(status = SalSemanticStatus.COMPLETED, label = "Completado")
                        SalErrorStateCard(
                            error = SalErrorClassifier.classify("offline", isOnline = false, subject = "la agenda"),
                            onRetry = {}
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText("#3").assertIsDisplayed()
        composeRule.onNodeWithTag("sal_error_state_card").assertIsDisplayed()
    }

    @Test
    fun quickRecordWidgetProvider_buildsRemoteViewsSafely_andRoundTripsHint() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        val enabledViews = QuickRecordWidgetProvider.buildRemoteViews(
            context = context,
            appWidgetId = 7,
            enabled = true,
            safeNextSessionHint = "Hoy · 6:00 p. m."
        )
        assertNotNull(enabledViews)
        assertEquals(R.layout.widget_quick_record, enabledViews.layoutId)

        val disabledViews = QuickRecordWidgetProvider.buildRemoteViews(
            context = context,
            appWidgetId = 8,
            enabled = false,
            safeNextSessionHint = "Hoy · 6:00 p. m."
        )
        assertNotNull(disabledViews)
        assertEquals(R.layout.widget_quick_record, disabledViews.layoutId)

        QuickRecordWidgetProvider.updateNextSessionHint(context, "Hoy · 6:00 p. m.")
        assertEquals("Hoy · 6:00 p. m.", QuickRecordWidgetProvider.readNextSessionHint(context))

        QuickRecordWidgetProvider.updateNextSessionHint(context, "privado@correo.com")
        assertEquals("", QuickRecordWidgetProvider.readNextSessionHint(context))

        QuickRecordWidgetProvider.updateNextSessionHint(context, "Mañana · 9:00 a. m.")
        QuickRecordWidgetProvider.clearWidgetState(context)
        assertEquals("", QuickRecordWidgetProvider.readNextSessionHint(context))
    }
}
