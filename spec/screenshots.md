# Screenshots: the demo mode

The store screenshots come from the real app in a demo mode (as in almucantar: a UI test starts
the app with the name of a scene and saves a raw PNG; storeframe frames it; see
`screenshots/README.md`).

- iOS: the launch argument `-QuireScreenshot <scene>`, read only in `#if DEBUG`.
- Android: the intent extra `quire.screenshot` of `MainActivity`, only in the debug build
  (`src/debug/`); `src/release/` has a no-op.

In the demo mode the app uses no camera, no network and no stored data. Its pages are drawn in
code (`DemoPages`): three fictional documents, never real ones. They are in English and belong to no
country: made-up names, no real companies or authorities, no flags or crests, no postal codes
and no currency signs.

| Page | What is drawn |
|---|---|
| `invoice` | An A4 letter from a fictional utility: "Brightline Energy" large at the top and "Invoice" as the heading below it (no logo, so the text reader keeps the two lines apart), an address block, a table of 5 lines with plain amounts, a total. |
| `letter` | A letter from a fictional insurer: a round mark and "Copperleaf Insurance", "Policy Renewal", paragraphs drawn as grey lines. |
| `table` | A contract page: "Lease Agreement", numbered paragraphs as lines. |
| `photo` | The invoice as a photo: the page slightly turned and in perspective on a wooden table (a warm brown gradient with grain lines), with a soft shadow. |

| Scene | State |
|---|---|
| `01-home` | Home, "Good evening", the banner "1 scan waits for Nextcloud", recently saved: "2026-12-21 Brightline Energy Invoice" (3 pages · Nextcloud, waiting), "2026-12-19 Copperleaf Policy Renewal" (2 pages · NAS, done), "2026-12-12 Lease Agreement" (8 pages · This phone, done). |
| `02-corners` | Adjust corners on the `photo` page, the handles on the page's corners. |
| `03-pages` | Pages with 3 pages (`invoice`, `letter`, `table`), the look Colour. |
| `04-save` | The Name & save sheet over Pages: the name "2026-12-21 Brightline Energy Invoice", places: This phone, Nextcloud (selected), NAS, Share…. |
| `05-import` | Import: "3 pages found in 4 photos", the fourth photo "Kept as is". |

The date in the demo mode is 2026-12-21 18:30 in UTC. The scene shows when it is
ready: on iOS the accessibility identifier `quire-screenshot-ready`, on Android an idle main
thread after the first frame.
