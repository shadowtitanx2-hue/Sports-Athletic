package com.example.security

import android.view.Window
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

/**
 * Coordinates WindowManager.LayoutParams.FLAG_SECURE across nested screens, modals,
 * and external window owners (such as MainActivity or WindowCaptureProtection) using
 * per-window reference counting. Never clears FLAG_SECURE if another owner holds it
 * or if the flag was already set before the first SecureWindowEffect acquired it.
 */
object WindowSecureFlagCoordinator {
    private data class WindowState(
        var holders: Int = 0,
        val hadExternalFlag: Boolean = false
    )

    private val states = WeakHashMap<Window, WindowState>()

    @Synchronized
    fun acquire(window: Window) {
        val state = states.getOrPut(window) {
            val currentFlags = window.attributes?.flags ?: 0
            val alreadySet = (currentFlags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            WindowState(holders = 0, hadExternalFlag = alreadySet)
        }
        state.holders += 1
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Synchronized
    fun release(window: Window) {
        val state = states[window] ?: return
        state.holders = (state.holders - 1).coerceAtLeast(0)
        if (state.holders == 0) {
            states.remove(window)
            if (!state.hadExternalFlag) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    @VisibleForTesting
    @Synchronized
    fun holderCountFor(window: Window): Int = states[window]?.holders ?: 0

    @VisibleForTesting
    @Synchronized
    fun resetForTests() {
        states.clear()
    }
}

@Composable
fun SecureWindowEffect(enabled: Boolean = true) {
    val context = LocalContext.current
    DisposableEffect(context, enabled) {
        val window = context.findActivity()?.window
        if (enabled && window != null) {
            WindowSecureFlagCoordinator.acquire(window)
        }
        onDispose {
            if (enabled && window != null) {
                WindowSecureFlagCoordinator.release(window)
            }
        }
    }
}
