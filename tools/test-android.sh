#!/usr/bin/env bash
set -euo pipefail

if [[ ${1:-} == --help || ${1:-} == -h ]]; then
    echo "Usage: tools/test-android.sh [fully.qualified.TestClass[,fully.qualified.OtherTest]]"
    echo "Uses the dedicated fin-checks-api37 AVD. See docs/development.md for setup."
    exit 0
fi
if (( $# > 1 )) || [[ ${1:-} == -* ]]; then
    echo "Pass one comma-separated list of test classes, or run with --help." >&2
    exit 2
fi

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
export ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
adb=$ANDROID_HOME/platform-tools/adb
emulator=$ANDROID_HOME/emulator/emulator
avd=fin-checks-api37
avd_directory=${ANDROID_AVD_HOME:-${ANDROID_EMULATOR_HOME:-${ANDROID_USER_HOME:-$HOME/.android}}/avd}
avd_definition=$avd_directory/$avd.ini
port=5556
serial=emulator-$port

if [[ ! -x $adb || ! -x $emulator ]]; then
    echo "Set ANDROID_HOME to the Android SDK with platform-tools and emulator installed." >&2
    exit 2
fi
if [[ ! -r $avd_definition ]]; then
    echo "Create the $avd AVD using the instructions in docs/development.md." >&2
    exit 2
fi
avd_target=$(awk -F= '$1 == "target" { print $2; exit }' "$avd_definition")
if [[ $avd_target != android-37.0 ]]; then
    echo "AVD $avd has target ${avd_target:-missing}, expected android-37.0." >&2
    echo "Recreate it with Android SDK Command-line Tools 22.0 as described in docs/development.md." >&2
    exit 2
fi
if ! acceleration=$("$emulator" -accel-check 2>&1); then
    echo "The Android emulator requires hardware acceleration. Check KVM access (see docs/development.md)." >&2
    tail -n 8 <<< "$acceleration" >&2
    exit 2
fi

exec 9>"/tmp/fin-tracker-android-$UID.lock"
if ! flock -n 9; then
    echo "Another fin-tracker Android check is running." >&2
    exit 2
fi

logs=$(mktemp -d "${TMPDIR:-/tmp}/fin-tracker-android.XXXXXX")
emulator_pid=
gradle_pid=
stage="Check connected devices"
failure_log="$logs/adb.log"
cleanup() {
    local status=$?
    local attempt
    trap - EXIT INT TERM
    if [[ -n $gradle_pid ]]; then
        kill "$gradle_pid" 2>/dev/null || true
        wait "$gradle_pid" 2>/dev/null || true
    fi
    if [[ -n $emulator_pid ]]; then
        if (( status != 0 )); then
            timeout 8 "$adb" -s "$serial" logcat -d -t 300 9>&- >"$logs/logcat.log" 2>&1 || true
        fi
        kill "$emulator_pid" 2>/dev/null || true
        for ((attempt = 0; attempt < 10; attempt++)); do
            kill -0 "$emulator_pid" 2>/dev/null || break
            sleep 1
        done
        kill -KILL "$emulator_pid" 2>/dev/null || true
        wait "$emulator_pid" 2>/dev/null || true
    fi
    if (( status != 0 )); then
        echo "$stage failed (exit $status). Logs: $logs" >&2
        if [[ $failure_log == "$logs/tests.log" ]] &&
            grep -m 4 -E ' > .*FAILED|^[[:blank:]]+[[:alnum:]_.]+(Exception|Error): ' "$failure_log" >&2; then
            echo "Android test report: app/build/reports/androidTests/connected/debug/index.html" >&2
        elif [[ -f $failure_log ]]; then
            tail -n 25 "$failure_log" >&2
        fi
    fi
    exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

connected_devices() {
    timeout 15 "$adb" devices 9>&- 2>"$logs/adb.log" | awk 'NR > 1 && NF >= 2 {print $1}'
}

run_gradle() {
    local duration=$1
    shift
    timeout --kill-after=15s "$duration" ./gradlew --console=plain --max-workers=1 "$@" \
        9>&- >"$failure_log" 2>&1 &
    gradle_pid=$!
    local status=0
    wait "$gradle_pid" || status=$?
    gradle_pid=
    return "$status"
}

devices=$(connected_devices)
if [[ -n $devices ]]; then
    echo "Stop other Android devices before running connectedDebugAndroidTest: $devices" >"$failure_log"
    exit 2
fi

stage="Build debug and test APKs"
failure_log="$logs/build.log"
echo "$stage"
run_gradle 12m :app:assembleDebug :app:assembleDebugAndroidTest

stage="Boot Android emulator"
echo "$stage ($avd)"
"$emulator" -avd "$avd" -cores 2 -memory 4096 -skin 720x1600 -port "$port" \
    -partition-size 6144 -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader -feature -GLDMA,-GLDMA2 9>&- >"$logs/emulator.log" 2>&1 &
emulator_pid=$!

failure_log="$logs/boot.log"
boot_deadline=$((SECONDS + 180))
until timeout 8 "$adb" -s "$serial" shell \
    'settings put global hide_error_dialogs 1 &&
        cmd connectivity airplane-mode enable &&
        cmd overlay enable com.android.internal.systemui.navbar.threebutton &&
        test "$(getprop sys.boot_completed)" = 1 && cmd package path android &&
        wm size 720x1600 && wm density 320 &&
        settings put global window_animation_scale 0 &&
        settings put global transition_animation_scale 0 &&
        settings put global animator_duration_scale 0 &&
        input keyevent KEYCODE_WAKEUP && wm dismiss-keyguard' \
    9>&- >"$failure_log" 2>&1; do
    if ! kill -0 "$emulator_pid" 2>/dev/null; then
        failure_log="$logs/emulator.log"
        echo "The emulator exited before Android finished booting." >&2
        exit 1
    fi
    if (( SECONDS >= boot_deadline )); then
        echo "Android did not finish booting within 180 seconds." >&2
        exit 124
    fi
    sleep 2
done
if [[ $(connected_devices) != "$serial" ]]; then
    echo "Expected $serial to be the only connected Android device." >&2
    exit 2
fi

stage="Reset app data on the test AVD"
failure_log="$logs/device.log"
timeout 20 "$adb" -s "$serial" shell '
    if pm path io.github.welel.fintracker >/dev/null; then
        pm clear io.github.welel.fintracker
    fi
' 9>&- >"$failure_log" 2>&1

stage="Run Android instrumentation tests"
failure_log="$logs/tests.log"
test_args=()
if [[ -n ${1:-} ]]; then
    test_args+=("-Pandroid.testInstrumentationRunnerArguments.class=$1")
fi
echo "$stage"
ANDROID_SERIAL="$serial" run_gradle 15m :app:connectedDebugAndroidTest "${test_args[@]}"

if ! grep -E 'Starting [1-9][0-9]* tests? on' "$failure_log"; then
    echo "No Android tests ran. Check the test class filter and device readiness." >&2
    exit 1
fi
echo "Android checks passed. Report: app/build/reports/androidTests/connected/debug/index.html"
echo "Logs: $logs"
