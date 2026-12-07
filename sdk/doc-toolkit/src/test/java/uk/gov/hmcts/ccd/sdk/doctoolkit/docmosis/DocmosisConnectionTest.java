package uk.gov.hmcts.ccd.sdk.doctoolkit.docmosis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class DocmosisConnectionTest {

  private static final URI ENDPOINT = URI.create("https://docmosis.example/rs/convert");
  private static final String ACCESS_KEY = "secret-key";
  private static final Duration CONNECT = Duration.ofSeconds(10);
  private static final Duration READ = Duration.ofSeconds(60);
  private static final long MAX_BYTES = DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES;

  @Test
  void rejectsMissingAccessKey() {
    assertThatThrownBy(() -> new DocmosisConnection(ENDPOINT, null, CONNECT, READ, MAX_BYTES))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("accessKey must be provided");
    assertThatThrownBy(() -> new DocmosisConnection(ENDPOINT, "  ", CONNECT, READ, MAX_BYTES))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("accessKey must be provided");
  }

  @Test
  void rejectsNonAbsoluteEndpoint() {
    assertThatThrownBy(() -> new DocmosisConnection(URI.create("/rs/convert"), ACCESS_KEY, CONNECT,
        READ, MAX_BYTES))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("convertEndpoint must be an absolute URI");
    assertThatThrownBy(() -> new DocmosisConnection(null, ACCESS_KEY, CONNECT, READ, MAX_BYTES))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("convertEndpoint must be an absolute URI");
  }

  @Test
  void rejectsInvalidTimeouts() {
    assertThatThrownBy(() -> connection(CONNECT, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("readTimeout must be positive");
    assertThatThrownBy(() -> connection(Duration.ZERO, READ))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("connectTimeout must be positive");
    assertThatThrownBy(() -> connection(Duration.ofSeconds(-1), READ))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("connectTimeout must be positive");
    assertThatThrownBy(() -> connection(null, READ))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("connectTimeout must be positive");
    assertThatThrownBy(() -> connection(CONNECT, Duration.ofMinutes(6)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("readTimeout must not exceed");
  }

  @Test
  void rejectsNonPositiveMaxSourceBytes() {
    assertThatThrownBy(() -> new DocmosisConnection(ENDPOINT, ACCESS_KEY, CONNECT, READ, 0))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxSourceBytes must be positive");
    assertThatThrownBy(() -> new DocmosisConnection(ENDPOINT, ACCESS_KEY, CONNECT, READ, -1))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxSourceBytes must be positive");
  }

  @Test
  void toStringRedactsAccessKey() {
    DocmosisConnection connection =
        new DocmosisConnection(ENDPOINT, ACCESS_KEY, CONNECT, READ, MAX_BYTES);

    assertThat(connection.toString())
        .contains("accessKey=<redacted>")
        .doesNotContain(ACCESS_KEY);
  }

  @Test
  void withDefaultsUsesStandardLimits() {
    DocmosisConnection connection = DocmosisConnection.withDefaults(ENDPOINT, ACCESS_KEY);

    assertThat(connection.connectTimeout()).isEqualTo(DocmosisConnection.DEFAULT_CONNECT_TIMEOUT);
    assertThat(connection.readTimeout()).isEqualTo(DocmosisConnection.DEFAULT_READ_TIMEOUT);
    assertThat(connection.maxSourceBytes()).isEqualTo(DocmosisConnection.DEFAULT_MAX_SOURCE_BYTES);
  }

  private static DocmosisConnection connection(Duration connect, Duration read) {
    return new DocmosisConnection(ENDPOINT, ACCESS_KEY, connect, read, MAX_BYTES);
  }
}