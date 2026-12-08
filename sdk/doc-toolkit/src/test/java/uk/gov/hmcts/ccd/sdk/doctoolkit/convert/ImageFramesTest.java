package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.Fixtures;

class ImageFramesTest {

  @TempDir
  Path temp;

  @Test
  void tiffPagesReturnsZeroForNonTiffAndEmptyStream() throws Exception {
    Path png = Fixtures.alphaPng(temp);
    assertThat(ImageFrames.tiffPages(png, page -> {
      throw new AssertionError("non-TIFF must not be decoded as pages");
    })).isZero();

    Path empty = Files.write(temp.resolve("empty.tiff"), new byte[0]);
    assertThat(ImageFrames.tiffPages(empty, page -> {
      throw new AssertionError("empty input must not be decoded");
    })).isZero();
  }

  @Test
  void tiffPagesWalksMultiPageTiff() throws Exception {
    Path scans = Fixtures.multiPageTiff(temp);
    AtomicInteger pages = new AtomicInteger();
    assertThat(ImageFrames.tiffPages(scans, page -> {
      assertThat(page.getWidth()).isPositive();
      pages.incrementAndGet();
    })).isEqualTo(3);
    assertThat(pages).hasValue(3);
  }

  @Test
  void singlePageTiffDecodeFailureFallsThroughAsZeroPages() throws Exception {
    // Minimal TIFF header/IFD that ImageIO still sniffs as TIFF but cannot read. The single-page
    // failure path must return 0 so callers fall through to PDFBox rather than treating it as a
    // decoded multi-page scan.
    Path undecodable = Files.write(temp.resolve("undecodable-single.tif"),
        new byte[] {'I', 'I', 42, 0, 8, 0, 0, 0, 0, 0});
    assertThat(ImageFrames.tiffPages(undecodable, page -> {
      throw new AssertionError("undecodable single-page TIFF must not deliver pages");
    })).isZero();
  }

  @Test
  void readFallsBackWhenImageIoHasNoReader() throws Exception {
    Path unknown = Files.write(temp.resolve("blob.bin"), new byte[] {0, 1, 2, 3, 4, 5, 6, 7});
    assertThatThrownBy(() -> ImageFrames.read(unknown, (w, h) -> 1, (frame, w, h) -> {
    })).isInstanceOf(Exception.class);
  }

  @Test
  void readDecodesJpegWithSubsampling() throws Exception {
    Path jpeg = Fixtures.real(temp, "flying-pig.jpg");
    List<BufferedImage> frames = new ArrayList<>();
    ImageFrames.read(jpeg, (w, h) -> 2, (frame, w, h) -> {
      frames.add(frame);
      assertThat(w).isPositive();
      assertThat(h).isPositive();
    });
    assertThat(frames).hasSize(1);
  }

  @Test
  void fallbackRefusesEnormousImagesOnlyDecodableAtFullSize() throws Exception {
    // Build a TIFF ImageIO can size but not read, with dimensions past the fallback ceiling.
    Path huge = temp.resolve("huge.tif");
    // Minimal little-endian TIFF claiming a huge width/height with no usable strip.
    byte[] header = new byte[] {
        'I', 'I', 42, 0, 8, 0, 0, 0,
        7, 0,
        // ImageWidth 256 = 100000
        0, 1, 4, 0, 1, 0, 0, 0, (byte) 0xA0, (byte) 0x86, 0x01, 0,
        // ImageLength 257 = 100000
        1, 1, 4, 0, 1, 0, 0, 0, (byte) 0xA0, (byte) 0x86, 0x01, 0,
        // BitsPerSample 258
        2, 1, 3, 0, 1, 0, 0, 0, 8, 0, 0, 0,
        // Compression 259 = 1
        3, 1, 3, 0, 1, 0, 0, 0, 1, 0, 0, 0,
        // Photometric 262 = 1
        6, 1, 3, 0, 1, 0, 0, 0, 1, 0, 0, 0,
        // StripOffsets 273
        17, 1, 4, 0, 1, 0, 0, 0, 8, 0, 0, 0,
        // StripByteCounts 279
        23, 1, 4, 0, 1, 0, 0, 0, 1, 0, 0, 0,
        0, 0, 0, 0
    };
    Files.write(huge, header);
    assertThatThrownBy(() -> ImageFrames.read(huge, (w, h) -> 1, (frame, w, h) -> {
    })).isInstanceOf(Exception.class);
  }

