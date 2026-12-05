package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.multipdf.LayerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.graphics.color.PDColorSpace;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceCMYK;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.RenderDestination;
import org.apache.pdfbox.util.Matrix;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PdfStandard;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintColour;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;

/**
 * Builds print-ready PDFs. Every output page carries exactly one opaque image in the printable
 * area and nothing else, which is what makes the output's guarantees hold for any source: no
 * fonts to embed, no RGB or ICC colour, no transparency, no content in the margin, and no image
 * denser than the configured resolution.
 */
final class PrintRenderer {
  static final float POINTS_PER_INCH = 72f;
  static final float POINTS_PER_MILLIMETRE = POINTS_PER_INCH / 25.4f;

  private final PrintOptions options;
  private final Path scratchDirectory;
  private final PDRectangle pageBox;

  PrintRenderer(PrintOptions options, Path scratchDirectory) {
    this.options = options;
    this.scratchDirectory = scratchDirectory;
    this.pageBox = new PDRectangle(
        (float) (options.pageSize().widthMillimetres() * POINTS_PER_MILLIMETRE),
        (float) (options.pageSize().heightMillimetres() * POINTS_PER_MILLIMETRE));
  }

  /** Lays out each frame of an image file; returns the page count. */
  int renderImage(ConversionSource source, String title, Path output) throws IOException {
    try (PDDocument out = newDocument()) {
      boolean jpeg = "image/jpeg".equals(source.mediaType());
      ImageFrames.read(source.file(),
          (width, height) -> place(width, height, true).subsamplingFor(width, height),
          (frame, fullWidth, fullHeight) ->
              addPage(out, frame, place(fullWidth, fullHeight, true), jpeg));
      return save(out, title, output);
    }
  }

  /** Renders each page of an open PDF; returns the page count. */
  int renderPdf(PDDocument source, String title, Path output) throws IOException {
    try (PDDocument out = newDocument()) {
      PDFRenderer renderer = new PDFRenderer(source);
      // Embedded images denser than the output are subsampled as they are decoded, rather than
      // decoded whole and scaled down; the output resolution is unaffected.
      renderer.setSubsamplingAllowed(true);
      for (int i = 0; i < source.getNumberOfPages(); i++) {
        renderPage(out, renderer, source, i);
      }
      return save(out, title, output);
    }
  }

  /**
   * Renders one page of {@code source} to an image page of {@code out}.
   */
  private void renderPage(PDDocument out, PDFRenderer renderer, PDDocument source, int index)
      throws IOException {
    PDPage page = source.getPage(index);
    PDRectangle crop = page.getCropBox();
    boolean quarterTurned = page.getRotation() % 180 != 0;
    float width = quarterTurned ? crop.getHeight() : crop.getWidth();
    float height = quarterTurned ? crop.getWidth() : crop.getHeight();
    Placement placement = place(width, height, false);
    // Render straight to the pixel count the placement prints at, so nothing is resampled.
    int pixelsAcross = placement.rotate() ? placement.pixelHeight() : placement.pixelWidth();
    int pixelsDown = placement.rotate() ? placement.pixelWidth() : placement.pixelHeight();
    float scale = pixelsAcross / width;
    // The height bounds it too: a sliver of a page clamped to one pixel across must not be
    // rendered at a scale that makes its other side millions of pixels long.
    if (height * scale > pixelsDown + 1) {
      scale = pixelsDown / height;
    }
    BufferedImage rendered =
        renderer.renderImage(index, scale, ImageType.RGB, RenderDestination.PRINT);
    addPage(out, rendered, placement, false);
  }

