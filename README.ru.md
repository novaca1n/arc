# arc

[English](README.md) | [Русский](README.ru.md)

[![License](https://img.shields.io/badge/license-GPLv3-blue)](LICENSE)
![Platform](https://img.shields.io/badge/Nothing_OS_4.1-Android_16-262626)
![Signatures](https://img.shields.io/badge/Ed25519-Signed-226d56)
![Injection](https://img.shields.io/badge/Xposed-Vector-5365a2)

**arc** — модульный хост системных модификаций и магазин плагинов `.arc` для **CMF Phone 2 Pro** (`galaga` / A001) на **Nothing OS 4.1 / Android 16**.

## Архитектура

```text
arc Host App (Compose UI)
  |-- PrefsProvider / PluginStore (scoped IPC + plugin archive storage)
  |
  +--> Vector (Xposed API) --> XposedEntry in target process
                                |-- Guard (startup crash protection)
                                +-- arc-runtime (Ed25519 verification + class loading)
                                      +-- .arc plugin --> arc-sdk / host interfaces
```

`arc-sdk` задаёт API плагинов и мост к хукам Xposed. `arc-runtime` проверяет пакеты и загружает их с отдельным загрузчиком классов в заявленных процессах. `arc-core` хранит пакеты и настройки, обслуживает Binder IPC и управляет областью действия патча. Guard ограничивает повторные сбои при запуске целевого процесса. Плагины работают внутри него и получают права этого процесса.

## Требования и установка

1. Подготовьте root через Magisk, KernelSU или APatch и рабочий Vector 2.2 с API Xposed. Кнопка **Patch** управляет областью действия через Vector CLI. При ручном подключении другим Xposed-инжектором, например LSPosed, настройка области остаётся в самом инжекторе. Этот сценарий отдельно не проверялся.
2. Установите `app/build/outputs/apk/debug/app-debug.apk`, откройте arc и нажмите **Patch**. Предоставьте root по запросу и убедитесь, что модуль включён в Vector.
3. Откройте **Plugins → Catalog**, обновите список и установите нужные плагины. Перезапустите указанные приложением процессы. Для модификаций `android` (system_server) применяется отдельный план с перезагрузкой.
4. Для системного размытия окон откройте **Window Blur**. Приложение может установить вложенный root-модуль `arc-window-blur` и покажет, когда для его активации нужна перезагрузка.

## Официальные плагины

| Плагин | ID | Целевые процессы | Назначение |
| --- | --- | --- | --- |
| Lockscreen Clocks | `dev.novacain.arc.clocks` | `com.android.systemui` | 67 циферблатов crDroid, включая OOS, с настройками масштаба, цвета, формата времени и яркости AOD. |
| Adaptive Color Engine | `dev.novacain.arc.color-engine` | `com.android.systemui`, `com.nothing.launcher` | Динамические палитры Material You по обоям для SystemUI, Nothing Launcher и виджетов Nothing. |
| Lockscreen Depth Clipping | `dev.novacain.arc.depth` | `com.android.systemui` | Управляет перекрытием часов передним планом на экране блокировки. Поддерживает собственную PNG-маску. |
| Glass Shade & Drawer | `dev.novacain.arc.glass` | `com.android.systemui`, `com.nothing.launcher` | Матовое стекло, размытие и зерно для шторки, панели громкости, меню приложений и карточек уведомлений. |
| Home Screen Gravity | `dev.novacain.arc.home-screen-gravity` | `com.nothing.launcher` | Иконки, папки и виджеты рабочего стола падают при наклоне и встряхивании телефона. |
| Icon Resize | `dev.novacain.arc.icon-resize` | `com.nothing.launcher` | Меняет размер иконок по сетке перетаскиванием и оформляет папки 2×1 как размытые капсулы. |
| Lucent Folders & Widgets | `dev.novacain.arc.lucent` | `com.nothing.launcher` | Матовое стекло, размытие обоев и зерно для папок и виджетов Nothing Launcher. |
| Arc Motion Engine | `dev.novacain.arc.motion` | `com.nothing.launcher`, `com.android.systemui` | Пружинные анимации запуска и закрытия приложений, рабочего стола, растяжения края и шторки. |
| Gesture Bar Style | `dev.novacain.arc.nav` | `com.android.systemui`, `com.nothing.launcher` | Настраивает ширину, толщину, прозрачность и акцентный цвет полосы жестовой навигации и панели задач. |
| Settings Entry | `dev.novacain.arc.settings-entry` | `com.android.settings` | Добавляет настраиваемую строку быстрого входа в arc вверху системных настроек. |
| Settings Entry Style | `dev.novacain.arc.settings-entry-style` | `com.android.settings` | Применяет готовое оформление строки arc в системных настройках с основным цветом темы. |
| Shade Warm-Up | `dev.novacain.arc.shade-warm` | `com.android.systemui` | Заранее подготавливает шторку при касании строки состояния, чтобы сгладить начало раскрытия. |
| SideKey / Essential Key | `dev.novacain.arc.sidekey` | `android`, `com.android.systemui`, `com.nothing.launcher` | Переназначает жесты Essential Key, добавляет подсветку края, мини-панель медиа и батареи и анимации возврата. |
| iOS-Style Unlock Animation | `dev.novacain.arc.unlock-anim` | `com.android.systemui` | Плавно поднимает, масштабирует и скрывает часы и виджеты при разблокировке свайпом или отпечатком. |
| Vertical QS Sliders | `dev.novacain.arc.vertical-qs-sliders` | `com.android.systemui` | Добавляет вертикальные плитки 1×2 для яркости и громкости. Штатную полосу яркости можно скрыть. |
| Volume Capsule | `dev.novacain.arc.volume-capsule` | `com.android.systemui` | Заменяет штатную панель громкости перетаскиваемой матовой капсулой с пружинной анимацией. |

### Доверие

Официальная галочка каталога означает совпадение канонического URL и закреплённого публичного ключа. arc проверяет хеш скачанного пакета и подпись Ed25519. У стороннего каталога ключ берётся из индекса или манифеста. Для подписанного локального импорта сторонний ключ указывается в манифесте. TOFU закрепляет первый принятый ключ за ID плагина и отклоняет обновление с другим ключом. [Официальный каталог](https://github.com/novaca1n/arc-repo) · [Индекс](https://novaca1n.github.io/arc-repo/repo.json)

## Сборка

Нужны JDK 21, Android SDK Platform 37, Build Tools 37.0.0, Python 3 и OpenSSL. Укажите путь к SDK через `ANDROID_HOME`. Первую команду можно выполнить напрямую как `./gradlew test :app:assembleDebug` при настроенных `JAVA_HOME` и `ANDROID_HOME`.

```sh
bash tools/build-local-nixos.sh test :app:assembleDebug
python3 -m unittest discover -s tools -p 'test_*.py' -v
bash tools/build-plugins.sh
ARC_SIGNING_KEY=~/.config/arc-keys/release.pem \
  ARC_PUBKEY=~/.config/arc-keys/release.pub bash tools/publish-repo.sh
```

`build-plugins.sh` собирает плагины отдельно от APK. `publish-repo.sh` проверяет соответствие пары ключей официальному ключу и записывает каталог в `dist/repo/`. Аргумент `--push /путь/к/arc-repo` синхронизирует существующий локальный клон. Для собственного каталога используйте свой ключ и обычный `build-repo.py`.

[Гайд по плагинам](docs/PLUGIN_GUIDE.ru.md) · [Спецификация .arc](docs/ARC_SPEC.md) · [Лицензия GPLv3](LICENSE) · [Лицензия значка верификации](docs/LICENSE-MATERIAL-SYMBOLS)
