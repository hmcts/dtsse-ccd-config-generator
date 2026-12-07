package uk.gov.hmcts.ccd.sdk.impl.cdam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedCaseEvent;
import uk.gov.hmcts.ccd.decentralised.dto.DecentralisedEventDetails;
import uk.gov.hmcts.ccd.domain.model.definition.CaseDetails;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;
import uk.gov.hmcts.reform.ccd.document.am.feign.CaseDocumentClient;
import uk.gov.hmcts.reform.ccd.document.am.model.CaseDocumentsMetadata;
import uk.gov.hmcts.reform.ccd.document.am.model.DocumentHashToken;

class CdamAttachServiceTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Test
  void returnsStrippedDataWithoutCallingCdamWhenNoNewTokens() throws Exception {
    CaseDocumentHashScanner scanner = mock(CaseDocumentHashScanner.class);
    CaseDocumentClient client = mock(CaseDocumentClient.class);
    AuthTokenGenerator auth = mock(AuthTokenGenerator.class);
    JsonNode post = MAPPER.readTree("{\"a\":1}");
    JsonNode stripped = MAPPER.readTree("{\"a\":1,\"stripped\":true}");
    when(scanner.findNewDocumentHashTokens(any(), eq(post))).thenReturn(List.of());
    when(scanner.stripDocumentHashes(post)).thenReturn(stripped);

    JsonNode result = new CdamAttachService(scanner, client, auth)
        .attachNewDocumentsAndStripHashes("Bearer u", event(), null, post);

    assertThat(result).isSameAs(stripped);
    verify(client, never()).patchDocument(anyString(), anyString(), any());
  }

  @Test
  void attachesDocumentsAndReturnsStrippedDataWhenTokensArePresent() throws Exception {
    CaseDocumentHashScanner scanner = mock(CaseDocumentHashScanner.class);
    CaseDocumentClient client = mock(CaseDocumentClient.class);
    AuthTokenGenerator auth = mock(AuthTokenGenerator.class);
    JsonNode post = MAPPER.readTree("""
        {"document":{"document_hash":"hash-token"}}
        """);
    JsonNode stripped = MAPPER.readTree("""
        {"document":{}}
        """);
    when(scanner.findNewDocumentHashTokens(any(), eq(post)))
        .thenReturn(List.of(new DocumentHashToken("22222222-2222-2222-2222-222222222222", "hash-token")));
    when(scanner.stripDocumentHashes(post)).thenReturn(stripped);
    when(auth.generate()).thenReturn("s2s");

    JsonNode result = new CdamAttachService(scanner, client, auth)
        .attachNewDocumentsAndStripHashes("Bearer u", event(), null, post);

    assertThat(result).isSameAs(stripped);
    verify(client).patchDocument(eq("Bearer u"), eq("s2s"), any(CaseDocumentsMetadata.class));
  }

  @Test
  void wrapsClientFailuresAsCdamAttachException() throws Exception {
    CaseDocumentHashScanner scanner = mock(CaseDocumentHashScanner.class);
    CaseDocumentClient client = mock(CaseDocumentClient.class);
    AuthTokenGenerator auth = mock(AuthTokenGenerator.class);
    JsonNode post = MAPPER.readTree("{}");
    when(scanner.findNewDocumentHashTokens(any(), eq(post)))
        .thenReturn(List.of(new DocumentHashToken("22222222-2222-2222-2222-222222222222", "h")));
    when(scanner.stripDocumentHashes(post)).thenReturn(post);
    when(auth.generate()).thenReturn("s2s");
    doThrow(new RuntimeException("cdam down"))
        .when(client).patchDocument(eq("Bearer u"), eq("s2s"), any(CaseDocumentsMetadata.class));

    assertThatThrownBy(() -> new CdamAttachService(scanner, client, auth)
        .attachNewDocumentsAndStripHashes("Bearer u", event(), null, post))
        .isInstanceOf(CdamAttachException.class)
        .hasMessageContaining("Unable to attach CDAM documents")
        .hasMessageContaining("documentCount=1");
  }

  private static DecentralisedCaseEvent event() {
    CaseDetails caseDetails = new CaseDetails();
    caseDetails.setReference(42L);
    caseDetails.setJurisdiction("DIVORCE");
    caseDetails.setCaseTypeId("NFD");
    caseDetails.setData(Map.of());
    return DecentralisedCaseEvent.builder()
        .caseDetails(caseDetails)
        .eventDetails(DecentralisedEventDetails.builder()
            .caseType("NFD")
            .eventId("submit")
            .build())
        .build();
  }
}
