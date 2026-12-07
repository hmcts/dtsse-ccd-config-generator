package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ccd.sdk.doctoolkit.support.ToolkitFixtures.bundle;
import static uk.gov.hmcts.ccd.sdk.doctoolkit.support.ToolkitFixtures.fixture;
import static uk.gov.hmcts.ccd.sdk.doctoolkit.support.ToolkitFixtures.load;
import static uk.gov.hmcts.ccd.sdk.doctoolkit.support.ToolkitFixtures.text;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Arrays;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A PDF whose author restricted what can be done with it is encrypted, but with an empty user
 * password, so anyone can open it. It is used like any other PDF, even if marked as not for printing.
 */
class RestrictedPdfTest {
  private static final String PRINTABLE = "restricted-no-password.pdf";
  private static final String NOT_PRINTABLE = "restricted-no-printing.pdf";

  @TempDir
  private Path work;

  private DocToolkit toolkit;

  @BeforeEach
  void setUp() {
    toolkit = DocToolkit.builder().tempDirectory(work).build();
  }

  @Test
  void fixturesOpenWithoutAPasswordAndOnlyOneMayBePrinted() throws Exception {
    try (PDDocument printable = Loader.loadPDF(fixture(PRINTABLE));
        PDDocument notPrintable = Loader.loadPDF(fixture(NOT_PRINTABLE))) {
      assertThat(printable.isEncrypted()).isTrue();
      assertThat(printable.getCurrentAccessPermission().canPrint()).isTrue();
      assertThat(notPrintable.isEncrypted()).isTrue();
      assertThat(notPrintable.getCurrentAccessPermission().canPrint()).isFalse();
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {PRINTABLE, NOT_PRINTABLE})
  void restrictedPdfGoesInABundle(String pdf) throws Exception {
    PdfRequest request = bundle("Bundle").document(source(pdf)).build();

    try (PdfResult result = toolkit.render(request)) {
      assertThat(result.failures()).isEmpty();
      assertReadable(result);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {PRINTABLE, NOT_PRINTABLE})
  void restrictedPdfGoesInAWatermarkedBundle(String pdf) throws Exception {
    PdfRequest request = bundle("Bundle").document(source(pdf))
        .watermark(Watermark.image(fixture("schmcts.png"))).build();

    try (PdfResult result = toolkit.render(request)) {
      assertThat(result.failures()).isEmpty();
      assertReadable(result);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {PRINTABLE, NOT_PRINTABLE})
  void restrictedPdfIsRenderedForAPrintedLetter(String pdf) throws Exception {
    PdfRequest request = PdfRequest.builder("Letter")
        .document(source(pdf))
        .print(PrintOptions.bulkPrint())
        .build();

    try (PdfResult result = toolkit.render(request); PDDocument document = load(result)) {
      assertThat(document.isEncrypted()).isFalse();
      BufferedImage page = new PDFRenderer(document).renderImage(0);
      int[] pixels = page.getRGB(0, 0, page.getWidth(), page.getHeight(), null, 0, page.getWidth());
      assertThat(Arrays.stream(pixels).anyMatch(rgb -> (rgb & 0xFF) < 0x60))
          .as("the page's text is drawn").isTrue();
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {PRINTABLE, NOT_PRINTABLE})
  void restrictedPdfGoesInAPrintedLetterUnchanged(String pdf) throws Exception {
    PdfRequest request = PdfRequest.builder("Letter")
        .document(PdfPart.builder(source(pdf)).unchanged().build())
        .print(PrintOptions.bulkPrint())
        .build();

    try (PdfResult result = toolkit.render(request)) {
      assertReadable(result);
    }
  }

  private static DocSource source(String pdf) {
    return DocSource.bytes(fixture(pdf), pdf, "application/pdf");
  }

  private static void assertReadable(PdfResult result) throws Exception {
    try (PDDocument document = load(result)) {
      assertThat(document.isEncrypted()).isFalse();
      assertThat(text(document)).contains("This PDF opens without a password");
    }
  }
}
