# The flow

The design has the pictures: `design/2026-12-21-open-scanner-design-soft.html`, sections
"Workflow" and "Screens". This file is the contract both apps follow.

## Screens

1. **Welcome** (first start only): the icon, "Paper in. PDF out.", three lines (finds the page,
   reads the text, saves where you choose), the button **Start scanning**. No permission is asked
   here; the camera permission is asked by the system when the camera opens the first time.
2. **Home**: the title by the time of day ("Good morning" before 12:00, "Good afternoon" before
   18:00, else "Good evening"). An amber banner when uploads wait ("1 scan waits for Nextcloud",
   "3 scans wait"), with a tap to retry now. **Recently saved**: the last 20 saved documents
   (name, pages, place, a check when done or a cloud when waiting); a tap opens the file
   (the phone or share) or shows the place. Empty state: "Nothing scanned yet." The dock:
   **Import** (left), **Scan** (big teal button, middle), **Settings** (right).
3. **Camera**: iOS uses VisionKit's document camera. Android has its own: live edges (teal
   `#3FD1BF` outline), "Hold still…" and an automatic shot when the page is still for 1 s, or a
   tap on the shutter; the thumbnail of the last page with the count; **Done**; a **Photos**
   button (import from here too); the flash. Both return the pages found to **Pages**. Without a
   camera (a simulator, an emulator), Scan says "The camera is not available here." and offers
   **Import photos**.
4. **Import**: the system photo picker (several photos). Each photo: find the page, straighten
   and clean it. A photo with no page found is kept whole (marked "Kept as is"); with the look
   Colour it keeps its colours. The button counts every photo ("Add 4 pages"). Then **Pages**.
5. **Adjust corners**: four round handles on the photo, a loupe while dragging; **Reset**, **Done**.
6. **Pages**: the document being made. A grid of pages (2 columns, 3 on a tablet), drag to reorder; a tap opens
   **One page**. The look for all pages: **Colour**, **Grey**, **B&W** (segmented). The buttons:
   **Scan more**, **From photos**, and the primary **Save**. Close asks "Discard this scan?".
7. **One page**: the page large; **Rotate**, **Corners** (Adjust corners), **Retake** (camera, then
   replaces this page), **Delete**. Its own look overrides the document's.
8. **Name & save** (a sheet): the name (suggested, see names.md, editable, ".pdf" shown after it),
   **Save to**: the places (the phone first, then each WebDAV place, then **Share…**), the last
   used place selected; the button **Save**. While the text is read, the field shows
   "Reading the text…" and the date-only name.
9. **Saved**: the check pops, "Saved" and "to Nextcloud › Scans" (or "Waiting for Nextcloud" in
   amber when offline), the file row; **Scan another**, **Done**.
10. **Settings**: Places (each place, **Add a place**), Scanning (Look for new scans: Colour /
    Grey / B&W; Take the photo by itself: on, Android only, because the camera of iOS has its own
    switch), Text (Languages: English, German), Names (Name from
    the text: on), About (the version, Help → the website, Privacy, Source code, MIT licence).
11. **Add a place**: the kind (**Nextcloud**, **ownCloud**, **WebDAV**), then the address, the user,
    the app password, the folder; **Check and add** (see places.md). Errors in plain words:
    "The server did not accept the user or the password.", "No server answers at this address.",
    "The server sends this address elsewhere. Check it; it may need https://." (a redirect, which is never followed), "This folder does not exist and could not be made."

## Words

Scan, Import, page, look (not filter), place (not server), save. Sentences, not labels, in
messages. No exclamation marks. "Open Scanner" is the name on the phone.

## Colours

Light: background `#F2F2F4`, cards `#FFFFFF`, text `#1C1C1E`, secondary `#8A8A90`, lines
`#E5E5EA`, teal `#0F8C7E` (pressed `#0B6F64`, light `#D8EFEA`), amber `#FFF4DD` on `#7A5200`, red
`#E5483B`. Dark: background `#000000`, cards `#1C1C1E`, teal `#2DBFAD`, amber `#2A2210` on `#F5C76A`.
Titles in the system font, heavy and rounded where the system has it; body in the system font.
