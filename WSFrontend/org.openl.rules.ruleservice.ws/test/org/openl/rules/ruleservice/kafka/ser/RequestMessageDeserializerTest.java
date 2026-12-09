package org.openl.rules.ruleservice.kafka.ser;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.core.OpenLService;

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
}
