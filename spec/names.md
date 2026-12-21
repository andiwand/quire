# Names

A document is named `<date> <words>.pdf`.

- `<date>`: the day of the scan in the phone's time zone, `YYYY-MM-DD`.
- `<words>`: up to 5 words from the text of the first page, else `Scan`.
- The user can change the whole name before saving. Characters `/ \ : * ? " < > |` and control
  characters become a space; runs of spaces become one; the name is trimmed; at most 120
  characters before `.pdf`.
- If the place already has a file with that name, ` 2`, ` 3`… is added before `.pdf`.

## The words from the text

Input: the recognised lines of the first page, each with its text and its box (height as a
fraction of the page height, top as a fraction from the top).

1. Keep lines in the upper 60 % of the page with at least 3 letters.
2. Drop lines that look like noise: more digits than letters, an e-mail address, a web address,
   a phone number, an IBAN, or a date alone.
3. Score each line by its height (the tallest wins); a line in the upper 25 % gets ×1.2.
4. Take the best line. If it has fewer than 3 words, add the next best line that is near it
   (its top within 2 line heights) and at least 60 % as tall, so small print never joins a
   heading.
5. Clean the words: keep letters, digits, `-` and `&`; drop words of 1 character except
   digits; drop trailing punctuation; keep the case as written, but a word in all capitals
   longer than 3 letters becomes Capitalised (`INVOICE` → `Invoice`).
6. At most 5 words.

Example: a letter whose largest text is "Brightline Energy" with "Invoice" below gives
`2026-12-21 Brightline Energy Invoice.pdf`.

Both apps have unit tests with the same cases (`names` in each test target).
