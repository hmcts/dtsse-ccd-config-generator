# Toolkit fixtures

Real-world inputs, copied verbatim from `em-stitching/` alongside
(themselves from em-stitching-api at commit `7c269a4d1b22b15e10dfceaeff59e4a92be777e8`):
`flying-pig.jpg`, `schmcts.png`, `one-page.pdf`, `Potential_Energy_PDF.pdf`, `wordDocument.doc`,
`wordDocument2.docx`, `TestExcelConversion.xlsx`.

Edge-case inputs (multi-frame TIFFs, alpha PNGs, transparency, full-bleed and rotated pages,
oversized photos, encrypted PDFs) are generated deterministically by
`testsupport/Fixtures.java` rather than committed, so each one says in code what it exercises.

`restricted-no-password.pdf` and `restricted-no-printing.pdf` are committed so they can be opened in a
viewer. They are made-up text, saved by PDFBox with an owner password and an empty user password, so
they open without a password but may not be edited or copied from. The first may be printed; the
second may not.

## Print evidence

The synthetic PDFs in `evidence/` were built with ReportLab and pypdf. Open them alongside
the assembled letters from `FittedPagesTest`. All annotations under test are printable.

- `rotation.pdf` uses a 180-degree page rotation and a `NoRotate` stamp on the 19 June row.
- `signature.pdf` draws a signature image from the page resources. It is a stamp, not a
  cryptographic signature.
- `correction.pdf` and `cancelled.pdf` draw text using a font from the page resources.
  In `stamp.pdf` the same cancellation stamp has its own resources.
- `missing.pdf` has a payment value but no widget appearance or request to regenerate it.
  `normal.pdf` has the same value with a saved appearance.

For an independent print comparison, run these commands on each input and final letter.
Poppler 25.10.0 omits text with an unresolved font where PDFBox substitutes a default font.

```sh
pdftocairo -pdf -f 1 -l 1 "$pdf" "$pdf.print.pdf"
pdftoppm -singlefile -png -r 144 "$pdf.print.pdf" "$pdf.print"
```
