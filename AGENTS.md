# kwbooktrack — правила для агентов

## Распространение изменений в форки/варианты сборки

Репозиторий один; варианты сборки — git-worktree'ы этого же репозитория в
`/home/kvanton/projects/pet`:

| Ветка | Worktree | Remote для пуша |
|---|---|---|
| `appgallery` | `kwbooktrack-appgallery` | `origin` (KWAnton-WEB/kwbooktrack) |
| `fdroid` | `kwbooktrack-fdroid` | `fdroid` (KVAnton-WEB/kwbooktrack-fdroid) |
| `feature/isbn-lookup` | `kwbooktrack-isbn-lookup` | `origin` |
| `rustore` | `kwbooktrack-rustore` | `rustore` (KVAnton-WEB/kwbooktrack-rustore) |

**По просьбе пользователя** («распространи изменения», «мержни в форки» и т.п.)
из текущей ветки `main` делается merge в перечисленные ветки — по одной
команде на ветку, из корня `/home/kvanton/projects/pet/kwbooktrack`:

    git -C /home/kvanton/projects/pet/kwbooktrack-appgallery merge main
    git -C /home/kvanton/projects/pet/kwbooktrack-fdroid   merge main
    git -C /home/kvanton/projects/pet/kwbooktrack-isbn-lookup merge main
    git -C /home/kvanton/projects/pet/kwbooktrack-rustore  merge main

Правила:

- Мержить только по явной просьбе, не проактивно.
- Перед мержем убедиться, что рабочее дерево каждого worktree чистое
  (`git -C <worktree> status --porcelain`).
- При конфликте — разрешить в пользу изменений из `main`, не откатывая их.
- Коммит-сообщение мерджа: `Merge branch 'main' into <ветка>` (как в
  существующей истории), если в ветке нужны собственные правки поверх
  (версия, changelog, метаданные стора) — добавить их отдельным коммитом
  после мержа.
- Коммитить изменения из `main` в варианты можно только если они уже
  закоммичены в `main` (ветка `main` не должна содержать незакоммиченных
  правок).
- Пушить в remote делать только по отдельной просьбе пользователя.

### Версия в ветке-варианте (обязательно после мержа)

`app/build.gradle.kts` в каждой ветке-варианте несёт **свой** `versionName` вида
`<база>-<ключ>.<N>` и свой `versionCode`. Ключи веток:

| Ветка | ключ версии | пример |
|---|---|---|
| `appgallery` | `appgallery` | `0.9.17-appgallery.3` |
| `fdroid` | `fdroid` | `0.9.17-fdroid.1` |
| `feature/isbn-lookup` | `lookup` | `0.9.18-lookup.10` |
| `rustore` | `rustore` | `0.9.17-rustore.1` |

Правила:

- Ключ ветки сохраняется: `versionName` в варианте всегда заканчивается
  на `-<ключ>.<N>` с тем же ключом, что и до мержа.
- Базовая часть (до `-`) равна версии из `main` или выше неё; номер `N`
  увеличивается на 1 относительно значения в ветке (если база выросла,
  `N` можно начать с 1).
- `versionCode` в варианте строго больше `versionCode` из `main` и больше
  предыдущего `versionCode` в этой ветке (Android/F-Droid/RuStore считают
  одинаковые коды разными сборками).
- Правка версии — отдельным коммитом после мержа, в `app/build.gradle.kts`
  (хук `hooks/pre-commit` требует, чтобы в коммите изменились и `versionName`,
  и `versionCode`).
- Перед коммитом сверяться с `main`:

      git -C /home/kvanton/projects/pet/kwbooktrack show main:app/build.gradle.kts | grep -E 'versionName|versionCode'

- Коммит с бампом версии: `<versionName>: <краткое описание>` (как в истории
  веток).

## Релиз новой версии приложения («обнови приложение»)

По команде пользователя («обнови приложение», «выложи новую версию») делай
релиз целиком, без переспрашиваний: билд → публикация в GitHub Releases →
обновление сайта → деплой.

### Что где лежит

| Артефакт | Откуда | Куда попадает |
|---|---|---|
| Обычная сборка (без updater) | worktree `kwbooktrack-fdroid`, ветка `fdroid` | GitHub Releases в `KVAnton-WEB/kwbooktrack-fdroid` |
| Расширенная сборка (с проверкой обновлений) | worktree `kwbooktrack-isbn-lookup`, ветка `feature/isbn-lookup` | `assets/apk/` сайта → `latest.json` |

