package org.openl.rules.ruleservice.kafka.ser;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ResultSerializerTest {

    private final ResultSerializer serializer = new ResultSerializer(null, new ObjectMapper());

    @Test
    void writesAResultAsJson() {
        assertEquals("{\"premium\":12.5}", text(serializer.serialize("out", Map.of("premium", 12.5))));
        assertEquals("42", text(serializer.serialize("out", 42)));
        assertEquals("null", text(serializer.serialize("out", null)));
    }

    @Test
    void writesATextAsItIs() {
        assertEquals("plain \"text\"", text(serializer.serialize("out", "plain \"text\"")));
    }

    @Test
    void writesInTheConfiguredEncoding() {
        serializer.configure(Map.of("value.serializer.encoding", "UTF-16"), false);

        assertArrayEquals("café".getBytes(StandardCharsets.UTF_16), serializer.serialize("out", "café"));
        assertArrayEquals("\"café\"".getBytes(StandardCharsets.UTF_16),
                serializer.serialize("out", new StringBuilder("café")));
    }

    @Test
    void takesTheCommonEncodingWhenTheValueHasNone() {
        serializer.configure(Map.of("serializer.encoding", "ISO-8859-1"), false);

        assertArrayEquals("café".getBytes(StandardCharsets.ISO_8859_1), serializer.serialize("out", "café"));
    }

    @Test
    void prefersTheEncodingOfTheValue() {
        serializer.configure(Map.of("serializer.encoding", "ISO-8859-1", "value.serializer.encoding", "UTF-8"), false);

        assertEquals("café", text(serializer.serialize("out", "café")));
    }

    @Test
    void failsOnAResultThatCannotBeWritten() {
        var unwritable = new Object();

        var e = assertThrows(SerializationException.class, () -> serializer.serialize("out", unwritable));

        assertEquals("Failed to write a result.", e.getMessage());
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
