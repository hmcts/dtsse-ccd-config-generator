package uk.gov.hmcts.ccd.sdk.doctoolkit.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class PdfAssemblyCoverageTest {

  @Test
  void generatedPagesCoverTitleEmptyAndMissingLayouts() throws Exception {
    try (PDDocument document = new PDDocument()) {
      PdfFonts fonts = new PdfFonts(document);
      GeneratedPages.addTitlePage(document,
          new AssemblyRequest("Bundle title", "bundle.pdf", Optional.empty(),
              BundlePresentation.bare(), true, Optional.empty(), Optional.empty(), List.of()),
          fonts);
      GeneratedPages.addTitlePage(document,
          new AssemblyRequest("Described", "bundle.pdf", Optional.of("A description"),
              BundlePresentation.bare(), true, Optional.empty(), Optional.empty(), List.of()),
          fonts);
      GeneratedPages.addEmptySectionPage(document, "Evidence", fonts);
      GeneratedPages.addMissingDocumentPage(document, "Missing part", Optional.of(LocalDate.of(2026, 6, 1)),
          new MissingDocumentPage("The CDAM copy was deleted"), fonts);

      assertThat(document.getNumberOfPages()).isEqualTo(4);
      String text = new PDFTextStripper().getText(document);
      assertThat(text).contains("Bundle title", "Described", "A description",
          "There are no documents in this section.", "Missing part", "1 Jun 2026",
          "The CDAM copy was deleted");
    }
  }

  @Test
  void outlineBuilderTrimsLongTitlesAndIgnoresMissingSourceOutline() throws Exception {
    try (PDDocument merged = new PDDocument()) {
      merged.addPage(new org.apache.pdfbox.pdmodel.PDPage());
      OutlineBuilder builder = new OutlineBuilder(merged, "Bundle");
      builder.setRootDestination();
      PDOutlineItem section = builder.addItem(builder.root(), "S".repeat(405), 0);
      assertThat(section.getTitle()).endsWith("...");
      assertThat(builder.copySourceOutline(builder.root(), null, null, 0)).isFalse();
    }
  }

  @Test
  void outlineBuilderCopiesItemsFromSourceOutline() throws Exception {
    try (PDDocument source = new PDDocument();
        PDDocument merged = new PDDocument()) {
      source.addPage(new org.apache.pdfbox.pdmodel.PDPage());
      PDDocumentOutline outline = new PDDocumentOutline();
      source.getDocumentCatalog().setDocumentOutline(outline);
      PDOutlineItem child = new PDOutlineItem();
      child.setTitle("Part");
      child.setDestination(source.getPage(0));
      outline.addLast(child);

      merged.addPage(new org.apache.pdfbox.pdmodel.PDPage());
      OutlineBuilder builder = new OutlineBuilder(merged, "Bundle");
      assertThat(builder.copySourceOutline(builder.root(), outline, source.getDocumentCatalog(), 0))
          .isFalse();
      assertThat(builder.root().getFirstChild()).isNotNull();
    }
  }
}