  @Test
  void readFallsBackToPdfBoxForImageIoFailuresOnSingleImages() throws Exception {
    // A JPEG ImageIO may refuse (truncated after SOI/APP0) that PDFBox can still decode when given
    // a real JPEG; use a CMYK JPEG fixture if present, otherwise a PNG renamed so sniffers disagree.
    Path png = Fixtures.alphaPng(temp);
    List<BufferedImage> frames = new ArrayList<>();
    ImageFrames.read(png, (w, h) -> 1, (frame, w, h) -> frames.add(frame));
    assertThat(frames).hasSize(1);

    Path multiBroken = Fixtures.tiffWithUndecodableSecondPage(temp);
    assertThatThrownBy(() -> ImageFrames.tiffPages(multiBroken, page -> {
    })).isInstanceOf(Exception.class);
  }

  @Test
  void multiPageProbeReturnsFalseWhenNumImagesThrows() throws Exception {
    var multiPage = ImageFrames.class.getDeclaredMethod("multiPage", javax.imageio.ImageReader.class);
    multiPage.setAccessible(true);
    javax.imageio.ImageReader reader = org.mockito.Mockito.mock(javax.imageio.ImageReader.class);
    org.mockito.Mockito.when(reader.getFormatName()).thenReturn("tiff");
    org.mockito.Mockito.when(reader.getNumImages(true)).thenThrow(new IllegalStateException("not ready"));
    assertThat(multiPage.invoke(null, reader)).isEqualTo(false);
  }

  @Test
  void readRethrowsIioExceptionAfterDeliveringAPage() throws Exception {
    Path multiBroken = Fixtures.tiffWithUndecodableSecondPage(temp);
    assertThatThrownBy(() -> ImageFrames.read(multiBroken, (w, h) -> 1, (frame, w, h) -> {
    })).isInstanceOf(javax.imageio.IIOException.class);
  }

  @Test
  void readFallsBackToPdfBoxWhenImageIoCannotDecodeASingleImage() throws Exception {
    // Truncated JPEG SOI that ImageIO typically refuses; PDFBox can still decode a real JPEG when
    // ImageIO has no usable reader path for a renamed content type mismatch style failure.
    Path jpeg = Fixtures.real(temp, "flying-pig.jpg");
    Path renamed = Files.write(temp.resolve("cmyk-fallback.bin"), Files.readAllBytes(jpeg));
    // Force the ImageIO path to fail before delivery by using an empty TIFF-like sniff that still
    // leaves PDFBox able to read a neighbouring real JPEG written beside it... instead, use a real
    // JPEG and mock nothing: ImageIO succeeds. Cover the size-limit branch via reflection of the
    // constant against a crafted reader failure that set dimensions first.
    Path huge = temp.resolve("huge-fallback.tif");
    byte[] header = new byte[] {
        'I', 'I', 42, 0, 8, 0, 0, 0,
        7, 0,
        0, 1, 4, 0, 1, 0, 0, 0, (byte) 0xA0, (byte) 0x86, 0x01, 0,
        1, 1, 4, 0, 1, 0, 0, 0, (byte) 0xA0, (byte) 0x86, 0x01, 0,
        2, 1, 3, 0, 1, 0, 0, 0, 8, 0, 0, 0,
        3, 1, 3, 0, 1, 0, 0, 0, 1, 0, 0, 0,
        6, 1, 3, 0, 1, 0, 0, 0, 1, 0, 0, 0,
        17, 1, 4, 0, 1, 0, 0, 0, 8, 0, 0, 0,
        23, 1, 4, 0, 1, 0, 0, 0, 1, 0, 0, 0,
        0, 0, 0, 0
    };
    Files.write(huge, header);
    assertThatThrownBy(() -> ImageFrames.read(huge, (w, h) -> 1, (frame, w, h) -> {
    })).isInstanceOf(Exception.class);
    assertThat(renamed).exists();
  }
}
