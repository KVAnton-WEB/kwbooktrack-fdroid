<!--
MR title: New app: kwbooktrack
Source: KVAnton.WEB1/fdroiddata, branch ru.antonkw.kwbooktrack -> fdroid/fdroiddata master

Open no earlier than 2026-12-29: Inclusion Policy Quality point 6 requires at least
3 months of active development; the project started 2026-09-29.

Before opening:
1. If a newer release exists, update metadata/ru.antonkw.kwbooktrack.yml in the fork
   (keep only the latest version, full commit hash) and sync docs/fdroid/submit/.
2. Push the branch, wait for a green pipeline and check the Reports tab.
3. Paste everything below this comment as the MR description.
-->

## Abstract for new app inclusion

**kwbooktrack** is an offline manager for a personal book and movie collection: a home library catalogue, reading log, notes and statistics. No account, no ads, no analytics, no INTERNET permission — everything stays in a local Room database on the device. GPL-3.0-only, Russian and English interface, light/dark theme.

What it does and how it is used:

- **Collection catalogue.** Books with library-grade fields: author, original title, subtitle, ISBN, page count, publisher, year, print year, genre, language and original language, translator, series, binding, condition, annotation, plus owner flags (gift, lent out, sold) and purchase date/price/place. Movies with director, cast, country, year, genres, duration. Covers from gallery or camera, ratings, tags, arbitrary extra fields. ISBN barcode scanning enters the ISBN in a book card without online metadata lookup. Books are searchable by title/author/ISBN/series/tags and movies by title/director/actor/tags, with status and period filters, grid or list view.
- **Reading log.** Sessions with current page, dates and time spent; progress in pages and percent.
- **Notes, quotes and reviews** with optional page reference and attached photos, Markdown rendering, one searchable list.
- **Statistics and calendar.** Pages read, books finished, books bought and money spent per month/year; movies watched and time spent; reading calendar by day.
- **Tellico compatibility.** Import and export in the native Tellico format (`.tc`) in both directions, plus `tellico.xml` and Tellico CSV import — move a collection between the phone and the [Tellico](https://tellico-project.org/) desktop catalogue.
- **Backups.** ZIP export/restore with CSV, covers and photos.

Screenshots (all 8 in the [upstream fastlane folder](https://github.com/KVAnton-WEB/kwbooktrack-fdroid/tree/main/fastlane/metadata/android/en-US/images/phoneScreenshots)):

![Screenshot 1](https://raw.githubusercontent.com/KVAnton-WEB/kwbooktrack-fdroid/main/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png)
![Screenshot 2](https://raw.githubusercontent.com/KVAnton-WEB/kwbooktrack-fdroid/main/fastlane/metadata/android/en-US/images/phoneScreenshots/2.png)
![Screenshot 3](https://raw.githubusercontent.com/KVAnton-WEB/kwbooktrack-fdroid/main/fastlane/metadata/android/en-US/images/phoneScreenshots/3.png)
![Screenshot 4](https://raw.githubusercontent.com/KVAnton-WEB/kwbooktrack-fdroid/main/fastlane/metadata/android/en-US/images/phoneScreenshots/4.png)

**Why I wrote this app.** I keep my home library (600+ books, including second-hand and antiquarian editions) and my movie collection (100+) in Tellico on the desktop, and I wanted the same catalogue on my phone — fully offline, with the data moving back and forth without loss. I use the app daily. The book trackers already in F-Droid ([Openreads](https://f-droid.org/en/packages/software.mdev.bookstracker/), [Badreads](https://f-droid.org/en/packages/com.timenotclocks.bookcase/)) focus on reading progress. kwbooktrack focuses on cataloguing a physical collection and moving it to and from Tellico.

**Unique value over similar apps in F-Droid:**

- Native Tellico `.tc` import/export bridges the phone catalogue with the Tellico desktop catalogue.
- Books **and movies** in one collection manager.
- Bibliographic and owner fields (original title, translator, print year, binding, condition, gift/lent/sold, purchase info) aimed at cataloguing a home library, not just logging what was read.
- Fully offline by design: the app has no INTERNET permission at all, while existing trackers rely on online lookup (e.g. Open Library in Openreads).

Build note: the upstream development repository is private, so `SourceCode`/`IssueTracker`/`Changelog` point at the public mirror `kwbooktrack-fdroid`, which contains the full history and release tags; details are in `MaintainerNotes`. The current build metadata targets `ru.antonkw.kwbooktrack:142` from `8d994aef3fa89844374c63a2655e381f76884811`. Run `fdroid lint` and `fdroid build --test` against this version before opening the merge request; the earlier successful check for version 115 is not evidence for version 142. A developer-signed APK is published in the GitHub release, but it is not yet registered as a reproducible-build binary.

This resubmits !58024, which was closed because the description did not follow the MR template and the 3-month development threshold had not been reached yet. This draft follows the template and must be opened after the threshold is met (development started 2026-09-29, regular releases since then — see the changelog).

## Checklist

### Policy

* [ ] The app complies with the [inclusion policy](https://f-droid.org/docs/Inclusion_Policy). _Pay special attention to Quality point 6._ — Actively developed since 2026-09-29 with regular releases; open this MR only after 2026-12-29, when the 3-month threshold of Quality point 6 is met, unless a documented exception applies. No tracking, ads or analytics; no INTERNET permission. The `Donate` and `Bitcoin` links in the metadata are my own.
* [x] The original app author has been notified (and does not oppose the inclusion). — I am the original author.
* [x] The upstream app source code repo contains the app metadata in a [Fastlane](https://gitlab.com/snippets/1895688) or [Triple-T](https://gitlab.com/snippets/1901490) folder structure. — [`fastlane/metadata/android/{en-US,ru}`](https://github.com/KVAnton-WEB/kwbooktrack-fdroid/tree/main/fastlane/metadata/android) in the source repo: title, summary, full description, icon, 8 phone screenshots per locale and per-versionCode changelogs (including 142). `en-US` is included.

### Docs

* [x] Please read [the guide](https://gitlab.com/fdroid/fdroiddata/-/blob/master/CONTRIBUTING.md) first if this is your first contribution.
* [x] Please make sure your metadata follows the best practice in [our templates](https://gitlab.com/fdroid/fdroiddata/tree/master/templates).
* [ ] Please read the [Build Metadata Reference](https://f-droid.org/docs/Build_Metadata_Reference/) and make sure your metadata is valid. — Run `fdroid lint` against the current metadata in a real `fdroiddata` clone before opening the MR.
* [x] Please read the [Quick Start Guide](https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/).

### Merge Request Setup

* [x] The title of this merge request should follow "New app: app name" format. — "New app: kwbooktrack".
* [x] Please make sure your fdroiddata fork is public and your branch is not protected.
* [x] Please read [our Git guide](https://gitlab.com/fdroid/wiki/-/wikis/Tips-for-fdroiddata-contributors/Git-Usage) if you don't know how to rebase your branch. Don't rebase your branch if there is no conflict.
* [x] All related [fdroiddata](https://gitlab.com/fdroid/fdroiddata/issues) and [RFP issues](https://gitlab.com/fdroid/rfp/issues) have been referenced in this merge request — there is no RFP issue for this app; the previous MR !58024 is referenced above.
* [x] Please only submit one app in one MR.

### Metadata

* [x] Metadata must be put in `metadata/<applicationId>.yml`. — `metadata/ru.antonkw.kwbooktrack.yml`, the only file in this MR.
* [x] Metadata must be a valid YAML file.
* [x] Metadata must use LF as line ending.
* [x] Don't add summary/description/changelog/images or anything that should be provided in upstream repo. — all of that lives in the upstream fastlane folder; the Changes tab contains only the metadata file.
* [x] Releases are tagged and auto update is enabled unless there is a special reason. — tag `v0.9.15-fdroid.2`, `AutoUpdateMode: Version`, `UpdateCheckMode: Tags ^v[0-9.]+(-fdroid(\.[0-9]+)?)?$`.
* [x] There is an issue tracker and contact info of the author so that we can report bugs and contact the author. — `IssueTracker` and `AuthorEmail` are set.
* [x] An AuthorName must be added. It doesn't need to be the real name.
* [x] External repos are added as git submodules instead of srclibs. — no external repos/srclibs are used.
* [ ] Enable [Reproducible Builds](https://f-droid.org/docs/Reproducible_Builds). — Not enabled yet. A developer-signed APK for this commit is published in the GitHub release and uses the project upload key. Add `Binaries` and `AllowedAPKSigningKeys` only after `fdroid build` confirms that the F-Droid build reproduces it. Until then, F-Droid signs its own APK and it cannot update a GitHub or RuStore installation in place.
* [x] Setup abi split if the APK is large and the splitted ones can be much smaller. — the APK is ~4 MB (R8 + resource shrinking), no split needed.
* [x] Only the latest versions should be kept in the metadata before it's merged. — a single build: 0.9.15-fdroid.2 / 142.
* [x] Don't add any disabled versions in the metadata.
* [x] The `commit` field should be the full hash. Please don't use tag or branch in commit. — `8d994aef3fa89844374c63a2655e381f76884811`.

### Pipeline

* [ ] All pipelines should pass. — Push the updated metadata to the fork and verify the new pipeline for version 142 before opening the merge request. The earlier pipeline for version 115 is stale.
* [ ] All warnings and errors in the Reports tab should be fixed or explained. — Check the report produced for version 142 after pushing the updated branch.
* [ ] F-Droid CI runners are under GitLab's FOSS program, so there's no need for you to pay for any CI time. If Gitlab starts asking for phone numbers or credit cards don't submit anything, just leave a note in the MR so we know we need to trigger the CI. — Confirm this when running the pipeline for version 142.

---------------------

/label ~"New App"
