<p align="center"><img src="assets/icon.svg" width="128" height="128" alt="The Open Scanner icon: a white page with a check mark on green"></p>

<h1 align="center">Quire</h1>

<p align="center"><b>Open Scanner: paper to searchable PDFs, on your phone, saved where you choose.</b></p>

<p align="center">
  <a href="https://andiwand.github.io/quire/">Website</a> ·
  <a href="https://andiwand.github.io/quire/docs/">How it works</a> ·
  <a href="https://andiwand.github.io/quire/help/">Help</a> ·
  <a href="CHANGELOG.md">Changelog</a>
</p>

---

Quire is an open-source document scanner for iPhone and Android; on the phone the app is called
**Open Scanner**. Point the camera at a page: it is found, straightened and cleaned up. Several
pages become one PDF with the text in it, named by its date and what it says, like
`2026-12-21 Brightline Energy Invoice.pdf`. Save it on the phone or to any WebDAV folder
(Nextcloud, ownCloud, a NAS).

- **No account, no cloud, no ads, no tracking.** Everything happens on the phone; a scan leaves
  it only for the place you save it to.
- **Plain PDFs.** Readable anywhere, with the text in them so they can be searched.
- **Works offline.** Saving to a server waits until the server is reachable.

## What it does

- **Scan and import.** The camera finds the page by itself; the corners can be moved by hand.
  Photos and PDFs you already have are cleaned up and read the same way.
- **Clean pages.** Shadows and the colour of the light are taken out, so the paper is white. Each
  page becomes colour, grey or black and white by what is on it, or as you choose.
- **Edit the document.** Reorder, rotate, retake or delete pages. Put both sides of an ID card on
  one page, or split a book spread in two. Pages that may be blurry or double are marked.
- **Read the text.** The text is recognised on the phone and written into the PDF as an invisible
  layer, to search and copy: seven languages on Android, every language the system reads on iOS.
- **Save where you like.** A folder on the phone, the share sheet, or a WebDAV server. One tap
  saves to the last place, if you turn that on.
- **Your kind of PDF.** Three file sizes, a password if you want one, and a look as if it came
  out of an office scanner.

Quire is not a document manager: it makes a good PDF and puts it where you keep your files.

## Get it

Quire is early, and not in the app stores yet.

- **Android** (9 or later): the APKs are attached to the
  [releases](https://github.com/andiwand/quire/releases); take the `universal` one if unsure.
- **iPhone** (iOS 17 or later): build it yourself for now, see below.

What comes next: [PLAN.md](PLAN.md).

## Build

- **iOS:** Xcode and XcodeGen (`brew install xcodegen`), then `cd ios && xcodegen generate` and
  open `Quire.xcodeproj`.
- **Android:** a JDK 17 or later (Android Studio's) and the Android SDK, then
  `cd android && ./gradlew assembleDebug`.

The two apps are native and share no code: Swift and SwiftUI in [`ios/`](ios), Kotlin and Compose in
[`android/`](android). What both must do the same is written down in [`spec/`](spec); the layout and
the conventions are in [AGENTS.md](AGENTS.md).

## Licence

[MIT](LICENSE).
