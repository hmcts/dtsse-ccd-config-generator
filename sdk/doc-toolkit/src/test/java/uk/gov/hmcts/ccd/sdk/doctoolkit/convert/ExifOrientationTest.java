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

  @Test
  void ofReadsLittleEndianExifAndIgnoresNonExifApp1() throws Exception {
    // SOI + APP1 with little-endian TIFF EXIF orientation 6 + SOS so the scan ends.
    byte[] littleEndian = {
        (byte) 0xFF, (byte) 0xD8,
        (byte) 0xFF, (byte) 0xE1, 0, 34,
        'E', 'x', 'i', 'f', 0, 0,
        'I', 'I', 42, 0, 8, 0, 0, 0,
        1, 0,
        0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0,
        0, 0, 0, 0,
        (byte) 0xFF, (byte) 0xDA, 0, 2
    };
    Path le = temp.resolve("le.jpg");
    Files.write(le, littleEndian);
    assertThat(ExifOrientation.of(le)).isEqualTo(6);

    byte[] notExif = {
        (byte) 0xFF, (byte) 0xD8,
        (byte) 0xFF, (byte) 0xE1, 0, 8, 'n', 'o', 't', 'e', 'x', 'i', 'f', '!',
        (byte) 0xFF, (byte) 0xDA, 0, 2
    };
    assertThat(ExifOrientation.of(Files.write(temp.resolve("note.jpg"), notExif)))
        .isEqualTo(ExifOrientation.UPRIGHT);
  }

  @Test
  void ofReturnsUprightForBrokenExifStructures() throws Exception {
    // Bad TIFF endian marker inside EXIF.
    byte[] badEndian = {
        (byte) 0xFF, (byte) 0xD8,
        (byte) 0xFF, (byte) 0xE1, 0, 16,
        'E', 'x', 'i', 'f', 0, 0,
        'X', 'X', 0, 0, 0, 0, 0, 0,
        (byte) 0xFF, (byte) 0xDA, 0, 2
    };
    assertThat(ExifOrientation.of(Files.write(temp.resolve("bad-endian.jpg"), badEndian)))
        .isEqualTo(ExifOrientation.UPRIGHT);

    // Negative segment length after marker.
    byte[] negLen = {
        (byte) 0xFF, (byte) 0xD8,
        (byte) 0xFF, (byte) 0xE1, 0, 1,
        (byte) 0xFF, (byte) 0xDA, 0, 2
    };
    assertThat(ExifOrientation.of(Files.write(temp.resolve("neg.jpg"), negLen)))
        .isEqualTo(ExifOrientation.UPRIGHT);

    // Non-0xFF byte where a marker is expected.
    byte[] stray = {(byte) 0xFF, (byte) 0xD8, 0x00};
    assertThat(ExifOrientation.of(Files.write(temp.resolve("stray.jpg"), stray)))
        .isEqualTo(ExifOrientation.UPRIGHT);
  }

  @Test
  void applyPreservesAlphaChannel() {
    BufferedImage source = new BufferedImage(4, 2, BufferedImage.TYPE_INT_ARGB);
    source.setRGB(0, 0, 0x80FF0000);
    BufferedImage turned = ExifOrientation.apply(source, 6);
    assertThat(turned.getColorModel().hasAlpha()).isTrue();
    assertThat(turned.getWidth()).isEqualTo(2);
    assertThat(turned.getHeight()).isEqualTo(4);
  }
}
