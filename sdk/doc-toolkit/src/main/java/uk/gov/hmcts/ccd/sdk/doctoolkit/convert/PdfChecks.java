package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType3Font;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

/**
 * Checks that a file is a PDF that can be opened and has pages.
 */
final class PdfChecks {
  static final long MAX_CACHE_HEAP_BYTES = 16L * 1024 * 1024;

  private static final int SIGNATURE_SCAN_BYTES = 1024;
  private static final byte[] SIGNATURE = {'%', 'P', 'D', 'F', '-'};

  private PdfChecks() {
  }

  /**
   * Requires a {@code %PDF-} signature in the first kilobyte, a parseable document that opens
   * without a password, and at least one page. A document its author only restricted, such as
   * against editing or copying, is encrypted but opens without one, so it is usable.
   *
   * @param scratchDirectory where PDFBox may spill parsed content
   * @return the page count
   * @throws ConversionException with {@link Reason#INVALID_CONTENT} or {@link Reason#ENCRYPTED}
   */
  static int requireUsablePdf(Path file, Path scratchDirectory)
      throws ConversionException {
    try (PDDocument document = openUsablePdf(file, scratchDirectory)) {
      return document.getNumberOfPages();
    } catch (IOException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          "The PDF is corrupt or unreadable: it could not be closed", e);
    }
  }

  /**
   * Whether every font the document's pages, their forms and their annotations' appearances use is
   * embedded. Type 3 fonts are drawn by the document itself, so count as embedded.
   */
  static boolean allFontsEmbedded(PDDocument document) throws IOException {
    Set<COSBase> seen = new HashSet<>();
    for (PDPage page : document.getPages()) {
      if (!fontsEmbedded(page.getResources(), seen)) {
        return false;
      }
      for (PDAnnotation annotation : page.getAnnotations()) {
        PDAppearanceStream appearance = annotation.getNormalAppearanceStream();
        if (appearance != null && !fontsEmbedded(appearance.getResources(), seen)) {
          return false;
        }
      }
    }
    return true;
  }

  private static boolean fontsEmbedded(PDResources resources, Set<COSBase> seen)
      throws IOException {
    if (resources == null || !seen.add(resources.getCOSObject())) {
      return true;
    }
    for (COSName name : resources.getFontNames()) {
      PDFont font = resources.getFont(name);
      if (font instanceof PDType3Font type3) {
        if (!fontsEmbedded(type3.getResources(), seen)) {
          return false;
        }
      } else if (font != null && !font.isEmbedded()) {
        return false;
      }
    }
    for (COSName name : resources.getXObjectNames()) {
      if (resources.getXObject(name) instanceof PDFormXObject form
          && !fontsEmbedded(form.getResources(), seen)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Opens a PDF that passes {@link #requireUsablePdf}, for callers that go on to read it, so it is
   * parsed once. The caller closes it.
   */
  static PDDocument openUsablePdf(Path file, Path scratchDirectory) throws ConversionException {
    if (!hasPdfSignature(file)) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          "The source is not a PDF: no %PDF- signature in the first " + SIGNATURE_SCAN_BYTES
              + " bytes");
    }
    PDDocument document;
    try {
      document = load(file, scratchDirectory);
    } catch (InvalidPasswordException e) {
      throw new ConversionException(Reason.ENCRYPTED, "The PDF is password protected", e);
    } catch (IOException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          "The PDF is corrupt or unreadable: it could not be parsed", e);
    }
    try {
      if (document.getNumberOfPages() == 0) {
        throw new ConversionException(Reason.INVALID_CONTENT, "The PDF has no pages");
      }
      return document;
    } catch (ConversionException | RuntimeException e) {
      closeQuietly(document, e);
      throw e;
    }
  }

  private static void closeQuietly(PDDocument document, Exception failure) {
    try {
      document.close();
    } catch (IOException e) {
      failure.addSuppressed(e);
    }
  }

  static PDDocument load(Path file, Path scratchDirectory) throws IOException {
    MemoryUsageSetting memory = MemoryUsageSetting.setupMixed(MAX_CACHE_HEAP_BYTES)
        .setTempDir(scratchDirectory.toFile());
    return Loader.loadPDF(file.toFile(), memory.streamCache);
  }

  private static boolean hasPdfSignature(Path file) throws ConversionException {
    byte[] head = new byte[SIGNATURE_SCAN_BYTES];
    int read;
    try (InputStream in = Files.newInputStream(file)) {
      read = in.readNBytes(head, 0, head.length);
    } catch (IOException e) {
      throw new ConversionException(Reason.IO_FAILURE, "Could not read the source file", e);
    }
    for (int i = 0; i + SIGNATURE.length <= read; i++) {
      int j = 0;
      while (j < SIGNATURE.length && head[i + j] == SIGNATURE[j]) {
        j++;
      }
      if (j == SIGNATURE.length) {
        return true;
      }
    }
    return false;
  }
}
