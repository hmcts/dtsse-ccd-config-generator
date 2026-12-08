package uk.gov.hmcts.ccd.sdk.doctoolkit.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionGoTo;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination;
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

  @Test
  void assembledItemRejectsBlankTitleAndNonPositivePages() {
    assertThatThrownBy(() -> new AssembledItem(" ", 1, 1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("AssembledItem.title");
    assertThatThrownBy(() -> new AssembledItem("Doc", 0, 1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("startPage");
    assertThatThrownBy(() -> new AssembledItem("Doc", 1, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("pageCount");
  }

  @Test
  void assemblyResultRejectsNullPdfZeroPagesAndNullItems() {
    assertThatThrownBy(() -> new AssemblyResult(null, 1, List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("outputPdf");
    assertThatThrownBy(() -> new AssemblyResult(java.nio.file.Path.of("out.pdf"), 0, List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("totalPages");
    assertThatThrownBy(() -> new AssemblyResult(java.nio.file.Path.of("out.pdf"), 1, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("items");
  }

  @Test
  void outlineBuilderHandlesNullTitlesActionsAndDeepNesting() throws Exception {
    try (PDDocument source = new PDDocument();
        PDDocument merged = new PDDocument()) {
      source.addPage(new PDPage());
      merged.addPage(new PDPage());

      PDDocumentOutline outline = new PDDocumentOutline();
      source.getDocumentCatalog().setDocumentOutline(outline);

      PDOutlineItem viaAction = new PDOutlineItem();
      viaAction.setTitle(null);
      PDPageXYZDestination dest = new PDPageXYZDestination();
      dest.setPage(source.getPage(0));
      PDActionGoTo goTo = new PDActionGoTo();
      goTo.setDestination(dest);
      viaAction.setAction(goTo);
      outline.addLast(viaAction);

      PDOutlineItem deep = new PDOutlineItem();
      deep.setTitle("root");
      deep.setDestination(source.getPage(0));
      PDOutlineItem cursor = deep;
      for (int i = 0; i < OutlineBuilder.MAX_COPY_DEPTH + 2; i++) {
        PDOutlineItem child = new PDOutlineItem();
        child.setTitle("d" + i);
        child.setDestination(source.getPage(0));
        cursor.addLast(child);
        cursor = child;
      }
      outline.addLast(deep);

      OutlineBuilder builder = new OutlineBuilder(merged, "Bundle");
      assertThat(builder.copySourceOutline(builder.root(), outline, source.getDocumentCatalog(), 0))
          .isTrue();
      assertThat(builder.root().getFirstChild().getTitle()).isEqualTo("   ");
    }
  }

  @Test
  void outlineBuilderTruncatesCircularSiblingReferences() throws Exception {
    try (PDDocument source = new PDDocument();
        PDDocument merged = new PDDocument()) {
      source.addPage(new PDPage());
      merged.addPage(new PDPage());

      PDDocumentOutline outline = new PDDocumentOutline();
      source.getDocumentCatalog().setDocumentOutline(outline);
      PDOutlineItem first = new PDOutlineItem();
      first.setTitle("A");
      first.setDestination(source.getPage(0));
      outline.addLast(first);
      // Re-adding the same COS object as a sibling would loop; visit via child that points back.
      PDOutlineItem child = new PDOutlineItem();
      child.setTitle("child");
      child.setDestination(source.getPage(0));
      first.addLast(child);
      child.addLast(first);

      OutlineBuilder builder = new OutlineBuilder(merged, "Bundle");
      assertThat(builder.copySourceOutline(builder.root(), outline, source.getDocumentCatalog(), 0))
          .isTrue();
    }
  }
}