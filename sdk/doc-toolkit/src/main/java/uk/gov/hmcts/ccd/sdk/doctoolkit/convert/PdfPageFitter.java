package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSStream;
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
   * @param name the source's name, for failures
   * @throws ConversionException with {@link Reason#INVALID_CONTENT} if a page's content or a
   *     form's fields cannot be read
   */
  static int fit(PDDocument source, String name, PrintOptions options, Path scratchDirectory,
      Path output) throws ConversionException, IOException {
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
          out.addPage(fitted(out, source, page, layout, options));
        } catch (IOException e) {
          // Reading the source, not local disk: the page's content is damaged.
          throw new ConversionException(Reason.INVALID_CONTENT,
              name + ": page " + number + " could not be fitted: " + e, e);
        }
      }
      out.getDocumentInformation().setTitle(source.getDocumentInformation().getTitle());
      out.save(output.toFile());
      return out.getNumberOfPages();
    }
  }

  private static PDPage fitted(PDDocument out, PDDocument source, PDPage page,
      PrintRenderer layout, PrintOptions options) throws IOException {
    PDRectangle crop = page.getCropBox();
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
    List<PDAnnotation> annotations = page.getAnnotations();
    try (PDPageContentStream contents = new PDPageContentStream(out, fitted)) {
      // Send-letter tells letters apart by their pages' outer content streams alone, which here
      // differ only in geometry: name what the page draws, or different evidence of the same
      // size would be dropped as a duplicate.
      contents.addComment("page sha256 " + digest(page, annotations));
      contents.saveGraphicsState();
      contents.addRect(placement.x(), placement.y(), placement.width(), placement.height());
      contents.clip();
      contents.transform(new Matrix(toPrintedArea(placement, crop, rotation, shownWidth,
          shownHeight)));
      contents.drawForm(content);
      for (PDAnnotation annotation : annotations) {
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

  /**
   * A SHA-256 of everything the page draws: its boxes, rotation, content, resources and
   * annotations, followed through every object they refer to. Streams contribute their bytes
   * as stored, so nothing is decoded. Dictionary keys are taken in order and an object met again
   * is named by when it was first met, so the same page always gives the same digest.
   */
  private static String digest(PDPage page, List<PDAnnotation> annotations)
      throws IOException {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      Map<COSBase, Integer> seen = new IdentityHashMap<>();
      update(digest, page.getCropBox().getCOSArray(), seen);
      update(digest, page.getMediaBox().getCOSArray(), seen);
      text(digest, "rotate " + page.getRotation());
      update(digest, page.getCOSObject().getItem(COSName.CONTENTS), seen);
      update(digest, page.getResources() == null ? null : page.getResources().getCOSObject(),
          seen);
      update(digest, page.getCOSObject().getItem(COSName.GROUP), seen);
      for (PDAnnotation annotation : annotations) {
        update(digest, annotation.getCOSObject(), seen);
      }
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable", e);
    }
  }

  private static void update(MessageDigest digest, COSBase value, Map<COSBase, Integer> seen)
      throws IOException {
    COSBase object = value instanceof COSObject reference ? reference.getObject() : value;
    if (object == null) {
      text(digest, "null");
      return;
    }
    if (!(object instanceof COSDictionary) && !(object instanceof COSArray)) {
      text(digest, object.getClass().getSimpleName() + " " + object);
      return;
    }
    Integer first = seen.get(object);
    if (first != null) {
      text(digest, "seen " + first);
      return;
    }
    seen.put(object, seen.size());
    if (object instanceof COSArray array) {
      text(digest, "array " + array.size());
      for (int i = 0; i < array.size(); i++) {
        update(digest, array.get(i), seen);
      }
      return;
    }
    COSDictionary dictionary = (COSDictionary) object;
    List<COSName> keys = new ArrayList<>(dictionary.keySet());
    keys.sort(null);
    text(digest, "dictionary " + keys.size());
    for (COSName key : keys) {
      text(digest, "/" + key.getName());
      if (COSName.PARENT.equals(key) || COSName.P.equals(key)) {
        // Up to the page tree or the page: not what is drawn.
        continue;
      }
      update(digest, dictionary.getItem(key), seen);
    }
    if (dictionary instanceof COSStream stream) {
      text(digest, "stream");
      try (InputStream in = stream.createRawInputStream()) {
        byte[] buffer = new byte[8192];
        for (int read = in.read(buffer); read != -1; read = in.read(buffer)) {
          digest.update(buffer, 0, read);
        }
      }
    }
  }

  private static void text(MessageDigest digest, String text) {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    for (int shift = 24; shift >= 0; shift -= 8) {
      digest.update((byte) (bytes.length >>> shift));
    }
    digest.update(bytes);
  }
}