  /**
   * Places each page of an open PDF, as vectors, scaled to fit and centred in the printable area,
   * turned onto portrait paper as {@link #renderPdf} turns it; returns the page count. Text stays
   * text, so an office document's pages are a fraction of the size of rendered ones. Nothing is
   * drawn in the margin: each page is clipped to its placement. The output is not identified as
   * PDF/X, because the pages keep the source's fonts and colours. Annotations are not carried
   * over; their appearance is not part of the page content. A page drawing an image denser than
   * the configured resolution, once placed, is rendered instead, so no image exceeds it.
   */
  int placePdf(PDDocument source, String title, Path output) throws IOException {
    try (PDDocument out = newDocument()) {
      LayerUtility layers = new LayerUtility(out);
      PDFRenderer renderer = new PDFRenderer(source);
      renderer.setSubsamplingAllowed(true);
      for (int i = 0; i < source.getNumberOfPages(); i++) {
        PDPage page = source.getPage(i);
        PDRectangle crop = page.getCropBox();
        int turn = Math.floorMod(page.getRotation(), 360);
        boolean quarterTurned = turn % 180 != 0;
        float width = quarterTurned ? crop.getHeight() : crop.getWidth();
        float height = quarterTurned ? crop.getWidth() : crop.getHeight();
        final Placement placement = place(width, height, false);
        float shrink = placement.width() / (placement.rotate() ? height : width);
        if (ImageDensity.maxPixelsPerInch(page) / shrink > options.resolutionDpi() + 1) {
          // A photo denser than the print resolution: this page is rendered, which caps it.
          renderPage(out, renderer, source, i);
          continue;
        }
        // Send-letter detects duplicate letters by hashing page content streams alone, and this
        // page's content stream only draws a form, the same for every page: name what it draws.
        final String drawn = pageSha256(page);
        // Imported unturned: the turn is applied below, with the rest of the placement.
        page.setRotation(0);
        PDFormXObject form = layers.importPageAsForm(source, i);
        form.setMatrix(new AffineTransform());
        form.setBBox(new PDRectangle(crop.getLowerLeftX(), crop.getLowerLeftY(), crop.getWidth(),
            crop.getHeight()));
        PDPage printed = new PDPage(new PDRectangle(pageBox.getWidth(), pageBox.getHeight()));
        printed.setTrimBox(new PDRectangle(pageBox.getWidth(), pageBox.getHeight()));
        out.addPage(printed);
        try (PDPageContentStream contents = new PDPageContentStream(out, printed)) {
          contents.addComment("page sha256 " + drawn);
          contents.saveGraphicsState();
          contents.addRect(placement.x(), placement.y(), placement.width(), placement.height());
          contents.clip();
          contents.transform(new Matrix(placementTransform(placement, crop, turn, width, height)));
          contents.drawForm(form);
          contents.restoreGraphicsState();
        }
      }
      out.getDocumentInformation().setTitle(title);
      out.save(output.toFile());
      return out.getNumberOfPages();
    }
  }

