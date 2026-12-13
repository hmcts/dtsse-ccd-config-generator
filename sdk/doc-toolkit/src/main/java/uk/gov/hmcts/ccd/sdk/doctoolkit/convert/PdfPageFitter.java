package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.util.Matrix;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.PrintRenderer.Placement;

/**
 * Fits each page of a PDF into the printable area of a print page without rendering it. The
 * page's own content, with its text, fonts, colours and images exactly as they are, is drawn as
 * one form, scaled to fit, centred, and turned when landscape, just as {@link PrintRenderer}
 * places a rendered page. Nothing is decoded or re-encoded: whatever the page holds reaches the
 * printer as it was given. Annotations that print, such as filled-in form fields and stamps,
 * are drawn on top, as a viewer prints them.
 */
final class PdfPageFitter {

  private PdfPageFitter() {
  }

  /**
   * Writes the fitted pages to {@code output}; returns the page count. The output refers to the
   * source's content, so {@code source} must stay open until this returns.
   *
   * @param sourceFile the file {@code source} was read from
   * @param name the source's name, for failures
   * @throws ConversionException with {@link Reason#INVALID_CONTENT} if a page's content or a
   *     form's fields cannot be read
   */
  static int fit(PDDocument source, Path sourceFile, String name, PrintOptions options,
      Path scratchDirectory, Path output) throws ConversionException, IOException {
    // Send-letter tells letters apart by their pages' outer content streams alone, which here
    // differ only in geometry: name the source and page each draws, or different evidence of the
    // same size would be dropped as a duplicate. The source's bytes decide everything a fitted
    // page shows, so nothing in them can be missed.
    String sourceDigest = sha256(sourceFile);
    PrintRenderer layout = new PrintRenderer(options, scratchDirectory);
    PDAcroForm form = source.getDocumentCatalog().getAcroForm(null);
    if (form != null && form.getNeedAppearances()) {
      // The form asks viewers to draw its fields' values; do so, as they would.
      try {
        form.refreshAppearances();
      } catch (IOException e) {
        throw new ConversionException(Reason.INVALID_CONTENT,
            name + ": its form fields could not be drawn: " + e, e);
      }
    }
    try (PDDocument out = new PDDocument(MemoryUsageSetting.setupMixed(
        PdfChecks.MAX_CACHE_HEAP_BYTES).setTempDir(scratchDirectory.toFile()).streamCache)) {
      // Optional content keeps its print visibility: without its definitions, a viewer would
      // print layers the source hides.
      out.getDocumentCatalog().getCOSObject().setItem(COSName.OCPROPERTIES,
          source.getDocumentCatalog().getCOSObject().getItem(COSName.OCPROPERTIES));
      int number = 0;
      for (PDPage page : source.getPages()) {
        number++;
        try {
          out.addPage(fitted(out, source, page, layout, options,
              sourceDigest + " page " + number));
        } catch (IOException e) {
          // Reading the source, not local disk: the page's content is damaged.
          throw new ConversionException(Reason.INVALID_CONTENT,
              name + ": page " + number + " could not be fitted: " + e, e);
        }
      }
      out.getDocumentInformation().setTitle(source.getDocumentInformation().getTitle());
      // The pages refer to the source's own objects, written as the source has them: a later
      // version's features (object streams, JPEG 2000, layers) need its version declared.
      float version = Math.max(out.getVersion(), source.getVersion());
      out.getDocument().setVersion(version);
      out.setVersion(version);
      save(out, name, output);
      return out.getNumberOfPages();
    }
  }