Подпись у обеих одна — upload-ключ проекта, чтобы расширенная сборка ставилась
поверх магазинной: `/home/kvanton/keystores/kwbooktrack-upload.keystore`, alias
`kwbooktrack`, пароль в `/home/kvanton/keystores/README-PASSWORD.txt`.
Сертификат этого ключа: SHA-256 `81:53:7C:D4:FE:85:D3:EB:A5:52:A6:21:0C:E5:64:A1:74:BA:D3:1C:7B:E9:80:EB:16:88:1C:B3:38:99:D9:EE`.
Ключ в репозиторий не класть.

### Шаг 1. Версии и сборка

В каждой ветке-варианте свой `versionName`/`<ключ>.<N>` и свой `versionCode`
(см. раздел выше про версию). Сначала смержить `main` в нужные ветки, потом
поднять версию отдельным коммитом в `app/build.gradle.kts`.

Обычная сборка (ветка `fdroid`) — для F-Droid и GitHub:

    cd /home/kvanton/projects/pet/kwbooktrack-fdroid
    ./gradlew assembleRelease
    # app/build/outputs/apk/release/app-release.apk

Расширенная сборка (ветка `feature/isbn-lookup`) — с проверкой обновлений,
флаг `updater` включает карточку «Обновления», `INTERNET` и
`REQUEST_INSTALL_PACKAGES`:

    cd /home/kvanton/projects/pet/kwbooktrack-isbn-lookup
    ./gradlew assembleRelease -Pupdater=true
    # app/build/outputs/apk/release/app-release.apk

Без флага `updater` эти разрешения в APK не попадают — так собирается версия
для F-Droid.

### Шаг 2. Подпись (только для GitHub Releases)

В ветке `fdroid` локальная сборка подписана debug-ключом, а публиковать надо
под upload-ключом: выровнять и подписать APK отдельно.

    BT=$HOME/Android/Sdk/build-tools/35.0.0
    KS=/home/kvanton/keystores/kwbooktrack-upload.keystore
    PASS=$(sed 's/^PASSWORD=//' /home/kvanton/keystores/README-PASSWORD.txt)
    cd /home/kvanton/projects/pet/kwbooktrack-fdroid
    $BT/zipalign -p -f 4 app/build/outputs/apk/release/app-release.apk /tmp/kwbooktrack-aligned.apk
    $BT/apksigner sign --ks "$KS" --ks-key-alias kwbooktrack \
      --ks-pass pass:"$PASS" --key-pass pass:"$PASS" \
      --out /tmp/kwbooktrack-<versionName>.apk /tmp/kwbooktrack-aligned.apk

Расширенную сборку из `kwbooktrack-isbn-lookup` подписывать не нужно: там в
`local.properties` уже прописан upload-ключ, и Gradle подписывает сам.

### Шаг 3. Проверка артефакта

    $BT/apksigner verify --print-certs /tmp/kwbooktrack-<versionName>.apk
    # сертификат должен совпасть с ключом проекта (SHA-256 выше)
    $BT/aapt dump badging /tmp/kwbooktrack-<versionName>.apk | head -2
    # versionCode/versionName — как в app/build.gradle.kts, minSdk 28
    $BT/zipalign -c -v 4 /tmp/kwbooktrack-<versionName>.apk
    sha256sum /tmp/kwbooktrack-<versionName>.apk > /tmp/kwbooktrack-<versionName>.apk.sha256

Для обычной сборки лишних разрешений быть не должно — `aapt dump permissions`
показывает только `CAMERA`; `INTERNET` и `REQUEST_INSTALL_PACKAGES` бывают
только у расширенной сборки (с флагом `updater`).

### Шаг 4. Публикация в GitHub Releases

Перед публикацией — метаданные релиза в ветке `fdroid` (иначе F-Droid и
страница релиза покажут старую версию):

- `fastlane/metadata/android/{ru,en-US}/changelogs/<versionCode>.txt` — текст
  новой версии (имя файла — код сборки);
- `docs/fdroid/ru.antonkw.kwbooktrack.yml` и
  `docs/fdroid/submit/ru.antonkw.kwbooktrack.yml` — `versionName`,
  `versionCode`, `commit` (SHA коммита с тегом), `CurrentVersion`,
  `CurrentVersionCode`;
- `README.md` — ссылка на релиз в разделе Install.

