package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintColour;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.Fixtures;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.PrintFacts;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.PrintRequirements;

/**
 * {@link PrintOptions#officeAsVectors()} and {@link PrintOptions#compactImages()}: print packs that
 * carry office documents and photos at a fraction of the size, with the same pages.
 */
class CompactPrintTest {

  private static final String DOCX =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
  private static final float MM = 72f / 25.4f;

  @TempDir
  Path dir;

  @Test
  void officePagesKeepTheirTextAndLookAsTheyWouldRenderedButInsideTheMargin() throws Exception {
    Path docmosisOutput = officeLikePdf(dir.resolve("docmosis.pdf"));
    DocumentConverter converter = DocumentConverter.builder().tempDirectory(dir)
        .docmosis((source, fileName, mediaType) -> {
          try {
            Path copy = Files.createTempFile(dir, "docmosis-", ".pdf");
            return Files.copy(docmosisOutput, copy,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        }).build();
    Path docx = Files.writeString(dir.resolve("statement.docx"), "docx");
    PrintOptions vectors = PrintOptions.builder().officeAsVectors(true).build();
    PrintOptions rendered = PrintOptions.bulkPrint();

    try (ConvertedPdf vector = converter.toPrintReadyPdf(
            ConversionSource.of(docx, "statement.docx", DOCX), vectors);
         ConvertedPdf raster = converter.toPrintReadyPdf(
            ConversionSource.of(docx, "statement.docx", DOCX), rendered);
         PDDocument vectorPdf = Loader.loadPDF(vector.file().toFile());
         PDDocument rasterPdf = Loader.loadPDF(raster.file().toFile())) {
      assertThat(vector.pageCount()).isEqualTo(raster.pageCount()).isEqualTo(4);
      // Text stays text, so it is a fraction of the size of the same pages rendered.
      // A landscape page turned onto portrait reads down the page, so compare without spacing.
      assertThat(new PDFTextStripper().getText(vectorPdf).replaceAll("\\s", ""))
          .contains("Portraitpagerightattheedge", "Landscapeschedule", "Turnedpage", "Croppedpage");
      assertThat(Files.size(vector.file())).isLessThan(Files.size(raster.file()) / 20);
      // It is not identified as PDF/X, whose colour and font rules its pages do not meet.
      assertThat(PrintFacts.extract(vector.file())).containsEntry("pdfxConformance", null);
      PDFRenderer vectorRenderer = new PDFRenderer(vectorPdf);
      PDFRenderer rasterRenderer = new PDFRenderer(rasterPdf);
      for (int page = 0; page < 4; page++) {
        BufferedImage asVectors = vectorRenderer.renderImageWithDPI(page, PrintRequirements.RENDER_DPI, ImageType.GRAY);
        BufferedImage asImage = rasterRenderer.renderImageWithDPI(page, PrintRequirements.RENDER_DPI, ImageType.GRAY);
        // Nothing inside the margin, although the source drew right up to its edges.
        PrintRequirements.assertMarginBlank(asVectors, 20, "vector page " + (page + 1));
        // Every page is placed exactly as the rendered conversion places it: turned, scaled and
        // cropped the same, so the only differences are anti-aliasing.
        assertThat(meanDifference(asVectors, asImage)).as("page %d against the rendered page", page + 1)
            .isLessThan(6.0);
      }
    }
  }

  @Test
  void anOfficePageWithAPhotoDenserThanThePrintResolutionIsRenderedAndTheOthersStayText()
      throws Exception {
    Path docmosisOutput = dir.resolve("statement-with-photo.pdf");
    try (PDDocument pdf = new PDDocument()) {
      for (int p = 0; p < 2; p++) {
        PDPage page = new PDPage(PDRectangle.A4);
        pdf.addPage(page);
        draw(pdf, page, "Statement page " + (p + 1), 0, 0, PDRectangle.A4.getWidth(),
            PDRectangle.A4.getHeight());
      }
      // A 12 megapixel photo drawn 3 inches wide: about 1,300 pixels per inch.
      var photo = org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(pdf,
          new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB));
      try (PDPageContentStream contents = new PDPageContentStream(pdf, pdf.getPage(1),
          PDPageContentStream.AppendMode.APPEND, true)) {
        contents.drawImage(photo, 150, 300, 216, 162);
      }
      pdf.save(docmosisOutput.toFile());
    }
    DocumentConverter converter = DocumentConverter.builder().tempDirectory(dir)
        .docmosis((source, fileName, mediaType) -> {
          try {
            return Files.copy(docmosisOutput, Files.createTempFile(dir, "docmosis-", ".pdf"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
          } catch (IOException e) {
            throw new IllegalStateException(e);
          }
        }).build();
    Path docx = Files.writeString(dir.resolve("statement.docx"), "docx");
    PrintOptions options = PrintOptions.builder().officeAsVectors(true).compactImages(true)
        .resolutionDpi(200).build();

    try (ConvertedPdf pdf = converter.toPrintReadyPdf(
        ConversionSource.of(docx, "statement.docx", DOCX), options);
         PDDocument document = Loader.loadPDF(pdf.file().toFile())) {
      PDFTextStripper stripper = new PDFTextStripper();
      stripper.setStartPage(1);
      stripper.setEndPage(1);
      assertThat(stripper.getText(document)).contains("Statement page 1");
      stripper.setStartPage(2);
      stripper.setEndPage(2);
      assertThat(stripper.getText(document)).as("the photo page is rendered").isBlank();
      for (String page : pages(pdf)) {
        java.util.regex.Matcher dpi = java.util.regex.Pattern.compile("(\\d+) x (\\d+) dpi")
            .matcher(page);
        while (dpi.find()) {
          assertThat(Integer.parseInt(dpi.group(1))).isLessThanOrEqualTo(200);
          assertThat(Integer.parseInt(dpi.group(2))).isLessThanOrEqualTo(200);
        }
      }
    }
  }

  @Test
  void officeDocumentsThatDifferOnlyInAPhotoAreNotDuplicatesToSendLetter() throws Exception {
    // Send-letter treats two letters to one recipient as duplicates when their pages' content
    // streams hash the same, and posts only the first.
    Path withPhoto = dir.resolve("with-photo.pdf");
    Path withOtherPhoto = dir.resolve("with-other-photo.pdf");
    for (Path out : List.of(withPhoto, withOtherPhoto)) {
      try (PDDocument pdf = new PDDocument()) {
        PDPage page = new PDPage(PDRectangle.A4);
        pdf.addPage(page);
        BufferedImage photo = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        photo.setRGB(10, 10, out == withPhoto ? 0xFF0000 : 0x00FF00);
        try (PDPageContentStream contents = new PDPageContentStream(pdf, page)) {
          contents.drawImage(org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory
              .createFromImage(pdf, photo), 100, 400, 300, 200);
        }
        pdf.save(out.toFile());
      }
    }
    List<String> checksums = new java.util.ArrayList<>();
    for (Path source : List.of(withPhoto, withOtherPhoto)) {
      DocumentConverter converter = DocumentConverter.builder().tempDirectory(dir)
          .docmosis((file, fileName, mediaType) -> {
            try {
              return Files.copy(source, Files.createTempFile(dir, "docmosis-", ".pdf"),
                  java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
              throw new IllegalStateException(e);
            }
          }).build();
      Path docx = Files.writeString(dir.resolve("statement-" + checksums.size() + ".docx"), "docx");
      try (ConvertedPdf pdf = converter.toPrintReadyPdf(
          ConversionSource.of(docx, "statement.docx", DOCX),
          PrintOptions.builder().officeAsVectors(true).build());
           PDDocument document = Loader.loadPDF(pdf.file().toFile())) {
        java.security.MessageDigest md5 = java.security.MessageDigest.getInstance("MD5");
        for (PDPage page : document.getPages()) {
          try (var contents = page.getContents()) {
            md5.update(contents.readAllBytes());
          }
        }
        checksums.add(java.util.HexFormat.of().formatHex(md5.digest()));
      }
    }
    assertThat(checksums.get(0)).isNotEqualTo(checksums.get(1));
  }

  @Test
  void photographsThatWereNotJpegsAreStoredCompactlyAndPrintTheSame() throws Exception {
    Path png = dir.resolve("photo.png");
    ImageIO.write(ImageIO.read(Fixtures.real(dir, "flying-pig.jpg").toFile()), "png", png.toFile());
    DocumentConverter converter = DocumentConverter.builder().tempDirectory(dir).build();
    ConversionSource source = ConversionSource.of(png, "photo.png", "image/png");
    for (PrintColour colour : PrintColour.values()) {
      PrintOptions lossless = PrintOptions.builder().colour(colour).build();
      PrintOptions compact = lossless.toBuilder().compactImages(true).build();
      try (ConvertedPdf small = converter.toPrintReadyPdf(source, compact);
           ConvertedPdf large = converter.toPrintReadyPdf(source, lossless);
           PDDocument smallPdf = Loader.loadPDF(small.file().toFile());
           PDDocument largePdf = Loader.loadPDF(large.file().toFile())) {
        assertThat(pages(small)).first().asString().contains("DCTDecode");
        assertThat(Files.size(small.file())).isLessThan(Files.size(large.file()) / 2);
        BufferedImage compactPage = new PDFRenderer(smallPdf).renderImageWithDPI(0, 150);
        BufferedImage losslessPage = new PDFRenderer(largePdf).renderImageWithDPI(0, 150);
        assertThat(meanDifference(compactPage, losslessPage)).as(colour.name()).isLessThan(2.0);
      }
    }
  }

  @Test
  void flatGraphicsStayLosslessWhenThatIsSmaller() throws Exception {
    DocumentConverter converter = DocumentConverter.builder().tempDirectory(dir).build();
    ConversionSource swatch =
        ConversionSource.of(Fixtures.colourSwatch(dir), "swatch.png", "image/png");
    try (ConvertedPdf pdf = converter.toPrintReadyPdf(swatch,
        PrintOptions.builder().compactImages(true).build())) {
      assertThat(pages(pdf)).first().asString().contains("FlateDecode");
    }
  }

  @SuppressWarnings("unchecked")
  private static List<String> pages(ConvertedPdf pdf) throws IOException {
    Map<String, Object> facts = PrintFacts.extract(pdf.file());
    return (List<String>) facts.get("pages");
  }

  /** The mean difference between two renders, in 8-bit levels, after scaling to the same size. */
  private static double meanDifference(BufferedImage a, BufferedImage b) {
    BufferedImage scaled = new BufferedImage(a.getWidth(), a.getHeight(), BufferedImage.TYPE_INT_RGB);
    Graphics2D g = scaled.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(b, 0, 0, a.getWidth(), a.getHeight(), null);
    g.dispose();
    long total = 0;
    for (int y = 0; y < a.getHeight(); y++) {
      for (int x = 0; x < a.getWidth(); x++) {
        int p = a.getRGB(x, y);
        int q = scaled.getRGB(x, y);
        for (int shift = 0; shift < 24; shift += 8) {
          total += Math.abs(((p >> shift) & 255) - ((q >> shift) & 255));
        }
      }
    }
    return (double) total / (a.getWidth() * a.getHeight() * 3);
  }

  /**
   * What Docmosis returns for an office file, with the awkward cases: text and shapes right up to
   * the edges, a landscape page, a page turned by {@code /Rotate}, and a crop box that is not at
   * the origin with drawing outside it.
   */
  private static Path officeLikePdf(Path out) throws IOException {
    try (PDDocument pdf = new PDDocument()) {
      PDPage portrait = new PDPage(PDRectangle.A4);
      pdf.addPage(portrait);
      draw(pdf, portrait, "Portrait page right at the edge", 0, 0, PDRectangle.A4.getWidth(),
          PDRectangle.A4.getHeight());

      PDPage landscape = new PDPage(new PDRectangle(PDRectangle.A4.getHeight(),
          PDRectangle.A4.getWidth()));
      pdf.addPage(landscape);
      draw(pdf, landscape, "Landscape schedule", 0, 0, PDRectangle.A4.getHeight(),
          PDRectangle.A4.getWidth());

      PDPage turned = new PDPage(PDRectangle.A4);
      turned.setRotation(90);
      pdf.addPage(turned);
      draw(pdf, turned, "Turned page", 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());

      PDPage cropped = new PDPage(new PDRectangle(800, 1000));
      cropped.setCropBox(new PDRectangle(100, 150, 500, 700));
      pdf.addPage(cropped);
      draw(pdf, cropped, "Cropped page", 100, 150, 500, 700);
      try (PDPageContentStream contents = new PDPageContentStream(pdf, cropped,
          PDPageContentStream.AppendMode.APPEND, true)) {
        // Outside the crop box: a viewer never shows it, and neither must the print.
        contents.addRect(650, 0, 150, 1000);
        contents.fill();
      }
      pdf.save(out.toFile());
    }
    return out;
  }

  /** Text near the top left, a block at the top-left corner and a frame on the box's edges. */
  private static void draw(PDDocument pdf, PDPage page, String text, float x, float y, float width,
      float height) throws IOException {
    try (PDPageContentStream contents = new PDPageContentStream(pdf, page)) {
      contents.setLineWidth(4);
      contents.addRect(x + 2, y + 2, width - 4, height - 4);
      contents.stroke();
      contents.addRect(x + 10, y + height - 70, 60, 60);
      contents.fill();
      contents.beginText();
      contents.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 18);
      contents.newLineAtOffset(x + 80, y + height - 40);
      contents.showText(text);
      contents.endText();
      contents.addRect(x + width / 2 - 40 * MM / 10, y + height / 3, 80, 40);
      contents.fill();
    }
  }
}
