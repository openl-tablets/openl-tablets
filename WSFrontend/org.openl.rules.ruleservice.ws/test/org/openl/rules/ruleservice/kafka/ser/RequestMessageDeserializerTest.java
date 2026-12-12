package org.openl.rules.ruleservice.kafka.ser;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;
import org.openl.rules.ruleservice.kafka.KafkaHeaders;
import org.openl.rules.ruleservice.kafka.publish.MethodNotFoundException;

class RequestMessageDeserializerTest {

    public interface Service {
        String greet(String arg0, String arg1);
    }

    @Test
    void severalParametersAreReadInTheConfiguredEncoding() throws Exception {
        var service = mock(OpenLService.class);
        when(service.getServiceBean()).thenReturn(new Object());
        var method = Service.class.getMethod("greet", String.class, String.class);
        var deserializer = new RequestMessageDeserializer(service, new ObjectMapper(), method);
        deserializer.configure(Map.of("value.deserializer.encoding", "ISO-8859-1"), false);
        var rawData = "{\"arg0\":\"café\",\"arg1\":\"über\"}".getBytes(StandardCharsets.ISO_8859_1);

        var message = deserializer.deserialize("in", new RecordHeaders(), rawData);

        assertArrayEquals(new Object[]{"café", "über"}, message.getParameters());
    }

    @Test
    void aServiceThatHasFailedToInitializeIsRefused() throws Exception {
        var service = mock(OpenLService.class);
        var failure = new IllegalStateException("Compilation failed");
        when(service.getName()).thenReturn("broken");
        when(service.getException()).thenReturn(failure);
        var method = Service.class.getMethod("greet", String.class, String.class);
        var objectMapper = new ObjectMapper();

        var e = assertThrows(RuleServiceInstantiationException.class,
                () -> new RequestMessageDeserializer(service, objectMapper, method));

        assertEquals("Service 'broken' has failed to initialize.", e.getMessage());
        assertSame(failure, e.getCause());
    }

    @Test
    void methodIsLookedUpOnceWhateverTheSpacesBetweenItsParameters() throws Exception {
        var service = mock(OpenLService.class);
        when(service.getServiceBean()).thenReturn(new Object());
        doReturn(Service.class).when(service).getServiceClass();
        var deserializer = new RequestMessageDeserializer(service, new ObjectMapper(), null);
        var rawData = "{\"arg0\":\"a\",\"arg1\":\"b\"}".getBytes(StandardCharsets.UTF_8);

        for (var parameters : new String[]{"String,String", "String, String", " String ,  String "}) {
            var headers = new RecordHeaders();
            headers.add(KafkaHeaders.METHOD_NAME, "greet".getBytes(StandardCharsets.UTF_8));
            headers.add(KafkaHeaders.METHOD_PARAMETERS, parameters.getBytes(StandardCharsets.UTF_8));

            var message = deserializer.deserialize("in", headers, rawData);

            assertEquals(Service.class.getMethod("greet", String.class, String.class), message.getMethod());
            assertArrayEquals(new Object[]{"a", "b"}, message.getParameters());
        }
        // The service class is read twice to find the method, for the first message only
        verify(service, times(2)).getServiceClass();
    }

    @Test
    void methodNameHeaderWithoutAValueIsTakenForAMissingName() throws Exception {
        var service = mock(OpenLService.class);
        doReturn(Service.class).when(service).getServiceClass();
        var deserializer = new RequestMessageDeserializer(service, new ObjectMapper(), null);
        var headers = new RecordHeaders();
        headers.add(KafkaHeaders.METHOD_NAME, null);
        headers.add(KafkaHeaders.METHOD_PARAMETERS, null);

        var message = deserializer.deserialize("in", headers, "{}".getBytes(StandardCharsets.UTF_8));

        var e = assertThrows(MethodNotFoundException.class, message::getParameters);
        assertEquals("Method name is not found.", e.getMessage());
    }
}
