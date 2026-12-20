package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.security.AuthAuditTracer
import com.example.security.configureAppCheck
import com.example.security.isAppCheckInstalledFor
import com.example.security.isStandardDebugTokenFormat
import com.example.security.normalizeDebugTokenExtra
import com.example.security.resetAppCheckInstallGuardForTests
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppCheckInitializationTest {

    @Test
    fun `normalizeDebugTokenExtra trims whitespace and ignores blank inputs`() {
        assertNull(normalizeDebugTokenExtra(null))
        assertNull(normalizeDebugTokenExtra(""))
        assertNull(normalizeDebugTokenExtra("   \n\t  "))
        assertEquals(
            "11111111-2222-3333-4444-555555555555",
            normalizeDebugTokenExtra("  11111111-2222-3333-4444-555555555555 \n")
        )
    }

    @Test
    fun `isStandardDebugTokenFormat validates UUID format strictly`() {
        assertTrue(isStandardDebugTokenFormat("11111111-2222-3333-4444-555555555555"))
        assertTrue(isStandardDebugTokenFormat("ABCDEF12-3456-7890-ABCD-EF1234567890"))
        assertFalse(isStandardDebugTokenFormat("not-a-valid-uuid"))
        assertFalse(isStandardDebugTokenFormat("11111111222233334444555555555555"))
        assertFalse(isStandardDebugTokenFormat(""))
    }

    @Test
    fun `configureAppCheck is idempotent per FirebaseApp and persists trimmed debug token before provider creation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        resetAppCheckInstallGuardForTests()
        val createdApp = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("test-api-key-only")
                    .setProjectId("test-project-only")
                    .build()
            )
        } else {
            FirebaseApp.getInstance()
        }
        val app = checkNotNull(createdApp)
        val prefsName = "com.google.firebase.appcheck.debug.store.${app.persistenceKey}"
        val secretKey = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        try {
            val firstIntent = Intent().putExtra(
                "FIREBASE_APPCHECK_DEBUG_TOKEN",
                "  11111111-2222-3333-4444-555555555555  "
            )
            configureAppCheck(context, firstIntent)
            assertTrue(isAppCheckInstalledFor(app))
            assertEquals("11111111-2222-3333-4444-555555555555", prefs.getString(secretKey, null))
            assertEquals("PROVIDER_INSTALLED_DEBUG", AuthAuditTracer.currentSessionContext().appCheckState)

            // Repeated call (e.g. Activity recreation or late intent) must not overwrite or reinstall.
            val lateIntent = Intent().putExtra(
                "FIREBASE_APPCHECK_DEBUG_TOKEN",
                "99999999-8888-7777-6666-555555555555"
            )
            configureAppCheck(context, lateIntent)
            assertTrue(isAppCheckInstalledFor(app))
            assertEquals("11111111-2222-3333-4444-555555555555", prefs.getString(secretKey, null))
        } finally {
            prefs.edit().clear().commit()
            resetAppCheckInstallGuardForTests()
            if (FirebaseApp.getApps(context).contains(app)) {
                app.delete()
            }
        }
    }
}
