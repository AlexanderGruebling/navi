#!/usr/bin/env bash
# Startup and scroll benchmarks on phones below Android 13 (API 33), e.g. a Galaxy A12.
#
# There Macrobenchmark can only reset the compile state by reinstalling the app, which deletes the login. So this
# script sets the state itself with `cmd package compile` and runs the benchmarks with CompilationMode.Ignore
# (see CompilationModes.kt): once without the baseline profile, once with it.
#
#   benchmark/run-below-api33.sh install   # install app + benchmark, then log in by hand in Dotwave
#   benchmark/run-below-api33.sh           # run both passes (~10 min), results in benchmark/build/outputs/below-api33/
#
# With several devices connected, set ANDROID_SERIAL. Keep the screen unlocked and on during the run.
set -euo pipefail
cd "$(dirname "$0")/.."

ADB=${ADB:-$HOME/Android/Sdk/platform-tools/adb}
APP=dev.gruebling.navi
TEST=dev.gruebling.navi.benchmark
DEVICE_OUT=/sdcard/Android/media/$TEST/additional_test_output
CLASSES=$TEST.StartupBenchmark,$TEST.ScrollBenchmark

if [[ "${1:-}" == install ]]; then
    ./gradlew :app:installBenchmarkRelease :benchmark:installBenchmarkRelease
    echo "Installed. Log in by hand in Dotwave, let Home load, then run this script without arguments."
    exit
fi

model=$($ADB shell getprop ro.product.model | tr -d '\r')
out=benchmark/build/outputs/below-api33/$model

for state in none profile; do
    echo "== Pass: $state"
    mkdir -p "$out/$state"
    $ADB shell rm -rf "$DEVICE_OUT"
    $ADB shell am force-stop $APP
    if [[ $state == none ]]; then
        $ADB shell cmd package compile -f -m verify $APP
    else
        # The same steps as Macrobenchmark's CompilationMode.Partial: let profileinstaller write the bundled
        # baseline profile, then compile with it.
        $ADB shell am broadcast --include-stopped-packages -a androidx.profileinstaller.action.INSTALL_PROFILE \
            -n $APP/androidx.profileinstaller.ProfileInstallReceiver
        $ADB shell cmd package compile -f -m speed-profile $APP
    fi
    $ADB shell am instrument -w -r -e naviCompiled $state -e class "$CLASSES" \
        -e androidx.benchmark.enabledRules macrobenchmark -e additionalTestOutputDir "$DEVICE_OUT" \
        $TEST/androidx.test.runner.AndroidJUnitRunner | tee "$out/$state/instrument.txt"
    # Each run writes the same JSON file name, so pull after every pass.
    $ADB pull "$DEVICE_OUT/." "$out/$state/"
done

echo "Results in $out"