  /**
   * Saves the fitted pages. The source's objects are first read here, so a failure reading them
   * is damaged content; only a failure writing {@code output} is local disk trouble.
   */
  private static void save(PDDocument out, String name, Path output)
      throws ConversionException, IOException {
    try (OutputStream file = new LocalOutput(Files.newOutputStream(output))) {
      out.save(file);
    } catch (LocalWriteFailure e) {
      throw e.getCause();
    } catch (IOException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          name + ": its content could not be read: " + e, e);
    }
  }

  /** A write to local disk that failed. */
  private static final class LocalWriteFailure extends IOException {
    LocalWriteFailure(IOException cause) {
      super(cause);
    }

    @Override
    public synchronized IOException getCause() {
      return (IOException) super.getCause();
    }
  }

  /** Marks failures of the underlying stream, so they are not taken for damaged content. */
  private static final class LocalOutput extends FilterOutputStream {
    LocalOutput(OutputStream out) {
      super(out);
    }

    @Override
    public void write(int b) throws LocalWriteFailure {
      try {
        out.write(b);
      } catch (IOException e) {
        throw new LocalWriteFailure(e);
      }
    }

    @Override
    public void write(byte[] b, int off, int len) throws LocalWriteFailure {
      try {
        out.write(b, off, len);
      } catch (IOException e) {
        throw new LocalWriteFailure(e);
      }
    }

    @Override
    public void flush() throws LocalWriteFailure {
      try {
        out.flush();
      } catch (IOException e) {
        throw new LocalWriteFailure(e);
      }
    }

    @Override
    public void close() throws LocalWriteFailure {
      try {
        out.close();
      } catch (IOException e) {
        throw new LocalWriteFailure(e);
      }
    }
  }

  private static PDPage fitted(PDDocument out, PDDocument source, PDPage page,
      PrintRenderer layout, PrintOptions options, String identity) throws IOException {
    PDRectangle crop = page.getCropBox();
    if (!(crop.getWidth() > 0 && crop.getHeight() > 0)) {
      throw new IOException("its crop box " + crop + " has no area");
    }
    int rotation = page.getRotation();
    boolean quarterTurned = rotation % 180 != 0;
    float shownWidth = quarterTurned ? crop.getHeight() : crop.getWidth();
    float shownHeight = quarterTurned ? crop.getWidth() : crop.getHeight();
    final Placement placement = layout.place(shownWidth, shownHeight, false);

    PDFormXObject content = new PDFormXObject(out);
    try (InputStream in = page.getContents();
        OutputStream copy = content.getContentStream().createOutputStream(COSName.FLATE_DECODE)) {
      in.transferTo(copy);
    }
    content.setResources(page.getResources() == null ? new PDResources() : page.getResources());
    content.setBBox(crop);

    PDRectangle paper = new PDRectangle(
        (float) (options.pageSize().widthMillimetres() * PrintRenderer.POINTS_PER_MILLIMETRE),
        (float) (options.pageSize().heightMillimetres() * PrintRenderer.POINTS_PER_MILLIMETRE));
    PDPage fitted = new PDPage(paper);
    fitted.setTrimBox(paper);
    // How the page's content blends, if it has transparency, is the page's own.
    fitted.getCOSObject().setItem(COSName.GROUP, page.getCOSObject().getItem(COSName.GROUP));
    try (PDPageContentStream contents = new PDPageContentStream(out, fitted)) {
      contents.addComment("source sha256 " + identity);
      contents.saveGraphicsState();
      contents.addRect(placement.x(), placement.y(), placement.width(), placement.height());
      contents.clip();
      contents.transform(new Matrix(toPrintedArea(placement, crop, rotation, shownWidth,
          shownHeight)));
      contents.drawForm(content);
      for (PDAnnotation annotation : page.getAnnotations()) {
        drawAnnotation(contents, source, annotation);
      }
      contents.restoreGraphicsState();
    }
    return fitted;
  }

  /**
   * Maps the page's user space onto the placement: to the crop box's origin, through the page's
   * own rotation (clockwise, as viewers show it), a quarter turn counter-clockwise when the
   * placement turns landscape onto portrait, then scaled into the printable area.
   */
  private static AffineTransform toPrintedArea(Placement placement, PDRectangle crop,
      int rotation, float shownWidth, float shownHeight) {
    float uprightWidth = placement.rotate() ? shownHeight : shownWidth;
    float uprightHeight = placement.rotate() ? shownWidth : shownHeight;
    float scale = Math.min(placement.width() / uprightWidth,
        placement.height() / uprightHeight);
    AffineTransform transform =
        AffineTransform.getTranslateInstance(placement.x(), placement.y());
    transform.scale(scale, scale);
    if (placement.rotate()) {
      // Counter-clockwise: the top goes to the left edge.
      transform.concatenate(new AffineTransform(0, 1, -1, 0, shownHeight, 0));
    }
    float width = crop.getWidth();
    float height = crop.getHeight();
    switch (rotation) {
      case 90 -> transform.concatenate(new AffineTransform(0, -1, 1, 0, 0, width));
      case 180 -> transform.concatenate(new AffineTransform(-1, 0, 0, -1, width, height));
      case 270 -> transform.concatenate(new AffineTransform(0, 1, -1, 0, height, 0));
      default -> {
        // Upright.
      }
    }
    transform.translate(-crop.getLowerLeftX(), -crop.getLowerLeftY());
    return transform;
  }

  /**
   * Draws an annotation's appearance where a viewer prints it: its bounding box, transformed
   * by its matrix, fitted to the annotation's rectangle (PDF 32000-1, 12.5.5).
   */
  private static void drawAnnotation(PDPageContentStream contents, PDDocument source,
      PDAnnotation annotation) throws IOException {
    if (!annotation.isPrinted() || annotation.isHidden()) {
      return;
    }
    if (annotation.getNormalAppearanceStream() == null) {
      annotation.constructAppearances(source);
    }
    PDAppearanceStream appearance = annotation.getNormalAppearanceStream();
    PDRectangle rect = annotation.getRectangle();
    if (appearance == null || appearance.getBBox() == null || rect == null) {
      return;
    }
    Rectangle2D shape = appearance.getBBox().transform(appearance.getMatrix()).getBounds2D();
    if (shape.getWidth() <= 0 || shape.getHeight() <= 0) {
      return;
    }
    AffineTransform toRect =
        AffineTransform.getTranslateInstance(rect.getLowerLeftX(), rect.getLowerLeftY());
    toRect.scale(rect.getWidth() / shape.getWidth(), rect.getHeight() / shape.getHeight());
    toRect.translate(-shape.getX(), -shape.getY());
    // An annotation on a layer keeps the layer's visibility, for print as for view.
    PDPropertyList layer = annotation.getOptionalContent();
    if (layer != null) {
      contents.beginMarkedContent(COSName.OC, layer);
    }
    contents.saveGraphicsState();
    contents.transform(new Matrix(toRect));
    contents.drawForm(appearance);
    contents.restoreGraphicsState();
    if (layer != null) {
      contents.endMarkedContent();
    }
  }

  /** The SHA-256 of the file's bytes, as given. */
  private static String sha256(Path file) throws IOException {
    try (InputStream in = Files.newInputStream(file)) {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] buffer = new byte[64 * 1024];
      for (int read = in.read(buffer); read != -1; read = in.read(buffer)) {
        digest.update(buffer, 0, read);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable", e);
    }
  }
}
