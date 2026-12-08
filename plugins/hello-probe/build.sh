#!/usr/bin/env bash
set -euo pipefail

plugin_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
root_dir=$(cd -- "$plugin_dir/../.." && pwd)

ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/.cache/arc/android-sdk}}
ANDROID_JAR="$ANDROID_HOME/platforms/android-37.0/android.jar"
[[ -f "$ANDROID_JAR" ]] || ANDROID_JAR="$ANDROID_HOME/platforms/android-37/android.jar"
D8_BIN="$ANDROID_HOME/build-tools/37.0.0/d8"

[[ -f "$ANDROID_JAR" ]] || { echo "Missing android.jar under $ANDROID_HOME" >&2; exit 1; }
[[ -x "$D8_BIN" ]] || { echo "Missing d8 at $D8_BIN" >&2; exit 1; }

# Ensure :arc-sdk classes.jar is built
bash "$root_dir/tools/build-local-nixos.sh" :arc-sdk:bundleLibCompileToJarDebug

sdk_jar="$root_dir/arc-sdk/build/intermediates/compile_library_classes_jar/debug/bundleLibCompileToJarDebug/classes.jar"
[[ -f "$sdk_jar" ]] || { echo "Missing :arc-sdk classes.jar at $sdk_jar" >&2; exit 1; }

build_dir="$plugin_dir/build"
classes_dir="$build_dir/classes"
stage_dir="$build_dir/stage"
rm -rf "$build_dir"
mkdir -p "$classes_dir" "$stage_dir/assets"

javac -source 17 -target 17 \
    -classpath "$ANDROID_JAR:$sdk_jar" \
    -d "$classes_dir" \
    "$plugin_dir/src/com/novacain/arc/plugin/helloprobe/HelloProbePlugin.java"

class_files=$(find "$classes_dir" -name '*.class')
"$D8_BIN" --release --min-api 36 --lib "$ANDROID_JAR" --output "$stage_dir" $class_files

cp "$plugin_dir/manifest.json" "$stage_dir/manifest.json"
cp -r "$plugin_dir/assets/." "$stage_dir/assets/"

priv_key="$build_dir/dev.key.pem"
pub_key="$build_dir/dev.pub.pem"
out_arc="$build_dir/hello-probe.arc"

python3 "$root_dir/tools/arc-packer.py" keygen --private-key "$priv_key" --public-key "$pub_key"
python3 "$root_dir/tools/arc-packer.py" pack "$stage_dir" -o "$out_arc" --private-key "$priv_key"
python3 "$root_dir/tools/arc-packer.py" verify "$out_arc" --public-key "$pub_key"
python3 "$root_dir/tools/arc-packer.py" inspect "$out_arc" > "$build_dir/inspect.json"
python3 "$root_dir/tools/audit-dex.py" "$out_arc" --output "$build_dir/audit.json"

echo "Built and verified: $out_arc"
