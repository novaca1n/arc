# Создание плагина для arc

[English](PLUGIN_GUIDE.md) | [Русский](PLUGIN_GUIDE.ru.md)

[![License](https://img.shields.io/badge/license-GPLv3-blue)](../LICENSE)
![Platform](https://img.shields.io/badge/Nothing_OS_4.1-Android_16-262626)
![Signatures](https://img.shields.io/badge/Ed25519-Signed-226d56)
![Injection](https://img.shields.io/badge/Xposed-Vector-5365a2)

Начните с [Hello Probe](../plugins/hello-probe). Он загружается в процесс Settings, читает ассет и пишет в лог изменения настроек. [Lockscreen Clocks](../plugins/clocks) показывает работу с интерфейсами хоста. [Settings Entry Style](../plugins/settings-entry-style) показывает декларативный пакет без DEX.

## 1. Состав пакета

```text
example.arc                 [ZIP]
  manifest.json             UTF-8 manifest
  classes.dex               plugin bytecode
  assets/probe.json         optional plugin asset
  script.arc                optional ArcScript v2
  signature.ed25519         raw 64-byte Ed25519 signature
```

Для декларативного пакета или пакета ассетов DEX необязателен. При наличии DEX укажите класс входа в манифесте. Подпись защищает манифест и содержимое пакета. В формате arc v2 файл `signature.ed25519` лежит в корне ZIP. JAR-подпись из `META-INF` не подходит для проверки arc. [Формат и правила подписи](ARC_SPEC.md)

## 2. Создайте и подключите модуль

Создайте `plugins/example/`. Добавьте `include(":plugins:example")` в `settings.gradle.kts` рабочей копии. В Gradle-файле модуля подключите SDK через `compileOnly`. Если нужны заглушки хоста, тоже подключайте их только для компиляции, чтобы не упаковать в DEX чужие определения классов.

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

Сохраните этот пример в `plugins/example/manifest.json`. Используйте собственный ID и повышайте `versionCode` с каждым опубликованным обновлением.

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

В `targets` перечисляются пакеты процессов. Для плагина, использующего только SDK, подходит `isolated`. Для реализации интерфейсов хоста используйте `host-child`. Корневой `entryClass` можно переопределить для отдельного таргета. Укажите нужные возможности, например `hooks` для хуков или `assets` для файлов пакета. Для таргета `android` нужны и `allowSystemServer: true`, и `system_server` в `capabilities`. Первый тест удобно проводить в Settings.

## 3. Реализуйте класс входа

Сохраните класс в `plugins/example/src/main/java/org/example/arc/probe/ProbePlugin.java`. Создайте `plugins/example/assets/probe.json` с содержимым `{"message":"Probe ready"}`.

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

При загрузке вызывается `install(ArcContext)`. В SDK этот метод называется `install`. При первом запуске читайте `PluginPrefs`, а затем обновляйте рабочую конфигурацию через `onPrefsChanged`. Для обновления всего хранилища ключ может быть null. Изменения View отправляйте в главный поток. `PluginAssets` читает файлы по пути относительно `assets/` через `readText`, `readBytes` и `open`. Для хуков используйте мост SDK и поиск символов. При отсутствии символа оставляйте штатное поведение хоста.

## 4. Опишите настройки

У каждого элемента нужен уникальный ключ из 1–64 ASCII-букв, цифр, точек, подчёркиваний или дефисов и непустой `title`. Поле `summary` необязательно.

| Тип | Поля и поведение | Пример |
| --- | --- | --- |
| `section` | Заголовок с необязательным описанием. Значение не сохраняется. | [Hello Probe](../plugins/hello-probe/manifest.json) |
| `toggle` | Логический `default`. Если он отсутствует, используется false. | [Hello Probe](../plugins/hello-probe/manifest.json) |
| `slider` | Конечные `min < max`, положительный `step` и `default` внутри диапазона. Значение сохраняется по завершении жеста. | [Lockscreen Clocks](../plugins/clocks/manifest.json) |
| `select` | Непустой список `options` с уникальными строковыми `value` и непустыми `label`. `default` должен совпадать с одним из вариантов. | [Side Key](../plugins/sidekey/manifest.json) |
| `action` | Кнопка с `actionId`, по умолчанию равным `key`. Общий экран открывает первую объявленную Activity при её наличии. В SDK отдельного обработчика action нет. | [Hello Probe](../plugins/hello-probe/manifest.json), [Activity Desk Mode](../plugins/desk-mode/manifest.json) |

arc записывает изменения в настройки конкретного плагина. Провайдер асинхронно уведомляет запущенные хосты, и `onPrefsChanged` позволяет применить значения без перезапуска. При чтении отсутствующих ключей плагин должен самостоятельно подставить начальные значения.

## 5. Упакуйте, подпишите и импортируйте

Выполните команды из корня проекта. Создайте ключ один раз, держите приватную часть вне репозитория и используйте тот же ключ для следующих версий. Открытый `signingPublicKey` в манифесте позволяет проверить подписанный файл при локальном импорте по TOFU.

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

Скрипт компилирует Java с SDK, собирает DEX, добавляет манифест и ассеты и проверяет результат. Для DEX-плагина ожидайте `leaks=0`. Если DEX собирается отдельно, подготовьте каталог с описанной выше структурой и выполните:

```sh
python3 tools/arc-packer.py pack ./stage -o example.arc --private-key "$key_dir/signing.key"
python3 tools/arc-packer.py inspect example.arc
python3 tools/audit-dex.py example.arc --output audit.json
```

В arc откройте **Plugins → Import .arc**, проверьте таргеты и уровень доверия, установите пакет и перезапустите указанный процесс. Для примера откройте системные настройки и проверьте лог. Переключите **Enable probe** в arc, чтобы проверить обновление настроек без перезапуска. Для обновлений понадобится прежний ключ подписи.

## 6. Разместите собственный каталог

Соберите индекс только из пакетов, предназначенных для публикации. Отдельный каталог вывода позволяет проверить содержимое перед переносом в GitHub Pages.

```sh
mkdir -p dist/catalog-input/example/build
cp plugins/example/build/example.arc dist/catalog-input/example/build/
python3 tools/build-repo.py \
  --plugins-dir dist/catalog-input --output-dir dist/example-catalog \
  --repo-id example --repo-name example-org/arc-plugins --pubkey "$key_dir/signing.pub"
touch dist/example-catalog/.nojekyll
```

Скопируйте содержимое `dist/example-catalog/` в корень публикуемой ветки, включая `.nojekyll`. В настройках Pages выберите эту ветку и её корень. Сохраните относительные пути из `repo.json`. В **Plugins → Repositories** добавьте `example-org/arc-plugins` или полный HTTPS-адрес `repo.json`. Для стороннего источника применяется TOFU. Галочка официального каталога привязана к каноническому URL и закреплённому ключу arc.

[Спецификация формата](ARC_SPEC.md) · [README хоста](../README.ru.md) · [Лицензия GPLv3](../LICENSE)
