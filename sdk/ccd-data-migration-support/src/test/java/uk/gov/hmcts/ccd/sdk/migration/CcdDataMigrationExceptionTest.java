package uk.gov.hmcts.ccd.sdk.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CcdDataMigrationExceptionTest {

  @Test
  void constructorsPreserveMessageAndCause() {
    RuntimeException cause = new RuntimeException("root");
    CcdDataMigrationException withCause = new CcdDataMigrationException("cutover failed", cause);

    assertThat(withCause).hasMessage("cutover failed").hasCause(cause);
    assertThat(new CcdDataMigrationException("alone")).hasMessage("alone").hasNoCause();
  }
}