  /**
   * A digest of what a page draws: its content stream and the encoded bytes of every image and
   * form it names, so two pages that print differently never digest the same.
   */
  private static String pageSha256(PDPage page) throws IOException {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      try (var contents = page.getContents()) {
        digest.update(contents.readAllBytes());
      }
      if (page.getResources() != null) {
        for (COSName name : page.getResources().getXObjectNames()) {
          var object = page.getResources().getXObject(name);
          if (object != null) {
            digest.update(name.getName().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            try (var raw = object.getCOSObject().createRawInputStream()) {
              digest.update(raw.readAllBytes());
            }
          }
        }
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable", e);
    }
  }

  /**
   * Maps a source page's crop box, shown upright after its own {@code /Rotate} turn of
   * {@code turn} degrees clockwise, into the placement: turned a quarter counter-clockwise when
   * the placement says so, and scaled to the placed size.
   */
  static AffineTransform placementTransform(Placement placement, PDRectangle crop, int turn,
      float uprightWidth, float uprightHeight) {
    AffineTransform at = new AffineTransform();
    at.translate(placement.x(), placement.y());
    float scale;
    if (placement.rotate()) {
      // Counter-clockwise onto portrait: the content's top goes to the left edge.
      at.translate(placement.width(), 0);
      at.rotate(Math.PI / 2);
      scale = placement.width() / uprightHeight;
    } else {
      scale = placement.width() / uprightWidth;
    }
    at.scale(scale, scale);
    // The source page's own clockwise turn, which a viewer applies when showing it.
    switch (turn) {
      case 90 -> {
        at.translate(0, crop.getWidth());
        at.rotate(-Math.PI / 2);
      }
      case 180 -> {
        at.translate(crop.getWidth(), crop.getHeight());
        at.rotate(Math.PI);
      }
      case 270 -> {
        at.translate(crop.getHeight(), 0);
        at.rotate(Math.PI / 2);
      }
      default -> {
        // Upright already.
      }
    }
    at.translate(-crop.getLowerLeftX(), -crop.getLowerLeftY());
    return at;
  }

  private PDDocument newDocument() {
    return new PDDocument(MemoryUsageSetting.setupMixed(PdfChecks.MAX_CACHE_HEAP_BYTES)
        .setTempDir(scratchDirectory.toFile()).streamCache);
  }

  private int save(PDDocument out, String title, Path output) throws IOException {
    if (options.standard() == PdfStandard.PDF_X_1A_2001) {
      PdfX1a.identify(out, title, options.outputCondition());
      PdfX1a.save(out, output);
    } else {
      out.getDocumentInformation().setTitle(title);
      out.save(output.toFile());
    }
    return out.getNumberOfPages();
  }

  /**
   * Fits content of the given natural size, in points, into the printable area.
   *
   * @param neverEnlarge whether the content may only be shrunk, for images whose natural size is
   *     one pixel per point
   */
  Placement place(float width, float height, boolean neverEnlarge) {
    boolean rotate = options.rotateLandscapePages() && width > height
        && pageBox.getWidth() < pageBox.getHeight();
    float contentWidth = rotate ? height : width;
    float contentHeight = rotate ? width : height;
    float margin = (float) (options.marginMillimetres() * POINTS_PER_MILLIMETRE);
    float printableWidth = pageBox.getWidth() - 2 * margin;
    float printableHeight = pageBox.getHeight() - 2 * margin;
    float scale = Math.min(printableWidth / contentWidth, printableHeight / contentHeight);
    if (neverEnlarge) {
      scale = Math.min(scale, 1f);
    }
    float placedWidth = Math.min(contentWidth * scale, printableWidth);
    float placedHeight = Math.min(contentHeight * scale, printableHeight);
    int dpi = options.resolutionDpi();
    return new Placement(rotate,
        (pageBox.getWidth() - placedWidth) / 2,
        (pageBox.getHeight() - placedHeight) / 2,
        placedWidth,
        placedHeight,
        Math.max(1, (int) Math.floor(placedWidth / POINTS_PER_INCH * dpi)),
        Math.max(1, (int) Math.floor(placedHeight / POINTS_PER_INCH * dpi)));
  }

  private void addPage(PDDocument out, BufferedImage source, Placement placement, boolean jpeg)
      throws IOException {
    BufferedImage prepared = prepare(source, placement);
    Encoded encoded = encode(out, prepared, jpeg);
    PDPage page = new PDPage(new PDRectangle(pageBox.getWidth(), pageBox.getHeight()));
    page.setTrimBox(new PDRectangle(pageBox.getWidth(), pageBox.getHeight()));
    out.addPage(page);
    try (PDPageContentStream contents = new PDPageContentStream(out, page)) {
      // Name the image's content in the page's own content stream. Send-letter detects
      // duplicate letters by hashing page content streams alone, and without this every page of
      // the same layout would hash the same whatever its image showed.
      contents.addComment("image sha256 " + encoded.sha256());
      contents.drawImage(encoded.image(), placement.x(), placement.y(), placement.width(),
          placement.height());
    }
  }

  /**
   * Flattens onto white, applies the quarter turn, and downsamples to the placement's pixel
   * count when the image is denser than the resolution allows. Smaller images are left alone.
   */
  private static BufferedImage prepare(BufferedImage source, Placement placement) {
    int width = placement.rotate() ? source.getHeight() : source.getWidth();
    int height = placement.rotate() ? source.getWidth() : source.getHeight();
    BufferedImage upright = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = upright.createGraphics();
    try {
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, width, height);
      if (placement.rotate()) {
        // Counter-clockwise, as printer drivers turn landscape: the top goes to the left edge.
        g.translate(0, height);
        g.rotate(-Math.PI / 2);
      }
      g.drawImage(source, 0, 0, null);
    } finally {
      g.dispose();
    }
    if (width <= placement.pixelWidth() && height <= placement.pixelHeight()) {
      return upright;
    }
    return downsample(upright, placement.pixelWidth(), placement.pixelHeight());
  }

  /** Halves repeatedly, then scales the remainder bicubically, which avoids aliasing. */
  private static BufferedImage downsample(BufferedImage image, int width, int height) {
    BufferedImage current = image;
    while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
      current = scale(current, current.getWidth() / 2, current.getHeight() / 2,
          RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }
    if (current.getWidth() == width && current.getHeight() == height) {
      return current;
    }
    return scale(current, width, height, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
  }

  private static BufferedImage scale(BufferedImage image, int width, int height,
      Object interpolation) {
    BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = scaled.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.drawImage(image, 0, 0, width, height, null);
    } finally {
      g.dispose();
    }
    return scaled;
  }

