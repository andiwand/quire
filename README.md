<h1 align="center">Quire</h1>

<p align="center"><b>Open Scanner: paper to searchable PDFs, on your phone, saved where you choose.</b></p>

---

Quire is an open-source document scanner for iPhone and Android. Point the camera at a page: it
is found, straightened and cleaned up; several pages become one PDF with the text in it, read on
the phone. Save it on the phone or to any WebDAV folder (Nextcloud, ownCloud, a NAS).

- **No account, no cloud, no ads, no tracking.** Everything happens on the phone; a scan leaves
  it only for the place you save it to.
- **Plain PDFs.** Readable anywhere, with the text in them so they can be searched.
- **Works offline.** Saving to a server waits until the server is reachable.

Website: [andiwand.github.io/quire](https://andiwand.github.io/quire/). Quire is early: nothing is
released yet. What comes next: [PLAN.md](PLAN.md). What changed:
[CHANGELOG.md](CHANGELOG.md).

## Build

- **iOS:** Xcode and XcodeGen (`brew install xcodegen`), then `cd ios && xcodegen generate` and
  open `Quire.xcodeproj`.
- **Android:** a JDK 17 or later (Android Studio's) and the Android SDK, then
  `cd android && ./gradlew assembleDebug`.

MIT licence.
