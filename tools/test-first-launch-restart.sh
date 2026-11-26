#!/usr/bin/env bash
set -euo pipefail

# Install the debug and androidTest APKs on an uninitialized test emulator first.
# Use ANDROID_SERIAL to select the emulator and ADB to select the executable.
adb_command=("${ADB:-adb}")
if [[ -n ${ANDROID_SERIAL:-} ]]; then
    adb_command+=(-s "$ANDROID_SERIAL")
fi
package=io.github.welel.fintracker
runner=$package.test/androidx.test.runner.AndroidJUnitRunner
test_class=$package.FirstLaunchTest
log=$(mktemp)
trap 'unlink "$log"' EXIT

run_phase() {
    timeout 90 "${adb_command[@]}" shell am instrument -w -r \
        -e class "$test_class#forceStopPhase" -e firstLaunchRestart "$1" "$runner"
}

stop_at_phase() {
    local phase=$1
    local job
    local seconds

    run_phase "$phase" >"$log" 2>&1 &
    job=$!
    for ((seconds = 0; seconds < 60; seconds++)); do
        if grep -Fq "INSTRUMENTATION_STATUS: fin_tracker_ready_for_stop=$phase" "$log"; then
            "${adb_command[@]}" shell pidof "$package" >/dev/null
            "${adb_command[@]}" shell am force-stop "$package"
            wait "$job" || true
            if "${adb_command[@]}" shell pidof "$package" >/dev/null; then
                echo "The app is still running after force-stop during $phase." >&2
                return 1
            fi
            echo "Force-stopped the app during $phase."
            return 0
        fi
        if ! kill -0 "$job" 2>/dev/null; then
            break
        fi
        sleep 1
    done
    kill "$job" 2>/dev/null || true
    wait "$job" || true
    cat "$log" >&2
    echo "The app did not reach the expected state during $phase." >&2
    return 1
}

stop_at_phase unfinished
stop_at_phase finished
run_phase verify >"$log" 2>&1 || {
    cat "$log" >&2
    exit 1
}
cat "$log"
grep -Fq 'OK (1 test)' "$log"
