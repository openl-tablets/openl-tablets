package org.openl.rules.openapi;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.converter.ModelConverters;
import org.junit.jupiter.api.Test;

class ObjectMapperSupportModelResolverTest {

    @JsonSubTypes(@JsonSubTypes.Type(Child.class))
    public static class Parent {
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind")
    public static class Child extends Parent {
    }

    @Test
    void subtypeListedByParentWithoutTypeInfoGetsItsDiscriminator() {
        var converters = new ModelConverters();
        converters.addConverter(new ObjectMapperSupportModelResolver(new ObjectMapper()));

        var schemas = converters.readAll(Child.class);

        assertTrue(schemas.get("Child").getProperties().containsKey("kind"), schemas.toString());
    }
}
