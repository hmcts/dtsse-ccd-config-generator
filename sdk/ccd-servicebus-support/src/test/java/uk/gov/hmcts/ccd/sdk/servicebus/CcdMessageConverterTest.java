package uk.gov.hmcts.ccd.sdk.servicebus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import jakarta.jms.BytesMessage;
import jakarta.jms.Session;
import org.apache.qpid.jms.message.JmsBytesMessage;
import org.apache.qpid.jms.provider.amqp.message.AmqpJmsMessageFacade;
import org.apache.qpid.proton.amqp.Symbol;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class CcdMessageConverterTest {

  @Test
  void setsJsonContentTypeOnQpidBytesMessages() throws Exception {
    CcdMessageConverter converter = new CcdMessageConverter();
    converter.setObjectMapper(new ObjectMapper());

    Session session = mock(Session.class);
    JmsBytesMessage message = mock(JmsBytesMessage.class);
    AmqpJmsMessageFacade facade = mock(AmqpJmsMessageFacade.class);
    when(session.createBytesMessage()).thenReturn(message);
    when(message.getFacade()).thenReturn(facade);

    ObjectWriter writer = new ObjectMapper().writer();
    BytesMessage mapped = converter.mapToBytesMessage(java.util.Map.of("a", 1), session, writer);

    assertThat(mapped).isSameAs(message);
    org.mockito.Mockito.verify(facade)
        .setContentType(Symbol.valueOf(MediaType.APPLICATION_JSON_VALUE));
  }
}
