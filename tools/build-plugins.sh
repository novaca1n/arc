#!/usr/bin/env bash
set -euo pipefail

root_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)

if [[ -z "${JAVA_HOME:-}" ]]; then
    javac_path=$(command -v javac) || {
        echo "JDK 21 is required: app install jdk21" >&2
        exit 1
    }
    JAVA_HOME=$(dirname -- "$(dirname -- "$(readlink -f -- "$javac_path")")")
fi
export JAVA_HOME

ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/.cache/arc/android-sdk}}
ANDROID_JAR="$ANDROID_HOME/platforms/android-37.0/android.jar"
[[ -f "$ANDROID_JAR" ]] || ANDROID_JAR="$ANDROID_HOME/platforms/android-37/android.jar"
D8_BIN="$ANDROID_HOME/build-tools/37.0.0/d8"
[[ -x "$D8_BIN" ]] || D8_BIN="$ANDROID_HOME/build-tools/36.0.0/d8"

[[ -f "$ANDROID_JAR" ]] || { echo "Missing android.jar under $ANDROID_HOME" >&2; exit 1; }
[[ -x "$D8_BIN" ]] || { echo "Missing d8 under $ANDROID_HOME/build-tools" >&2; exit 1; }

# Build :arc-sdk compile jar once for all plugins
bash "$root_dir/tools/build-local-nixos.sh" :arc-sdk:bundleLibCompileToJarDebug

sdk_jar="$root_dir/arc-sdk/build/intermediates/compile_library_classes_jar/debug/bundleLibCompileToJarDebug/classes.jar"
[[ -f "$sdk_jar" ]] || { echo "Missing :arc-sdk classes.jar at $sdk_jar" >&2; exit 1; }

faces_jar="$root_dir/faces/build/intermediates/compile_library_classes_jar/debug/bundleLibCompileToJarDebug/classes.jar"
faces_built=0

signing_key="${ARC_SIGNING_KEY:-${ARC_DEV_KEY:-$root_dir/.keys/dev.key}}"
signing_pub="${ARC_PUBKEY:-${ARC_DEV_PUB:-}}"
plugin_tmp=$(mktemp -d)
trap 'rm -rf -- "$plugin_tmp"' EXIT
if [[ ! -f "$signing_key" ]]; then
    if [[ -n "${ARC_SIGNING_KEY:-}" || -n "${ARC_DEV_KEY:-}" || -n "$signing_pub" ]]; then
        echo "Signing key not found: $signing_key" >&2
        exit 1
    fi
    signing_key="$plugin_tmp/dev.key"
    signing_pub="$plugin_tmp/dev.pub"
    echo "Using a temporary development key (set ARC_SIGNING_KEY for repeatable builds)."
    python3 "$root_dir/tools/arc-packer.py" keygen --private-key "$signing_key" --public-key "$signing_pub"
elif [[ -z "$signing_pub" ]]; then
    signing_pub="$plugin_tmp/signer.pub"
    openssl pkey -in "$signing_key" -pubout -out "$signing_pub"
fi
[[ -f "$signing_pub" ]] || { echo "Public key not found: $signing_pub" >&2; exit 1; }

