package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.StringReader;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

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

  @Test
  void parsesSubfileAndOrientationTagsAndFallsBackOnBadValues() throws Exception {
    IIOMetadata metadata = mock(IIOMetadata.class);
    when(metadata.getNativeMetadataFormatName()).thenReturn("javax_imageio_tiff_image_1.0");
    ImageReader reader = mock(ImageReader.class);
    when(reader.getImageMetadata(0)).thenReturn(metadata);

    when(metadata.getAsTree("javax_imageio_tiff_image_1.0")).thenReturn(parse("""
        <javax_imageio_tiff_image_1.0>
          <TIFFIFD>
            <TIFFField number="999"><TIFFShorts><TIFFShort value="1"/></TIFFShorts></TIFFField>
            <TIFFField number="254"><TIFFLongs><TIFFLong value="not-a-number"/></TIFFLongs></TIFFField>
            <TIFFField number="274"><TIFFShorts><TIFFShort value="9"/></TIFFShorts></TIFFField>
            <TIFFField></TIFFField>
          </TIFFIFD>
        </javax_imageio_tiff_image_1.0>
        """));
    // Bad number for 254 falls back to 0; orientation 9 is clamped to upright.
    assertThat(TiffTags.of(reader, 0)).isEqualTo(new TiffTags(0, ExifOrientation.UPRIGHT));

    when(metadata.getAsTree("javax_imageio_tiff_image_1.0")).thenReturn(parse("""
        <javax_imageio_tiff_image_1.0>
          <TIFFIFD>
            <TIFFField number="254"><TIFFLongs><TIFFLong value="4"/></TIFFLongs></TIFFField>
            <TIFFField number="274"><TIFFShorts><TIFFShort value="6"/></TIFFShorts></TIFFField>
          </TIFFIFD>
        </javax_imageio_tiff_image_1.0>
        """));
    TiffTags tags = TiffTags.of(reader, 0);
    assertThat(tags).isEqualTo(new TiffTags(4, 6));
    assertThat(tags.isReducedOrMask()).isTrue();
  }

  private static Node parse(String xml) throws Exception {
    Element root = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(new InputSource(new StringReader(xml)))
        .getDocumentElement();
    return root;
  }
}