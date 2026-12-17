package uk.gov.hmcts.reform;

import static uk.gov.hmcts.ccd.sdk.api.Permission.CRU;
import static uk.gov.hmcts.reform.ExplicitState.Open;
import static uk.gov.hmcts.reform.ExplicitState.Submitted;
import static uk.gov.hmcts.reform.fpl.enums.UserRole.HMCTS_ADMIN;
import static uk.gov.hmcts.reform.fpl.enums.UserRole.LOCAL_AUTHORITY;

import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.api.CCDConfig;
import uk.gov.hmcts.ccd.sdk.api.ConfigBuilder;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

/**
 * Exercises {@code grantHistoryOnly}. LOCAL_AUTHORITY is only history-only on the event, so it reads
 * the event's label and list fields and gets no state access. HMCTS_ADMIN is granted CRU and is also
 * named in {@code grantHistoryOnly}, so it keeps CRU on the fields but, as on master, gets no state access.
 */
@Component
public class HistoryOnlyGrantsCaseType
    implements CCDConfig<HistoryOnlyGrantsCaseData, ExplicitState, UserRole> {

  @Override
  public void configure(ConfigBuilder<HistoryOnlyGrantsCaseData, ExplicitState, UserRole> builder) {
    builder.caseType("HistoryOnlyGrants", "History only grants", "History only grants case type");

    builder.event("create")
        .forStateTransition(Open, Submitted)
        .name("Create")
        .grant(CRU, HMCTS_ADMIN)
        .grantHistoryOnly(HMCTS_ADMIN, LOCAL_AUTHORITY)
        .fields()
        .label("createLabel", "Create label")
        .optional(HistoryOnlyGrantsCaseData::getAField)
        .list(HistoryOnlyGrantsCaseData::getNotes)
        .done();
  }
}
