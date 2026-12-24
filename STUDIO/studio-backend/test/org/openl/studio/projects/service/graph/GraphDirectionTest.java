package org.openl.studio.projects.service.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.openl.studio.common.web.JacksonEnumConverterFactory;

class GraphDirectionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @ParameterizedTest
    @EnumSource
    void isWrittenInLowerCaseAndReadInBothCases(GraphDirection direction) {
        var code = direction.name().toLowerCase(Locale.ROOT);
        var converter = new JacksonEnumConverterFactory(objectMapper).getConverter(GraphDirection.class);

        assertEquals(code, objectMapper.convertValue(direction, String.class));
        assertEquals(direction, converter.convert(code));
        assertEquals(direction, converter.convert(direction.name()));
    }
}
