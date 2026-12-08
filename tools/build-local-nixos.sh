#!/usr/bin/env bash
# Read-only local NixOS build wrapper for `arc`.
# Never modifies NixOS configs, flakes, or the old derealizationext repository.
set -euo pipefail

project_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)

if [[ -z "${JAVA_HOME:-}" ]]; then
    javac_path=$(command -v javac) || {
        echo 'JDK 21 is required: app install jdk21' >&2
        exit 1
    }
    JAVA_HOME=$(dirname -- "$(dirname -- "$(readlink -f -- "$javac_path")")")
fi
export JAVA_HOME

if [[ -z "${ANDROID_HOME:-}" ]]; then
    if [[ -n "${ANDROID_SDK_ROOT:-}" ]]; then
        ANDROID_HOME="$ANDROID_SDK_ROOT"
    elif [[ -d "$HOME/.cache/arc/android-sdk" ]]; then
        ANDROID_HOME="$HOME/.cache/arc/android-sdk"
    else
        ANDROID_HOME="$HOME/.cache/derealization/android-sdk"
    fi
fi
export ANDROID_HOME

if [[ -z "${GRADLE_USER_HOME:-}" ]]; then
    if [[ -d "$HOME/.cache/derealization/gradle" ]]; then
        GRADLE_USER_HOME="$HOME/.cache/derealization/gradle"
    else
        GRADLE_USER_HOME="$HOME/.gradle"
    fi
fi
export GRADLE_USER_HOME

[[ -x "$JAVA_HOME/bin/javac" ]] || { echo 'Invalid JDK path' >&2; exit 1; }
[[ -f "$ANDROID_HOME/platforms/android-37.0/android.jar" || -f "$ANDROID_HOME/platforms/android-37/android.jar" ]] || {
    echo "SDK platforms;android-37.0 is missing under $ANDROID_HOME" >&2
    exit 1
}

cd "$project_dir"
if [[ $# -eq 0 ]]; then
    set -- test :app:assembleDebug
fi
exec ./gradlew --console=plain "$@"
