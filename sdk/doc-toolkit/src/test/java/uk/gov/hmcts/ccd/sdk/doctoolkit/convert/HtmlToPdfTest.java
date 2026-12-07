package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

class HtmlToPdfTest {

  @TempDir
  Path temp;

  @Test
  void rendersHtmlWithTitleAndCss() throws Exception {
    Path output = temp.resolve("page.pdf");
    HtmlToPdf.render("Letter", "<html><body><p>Hello</p></body></html>", "p { color: #111; }",
        output);
    assertThat(Files.size(output)).isPositive();
    assertThat(Files.readAllBytes(output)).startsWith("%PDF".getBytes());
  }

  @Test
  void appliesProvidedTitleWhenHtmlDocumentHasNoTitle() throws Exception {
    Path output = temp.resolve("titled.pdf");
    HtmlToPdf.render("Case recording", "<html><body><p>Held by the court</p></body></html>",
        null, output);
    assertThat(Files.size(output)).isPositive();
  }

  @Test
  void wrapsIoFailuresAsInvalidContent() throws Exception {
    Path output = temp.resolve("broken.pdf");
    try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
      files.when(() -> Files.newOutputStream(output)).thenThrow(new IOException("disk full"));
      assertThatThrownBy(() -> HtmlToPdf.render(null, "<html><body>x</body></html>", null, output))
          .isInstanceOf(ConversionException.class)
          .satisfies(ex -> {
            ConversionException failure = (ConversionException) ex;
            assertThat(failure.reason()).isEqualTo(Reason.INVALID_CONTENT);
            assertThat(failure.getMessage()).contains("An HTML page");
          });
    }
  }
}
