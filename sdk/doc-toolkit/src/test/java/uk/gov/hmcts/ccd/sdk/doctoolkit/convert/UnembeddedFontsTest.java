package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionWarning.Code;

/**
 * Xerox removes a PDF whose fonts are not embedded from printing, and the whole letter with it.
 * A part meant to go into a printed letter as it is, but naming a font it does not carry, is
 * rendered instead; one that carries its fonts still goes as it is.
 */
class UnembeddedFontsTest {

  @TempDir
  Path dir;

  @Test
  void partAddedAsItIsIsRenderedWhenItsFontsAreNotEmbedded() throws Exception {
    Path embedded = pdf(dir.resolve("word-export.pdf"), "Embedded font", true);
    Path unembedded = pdf(dir.resolve("scanner-output.pdf"), "Unembedded font", false);
    DocumentConverter converter = DocumentConverter.builder().tempDirectory(dir).build();

    try (ConvertedPdf letter = converter.toPrintReadyLetter("Letter",
        List.of(PrintPart.asIs(embedded, "word-export.pdf"),
            PrintPart.asIs(unembedded, "scanner-output.pdf")),
        PrintOptions.bulkPrint());
         PDDocument pdf = Loader.loadPDF(letter.file().toFile())) {
      // Each part is padded to a sheet: the embedded part, a blank, the rendered part, a blank.
      assertThat(pdf.getNumberOfPages()).isEqualTo(4);
      assertThat(text(pdf, 1)).contains("Embedded font");
      // Rendered: no text left to need a font, and nothing in the letter names a missing font.
      assertThat(text(pdf, 3)).isBlank();
      assertThat(pdf.getPage(2).getResources().getXObjectNames()).isNotEmpty();
      assertThat(PdfChecks.allFontsEmbedded(pdf)).isTrue();
      assertThat(letter.warnings()).extracting(ConversionWarning::code)
          .contains(Code.FONTS_NOT_EMBEDDED);
    }
  }

  @Test
  void lettersWhosePartsCarryTheirFontsAreUnchangedByTheCheck() throws Exception {
    Path embedded = pdf(dir.resolve("claim-form.pdf"), "Claim form", true);
    DocumentConverter converter = DocumentConverter.builder().tempDirectory(dir).build();

    try (ConvertedPdf letter = converter.toPrintReadyLetter("Letter",
        List.of(PrintPart.asIs(embedded, "claim-form.pdf")), PrintOptions.bulkPrint());
         PDDocument pdf = Loader.loadPDF(letter.file().toFile());
         PDDocument source = Loader.loadPDF(embedded.toFile())) {
      assertThat(text(pdf, 1)).contains("Claim form");
      try (InputStream out = pdf.getPage(0).getContents();
           InputStream in = source.getPage(0).getContents()) {
        assertThat(out.readAllBytes()).isEqualTo(in.readAllBytes());
      }
      assertThat(letter.warnings()).extracting(ConversionWarning::code)
          .doesNotContain(Code.FONTS_NOT_EMBEDDED);
    }
  }

  @Test
  void findsAFontThatIsNotEmbeddedInAFormOrAnAnnotation() throws Exception {
    try (PDDocument withForm = Loader.loadPDF(pdf(dir.resolve("form.pdf"), "In a form", false)
        .toFile())) {
      // The same unembedded text moved inside a form XObject on the page.
      var layer = new org.apache.pdfbox.multipdf.LayerUtility(withForm);
      var form = layer.importPageAsForm(withForm, 0);
      PDPage page = new PDPage(PDRectangle.A4);
      withForm.addPage(page);
      try (PDPageContentStream contents = new PDPageContentStream(withForm, page)) {
        contents.drawForm(form);
      }
      withForm.removePage(0);
      assertThat(PdfChecks.allFontsEmbedded(withForm)).isFalse();
    }
  }

  private static Path pdf(Path out, String text, boolean embedFont) throws IOException {
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      PDFont font = embedFont
          ? PDType0Font.load(document, PDDocument.class.getResourceAsStream(
              "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf"))
          : new PDType1Font(Standard14Fonts.FontName.HELVETICA);
      try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
        contents.beginText();
        contents.setFont(font, 14);
        contents.newLineAtOffset(80, 700);
        contents.showText(text);
        contents.endText();
      }
      document.save(out.toFile());
    }
    return out;
  }

  private static String text(PDDocument document, int page) throws IOException {
    PDFTextStripper stripper = new PDFTextStripper();
    stripper.setStartPage(page);
    stripper.setEndPage(page);
    return stripper.getText(document);
  }
}
