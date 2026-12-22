# The PDF

- One page per scanned page. The page size follows the image's aspect ratio: the long side is
  842 pt (A4) for a page found by the scanner; a photo kept whole keeps its aspect ratio with the
  long side 842 pt.
- The image, by the setting **File size** (Settings › Scanning; spec/flow.md):

  | File size | Long side of a page | JPEG quality |
  |---|---|---|
  | Small | 1654 px (200 dpi for A4) | 0.6 |
  | Standard (default) | 2480 px (300 dpi) | 0.7 |
  | Best | 2480 px (300 dpi) | 0.9 |

  Colour and Grey pages are JPEG (Grey a greyscale JPEG). **B&W pages are 1-bit images**
  (`/BitsPerComponent 1`, grey: `/DeviceGray`, or a grey ICC profile as Core Graphics writes it, compressed with `/FlateDecode`), at the same long
  side as the setting: a page of text is a few tens of KB instead of a few hundred.
- The text is always read from the page at 2480 px, whatever the file size.
- The size of the file is shown on the Saved screen, in the file row ("3 pages · 420 KB").
- The text: every recognised line is drawn in its box with an invisible text render mode
  (render mode 3), scaled horizontally to fill the box, so selection and search match the image.
- Metadata: Title = the name without `.pdf`, Creator = "Open Scanner", Producer = "Open Scanner
  <version>", creation date = the time of saving.
- PDF 1.7. PDF/A is later (PLAN.md): it needs every font embedded, also for the invisible text,
  which Core Graphics on iOS cannot do; it would need our own writer on iOS.
- **A password** (Name & save: **Protect with a password**, off, a password field and a second one
  to repeat it): the PDF is encrypted with **AES** (128-bit at least; Android writes the standard
  security handler revision 4 with AESV2, iOS what Core Graphics writes with a user password).
  The password opens the PDF; printing and copying are allowed once open, so the owner password
  is never needed (iOS sets it to the same password, Android to a random one). Android takes the
  password as Latin-1 (revision 4 can hold no more); other characters become "?", as readers do. It is never kept by the
  app, and it is asked for each document (it is not remembered). Save without asking (fast.md)
  never sets one. On iOS an encrypted PDF keeps the Producer Core Graphics writes (our own
  metadata would need the key of the file); the title, the creator and the date are ours.

iOS writes it with Core Graphics (`UIGraphicsPDFRenderer`, `setTextDrawingMode(.invisible)`).
Android writes it with its own small writer (`PdfWriter`): JPEG images as `DCTDecode`, the text
in Helvetica with WinAnsiEncoding (enough for the Latin languages that are read; other characters are dropped
from the text layer, never from the image).