  /**
   * Separates an opaque RGB image into DeviceCMYK or DeviceGray samples. The
   * CMYK separation is the neutral formula: K carries the darkness common to all channels, so
   * black and grey print on the black plate alone.
   */
  private record Encoded(PDImageXObject image, String sha256) {
  }

  private Encoded encode(PDDocument out, BufferedImage image, boolean jpeg) throws IOException {
    int width = image.getWidth();
    int height = image.getHeight();
    boolean cmyk = options.colour() == PrintColour.CMYK;
    int components = cmyk ? 4 : 1;
    byte[] samples = new byte[width * height * components];
    int[] row = new int[width];
    int offset = 0;
    for (int y = 0; y < height; y++) {
      image.getRGB(0, y, width, 1, row, 0, width);
      for (int x = 0; x < width; x++) {
        int r = (row[x] >> 16) & 0xFF;
        int g = (row[x] >> 8) & 0xFF;
        int b = row[x] & 0xFF;
        if (cmyk) {
          int max = Math.max(r, Math.max(g, b));
          samples[offset++] = (byte) (max == 0 ? 0 : (max - r) * 255 / max);
          samples[offset++] = (byte) (max == 0 ? 0 : (max - g) * 255 / max);
          samples[offset++] = (byte) (max == 0 ? 0 : (max - b) * 255 / max);
          samples[offset++] = (byte) (255 - max);
        } else {
          samples[offset++] = (byte) ((299 * r + 587 * g + 114 * b + 500) / 1000);
        }
      }
    }
    PDStream stream = new PDStream(out, new ByteArrayInputStream(samples), COSName.FLATE_DECODE);
    if (jpeg || options.compactImages()) {
      byte[] compressed = jpeg(samples, width, height, components);
      if (compressed.length < stream.getCOSObject().getLength()) {
        try (var raw = stream.getCOSObject().createRawOutputStream()) {
          raw.write(compressed);
        }
        stream.getCOSObject().setItem(COSName.FILTER, COSName.DCT_DECODE);
      }
    }
    PDImageXObject encoded = new PDImageXObject(stream, null);
    encoded.setWidth(width);
    encoded.setHeight(height);
    encoded.setBitsPerComponent(8);
    PDColorSpace colorSpace = cmyk ? PDDeviceCMYK.INSTANCE : PDDeviceGray.INSTANCE;
    encoded.setColorSpace(colorSpace);
    return new Encoded(encoded, sha256(samples));
  }

  /** Encode the existing printer separations directly, without another colour conversion. */
  private static byte[] jpeg(byte[] samples, int width, int height, int components)
      throws IOException {
    int[] bands = components == 4 ? new int[]{0, 1, 2, 3} : new int[]{0};
    Raster raster = Raster.createInterleavedRaster(new DataBufferByte(samples, samples.length),
        width, height, width * components, components, bands, null);
    ImageWriter writer = ImageIO.getImageWritersByFormatName("JPEG").next();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (var output = new MemoryCacheImageOutputStream(bytes)) {
      writer.setOutput(output);
      ImageWriteParam params = writer.getDefaultWriteParam();
      params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      params.setCompressionQuality(0.85f);
      writer.write(null, new IIOImage(raster, null, null), params);
    } finally {
      writer.dispose();
    }
    return bytes.toByteArray();
  }

  private static String sha256(byte[] samples) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(samples));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable", e);
    }
  }

  /**
   * Where content goes on the output page, in points from the bottom left, and the pixel size it
   * prints at the configured resolution.
   *
   * @param rotate whether the content is turned a quarter counter-clockwise
   */
  record Placement(boolean rotate, float x, float y, float width, float height,
      int pixelWidth, int pixelHeight) {

    /**
     * The largest whole subsampling factor that still leaves at least the placement's pixel
     * count, so decoding a huge image never holds more pixels than are needed.
     */
    int subsamplingFor(int sourceWidth, int sourceHeight) {
      int across = rotate ? pixelHeight : pixelWidth;
      int down = rotate ? pixelWidth : pixelHeight;
      return Math.max(1, Math.min(sourceWidth / across, sourceHeight / down));
    }
  }
}
