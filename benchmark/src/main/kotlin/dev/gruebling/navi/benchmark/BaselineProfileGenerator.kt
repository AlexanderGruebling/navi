package dev.gruebling.navi.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the baseline profile: the code paths of startup and the main screens get compiled ahead of time on
 * install. Run with `./gradlew :app:generateReleaseBaselineProfile` (phone connected, benchmark build logged in).
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    /** Startup only: this one also feeds the startup profile (dex layout of the startup path), so keep it small. */
    @Test
    fun startup() = rule.collect(
        packageName = PACKAGE,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        waitForHome()
    }

    /** The main screens: compiled ahead of time, but not part of the startup profile. */
    @Test
    fun journeys() = rule.collect(
        packageName = PACKAGE,
        includeInStartupProfile = false,
    ) {
        pressHome()
        startActivityAndWait()
        waitForHome()
        scrollHome()
        openAlbumGrid()
        flingAlbumGrid()
        openAndCloseFullPlayer()
    }
}
