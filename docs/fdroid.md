# Публикация в F-Droid

F-Droid собирает приложение из публичного репозитория
[KVAnton-WEB/kwbooktrack-fdroid](https://github.com/KVAnton-WEB/kwbooktrack-fdroid). В нём
ветка `main` является релизной веткой F-Droid, а теги `v*-fdroid*` ставятся только на
ней. Основной репозиторий `kwbooktrack` используется для разработки и не является
источником сборки F-Droid.

Отдельный репозиторий нужен потому, что `fdroidserver` клонирует ветку по умолчанию, а
основной репозиторий может содержать более новую версию без суффикса `-fdroid`.

Официальные документы:

- [Inclusion Policy](https://f-droid.org/en/docs/Inclusion_Policy/)
- [Quick Start Guide](https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/)
- [описания, графика и скриншоты](https://f-droid.org/en/docs/All_About_Descriptions_Graphics_and_Screenshots/)
- [Build Metadata Reference](https://f-droid.org/en/docs/Build_Metadata_Reference/)
- [Repository Style Guide](https://f-droid.org/en/docs/Repository_Style_Guide/)

## Текущее состояние

- `LICENSE` — GNU GPL v3.
- `fastlane/metadata/android/{en-US,ru}` — название, краткое и полное описания,
  changelog для текущего `versionCode`, иконка в `en-US` и по 8 скриншотов на язык.
- Текущий тег — `v0.9.17-fdroid.1`.
- Текущая версия — `0.9.17-fdroid.1`, `versionCode 143`.
- Коммит тега — `921c3254109a50246560641dc825cd25361ea84b`.
- `docs/fdroid/ru.antonkw.kwbooktrack.yml` — актуальные build-метаданные для
  `fdroiddata`.
- Подписанный APK опубликован в
  [GitHub Release](https://github.com/KVAnton-WEB/kwbooktrack-fdroid/releases/tag/v0.9.17-fdroid.1).
  Он подписан upload-ключом проекта; F-Droid использует собственный ключ.
- Приложение ещё не опубликовано в основном репозитории F-Droid.

## Перед отправкой

1. Скопировать актуальные метаданные в форк `fdroiddata`:

       cp docs/fdroid/ru.antonkw.kwbooktrack.yml \
          /path/to/fdroiddata/metadata/ru.antonkw.kwbooktrack.yml

2. В форке создать или обновить ветку `ru.antonkw.kwbooktrack`:

       cd /path/to/fdroiddata
       git checkout -b ru.antonkw.kwbooktrack
       git add metadata/ru.antonkw.kwbooktrack.yml
       git commit -m "New app: kwbooktrack"

3. Проверить метаданные и сборку:

       fdroid readmeta
       fdroid lint ru.antonkw.kwbooktrack
       fdroid build ru.antonkw.kwbooktrack

4. Запушить ветку в публичный форк и дождаться зелёного CI. Проверить отчёт вкладки
   Reports, а не только итоговый статус pipeline.

5. Открыть Merge Request в
   <https://gitlab.com/fdroid/fdroiddata/-/merge_requests/new> из ветки
   `ru.antonkw.kwbooktrack` в `master`. Текст заявки подготовлен в
   `docs/fdroid/submit/MR.md`.

6. Отвечать ревьюерам и оперативно исправлять замечания. После merge приложение обычно
   появляется в основном репозитории через 24–48 часов.

Правило Inclusion Policy требует не менее трёх месяцев публичной активной разработки.
Проект стартовал 2026-09-29, поэтому MR следует открывать не раньше 2026-12-29, если
нет подтверждённых пользователей, позволяющих применить исключение.

## Что проверить перед открытием MR

- В `metadata/ru.antonkw.kwbooktrack.yml` указан полный SHA коммита, а не тег.
- `versionName`, `versionCode`, `CurrentVersion` и `CurrentVersionCode` совпадают с
  `app/build.gradle.kts`.
- Для текущего `versionCode` существуют changelog-файлы в `fastlane`.
- Ветка форка `fdroiddata` содержит актуальный YAML и не защищена от push.
- Pipeline зелёный, а предупреждения во вкладке Reports исправлены или объяснены.
- Donation-ссылки принадлежат автору проекта.
- В описании приложения нет рекламы, пожертвований и неподтверждённых возможностей.

## Обновления после первой публикации

Релиз публикуется в два шага: версия с суффиксом `-fdroid` и тег отправляются в
`kwbooktrack-fdroid`, затем при необходимости версия без суффикса — в основной
репозиторий.

    git checkout fdroid
    # Увеличить versionCode и versionName, добавить changelog текущего versionCode.
    git commit -am "v<version>-fdroid — <изменения>"
    git tag -a v<version>-fdroid
    git push fdroid HEAD:refs/heads/main
    git push fdroid refs/tags/v<version>-fdroid

`AutoUpdateMode: Version` и `UpdateCheckMode: Tags` позволяют F-Droid обнаруживать новый
тег автоматически. Для каждого нового `versionCode` нужен файл
`fastlane/metadata/android/<locale>/changelogs/<versionCode>.txt`.

## Особенности сборки

- **`subdir: app` обязателен.** `fdroidserver` запускает Gradle в `subdir` и ищет APK
  относительно него.
- **`prebuild` удаляет `jvmToolchain`.** Образ F-Droid использует JDK 21, а проект
  запрашивает toolchain, которого в образе нет.
- **Лицензия — `GPL-3.0-only`.** Для `GPL-3.0-or-later` нужно изменить лицензию и
  заголовки исходников.
- **Собственная подпись не используется.** `fdroidserver` удаляет блок
  `signingConfigs`, собирает unsigned APK и подписывает его ключом F-Droid.
- **Скриншоты** имеют размер 1084×2412 (9:20).
- **Сетевой доступ отсутствует.** В манифесте нет `INTERNET`; данные хранятся локально
  в Room.
