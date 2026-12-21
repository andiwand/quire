# AGENTS.md

Orientation for agents: what this is, the rules, the layout and the conventions. The plan is in
[`PLAN.md`](PLAN.md), the user documentation in [`README.md`](README.md).

## What this is

Quire is an open-source document scanner for phones; the app is called **Open Scanner**. The
camera finds a page, straightens and cleans it up; several pages become one PDF with the text in
it (OCR on the phone), named by date and what it says. It saves on the phone or to any WebDAV
folder (Nextcloud, a NAS, Allod). MIT licence.

Quire is a project of its own. [Allod](https://github.com/andiwand/allod) is one place to save
to, never a requirement: Quire speaks plain WebDAV, and Allod's WebDAV (`/dav/`, an app
password) is one preset of it.

## Rules

- **Standalone.** No account, no server of ours, no telemetry, works offline. A scan leaves the
  phone only for the place the user chose.
- **Files are the truth.** The result is a plain PDF (the page images with an invisible text
  layer). Pages being worked on live in the app's own storage until they are saved; there is no
  library or database the user depends on.
- **On the phone.** Page detection, clean-up and OCR run on the device. Models and libraries are
  openly licensed where we have the choice (see Open questions in PLAN.md for Android).
- **Native on each platform.** Swift and SwiftUI on iOS (VisionKit, Vision, PDFKit), Kotlin and
  Compose on Android. The apps share no code; behaviour both must share (file names, the PDF,
  WebDAV targets) is written down in `spec/` once it is decided, one Markdown file per topic.
- **Out of scope:** a document manager (that is Allod, Paperless, a folder), cloud OCR, our own
  sync.

## Layout

| Path | What |
|---|---|
| `ios/` | The iOS app: an XcodeGen project (`project.yml`), the app in `Quire/`, tests in `QuireTests/`. `xcodegen generate` writes `Quire.xcodeproj` (not committed). |
| `android/` | The Android app: one Gradle project, the module `app/` (package `at.stefl.quire`). Versions in `gradle/libs.versions.toml`. |
| `spec/` | Behaviour both apps share, once decided (planned). |
| `.github/workflows/` | One workflow per platform, with path filters. |

## Development

- **iOS:** Xcode and XcodeGen (`brew install xcodegen`). `cd ios && xcodegen generate`, then
  build and test for a simulator:
  `xcodebuild -project Quire.xcodeproj -scheme Quire -destination 'platform=iOS Simulator,name=iPhone 17' CODE_SIGNING_ALLOWED=NO test`.
- **Android:** the JDK of Android Studio
  (`JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`) and `ANDROID_HOME`.
  `cd android && ./gradlew assembleDebug testDebugUnitTest lintDebug spotlessCheck`;
  `./gradlew spotlessApply` formats (ktfmt, Kotlin style). Install and test on an emulator only
  (`ANDROID_SERIAL`), because a phone can be connected.
- Tests build their own fixtures (pages drawn in the test); never commit real scans or personal
  documents.

## Conventions

- Remote: `git@github.com:andiwand/quire.git` (`origin`). Push only when asked.
- Keep PLAN.md current: move decisions out of "Open questions" when they are made.
- Commit messages follow Conventional Commits with the platform as scope: `feat(ios): …`,
  `fix(android): …`, `docs: …`, `ci: …`.
- A change a user notices gets a line under `## Unreleased` in `CHANGELOG.md`, in the same commit.
- Bundle and application ID: `at.stefl.quire`. The name on the phone: Open Scanner.

## Releasing

Not set up yet (see PLAN.md). Each platform will get its own version and tag
(`ios-vX.Y.Z`, `android-vX.Y.Z`).
