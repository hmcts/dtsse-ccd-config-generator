package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;

class PrintRendererCoverageTest {

  @TempDir
  Path temp;

  @Test
  void downsampleHalvesUntilExactTargetThenReturns() throws Exception {
    BufferedImage source = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
    Method downsample = PrintRenderer.class.getDeclaredMethod(
        "downsample", BufferedImage.class, int.class, int.class);
    downsample.setAccessible(true);

    BufferedImage exact = (BufferedImage) downsample.invoke(null, source, 100, 100);
    assertThat(exact.getWidth()).isEqualTo(100);
    assertThat(exact.getHeight()).isEqualTo(100);

    BufferedImage remainder = (BufferedImage) downsample.invoke(null, source, 90, 90);
    assertThat(remainder.getWidth()).isEqualTo(90);
    assertThat(remainder.getHeight()).isEqualTo(90);
  }

  @Test
  void sha256FailureIsIllegalState() throws Exception {
    Method sha256 = PrintRenderer.class.getDeclaredMethod("sha256", byte[].class);
    sha256.setAccessible(true);
    try (MockedStatic<MessageDigest> digests = mockStatic(MessageDigest.class)) {
      digests.when(() -> MessageDigest.getInstance("SHA-256"))
          .thenThrow(new NoSuchAlgorithmException("gone"));
      assertThatThrownBy(() -> {
        try {
          sha256.invoke(null, new byte[] {1, 2, 3});
        } catch (java.lang.reflect.InvocationTargetException e) {
          throw e.getCause();
        }
      }).isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("SHA-256");
    }
  }

  @Test
  void renderPdfClampsScaleWhenSliverPageWouldOverflowHeightPixels() throws Exception {
    PrintRenderer renderer = new PrintRenderer(PrintOptions.bulkPrint(), temp);
    Path output = temp.resolve("sliver.pdf");
    try (PDDocument source = new PDDocument()) {
      // Extremely thin and tall: placement collapses width to one pixel, so the height-bound
      // scale clamp in renderPdf must fire or the raster would be millions of pixels tall.
      source.addPage(new PDPage(new PDRectangle(0.05f, 20_000f)));
      int pages = renderer.renderPdf(source, "Sliver", output);
      assertThat(pages).isEqualTo(1);
      assertThat(output).exists();
    }
  }
}
