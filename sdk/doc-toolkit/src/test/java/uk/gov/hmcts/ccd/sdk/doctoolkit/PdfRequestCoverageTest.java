package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static uk.gov.hmcts.ccd.sdk.doctoolkit.support.ToolkitFixtures.fixture;

import org.junit.jupiter.api.Test;

class PdfRequestCoverageTest {

  @Test
  void fileNameForSanitisesUnsafeTitles() {
    assertThat(PdfRequest.fileNameFor("  Case bundle (final)  ")).isEqualTo("Case-bundle-final.pdf");
    assertThat(PdfRequest.fileNameFor("!!!")).isEqualTo("document.pdf");
  }

  @Test
  void builderRejectsEmptyRequestsAndAssembledUnchangedParts() {
    assertThatThrownBy(() -> PdfRequest.builder("Empty").build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("has no documents");

    PdfPart unchanged = PdfPart.builder(DocSource.bytes(fixture("one-page.pdf"), "cover.pdf"))
        .unchanged().build();
    assertThatThrownBy(() -> PdfRequest.builder("Bundle")
        .document(unchanged)
        .titlePage()
        .print(PrintOptions.bulkPrint())
        .build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Unchanged parts apply only to a printed plain join");

    assertThat(PdfRequest.builder("Bundle")
        .section(PdfSection.builder("Main")
            .document(PdfPart.builder(DocSource.bytes(fixture("one-page.pdf"), "a.pdf")).build())
            .build())
        .titlePage()
        .category("case-file")
        .classification(Classification.RESTRICTED)
        .watermark(Watermark.image(new byte[] {1, 2, 3}))
        .build().assembled()).isTrue();
  }
}
