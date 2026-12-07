package uk.gov.hmcts.ccd.sdk.type;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

public class AddressTypesTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  public void roundTripsAddressJsonCreator() throws Exception {
    Address address = new Address(
        "1 Street",
        "Line 2",
        "Line 3",
        "Town",
        "County",
        "SW1A 1AA",
        "UK"
    );

    String json = mapper.writeValueAsString(address);
    Address parsed = mapper.readValue(json, Address.class);

    assertThat(parsed.getAddressLine1()).isEqualTo("1 Street");
    assertThat(parsed.getAddressLine2()).isEqualTo("Line 2");
    assertThat(parsed.getAddressLine3()).isEqualTo("Line 3");
    assertThat(parsed.getPostTown()).isEqualTo("Town");
    assertThat(parsed.getCounty()).isEqualTo("County");
    assertThat(parsed.getPostCode()).isEqualTo("SW1A 1AA");
    assertThat(parsed.getCountry()).isEqualTo("UK");
  }

  @Test
  public void roundTripsAddressGlobal() throws Exception {
    AddressGlobal address = AddressGlobal.builder()
        .addressLine1("Global Street")
        .country("France")
        .build();

    String json = mapper.writeValueAsString(address);
    AddressGlobal parsed = mapper.readValue(json, AddressGlobal.class);

    assertThat(parsed.getAddressLine1()).isEqualTo("Global Street");
    assertThat(parsed.getCountry()).isEqualTo("France");
  }

  @Test
  public void constructsUkAddressVariants() {
    AddressUK uk = new AddressUK("1", "2", "3", "Town", "County", "AA1 1AA", "UK");
    assertThat(uk.getPostCode()).isEqualTo("AA1 1AA");
    assertThat(uk.getCountry()).isEqualTo("UK");

    AddressGlobalUK globalUk = new AddressGlobalUK("1", null, null, "Town", null, "AA1 1AA", "UK");
    assertThat(globalUk.getAddressLine1()).isEqualTo("1");
    assertThat(globalUk.getPostTown()).isEqualTo("Town");
  }
}
