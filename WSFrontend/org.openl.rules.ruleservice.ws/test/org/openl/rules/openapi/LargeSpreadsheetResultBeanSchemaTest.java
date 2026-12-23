package org.openl.rules.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;

import org.openl.rules.calc.SpreadsheetResultBeans;
import org.openl.rules.serialization.JacksonObjectMapperFactoryBean;

/**
 * The bean of a spreadsheet result with more properties than one Java class has room for takes them from interfaces.
 * Its OpenAPI schema is the schema of a bean of one class.
 *
 * @author Yury Molchan
 */
class LargeSpreadsheetResultBeanSchemaTest {

    @Test
    void aBeanOfInterfacesHasTheSchemaOfABeanOfOneClass() throws Exception {
        var shared = SpreadsheetResultBeans.policy(2, false);
        assertEquals(5, shared.getInterfaces().length);

        var schemas = schemas(shared);

        assertEquals(List.of("Policy"), List.copyOf(schemas.keySet()));
        var properties = properties(schemas);
        assertEquals(List.of("Premium", "Kind", "Count", "Absent", "Total"), List.copyOf(properties.keySet()));
        assertEquals(List.of("Auto", "Home"), properties.get("Kind").getEnum());
        var oneClass = schemas(SpreadsheetResultBeans.policy(Integer.MAX_VALUE, false));
        assertEquals(oneClass, schemas);
        assertEquals(List.copyOf(properties(oneClass).keySet()), List.copyOf(properties.keySet()));
    }

    /**
     * The schema of the bean of any spreadsheet result has no properties: its getters are hidden, in the interfaces
     * too.
     */
    @Test
    void theHiddenPropertiesOfABeanOfInterfacesStayOutOfItsSchema() throws Exception {
        var schemas = schemas(SpreadsheetResultBeans.policy(2, true));

        assertNull(schemas.get("Policy").getProperties());
        assertEquals(schemas(SpreadsheetResultBeans.policy(Integer.MAX_VALUE, true)), schemas);
    }

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema> properties(Map<String, Schema> schemas) {
        return schemas.get("Policy").getProperties();
    }

    @SuppressWarnings("rawtypes")
    private static Map<String, Schema> schemas(Class<?> beanClass) throws ClassNotFoundException {
        var factory = new JacksonObjectMapperFactoryBean();
        factory.setClassLoader(beanClass.getClassLoader());
        var converters = new ModelConverters();
        converters.addConverter(new ObjectMapperSupportModelResolver(factory.createJacksonObjectMapper()));
        return converters.readAll(beanClass);
    }
}
