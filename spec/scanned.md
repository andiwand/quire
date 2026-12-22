# PDFs in, and the look of a scanner

## PDFs and files

- **Import** offers, next to the photos, **Files**: PDFs and pictures from the phone (iOS: the
  document picker; Android: the system file picker, and a PDF or picture shared to the app).
- Each page of a PDF becomes a page of the document, drawn at 2480 px on the long side (white
  behind it), with its corners on the whole page (it is already straight) and the look of the
  document (Auto picks per page as for any page, spec/looks.md). Its text is read again on the
  phone like any page, so the result is the same whatever the PDF had. A PDF with a password is
  not opened: "This PDF is locked."; one that cannot be read: "A PDF could not be read." At most **100** pages are taken from one PDF ("Only the first
  100 pages were taken.").
- A page from a PDF is never marked blurry (it was never photographed; quality.md), but can be
  marked double.
- A picture from Files is a photo like one from the photo picker (the page is looked for in it).

## Scanned

A switch **Look scanned** in **Name & save** (off by default, remembered like the last place):
every page of the PDF then looks as if it came out of a flatbed scanner, whatever it came from (a
camera page, a photo kept as is, a page of a PDF). It is drawn on top of the page's look (a
Colour page stays in colour, B&W stays black and white), only into the PDF (which the Saved screen opens), never
into the text that is read.

For each page, with numbers from a random source seeded by the page (the same page always looks
the same; both apps use the same steps, the exact noise may differ):

1. **Tilt:** turned by an angle between **0.2° and 0.6°**, either way, around the centre; the
   corners that come free are paper white.
2. **Toner:** a Gaussian blur of **0.6 px** at 2480 px (scaled with the size), then the contrast
   raised a little: grey = `clamp((grey − 0.5) × 1.15 + 0.5)` for each channel.
3. **Paper:** the white becomes **0.96** (a scanner's paper is not pure white), and grain is added:
   Gaussian noise with a standard deviation of **0.015** in grey (the same for all channels, so it
   adds no colour), mostly on the paper. A B&W page stays 1-bit (pdf.md): after the effect it is
   made black and white again, so of the effect only the tilt and the softer toner stay.
4. **Edge:** a faint grey along the four edges, the shadow of the scanner lid: **8 %** darker at the
   edge, fading to nothing over **1.5 %** of the short side.

The text layer stays where the text is on the straight page; the tilt is small enough that
selecting text still works.
