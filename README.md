![arc — Modular customization for Nothing OS](assets/banner.png)

# arc

[English](README.md) | [Русский](README.ru.md)

[![License](https://img.shields.io/badge/license-GPLv3-blue)](LICENSE)
![Platform](https://img.shields.io/badge/Nothing_OS_4.1-Android_16-262626)
![Signatures](https://img.shields.io/badge/Ed25519-Signed-226d56)
![Injection](https://img.shields.io/badge/Xposed-Vector-5365a2)

**arc** is a modular system customization host and `.arc` plugin store for the **CMF Phone 2 Pro** (`galaga` / A001) on **Nothing OS 4.1 / Android 16**.

## Installation

**[Download the latest release APK](https://github.com/novaca1n/arc/releases/latest)**

1. Install the release APK with a working Xposed injector (see Requirements).
2. With Vector, open arc, tap **Patch**, and grant root when prompted. With LSPosed, enable the arc module and select the scopes below.
3. Open **Plugins → Catalog**, refresh, and install a plugin. Restart the affected processes when prompted. Changes to `android` (system_server) require a reboot.

## Requirements

- Root via Magisk, KernelSU, or APatch. Most plugins work with temporary root. The optional `arc-window-blur` module, installed from **Window Blur**, needs a root manager to load it at boot, such as Magisk or KernelSU.
- Vector 2.2 or LSPosed. **Patch** uses the Vector CLI for automatic setup. In standard LSPosed, manually select System UI (`com.android.systemui`), Nothing Launcher (`com.nothing.launcher`), System Framework (`android`), and Settings (`com.android.settings`).

## Compatibility

Tested versions on CMF Phone 2 Pro (`galaga` / A001).

| Nothing OS build | `com.nothing.launcher` versionCode |
| --- | --- |
| `B4.1-260812-1729` | `40020116` |
| `Galaga-B4.1-260615-1653-IND` (`B4.1-260615-1653`) | `40020216` |

## Recovery

Guard puts a repeatedly crashing host into safe mode. After three recorded crashes, the next start skips arc hooks if the last crash was within ten minutes and during the same boot. If SystemUI or the launcher still fails to start, disable `com.novacain.arc` in the Vector or LSPosed manager and reboot.

If the manager is inaccessible, USB debugging is already authorized, and the ADB shell has access to `su`, Vector users can disable arc from a computer. Reboot after the first command succeeds.

```sh
adb shell "su -c '/data/adb/modules/zygisk_vector/cli modules disable com.novacain.arc'"
adb reboot
```

## Architecture

```text
arc Host App (Compose UI)
  |-- PrefsProvider / PluginStore (scoped IPC + plugin archive storage)
  |
  +--> Vector (Xposed API) --> XposedEntry in target process
                                |-- Guard (startup crash protection)
                                +-- arc-runtime (Ed25519 verification + class loading)
                                      +-- .arc plugin --> arc-sdk / host interfaces
```

`arc-sdk` defines the plugin API and hook bridge. `arc-runtime` verifies packages and loads them with separate class loaders in declared processes. `arc-core` owns package storage, preferences, Binder IPC, and patch scope. Guard limits repeated host startup failures. Plugins run inside the target process with its privileges.

## Official plugins

| Plugin | ID | Target processes | Description |
| --- | --- | --- | --- |
| Lockscreen Clocks | `dev.novacain.arc.clocks` | `com.android.systemui` | Adds 67 crDroid lockscreen clock faces, including OOS, with customizable scale, color, alignment, time format, and AOD brightness. |
| Adaptive Color Engine | `dev.novacain.arc.color-engine` | `com.android.systemui`, `com.nothing.launcher` | Applies dynamic Material You wallpaper color palettes across SystemUI, Nothing Launcher, and Nothing widgets. |
| Lockscreen Depth Clipping | `dev.novacain.arc.depth` | `com.android.systemui` | Clips the lockscreen depth-effect foreground cutout cleanly above the clock with adjustable overlap and custom PNG mask support. |
| Glass Shade & Drawer | `dev.novacain.arc.glass` | `com.android.systemui`, `com.nothing.launcher` | Adds frosted transparency, blur, and subtle grain to the notification shade, volume panel, app drawer, and notification cards. |
| Home Screen Gravity | `dev.novacain.arc.home-screen-gravity` | `com.nothing.launcher` | Turns home screen icons, folders, and widgets into interactive falling objects driven by shake and tilt sensors. |
| Icon Resize | `dev.novacain.arc.icon-resize` | `com.nothing.launcher` | Lets you drag-resize home screen icons to custom grid spans and turns 2×1 folders into blurred capsules. |
| Lucent Folders & Widgets | `dev.novacain.arc.lucent` | `com.nothing.launcher` | Styles Nothing Launcher folders and widgets with translucent frosted glass, blurred wallpaper backdrops, and surface grain. |
| Arc Motion Engine | `dev.novacain.arc.motion` | `com.nothing.launcher`, `com.android.systemui` | Replaces launcher open/close animations, workspace scale and blur, edge stretch, and window or shade transitions with tunable spring physics. |
| Gesture Bar Style | `dev.novacain.arc.nav` | `com.android.systemui`, `com.nothing.launcher` | Customizes gesture navigation bar width, thickness, opacity, and Material You accent color across SystemUI and the taskbar. |
| Settings Entry | `dev.novacain.arc.settings-entry` | `com.android.settings` | Adds a customizable Arc shortcut row at the top of Android Settings. |
| Settings Entry Style | `dev.novacain.arc.settings-entry-style` | `com.android.settings` | Applies a ready-made primary-accent styling preset to the Arc shortcut row in Android Settings. |
| Shade Warm-Up | `dev.novacain.arc.shade-warm` | `com.android.systemui` | Pre-warms the notification shade on initial status bar touch to eliminate first-frame pull-down stutter. |
| SideKey / Essential Key | `dev.novacain.arc.sidekey` | `android`, `com.android.systemui`, `com.nothing.launcher` | Remaps Essential Key gestures and adds side-button edge pulse feedback, a mini media/battery pill, and launcher return animations. |
| iOS-Style Unlock Animation | `dev.novacain.arc.unlock-anim` | `com.android.systemui` | Lifts, scales, and fades the lockscreen clock and widgets smoothly upward during swipe and fingerprint unlock. |
| Vertical QS Sliders | `dev.novacain.arc.vertical-qs-sliders` | `com.android.systemui` | Adds 1×2 vertical brightness and media volume sliders to Quick Settings tiles with an option to hide the stock brightness bar. |
| Volume Capsule | `dev.novacain.arc.volume-capsule` | `com.android.systemui` | Replaces the stock volume panel with a spring-animated, touch-draggable frosted volume capsule. |

### Trust

The official catalog of signed plugins gets a verified badge when its URL and public key match arc's pins. arc checks the hash and Ed25519 signature of each downloaded `.arc` package. Third-party sources supply a key in the index or manifest. For signed local imports, a third-party key belongs in the manifest. Trust on first use (TOFU) pins the first accepted key to the plugin ID and rejects updates signed by a different key. [Official catalog](https://github.com/novaca1n/arc-repo) · [Index](https://novaca1n.github.io/arc-repo/repo.json)

## Plugin development

[Plugin developer guide](docs/PLUGIN_GUIDE.md) · [.arc format specification](docs/ARC_SPEC.md)

## Build from source

Use JDK 21, Android SDK Platform 37, Build Tools 37.0.0, Python 3, and OpenSSL. Set `ANDROID_HOME` to the SDK path. With `JAVA_HOME` and `ANDROID_HOME` set, you can also run the first command directly as `./gradlew test :app:assembleDebug`.

```sh
bash tools/build-local-nixos.sh test :app:assembleDebug
python3 -m unittest discover -s tools -p 'test_*.py' -v
bash tools/build-plugins.sh
ARC_SIGNING_KEY=~/.config/arc-keys/release.pem \
  ARC_PUBKEY=~/.config/arc-keys/release.pub bash tools/publish-repo.sh
```

`build-plugins.sh` builds plugins separately from the APK. `publish-repo.sh` checks the release key against the official pin and writes the generated site to `dist/repo/`. Passing `--push /path/to/arc-repo` synchronizes an existing local clone. Use your own key and `build-repo.py` to publish an independent catalog.

[GPLv3 license](LICENSE) · [Verified icon license](docs/LICENSE-MATERIAL-SYMBOLS)
