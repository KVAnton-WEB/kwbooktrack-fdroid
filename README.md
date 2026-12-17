# kwbooktrack — offline book and movie collection tracker

kwbooktrack is an offline Android app for cataloguing a personal collection of books and
movies, keeping a reading log, notes, quotes, reviews and statistics.

No account, no ads, no analytics and no internet permission: all collection data stays on
the device in a local Room database. The interface is available in English and Russian.
Native Tellico import and export make it possible to move a collection between the phone
and the [Tellico](https://tellico-project.org/) desktop catalogue.

## Why kwbooktrack

- **Fully offline:** the app does not request the `INTERNET` permission and does not
  download book or movie metadata.
- **A catalogue, not only a reading counter:** detailed bibliographic fields, purchase
  information, condition, owner flags, covers, tags and arbitrary extra fields.
- **Books and movies together:** one collection manager for a home library and a film
  collection.
- **Tellico compatibility:** import and export native Tellico `.tc` archives; import
  Tellico XML and CSV exports.
- **Portable data:** export and restore a ZIP archive containing CSV data, covers and
  photos.
- **Private by design:** no account, cloud synchronisation, advertising or analytics.

## Who it is for

kwbooktrack is designed for:

- cataloguing a home library, including second-hand and antiquarian books;
- tracking reading progress, reading sessions, notes, quotes and reviews;
- managing a personal movie collection and watch dates;
- moving a collection between Android and Tellico;
- keeping collection data offline on one device.

It is not an e-book reader, an online book database or a cloud synchronisation service.
The ISBN scanner enters the barcode number into a book card; it does not fetch the book's
description or other metadata from the internet.

## На русском

kwbooktrack — офлайн-приложение для Android, которое помогает вести каталог домашней
библиотеки и коллекции фильмов, журнал чтения, заметки, цитаты, рецензии и статистику.

Приложение работает без аккаунта, рекламы, аналитики и разрешения на доступ в интернет.
Данные хранятся локально на устройстве. Поддерживаются импорт и экспорт в родном
формате Tellico (`.tc`), импорт XML и CSV-выгрузок Tellico, а также резервное
копирование и восстановление ZIP-архивом с CSV, обложками и фотографиями.

Интерфейс доступен на русском и английском языках. Сканер ISBN подставляет номер
штрихкода в карточку книги, но не загружает описание книги из интернета. Приложение
не является читалкой электронных книг, онлайн-каталогом или облачным сервисом.

## Features

### Library

- Books: author, original title, subtitle, ISBN, page count, publisher, year, print year,
  print pages, genre, language, original language, translator, series and series number,
  binding, condition, annotation, cover, rating and arbitrary extra fields
- Purchase date, price and place; gift, lent out and sold flags
- Movies: director, cast, country, year, genres, duration, link, watch date, rating,
  comments, cover and tags
- Books: search by title, author, ISBN, series and tags
- Movies: search by title, director, actor and tags
- Filters by reading, lent and watched status and by period; list or grid view
- ISBN barcode scanning with the camera to enter the ISBN in a book card
- Tags for books and movies, shared across the collection

### Reading log

- Reading sessions with the current page, dates and time spent
- Progress in pages and percent, with the number of pages left

### Notes, quotes and reviews

- Notes, quotes and reviews with an optional page reference and attached photos
- One searchable notes list, filtered by type
- Markdown rendering in reviews and notes

### Statistics and calendar

- Pages read, books finished, books bought and money spent per month and year
- Movies watched and time spent watching
- Reading calendar by day, showing book covers or page counts

### Import, export and backup

- ZIP backup and restore with CSV, covers and photos
- Native Tellico format (`.tc`) import and export
- Import of Tellico XML and CSV exports
- Choice of books or movies when exporting a Tellico collection

### Other

- Light and dark theme, or follow the system
- Russian and English interface

## Privacy and data

- No `INTERNET` permission
- No account, advertising or analytics
- Local Room database on the device
- No cloud synchronisation or automatic online metadata lookup
- The app does not upload collection data; it leaves the app only when you explicitly
  export a file, share content, or open a stored link in another app

## Screenshots

| | | |
|---|---|---|
| ![Library grid](fastlane/metadata/android/en-US/images/phoneScreenshots/1.png) | ![Book detail](fastlane/metadata/android/en-US/images/phoneScreenshots/3.png) | ![Notes and quotes](fastlane/metadata/android/en-US/images/phoneScreenshots/4.png) |
| ![Statistics](fastlane/metadata/android/en-US/images/phoneScreenshots/5.png) | ![Reading calendar](fastlane/metadata/android/en-US/images/phoneScreenshots/6.png) | ![Movies](fastlane/metadata/android/en-US/images/phoneScreenshots/7.png) |

The same set is kept in Russian under
`fastlane/metadata/android/ru/images/phoneScreenshots/`. Switch the interface language in
the app: About → Interface language → English.

## Install

- [Download the signed APK from GitHub Releases](https://github.com/KVAnton-WEB/kwbooktrack-fdroid/releases/tag/v0.10.20-fdroid.1)

kwbooktrack is not yet listed in the main F-Droid repository. The submission metadata is
prepared in `fastlane/metadata/android/` and `docs/fdroid/`; the package page will be added
here after F-Droid accepts and builds the app.

The app requires Android 9 or newer (`minSdk 28`). GitHub and RuStore APKs use the
project's upload key. F-Droid builds and signs its APK with the F-Droid key, so an F-Droid
build cannot update a GitHub or RuStore installation in place; reinstall the app to switch
stores. Export a backup before uninstalling if you want to keep your collection.

## Development

Kotlin, Jetpack Compose, Material 3, Hilt, Room, Markwon and Coil.

Debug build:

    ./gradlew assembleDebug

Minified release build with R8 and resource shrinking:

    ./gradlew assembleRelease
    # app/build/outputs/apk/release/app-release.apk (~4 MB instead of ~64)

The local `assembleRelease` output uses the debug signing configuration. The APK published
in GitHub Releases is aligned and re-signed outside Gradle with the project's upload key;
do not use the local output as the published release artifact.

Tests:

    ./gradlew test

## F-Droid publishing

F-Droid builds from the
[kwbooktrack-fdroid](https://github.com/KVAnton-WEB/kwbooktrack-fdroid) mirror. The publishing
steps are in [docs/fdroid.md](docs/fdroid.md), and the ready metadata file for `fdroiddata`
is [docs/fdroid/ru.antonkw.kwbooktrack.yml](docs/fdroid/ru.antonkw.kwbooktrack.yml).

## License

GNU General Public License v3.0 only — see [LICENSE](LICENSE).

## Support the author

- Boosty — <https://boosty.to/kvanton/donate>
- Dalink — <https://dalink.to/ant0nk>

Crypto (tap an address in the app's About screen to copy it):

| Network | Assets | Address |
|---|---|---|
| Bitcoin | BTC | `bc1qr0m6alqjk9zzy29ma0wpz66uas0dyrxy9hdr7a` |
| Ethereum | ETH / USDT / USDC | `0x9a68188c912c70fa4eecb7aaf651c7318047b2a2` |
| Polygon | POL / USDT / USDC | `0x9A68188C912c70Fa4EeCB7AAF651C7318047b2A2` |
| Solana | SOL / USDT / USDC | `ck5YP1JW8hhoMnxdUWPUVnkRNEZWD3EQVJjm33Ec9ma` |
