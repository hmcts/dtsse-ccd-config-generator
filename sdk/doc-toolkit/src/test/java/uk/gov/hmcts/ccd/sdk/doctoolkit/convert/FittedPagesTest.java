package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.color.PDColor;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceGray;
import org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentGroup;
import org.apache.pdfbox.pdmodel.graphics.optionalcontent.PDOptionalContentProperties;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquare;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDSignatureField;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.PageDrawer;
import org.apache.pdfbox.rendering.PageDrawerParameters;
import org.apache.pdfbox.rendering.RenderDestination;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionWarning.Code;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.Fixtures;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.PrintFacts;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.SendLetterReplay;

/**
 * Fitted PDF pages land on portrait print pages inside the margins, the same way up as
 * converted pages, with their content passed through rather than rendered.
 */
class FittedPagesTest {
  private static final float DPI = 72;
  /** The 20 mm bulk-print margin, in points, less a point for anti-aliasing. */
  private static final int MARGIN = (int) (20 * 72 / 25.4) - 1;

  @TempDir
  Path inputs;

  @TempDir
  Path work;

  private DocumentConverter converter;

  @BeforeEach
  void setUp() {
    converter = DocumentConverter.builder().tempDirectory(work).build();
  }

  /**
   * A block drawn in the source page's top-left corner, as stored, lands where a viewer shows
   * it, turned onto portrait as converted pages are: the top of a landscape page goes to the
   * left edge.
   */
  @ParameterizedTest(name = "{0} x {1}, /Rotate {2}: {3}")
  @CsvSource({
      "842, 595, 0, bottom-left",
      "595, 842, 90, top-left",
      "595, 842, 180, bottom-right",
      "842, 595, 270, bottom-left",
      "595, 842, 0, top-left"})
  void pagesLandTheSameWayUpAsConvertedPages(float width, float height, int rotation,
      String corner) throws Exception {
    Path source = cornerBlockPdf(new PDRectangle(width, height), null, rotation);

    BufferedImage fitted = firstPage(fit(source));
    BufferedImage converted = firstPage(convert(source));

    assertThat(inkiestCorner(fitted)).isEqualTo(corner);
    assertThat(inkiestCorner(converted)).isEqualTo(corner);
    assertMarginsBlank(fitted);
  }

  @Test
  void onlyTheCropBoxIsPrinted() throws Exception {
    Path source = cornerBlockPdf(new PDRectangle(800, 1000),
        new PDRectangle(100, 100, 595, 842), 0);

    BufferedImage fitted = firstPage(fit(source));

    assertThat(inkiestCorner(fitted)).isEqualTo("top-left");
    // The source fills its media box outside the crop box; none of it prints.
    assertMarginsBlank(fitted);
    assertThat(inkRatio(fitted)).isLessThan(0.1);
  }

  @Test
  void pagesKeepTheirTextAndTheLetterIsNotClaimedAsPdfX() throws Exception {
    try (ConvertedPdf letter = fit(Fixtures.mixedLayoutPdf(inputs));
        PDDocument document = Loader.loadPDF(letter.file().toFile())) {
      assertThat(letter.pageCount()).isEqualTo(4);
      for (PrintFacts.Page page : PrintFacts.pages(document).subList(0, 3)) {
        assertThat(page.widthMm()).isCloseTo(210, within(0.5));
        assertThat(page.heightMm()).isCloseTo(297, within(0.5));
        assertThat(page.hasText()).as("still text, not an image of it").isTrue();
        assertThat(page.images()).isEmpty();
      }
      assertThat(document.getDocumentInformation().getCOSObject().getString("GTS_PDFXVersion"))
          .isNull();
      assertThat(letter.warnings()).extracting(ConversionWarning::code)
          .contains(Code.STANDARD_NOT_CLAIMED);
      for (BufferedImage page : PrintFacts.render(letter.file(), DPI)) {
        assertMarginsBlank(page);
      }
    }
  }

