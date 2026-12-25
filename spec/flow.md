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
   (name on up to two lines; pages, place and date; a check when done or a cloud when waiting);
   a tap: see places.md, Recently saved. A failed scan or a refused password opens the place.
   When a scan is unfinished, a **Continue scan** card (N pages) leads back to Pages. Empty
   state: "Nothing scanned yet." The dock:
   **Import** (left), **Scan** (big teal button, middle), **Settings** (right).
3. **Camera**: iOS uses VisionKit's document camera. Android has its own: live edges (teal
   `#3FD1BF` outline), "Hold still…" and an automatic shot when the page is still for 1 s, or a
   tap on the shutter; the thumbnail of the last page with the count; **Done**; a **Photos**
   button (import from here too); the flash; with auto capture off, the hint says to tap the
   shutter; each photo gives a short buzz and "Taken.". Back closes the camera like Done. Both
   return the pages found to **Pages**. Without a camera (a simulator, an emulator, or a camera
   that fails to start), Scan says "The camera is not available here." and offers **Import photos**.
4. **Import**: the system photo picker (several photos), or **Files** (PDFs and pictures, see
   scanned.md). Each photo: find the page, straighten
   and clean it. A photo with no page found is kept whole (marked "Kept as is"); with the look
   Colour it keeps its colours. A tap adjusts the corners; a photo can be removed. The button counts
   every photo ("Add 4 pages"). Then **Pages**. Leaving with photos asks "Discard these photos?".
5. **Adjust corners**: four round handles on the photo, a loupe while dragging (in the top corner
   away from the finger, black beyond the photo); **Detect again**
   (finds the page again, with a spinner while it looks), **Whole photo** (Android), **Done**.
   VoiceOver and TalkBack can move each corner.
6. **Pages**: the document being made. A grid of pages (2 columns, 3 on a tablet), drag to reorder
   (or the actions Move earlier / Move later); pages kept as is are marked; a tap opens
   **One page**. The look for all pages: **Auto**, **Colour**, **Grey**, **B&W** (segmented; looks.md). The buttons:
   **Scan more**, **From photos**, and the primary **Save**. Close (a cross) asks "Discard this scan?".
7. **One page**: the page large, pinch or double tap to zoom; **Rotate**, **Corners** (Adjust
   corners), **Retake** (camera or a photo, then replaces this page; without a camera, a photo),
   **Delete** (with **Undo** for 8 s, also on Pages; deleting the only page asks "Discard this
   scan?"). Its own look overrides the document's. **Put the next page under this one** (ID
   cards) and **Split in two** (books), see pages.md.
8. **Name & save** (a sheet): the name (suggested, see names.md, editable, ".pdf" shown after it),
   **Save to**: the places (the phone first, then each WebDAV place, then **Share…**), the last
   used place selected; **Look scanned** (scanned.md); the button **Save**; **Cancel**. Return ends editing the name; an edited
   name is kept while the scan is. While the text is read, the field shows "Reading the text…"
   and the date-only name.
9. **Saved**: the check pops, "Saved" and "to Nextcloud › Scans" (or "Waiting for Nextcloud" in
   amber when offline; or "Nextcloud did not accept the password." with **Change the password**),
   the file row ("searchable" only when text was read; a tap opens the PDF on iOS); **Scan
   another**, **Done**.
10. **Settings**: Places (each place, **Add a place**), Scanning (Look for new scans: Auto /
    Colour / Grey / B&W, Auto first; File size: Small / Standard / Best, see pdf.md; Take the photo by itself: on, Android only, because the camera of iOS has its own
    switch), Text (Languages, on iOS a screen of its own: on iOS every language the system reads, on Android English, German,
    French, Spanish, Italian, Portuguese and Dutch; at first the languages of the phone that can be
    read, in their order, and English), Names (Name from
    the text: on), About (the version, Help → the website, Privacy, Source code, MIT licence).
11. **Add a place**: the kind (**Nextcloud**, **ownCloud**, **WebDAV**), then the address, the user,
    the app password, the folder; **Check and add** (see places.md), then "Connected". The same
    screen changes a place (its user and password too). Leaving with changes asks first; a
    running check can be cancelled; an error goes away when a field is edited. Errors in plain words:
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