Тег `v<versionName>` ставится на коммит релиза в ветке `fdroid`, релиз
создаётся в `KVAnton-WEB/kwbooktrack-fdroid` (remote `fdroid`):

    cd /home/kvanton/projects/pet/kwbooktrack-fdroid
    git tag -a v<versionName> -m "kwbooktrack <versionName>"
    git push fdroid fdroid:main v<versionName>
    gh release create v<versionName> --repo KVAnton-WEB/kwbooktrack-fdroid \
      --title "kwbooktrack <versionName>" --notes-file <файл с описанием> \
      /tmp/kwbooktrack-<versionName>.apk /tmp/kwbooktrack-<versionName>.apk.sha256

Пушить ветку `fdroid` в remote `fdroid` можно только по отдельной просьбе
пользователя; в рамках команды «обнови приложение» пушатся тег и создаётся
релиз.

К релизу прикладываются и `.apk`, и `.apk.sha256` (как в предыдущих). В
заметках релиза — что изменилось и предупреждение, что F-Droid-сборка не
ставится поверх этой (у неё другой ключ).

После публикации проверь, что asset на месте:

    gh release view v<versionName> --repo KVAnton-WEB/kwbooktrack-fdroid --json assets

### Шаг 5. Обновить сайт

Сайт — worktree `/home/kvanton/projects/pet/kwbooktrack-web`.

1. Скопировать расширенный APK в `assets/apk/` под именем
   `kwbooktrack-<versionName>.apk` и удалить старый файл оттуда (старый
   `public/downloads/` чистится сборкой).

2. Поправить `src/data.js`:

   - `GITHUB_APK` (в начале файла) — ссылка на APK нового релиза: тег и имя
     файла меняются на новые;
   - `site.version` — новая версия обычной сборки;
   - `pages.extended.apk.file`, `pages.extended.apk.version`,
     `pages.extended.apk.size` — имя файла, версия и размер расширенного APK;
   - `extended.version`, `extended.apk.file`, `extended.apk.size` — то же самое
     в разделе «Расширенная версия» (эти поля дублируют `pages.extended.apk`);
   - `changelog.extended.version` и `changelog.extended.code` — новая версия и
     `versionCode` (по нему приложение узнаёт о сборке, значение должно
     совпадать с APK — проверяет `npm run check:apk`);
   - `changelog.extended.date` и `changelog.extended.notes` — дата и тексты
     новой версии;
   - `changelog.releases` — новая запись о версии (в начало списка: порядок
     от свежих к старым);
   - `downloads` — в `meta` плитки APK новая версия и размер;
   - `faq` — ответ про текущую версию (`Текущая версия …`), если версия
     обычной сборки изменилась.

3. То же самое в `src/data.en.js` (английские тексты версии, заметки новой
   версии, размер APK в мегабайтах — там `4.6 MB`).

4. Собрать и проверить:

       cd /home/kvanton/projects/pet/kwbooktrack-web
       npm test          # тесты сайта
       npm run check:apk # подписи APK: расширенная должна ставиться поверх магазинной
       npm run build:prod

### Шаг 6. Деплой сайта

    cd /home/kvanton/projects/pet/kwbooktrack-web
    KWBT_HOST=admin@kw.vps.webdock.cloud \
    KWBT_REMOTE=/var/www/html \
    KWBT_SSH_OPTS="-i ~/.ssh/id_rsa_def" \
    KWBT_SUDO=1 \
    KWBT_SUDO_PASSWORD="$(cat ~/.secrets/webdock-sudo)" \
    ./scripts/deploy.sh

Проверка после деплоя:

    for u in / /en/ /latest.json /downloads/kwbooktrack-<versionName>.apk /privacy; do
      printf '%-14s %s\n' "$u" "$(curl -s -o /dev/null -w '%{http_code}' https://kwbooktrack.me$u)"
    done

`latest.json` содержит `versionCode`, `sha256` и `size` новой сборки — сверь
их с фактическим файлом в `assets/apk/`.

### Правила

- Пушить в remote (`fdroid`, `origin`) — только по отдельной просьбе
  пользователя; в рамках команды «обнови приложение» пуш тега и релиз
  делаются, остальное — нет.
- Тексты заметок брать дословно из
  `fastlane/metadata/android/ru/changelogs/<versionCode>.txt` в репозитории
  приложения (в `feature/isbn-lookup` — свой файл с кодом сборки).
- Не собирать прод на сервере: сборка идёт локально, на сервер едет статика.