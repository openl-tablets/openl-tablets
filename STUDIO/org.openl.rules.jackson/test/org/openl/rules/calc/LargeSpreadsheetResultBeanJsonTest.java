package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.UnaryOperator;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import org.openl.rules.calc.SpreadsheetResultBeanByteCodeGenerator.FieldDescription;
import org.openl.rules.serialization.JacksonObjectMapperFactoryBean;
import org.openl.rules.serialization.spr.SpreadsheetResultBeanSerializer;

/**
 * The bean of a spreadsheet result with more properties than one Java class has room for takes them from interfaces.
 * It is written to JSON and read from it as a bean of one class: the same properties, in the same order.
 *
 * <p>The test lives in the package of the generator to make a bean of a few properties that is shared out as a
 * large one is.
 *
 * @author Yury Molchan
 */
class LargeSpreadsheetResultBeanJsonTest {

    private static final String NAME = "org.openl.generated.spreadsheetresults.Policy";

    @Test
    void writesABeanOfInterfacesAsABeanOfOneClass() throws Exception {
        var oneClass = define(Integer.MAX_VALUE);
        var shared = define(2);
        assertEquals(2, oneClass.getInterfaces().length);
        assertEquals(5, shared.getInterfaces().length);
        var mapper = mapper(JsonInclude.Include.NON_NULL);

        var json = mapper.writeValueAsString(bean(shared));

        assertEquals("""
            {"Premium":120.5,"Number":"P-1","Total":7}""", json);
        assertEquals(mapper.writeValueAsString(bean(oneClass)), json);
        assertTrue(mapper.getSerializerProviderInstance()
                .findValueSerializer(shared) instanceof SpreadsheetResultBeanSerializer);
    }

    @Test
    void writesTheEmptyPropertiesOfABeanOfInterfacesInTheOrderOfABeanOfOneClass() throws Exception {
        var mapper = mapper(JsonInclude.Include.ALWAYS);

        var json = mapper.writeValueAsString(bean(define(2)));

        assertEquals("""
            {"Premium":120.5,"Number":"P-1","Count":null,"Absent":null,"Total":7}""", json);
        assertEquals(mapper.writeValueAsString(bean(define(Integer.MAX_VALUE))), json);
    }

    @Test
    void readsABeanOfInterfacesAsABeanOfOneClass() throws Exception {
        var mapper = mapper(JsonInclude.Include.NON_NULL);
        var json = """
            {"Total":7,"Number":"P-1","Premium":120.5}""";
        var shared = define(2);

        var bean = mapper.readValue(json, shared);

        assertEquals(7, shared.getMethod("getTotal").invoke(bean));
        assertEquals(mapper.writeValueAsString(mapper.readValue(json, define(Integer.MAX_VALUE))),
                mapper.writeValueAsString(bean));
    }

    private static ObjectMapper mapper(JsonInclude.Include inclusion) throws ClassNotFoundException {
        var factory = new JacksonObjectMapperFactoryBean();
        factory.setClassLoader(LargeSpreadsheetResultBeanJsonTest.class.getClassLoader());
        factory.setSerializationInclusion(inclusion);
        return factory.createJacksonObjectMapper();
    }

    /** A bean with the values of some of its cells: of a cell in the first interface and of one in the last. */
    private static Object bean(Class<?> beanClass) {
        var columns = new String[]{"Value"};
        var rows = new String[]{"Premium", "Number", "Total"};
        var result = new SpreadsheetResult(new Object[][]{{120.5}, {"P-1"}, {7}},
                rows,
                columns,
                rows,
                columns,
                SpreadsheetResult.buildFieldsCoordinates2(columns, rows, columns, rows));
        return CustomSpreadsheetResultOpenClass.createBean(beanClass, result, null);
    }

    private static Class<?> define(int partSize) {
        var fields = List.of(new FieldDescription(Double.class.getCanonicalName(), "Premium", null, null, null),
                new FieldDescription(String.class.getCanonicalName(), "Number", null, null, null),
                new FieldDescription(Integer.class.getCanonicalName(), "Count", null, null, null),
                new FieldDescription(String.class.getCanonicalName(), "Absent", null, null, null),
                new FieldDescription(Integer.class.getCanonicalName(), "Total", null, null, null));
        var classes = SpreadsheetResultBeanByteCodeGenerator.byteCode(NAME, fields, UnaryOperator.identity(), partSize);
        var loader = new ClassLoader(LargeSpreadsheetResultBeanJsonTest.class.getClassLoader()) {
            private Class<?> define(byte[] byteCode) {
                return defineClass(null, byteCode, 0, byteCode.length);
            }
        };
        Class<?> beanClass = null;
        for (var byteCode : classes.values()) {
            beanClass = loader.define(byteCode);
        }
        return beanClass;
    }
}
