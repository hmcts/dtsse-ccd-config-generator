package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.MediaTypeDetection.Routing;

class MediaTypeDetectionTest {

  @Test
  void normalisesAliasesParametersAndNull() {
    assertThat(MediaTypeDetection.normalise(null)).isEmpty();
    assertThat(MediaTypeDetection.normalise(" text/rtf ; charset=UTF-8 "))
        .isEqualTo("application/rtf");
    assertThat(MediaTypeDetection.normalise("image/pjpeg")).isEqualTo("image/jpeg");
  }

  @Test
  void fromFileNameHandlesMissingAndKnownExtensions() {
    assertThat(MediaTypeDetection.fromFileName(null)).isEmpty();
    assertThat(MediaTypeDetection.fromFileName("no-extension")).isEmpty();
    assertThat(MediaTypeDetection.fromFileName("trailing.")).isEmpty();
    assertThat(MediaTypeDetection.fromFileName("photo.JPG")).contains("image/jpeg");
    assertThat(MediaTypeDetection.fromFileName("notes.txt")).contains("text/plain");
  }

  @Test
  void routeDetectsExactSignaturesAndMismatches() {
    byte[] png = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    Routing pngOk = MediaTypeDetection.route("image/png", png, png.length);
    assertThat(pngOk).isInstanceOf(Routing.Route.class);

    Routing mismatch = MediaTypeDetection.route("application/pdf", png, png.length);
    assertThat(mismatch).isInstanceOf(Routing.RouteWithMismatch.class);

    byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
    assertThat(MediaTypeDetection.route("image/jpg", jpeg, jpeg.length))
        .isInstanceOf(Routing.Route.class);

    byte[] gif = "GIF8xxxx".getBytes(StandardCharsets.US_ASCII);
    assertThat(MediaTypeDetection.route("image/gif", gif, gif.length))
        .isInstanceOf(Routing.Route.class);

    byte[] tiff = new byte[] {'I', 'I', '*', 0};
    assertThat(MediaTypeDetection.route("image/tiff", tiff, tiff.length))
        .isInstanceOf(Routing.Route.class);
  }

  @Test
  void routeHandlesZipOlePdfWindowAndTextGuards() {
    byte[] zip = new byte[] {'P', 'K', 3, 4, 0, 0};
    assertThat(MediaTypeDetection.route("application/pdf", zip, zip.length))
        .isInstanceOf(Routing.Irreconcilable.class);
    assertThat(MediaTypeDetection.route(
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document", zip, zip.length))
        .isInstanceOf(Routing.Route.class);

    byte[] ole = new byte[] {
        (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1
    };
    assertThat(MediaTypeDetection.route("application/msword", ole, ole.length))
        .isInstanceOf(Routing.Route.class);

    byte[] junkThenPdf = new byte[20];
    junkThenPdf[10] = '%';
    junkThenPdf[11] = 'P';
    junkThenPdf[12] = 'D';
    junkThenPdf[13] = 'F';
    junkThenPdf[14] = '-';
    assertThat(MediaTypeDetection.route("application/pdf", junkThenPdf, junkThenPdf.length))
        .isInstanceOf(Routing.Route.class);
    assertThat(MediaTypeDetection.route("text/plain", junkThenPdf, junkThenPdf.length))
        .isInstanceOf(Routing.RouteWithMismatch.class);

    byte[] binaryClaimingText = new byte[] {0, 1, 2, 3, 4, 5};
    assertThat(MediaTypeDetection.route("text/plain", binaryClaimingText, binaryClaimingText.length))
        .isInstanceOf(Routing.Irreconcilable.class);

    byte[] utf16 = new byte[] {(byte) 0xFF, (byte) 0xFE, 'a', 0};
    assertThat(MediaTypeDetection.route("text/plain", utf16, utf16.length))
        .isInstanceOf(Routing.Route.class);
  }

  @Test
  void routeDetectsAudioVideoAndBmpAgainstContradictoryDeclaredTypes() {
    byte[] mp3 = new byte[] {(byte) 0xFF, (byte) 0xFB, 0, 0};
    assertThat(MediaTypeDetection.route("image/png", mp3, mp3.length))
        .isInstanceOf(Routing.RouteWithMismatch.class)
        .extracting(routing -> ((Routing.RouteWithMismatch) routing).mediaType())
        .isEqualTo("audio/mpeg");

    byte[] mp4 = new byte[] {0, 0, 0, 0, 'f', 't', 'y', 'p'};
    assertThat(MediaTypeDetection.route("image/png", mp4, mp4.length))
        .isInstanceOf(Routing.RouteWithMismatch.class)
        .extracting(routing -> ((Routing.RouteWithMismatch) routing).mediaType())
        .isEqualTo("video/mp4");

    byte[] bmp = new byte[18];
    bmp[0] = 'B';
    bmp[1] = 'M';
    bmp[14] = 40;
    assertThat(MediaTypeDetection.route("image/png", bmp, bmp.length))
        .isInstanceOf(Routing.RouteWithMismatch.class)
        .extracting(routing -> ((Routing.RouteWithMismatch) routing).mediaType())
        .isEqualTo("image/bmp");
  }
}
