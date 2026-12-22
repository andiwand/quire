# Blurry and double pages

After a page is added (camera, import, retake), the app looks at it once and may mark it on
**Pages** and **One page**. A mark is a hint, never a block: the page is kept.

## Blurry

- The grey of the straightened page (`0.299 r + 0.587 g + 0.114 b`, 0..255), scaled to 1000 px on
  the long side (area average), the outer 5 % on each side left out.
- The sharpness is the variance of the Laplacian (the 4-neighbour kernel `0 1 0 / 1 -4 1 / 0 1 0`)
  over that area.
- A page with a sharpness below **100** is marked "This page may be blurry." with **Retake** on
  One page. Both apps use the same numbers; they are checked with pages drawn in the tests (lines
  of text, sharp and blurred with a Gaussian of sigma 3 px at 1000 px).
- Android, the camera: when it takes the photo by itself it waits (up to 2 s more) for a frame
  whose preview is sharp by the same measure (at the size of the preview, not scaled up), so a
  shake does not end in a blurry page.

## Double

- The print of each page: the grey of the straightened page (as above) divided by the light on its
  paper, as the looks do (spec/looks.md, `PaperLight`: a copy of at most 512 px on the long side,
  the grey as r, g and b, divided and levelled), so the light, shadows and exposure do not matter.
  That is scaled to **96 × 128** (across × down, area average), smoothed twice with `1 2 1`
  across and down (the edges repeated), minus a copy of itself smoothed **8** times more: only
  the shapes of the words and of the edges are left, not where the text block is.
- Two prints are compared in **3 × 4** tiles (32 × 32 cells each). A tile whose standard deviation
  is below **0.01** in both prints is empty and left out. Each other tile of the page is matched
  against the page before moved by up to **3** cells each way (about 23 px at 1000 px): the
  Pearson correlation over the cells of the tile that stay in the print, the best of the 49
  shifts. The similarity is the worst tile; with no tile left it is 0.
- A page whose similarity to the page before it is at least **0.6** is marked "Same as page N?"
  (N: the page before), with **Delete** on One page. A page that is the same and blurry gets the
  same mark only.
- Measured with pages drawn in the tests (identical in both apps, 707 × 1000 px: a title, lines of
  words, or a flat picture). The same page taken again: identical 1.000; moved 8, 8 px 0.994;
  moved −8, 5 px 0.879; noise ±8 1.000; light 15 % darker across 1.000; turned 1° 0.827; turned
  −1° and moved 6, −6 px 0.824; all at once (moved 8 px, turned 1°, light 15 %, noise, darker,
  blurred sigma 1 or 1.5) 0.845 and 0.841; a page with a picture 0.800; a page with three lines
  0.920. Different pages: other text in the same layout 0.204–0.232 (taken under other light
  0.203); a page with three lines 0.000; text and a page with a picture 0.074 and 0.096; two
  pages with the same picture and other text 0.366; two pages with the same title and three other
  lines 0.380; three lines and the title only 0.025.

## Not marked

A page kept as is, a page from a PDF (never blurry, also its halves and after Corners; scanned.md) and two pages put on one page
(pages.md) get no blurry mark.

## Words

The marks are a small amber badge on the tile (VoiceOver and TalkBack read it) and a line on One
page. Nothing is shown for a page kept as is (a photo without a page).
