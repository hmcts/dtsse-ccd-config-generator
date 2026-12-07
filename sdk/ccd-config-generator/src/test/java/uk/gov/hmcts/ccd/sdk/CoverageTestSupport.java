package uk.gov.hmcts.ccd.sdk;

/** Exposes package-private SDK helpers to same-module tests in nested packages. */
public final class CoverageTestSupport {

  private CoverageTestSupport() {
  }

  public static uk.gov.hmcts.ccd.sdk.api.PropertyUtils propertyUtils() {
    return new PropertyUtils();
  }
}
