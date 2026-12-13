# Спецификация формата `.arc` v2

## 1. Обзор
`.arc` v2 — единый самодостаточный формат плагинов для `arc` (`com.novacain.arc`).
Файл `.arc` представляет собой стандартный ZIP-архив без зависимости от жёстких ограничений `dex 039` или 512 KiB.

## 2. Структура ZIP-контейнера
| Путь в архиве | Обязательность | Описание |
|---|---|---|
| `manifest.json` | Обязательно | UTF-8 JSON-манифест плагина (версия формата `2`). |
| `signature.ed25519` | Обязательно* | Сырая 64-байтная RFC 8032 подпись Ed25519 (*в Dev Mode может отсутствовать). |
| `classes.dex` (и `classes2.dex`...) | Опционально | Скомпилированный DEX-байткод (любая стандартная версия `dex\nNNN\0`, `>= 112` байт). |
| `assets/*` | Опционально | Произвольные ассеты плагина (JSON, шрифты, анимации, иконки и т.д.). |
| `script.arc` | Опционально | Декларативный `ArcScript` v2 (до 16 KiB). |

### Инварианты безопасности ZIP
- Запрещены дублирующиеся пути записей.
- Запрещены пути с `..`, ведущим `/` или `\`.
- Запрещены zip-бомбы: суммарный распакованный размер ограничен 32 MiB (`MAX_ARCHIVE_BYTES`).

## 3. Схема `manifest.json`
```json
{
  "formatVersion": 2,
  "id": "com.novacain.arc.plugin.example",
  "version": "1.0.0",
  "versionCode": 1,
  "apiVersion": 1,
  "name": "Example Plugin",
  "description": "Human-readable description",
  "targets": [
    {
      "package": "com.android.systemui",
      "entryClass": "com.example.SysUiEntry"
    },
    {
      "package": "android",
      "allowSystemServer": true
    }
  ],
  "classLoader": "isolated",
  "entryClass": "com.example.MainEntry",
  "components": {
    "activities": [
      "com.example.InternalSettingsActivity",
      { "class": "com.example.ExternalLaunchActivity", "exported": true }
    ],
    "exportedActivities": ["com.example.ExternalLaunchActivity"],
    "services": ["com.example.BackgroundDelegate"],
    "tiles": ["com.example.QuickTileDelegate"]
  },
  "capabilities": ["hooks", "assets", "system_server"],
  "uiSchema": [
    { "type": "toggle", "key": "enabled", "title": "Enable", "default": true },
    { "type": "slider", "key": "radius", "title": "Radius", "min": 0, "max": 32, "step": 2, "default": 12 },
    { "type": "select", "key": "mode", "title": "Mode", "default": "calm", "options": [{"value": "calm", "label": "Calm"}] },
    { "type": "action", "key": "reset", "title": "Reset", "actionId": "reset_defaults" }
  ]
}
```

### Правила полей
- `formatVersion`: целое число, строго `2`.
- `id`: `[a-z][a-z0-9_]*(\.[a-z0-9_-]+)+`, длина `3..128`.
- `version`: непустая строка версии.
- `versionCode`: целое число `>= 1`.
- `apiVersion`: целое число, должно попадать в поддерживаемый диапазон `:arc-sdk` (`MIN_SUPPORTED_API_VERSION..ARC_API_VERSION`).
- `targets`: непустой массив объектов. Каждый элемент имеет `package`:
  - Для `package == "android"` (`system_server`) **обязательны** флаг `"allowSystemServer": true` в target и `"system_server"` в `capabilities`.
  - Опциональный `entryClass` внутри target переопределяет корневой `entryClass` для конкретного хоста.
- `classLoader`: `"isolated"` (родитель — ClassLoader `:arc-sdk`) или `"host-child"` (CompositeClassLoader: `:arc-sdk` + `hostClassLoader`, нужен для реализации интерфейсов хоста).
- `entryClass`: обязателен, если в архиве присутствует `classes.dex` (и не задан на каждом target).
- `components`: опциональные массивы `activities`, `exportedActivities`, `services`, `tiles` (имена классов-делегатов для хост-прокси).
  - Элементы `activities` могут быть строкой (`"com.example.Activity"`, `exported = false` по умолчанию) или объектом `{"class": "...", "exported": true|false}` для обратной совместимости.
  - Опциональный `exportedActivities` перечисляет подмножество уже объявленных `activities`, разрешённых для запуска из сторонних UID/процессов (например, из `com.android.systemui`).
  - `PluginActivityProxy` проверяет `launchedFromUid != Process.myUid()` и отклоняет внешний запуск, если целевая Activity не помечена как `exported`.
- `capabilities`: список строк (`hooks`, `assets`, `script`, `system_server`, `activity`, `service`, `tile`, ...).
- `uiSchema`: массив декларативных элементов настроек типов `toggle`, `slider`, `select`, `action`, `section`. Секция добавляет заголовок и необязательное описание без записи настройки.

## 4. Криптографическая подпись (`signature.ed25519`)
1. Из всех файловых записей ZIP, кроме самой `signature.ed25519` (включая `manifest.json`), вычисляется SHA-256 (нижний регистр hex).
2. Записи сортируются лексикографически по UTF-8 пути.
3. Формируется канонический payload (UTF-8):
   ```text
   arc-sig-v2\n
   <sha256-hex>  <entry-path>\n
   ...
   ```
4. Payload подписывается алгоритмом Ed25519 (RFC 8032), а 64-байтная сырая подпись сохраняется в `signature.ed25519`.
5. **TrustPolicy (Official / TOFU / Dev Mode)**:
   - **Official (`TrustLevel.OFFICIAL`)**: `signature.ed25519` проверяется встроенным официальным публичным ключом Ed25519 (и опционально dev-ключом при `devMode = true`).
   - **Third-Party TOFU (`TrustLevel.TOFU`)**: если плагин подписан валидным сторонним ключом Ed25519 (ключ передаётся через `signingPublicKey` в `repo.json` источника или опционально в `manifest.json` плагина — base64 raw/SPKI, 64-char hex или PEM), при первой установке в DE-хранилище (`PluginTrustStore`) сохраняется привязка `pluginId -> sha256(raw32PublicKey)`. При любом последующем обновлении того же `pluginId` смена ключа (или откат к неподписанной версии) жёстко блокируется ошибкой `KeyMismatch` до явного удаления старого плагина пользователем.
   - **Dev Mode (`TrustLevel.UNVERIFIED_DEV`)**: при явном включении `devMode` в настройках приложения допускаются неподписанные архивы; однако **повреждённая или подменённая** подпись отвергается всегда.

## 5. Формат индекса магазина `repo.json` (`schemaVersion: 1`)

`repo.json` перечисляет пакеты и ключи для проверки. Подпись Ed25519 относится к пакету `.arc` и хранится в его `signature.ed25519`.

```json
{
  "schemaVersion": 1,
  "repoId": "official",
  "name": "Official arc Repository",
  "description": "Curated .arc plugins",
  "signingPublicKey": "<base64 Ed25519 SPKI public key>",
  "plugins": [
    {
      "id": "dev.novacain.arc.glass",
      "name": "Glass Shade & Drawer",
      "description": "Human-readable description",
      "author": "NovaCain",
      "category": "visual",
      "version": "1.0.0",
      "versionCode": 1,
      "apiVersion": 1,
      "targets": ["com.android.systemui", "com.nothing.launcher"],
      "allowSystemServer": false,
      "hasScript": false,
      "hasDex": true,
      "sha256": "<64-char lowercase hex>",
      "sizeBytes": 12345,
      "downloadUrl": "plugins/dev.novacain.arc.glass-1.0.0.arc"
    }
  ]
}
```
- `category`: строго одно из `motion`, `visual`, `system`, `clocks`, `tools`, `themes`.
- `downloadUrl`: относительный путь от каталога `repo.json` (без `..` и ведущего `/`), либо абсолютный `https://` URL.
- `signingPublicKey` (опционально в корне `repo.json` и/или в элементе `plugins[]`): Ed25519-ключ источника для TOFU-верификации.
- `changelog` (опционально в элементе `plugins[]`): текст или облегчённый Markdown со списком изменений, отображаемый в шторке обновления плагина перед нажатием `Update`.
