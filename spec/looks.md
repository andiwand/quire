# The looks

How a page is cleaned up: **Colour**, **Grey**, **B&W** (spec/flow.md). The goal: the paper is the
same white on every page, whatever the light in the room, the shadows on the page and the white
balance of the camera were. A photo kept whole (no page found) is a picture, not paper: Colour
leaves it as it is, Grey is its grey.

## The light on the paper

Paper reflects the light that falls on it, so a photo of a page is the page times the light: a
warm lamp makes it yellow, a hand makes a shadow, the far side is darker. The light is found and
divided out, each colour channel by itself, which takes away both the shadows and the colour of
the light. Both apps do it the same way (`PaperLight` in each app), with the same numbers:

1. A small copy of the straightened page, at most 512 px on the long side, in sRGB values 0..1.
2. A grid of about 32 cells on the long side. The paper of a cell is the mean colour of its
   brightest 5 % of pixels (by grey, `0.299 r + 0.587 g + 0.114 b`): between the lines of text,
   that is bare paper.
3. A smooth light over the page: per channel a quadratic in x and y (6 terms), fitted to the cells
   by least squares, three times. After each fit a cell counts as paper only if its brightness is
   at least 60 % of the fit and its colour (r, g, b divided by their sum) is within 0.05 of the
   fit's in every channel. A picture or a coloured box on the page is therefore not taken for
   paper and keeps its colours.
4. Each cell that is paper keeps its own light (so a sharp shadow is followed); the others take
   the fit. The grid is smoothed with a 3 × 3 average and never darker than 0.15 (a fold or a dark
   edge is not lit up more than that).
5. The page is divided by the grid, interpolated between the centres of the cells.

## The levels

After dividing, the paper is about 1. The levels then make the grey 0.94 and above white and the
darkest 1 % of the page (at most 0.25, so a page with little ink is not stretched more than one
with much) black, the same for all three channels so that grey stays grey.

## Auto

**Auto** is a fourth look, first in the list, and the look for new scans unless the user chose
another in Settings. It picks Colour, Grey or B&W for each page by itself, from the small evened
copy of the page (the one `PaperLight` looks at, divided and levelled):

- **Colour** if more than **0.2 %** of its pixels are coloured: `max(r, g, b) − min(r, g, b)`
  above **0.15** (a logo, a stamp, a highlighter, a photo in colour).
- Else **B&W** if less than **1 %** of its pixels are mid-grey: the grey of the pixel and of all
  its 8 neighbours between **0.25** and **0.75** (so the soft edges of letters do not count, a
  flat grey area does; the pixels on the edge of the copy never count, but are in the total): only
  ink on paper.
- Else **Grey** (a grey photo, pencil, a faint print).

A photo kept as is (no page found) is Colour. The page's own look, when set, wins as before.
Pages and One page show what Auto chose ("Auto · B&W"). Both apps use the same numbers,
checked with pages drawn in the tests.

## The looks

- **Colour:** the page divided and levelled.
- **Grey:** the grey of Colour.
- **B&W:** the grey made black or white: on iOS the grey divided by its blur and thresholded,
  on Android an adaptive threshold. Written as a greyscale JPEG (spec/pdf.md).

The camera's white balance is not locked: VisionKit has no setting for it, and once the light is
divided out it does not matter.
