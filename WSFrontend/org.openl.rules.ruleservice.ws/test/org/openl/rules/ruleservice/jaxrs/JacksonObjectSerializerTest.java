package org.openl.rules.ruleservice.jaxrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import org.openl.rules.ruleservice.storelogdata.ProcessingException;

/**
 * Reads and writes the values of a store log data advice as JSON.
 *
 * @author Yury Molchan
 */
class JacksonObjectSerializerTest {

    private final JacksonObjectSerializer serializer = new JacksonObjectSerializer(new ObjectMapper());

    @Test
    void readsTheValueOfTheType() throws ProcessingException {
        assertEquals(Map.of("name", "John"), serializer.readValue("{\"name\":\"John\"}", Map.class));
    }

    @Test
    void malformedTextIsAProcessingException() {
        var e = assertThrows(ProcessingException.class, () -> serializer.readValue("{", Map.class));
        assertInstanceOf(JsonProcessingException.class, e.getCause());
    }

    @Test
    void writesAValueAndKeepsAText() throws ProcessingException {
        assertEquals("{\"name\":\"John\"}", serializer.writeValueAsString(Map.of("name", "John")));
        assertEquals("{raw", serializer.writeValueAsString("{raw"));
    }
}
