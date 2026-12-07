package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import org.junit.jupiter.api.Test;

class TiffTagsTest {

  @Test
  void defaultsWhenMetadataIsMissingOrUnrecognised() throws IOException {
    ImageReader reader = mock(ImageReader.class);
    when(reader.getImageMetadata(0)).thenReturn(null);
    assertThat(TiffTags.of(reader, 0)).isEqualTo(new TiffTags(0, ExifOrientation.UPRIGHT));

    IIOMetadata metadata = mock(IIOMetadata.class);
    when(reader.getImageMetadata(1)).thenReturn(metadata);
    when(metadata.getNativeMetadataFormatName()).thenReturn("other-format");
    assertThat(TiffTags.of(reader, 1)).isEqualTo(new TiffTags(0, ExifOrientation.UPRIGHT));
  }

  @Test
  void recognisesReducedResolutionAndMaskSubfileTypes() {
    assertThat(new TiffTags(1, ExifOrientation.UPRIGHT).isReducedOrMask()).isTrue();
    assertThat(new TiffTags(4, ExifOrientation.UPRIGHT).isReducedOrMask()).isTrue();
    assertThat(new TiffTags(2, ExifOrientation.UPRIGHT).isReducedOrMask()).isFalse();
  }
}