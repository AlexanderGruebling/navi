package dev.gruebling.navi.benchmark

import android.os.Build
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMacrobenchmarkApi
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue

/** Instrumentation argument that `benchmark/run-below-api33.sh` sets to the compile state it prepared. */
private const val COMPILED_ARG = "naviCompiled"

/**
 * The compilation mode for a "without profile" or "with profile" benchmark.
 *
 * Below API 33 Macrobenchmark can only reset the compile state by uninstalling and reinstalling the app, which
 * deletes the login. There the benchmarks use [CompilationMode.Ignore], `benchmark/run-below-api33.sh` sets the
 * state with `cmd package compile` beforehand and passes it as [COMPILED_ARG] (`none` or `profile`), and the
 * benchmarks for the other state are skipped.
 */
@OptIn(ExperimentalMacrobenchmarkApi::class)
fun compilationMode(withProfile: Boolean): CompilationMode {
    if (Build.VERSION.SDK_INT >= 33) {
        return if (withProfile) CompilationMode.Partial(BaselineProfileMode.Require) else CompilationMode.None()
    }
    val compiled = InstrumentationRegistry.getArguments().getString(COMPILED_ARG)
    assumeTrue("Below API 33, run benchmark/run-below-api33.sh", compiled != null)
    assumeTrue(compiled == if (withProfile) "profile" else "none")
    return CompilationMode.Ignore()
}
