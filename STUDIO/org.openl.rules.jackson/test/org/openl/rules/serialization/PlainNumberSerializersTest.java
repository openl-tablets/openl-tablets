package org.openl.rules.serialization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Writes the floating point numbers of a rule result without the scientific notation.
 */
class PlainNumberSerializersTest {

    private static ObjectMapper mapper(DefaultTypingMode typing) throws ClassNotFoundException {
        var bean = new JacksonObjectMapperFactoryBean();
        bean.setDefaultTypingMode(typing);
        return bean.createJacksonObjectMapper();
    }

    @ParameterizedTest
    @CsvSource({"1.0E10, 10000000000", "1.0E-5, 0.000010", "0.1, 0.1", "123.456, 123.456", "-2.5E-3, -0.0025"})
    void writesADoubleWithoutAnExponent(double value, String json) throws Exception {
        var mapper = mapper(DefaultTypingMode.DISABLED);

        assertEquals(json, mapper.writeValueAsString(value));
        assertEquals(value, mapper.readValue(json, Double.class));
    }

    @ParameterizedTest
    @CsvSource({"1.0E10, 10000000000", "1.0E-5, 0.000010", "0.1, 0.1",
            "3.4028235E38, 340282350000000000000000000000000000000"})
    void writesAFloatWithoutAnExponent(float value, String json) throws Exception {
        var mapper = mapper(DefaultTypingMode.DISABLED);

        assertEquals(json, mapper.writeValueAsString(value));
        assertEquals(value, mapper.readValue(json, Float.class));
    }

    @Test
    void writesTheValuesThatAreNoNumberAsJacksonDoes() throws Exception {
        var mapper = mapper(DefaultTypingMode.DISABLED);

        assertEquals("\"NaN\"", mapper.writeValueAsString(Double.NaN));
        assertEquals("\"-Infinity\"", mapper.writeValueAsString(Double.NEGATIVE_INFINITY));
        assertEquals("\"Infinity\"", mapper.writeValueAsString(Float.POSITIVE_INFINITY));
    }

    @ParameterizedTest
    @EnumSource(DefaultTypingMode.class)
    void writesADoubleOfAnObjectFieldAsAPlainNumber(DefaultTypingMode typing) throws Exception {
        var mapper = mapper(typing);

        var json = mapper.writeValueAsString(Map.of("a", 1.0E10));

        assertTrue(json.contains("10000000000"), json);
        assertFalse(json.contains("E"), json);
    }
}
