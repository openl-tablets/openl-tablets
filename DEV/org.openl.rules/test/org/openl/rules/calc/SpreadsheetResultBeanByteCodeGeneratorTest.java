package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.openl.gen.ByteCodeAnnotations.list;
import static org.openl.gen.ByteCodeAnnotations.map;
import static org.openl.gen.ByteCodeAnnotations.of;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import org.junit.jupiter.api.Test;

import org.openl.gen.ByteCodeAnnotations;
import org.openl.rules.calc.SpreadsheetResultBeanByteCodeGenerator.FieldDescription;

class SpreadsheetResultBeanByteCodeGeneratorTest {

    @Test
    void storesGeneratedSuffixForDuplicateFieldName() throws Exception {
        var fields = List.of(
                new FieldDescription(Integer.class.getCanonicalName(), "Code", null, null, null),
                new FieldDescription(Integer.class.getCanonicalName(), "code", null, null, null));
        var byteCode = SpreadsheetResultBeanByteCodeGenerator.byteCode("org.openl.generated.DuplicateFields", fields);

        var generatedClass = new GeneratedClassLoader().define(byteCode);

        assertEquals("", generatedClass.getMethod("getCode").getAnnotation(SpreadsheetCell.class).suffix());
        assertEquals("1", generatedClass.getMethod("getCode1").getAnnotation(SpreadsheetCell.class).suffix());
    }

    /**
     * A cell of a vocabulary type publishes the values the type allows, on the elements when the cell holds an
     * array. Its description goes into a parameter of the getter. The annotations are read from the byte code: the
     * swagger package is not on the class path here.
     */
    @Test
    void publishesTheValuesOfAVocabularyCell() {
        var values = new String[]{"bla1", "bla2", "bla3"};
        var fields = List.of(
                new FieldDescription(String.class.getCanonicalName(), "Kind", null, "The kind", values),
                new FieldDescription(String[].class.getCanonicalName(), "Kinds", null, null, values));
        var byteCode = SpreadsheetResultBeanByteCodeGenerator.byteCode("org.openl.generated.VocabularyCells", fields);

        var members = ByteCodeAnnotations.read(byteCode);
        var kind = of(members, "getKind", "Lio/swagger/v3/oas/annotations/media/Schema;");
        assertEquals(List.of(values), list(kind.get("allowableValues")));
        var parameter = of(members, "getKind", "Lio/swagger/v3/oas/annotations/Parameter;");
        assertEquals("The kind", parameter.get("description"));
        var kinds = of(members, "getKinds", "Lio/swagger/v3/oas/annotations/media/ArraySchema;");
        assertEquals(List.of(values), list(map(kinds.get("schema")).get("allowableValues")));
    }

    /**
     * {@code valueOf} fills every property with the value of its cell, converted to the type of the property.
     */
    @Test
    void fillsTheBeanWithTheConvertedValuesOfTheCells() throws Exception {
        var fields = List.of(
                new FieldDescription(Integer.class.getCanonicalName(), "Count", "Value", null, null),
                new FieldDescription(String[].class.getCanonicalName(), "Names", "Value", null, null));
        var byteCode = SpreadsheetResultBeanByteCodeGenerator.byteCode("org.openl.generated.FilledBean", fields);
        var generatedClass = new GeneratedClassLoader().define(byteCode);
        var columns = new String[]{"Value"};
        var rows = new String[]{"Count", "Names"};
        var result = new SpreadsheetResult(new Object[][]{{5}, {new String[]{"a"}}},
                rows,
                columns,
                rows,
                columns,
                SpreadsheetResult.buildFieldsCoordinates2(columns, rows, columns, rows));
        var types = new ArrayList<Class<?>>();
        BiFunction<Object, Class<?>, Object> converter = (value, type) -> {
            types.add(type);
            return value instanceof Integer i ? i + 1 : value;
        };

        var bean = generatedClass.getMethod("valueOf", SpreadsheetResult.class, BiFunction.class)
                .invoke(null, result, converter);

        assertEquals(6, generatedClass.getMethod("getValueCount").invoke(bean));
        assertArrayEquals(new String[]{"a"}, (String[]) generatedClass.getMethod("getValueNames").invoke(bean));
        assertEquals(List.of(Integer.class, String[].class), types);
    }

    /**
     * A bean of more cells than one method can fill in the limit of its size is filled too.
     */
    @Test
    void fillsABeanOfManyCells() throws Exception {
        var count = SpreadsheetResultBeanByteCodeGenerator.CELLS_PER_METHOD * 3 + 1;
        var rows = new String[count];
        var values = new Object[count][];
        var fields = new ArrayList<FieldDescription>();
        for (var i = 0; i < count; i++) {
            rows[i] = "Step" + i;
            values[i] = new Object[]{i};
            fields.add(new FieldDescription(Integer.class.getCanonicalName(), rows[i], null, null, null));
        }
        var byteCode = SpreadsheetResultBeanByteCodeGenerator.byteCode("org.openl.generated.ManyCells", fields);
        var generatedClass = new GeneratedClassLoader().define(byteCode);
        var columns = new String[]{"Value"};
        var result = new SpreadsheetResult(values,
                rows,
                columns,
                rows,
                columns,
                SpreadsheetResult.buildFieldsCoordinates2(columns, rows, columns, rows));
        BiFunction<Object, Class<?>, Object> converter = (value, type) -> value;

        var bean = generatedClass.getMethod("valueOf", SpreadsheetResult.class, BiFunction.class)
                .invoke(null, result, converter);

        assertEquals(0, generatedClass.getMethod("getStep0").invoke(bean));
        assertEquals(count - 1, generatedClass.getMethod("getStep" + (count - 1)).invoke(bean));
    }

    /**
     * A spreadsheet result is converted to its bean through the {@code valueOf} of the bean, which a class without
     * it lacks.
     */
    @Test
    void createsTheBeanOfASpreadsheetResult() throws Exception {
        var fields = List.of(new FieldDescription(Integer.class.getCanonicalName(), "Count", null, null, null));
        var byteCode = SpreadsheetResultBeanByteCodeGenerator.byteCode("org.openl.generated.CreatedBean", fields);
        var generatedClass = new GeneratedClassLoader().define(byteCode);
        var columns = new String[]{"Value"};
        var rows = new String[]{"Count"};
        var result = new SpreadsheetResult(new Object[][]{{7}},
                rows,
                columns,
                rows,
                columns,
                SpreadsheetResult.buildFieldsCoordinates2(columns, rows, columns, rows));

        for (var i = 0; i < 2; i++) {
            var bean = CustomSpreadsheetResultOpenClass.createBean(generatedClass, result, null);
            assertEquals(7, generatedClass.getMethod("getCount").invoke(bean));
        }
        assertThrows(IllegalStateException.class,
                () -> CustomSpreadsheetResultOpenClass.createBean(String.class, result, null));
    }

    private static final class GeneratedClassLoader extends ClassLoader {

        private GeneratedClassLoader() {
            super(SpreadsheetResultBeanByteCodeGeneratorTest.class.getClassLoader());
        }

        private Class<?> define(byte[] byteCode) {
            return defineClass(null, byteCode, 0, byteCode.length);
        }
    }
}
