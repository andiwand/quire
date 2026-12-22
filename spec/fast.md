# The fast path

For people who scan often into the same place (a Paperless "consume" folder, a Nextcloud inbox).

## Save without asking

- Settings › Saving: **Save without asking** (off by default).
- When it is on, the primary button of **Pages** says **Save to <place>** (the last used place;
  the phone when none was used yet) and saves at once with the suggested name (spec/names.md),
  after the text is read ("Reading the text…" on the button meanwhile), with **Look scanned** as
  last chosen. Then **Saved** as usual. A small **Change…** next to it opens Name & save as before.
- On Android the phone folder must have been picked once (the picker needs the user); until
  then Save opens Name & save as before.
- Share is never used without asking (it needs the user to pick an app).

## Ways in

Each opens the app straight into the camera (or, for Import, the photo picker), as Scan on Home:

| | iOS | Android |
|---|---|---|
| Long press on the icon | Home screen quick actions: **Scan**, **Import** | App shortcuts: **Scan**, **Import** |
| Shortcuts / Siri | App Intents: "Scan a document" (and the Action button, Spotlight) | — |
| Control | Later: a control in Control Center (needs an app extension with its own App ID and profile) | A Quick Settings tile: **Scan** |

Without a camera, they behave like Scan on Home (spec/flow.md, Camera).
