package org.openl.rules.ruleservice.jaxrs;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Set;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.MessageBodyReader;
import jakarta.ws.rs.ext.MessageBodyWriter;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;

import org.openl.util.StringUtils;

@RequiredArgsConstructor
@SuppressWarnings("rawtypes")
public class TextPlainMessageProvider implements MessageBodyWriter, MessageBodyReader {

    private static final Set<Class<?>> DATE_TYPE_SET = Set.of(
            Double.class, Double.TYPE, Float.class, Float.TYPE, BigDecimal.class, Date.class, Instant.class,
            ZonedDateTime.class, LocalDateTime.class, LocalDate.class, LocalTime.class);

    private final ObjectMapper objectMapper;

    @Override
    public boolean isWriteable(Class aClass, Type type, Annotation[] annotations, MediaType mediaType) {
        return isAcceptable(aClass, mediaType);
    }

    @Override
    public boolean isReadable(Class aClass, Type type, Annotation[] annotations, MediaType mediaType) {
        return isAcceptable(aClass, mediaType);
    }

    @SuppressWarnings("unchecked")
    private boolean isAcceptable(Class aClass, MediaType mediaType) {
        return MediaType.TEXT_PLAIN_TYPE.isCompatible(mediaType) && DATE_TYPE_SET.stream()
                .anyMatch(aClass::isAssignableFrom);
    }

    @SuppressWarnings("unchecked")
    @Override
    public Object readFrom(Class aClass,
                           Type type,
                           Annotation[] annotations,
                           MediaType mediaType,
                           MultivaluedMap multivaluedMap,
                           InputStream inputStream) throws IOException, WebApplicationException {
        // Without closing the stream it is not working as expected. Other implementations from CXF also close the
        // stream implicitly. But in the interface pointed that it should be done by a caller, not inside
        // implementations.
        try (inputStream) {
            // A text file or a terminal often ends the value with a line break
            final var str = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8).strip();
            return objectMapper.readValue(quote(str), aClass);
        }
    }

    @Override
    public void writeTo(Object o,
                        Class aClass,
                        Type type,
                        Annotation[] annotations,
                        MediaType mediaType,
                        MultivaluedMap multivaluedMap,
                        OutputStream outputStream) throws IOException {

        var str = unquote(objectMapper.writeValueAsString(o));
        outputStream.write(str.getBytes(StandardCharsets.UTF_8));
    }

    private String quote(String str) {
        return "\"" + str + "\"";
    }

    private String unquote(String str) {
        if (StringUtils.isEmpty(str) || !str.startsWith("\"") || !str.endsWith("\"")) {
            return str;
        }
        return str.substring(1, str.length() - 1);
    }
}
