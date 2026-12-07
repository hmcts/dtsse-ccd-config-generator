package uk.gov.hmcts.ccd.sdk.doctoolkit.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PageNumbers;

class AssemblyRequestTest {

  private static final List<AssemblyNode> NO_ITEMS = List.of();

  @ParameterizedTest
  @ValueSource(strings = {"nested/out.pdf", "out\\file.pdf", "../out.pdf", ".."})
  void rejectsOutputFileNamesWithPathSegments(String outputFileName) {
    assertThatThrownBy(() -> request(outputFileName))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("outputFileName must be a plain file name");
  }

  @Test
  void rejectsOutputFileNamesThatAreNotLegalPaths() {
    assertThatThrownBy(() -> request("out\u0000file.pdf"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("outputFileName must be a plain file name");
  }

  @Test
  void acceptsPlainOutputFileName() {
    AssemblyRequest request = request("bundle.pdf");

    assertThat(request.outputFileName()).isEqualTo("bundle.pdf");
    assertThat(request.items()).isEmpty();
  }

  @Test
  void bundlePresentationFactoryMethodsSetExpectedFeatures() {
    BundlePresentation court = BundlePresentation.courtDefault();
    assertThat(court.tableOfContents()).isTrue();
    assertThat(court.sectionCoverSheets()).isTrue();
    assertThat(court.documentCoverSheets()).isFalse();
    assertThat(court.pageNumbers()).isEqualTo(PageNumbers.BOTTOM_CENTRE_N_OF_M);
    assertThat(court.confidentialMarking()).isTrue();

    BundlePresentation bare = BundlePresentation.bare();
    assertThat(bare.tableOfContents()).isFalse();
    assertThat(bare.sectionCoverSheets()).isFalse();
    assertThat(bare.pageNumbers()).isEqualTo(PageNumbers.NONE);
    assertThat(bare.confidentialMarking()).isFalse();
  }

  @Test
  void withTableOfContentsUpdatesOnlyThatFlag() {
    BundlePresentation updated = BundlePresentation.bare().withTableOfContents(true);

    assertThat(updated.tableOfContents()).isTrue();
    assertThat(updated.sectionCoverSheets()).isFalse();
    assertThat(updated.pageNumbers()).isEqualTo(PageNumbers.NONE);
  }

  private static AssemblyRequest request(String outputFileName) {
    return new AssemblyRequest("Bundle title", outputFileName, Optional.empty(),
        BundlePresentation.bare(), false, Optional.empty(), Optional.empty(), NO_ITEMS);
  }
}