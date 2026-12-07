package uk.gov.hmcts.ccd.sdk.type;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.Test;

public class CaseMessageTest {

  private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

  @Test
  public void roundTripsJsonCreatorFields() throws Exception {
    CaseMessage message = new CaseMessage(
        "id-1",
        "subject",
        "name",
        "body",
        List.of(),
        YesOrNo.YES,
        LocalDate.of(2026, 1, 2),
        OffsetDateTime.parse("2026-01-02T10:15:30+00:00"),
        "creator",
        "parent",
        "query",
        YesOrNo.NO,
        YesOrNo.YES
    );

    String json = mapper.writeValueAsString(message);
    CaseMessage parsed = mapper.readValue(json, CaseMessage.class);

    assertThat(parsed.getId()).isEqualTo("id-1");
    assertThat(parsed.getSubject()).isEqualTo("subject");
    assertThat(parsed.getName()).isEqualTo("name");
    assertThat(parsed.getBody()).isEqualTo("body");
    assertThat(parsed.getAttachments()).isEmpty();
    assertThat(parsed.getIsHearingRelated()).isEqualTo(YesOrNo.YES);
    assertThat(parsed.getHearingDate()).isEqualTo(LocalDate.of(2026, 1, 2));
    assertThat(parsed.getCreatedBy()).isEqualTo("creator");
    assertThat(parsed.getParentId()).isEqualTo("parent");
    assertThat(parsed.getMessageType()).isEqualTo("query");
    assertThat(parsed.getIsClosed()).isEqualTo(YesOrNo.NO);
    assertThat(parsed.getIsHmctsStaff()).isEqualTo(YesOrNo.YES);
  }

  @Test
  public void builderPopulatesSameFields() {
    CaseMessage message = CaseMessage.builder()
        .id("id-2")
        .subject("built")
        .isClosed(YesOrNo.YES)
        .build();

    assertThat(message.getId()).isEqualTo("id-2");
    assertThat(message.getSubject()).isEqualTo("built");
    assertThat(message.getIsClosed()).isEqualTo(YesOrNo.YES);
  }
}
