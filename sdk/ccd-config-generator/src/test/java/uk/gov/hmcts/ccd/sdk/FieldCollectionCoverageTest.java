package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.ccd.sdk.api.FieldCollection;
import uk.gov.hmcts.reform.EventComplexCollectionCaseData;
import uk.gov.hmcts.reform.EventComplexCollectionParty;
import uk.gov.hmcts.reform.EventComplexMemberCaseData;
import uk.gov.hmcts.reform.EventComplexMemberContact;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

public class FieldCollectionCoverageTest {

  @Test
  public void coversOptionalMandatoryReadonlyAndLabelOverloads() {
    Event.EventBuilder<CaseData, UserRole, State> event = Event.EventBuilder.builder(
        "fields", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open));

    FieldCollection.FieldCollectionBuilder<CaseData, State, Event.EventBuilder<CaseData, UserRole, State>> fields =
        event.fields();

    fields.optional(CaseData::getCaseName, "show=\"y\"", "default", "label", "hint", "PARAM");
    fields.optional(CaseData::getCaseName, "show=\"y\"", "default", true);
    fields.optional(CaseData::getCaseName, "show=\"y\"", true);
    fields.optionalWithoutDefaultValue(CaseData::getCaseName, "show=\"y\"", "label");
    fields.optionalNoSummary(CaseData::getCaseName);

    fields.mandatory(CaseData::getCaseName, "show=\"y\"", "default", "label", "hint");
    fields.mandatory(CaseData::getCaseName, "show=\"y\"", "default", "label", "hint", true);
    fields.mandatory(CaseData::getCaseName, "show=\"y\"", "default", "label");
    fields.mandatory(CaseData::getCaseName, "show=\"y\"", "default");
    fields.mandatory(CaseData::getCaseName, "show=\"y\"");
    fields.mandatoryWithoutDefaultValue(CaseData::getCaseName, "show=\"y\"", "label");

    fields.readonly(CaseData::getCaseName, "show=\"y\"");
    fields.readonly(CaseData::getCaseName, "show=\"y\"", true);
    fields.readonlyWithLabel(CaseData::getCaseName, "label");
    fields.readonlyNoSummary(CaseData::getCaseName, "show=\"y\"");

    fields.label("lbl", "text", "show=\"y\"");

    fields.optional(CaseData::getCaseName)
        .publish(true)
        .publishAs("pub")
        .showSummaryContentOption(2)
        .defaultValue("x")
        .retainHiddenValue()
        .nullifyByDefault()
        .eventHint("event-hint")
        .eventLabel("event-label")
        .displayContextParameter("DATE")
        .fieldShowCondition("show=\"z\"");

    Event<CaseData, UserRole, State> built = event.doBuild();
    assertThat(built.getFields()).isNotNull();
  }

  @Test
  public void coversComplexOverloadsAndAnnotatedListScope() {
    Event.EventBuilder<EventComplexMemberCaseData, UserRole, State> complexEvent = Event.EventBuilder.builder(
        "complex", EventComplexMemberCaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open));
    complexEvent.fields()
        .complex(EventComplexMemberCaseData::getContact, "show=\"y\"", "Contact label")
        .done()
        .complex(EventComplexMemberCaseData::getContact, "show=\"y\"")
        .optional(EventComplexMemberContact::getName)
        .done()
        .complex(EventComplexMemberCaseData::getContact, "show=\"y\"", "label", "hint")
        .done()
        .complex(EventComplexMemberCaseData::getContact, false)
        .done()
        .complex(EventComplexMemberCaseData::getContact, "show=\"y\"", "label", "hint", true)
        .done();

    Event.EventBuilder<EventComplexCollectionCaseData, UserRole, State> listEvent = Event.EventBuilder.builder(
        "list", EventComplexCollectionCaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open));
    listEvent.fields()
        .list(EventComplexCollectionCaseData::getParties)
        .optional(EventComplexCollectionParty::getPartyName)
        .done()
        .list(EventComplexCollectionCaseData::getParties, "show=\"y\"")
        .optional(EventComplexCollectionParty::getPartyName)
        .done();

    assertThat(complexEvent.doBuild().getFields()).isNotNull();
    assertThat(listEvent.doBuild().getFields()).isNotNull();
  }

  @Test
  public void coversRemainingOptionalMandatoryReadonlyAndLabelVariants() {
    Event.EventBuilder<CaseData, UserRole, State> event = Event.EventBuilder.builder(
        "more-fields", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open));
    var fields = event.fields();

    fields.optional(CaseData::getCaseName, "show=\"y\"", false);
    fields.optionalWithLabel(CaseData::getCaseName, "opt-label");
    fields.optionalWithoutDefaultValue(CaseData::getCaseName, "show=\"y\"", "label", true);
    fields.optionalNoSummary(CaseData::getCaseName, "show=\"y\"", "label");

    fields.mandatory(CaseData::getCaseName);
    fields.mandatory(CaseData::getCaseName, "show=\"y\"", false);
    fields.mandatory(CaseData::getCaseName, "show=\"y\"", "default", "label", "hint", "DATE");
    fields.mandatoryWithDisplayContextParameter(CaseData::getCaseName, "show=\"y\"", "DATE");
    fields.mandatoryWithLabel(CaseData::getCaseName, "man-label");
    fields.mandatoryWithoutDefaultValue(CaseData::getCaseName, "show=\"y\"", "label", true);
    fields.mandatoryNoSummary(CaseData::getCaseName);
    fields.mandatoryNoSummary(CaseData::getCaseName, "show=\"y\"", "label");

    fields.readonly(CaseData::getCaseName);
    fields.readonlyNoSummary(CaseData::getCaseName);
    fields.label("lbl2", "text");
    fields.label("lbl3", "text", "show=\"y\"", true);
    fields.page("p1").pageLabel("Page one").showCondition("show=\"page\"");

    assertThat(event.doBuild().getFields().getFields()).isNotEmpty();
  }
}
