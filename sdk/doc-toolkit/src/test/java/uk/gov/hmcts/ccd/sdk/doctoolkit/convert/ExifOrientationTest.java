package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExifOrientationTest {

  @TempDir
  Path temp;

  @Test
  void applyTransformsEveryNonUprightOrientation() {
    BufferedImage source = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
    source.setRGB(0, 0, 0xFF0000);

    assertThat(ExifOrientation.apply(source, 1)).isSameAs(source);
    assertThat(ExifOrientation.apply(source, 9)).isSameAs(source);

    for (int orientation = 2; orientation <= 8; orientation++) {
      BufferedImage transformed = ExifOrientation.apply(source, orientation);
      assertThat(transformed).isNotSameAs(source);
      if (ExifOrientation.swapsAxes(orientation)) {
        assertThat(transformed.getWidth()).isEqualTo(2);
        assertThat(transformed.getHeight()).isEqualTo(4);
      } else {
        assertThat(transformed.getWidth()).isEqualTo(4);
        assertThat(transformed.getHeight()).isEqualTo(2);
      }
    }
  }

  @Test
  void ofReturnsUprightForNonJpegAndTruncatedStreams() throws Exception {
    Path png = temp.resolve("x.png");
    ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", png.toFile());
    assertThat(ExifOrientation.of(png)).isEqualTo(ExifOrientation.UPRIGHT);

    Path truncated = temp.resolve("bad.jpg");
    Files.write(truncated, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
    assertThat(ExifOrientation.of(truncated)).isEqualTo(ExifOrientation.UPRIGHT);

    Path jpeg = temp.resolve("plain.jpg");
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpg", out);
    Files.write(jpeg, out.toByteArray());
    assertThat(ExifOrientation.of(jpeg)).isEqualTo(ExifOrientation.UPRIGHT);
  }
}
