package com.example

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.example.ui.auth.WelcomeAmbientActiveKey
import com.example.ui.auth.WelcomeAmbientMotionSpec
import com.example.ui.auth.WelcomeAmbientState
import com.example.ui.auth.WelcomeCrestEmblem
import com.example.ui.auth.WelcomeScreen
import com.example.ui.auth.WelcomeStadiumAtmosphereOverlay
import com.example.ui.auth.rememberWelcomeAmbientState
import com.example.ui.theme.SportsAthleticTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class WelcomeAmbientMotionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeLifecycleOwner(initial: Lifecycle.State) : LifecycleOwner {
        val registry = LifecycleRegistry(this).apply { currentState = initial }
        override val lifecycle: Lifecycle get() = registry
    }

    private fun resolveRepoFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        assertTrue("Expected repository file at $relativePath", parent.exists())
        return parent
    }

    private fun tickFrame() {
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
    }

    private fun advance(ms: Long) {
        composeTestRule.mainClock.advanceTimeBy(ms)
        composeTestRule.waitForIdle()
    }

    private fun jumpAndTick(ms: Long) {
        composeTestRule.mainClock.advanceTimeBy(ms, ignoreFrameDuration = true)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()
    }

    @Test
    fun test01_ambientMotionSpec_hasDistinctNonHarmonicDurationsAndBoundedParticles() {
        val durations = listOf(
            WelcomeAmbientMotionSpec.BG_BREATH_MS,
            WelcomeAmbientMotionSpec.BG_GLOW_VIOLET_MS,
            WelcomeAmbientMotionSpec.BG_DRIFT_MS,
            WelcomeAmbientMotionSpec.BG_STREAKS_MS,
            WelcomeAmbientMotionSpec.BG_PARTICLES_SLOW_MS,
            WelcomeAmbientMotionSpec.BG_PARTICLES_FAST_MS,
            WelcomeAmbientMotionSpec.BG_FLARE_MS,
            WelcomeAmbientMotionSpec.CREST_HALO_MS,
            WelcomeAmbientMotionSpec.CREST_RING_PRIMARY_MS,
            WelcomeAmbientMotionSpec.CREST_RING_SECONDARY_MS,
            WelcomeAmbientMotionSpec.CREST_SPARKLE_MS,
            WelcomeAmbientMotionSpec.TITLE_GLOW_MS,
            WelcomeAmbientMotionSpec.DIVIDER_SWEEP_MS,
            WelcomeAmbientMotionSpec.BTN_PRIMARY_SHIFT_MS,
            WelcomeAmbientMotionSpec.BTN_PRIMARY_PULSE_MS,
            WelcomeAmbientMotionSpec.BTN_CREATE_BORDER_MS,
            WelcomeAmbientMotionSpec.BTN_GUEST_GLOW_MS
        )
        assertTrue(durations.all { it >= 4_000 })
        assertEquals("Each ambient loop must have a distinct duration", durations.size, durations.toSet().size)

        // Keep particle count lean for mid-range devices (22 particles, integer wrap multipliers)
        assertEquals(22, WelcomeAmbientMotionSpec.particles.size)
        assertTrue(WelcomeAmbientMotionSpec.particles.all { it.speedMultiplier in 1..2 })
        assertTrue(WelcomeAmbientMotionSpec.streaks.all { it.speedMultiplier in 1..2 })

        // Math helpers wrap seamlessly without negative or out-of-range outputs
        assertEquals(0.25f, WelcomeAmbientMotionSpec.positiveMod(-0.75f, 1f), 1e-5f)
        assertEquals(0f, WelcomeAmbientMotionSpec.pulseWindow(0.90f, 0.10f, 0.20f), 1e-5f)
        assertEquals(1f, WelcomeAmbientMotionSpec.pulseWindow(0.20f, 0.10f, 0.20f), 1e-4f)
        assertEquals(0f, WelcomeAmbientMotionSpec.pulseWindow(-1f, 0.10f, 0.20f), 1e-5f)
    }

    @Test
    fun test02_ambientAnimations_keepRunningContinuouslyAfterTenMinutes() {
        var ambientRef: WelcomeAmbientState? = null
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            ambientRef = rememberWelcomeAmbientState(active = true, reducedMotion = false)
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.waitForIdle()

        val state = ambientRef
        assertNotNull(state)
        state!!
        assertTrue(state.isActive)

        jumpAndTick(1_000L)
        val ring1A = state.crestRingPrimaryDeg.value
        val ring2A = state.crestRingSecondaryDeg.value
        val breathA = state.bgBreath.value
        val borderA = state.btnCreateBorder.value

        jumpAndTick(2_000L)
        val ring1B = state.crestRingPrimaryDeg.value
        val ring2B = state.crestRingSecondaryDeg.value
        assertTrue("Primary ring should advance clockwise", ring1B > ring1A)
        assertTrue("Secondary ring should rotate counter-clockwise", ring2B < ring2A)
        assertNotEquals(breathA, state.bgBreath.value, 1e-3f)
        assertNotEquals(borderA, state.btnCreateBorder.value, 1e-3f)

        // Jump forward 10 full minutes (600,000 ms) and confirm all loops are still running smoothly
        jumpAndTick(600_000L)
        val tenMinRing1 = state.crestRingPrimaryDeg.value
        val tenMinBreath = state.bgBreath.value
        val tenMinParticles = state.bgParticlesSlow.value
        val tenMinShift = state.btnPrimaryShift.value
        val tenMinDivider = state.dividerSweep.value

        jumpAndTick(1_750L)
        assertTrue("Primary ring must keep rotating after 10 minutes", abs(state.crestRingPrimaryDeg.value - tenMinRing1) > 1f)
        assertTrue("Background breath must keep pulsing after 10 minutes", abs(state.bgBreath.value - tenMinBreath) > 0.01f)
        assertTrue("Particles must keep ascending after 10 minutes", abs(state.bgParticlesSlow.value - tenMinParticles) > 0.01f)
        assertTrue("Primary button gradient must keep shifting after 10 minutes", abs(state.btnPrimaryShift.value - tenMinShift) > 0.01f)
        assertTrue("Divider sweep must keep running after 10 minutes", abs(state.dividerSweep.value - tenMinDivider) > 0.01f)

        // All sampled values remain finite and in valid normalized ranges
        assertTrue(state.crestRingPrimaryDeg.value in 0f..360f)
        assertTrue(state.crestRingSecondaryDeg.value in 0f..360f)
        assertTrue(state.bgBreath.value in 0f..1f)
        assertTrue(state.bgParticlesSlow.value in 0f..1f)
        assertTrue(state.btnGuestGlow.value in 0f..1f)
    }

    @Test
    fun test03_allThreeButtons_respondImmediatelyAndStopAmbientMotion() {
        val tagsAndExpected = listOf(
            "welcome_login_button" to "LOGIN",
            "welcome_create_account_button" to "CREATE",
            "welcome_guest_button" to "GUEST"
        )
        var selected by mutableStateOf<String?>(null)
        var instanceKey by mutableStateOf(0)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                androidx.compose.runtime.key(instanceKey) {
                    WelcomeScreen(
                        onSignInClick = { selected = "LOGIN" },
                        onCreateAccountClick = { selected = "CREATE" },
                        onContinueAsGuestClick = { selected = "GUEST" }
                    )
                }
            }
        }

        for ((tag, expected) in tagsAndExpected) {
            composeTestRule.runOnUiThread {
                selected = null
                instanceKey++
            }
            advance(1_200L)

            composeTestRule.onNodeWithTag("welcome_screen")
                .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, true))

            composeTestRule.onNodeWithTag(tag).assertIsDisplayed().performClick()
            tickFrame()

            assertEquals("Button $tag must invoke callback immediately", expected, selected)
            composeTestRule.onNodeWithTag("welcome_screen")
                .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, false))
        }
    }

    @Test
    fun test04_leavingAndReturning_stopsAndResumesMotionWithoutDrift() {
        var active by mutableStateOf(true)
        var ambientRef: WelcomeAmbientState? = null
        var showWelcome by mutableStateOf(true)
        var animationsEnabled by mutableStateOf(true)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                ambientRef = rememberWelcomeAmbientState(active = active, reducedMotion = false)
                if (showWelcome) {
                    WelcomeScreen(
                        animationsEnabled = animationsEnabled,
                        onSignInClick = { animationsEnabled = false },
                        onCreateAccountClick = {},
                        onContinueAsGuestClick = {}
                    )
                }
            }
        }
        advance(1_200L)
        assertTrue(ambientRef!!.isActive)
        composeTestRule.onNodeWithTag("welcome_screen")
            .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, true))

        // Pause directly (mirrors leaving WelcomeScreen during AnimatedContent exit fade)
        composeTestRule.runOnUiThread { active = false }
        tickFrame()
        val frozenState = requireNotNull(ambientRef)
        assertFalse(frozenState.isActive)
        val frozenRing = frozenState.crestRingPrimaryDeg.value
        jumpAndTick(5_000L)
        assertEquals("Frozen animation snapshot must not advance while stopped", frozenRing, requireNotNull(ambientRef).crestRingPrimaryDeg.value, 0f)

        // Rapid return before disposal (animationsEnabled false -> true) resets exit guard and resumes
        composeTestRule.onNodeWithTag("welcome_login_button").performClick()
        tickFrame()
        composeTestRule.onNodeWithTag("welcome_screen")
            .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, false))

        composeTestRule.runOnUiThread { animationsEnabled = true }
        advance(200L)
        composeTestRule.onNodeWithTag("welcome_screen")
            .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, true))

        // Full unmount and remount automatically resumes infinite loop
        composeTestRule.runOnUiThread {
            showWelcome = false
            active = true
        }
        tickFrame()
        val resumedBefore = requireNotNull(ambientRef).crestRingPrimaryDeg.value
        jumpAndTick(1_500L)
        assertTrue("Resumed loop must advance again", abs(requireNotNull(ambientRef).crestRingPrimaryDeg.value - resumedBefore) > 1f)

        composeTestRule.runOnUiThread { showWelcome = true }
        advance(1_200L)
        composeTestRule.onNodeWithTag("welcome_screen")
            .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, true))
    }

    @Test
    fun test05_lifecycleBackgroundAndForeground_pausesAndResumesAmbientMotion() {
        val fakeOwner = FakeLifecycleOwner(Lifecycle.State.RESUMED)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides fakeOwner) {
                    WelcomeScreen(
                        onSignInClick = {},
                        onCreateAccountClick = {},
                        onContinueAsGuestClick = {}
                    )
                }
            }
        }
        advance(1_200L)
        composeTestRule.onNodeWithTag("welcome_screen")
            .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, true))

        // Move lifecycle to CREATED (app backgrounded / onStop) -> infinite loops stop
        composeTestRule.runOnUiThread { fakeOwner.registry.currentState = Lifecycle.State.CREATED }
        tickFrame()
        composeTestRule.onNodeWithTag("welcome_screen")
            .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, false))

        // Return to STARTED -> infinite loops automatically resume
        composeTestRule.runOnUiThread { fakeOwner.registry.currentState = Lifecycle.State.STARTED }
        advance(200L)
        composeTestRule.onNodeWithTag("welcome_screen")
            .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, true))
    }

    @Test
    fun test06_reducedMotion_disablesInfiniteLoopAndPreservesStaticButtons() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val previousScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        var staticStateRef: WelcomeAmbientState? = null
        var loginClicks = 0
        try {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            // Keep default autoAdvance = true: if an infinite loop were active, waitForIdle() would time out
            composeTestRule.setContent {
                SportsAthleticTheme {
                    staticStateRef = rememberWelcomeAmbientState(active = false, reducedMotion = true)
                    WelcomeScreen(
                        onSignInClick = { loginClicks++ },
                        onCreateAccountClick = {},
                        onContinueAsGuestClick = {}
                    )
                }
            }
            composeTestRule.waitForIdle()

            assertSame(WelcomeAmbientState.Static, staticStateRef)
            composeTestRule.onNodeWithTag("welcome_screen")
                .assert(SemanticsMatcher.expectValue(WelcomeAmbientActiveKey, false))
            composeTestRule.onNodeWithTag("welcome_login_button").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            assertEquals(1, loginClicks)
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, previousScale)
        }
    }

    @Test
    fun test07_ambientDrawPhase_triggersZeroRecompositionsDuringPlayback() {
        var overlayRecompositions = 0
        var crestRecompositions = 0

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SportsAthleticTheme {
                val ambient = rememberWelcomeAmbientState(active = true, reducedMotion = false)
                Box(modifier = Modifier.size(400.dp, 800.dp)) {
                    WelcomeStadiumAtmosphereOverlay(ambient = ambient, modifier = Modifier.matchParentSize())
                    SideEffect { overlayRecompositions++ }
                    WelcomeCrestEmblem(crestSizeDp = 110, ambient = ambient)
                    SideEffect { crestRecompositions++ }
                }
            }
        }
        composeTestRule.waitForIdle()
        val initialOverlay = overlayRecompositions
        val initialCrest = crestRecompositions

        repeat(30) {
            composeTestRule.mainClock.advanceTimeByFrame()
        }
        composeTestRule.waitForIdle()

        assertEquals("Atmosphere overlay must not recompose per animation frame", initialOverlay, overlayRecompositions)
        assertEquals("Crest emblem must not recompose per animation frame", initialCrest, crestRecompositions)
    }

    @Test
    fun test08_implementation_avoidsManualLoopsThreadsAndAuthChanges() {
        val motionSrc = resolveRepoFile("app/src/main/java/com/example/ui/auth/WelcomeAmbientMotion.kt").readText()
        val screenSrc = resolveRepoFile("app/src/main/java/com/example/ui/auth/WelcomeScreen.kt").readText()

        assertTrue(motionSrc.contains("rememberInfiniteTransition"))
        assertTrue(motionSrc.contains("drawWithCache"))
        assertTrue(motionSrc.contains("RepeatMode.Reverse"))
        assertTrue(motionSrc.contains("OfficialCrestBadge"))
        assertTrue(screenSrc.contains("rememberPrefersReducedMotion"))

        val forbidden = listOf("while (true)", "while(true)", "Thread(", "Timer(", "signInAnonymously", "FirebaseFirestore")
        for (token in forbidden) {
            assertFalse("WelcomeAmbientMotion.kt must not contain $token", motionSrc.contains(token))
            assertFalse("WelcomeScreen.kt must not contain $token", screenSrc.contains(token))
        }
    }
}
