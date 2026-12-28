package com.kruz.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kruz.app.update.KruzAppUpdater
import com.kruz.app.update.KruzUpdateState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KruzDistributionFlavorTest {

    @Test
    fun updaterMatchesBuildConfigDistributionFlavor() {
        assertEquals(BuildConfig.ENABLE_SELF_UPDATE, KruzAppUpdater.isSupported)
        if (BuildConfig.ENABLE_SELF_UPDATE) {
            assertEquals("direct", BuildConfig.DISTRIBUTION_CHANNEL)
            assertEquals("Direct APK", KruzAppUpdater.distributionLabel)
        } else {
            assertEquals("play", BuildConfig.DISTRIBUTION_CHANNEL)
            assertEquals("Google Play", KruzAppUpdater.distributionLabel)
            val ctx = ApplicationProvider.getApplicationContext<Application>()
            assertFalse(KruzAppUpdater.canInstallPackages(ctx))
            assertFalse(KruzAppUpdater.launchInstaller(ctx, "/nonexistent/app.apk"))
            val state = runBlocking { KruzAppUpdater.checkForUpdate(ctx, force = true) }
            assertTrue(state is KruzUpdateState.Idle)
        }
    }
}
