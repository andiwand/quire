# Places

A place is where a document is saved.

| Kind | What |
|---|---|
| The phone | iOS: the app's folder in Files ("On My iPhone › Open Scanner"). Android: a folder the user picks once (Storage Access Framework), "Documents/Open Scanner" suggested; a short explanation comes before the picker, and a message if it is cancelled. |
| Share | The system share sheet with the PDF. Nothing is remembered. Saved shows only once an app was picked (Android; iOS cannot tell). |
| WebDAV | A folder on a WebDAV server. Presets fill in the path. |

## WebDAV

Fields: name (shown in the app; default the host), address, user, app password, folder.

| Preset | The WebDAV root from the address `https://host[/path]` |
|---|---|
| Nextcloud | `<address>/remote.php/dav/files/<user>/` |
| ownCloud | `<address>/remote.php/dav/files/<user>/` |
| WebDAV | the address as it is |

- HTTPS only. `http://` is allowed only for a host in a private network (10/8, 172.16/12,
  192.168/16, `.local`, localhost) and the app asks first.
- Basic authentication over TLS. The password is kept in the Keychain (iOS) or encrypted with
  a key of the Android Keystore; the rest of the place in the app's settings.
- **Check and add**: `PROPFIND` with `Depth: 0` on `<root>/<folder>/`. 401/403 → the user or
  password message; no answer → the address message; 404 → `MKCOL` each missing folder from the
  root; failure → the folder message. Other answers: a 5xx → "The server has a problem right now
  (error N). Try again later."; anything else → "The server answered with error N. Check the
  address and the kind." After a good check the app says "Connected" (and whether the folder
  was found or made).
- A place can be changed later (its user, password and the other fields); it is checked again
  the same way, then its waiting and failed scans are tried again.
- **Upload**: `PUT <root>/<folder>/<name>.pdf` with `Content-Type: application/pdf`. Before,
  `PROPFIND Depth: 0` on the file: if it exists, the next free name (names.md). A 201 or 204 is
  done. A 404 or 409 (the folder is gone) makes the folder again (`MKCOL`, as the check does)
  and tries once more.

## The upload queue

- Saving to a WebDAV place first writes the PDF into the app's own storage (the queue) and
  records it in the recent list as waiting. The upload starts at once.
- A failed upload (no network, a timeout, a 5xx) is retried when the network comes back, and
  else with backoff (30 s, 2 min, 10 min, then every hour). Android uses WorkManager with a
  network constraint; iOS retries when the app becomes active and through a background task.
- A 401/403 is not retried by itself: the home banner says "Nextcloud did not accept the
  password." with a tap to the place, where the password can be changed. The Saved screen says
  the same at once when the first try is refused.
- Other refusals (a 507: the server is full; a folder that cannot be made; any other 4xx) are
  retried with the backoff, and after 5 such tries the scan is failed with its reason, shown on
  the home banner.
- The PDF in the queue is deleted only after a successful upload. The recent entry is then done.
- Deleting a place with waiting scans asks first and offers to share them instead. Its waiting
  and failed entries leave Recently saved with it.

## Recently saved

A list of the last 20 finished entries, and every waiting or failed one, in the app's settings: name, pages, place id, place name, state
(done, waiting, failed), date, and for the phone a reference to open the file. A row shows the
name (two lines), the pages, the place and the date. A tap: a done entry opens the file or says
where it is; a waiting one is tried again now; a failed one opens its place. No copy of the
document is kept for this list.
