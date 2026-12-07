package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
}