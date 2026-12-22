# Two pages on one, one page in two

Two actions on **One page** (spec/flow.md), for ID cards and books.

## On one page (ID cards)

- **Put the next page under this one** (only when there is a next page): the page and the one
  after it become one page of the document. Made for the two sides of an ID card, also used for
  two receipts.
- The page is A4 portrait (210 × 297 mm) in white, drawn at the size of the PDF (spec/pdf.md, the
  long side by the File size), the first part centred in the upper half, the second in the lower
  half.
- A part whose long side divided by its short side is between **1.45 and 1.75** is a card: it is
  drawn at the real size of an ID card, **85.6 × 54 mm** (landscape), so the copy prints at the
  right size; a card higher than wide is drawn upright (54 × 85.6 mm). Any other part is scaled to
  fit its half with **10 mm** margins.
- Only two single pages can be put together: a page that is already on one page with another
  takes no third.
- Each part keeps its own corners, turn and look (the page's look applies to both). The text of
  both parts is read and placed where they are drawn.
- On One page such a page shows **Split** (back into two pages, in the same place) instead of
  **Corners**; **Rotate** turns each part a quarter turn (the A4 page stays upright); **Retake**
  replaces the whole page with one page. Auto (looks.md) looks at each part: Colour if either is
  Colour, else Grey if either is Grey, else B&W. Such a page gets no blurry or double marks
  (quality.md), and the page after it is not compared with it. The name of the document comes from the first part.

## In two (books)

- **Split in two** (on a page that was found, camera pages and pages of a PDF included, wider than high after its turn): the page becomes two
  pages, the left half and then the right half. Their corners are the halves of the page's
  corners, cut at the middle of the top and of the bottom edge, so each half can be adjusted with
  **Corners** like any page. Each half keeps the turn and look of the page.
- Undo, as for Delete, puts the page back.

Both apps: tests with pages drawn in the test (a card front and back: the page has the size of
A4 and the cards are 85.6 mm wide at the resolution of the page; a spread split: two pages whose
corners meet at the middle).
