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

`jbig2-scan.pdf` is one synthetic page (black shapes and "SYNTHETIC JBIG2 TEST PAGE" text) whose
only image is `/JBIG2Decode`, encoded by jbig2enc; see `UndecodableImageTest` for how it was made.
