# README and F-Droid discoverability design

## Intent

Make kwbooktrack easier to find and accurately understand through GitHub, F-Droid and AI-assisted search without keyword stuffing or claims that the app does not support.

## Goals

- Put the platform, purpose, privacy model and unique features in the first README block.
- Add concise Russian text for Russian queries.
- State limitations and data handling explicitly.
- Keep F-Droid descriptions objective and neutral.
- Bring Fastlane changelogs and submission metadata in sync with version `0.9.15-fdroid.2` / `142`.
- Add factual GitHub description and topics.
- Publish a production APK signed with the project upload key under the release tag.

## Non-goals

- No `llms.txt`, hidden keywords, generated landing pages or schema markup.
- No claim of F-Droid availability before its package page exists.
- No F-Droid merge request before the Inclusion Policy development threshold is met.
- No signing secrets or keystores in the repository.
- No change to application permissions or features.

## Constraints

- Every README and metadata claim must match the manifest, build configuration or implementation.
- F-Droid summary remains at most 80 characters; full description at most 4000; changelog at most 500.
- F-Droid descriptions remain objective and do not advertise donations or repeat that the app is free software.
- The repository remains the public F-Droid source mirror and its `main` branch remains the release branch.
- The GitHub APK is signed externally; F-Droid continues to build from source and use its own signature.

## Approach

Use one factual README with a strong English summary, a short Russian summary, explicit use cases and limitations, privacy/data details, installation status, features, screenshots, development and support. Update both Fastlane locales and the ready-to-submit F-Droid files to the current tagged release. Configure GitHub repository metadata separately because it is not stored in the repository. Build the minified release APK, align and sign it externally with the existing upload key, verify its package/version/signature, and publish it with a SHA-256 file in the GitHub Release for the new tag.