  @Test
  void imagesPassThroughWithoutBeingDecoded() throws Exception {
    // Not a decodable JPEG 2000: the printer gets the bytes as they were, and nothing here
    // tries to read them.
    byte[] encoded = "an image only the printer decodes".getBytes(StandardCharsets.US_ASCII);
    Path source = inputs.resolve("jpx.pdf");
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      COSStream stream = document.getDocument().createCOSStream();
      try (OutputStream out = stream.createRawOutputStream()) {
        out.write(encoded);
      }
      stream.setItem(COSName.FILTER, COSName.JPX_DECODE);
      PDImageXObject image = new PDImageXObject(new PDStream(stream), null);
      image.setWidth(100);
      image.setHeight(100);
      image.setBitsPerComponent(8);
      image.setColorSpace(PDDeviceGray.INSTANCE);
      try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
        contents.drawImage(image, 100, 100, 300, 300);
      }
      document.save(source.toFile());
    }

    try (ConvertedPdf letter = fit(source);
        PDDocument document = Loader.loadPDF(letter.file().toFile())) {
      List<byte[]> images = rawImages(document.getPage(0).getResources());
      assertThat(images).singleElement().isEqualTo(encoded);
    }
  }

  // The rectangles are in points from the top left of the final A4 sheet. They exclude
  // labels, rules and field borders so a blank field cannot pass as a printed value.
  @ParameterizedTest(name = "{0} via {1} retains {2}")
  @CsvSource({
      "rotation, FIT, reversal on 19 June, 340, 313, 474, 348",
      "rotation, CONVERT, reversal on 19 June, 340, 313, 474, 348",
      "signature, FIT, delivery signature, 98, 328, 300, 392",
      "signature, CONVERT, delivery signature, 98, 328, 300, 392",
      "correction, FIT, correction to refusal of access, 90, 263, 431, 291",
      "correction, CONVERT, correction to refusal of access, 90, 263, 431, 291",
      "cancelled, FIT, cancellation of repayment plan, 307, 258, 493, 294",
      "cancelled, CONVERT, cancellation of repayment plan, 307, 258, 493, 294",
      "stamp, FIT, cancellation with local font, 307, 258, 493, 294",
      "missing, FIT, GBP 950 payment without saved appearance, 105, 293, 310, 317",
      "missing, CONVERT, GBP 950 payment without saved appearance, 105, 293, 310, 317",
      "normal, FIT, GBP 950 payment with saved appearance, 105, 293, 310, 317",
      "normal, CONVERT, GBP 950 payment with saved appearance, 105, 293, 310, 317"})
  void printedEvidenceRetainsItsMeaning(String fixture, Route route, String detail,
      int left, int top, int right, int bottom) throws Exception {
    BufferedImage page = printEvidence(fixture, route);
    assertThat(inkIn(page, left, top, right, bottom)).as(detail).isGreaterThan(100);
  }

  @Test
  void reversalDoesNotMoveToThe12JuneTransfer() throws Exception {
    BufferedImage page = printEvidence("rotation", Route.FIT);
    assertThat(inkIn(page, 260, 267, 410, 296)).as("12 June transfer must be unmarked").isZero();
  }

  /** A filled-in value that cannot be drawn would vanish from the print, so the part fails. */
  @ParameterizedTest
  @EnumSource(Route.class)
  void rejectsAFilledFieldThatCannotBeDrawn(Route route) throws Exception {
    Path pdf = formPdf("filled.pdf", (document, form, page) -> {
      PDTextField field = new PDTextField(form);
      field.setPartialName("name");
      // No default appearance and no form resources: PDFBox has no font to draw it with.
      field.getCOSObject().setString(COSName.V, "Filled in");
      add(form, field, page, new PDRectangle(40, 500, 200, 30));
    }, 2);

    ConversionException failure = catchThrowableOfType(ConversionException.class,
        () -> (route == Route.FIT ? fit(pdf) : convert(pdf)).close());
    assertThat(failure).hasMessageContaining("evidence.pdf").hasMessageContaining("page 2")
        .hasMessageContaining("Widget");
    assertThat(failure.reason()).isEqualTo(ConversionException.Reason.INVALID_CONTENT);
  }

  /** A ticked box whose tick has no artwork would print as unticked, so the part fails. */
  @ParameterizedTest
  @EnumSource(Route.class)
  void rejectsATickThatCannotBeDrawn(Route route) throws Exception {
    Path pdf = formPdf("ticked.pdf", (document, form, page) -> {
      PDCheckBox box = new PDCheckBox(form);
      box.setPartialName("agree");
      PDAnnotationWidget widget = add(form, box, page, new PDRectangle(40, 500, 20, 20));
      boxAppearance(document, widget, "Off", "Yes");
    }, 1);

    ConversionException failure = catchThrowableOfType(ConversionException.class,
        () -> (route == Route.FIT ? fit(pdf) : convert(pdf)).close());
    assertThat(failure.reason()).isEqualTo(ConversionException.Reason.INVALID_CONTENT);
  }

  /**
   * Marks with nothing of their own to print pass, as they did before annotations were checked:
   * hyperlinks, boxes left unticked with no "off" artwork (as Word checkboxes arrive), unsigned
   * signature fields and empty fields.
   */
  @ParameterizedTest(name = "{0} via {1}")
  @CsvSource({
      "hyperlink, FIT", "hyperlink, CONVERT",
      "unticked box, FIT", "unticked box, CONVERT",
      "unsigned signature, FIT", "unsigned signature, CONVERT",
      "empty field, FIT", "empty field, CONVERT"})
  void printsMarksWithNothingToDraw(String mark, Route route) throws Exception {
    Path pdf = formPdf("marks.pdf", (document, form, page) -> {
      PDRectangle rect = new PDRectangle(40, 500, 200, 30);
      switch (mark) {
        case "hyperlink" -> {
          PDAnnotationLink link = new PDAnnotationLink();
          link.setRectangle(rect);
          link.setPrinted(true);
          page.getAnnotations().add(link);
        }
        case "unticked box" -> {
          PDCheckBox box = new PDCheckBox(form);
          box.setPartialName("agree");
          boxAppearance(document, add(form, box, page, rect), "Yes", "Off");
        }
        case "unsigned signature" -> {
          PDSignatureField signature = new PDSignatureField(form);
          signature.setPartialName("signature");
          add(form, signature, page, rect);
        }
        default -> {
          PDTextField field = new PDTextField(form);
          field.setPartialName("empty");
          add(form, field, page, rect);
        }
      }
    }, 1);

    try (ConvertedPdf letter = route == Route.FIT ? fit(pdf) : convert(pdf)) {
      assertThat(inkRatio(firstPage(letter))).isZero();
    }
  }

  /** Viewers mask a password, so its stored value is never drawn for print. */
  @ParameterizedTest
  @EnumSource(Route.class)
  void neverPrintsAPassword(Route route) throws Exception {
    Path pdf = formPdf("password.pdf", (document, form, page) -> {
      helvetica(form);
      PDTextField field = new PDTextField(form);
      field.setPartialName("password");
      field.setPassword(true);
      field.setDefaultAppearance("/Helv 12 Tf 0 g");
      field.getCOSObject().setString(COSName.V, "hunter2secret");
      add(form, field, page, new PDRectangle(40, 500, 200, 30));
    }, 1);

    try (ConvertedPdf letter = route == Route.FIT ? fit(pdf) : convert(pdf);
        PDDocument printed = Loader.loadPDF(letter.file().toFile())) {
      assertThat(new PDFTextStripper().getText(printed)).doesNotContain("hunter2secret");
      assertThat(inkRatio(firstPage(letter))).isZero();
    }
  }

  /**
   * A form asking for its fields to be redrawn keeps a field's saved appearance when the value
   * cannot be drawn in the field's font, rather than failing the part.
   */
  @ParameterizedTest
  @EnumSource(Route.class)
  void keepsTheSavedAppearanceWhenARedrawFails(Route route) throws Exception {
    Path pdf = formPdf("redraw.pdf", (document, form, page) -> {
      helvetica(form);
      form.setNeedAppearances(true);
      PDTextField field = new PDTextField(form);
      field.setPartialName("town");
      field.setDefaultAppearance("/Helv 12 Tf 0 g");
      field.getCOSObject().setString(COSName.V, "Łódź");
      PDAnnotationWidget widget = add(form, field, page, new PDRectangle(40, 500, 200, 30));
      PDAppearanceDictionary appearance = new PDAppearanceDictionary();
      appearance.setNormalAppearance(block(document, 200, 30));
      widget.setAppearance(appearance);
    }, 1);

    try (ConvertedPdf letter = route == Route.FIT ? fit(pdf) : convert(pdf)) {
      assertThat(inkRatio(firstPage(letter))).isPositive();
    }
  }

  @Test
  void rejectsAnAppearanceWithNoDrawableArea() throws Exception {
    Path pdf = inputs.resolve("stamp.pdf");
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      PDAnnotationSquare stamp = square(document, new PDRectangle(50, 50, 40, 40), true);
      stamp.getNormalAppearanceStream().setBBox(new PDRectangle(0, 40));
      page.getAnnotations().add(stamp);
      document.save(pdf.toFile());
    }
    ConversionException failure = catchThrowableOfType(ConversionException.class,
        () -> fit(pdf).close());
    assertThat(failure).hasMessageContaining("evidence.pdf").hasMessageContaining("page 1")
        .hasMessageContaining("Square");
    assertThat(failure.reason()).isEqualTo(ConversionException.Reason.INVALID_CONTENT);
  }

  private enum Route { FIT, CONVERT }

  @FunctionalInterface
  private interface FormBuilder {
    void build(PDDocument document, PDAcroForm form, PDPage page) throws IOException;
  }

  /** A blank A4 PDF with a form, whose last page the builder fills. */
  private Path formPdf(String name, FormBuilder builder, int pages) throws IOException {
    Path pdf = inputs.resolve(name);
    try (PDDocument document = new PDDocument()) {
      for (int i = 0; i < pages; i++) {
        document.addPage(new PDPage(PDRectangle.A4));
      }
      PDAcroForm form = new PDAcroForm(document);
      document.getDocumentCatalog().setAcroForm(form);
      builder.build(document, form, document.getPage(pages - 1));
      document.save(pdf.toFile());
    }
    return pdf;
  }

  private static PDAnnotationWidget add(PDAcroForm form, PDField field, PDPage page,
      PDRectangle rect) throws IOException {
    form.getFields().add(field);
    PDAnnotationWidget widget = field.getWidgets().get(0);
    widget.setRectangle(rect);
    widget.setPage(page);
    widget.setPrinted(true);
    page.getAnnotations().add(widget);
    return widget;
  }

  /**
   * Gives a box artwork for {@code drawn} only, and sets its state to {@code state}.
   */
  private static void boxAppearance(PDDocument document, PDAnnotationWidget widget, String drawn,
      String state) throws IOException {
    COSDictionary normal = new COSDictionary();
    normal.setItem(COSName.getPDFName(drawn), block(document, 20, 20));
    PDAppearanceDictionary appearance = new PDAppearanceDictionary();
    appearance.getCOSObject().setItem(COSName.N, normal);
    widget.setAppearance(appearance);
    widget.setAppearanceState(state);
  }

  /** An appearance filled black. */
  private static PDAppearanceStream block(PDDocument document, float width, float height)
      throws IOException {
    PDAppearanceStream block = new PDAppearanceStream(document);
    block.setBBox(new PDRectangle(width, height));
    try (OutputStream out = block.getCOSObject().createOutputStream()) {
      out.write(("0 g 0 0 " + width + " " + height + " re f").getBytes(StandardCharsets.US_ASCII));
    }
    return block;
  }

  private static void helvetica(PDAcroForm form) {
    PDResources resources = new PDResources();
    resources.put(COSName.getPDFName("Helv"),
        new PDType1Font(Standard14Fonts.FontName.HELVETICA));
    form.setDefaultResources(resources);
  }

  private BufferedImage printEvidence(String fixture, Route route) throws Exception {
    Path pdf = Path.of(getClass().getResource("/fixtures/evidence/" + fixture + ".pdf").toURI());
    try (ConvertedPdf letter = route == Route.FIT ? fit(pdf) : convert(pdf);
        PDDocument document = Loader.loadPDF(letter.file().toFile())) {
      // PDFBox substitutes a default font for unresolved text. Poppler drops that text
      // entirely, so a visible fallback glyph cannot be accepted as proof it will print.
      PDFRenderer renderer = new PDFRenderer(document) {
        @Override
        protected PageDrawer createPageDrawer(PageDrawerParameters parameters) throws IOException {
          return new PageDrawer(parameters) {
            @Override
            protected void showText(byte[] string) throws IOException {
              assertThat(getGraphicsState().getTextState().getFont())
                  .as("%s must resolve its font without substitution", fixture).isNotNull();
              super.showText(string);
            }
          };
        }
      };
      return renderer.renderImage(0, 1, ImageType.RGB, RenderDestination.PRINT);
    }
  }

  @Test
  void annotationsThatPrintAreDrawnAndOthersAreNot() throws Exception {
    Path source = inputs.resolve("annotated.pdf");
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      page.getAnnotations().add(square(document, new PDRectangle(395, 40, 160, 160), true));
      page.getAnnotations().add(square(document, new PDRectangle(40, 640, 160, 160), false));
      document.save(source.toFile());
    }

    BufferedImage fitted = firstPage(fit(source));

    assertThat(inkiestCorner(fitted)).isEqualTo("bottom-right");
    assertThat(inkIn(fitted, 0, 0, fitted.getWidth() / 2, fitted.getHeight() / 2))
        .as("the annotation that does not print").isZero();
  }

  @Test
  void formFieldValuesAreDrawnWhenTheFormAsksViewersToDrawThem() throws Exception {
    Path source = inputs.resolve("form.pdf");
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      PDAcroForm form = new PDAcroForm(document);
      document.getDocumentCatalog().setAcroForm(form);
      PDResources resources = new PDResources();
      resources.put(COSName.getPDFName("Helv"),
          new PDType1Font(Standard14Fonts.FontName.HELVETICA));
      form.setDefaultResources(resources);
      form.setDefaultAppearance("/Helv 12 Tf 0 g");
      PDTextField field = new PDTextField(form);
      field.setPartialName("tenant");
      PDAnnotationWidget widget = field.getWidgets().get(0);
      widget.setRectangle(new PDRectangle(60, 700, 300, 24));
      widget.setPage(page);
      widget.setPrinted(true);
      page.getAnnotations().add(widget);
      form.getFields().add(field);
      // A value with no appearance yet, as some form fillers save it.
      field.getCOSObject().setString(COSName.V, "Tenant name 4471");
      form.setNeedAppearances(true);
      document.save(source.toFile());
    }

    try (ConvertedPdf letter = fit(source);
        PDDocument document = Loader.loadPDF(letter.file().toFile())) {
      PDFTextStripper stripper = new PDFTextStripper();
      stripper.setEndPage(1);
      assertThat(stripper.getText(document)).contains("Tenant name 4471");
    }
  }

  /**
   * Send-letter drops a document as a duplicate when its pages' outer content streams match,
   * and a fitted page's outer stream is otherwise only geometry. Different evidence of the same
   * size, whether text or a scan drawn the same way, must not match; the same evidence must.
   */
  @Test
  void differentEvidenceOfTheSameSizeIsNotADuplicate() throws Exception {
    Path first = textPdf("first.pdf", "Rent statement for tenancy 1001");
    Path second = textPdf("second.pdf", "Rent statement for tenancy 2002");
    Path firstScan = scanPdf("first-scan.pdf", 0x20);
    Path secondScan = scanPdf("second-scan.pdf", 0x40);

    assertThat(checksum(first)).isEqualTo(checksum(first));
    assertThat(checksum(second)).isNotEqualTo(checksum(first));
    assertThat(checksum(firstScan)).isEqualTo(checksum(firstScan));
    assertThat(checksum(secondScan)).isNotEqualTo(checksum(firstScan));
  }

  /** Scans whose images are named /P, as a page's back-reference to its parent is. */
  @Test
  void scansWhoseImagesHaveAnyNameAreToldApart() throws Exception {
    Path first = scanPdf("first-p.pdf", 0x20, COSName.P);
    Path second = scanPdf("second-p.pdf", 0x40, COSName.P);

    assertThat(checksum(second)).isNotEqualTo(checksum(first));
  }

  /**
   * The same page, with an annotation on a layer that one copy prints and the other does not,
   * prints differently, so it is not a duplicate.
   */
  @Test
  void documentsThatDifferOnlyInWhichLayersPrintAreToldApart() throws Exception {
    Path shown = layeredAnnotationPdf("shown.pdf", true);
    Path hidden = layeredAnnotationPdf("hidden.pdf", false);

    assertThat(checksum(hidden)).isNotEqualTo(checksum(shown));
  }

  /**
   * An annotation, or page content, on a layer that does not print stays unprinted: the
   * layer's visibility, for print as for view, goes with it.
   */
  @ParameterizedTest(name = "hidden {0}")
  @CsvSource({"annotation", "content"})
  void whatALayerHidesFromPrintStaysHidden(String hidden) throws Exception {
    Path source = inputs.resolve("layered-" + hidden + ".pdf");
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      PDOptionalContentGroup layer = new PDOptionalContentGroup("Draft notes");
      // Shown on screen, not printed.
      COSDictionary print = new COSDictionary();
      print.setItem(COSName.getPDFName("PrintState"), COSName.OFF);
      COSDictionary usage = new COSDictionary();
      usage.setItem(COSName.PRINT, print);
      layer.getCOSObject().setItem(COSName.getPDFName("Usage"), usage);
      PDOptionalContentProperties properties = new PDOptionalContentProperties();
      properties.addGroup(layer);
      document.getDocumentCatalog().setOCProperties(properties);
      if (hidden.equals("annotation")) {
        PDAnnotationSquare square = square(document, new PDRectangle(200, 300, 200, 200), true);
        square.setOptionalContent(layer);
        page.getAnnotations().add(square);
      } else {
        try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
          contents.beginMarkedContent(COSName.OC, layer);
          contents.setNonStrokingColor(0f);
          contents.addRect(200, 300, 200, 200);
          contents.fill();
          contents.endMarkedContent();
        }
      }
      document.save(source.toFile());
    }

    assertThat(inkRatio(printed(source, false))).as("on screen").isPositive();
    assertThat(inkRatio(printed(source, true))).as("printed, as given").isZero();
    try (ConvertedPdf letter = fit(source)) {
      assertThat(inkRatio(printed(letter.file(), true))).as("printed, fitted").isZero();
    }
  }

  /** The fitted pages are the source's own objects, so the letter declares their version. */
  @Test
  void theLetterDeclaresTheSourcesPdfVersion() throws Exception {
    Path source = textPdf("v17.pdf", "Inspection report");
    try (PDDocument document = Loader.loadPDF(source.toFile())) {
      document.setVersion(1.7f);
      document.save(source.toFile());
    }

    try (ConvertedPdf letter = fit(source);
        PDDocument document = Loader.loadPDF(letter.file().toFile())) {
      // The catalog's /Version, which a reader takes over the header's when later.
      assertThat(document.getDocumentCatalog().getVersion()).isEqualTo("1.7");
      assertThat(document.getVersion()).isEqualTo(1.7f);
    }
  }

  @Test
  void otherTypesAreConvertedAsUsual() throws Exception {
    try (ConvertedPdf letter = converter.toPrintReadyLetter("Letter", List.of(PrintPart.fit(
        ConversionSource.of(Fixtures.bmp(inputs), "photo.bmp", "image/bmp"))),
        PrintOptions.bulkPrint())) {
      assertThat(letter.warnings()).extracting(ConversionWarning::code)
          .doesNotContain(Code.STANDARD_NOT_CLAIMED);
    }
  }

  private String checksum(Path pdf) throws Exception {
    try (ConvertedPdf letter = fit(pdf)) {
      return SendLetterReplay.duplicateChecksum(Files.readAllBytes(letter.file()));
    }
  }

  private Path textPdf(String name, String text) throws IOException {
    Path file = inputs.resolve(name);
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
        contents.beginText();
        contents.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        contents.newLineAtOffset(72, 760);
        contents.showText(text);
        contents.endText();
      }
      document.save(file.toFile());
    }
    return file;
  }

  private Path scanPdf(String name, int grey) throws IOException {
    return scanPdf(name, grey, null);
  }

  /**
   * A page that draws one full-page grey image, as a scanner writes it, named {@code resource}
   * in the page's resources when given.
   */
  private Path scanPdf(String name, int grey, COSName resource) throws IOException {
    Path file = inputs.resolve(name);
    BufferedImage scan = new BufferedImage(50, 70, BufferedImage.TYPE_BYTE_GRAY);
    for (int y = 0; y < scan.getHeight(); y++) {
      for (int x = 0; x < scan.getWidth(); x++) {
        scan.getRaster().setSample(x, y, 0, grey + x);
      }
    }
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      PDImageXObject image =
          LosslessFactory.createFromImage(document, scan);
      if (resource == null) {
        try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
          contents.drawImage(image, 0, 0, PDRectangle.A4.getWidth(),
              PDRectangle.A4.getHeight());
        }
      } else {
        PDResources resources = new PDResources();
        resources.put(resource, image);
        page.setResources(resources);
        PDStream contents = new PDStream(document);
        try (OutputStream out = contents.createOutputStream()) {
          out.write(("q 595 0 0 842 0 0 cm /" + resource.getName() + " Do Q")
              .getBytes(StandardCharsets.US_ASCII));
        }
        page.setContents(contents);
      }
      document.save(file.toFile());
    }
    return file;
  }

  /** A page with a printable annotation on a layer that is on or off. */
  private Path layeredAnnotationPdf(String name, boolean on) throws IOException {
    Path file = inputs.resolve(name);
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(PDRectangle.A4);
      document.addPage(page);
      PDOptionalContentGroup layer = new PDOptionalContentGroup("Notes");
      PDOptionalContentProperties properties = new PDOptionalContentProperties();
      properties.addGroup(layer);
      properties.setGroupEnabled(layer, on);
      document.getDocumentCatalog().setOCProperties(properties);
      PDAnnotationSquare square = square(document, new PDRectangle(200, 300, 200, 200), true);
      square.setOptionalContent(layer);
      page.getAnnotations().add(square);
      document.save(file.toFile());
    }
    return file;
  }

  /** The first page rendered for print, honouring what layers say about printing. */
  private static BufferedImage printed(Path pdf, boolean forPrint) throws IOException {
    try (PDDocument document = Loader.loadPDF(pdf.toFile())) {
      return new PDFRenderer(document).renderImage(0, DPI / 72, ImageType.GRAY,
          forPrint ? RenderDestination.PRINT : RenderDestination.VIEW);
    }
  }

  private ConvertedPdf fit(Path pdf) throws ConversionException {
    return converter.toPrintReadyLetter("Letter", List.of(PrintPart.fit(
        ConversionSource.of(pdf, "evidence.pdf", "application/pdf"))), PrintOptions.bulkPrint());
  }

  private ConvertedPdf convert(Path pdf) throws ConversionException {
    return converter.toPrintReadyLetter("Letter", List.of(PrintPart.convert(
        ConversionSource.of(pdf, "evidence.pdf", "application/pdf"))), PrintOptions.bulkPrint());
  }

  private static BufferedImage firstPage(ConvertedPdf letter) throws IOException {
    try (letter) {
      return PrintFacts.render(letter.file(), DPI).getFirst();
    }
  }

  /**
   * One page whose crop box (the media box when null) has a black block in its top-left
   * corner, and whose media box outside the crop box is filled black.
   */
  private Path cornerBlockPdf(PDRectangle media, PDRectangle crop, int rotation)
      throws IOException {
    Path file = inputs.resolve("corner-" + rotation + "-" + media.getWidth() + ".pdf");
    PDRectangle shown = crop == null ? media : crop;
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(media);
      if (crop != null) {
        page.setCropBox(crop);
      }
      page.setRotation(rotation);
      document.addPage(page);
      try (PDPageContentStream contents = new PDPageContentStream(document, page)) {
        contents.setNonStrokingColor(0f);
        if (crop != null) {
          contents.addRect(0, 0, media.getWidth(), media.getHeight());
          contents.addRect(crop.getLowerLeftX(), crop.getLowerLeftY(), crop.getWidth(),
              crop.getHeight());
          contents.fillEvenOdd();
        }
        contents.addRect(shown.getLowerLeftX() + 10, shown.getUpperRightY() - 130, 120, 120);
        contents.fill();
      }
      document.save(file.toFile());
    }
    return file;
  }

  private static PDAnnotationSquare square(PDDocument document, PDRectangle rect,
      boolean printed) {
    PDAnnotationSquare square = new PDAnnotationSquare();
    square.setRectangle(rect);
    square.setColor(new PDColor(new float[] {0, 0, 0}, PDDeviceRGB.INSTANCE));
    square.setInteriorColor(new PDColor(new float[] {0, 0, 0}, PDDeviceRGB.INSTANCE));
    square.setPrinted(printed);
    square.constructAppearances(document);
    return square;
  }

  /** The raw bytes of every image in these resources and the forms they draw. */
  private static List<byte[]> rawImages(PDResources resources) throws IOException {
    List<byte[]> images = new ArrayList<>();
    for (COSName name : resources.getXObjectNames()) {
      PDXObject object = resources.getXObject(name);
      if (object instanceof PDFormXObject form && form.getResources() != null) {
        images.addAll(rawImages(form.getResources()));
      } else if (object instanceof PDImageXObject image) {
        try (InputStream in = image.getCOSObject().createRawInputStream()) {
          images.add(in.readAllBytes());
        }
      }
    }
    return images;
  }

  private static String inkiestCorner(BufferedImage page) {
    int halfWidth = page.getWidth() / 2;
    int halfHeight = page.getHeight() / 2;
    long[] ink = {
        inkIn(page, 0, 0, halfWidth, halfHeight),
        inkIn(page, halfWidth, 0, page.getWidth(), halfHeight),
        inkIn(page, 0, halfHeight, halfWidth, page.getHeight()),
        inkIn(page, halfWidth, halfHeight, page.getWidth(), page.getHeight())};
    String[] names = {"top-left", "top-right", "bottom-left", "bottom-right"};
    int most = 0;
    for (int i = 1; i < ink.length; i++) {
      if (ink[i] > ink[most]) {
        most = i;
      }
    }
    assertThat(ink[most]).as("ink on the page").isPositive();
    return names[most];
  }

  private static void assertMarginsBlank(BufferedImage page) {
    int width = page.getWidth();
    int height = page.getHeight();
    assertThat(inkIn(page, 0, 0, width, MARGIN)).as("top margin").isZero();
    assertThat(inkIn(page, 0, height - MARGIN, width, height)).as("bottom margin").isZero();
    assertThat(inkIn(page, 0, 0, MARGIN, height)).as("left margin").isZero();
    assertThat(inkIn(page, width - MARGIN, 0, width, height)).as("right margin").isZero();
  }

  private static double inkRatio(BufferedImage page) {
    return (double) inkIn(page, 0, 0, page.getWidth(), page.getHeight())
        / ((long) page.getWidth() * page.getHeight());
  }

  /** Pixels darker than mid grey in the rectangle, in image coordinates. */
  private static long inkIn(BufferedImage page, int left, int top, int right, int bottom) {
    long ink = 0;
    for (int y = top; y < bottom; y++) {
      for (int x = left; x < right; x++) {
        int rgb = page.getRGB(x, y);
        int grey = ((rgb >> 16 & 0xFF) + (rgb >> 8 & 0xFF) + (rgb & 0xFF)) / 3;
        if (grey < 128) {
          ink++;
        }
      }
    }
    return ink;
  }
}
