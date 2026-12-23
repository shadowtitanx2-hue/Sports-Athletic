package com.example

import android.view.Window
import android.view.WindowManager
import com.example.security.WindowSecureFlagCoordinator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WindowSecureFlagCoordinatorTest {

    @After
    fun tearDown() {
        WindowSecureFlagCoordinator.resetForTests()
    }

    private fun isSecure(window: Window): Boolean =
        (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0

    @Test
    fun nestedHolders_keepFlagSecureUntilLastHolderReleases() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val window = activity.window
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        assertFalse(isSecure(window))

        WindowSecureFlagCoordinator.acquire(window)
        assertTrue(isSecure(window))
        assertEquals(1, WindowSecureFlagCoordinator.holderCountFor(window))

        WindowSecureFlagCoordinator.acquire(window)
        assertTrue(isSecure(window))
        assertEquals(2, WindowSecureFlagCoordinator.holderCountFor(window))

        WindowSecureFlagCoordinator.release(window)
        assertTrue(isSecure(window))
        assertEquals(1, WindowSecureFlagCoordinator.holderCountFor(window))

        WindowSecureFlagCoordinator.release(window)
        assertFalse(isSecure(window))
        assertEquals(0, WindowSecureFlagCoordinator.holderCountFor(window))
    }

    @Test
    fun externalFlagSecure_isNeverClearedWhenCoordinatorReleases() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val window = activity.window
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        assertTrue(isSecure(window))

        WindowSecureFlagCoordinator.acquire(window)
        assertTrue(isSecure(window))

        WindowSecureFlagCoordinator.release(window)
        assertTrue(isSecure(window))
        assertEquals(0, WindowSecureFlagCoordinator.holderCountFor(window))
    }

    @Test
    fun extraReleaseWithoutAcquire_isSafeNoOp() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val window = activity.window
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        WindowSecureFlagCoordinator.release(window)
        assertTrue(isSecure(window))
        assertEquals(0, WindowSecureFlagCoordinator.holderCountFor(window))
    }
}
