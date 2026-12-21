# The PDF

- One page per scanned page. The page size follows the image's aspect ratio: the long side is
  842 pt (A4) for a page found by the scanner; a photo kept whole keeps its aspect ratio with the
  long side 842 pt.
- The image: JPEG, quality 0.7, at most 2480 px on the long side (300 dpi for A4). B&W pages are
  greyscale JPEG of the thresholded image.
- The text: every recognised line is drawn in its box with an invisible text render mode
  (render mode 3), scaled horizontally to fill the box, so selection and search match the image.
- Metadata: Title = the name without `.pdf`, Creator = "Open Scanner", Producer = "Open Scanner
  <version>", creation date = the time of saving.
- PDF 1.7. PDF/A is an open question (PLAN.md).

iOS writes it with Core Graphics (`UIGraphicsPDFRenderer`, `setTextDrawingMode(.invisible)`).
Android writes it with its own small writer (`PdfWriter`): JPEG images as `DCTDecode`, the text
in Helvetica with WinAnsiEncoding (enough for English and German; other characters are dropped
from the text layer, never from the image).
