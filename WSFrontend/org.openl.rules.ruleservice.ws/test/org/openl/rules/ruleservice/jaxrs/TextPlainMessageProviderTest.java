package org.openl.rules.ruleservice.jaxrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Date;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TextPlainMessageProviderTest {

    private static final Annotation[] NO_ANNOTATIONS = new Annotation[0];

    private final TextPlainMessageProvider provider = new TextPlainMessageProvider(JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build());

    @ParameterizedTest
    @ValueSource(classes = {Double.class, double.class, Float.class, float.class, BigDecimal.class, Date.class,
            LocalDate.class, Number.class})
    void handlesPlainTextOfNumbersAndDates(Class<?> type) {
        assertTrue(provider.isReadable(type, type, NO_ANNOTATIONS, MediaType.TEXT_PLAIN_TYPE));
        assertTrue(provider.isWriteable(type, type, NO_ANNOTATIONS, MediaType.TEXT_PLAIN_TYPE));
        assertTrue(provider.isReadable(type, type, NO_ANNOTATIONS, MediaType.valueOf("text/plain;charset=UTF-8")));
    }

    @ParameterizedTest
    @ValueSource(classes = {String.class, Integer.class, Boolean.class})
    void leavesOtherTypesToOtherProviders(Class<?> type) {
        assertFalse(provider.isReadable(type, type, NO_ANNOTATIONS, MediaType.TEXT_PLAIN_TYPE));
        assertFalse(provider.isWriteable(type, type, NO_ANNOTATIONS, MediaType.TEXT_PLAIN_TYPE));
    }

    @Test
    void leavesOtherMediaTypesToOtherProviders() {
        assertFalse(provider.isReadable(Double.class, Double.class, NO_ANNOTATIONS, MediaType.APPLICATION_JSON_TYPE));
        assertFalse(provider.isWriteable(Double.class, Double.class, NO_ANNOTATIONS, MediaType.APPLICATION_XML_TYPE));
    }

    @Test
    void readsAValueFromPlainText() throws IOException {
        assertEquals(12.5, read(Double.class, "12.5"));
        assertEquals(new BigDecimal("1000.10"), read(BigDecimal.class, "1000.10"));
        assertEquals(LocalDate.of(2024, 1, 31), read(LocalDate.class, "2024-01-31"));
    }

    @Test
    void readsAValueAroundWhichTheTextHasWhitespace() throws IOException {
        assertEquals(12.5, read(Double.class, "12.5\n"));
        assertEquals(new BigDecimal("1000.10"), read(BigDecimal.class, " 1000.10\r\n"));
        assertEquals(LocalDate.of(2024, 1, 31), read(LocalDate.class, "\t2024-01-31 "));
    }

    @Test
    void closesTheRequestStream() throws IOException {
        var closed = new boolean[1];
        var stream = new ByteArrayInputStream("1.5".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() throws IOException {
                closed[0] = true;
                super.close();
            }
        };

        provider.readFrom(Double.class, Double.class, NO_ANNOTATIONS, MediaType.TEXT_PLAIN_TYPE,
                new MultivaluedHashMap<>(), stream);

        assertTrue(closed[0]);
    }

    @Test
    void writesAValueAsPlainText() throws IOException {
        assertEquals("12.5", write(12.5));
        assertEquals("1000.10", write(new BigDecimal("1000.10")));
        assertEquals("2024-01-31", write(LocalDate.of(2024, 1, 31)), "a date is written without quotes");
    }

    private Object read(Class<?> type, String text) throws IOException {
        return provider.readFrom(type, type, NO_ANNOTATIONS, MediaType.TEXT_PLAIN_TYPE, new MultivaluedHashMap<>(),
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private String write(Object value) throws IOException {
        var out = new ByteArrayOutputStream();
        provider.writeTo(value, value.getClass(), value.getClass(), NO_ANNOTATIONS, MediaType.TEXT_PLAIN_TYPE,
                new MultivaluedHashMap<>(), out);
        return out.toString(StandardCharsets.UTF_8);
    }
}
