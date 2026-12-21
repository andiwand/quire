# Store screenshots

The pipeline makes the screenshots for the App Store and Google Play. It is the pipeline of
almucantar and OpenDocument Reader.

1. A UI test starts the real app in its demo mode (spec/screenshots.md) for each scene and saves
   a raw PNG.
2. [storeframe](https://github.com/andiwand/storeframe) draws the store image: the teal gradient,
   a drawn device, a headline of two lines and a line drawing behind the device
   (`frames/quire.json`).
3. `scripts/screenshots/store.py` checks the complete set and stages it for fastlane.
4. fastlane runs the steps: `bundle exec fastlane screenshots` in `ios/` or `android/`.

The app is in English only, so there is one locale: `en-US`.

## Setup

```sh
bundle install                                                     # fastlane (Gemfile at the root)
python3 -m venv .venv && .venv/bin/pip install -r scripts/requirements-dev.txt   # storeframe
```

## Commands

```sh
cd ios && bundle exec fastlane screenshots                          # iPhone and iPad
cd ios && QUIRE_SCREENSHOT_DEVICE=ipad bundle exec fastlane screenshots
cd android && ANDROID_SERIAL=emulator-5554 bundle exec fastlane screenshots   # phone, on an emulator
.venv/bin/python -m storeframe frame screenshots/frames/quire.json --platform ios \
  --captured ios/fastlane/screenshots --out ios/fastlane/framed --locale en-US   # frame again only
.venv/bin/python -m storeframe banners screenshots/frames/quire.json --platform android \
  --captured android/fastlane/screenshots --out android/fastlane/banners --only featureGraphic
```

The raw captures go to `<platform>/fastlane/screenshots/en-US/`, the framed images to
`<platform>/fastlane/framed/en-US/`. Git ignores both.

## Scenes

| Scene | Headline |
|---|---|
| `01-home` | Paper in. **Searchable PDF out.** |
| `02-corners` | Finds the page, **straightens it.** |
| `03-pages` | Many pages, **one document.** |
| `04-save` | Named by its text, **saved where you choose.** |
| `05-import` | Photos you took? **They work too.** |

What each scene shows is in [`spec/screenshots.md`](../spec/screenshots.md). The pages in them are
drawn in code (`DemoPages` in each app); they are fictional, never real documents.

## Devices and sizes

| Platform | Device | Capture | Store image |
|---|---|---|---|
| iOS | the newest iPhone Pro Max simulator | 1320 × 2868 | the same size |
| iOS | the newest iPad Pro 13-inch simulator | 2064 × 2752 | the same size |
| Android | a Pixel Pro emulator | the screen of the AVD | 1440 × 2560 |

Google Play refuses a side that is more than two times the other side, so the Android store image
has its own size. The App Store wants the size of the device, so the iOS store image keeps it.

## Files

| Path | What |
|---|---|
| `frames/quire.json` | The design: the backgrounds, the headlines, the drawings, the brand for the banners. |
| `frames/Nunito[wght].ttf`, `OFL.txt` | The font of the headlines (SIL Open Font License). |
| `frames/icon.png` | The icon for the banners, from `assets/icon-square.svg`. |
| `scripts/screenshots/store.py` | The locales, the screens, the sizes; checks and stages a set. |
| `ios/fastlane/`, `android/fastlane/` | The lanes and the store texts (`metadata/`). |
