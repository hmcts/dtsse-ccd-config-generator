package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDButton;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDPushButton;
import org.apache.pdfbox.pdmodel.interactive.form.PDSignatureField;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.apache.pdfbox.pdmodel.interactive.form.PDVariableText;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException.Reason;

/** Prepare the in-memory print copy before either fitting or rasterising it. */
final class PrintAnnotations {
  private PrintAnnotations() {
  }

  /**
   * Draws the appearances of filled-in fields that lack one. A field PDFBox cannot draw keeps
   * whatever appearance it has: {@link #checkPage} then rejects it only if its value would be lost.
   */
  static void prepare(PDDocument source) {
    PDAcroForm form = source.getDocumentCatalog().getAcroForm(null);
    if (form == null) {
      return;
    }
    boolean refreshAll = form.getNeedAppearances();
    for (PDField field : form.getFieldTree()) {
      // PDFBox redraws every widget of a field: never overwrite a sibling's saved artwork, and
      // never draw a password, which viewers mask.
      if (!(field instanceof PDVariableText) || isPassword(field) || !hasContent(field, null)) {
        continue;
      }
      List<PDAnnotationWidget> widgets = field.getWidgets();
      if (widgets.stream().anyMatch(PrintAnnotations::prints)
          && (refreshAll || widgets.stream().allMatch(w -> w.getNormalAppearanceStream() == null))) {
        try {
          form.refreshAppearances(List.of(field));
        } catch (IOException | RuntimeException e) {
          // For example a value outside the field font's encoding: keep the saved appearance.
        }
      }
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

  /**
   * Rejects a printable mark that would otherwise silently disappear. Marks with nothing of their
   * own to print (hyperlinks, unticked boxes, unsigned signature fields, empty or password
   * fields) are left as they are.
   */
  static void checkPage(PDDocument source, PDPage page, String name, int number)
      throws ConversionException {
    String location = name + ": page " + number;
    String detail = location;
    try {
      Map<COSDictionary, PDField> fields = null;
      for (PDAnnotation annotation : page.getAnnotations()) {
        if (!prints(annotation) || annotation instanceof PDAnnotationLink) {
          continue;
        }
        detail = location + " printable " + annotation.getSubtype();
        if (drawable(annotation)) {
          continue;
        }
        if (annotation instanceof PDAnnotationWidget widget) {
          if (fields == null) {
            fields = fieldsByWidget(source);
          }
          PDField field = fields.get(widget.getCOSObject());
          if (field == null || isPassword(field) || !hasContent(field, widget)) {
            continue;
          }
        } else if (annotation.getNormalAppearanceStream() == null) {
          annotation.constructAppearances(source);
          if (drawable(annotation)) {
            continue;
          }
        }
        throw new ConversionException(Reason.INVALID_CONTENT, detail + " has no usable appearance");
      }
    } catch (IOException | RuntimeException e) {
      throw new ConversionException(Reason.INVALID_CONTENT,
          detail + ": could not prepare annotations for print", e);
    }
  }

  /** Whether the annotation has an appearance with an area to draw into its rectangle. */
  static boolean drawable(PDAnnotation annotation) {
    PDAppearanceStream appearance = annotation.getNormalAppearanceStream();
    PDRectangle rect = annotation.getRectangle();
    return appearance != null && appearance.getBBox() != null && rect != null
        && rect.getWidth() > 0 && rect.getHeight() > 0
        && !appearance.getBBox().transform(appearance.getMatrix()).getBounds2D().isEmpty();
  }

  /** Whether the field, or this widget of it, shows something on paper. */
  private static boolean hasContent(PDField field, PDAnnotationWidget widget) {
    if (field instanceof PDPushButton) {
      return false;
    }
    if (field instanceof PDButton) {
      // A box or radio button shows only when on; off needs no appearance of its own.
      COSName state = widget == null ? null : widget.getAppearanceState();
      return state != null && !COSName.Off.equals(state);
    }
    if (field instanceof PDSignatureField signature) {
      return signature.getValue() != null;
    }
    if (field instanceof PDVariableText) {
      String value = field.getValueAsString();
      return value != null && !value.isEmpty();
    }
    return true;
  }

  private static boolean isPassword(PDField field) {
    return field instanceof PDTextField text && text.isPassword();
  }

  private static Map<COSDictionary, PDField> fieldsByWidget(PDDocument source) {
    Map<COSDictionary, PDField> fields = new HashMap<>();
    PDAcroForm form = source.getDocumentCatalog().getAcroForm(null);
    if (form != null) {
      for (PDField field : form.getFieldTree()) {
        for (PDAnnotationWidget widget : field.getWidgets()) {
          fields.put(widget.getCOSObject(), field);
        }
      }
    }
    return fields;
  }
}
