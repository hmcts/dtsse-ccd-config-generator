package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

class PdfChecksTest {

  @TempDir
  Path temp;

  @Test
  void requireUsablePdfAcceptsOnePageFixture() throws Exception {
    Path pdf = copyFixture("one-page.pdf");
    int pages = PdfChecks.requireUsablePdf(pdf, temp);
    assertThat(pages).isEqualTo(1);

    try (PDDocument document = PdfChecks.openUsablePdf(pdf, temp)) {
      assertThat(document.getNumberOfPages()).isEqualTo(1);
    }
  }

  @Test
  void rejectsMissingSignatureAndCorruptContent() throws IOException {
    Path notPdf = temp.resolve("plain.txt");
    Files.writeString(notPdf, "not a pdf");
    assertThatThrownBy(() -> PdfChecks.requireUsablePdf(notPdf, temp))
        .isInstanceOf(ConversionException.class)
        .extracting(ex -> ((ConversionException) ex).reason())
        .isEqualTo(Reason.INVALID_CONTENT);

    Path fake = temp.resolve("fake.pdf");
    Files.writeString(fake, "%PDF-1.4\nthis is not parseable");
    assertThatThrownBy(() -> PdfChecks.openUsablePdf(fake, temp))
        .isInstanceOf(ConversionException.class)
        .extracting(ex -> ((ConversionException) ex).reason())
        .isEqualTo(Reason.INVALID_CONTENT);
  }

  @Test
  void rejectsEmptyPageDocument() throws Exception {
    Path empty = temp.resolve("empty.pdf");
    try (PDDocument document = new PDDocument()) {
      document.save(empty.toFile());
    }
    assertThatThrownBy(() -> PdfChecks.openUsablePdf(empty, temp))
        .isInstanceOf(ConversionException.class)
        .satisfies(ex -> assertThat(((ConversionException) ex).reason())
            .isEqualTo(Reason.INVALID_CONTENT));
  }

  @Test
  void rejectsUnreadableSource() throws Exception {
    Path locked = temp.resolve("locked.pdf");
    Files.writeString(locked, "%PDF-1.4");
    try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
      files.when(() -> Files.newInputStream(locked)).thenThrow(new IOException("locked"));
      assertThatThrownBy(() -> PdfChecks.openUsablePdf(locked, temp))
          .isInstanceOf(ConversionException.class)
          .extracting(ex -> ((ConversionException) ex).reason())
          .isEqualTo(Reason.IO_FAILURE);
    }
  }

  @Test
  void rejectsPasswordProtectedPdf() throws Exception {
    Path encrypted = uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.Fixtures.encryptedPdf(temp);
    assertThatThrownBy(() -> PdfChecks.openUsablePdf(encrypted, temp))
        .isInstanceOf(ConversionException.class)
        .extracting(ex -> ((ConversionException) ex).reason())
        .isEqualTo(Reason.ENCRYPTED);
  }

  @Test
  void requireUsablePdfSurfacesCloseFailuresAsInvalidContent() throws Exception {
    Path pdf = copyFixture("one-page.pdf");
    PDDocument exploding = org.mockito.Mockito.mock(PDDocument.class);
    org.mockito.Mockito.when(exploding.getNumberOfPages()).thenReturn(1);
    org.mockito.Mockito.doThrow(new IOException("close failed")).when(exploding).close();
    try (MockedStatic<PdfChecks> checks = mockStatic(PdfChecks.class, CALLS_REAL_METHODS)) {
      checks.when(() -> PdfChecks.openUsablePdf(pdf, temp)).thenReturn(exploding);

      assertThatThrownBy(() -> PdfChecks.requireUsablePdf(pdf, temp))
          .isInstanceOf(ConversionException.class)
          .extracting(ex -> ((ConversionException) ex).reason())
          .isEqualTo(Reason.INVALID_CONTENT);
    }
  }

  @Test
  void closeQuietlySuppressesCloseIoFailures() throws Exception {
    Path empty = temp.resolve("empty.pdf");
    try (PDDocument document = new PDDocument()) {
      document.save(empty.toFile());
    }
    PDDocument exploding = org.mockito.Mockito.spy(PdfChecks.load(empty, temp));
    org.mockito.Mockito.doReturn(0).when(exploding).getNumberOfPages();
    org.mockito.Mockito.doThrow(new IOException("close failed")).when(exploding).close();
    try (MockedStatic<PdfChecks> checks = mockStatic(PdfChecks.class, CALLS_REAL_METHODS)) {
      checks.when(() -> PdfChecks.load(empty, temp)).thenReturn(exploding);

      assertThatThrownBy(() -> PdfChecks.openUsablePdf(empty, temp))
          .isInstanceOf(ConversionException.class)
          .satisfies(ex -> assertThat(ex.getSuppressed()).isNotEmpty());
    }
  }

  private Path copyFixture(String name) throws IOException {
    Path target = temp.resolve(name);
    try (InputStream in = getClass().getClassLoader().getResourceAsStream("fixtures/" + name)) {
      assertThat(in).as("fixture %s", name).isNotNull();
      Files.copy(in, target);
    }
    return target;
  }
}
