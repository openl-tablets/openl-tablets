package org.openl.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.StringSchema;
import org.junit.jupiter.api.Test;

import org.openl.rules.model.scaffolding.TypeInfo;
import org.openl.rules.openapi.OpenAPIRefResolver;
import org.openl.rules.openapi.impl.OpenAPIScaffoldingConverter;
import org.openl.rules.openapi.impl.OpenAPITypeUtils;

class ConverterStateTest {

    @Test
    void aConversionLeavesTheTypesOfLaterConversionsAsTheyAre() {
        new OpenAPIScaffoldingConverter().extractProjectModel("test.converter/problems/schema_named_string.json");

        var type = OpenAPITypeUtils.extractType(new OpenAPIRefResolver(new OpenAPI()), new StringSchema(), false);
        assertEquals(TypeInfo.Type.OBJECT, type.getType());
    }
}
