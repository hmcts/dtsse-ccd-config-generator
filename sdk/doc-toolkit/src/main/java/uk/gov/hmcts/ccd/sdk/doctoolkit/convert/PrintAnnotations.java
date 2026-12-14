package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDVariableText;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

/** Prepare the in-memory print copy before either fitting or rasterising it. */
final class PrintAnnotations {
  private PrintAnnotations() {
  }

  static void prepare(PDDocument source, String name) throws ConversionException {
    PDAcroForm form = source.getDocumentCatalog().getAcroForm(null);
    if (form == null) {
      return;
    }
    try {
      if (form.getNeedAppearances()) {
        form.refreshAppearances();
      } else {
        // Some form fillers write the value but neither an appearance nor NeedAppearances.
        // PDFBox redraws every widget of a field. Never overwrite a sibling's saved artwork.
        List<PDField> missing = new ArrayList<>();
        for (PDField field : form.getFieldTree()) {
          if (field instanceof PDVariableText) {
            List<PDAnnotationWidget> widgets = field.getWidgets();
            if (widgets.stream().anyMatch(PrintAnnotations::prints)
                && widgets.stream().allMatch(w -> w.getNormalAppearanceStream() == null)) {
              missing.add(field);
            }
          }
        }
        if (!missing.isEmpty()) {
          form.refreshAppearances(missing);
        }
      }
    } catch (IOException | RuntimeException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          name + ": could not draw form fields for print", e);
    }
  }

  static boolean prints(PDAnnotation annotation) {
    if (!annotation.isPrinted() || annotation.isHidden() || annotation instanceof PDAnnotationPopup) {
      return false;
    }
    // Invisible digital signature widgets commonly occupy a zero-area rectangle.
    PDRectangle rect = annotation.getRectangle();
    return !(annotation instanceof PDAnnotationWidget && rect != null
        && rect.getWidth() == 0 && rect.getHeight() == 0);
  }

  /** Reject a printable mark that would otherwise silently disappear. */
  static void checkPage(PDDocument source, PDPage page, String name, int number)
      throws ConversionException {
    String location = name + ": page " + number;
    String detail = location;
    try {
      for (PDAnnotation annotation : page.getAnnotations()) {
        if (!prints(annotation)) {
          continue;
        }
        detail = location + " printable " + annotation.getSubtype();
        if (annotation.getNormalAppearanceStream() == null) {
          annotation.constructAppearances(source);
        }
        PDAppearanceStream appearance = annotation.getNormalAppearanceStream();
        PDRectangle rect = annotation.getRectangle();
        if (appearance == null || appearance.getBBox() == null || rect == null
            || rect.getWidth() <= 0 || rect.getHeight() <= 0
            || appearance.getBBox().transform(appearance.getMatrix()).getBounds2D().isEmpty()) {
          throw new ConversionException(Reason.INVALID_CONTENT, detail + " has no usable appearance");
        }
      }
    } catch (IOException | RuntimeException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          detail + ": could not prepare annotations for print", e);
    }
  }
}
