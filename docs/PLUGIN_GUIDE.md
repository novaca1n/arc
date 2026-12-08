# Writing an arc plugin

[English](PLUGIN_GUIDE.md) | [Русский](PLUGIN_GUIDE.ru.md)

[![License](https://img.shields.io/badge/license-GPLv3-blue)](../LICENSE)
![Platform](https://img.shields.io/badge/Nothing_OS_4.1-Android_16-262626)
![Signatures](https://img.shields.io/badge/Ed25519-Signed-226d56)
![Injection](https://img.shields.io/badge/Xposed-Vector-5365a2)

Start with [Hello Probe](../plugins/hello-probe), a small Settings-process plugin that reads an asset and logs live preference changes. [Lockscreen Clocks](../plugins/clocks) shows a host-bound implementation. [Settings Entry Style](../plugins/settings-entry-style) shows a declarative package that needs no DEX.

## 1. Package layout

```text
example.arc                 [ZIP]
  manifest.json             UTF-8 manifest
  classes.dex               plugin bytecode
  assets/probe.json         optional plugin asset
  script.arc                optional ArcScript v2
  signature.ed25519         raw 64-byte Ed25519 signature
```

DEX is optional for declarative or asset-only packages. For a DEX plugin, declare an entry class in the manifest. The signature covers the manifest and payload entries. arc v2 uses `signature.ed25519` at the ZIP root. JAR-style `META-INF` signatures do not satisfy verification. See the [wire format and signing rules](ARC_SPEC.md).

## 2. Create and register the module

Create `plugins/example/`. Add `include(":plugins:example")` to the workspace's `settings.gradle.kts` and put the following in the module's Gradle file. Keep the SDK and any required host stubs as compile-time dependencies so their class definitions stay outside the package.

```kotlin
// plugins/example/build.gradle.kts
plugins { id("com.android.library") }
android {
    namespace = "org.example.arc.probe"
    compileSdk = 37
    defaultConfig { minSdk = 36 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies { compileOnly(project(":arc-sdk")) }
```

Put this in `plugins/example/manifest.json`. Use an ID you control and increase `versionCode` for each published update.

```json
{
  "formatVersion": 2,
  "id": "org.example.arc.probe",
  "version": "1.0.0",
  "versionCode": 1,
  "apiVersion": 1,
  "name": "Example Probe",
  "description": "Reports a preference in the Settings process.",
  "targets": [{ "package": "com.android.settings" }],
  "classLoader": "isolated",
  "entryClass": "org.example.arc.probe.ProbePlugin",
  "capabilities": ["assets"],
  "uiSchema": [
    { "type": "section", "key": "probe", "title": "Probe settings" },
    { "type": "toggle", "key": "enabled", "title": "Enable probe", "default": true }
  ]
}
```

Each target names a process package. Use `isolated` for SDK-only plugins or `host-child` when implementing host interfaces. The root `entryClass` can be overridden per target. Declare the capabilities you need, such as `hooks` for host hooks or `assets` for packaged assets. A target of `android` requires both `allowSystemServer: true` in the target object and `system_server` in `capabilities`. Start with Settings while developing.

## 3. Implement the entry point

Save the class below as `plugins/example/src/main/java/org/example/arc/probe/ProbePlugin.java` and add `plugins/example/assets/probe.json` containing `{"message":"Probe ready"}`.

```java
package org.example.arc.probe;

import com.novacain.arc.sdk.ArcContext;
import com.novacain.arc.sdk.ArcPlugin;
import com.novacain.arc.sdk.PluginPrefs;

public final class ProbePlugin implements ArcPlugin {
    private ArcContext context;

    @Override public void install(ArcContext context) {
        this.context = context;
        context.getLogger().i(context.getAssets().readText("probe.json"));
        report(context.getPrefs());
    }

    @Override public void onPrefsChanged(String key, PluginPrefs prefs) {
        if (key == null || "enabled".equals(key)) report(prefs);
    }

    private void report(PluginPrefs prefs) {
        context.getLogger().i("Probe enabled = " + prefs.getBoolean("enabled", true));
    }
}
```

`install(ArcContext)` is the load callback. The current SDK exposes this callback as `install`. Read initial values from `PluginPrefs` there and update cached configuration in `onPrefsChanged`. The key can be null for a whole-store refresh. Post view mutations to the main thread. Read packaged assets by path relative to `assets/` using `readText`, `readBytes`, or `open`. For firmware hooks use the SDK bridge and symbol resolver and handle absent symbols gracefully.

## 4. Declare settings

Every item requires a unique key of 1–64 ASCII letters, digits, dots, underscores or hyphens and a non-blank title. `summary` is optional.

| Type | Fields and behavior | Example |
| --- | --- | --- |
| `section` | Displays a heading and optional summary. It stores no value. | [Hello Probe](../plugins/hello-probe/manifest.json) |
| `toggle` | Boolean `default`, false when omitted. | [Hello Probe](../plugins/hello-probe/manifest.json) |
| `slider` | Finite `min < max`, positive `step` and a `default` in range. The adjustment is saved when the gesture ends. | [Lockscreen Clocks](../plugins/clocks/manifest.json) |
| `select` | Non-empty `options` of unique string `value` and non-blank `label`. The `default` must match an option. | [Side Key](../plugins/sidekey/manifest.json) |
| `action` | Button with `actionId`, defaulting to `key`. The generic settings screen opens the first declared activity if present. It does not call an SDK plugin action callback. | [Hello Probe](../plugins/hello-probe/manifest.json), [Desk Mode activity](../plugins/desk-mode/manifest.json) |

arc saves editable values to the plugin's own preferences. The provider notifies loaded hosts asynchronously and calls `onPrefsChanged`, so a plugin can apply changes without restarting its host. The initial defaults should also be supplied by the plugin when reading absent keys.

## 5. Package, sign and import

From the repository root, generate a signing key once. Keep the private key outside the checkout and reuse it for updates. The public `signingPublicKey` in the manifest lets arc verify a signed local import through TOFU.

```sh
key_dir="$HOME/.config/my-arc-plugin"
mkdir -p -m 700 "$key_dir"
python3 tools/arc-packer.py keygen \
  --private-key "$key_dir/signing.key" --public-key "$key_dir/signing.pub"

export ARC_SPKI="$(openssl pkey -pubin -in "$key_dir/signing.pub" -outform DER | base64 -w0)"
python3 - <<'PY_KEY'
import json
import os
from pathlib import Path
path = Path("plugins/example/manifest.json")
manifest = json.loads(path.read_text(encoding="utf-8"))
manifest["signingPublicKey"] = os.environ["ARC_SPKI"]
path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
PY_KEY

ARC_SIGNING_KEY="$key_dir/signing.key" ARC_PUBKEY="$key_dir/signing.pub" \
  bash tools/build-plugins.sh example
python3 tools/arc-packer.py verify plugins/example/build/example.arc \
  --public-key "$key_dir/signing.pub"
```

The build script compiles Java against the SDK, converts it to DEX, packs `manifest.json` and `assets/`, and audits the result. Expect `leaks=0` for a DEX plugin. If building DEX separately, prepare a staging directory with the archive layout above, then run:

```sh
python3 tools/arc-packer.py pack ./stage -o example.arc --private-key "$key_dir/signing.key"
python3 tools/arc-packer.py inspect example.arc
python3 tools/audit-dex.py example.arc --output audit.json
```

In arc, use **Plugins → Import .arc**, inspect the targets and trust level, install, and restart the requested target. For this example, open Android Settings and verify the probe log. Change **Enable probe** in arc to exercise hot reload. A subsequent update must use the same signing key.

## 6. Host your own repository

Build the index from the packages you intend to publish and include only their signed archives. Leaving the output at a dedicated path lets you inspect it before copying it into a Pages repository.

```sh
mkdir -p dist/catalog-input/example/build
cp plugins/example/build/example.arc dist/catalog-input/example/build/
python3 tools/build-repo.py \
  --plugins-dir dist/catalog-input --output-dir dist/example-catalog \
  --repo-id example --repo-name example-org/arc-plugins --pubkey "$key_dir/signing.pub"
touch dist/example-catalog/.nojekyll
```

Copy the contents of `dist/example-catalog/` to the root of your GitHub Pages publishing branch, including `.nojekyll`. Configure Pages to serve that branch and root. Keep the relative archive paths from `repo.json`. In arc, add the source under **Plugins → Repositories** as `example-org/arc-plugins` or use the full HTTPS URL to `repo.json`. Third-party sources use TOFU. The verified official badge is reserved for arc's canonical pinned catalog.

[Format specification](ARC_SPEC.md) · [Host README](../README.md) · [GPLv3 license](../LICENSE)
