# Toolkit fixtures

Real-world inputs, copied verbatim from `em-stitching/` alongside
(themselves from em-stitching-api at commit `7c269a4d1b22b15e10dfceaeff59e4a92be777e8`):
`flying-pig.jpg`, `schmcts.png`, `one-page.pdf`, `Potential_Energy_PDF.pdf`, `wordDocument.doc`,
`wordDocument2.docx`, `TestExcelConversion.xlsx`.

Edge-case inputs (multi-frame TIFFs, alpha PNGs, transparency, full-bleed and rotated pages,
oversized photos, encrypted PDFs) are generated deterministically by
`testsupport/Fixtures.java` rather than committed, so each one says in code what it exercises.

`restricted-no-password.pdf` is committed so it can be opened in a viewer. It is made-up text, saved
by PDFBox with an owner password and an empty user password: it opens without a password and may be
printed, but not edited or copied from.
