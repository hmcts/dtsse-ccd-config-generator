package uk.gov.hmcts.ccd.sdk.doctoolkit.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;

import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PageNumbers;

/** Branches PdfUtility only hits for null text, broken fonts, and page-number presets. */
class PdfUtilityCoverageTest {

  @Test
  void nullTextIsIgnoredAndBrokenFontsAreTolerated() throws Exception {
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage();
      document.addPage(page);
      PDFont font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

      PdfUtility.addCenterText(document, page, null, 40, font, 12);
      PdfUtility.addText(document, page, null, 40, 40, font, 12, 200);
      assertThat(PdfUtility.splitString(null, 100, font, 12)).isEmpty();
      assertThat(PdfUtility.splitString("", 100, font, 12)).isEmpty();

      PDFont exploding = spy(new PDType1Font(Standard14Fonts.FontName.HELVETICA));
      doThrow(new IOException("glyph metrics")).when(exploding).getStringWidth(anyString());
      assertThat(PdfUtility.getStringWidth("hello", exploding, 12)).isZero();

      doThrow(new IllegalArgumentException("bad glyph")).when(exploding).getStringWidth(anyString());
      assertThat(PdfUtility.splitString("one two", 10, exploding, 12)).isEmpty();
    }
  }

  @Test
  void pageNumberPresetsAndLinksCoverUtilityHelpers() throws Exception {
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage();
      document.addPage(page);
      PDFont font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

      for (PageNumbers preset : PageNumbers.values()) {
        if (preset == PageNumbers.NONE) {
          assertThatThrownBy(() -> PdfUtility.addPageNumber(document, preset, 0, 1, font))
              .isInstanceOf(IllegalArgumentException.class);
          continue;
        }
        PdfUtility.addPageNumber(document, preset, 0, 3, font);
      }

      PdfUtility.addRightLink(document, page, page, "Jump", 80, font, 12);
      assertThat(PdfUtility.isRenderableTitle("Title", font)).isTrue();
      assertThat(PdfUtility.isRenderableTitle("\uFFFF", font)).isFalse();
      assertThat(PdfUtility.getStringWidth("A".repeat(200), font, 12)).isPositive();
    }
  }
}
