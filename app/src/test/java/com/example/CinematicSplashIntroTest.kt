package com.example

import com.example.ui.auth.CinematicIntroMode
import com.example.ui.auth.CinematicIntroPolicy
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CinematicSplashIntroTest {

    @Test
    fun shouldShowIntro_playsOnlyOncePerProcessSession() {
        assertTrue(CinematicIntroPolicy.shouldShowIntro(alreadyPlayedThisProcess = false))
        assertFalse(CinematicIntroPolicy.shouldShowIntro(alreadyPlayedThisProcess = true))
    }

    @Test
    fun resolveMode_selectsFullShortOrReducedMotionCorrectly() {
        assertEquals(
            CinematicIntroMode.FULL,
            CinematicIntroPolicy.resolveMode(hasSeenIntroBefore = false, reducedMotion = false)
        )
        assertEquals(
            CinematicIntroMode.SHORT,
            CinematicIntroPolicy.resolveMode(hasSeenIntroBefore = true, reducedMotion = false)
        )
        assertEquals(
            CinematicIntroMode.REDUCED_MOTION,
            CinematicIntroPolicy.resolveMode(hasSeenIntroBefore = false, reducedMotion = true)
        )
        assertEquals(
            CinematicIntroMode.REDUCED_MOTION,
            CinematicIntroPolicy.resolveMode(hasSeenIntroBefore = true, reducedMotion = true)
        )
    }

    @Test
    fun timings_stayBriefAndMonotonicAcrossAllModes() {
        val full = CinematicIntroPolicy.timingsFor(CinematicIntroMode.FULL)
        val short = CinematicIntroPolicy.timingsFor(CinematicIntroMode.SHORT)
        val reduced = CinematicIntroPolicy.timingsFor(CinematicIntroMode.REDUCED_MOTION)

        assertTrue(full.totalDurationMs in 2000..4000)
        assertTrue(short.totalDurationMs in 700..1800)
        assertTrue(reduced.totalDurationMs in 100..400)
        assertTrue(full.totalDurationMs > short.totalDurationMs)
        assertTrue(short.totalDurationMs > reduced.totalDurationMs)

        listOf(full, short).forEach { t ->
            assertTrue(t.stadiumRevealEnd in 0.1f..0.5f)
            assertTrue(t.crestRevealStart < t.crestRevealEnd)
            assertTrue(t.brandRevealStart < t.brandRevealEnd)
            assertTrue(t.brandRevealEnd <= t.exitFadeStart)
            assertTrue(t.exitFadeStart < 1f)
            assertTrue(t.exitFadeDurationMs > 0)
        }
    }

    @Test
    fun segmentAndEasingHelpers_clampProperly() {
        assertEquals(0f, CinematicIntroPolicy.segment(-0.5f, 0.2f, 0.6f), 0.0001f)
        assertEquals(0f, CinematicIntroPolicy.segment(0.2f, 0.2f, 0.6f), 0.0001f)
        assertEquals(0.5f, CinematicIntroPolicy.segment(0.4f, 0.2f, 0.6f), 0.0001f)
        assertEquals(1f, CinematicIntroPolicy.segment(0.8f, 0.2f, 0.6f), 0.0001f)
        assertEquals(1f, CinematicIntroPolicy.segment(0.5f, 0.5f, 0.5f), 0.0001f)
        assertEquals(0f, CinematicIntroPolicy.segment(0.4f, 0.5f, 0.5f), 0.0001f)

        assertEquals(0f, CinematicIntroPolicy.easeOutCubic(-1f), 0.0001f)
        assertEquals(1f, CinematicIntroPolicy.easeOutCubic(2f), 0.0001f)
        assertTrue(CinematicIntroPolicy.easeOutCubic(0.5f) > 0.5f)

        assertEquals(0f, CinematicIntroPolicy.easeOutBackSubtle(0f), 0.0001f)
        assertEquals(1f, CinematicIntroPolicy.easeOutBackSubtle(1f), 0.001f)
        assertTrue(CinematicIntroPolicy.easeOutBackSubtle(0.75f) in 0.8f..1.08f)
    }

    @Test
    fun splashCrestAssets_haveRgbaTransparencyAndSafeCorners() {
        val drawableDir = resolveAppResDir().resolve("drawable")
        val introCrest = drawableDir.resolve("img_logo_official_transparent.png")
        val nativeSplashCrest = drawableDir.resolve("ic_splash_crest.png")

        assertTrue("Missing transparent intro crest PNG", introCrest.exists() && introCrest.length() > 10_000L)
        assertTrue("Missing native splash crest PNG", nativeSplashCrest.exists() && nativeSplashCrest.length() > 10_000L)

        val introMeta = inspectPngTopLeftCorner(introCrest)
        assertEquals("Intro crest must be RGBA (colorType 6)", 6, introMeta.colorType)
        assertEquals("Intro crest top-left pixel must be transparent", 0, introMeta.topLeftAlpha)

        val splashMeta = inspectPngTopLeftCorner(nativeSplashCrest)
        assertEquals("Native splash crest must be RGBA (colorType 6)", 6, splashMeta.colorType)
        assertEquals("Native splash crest must be square for Android 12+", splashMeta.width, splashMeta.height)
        assertEquals("Native splash crest top-left pixel must be transparent", 0, splashMeta.topLeftAlpha)
    }

    @Test
    fun splashThemeV31_configuresNativeSplashWithoutWhiteBackground() {
        val resDir = resolveAppResDir()
        val v31Theme = resDir.resolve("values-v31/themes.xml")
        assertTrue("Missing values-v31/themes.xml", v31Theme.exists())
        val content = v31Theme.readText()
        assertTrue(content.contains("android:windowSplashScreenBackground"))
        assertTrue(content.contains("@color/sport_black"))
        assertTrue(content.contains("android:windowSplashScreenAnimatedIcon"))
        assertTrue(content.contains("@drawable/ic_splash_crest"))
        assertTrue(content.contains("android:windowSplashScreenIconBackgroundColor"))
        assertTrue(content.contains("@android:color/transparent"))
        assertTrue(content.contains("android:windowBackground"))
        assertTrue(content.contains("Theme.SportsAthletic.Splash"))
    }

    private fun resolveAppResDir(): File {
        val direct = File("src/main/res")
        if (direct.exists()) return direct
        val fromRoot = File("app/src/main/res")
        if (fromRoot.exists()) return fromRoot
        error("Could not locate app/src/main/res from ${File(".").absolutePath}")
    }

    private data class PngInfo(
        val width: Int,
        val height: Int,
        val colorType: Int,
        val topLeftAlpha: Int
    )

    private fun inspectPngTopLeftCorner(file: File): PngInfo {
        val bytes = file.readBytes()
        var offset = 8 // PNG signature
        var width = 0
        var height = 0
        var colorType = 0
        val idat = ArrayList<ByteArray>()

        while (offset + 8 <= bytes.size) {
            val length = ByteBuffer.wrap(bytes, offset, 4).int
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            val dataStart = offset + 8
            if (type == "IHDR") {
                width = ByteBuffer.wrap(bytes, dataStart, 4).int
                height = ByteBuffer.wrap(bytes, dataStart + 4, 4).int
                colorType = bytes[dataStart + 9].toInt() and 0xFF
            } else if (type == "IDAT") {
                idat.add(bytes.copyOfRange(dataStart, dataStart + length))
            } else if (type == "IEND") {
                break
            }
            offset = dataStart + length + 4
        }

        val compressedSize = idat.sumOf { it.size }
        val compressed = ByteArray(compressedSize)
        var pos = 0
        for (chunk in idat) {
            System.arraycopy(chunk, 0, compressed, pos, chunk.size)
            pos += chunk.size
        }

        val inflater = Inflater()
        inflater.setInput(compressed)
        // First scanline needs only filter byte + 4 bytes (RGBA) for pixel (0, 0)
        val firstPixels = ByteArray(5)
        inflater.inflate(firstPixels)
        inflater.end()

        val filterType = firstPixels[0].toInt() and 0xFF
        val topLeftAlpha = if (colorType == 6 && filterType in listOf(0, 1, 2, 3, 4)) {
            firstPixels[4].toInt() and 0xFF
        } else {
            -1
        }
        return PngInfo(width = width, height = height, colorType = colorType, topLeftAlpha = topLeftAlpha)
    }
}
