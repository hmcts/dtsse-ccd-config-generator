package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import lombok.Getter;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.SearchCases;
import uk.gov.hmcts.ccd.sdk.api.SearchCasesResultField;

class SearchCasesBuilderTest {

  private final PropertyUtils propertyUtils = new PropertyUtils();

  @Test
  void buildsStringAndGetterFieldsPlusSystemColumns() {
    SearchCases.SearchCasesBuilder<Sample> builder =
        SearchCases.SearchCasesBuilder.builder(Sample.class, propertyUtils);

    SearchCases built = builder
        .field("plain", "Plain")
        .field("plain", "Plain ctx", "DATE")
        .field("plain", "Plain list", "DATE", "code")
        .field("plain", "Plain order", "DATE", "code", "1")
        .field(Sample::getPlain, "Getter")
        .field(Sample::getPlain, "Getter ctx", "DATE")
        .field(Sample::getPlain, "Getter list", "DATE", "leaf")
        .field("scoped", "Scoped", f -> f.role(Role.CW).useCase("WORKBASKET")
            .displayContextParameter("DATE")
            .listElementCode("x")
            .resultsOrdering("1"))
        .field(Sample::getPlain, "Getter scoped", f -> f.useCase("orgcases"))
        .caseReferenceField()
        .stateField()
        .createdDateField()
        .lastModifiedDate()
        .build();

    assertThat(built.getFields()).hasSize(13);
    assertThat(built.getFields().get(0).getId()).isEqualTo("plain");
    assertThat(built.getFields().stream().map(SearchCasesResultField::getId))
        .contains("[CASE_REFERENCE]", "[STATE]", "[CREATED_DATE]", "[LAST_MODIFIED_DATE]");
    assertThat(built.getFields().stream()
        .filter(f -> "scoped".equals(f.getId()))
        .findFirst().orElseThrow().getUseCase()).isEqualTo("WORKBASKET");
  }

  @Getter
  static class Sample {
    private String plain;
  }

  enum Role implements HasRole {
    CW;

    @Override
    public String getRole() {
      return name();
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRU";
    }
  }
}
