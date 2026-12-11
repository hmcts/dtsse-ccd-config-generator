package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.Fixtures;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.PrintFacts;

/**
 * Scanned pages print with their ink, and a page whose image cannot be decoded is refused
 * rather than printed blank: PDFBox only logs such an image and draws the page without it.
 *
 * <p>{@code fixtures/jbig2-scan.pdf} is one A4 page holding a single 1240 x 1754 1-bit image,
 * {@code /Filter /JBIG2Decode}, embedded generic region with no {@code /JBIG2Globals}. The
 * image is synthetic (black bars, a disc, a square and ten lines of "SYNTHETIC JBIG2 TEST
 * PAGE n" drawn with Java2D), encoded with jbig2enc 0.31 ({@code jbig2 -p scan.png}) and wrapped
 * in a hand-written PDF. Poppler 25.10 ({@code pdftoppm -r 50 -gray}) renders it with 27% ink.
 */
class UndecodableImageTest {

  @TempDir
  Path inputs;

  @TempDir
  Path work;

  @Test
  void jbig2ScanPrintsWithItsInk() throws Exception {
    try (ConvertedPdf pdf = convert(Fixtures.real(inputs, "jbig2-scan.pdf"), "jbig2-scan.pdf")) {
      // Shrunk into the margins, the page keeps most of the source's 27% ink.
      assertThat(PrintFacts.inkRatios(pdf.file(), 50).getFirst()).isGreaterThan(0.15);
    }
  }

  @Test
  void jpeg2000ImageIsRefusedAsAFormatThatCannotBePrinted() throws Exception {
    // No JPEG 2000 decoder is installed: the only one, jai-imageio-jpeg2000, is JJ2000 licensed.
    Path pdf = pdfWithImage("not really jpeg 2000".getBytes(StandardCharsets.US_ASCII),
        COSName.JPX_DECODE);

    ConversionException failure = refusal(pdf, "jpx.pdf", Reason.UNSUPPORTED_MEDIA_TYPE);

    assertThat(failure.getMessage())
        .contains("jpx.pdf: page 2 has an image in a format that cannot be printed", "JPEG2000");
    assertThat(failure.mediaType()).contains("application/pdf");
  }

  @Test
  void imageWhoseDataIsCorruptIsRefused() throws Exception {
    Path pdf = pdfWithImage(new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2, 3, 4},
        COSName.DCT_DECODE);

    ConversionException failure = refusal(pdf, "corrupt.pdf", Reason.INVALID_CONTENT);

    assertThat(failure.getMessage()).contains("corrupt.pdf", "page 2", "could not be drawn");
  }

  private ConvertedPdf convert(Path file, String name) throws ConversionException {
    DocumentConverter converter = DocumentConverter.builder().tempDirectory(work).build();
    return converter.toPrintReadyPdf(ConversionSource.of(file, name, "application/pdf"),
        PrintOptions.bulkPrint());
  }

  private ConversionException refusal(Path file, String name, Reason reason) {
    ConversionException failure =
        catchThrowableOfType(ConversionException.class, () -> convert(file, name).close());
    assertThat(failure).isNotNull();
    assertThat(failure.reason()).isEqualTo(reason);
    assertThat(failure.isTransientFailure()).isFalse();
    return failure;
  }

  /** A blank first page, then a page drawing one image stored with the given filter. */
  private Path pdfWithImage(byte[] encoded, COSName filter) throws IOException {
    Path file = inputs.resolve(filter.getName() + ".pdf");
    try (PDDocument document = new PDDocument()) {
      document.addPage(new PDPage(PDRectangle.A4));
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      COSStream stream = document.getDocument().createCOSStream();
      try (OutputStream out = stream.createRawOutputStream()) {
        out.write(encoded);
      }
      stream.setItem(COSName.FILTER, filter);
      PDImageXObject image = new PDImageXObject(new PDStream(stream), null);
      image.setWidth(100);
      image.setHeight(100);
      image.setBitsPerComponent(8);
      image.setColorSpace(PDDeviceGray.INSTANCE);
      try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
        contents.drawImage(image, 100, 100, 300, 300);
      }
      document.save(file.toFile());
    }
    return file;
  }
}
