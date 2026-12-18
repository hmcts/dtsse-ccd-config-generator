package uk.gov.hmcts.ccd.sdk.tasklist;

import org.springframework.web.util.HtmlUtils;

final class Html {

  private Html() {
  }

  static String escape(String text) {
    return HtmlUtils.htmlEscape(text, "UTF-8");
  }
}
