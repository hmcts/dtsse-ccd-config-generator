package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.contentstream.operator.state.SetGraphicsStateParameters;
import org.apache.pdfbox.contentstream.operator.state.SetMatrix;
import org.apache.pdfbox.contentstream.operator.text.BeginText;
import org.apache.pdfbox.contentstream.operator.text.EndText;
import org.apache.pdfbox.contentstream.operator.text.MoveText;
import org.apache.pdfbox.contentstream.operator.text.MoveTextSetLeading;
import org.apache.pdfbox.contentstream.operator.text.NextLine;
import org.apache.pdfbox.contentstream.operator.text.SetCharSpacing;
import org.apache.pdfbox.contentstream.operator.text.SetFontAndSize;
import org.apache.pdfbox.contentstream.operator.text.SetTextHorizontalScaling;
import org.apache.pdfbox.contentstream.operator.text.SetTextLeading;
import org.apache.pdfbox.contentstream.operator.text.SetTextRenderingMode;
import org.apache.pdfbox.contentstream.operator.text.SetTextRise;
import org.apache.pdfbox.contentstream.operator.text.SetWordSpacing;
import org.apache.pdfbox.contentstream.operator.text.ShowText;
import org.apache.pdfbox.contentstream.operator.text.ShowTextAdjusted;
import org.apache.pdfbox.contentstream.operator.text.ShowTextLine;
import org.apache.pdfbox.contentstream.operator.text.ShowTextLineAndSpace;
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
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.util.Matrix;
import org.apache.pdfbox.util.Vector;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

