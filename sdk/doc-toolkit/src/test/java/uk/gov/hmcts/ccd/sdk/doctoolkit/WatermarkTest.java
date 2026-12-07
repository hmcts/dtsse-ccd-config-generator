package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    assertThat(unreadable.toFile().setReadable(false)).isTrue();
    try {
      assertThatThrownBy(() -> Watermark.image(unreadable))
          .isInstanceOf(java.io.UncheckedIOException.class);
    } finally {
      assertThat(unreadable.toFile().setReadable(true)).isTrue();
    }

    assertThat(watermark).isNotEqualTo(Watermark.image(image));
    assertThat(watermark).isNotEqualTo("not-a-watermark");
  }
}
