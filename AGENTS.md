# AGENTS.md — Правила разработки `arc` (`com.novacain.arc`)

## 1. Среда и жёсткие запреты
- **NixOS конфиги НЕ МЕНЯТЬ:** запрещено редактировать `~/nixos-config`, флейки или `/etc/nixos`.
- **Установка софта:** при необходимости используй ТОЛЬКО пользовательский менеджер `app` (`app search`, `app install`, `app remove`).
- **Телефон / ADB:** не вызывать `adb` без прямого указания пользователя. Верификация на хосте выполняется через Gradle unit-тесты, сборку и оффлайн-инструменты (`tools/audit-dex.py`, `tools/arc-packer.py`, `InterfaceContractTest`).
- **Старый репозиторий:** `/home/novaca1n/Проекты/derealizationext` — строго **READ-ONLY** справочник. Не изменять там ни одного файла.
- **Секреты:** приватные ключи (`.pem`, `.key`, `.keystore`) и приватные ассеты никогда не коммитятся в Git.
- **Целевая платформа:** CMF Phone 2 Pro (`galaga`, `A001`), Android 16 (API 36), Nothing OS 4.1, Vector v2.2 / Magisk / KernelSU / APatch. `compileSdk = 37`, `minSdk = 36`, `targetSdk = 36`, JDK 21.

## 2. Границы модулей и зависимостей
- **`:arc-sdk`** — чистый публичный API для плагинов (`com.novacain.arc.sdk.*`, `com.novacain.arc.bridge.*`).
  - **Запрещено:** зависеть от `:arc-runtime`, `:arc-core`, `:app` или `de.robv.android.xposed.*`.
- **`:arc-runtime`** — загрузчик `.arc` v2, верификация Ed25519, `ArcScript` v2, двухуровневый `Guard`, `InterfaceContract`.
  - Зависит только от `:arc-sdk`.
- **`:arc-core`** — `PrefsAccess` (Binder UID ACL), `PrefsProvider`, `PluginStore`, `RootTransport`/`RootShell`, `Patcher`/`Alive`/`VectorCli`, `DeviceProfile`.
  - Зависит от `:arc-sdk` и `:arc-runtime`.
- **`:app`** (`com.novacain.arc`) — тонкий `XposedEntry`, `XposedBridgeBackend`, обобщённые прокси-компоненты (`PluginActivityProxy`, `PluginServiceProxy`, `PluginTileSlot0`/`1`) и UI.
  - Единственный модуль с `compileOnly("de.robv.android.xposed:api:82")`.
- **Плагины (`plugins/*` и внешние `.arc`):**
  - Зависят **ТОЛЬКО** от `:arc-sdk`.
  - **Запрещено:** обращаться рефлексией во внутренности `:arc-runtime`, `:arc-core` или `:app`, а также обходить `ArcServices` / `com.novacain.arc.bridge.*`.

## 3. Архитектурные стандарты и качество кода
- **Запрет на God-файлы:** файлы >400–500 строк обязаны разделяться по ответственности на `hooks / logic / prefs / ui` (или `pkg / guard / loader / ipc / root / patch`).
- **Никаких regex-патчей исходников:** плагины собираются напрямую против `:arc-sdk` и пакуются через `tools/arc-packer.py`.
- **Обязательность юнит-тестов:** каждая подсистема ядра и инструмент должны иметь unit-тесты на JVM/Python (`./gradlew test`, `python3 -m unittest`).
- **Честная отчётность:** состояние проверок фиксируется как `VERIFIED`, `STATIC ONLY`, `UNTESTED` или `UNKNOWN`.