declare -a targets=()
if [[ $# -gt 0 ]]; then
    for name in "$@"; do
        targets+=("$root_dir/plugins/$name")
    done
else
    for dir in "$root_dir"/plugins/*; do
        if [[ -d "$dir" && -f "$dir/manifest.json" ]]; then
            targets+=("$dir")
        fi
    done
fi

if [[ ${#targets[@]} -eq 0 ]]; then
    echo "No plugins found to build." >&2
    exit 1
fi

for plugin_dir in "${targets[@]}"; do
    plugin_slug=$(basename -- "$plugin_dir")
    [[ -f "$plugin_dir/manifest.json" ]] || {
        echo "Missing manifest.json in $plugin_dir" >&2
        exit 1
    }

    src_root="$plugin_dir/src/main/java"
    [[ -d "$src_root" ]] || src_root="$plugin_dir/src"

    build_dir="$plugin_dir/build"
    classes_dir="$plugin_tmp/$plugin_slug/classes"
    stage_dir="$plugin_tmp/$plugin_slug/stage"
    mkdir -p "$build_dir" "$classes_dir" "$stage_dir"

    java_files=()
    if [[ -d "$src_root" ]]; then
        mapfile -t java_files < <(find "$src_root" -name '*.java' | sort)
    fi
    if [[ -d "$plugin_dir/src/host/java" ]]; then
        mapfile -O "${#java_files[@]}" -t java_files < <(find "$plugin_dir/src/host/java" -name '*.java' | sort)
    fi
    if [[ ${#java_files[@]} -gt 0 ]]; then
        compile_cp="$ANDROID_JAR:$sdk_jar"
        d8_cp_args=(--classpath "$sdk_jar")

        if [[ -d "$plugin_dir/libs" ]]; then
            while IFS= read -r lib_jar; do
                compile_cp="$compile_cp:$lib_jar"
                d8_cp_args+=(--classpath "$lib_jar")
            done < <(find "$plugin_dir/libs" -maxdepth 1 -name '*.jar' | sort)
        fi

        if [[ -f "$plugin_dir/.compile-faces" ]] || ([[ -f "$plugin_dir/build.gradle.kts" ]] && grep -q 'project(":faces")' "$plugin_dir/build.gradle.kts"); then
            if [[ "$faces_built" -eq 0 ]]; then
                bash "$root_dir/tools/build-local-nixos.sh" :faces:bundleLibCompileToJarDebug
                [[ -f "$faces_jar" ]] || { echo "Missing :faces classes.jar at $faces_jar" >&2; exit 1; }
                faces_built=1
            fi
            compile_cp="$compile_cp:$faces_jar"
            d8_cp_args+=(--classpath "$faces_jar")
        fi

        if [[ -f "$plugin_dir/build.gradle.kts" ]] && grep -q 'printExtraCompileJars' "$plugin_dir/build.gradle.kts"; then
            while IFS= read -r extra_jar; do
                if [[ -n "$extra_jar" && -f "$extra_jar" ]]; then
                    compile_cp="$compile_cp:$extra_jar"
                    d8_cp_args+=(--classpath "$extra_jar")
                fi
            done < <(bash "$root_dir/tools/build-local-nixos.sh" -q ":plugins:$plugin_slug:printExtraCompileJars")
        fi

        "$JAVA_HOME/bin/javac" -encoding UTF-8 -source 17 -target 17 \
            -classpath "$compile_cp" \
            -d "$classes_dir" \
            "${java_files[@]}"

        mapfile -t class_files < <(find "$classes_dir" -name '*.class' | sort)
        "$D8_BIN" --release --min-api 36 \
            --lib "$ANDROID_JAR" \
            "${d8_cp_args[@]}" \
            --output "$stage_dir" \
            "${class_files[@]}"
    fi

    cp "$plugin_dir/manifest.json" "$stage_dir/manifest.json"
    if [[ -d "$plugin_dir/assets" ]]; then
        mkdir -p "$stage_dir/assets"
        cp -r "$plugin_dir/assets/." "$stage_dir/assets/"
    fi
    script_source="$plugin_dir/script.arcscript"
    if [[ ! -f "$script_source" ]]; then
        script_source="$plugin_dir/script.arc"
    fi
    if [[ -f "$script_source" ]]; then
        cp "$script_source" "$stage_dir/script.arc"
    fi

    out_arc="$build_dir/$plugin_slug.arc"
    python3 "$root_dir/tools/arc-packer.py" pack "$stage_dir" -o "$out_arc" --private-key "$signing_key"
    python3 "$root_dir/tools/arc-packer.py" verify "$out_arc" --public-key "$signing_pub"
    python3 "$root_dir/tools/arc-packer.py" inspect "$out_arc" > "$build_dir/inspect.json"

    if [[ -f "$stage_dir/classes.dex" ]]; then
        python3 "$root_dir/tools/audit-dex.py" "$out_arc" --output "$build_dir/audit.json"
        python3 - "$build_dir/audit.json" "$plugin_slug" <<'PY'
import json, sys
audit_path, slug = sys.argv[1], sys.argv[2]
report = json.loads(open(audit_path, encoding="utf-8").read())
forbidden = (
    "Lcom/novacain/arc/sdk/",
    "Lcom/novacain/arc/bridge/",
    "Lcom/novacain/arc/faces/",
    "Lcom/android/systemui/",
    "Lcom/nothing/",
    "Landroidx/constraintlayout/",
    "Lde/robv/android/xposed/",
)
leaks = [c["name"] for c in report.get("classes", []) if c["name"].startswith(forbidden)]
if leaks:
    raise SystemExit(f"{slug}: forbidden SDK/Xposed classes leaked into DEX: {leaks}")
print(f"{slug}: OK (classes={report['total_class_definitions']}, leaks=0)")
PY
    else
        python3 - "$build_dir/inspect.json" "$plugin_slug" <<'PY'
import json, sys
inspect_path, slug = sys.argv[1], sys.argv[2]
info = json.loads(open(inspect_path, encoding="utf-8").read())
entries = info.get("entries", [])
if "script.arc" not in entries and not any(e.startswith("assets/") for e in entries):
    raise SystemExit(f"{slug}: no DEX and no script.arc or assets/ found")
print(f"{slug}: OK (script-only, no DEX)")
PY
    fi
done
