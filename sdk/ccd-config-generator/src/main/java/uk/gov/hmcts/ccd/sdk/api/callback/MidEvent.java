package uk.gov.hmcts.ccd.sdk.api.callback;

import uk.gov.hmcts.ccd.sdk.api.CaseDetails;

@FunctionalInterface
public interface MidEvent<T, S> {
  AboutToStartOrSubmitResponse<T, S> handle(CaseDetails<T, S> details, CaseDetails<T, S> detailsBefore);

  /**
   * As {@link #handle(CaseDetails, CaseDetails)}, told whether the user has acknowledged the warnings an earlier
   * response returned for this page, as CCD's {@code ignore_warning}. Override it to return no warnings once they
   * are acknowledged.
   */
  default AboutToStartOrSubmitResponse<T, S> handle(CaseDetails<T, S> details, CaseDetails<T, S> detailsBefore,
                                                    boolean ignoreWarning) {
    return handle(details, detailsBefore);
  }

}
