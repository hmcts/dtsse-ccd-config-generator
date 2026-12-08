package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

class ConversionValidationTest {

  @TempDir
  Path dir;

  @Test
  void conversionSourceRejectsBlankFileName() throws Exception {
    Path file = Files.writeString(dir.resolve("content.bin"), "bytes");

    assertThatThrownBy(() -> ConversionSource.of(file, " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("fileName must be provided");
    assertThatThrownBy(() -> ConversionSource.of(file, null, "text/plain"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("fileName must be provided");
  }

  @Test
  void conversionSourceRejectsMissingFile() {
    Path missing = dir.resolve("missing.bin");

    assertThatThrownBy(() -> ConversionSource.of(missing, "missing.bin"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("is not a readable file");
  }

  @Test
  void conversionSourceRejectsNullFile() throws Exception {
    Path file = Files.writeString(dir.resolve("content.bin"), "bytes");

    assertThatThrownBy(() -> new ConversionSource(null, "content.bin", null))
        .isInstanceOf(NullPointerException.class)
        .hasMessage("file must be provided");
  }

  @Test
  void asIsPartRejectsBlankName() throws Exception {
    Path pdf = Files.writeString(dir.resolve("coversheet.pdf"), "%PDF");

    assertThatThrownBy(() -> PrintPart.asIs(pdf, " "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("name must be provided");
  }

  @Test
  void asIsPartRejectsMissingPdf() {
    Path missing = dir.resolve("coversheet.pdf");

    assertThatThrownBy(() -> PrintPart.asIs(missing, "coversheet"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("is not a readable file");
  }

  @Test
  void conversionExceptionExposesOptionalMediaType() {
    ConversionException typed = new ConversionException(
        Reason.UNSUPPORTED_MEDIA_TYPE, "no converter", "image/heic");
    assertThat(typed.mediaType()).contains("image/heic");
    assertThat(new ConversionException(Reason.IO_FAILURE, "disk").mediaType()).isEmpty();
  }

  @Test
  void convertedPdfOpenReadsFileBytes() throws Exception {
    Path work = Files.createDirectory(dir.resolve("work"));
    Path pdf = Files.writeString(work.resolve("out.pdf"), "%PDF-1.4");
    try (ConvertedPdf converted = new ConvertedPdf(pdf, work, 1, "application/pdf", List.of())) {
      assertThat(converted.open().readAllBytes()).isEqualTo("%PDF-1.4".getBytes());
      assertThat(converted.pageCount()).isEqualTo(1);
      assertThat(converted.mediaType()).isEqualTo("application/pdf");
    }
  }
}