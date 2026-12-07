package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.contentstream.operator.state.SetGraphicsStateParameters;
import org.apache.pdfbox.contentstream.operator.state.SetMatrix;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;

/**
 * How densely a page draws its images: the highest pixels per inch of any image, at the size the
 * page draws it, in the page's own units. Inline images are not counted.
 */
final class ImageDensity extends PDFStreamEngine {

  private float max;

  private ImageDensity() {
    addOperator(new Concatenate(this));
    addOperator(new DrawObject(this));
    addOperator(new SetGraphicsStateParameters(this));
    addOperator(new Save(this));
    addOperator(new Restore(this));
    addOperator(new SetMatrix(this));
  }

  /** The highest pixels per inch of any image the page draws; 0 when it draws none. */
  static float maxPixelsPerInch(PDPage page) throws IOException {
    ImageDensity density = new ImageDensity();
    density.processPage(page);
    return density.max;
  }

  @Override
  protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
    if ("Do".equals(operator.getName()) && !operands.isEmpty()
        && operands.get(0) instanceof COSName name) {
      PDXObject object = getResources().getXObject(name);
      if (object instanceof PDImageXObject image) {
        Matrix ctm = getGraphicsState().getCurrentTransformationMatrix();
        float widthInches = Math.abs(ctm.getScalingFactorX()) / PrintRenderer.POINTS_PER_INCH;
        float heightInches = Math.abs(ctm.getScalingFactorY()) / PrintRenderer.POINTS_PER_INCH;
        if (widthInches > 0 && heightInches > 0) {
          max = Math.max(max, Math.max(image.getWidth() / widthInches,
              image.getHeight() / heightInches));
        }
        return;
      }
      if (object instanceof PDFormXObject) {
        super.processOperator(operator, operands);
        return;
      }
    }
    super.processOperator(operator, operands);
  }
}
