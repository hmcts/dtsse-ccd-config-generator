package uk.gov.hmcts.ccd.sdk.type;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.Test;

public class PlatformComplexTypesTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  public void roundTripsCaseQueriesCollection() throws Exception {
    CaseQueriesCollection collection = new CaseQueriesCollection(
        "Applicant",
        "applicant",
        List.of()
    );

    String json = mapper.writeValueAsString(collection);
    CaseQueriesCollection parsed = mapper.readValue(json, CaseQueriesCollection.class);

    assertThat(parsed.getPartyName()).isEqualTo("Applicant");
    assertThat(parsed.getRoleOnCase()).isEqualTo("applicant");
    assertThat(parsed.getCaseMessages()).isEmpty();
  }

  @Test
  public void roundTripsJudicialUser() throws Exception {
    JudicialUser user = new JudicialUser("idam-1", "code-1");
    JudicialUser parsed = mapper.readValue(mapper.writeValueAsString(user), JudicialUser.class);

    assertThat(parsed.getIdamId()).isEqualTo("idam-1");
    assertThat(parsed.getPersonalCode()).isEqualTo("code-1");
    assertThat(JudicialUser.builder().idamId("x").personalCode("y").build().getPersonalCode())
        .isEqualTo("y");
  }

  @Test
  public void flagTypeExposesReasonDescriptionAndCode() {
    assertThat(FlagType.APPELLANT_ABROAD.getReason()).isEqualTo("Appellant abroad");
    assertThat(FlagType.APPELLANT_ABROAD.getDescription()).isEqualTo("Appellant abroad");
    assertThat(FlagType.APPELLANT_ABROAD.getFlagCode()).isEqualTo("0");
    assertThat(FlagType.OTHER.getFlagCode()).isEqualTo("1");
  }

  @Test
  public void markerComplexTypesAreConstructible() {
    assertThat(new WaysToPay()).isNotNull();
    assertThat(new ComponentLauncher()).isNotNull();
    assertThat(new FlagLauncher()).isNotNull();
  }
}
