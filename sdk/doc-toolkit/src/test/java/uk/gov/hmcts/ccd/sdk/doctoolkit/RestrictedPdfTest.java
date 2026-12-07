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

/**
 * A PDF whose author restricted editing or copying is encrypted, but with an empty user password:
 * anyone can open it, and this one may be printed. It is as usable as any other PDF.
 */
class RestrictedPdfTest {
  private static final String FILE_NAME = "restricted-no-password.pdf";

  @TempDir
  private Path work;

  private final byte[] restricted = fixture(FILE_NAME);
  private DocToolkit toolkit;

  @BeforeEach
  void setUp() {
    toolkit = DocToolkit.builder().tempDirectory(work).build();
  }

  @Test
  void fixtureOpensWithoutAPasswordAndMayBePrinted() throws Exception {
    try (PDDocument document = Loader.loadPDF(restricted)) {
      assertThat(document.isEncrypted()).isTrue();
      assertThat(document.getCurrentAccessPermission().canPrint()).isTrue();
      assertThat(document.getCurrentAccessPermission().canModify()).isFalse();
    }
  }

  @Test
  void restrictedPdfGoesInABundle() throws Exception {
    PdfRequest request = bundle("Bundle").document(source()).build();

    try (PdfResult result = toolkit.render(request)) {
      assertThat(result.failures()).isEmpty();
      assertReadable(result);
    }
  }

  @Test
  void restrictedPdfGoesInAWatermarkedBundle() throws Exception {
    PdfRequest request = bundle("Bundle").document(source())
        .watermark(Watermark.image(fixture("schmcts.png"))).build();

    try (PdfResult result = toolkit.render(request)) {
      assertThat(result.failures()).isEmpty();
      assertReadable(result);
    }
  }

  @Test
  void restrictedPdfIsRenderedForAPrintedLetter() throws Exception {
    PdfRequest request = PdfRequest.builder("Letter")
        .document(source())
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

  @Test
  void restrictedPdfGoesInAPrintedLetterUnchanged() throws Exception {
    PdfRequest request = PdfRequest.builder("Letter")
        .document(PdfPart.builder(source()).unchanged().build())
        .print(PrintOptions.bulkPrint())
        .build();

    try (PdfResult result = toolkit.render(request)) {
      assertReadable(result);
    }
  }

  private DocSource source() {
    return DocSource.bytes(restricted, FILE_NAME, "application/pdf");
  }

  private static void assertReadable(PdfResult result) throws Exception {
    try (PDDocument document = load(result)) {
      assertThat(document.isEncrypted()).isFalse();
      assertThat(text(document)).contains("This PDF opens without a password");
    }
  }
}
