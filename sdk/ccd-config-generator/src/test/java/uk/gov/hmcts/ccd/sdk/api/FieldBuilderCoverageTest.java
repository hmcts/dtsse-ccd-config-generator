package uk.gov.hmcts.ccd.sdk.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.CoverageTestSupport;
import uk.gov.hmcts.reform.EventComplexMemberCaseData;
import uk.gov.hmcts.reform.EventComplexMemberContact;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

/**
 * FieldBuilder exercises must live in {@code uk.gov.hmcts.ccd.sdk.api} so package-private
 * {@code FieldCollection.field(...)} overloads are reachable. Do not recreate this in the parent
 * {@code uk.gov.hmcts.ccd.sdk} package.
 */
public class FieldBuilderCoverageTest {

  @Test
  public void coversFieldBuilderFluentMethodsViaPublicAndPackagePrivateApis() {
    Event.EventBuilder<CaseData, UserRole, State> event = Event.EventBuilder.builder(
        "fb", CaseData.class, CoverageTestSupport.propertyUtils(), Set.of(State.Open), Set.of(State.Open));

    FieldCollection.FieldCollectionBuilder<CaseData, State, Event.EventBuilder<CaseData, UserRole, State>> fields =
        event.fields();

    Field.FieldBuilder<?, State, CaseData, Event.EventBuilder<CaseData, UserRole, State>> viaOptional =
        fields.field(CaseData::getCaseName);
    viaOptional.optional()
        .mandatory()
        .readOnly()
        .type("Text")
        .immutable()
        .immutableList()
        .mutableList()
        .showSummary()
        .showSummary(false)
        .defaultValue("dv")
        .defaultValue((String) "raw")
        .retainHiddenValue(false)
        .retainHiddenValue()
        .publish(false)
        .publishAs("alias")
        .showSummaryContentOption(3)
        .hintText("hint")
        .noHintText()
        .nullifyByDefault()
        .done();

    Field.FieldBuilder<?, State, CaseData, Event.EventBuilder<CaseData, UserRole, State>> explicit =
        fields.field("LabelOnly");
    assertThatThrownBy(explicit::complex)
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Cannot infer type");

    Event.EventBuilder<EventComplexMemberCaseData, UserRole, State> complexEvent = Event.EventBuilder.builder(
        "fb-complex", EventComplexMemberCaseData.class, CoverageTestSupport.propertyUtils(),
        Set.of(State.Open), Set.of(State.Open));
    Field.FieldBuilder<EventComplexMemberContact, State, EventComplexMemberCaseData,
        Event.EventBuilder<EventComplexMemberCaseData, UserRole, State>> contactField =
        complexEvent.fields().field(EventComplexMemberCaseData::getContact);
    contactField.complex(EventComplexMemberContact.class)
        .optional(EventComplexMemberContact::getName)
        .readonly(EventComplexMemberContact::getName)
        .done();

    assertThat(event.doBuild().getFields()).isNotNull();
    assertThat(complexEvent.doBuild().getFields()).isNotNull();
  }
}
