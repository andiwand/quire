# Screenshots: the demo mode

The store screenshots come from the real app in a demo mode (as in almucantar: a UI test starts
the app with the name of a scene and saves a raw PNG; storeframe frames it; see
`screenshots/README.md`).

- iOS: the launch argument `-QuireScreenshot <scene>`, read only in `#if DEBUG`.
- Android: the intent extra `quire.screenshot` of `MainActivity`, only in the debug build
  (`src/debug/`); `src/release/` has a no-op.

In the demo mode the app uses no camera, no network and no stored data. Its pages are drawn in
code (`DemoPages`): three fictional documents, never real ones.

| Page | What is drawn |
|---|---|
| `invoice` | An A4 letter: a teal logo square and "Wien Energie" large at the top, an address block, "Rechnung" as the heading, a table of 5 lines with amounts, a total. |
| `letter` | A letter with a crest and "Finanzamt Österreich", "Bescheid", paragraphs drawn as grey lines. |
| `table` | A contract page: "Mietvertrag", numbered paragraphs as lines. |
| `photo` | The invoice as a photo: the page slightly turned and in perspective on a wooden table (a warm brown gradient with grain lines), with a soft shadow. |

| Scene | State |
|---|---|
| `01-home` | Home, "Good evening", the banner "1 scan waits for Nextcloud", recently saved: "2026-12-21 Wien Energie Rechnung" (3 pages · Nextcloud, waiting), "2026-12-19 Finanzamt Bescheid" (2 pages · NAS, done), "2026-12-12 Mietvertrag" (8 pages · This phone, done). |
| `02-corners` | Adjust corners on the `photo` page, the handles on the page's corners. |
| `03-pages` | Pages with 3 pages (`invoice`, `letter`, `table`), the look Colour. |
| `04-save` | The Name & save sheet over Pages: the name "2026-12-21 Wien Energie Rechnung", places: This phone, Nextcloud (selected), NAS, Share…. |
| `05-import` | Import: "3 pages found in 4 photos", the fourth photo "Kept as is". |

The date in the demo mode is 2026-12-21 18:30 in Europe/Vienna. The scene shows when it is
ready: on iOS the accessibility identifier `quire-screenshot-ready`, on Android an idle main
thread after the first frame.
