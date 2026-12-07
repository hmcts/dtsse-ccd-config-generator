package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

class WatermarkTest {

  @TempDir
  Path temp;

  @Test
  void buildsFromBytesAndPathWithFlags() throws Exception {
    byte[] image = new byte[] {1, 2, 3};
    Watermark watermark = Watermark.image(image).onFirstPageOnly().underContent();
    assertThat(watermark.image()).containsExactly(1, 2, 3);
    assertThat(watermark.firstPageOnly()).isTrue();
    assertThat(watermark.behindContent()).isTrue();
    assertThat(watermark).isEqualTo(Watermark.image(image).onFirstPageOnly().underContent());
    assertThat(watermark.hashCode())
        .isEqualTo(Watermark.image(image).onFirstPageOnly().underContent().hashCode());

    Path file = temp.resolve("mark.png");
    Files.write(file, image);
    assertThat(Watermark.image(file).image()).containsExactly(1, 2, 3);

    assertThatThrownBy(() -> Watermark.image(new byte[0]))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Watermark.image(temp.resolve("missing.png")))
        .isInstanceOf(IllegalArgumentException.class);

    Path unreadable = Files.write(temp.resolve("locked.png"), image);
    try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
      files.when(() -> Files.isRegularFile(unreadable)).thenReturn(true);
      files.when(() -> Files.readAllBytes(unreadable)).thenThrow(new IOException("locked"));
      assertThatThrownBy(() -> Watermark.image(unreadable))
          .isInstanceOf(UncheckedIOException.class)
          .hasMessageContaining("could not be read");
    }

    assertThat(watermark).isNotEqualTo(Watermark.image(image));
    assertThat(watermark).isNotEqualTo("not-a-watermark");
  }
}
