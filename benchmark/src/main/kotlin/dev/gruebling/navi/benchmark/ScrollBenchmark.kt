package dev.gruebling.navi.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Frame times while flinging Home and the album grid (111 covers, paged from Room). */
@RunWith(AndroidJUnit4::class)
class ScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun albumGridNoProfile() = albumGrid(CompilationMode.None())

    @Test
    fun albumGridBaselineProfile() = albumGrid(CompilationMode.Partial(BaselineProfileMode.Require))

    @Test
    fun homeNoProfile() = home(CompilationMode.None())

    @Test
    fun homeBaselineProfile() = home(CompilationMode.Partial(BaselineProfileMode.Require))

    @Test
    fun homeWarmNoProfile() = home(CompilationMode.None(), warm = true)

    @Test
    fun homeWarmBaselineProfile() = home(CompilationMode.Partial(BaselineProfileMode.Require), warm = true)

    private fun albumGrid(mode: CompilationMode) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameMetric()),
        compilationMode = mode,
        // No startup mode: the setup opens the screen, the measured block only scrolls.
        // The setup kills the process first so every iteration starts on Home, whatever tab the
        // previous one left open. FrameMetric explains why FrameTimingMetric isn't used.
        startupMode = null,
        iterations = 5,
        setupBlock = {
            killProcess()
            startActivityAndWait()
            waitForHome()
            openAlbumGrid()
        },
    ) {
        flingAlbumGrid()
    }

    /**
     * Cold: the fling starts right after Home appears, so it includes the background refresh, an empty
     * cover memory cache and the first-time GPU shader compiles (in the traces, the largest frames).
     * Warm: the setup flings Home once first, so only the cost of scrolling itself is measured.
     */
    private fun home(mode: CompilationMode, warm: Boolean = false) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameMetric()),
        compilationMode = mode,
        // No startup mode: the setup opens the screen, the measured block only scrolls.
        // The setup kills the process first so every iteration starts on Home, whatever tab the
        // previous one left open. FrameMetric explains why FrameTimingMetric isn't used.
        startupMode = null,
        iterations = 5,
        setupBlock = {
            killProcess()
            startActivityAndWait()
            waitForHome()
            if (warm) scrollHome()
        },
    ) {
        scrollHome()
    }
}
