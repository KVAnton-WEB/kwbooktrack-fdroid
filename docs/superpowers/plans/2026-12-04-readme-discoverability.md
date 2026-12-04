# README and F-Droid Discoverability Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the public project description accurate, discoverable and ready for the current F-Droid release.

**Architecture:** Documentation-only change. README explains the product and constraints; Fastlane files describe the app inside F-Droid; `docs/fdroid` contains the current submission package; GitHub metadata is configured through `gh`.

**Tech Stack:** Markdown, Fastlane text metadata, YAML, GitHub CLI.

**Spec:** `docs/superpowers/specs/2026-12-04-readme-discoverability-design.md`

## Global Constraints

- Do not claim F-Droid availability while its package page does not exist.
- Do not add unsupported features, hidden text, AI-specific files or keyword lists to README.
- Keep F-Droid summary within 80 characters, full description within 4000 characters and changelog within 500 characters.
- Keep F-Droid descriptions objective; donations remain in build metadata, not descriptions.
- Target release is `0.9.15-fdroid.2`, version code `142`, commit `8d994aef3fa89844374c63a2655e381f76884811`.
- Keep signing secrets and keystores outside the repository.
- Publish the release tag, branch and GitHub Release only after tests, build, signature and checksum verification pass.
- Do not register the GitHub APK as an F-Droid reproducible-build binary until `fdroid build` proves reproducibility.

## Review Focus

- A Russian user must understand the app without reading the English feature list.
- A user must not mistake the app for an e-book reader, cloud service or online catalogue.
- F-Droid must receive a changelog matching version code `142`.
- Submission metadata must not retain stale version `115` or commit `462c40d`.
- GitHub metadata must describe real capabilities only.

---

### Task 1: Rewrite public README

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: verified manifest, `minSdk`, feature implementation and current release state.
- Produces: factual English/Russian project description and install status.

- [x] **Step 1: Replace the README introduction**

Add an English title and summary covering Android, physical books and movies, offline storage, no account/ads/analytics/Internet permission, languages and Tellico.

- [x] **Step 2: Add audience, limitations and privacy sections**

State supported use cases, unsupported cloud/online/e-book functionality, local storage and export formats without implying online ISBN lookup.

- [x] **Step 3: Add a concise Russian summary**

Describe the same product and privacy facts in natural Russian without duplicating the complete English README.

- [x] **Step 4: Reorganise existing content**

Keep features, screenshots, development, F-Droid publishing, license and support; move installation status before development and donations last.

- [x] **Step 5: Verify README claims and links**

Run: `git diff --check && rg -n "INTERNET|minSdk|Tellico|0\\.9\\.15|142" README.md app/src/main/AndroidManifest.xml app/build.gradle.kts`
Expected: no whitespace errors; all referenced facts match the source files.

### Task 2: Update F-Droid listing metadata

**Files:**
- Modify: `fastlane/metadata/android/en-US/full_description.txt`
- Modify: `fastlane/metadata/android/ru/full_description.txt`
- Create: `fastlane/metadata/android/en-US/changelogs/142.txt`
- Create: `fastlane/metadata/android/ru/changelogs/142.txt`

**Interfaces:**
- Consumes: changes between tags `v0.9.5-fdroid.2` and the new `v0.9.15-fdroid.2` release tag.
- Produces: objective listing copy and changelogs required for version code `142`.

- [x] **Step 1: Remove promotional closing text from full descriptions**

Keep licensing and donation details in repository/build metadata; do not claim F-Droid publication.

- [x] **Step 2: Align descriptions with supported search and import behaviour**

Mention title/author/ISBN/director/actor/tag search and accurate import/export formats; avoid implying network metadata lookup.

- [x] **Step 3: Add version 142 changelogs**

Summarise quick book actions, copyable fields, lent filter, import progress, compact movie details, calendar/layout fixes and Android 9 minimum in each locale for version code `142`.

- [x] **Step 4: Verify F-Droid text limits**

Run a shell check that reads all summary, description and version 142 changelog files and prints character counts.
Expected: summaries `<= 80`, descriptions `<= 4000`, changelogs `<= 500`, no empty files.

### Task 3: Refresh F-Droid submission package

**Files:**
- Modify: `docs/fdroid/ru.antonkw.kwbooktrack.yml`
- Modify: `docs/fdroid/submit/ru.antonkw.kwbooktrack.yml`
- Modify: `docs/fdroid/submit/MR.md`
- Modify: `docs/fdroid.md`

**Interfaces:**
- Consumes: tag `v0.9.15-fdroid.2`, its release commit and version code `142`.
- Produces: current metadata and MR text with no stale release values.

- [x] **Step 1: Update both YAML files**

Set version, version code, full commit and current-version fields to the tagged release; preserve build configuration and maintainer notes.

- [x] **Step 2: Update submission and publishing docs**

Replace version 115 references, pipeline/build verification claims and stale feature details with the current release facts.

- [x] **Step 3: Verify release consistency**

Run: `git rev-parse 'v0.9.15-fdroid.2^{commit}' && rg -n "0\\.9\\.(5|15)|versionCode: (115|141|142)|462c40|7e6cdf|8d994ae" docs/fdroid docs/fdroid.md`
Expected: commit resolves to the new release commit; only current release values remain except explicit historical context.

### Task 4: Configure and verify GitHub metadata

**Files:**
- Remote: `KVAnton-WEB/kwbooktrack-fdroid` repository description and topics.

**Interfaces:**
- Consumes: factual README capabilities.
- Produces: GitHub description and topics searchable by repository search and web crawlers.

- [x] **Step 1: Set repository description and topics**

Use `gh repo edit` with one factual description and lowercase topics limited to real project attributes.

- [x] **Step 2: Verify remote metadata**

Run: `gh repo view KVAnton-WEB/kwbooktrack-fdroid --json description,repositoryTopics,url`
Expected: non-empty description and the configured topics.

- [x] **Step 3: Run final local verification**

Run: `git diff --check && git status --short && git diff --stat`
Expected: no whitespace errors; only intended documentation/metadata files are modified or created.

### Task 5: Publish the signed production APK

**Files:**
- Modify: `app/build.gradle.kts`
- Modify: `README.md`
- Create: `fastlane/metadata/android/en-US/changelogs/142.txt`
- Create: `fastlane/metadata/android/ru/changelogs/142.txt`
- Remote: GitHub release `v0.9.15-fdroid.2`

**Interfaces:**
- Consumes: upload keystore outside the repository, release commit and minified APK.
- Produces: developer-signed APK and SHA-256 asset attached to the release tag.

- [x] **Step 1: Bump the release version**

Set `versionName` to `0.9.15-fdroid.2` and `versionCode` to `142`, with matching Fastlane changelogs.

- [x] **Step 2: Verify source and build**

Run: `./gradlew test assembleDebug` and `./gradlew assembleRelease`.
Expected: both commands succeed.

- [x] **Step 3: Sign externally**

Align the release APK, sign it with alias `kwbooktrack` from the external upload keystore, and do not add the keystore or passwords to the repository.

- [x] **Step 4: Verify the artifact**

Run `apksigner verify --verbose --print-certs`, `aapt dump badging` and `sha256sum -c`.
Expected: one signer with the project certificate, version `142`, `minSdk 28`, no `INTERNET` permission and a matching checksum.

- [x] **Step 5: Publish and re-download**

Push the release commit and tag, create the GitHub Release, download its assets and repeat signature/checksum verification.
Expected: the downloaded APK matches the published SHA-256 and certificate.
