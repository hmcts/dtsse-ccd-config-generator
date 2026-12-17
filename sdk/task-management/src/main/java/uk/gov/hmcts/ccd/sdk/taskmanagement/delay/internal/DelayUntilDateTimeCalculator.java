package uk.gov.hmcts.ccd.sdk.taskmanagement.delay.internal;

import java.time.LocalDateTime;
import uk.gov.hmcts.ccd.sdk.taskmanagement.delay.DelayUntilRequest;

class DelayUntilDateTimeCalculator implements DelayUntilCalculator {

  @Override
  public boolean supports(DelayUntilRequest delayUntilRequest) {
    return delayUntilRequest.getDelayUntilTime() != null
        && delayUntilRequest.getDelayUntilOrigin() == null
        && delayUntilRequest.getDelayUntil() == null;
  }

  @Override
  public LocalDateTime calculateDate(DelayUntilRequest delayUntilRequest) {
    return addTimeToDate(delayUntilRequest.getDelayUntilTime(), LocalDateTime.now());
  }
}