/**
 * Rejects fitted content that bulk print drops or garbles without an error. Fitting passes fonts
 * and images through for the printer to interpret; in print tests, bulk print got these wrong
 * while printing the rest of the page:
 *
 * <ul>
 *   <li>visible text in a font that is not embedded, where the character drawn is outside the
 *       Latin set the printer's substitute fonts carry, such as Welsh {@code Wcircumflex} or any
 *       character of a CID font: it printed blank. Only characters actually drawn count, and
 *       invisible text, such as a scan's OCR layer, does not. Symbol is allowed: its Greek
 *       letters and signs printed blank, but losing a unit sign is better than losing the
 *       whole evidence. ZapfDingbats ticks printed;</li>
 *   <li>a greyscale JPEG 2000 image whose PDF dictionary has no colour space: it printed in a
 *       third of its width beside a black slab;</li>
 *   <li>a JPEG 2000 image with transparency inside it ({@code SMaskInData}): it printed blank;</li>
 *   <li>a JPEG 2000 image of more than 8 bits a component, which was not seen to print.</li>
 * </ul>
 *
 * <p>Ordinary JPEG 2000, colour or greyscale with its colour space given, printed correctly.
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
      VisibleText text = new VisibleText();
      text.processPage(page);
      checkImages(page.getResources(), location, seen);
      for (PDAnnotation annotation : page.getAnnotations()) {
        if (PrintAnnotations.prints(annotation) && PrintAnnotations.drawable(annotation)) {
          PDAppearanceStream appearance = annotation.getNormalAppearanceStream();
          text.showAnnotation(annotation);
          checkImages(appearance.getResources(), location, seen);
        }
      }
      if (text.blankFont != null) {
        throw new ConversionException(Reason.INVALID_CONTENT, location + " uses the font "
            + text.blankFont + ", which is not embedded and draws characters bulk print cannot"
            + " substitute, so they would print blank");
      }
    } catch (IOException | RuntimeException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          location + ": its fonts and images could not be read", e);
    }
  }

  /** Follows the text a page draws and notes the first visible glyph that would print blank. */
  private static final class VisibleText extends PDFStreamEngine {
    private String blankFont;

    VisibleText() {
      addOperator(new BeginText(this));
      addOperator(new EndText(this));
      addOperator(new SetFontAndSize(this));
      addOperator(new SetTextRenderingMode(this));
      addOperator(new ShowText(this));
      addOperator(new ShowTextAdjusted(this));
      addOperator(new ShowTextLine(this));
      addOperator(new ShowTextLineAndSpace(this));
      addOperator(new MoveText(this));
      addOperator(new MoveTextSetLeading(this));
      addOperator(new NextLine(this));
      addOperator(new SetTextLeading(this));
      addOperator(new SetCharSpacing(this));
      addOperator(new SetWordSpacing(this));
      addOperator(new SetTextHorizontalScaling(this));
      addOperator(new SetTextRise(this));
      addOperator(new SetMatrix(this));
      addOperator(new Save(this));
      addOperator(new Restore(this));
      addOperator(new Concatenate(this));
      addOperator(new SetGraphicsStateParameters(this));
      addOperator(new DrawObject(this));
    }

    @Override
    protected void showGlyph(Matrix textRenderingMatrix, PDFont font, int code,
        Vector displacement) throws IOException {
      RenderingMode mode = getGraphicsState().getTextState().getRenderingMode();
      boolean visible = mode.isFill() || mode.isStroke();
      if (blankFont == null && visible && !(font instanceof PDType3Font) && !font.isEmbedded()
          && !substitutes(font, code)) {
        blankFont = font.getName();
      }
      super.showGlyph(textRenderingMatrix, font, code, displacement);
    }
  }

  /**
   * Whether a printer can stand in its own font for this glyph: a character in Adobe's standard
   * Latin set, or any glyph of ZapfDingbats, which printers carry, or Symbol.
   */
  private static boolean substitutes(PDFont font, int code) {
    String base = font.getName() == null ? "" : font.getName().replaceFirst("^[A-Z]{6}\\+", "");
    if (base.equals("ZapfDingbats") || base.equals("Symbol") || base.equals("SymbolMT")) {
      return true;
    }
    if (!(font instanceof PDSimpleFont simple)) {
      return false;
    }
    Encoding encoding = simple.getEncoding();
    if (encoding == null) {
      return false;
    }
    String glyph = encoding.getName(code);
    return glyph.equals(".notdef") || StandardEncoding.INSTANCE.contains(glyph)
        || WinAnsiEncoding.INSTANCE.contains(glyph)
        // Acrobat's form font, Helv, is in PDFDocEncoding: its one name outside both.
        || glyph.equals("minus")
        || latin1(glyph);
  }

  /**
   * A {@code uniXXXX} name for a character in Latin-1, such as the soft hyphen uni00AD.
   */
  private static boolean latin1(String glyph) {
    if (!glyph.matches("uni00[0-9A-Fa-f]{2}")) {
      return false;
    }
    int character = Integer.parseInt(glyph.substring(3), 16);
    return character >= 0x20 && character != 0x7F && (character < 0x80 || character >= 0xA0);
  }

  private static void checkImages(PDResources resources, String location, Set<COSBase> seen)
      throws IOException, ConversionException {
    if (resources == null || !seen.add(resources.getCOSObject())) {
      return;
    }
    for (COSName key : resources.getFontNames()) {
      PDFont font = resources.getFont(key);
      if (font instanceof PDType3Font type3) {
        checkImages(type3.getResources(), location, seen);
      }
    }
    for (COSName key : resources.getXObjectNames()) {
      PDXObject object = resources.getXObject(key);
      if (object instanceof PDFormXObject form) {
        checkImages(form.getResources(), location, seen);
      } else if (object instanceof PDImageXObject image) {
        checkImage(image, location, seen);
      }
    }
    for (COSName key : resources.getPatternNames()) {
      PDAbstractPattern pattern = resources.getPattern(key);
      if (pattern instanceof PDTilingPattern tiling) {
        checkImages(tiling.getResources(), location, seen);
      }
    }
    for (COSName key : resources.getExtGStateNames()) {
      PDExtendedGraphicsState state = resources.getExtGState(key);
      PDSoftMask mask = state == null ? null : state.getSoftMask();
      if (mask != null && mask.getGroup() != null) {
        checkImages(mask.getGroup().getResources(), location, seen);
      }
    }
  }

  private static void checkImage(PDImageXObject image, String location, Set<COSBase> seen)
      throws IOException, ConversionException {
    if (!seen.add(image.getCOSObject())) {
      return;
    }
    if (image.getStream().getFilters().contains(COSName.JPX_DECODE)) {
      String problem = jpeg2000Problem(image);
      if (problem != null) {
        throw new ConversionException(Reason.INVALID_CONTENT,
            location + " has a JPEG 2000 image " + problem + ", which bulk print does not print");
      }
    }
    if (image.getSoftMask() != null) {
      checkImage(image.getSoftMask(), location, seen);
    }
    if (image.getMask() != null) {
      checkImage(image.getMask(), location, seen);
    }
  }

  /** What about a JPEG 2000 image bulk print gets wrong, or null if it prints. */
  private static String jpeg2000Problem(PDImageXObject image) throws IOException {
    if (image.getCOSObject().getInt(COSName.SMASK_IN_DATA, 0) != 0) {
      return "with transparency inside it";
    }
    int[] header;
    List<String> stopAt = List.of(COSName.JPX_DECODE.getName());
    try (InputStream in = image.getStream().createInputStream(stopAt)) {
      header = Jpeg2000Header.read(in);
    }
    if (header == null) {
      return "whose header cannot be read";
    }
    int components = header[0];
    int bits = header[1];
    if (bits > 8) {
      return "of " + bits + " bits a component";
    }
    if (components == 1 && !image.getCOSObject().containsKey(COSName.COLORSPACE)) {
      return "in greyscale with no colour space";
    }
    return null;
  }

  /**
   * Reads the number of components and the largest bit depth from a JPEG 2000 image: the JP2
   * file's image header box, or a bare codestream's SIZ marker.
   */
  static final class Jpeg2000Header {
    private static final int JP2H = 0x6A703268;
    private static final int IHDR = 0x69686472;
    private static final int JP2C = 0x6A703263;

    private Jpeg2000Header() {
    }

    /** {components, bits}, or null if neither header is found. */
    static int[] read(InputStream raw) throws IOException {
      DataInputStream in = new DataInputStream(raw);
      try {
        int first = in.readInt();
        if ((first >>> 16) == 0xFF4F) {
          return codestream(in, first & 0xFFFF);
        }
        return boxes(in, first, Long.MAX_VALUE);
      } catch (EOFException e) {
        return null;
      }
    }

    /**
     * After SOC: SIZ is the first marker. {@code marker} is the 2 bytes already read.
     */
    private static int[] codestream(DataInputStream in, int marker) throws IOException {
      if (marker != 0xFF51) {
        return null;
      }
      in.readUnsignedShort(); // Lsiz
      in.readUnsignedShort(); // Rsiz
      in.skipNBytes(32);
      int components = in.readUnsignedShort();
      int bits = 0;
      for (int i = 0; i < components; i++) {
        bits = Math.max(bits, (in.readUnsignedByte() & 0x7F) + 1);
        in.skipNBytes(2);
      }
      return new int[] {components, bits};
    }

    /**
     * Walks boxes, reading the first box's length from {@code firstLength}.
     */
    private static int[] boxes(DataInputStream in, int firstLength, long limit) throws IOException {
      long left = limit;
      long length = firstLength & 0xFFFFFFFFL;
      boolean first = true;
      while (left > 0) {
        if (!first) {
          length = in.readInt() & 0xFFFFFFFFL;
        }
        first = false;
        int type = in.readInt();
        long header = 8;
        if (length == 1) {
          length = in.readLong();
          header = 16;
        }
        if (type == JP2C) {
          return codestreamAfterSoc(in);
        }
        if (type == IHDR) {
          in.skipNBytes(8);
          int components = in.readUnsignedShort();
          int bits = in.readUnsignedByte();
          return new int[] {components, bits == 0xFF ? 99 : (bits & 0x7F) + 1};
        }
        if (type == JP2H) {
          return boxes(in, in.readInt(), length == 0 ? Long.MAX_VALUE : length - header);
        }
        if (length == 0) {
          return null;
        }
        in.skipNBytes(length - header);
        left -= length;
      }
      return null;
    }

    private static int[] codestreamAfterSoc(DataInputStream in) throws IOException {
      if (in.readUnsignedShort() != 0xFF4F) {
        return null;
      }
      return codestream(in, in.readUnsignedShort());
    }
  }
}
