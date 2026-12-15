package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDSimpleFont;
import org.apache.pdfbox.pdmodel.font.PDType3Font;
import org.apache.pdfbox.pdmodel.font.encoding.Encoding;
import org.apache.pdfbox.pdmodel.font.encoding.StandardEncoding;
import org.apache.pdfbox.pdmodel.font.encoding.WinAnsiEncoding;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.pattern.PDAbstractPattern;
import org.apache.pdfbox.pdmodel.graphics.pattern.PDTilingPattern;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.graphics.state.PDSoftMask;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

/**
 * Rejects fitted content that bulk print drops without an error. Fitting passes fonts and images
 * through for the printer to interpret; in a print test, bulk print left these blank or removed
 * letters from them while printing the rest of the page:
 *
 * <ul>
 *   <li>a font that is not embedded and whose encoding names glyphs outside Adobe's standard
 *       Latin set, such as Welsh {@code Wcircumflex}, Symbol's Greek, or any CID font: the
 *       printer's substitute font has no such glyph. Not embedded Latin text, such as Helvetica
 *       or Arial in WinAnsi, and ZapfDingbats, printed;</li>
 *   <li>a JPEG 2000 image, with or without transparency.</li>
 * </ul>
 */
final class PassThroughContent {
  private PassThroughContent() {
  }

  /**
   * Checks what the fitted page draws: the page's content and the appearances of the marks that
   * print, including the forms, patterns, soft masks and Type 3 glyphs they use.
   *
   * @throws ConversionException with {@link Reason#INVALID_CONTENT}
   */
  static void checkPage(PDPage page, String name, int number) throws ConversionException {
    String location = name + ": page " + number;
    Set<COSBase> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    try {
      check(page.getResources(), location, seen);
      for (PDAnnotation annotation : page.getAnnotations()) {
        if (PrintAnnotations.prints(annotation) && PrintAnnotations.drawable(annotation)) {
          PDAppearanceStream appearance = annotation.getNormalAppearanceStream();
          check(appearance.getResources(), location, seen);
        }
      }
    } catch (IOException | RuntimeException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          location + ": its fonts and images could not be read", e);
    }
  }

  private static void check(PDResources resources, String location, Set<COSBase> seen)
      throws IOException, ConversionException {
    if (resources == null || !seen.add(resources.getCOSObject())) {
      return;
    }
    for (COSName key : resources.getFontNames()) {
      PDFont font = resources.getFont(key);
      if (font == null) {
        continue;
      }
      if (font instanceof PDType3Font type3) {
        check(type3.getResources(), location, seen);
      } else if (!font.isEmbedded() && !substitutable(font)) {
        throw new ConversionException(Reason.INVALID_CONTENT, location + " uses the font "
            + font.getName() + ", which is not embedded and has characters bulk print cannot"
            + " substitute, so they would print blank");
      }
    }
    for (COSName key : resources.getXObjectNames()) {
      PDXObject object = resources.getXObject(key);
      if (object instanceof PDFormXObject form) {
        check(form.getResources(), location, seen);
      } else if (object instanceof PDImageXObject image) {
        checkImage(image, location, seen);
      }
    }
    for (COSName key : resources.getPatternNames()) {
      PDAbstractPattern pattern = resources.getPattern(key);
      if (pattern instanceof PDTilingPattern tiling) {
        check(tiling.getResources(), location, seen);
      }
    }
    for (COSName key : resources.getExtGStateNames()) {
      PDExtendedGraphicsState state = resources.getExtGState(key);
      PDSoftMask mask = state == null ? null : state.getSoftMask();
      if (mask != null && mask.getGroup() != null) {
        check(mask.getGroup().getResources(), location, seen);
      }
    }
  }

  private static void checkImage(PDImageXObject image, String location, Set<COSBase> seen)
      throws IOException, ConversionException {
    if (!seen.add(image.getCOSObject())) {
      return;
    }
    if (image.getStream().getFilters().contains(COSName.JPX_DECODE)) {
      throw new ConversionException(Reason.INVALID_CONTENT, location
          + " has a JPEG 2000 image, which bulk print does not print");
    }
    if (image.getSoftMask() != null) {
      checkImage(image.getSoftMask(), location, seen);
    }
    if (image.getMask() != null) {
      checkImage(image.getMask(), location, seen);
    }
  }

  /**
   * Whether a printer can stand in its own font for this one: a simple font whose every code
   * names a glyph in Adobe's standard Latin set, or ZapfDingbats, which printers carry.
   */
  private static boolean substitutable(PDFont font) {
    String base = font.getName() == null ? "" : font.getName().replaceFirst("^[A-Z]{6}\\+", "");
    if (base.equals("ZapfDingbats")) {
      return true;
    }
    if (!(font instanceof PDSimpleFont simple)) {
      return false;
    }
    Encoding encoding = simple.getEncoding();
    if (encoding == null) {
      return false;
    }
    return encoding.getCodeToNameMap().values().stream()
        .allMatch(glyph -> glyph.equals(".notdef") || StandardEncoding.INSTANCE.contains(glyph)
            || WinAnsiEncoding.INSTANCE.contains(glyph)
            // Acrobat's form font, Helv, is in PDFDocEncoding: its one name outside both.
            || glyph.equals("minus"));
  }
}
