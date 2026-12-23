package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.openl.gen.ByteCodeAnnotations.list;
import static org.openl.gen.ByteCodeAnnotations.map;
import static org.openl.gen.ByteCodeAnnotations.of;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlType;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassTooLargeException;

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
     * {@code valueOf} fills every property with the value of its cell, converted to the type of the property. The
     * cells are converted in no certain order.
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
        assertEquals(Set.of(Integer.class, String[].class), Set.copyOf(types));
        assertEquals(2, types.size());
    }

    /**
     * A bean of far more properties than a result has cells, as the bean of any spreadsheet result is, takes the
     * cells of the result only: no other property is converted, and each of them is empty. A cell the bean has no
     * property for is left out.
     */
    @Test
    void fillsOnlyThePropertiesTheResultHasCellsFor() throws Exception {
        var fields = new ArrayList<FieldDescription>();
        fields.add(new FieldDescription(Integer.class.getCanonicalName(), "Count", null, null, null));
        for (var i = 0; i < 100; i++) {
            fields.add(new FieldDescription(String.class.getCanonicalName(), "Other" + i, null, null, null));
        }
        var byteCode = SpreadsheetResultBeanByteCodeGenerator.byteCode("org.openl.generated.AnyResult", fields);
        var generatedClass = new GeneratedClassLoader().define(byteCode);
        var columns = new String[]{"Value"};
        var rows = new String[]{"Count", "Unknown", "Other7"};
        var result = new SpreadsheetResult(new Object[][]{{5}, {"left out"}, {null}},
                rows,
                columns,
                rows,
                columns,
                SpreadsheetResult.buildFieldsCoordinates2(columns, rows, columns, rows));
        var converted = new ArrayList<Object>();
        BiFunction<Object, Class<?>, Object> converter = (value, type) -> {
            converted.add(value);
            return value;
        };

        var bean = generatedClass.getMethod("valueOf", SpreadsheetResult.class, BiFunction.class)
                .invoke(null, result, converter);

        assertEquals(5, generatedClass.getMethod("getCount").invoke(bean));
        assertNull(generatedClass.getMethod("getOther7").invoke(bean));
        assertNull(generatedClass.getMethod("getOther99").invoke(bean));
        assertEquals(2, converted.size());
        assertTrue(converted.contains(5));
        assertTrue(converted.contains(null));
    }

    /**
     * A bean made empty, as one read from a request is, keeps what its setters are given.
     */
    @Test
    void anEmptyBeanKeepsTheValuesSet() throws Exception {
        var fields = List.of(new FieldDescription(Integer.class.getCanonicalName(), "Count", null, null, null),
                new FieldDescription(String.class.getCanonicalName(), "Name", null, null, null));
        var byteCode = SpreadsheetResultBeanByteCodeGenerator.byteCode("org.openl.generated.EmptyBean", fields);
        var generatedClass = new GeneratedClassLoader().define(byteCode);

        var bean = generatedClass.getConstructor().newInstance();
        generatedClass.getMethod("setCount", Integer.class).invoke(bean, 3);

        assertEquals(3, generatedClass.getMethod("getCount").invoke(bean));
        assertNull(generatedClass.getMethod("getName").invoke(bean));
    }

    /**
     * A bean of thousands of cells is filled too: its class has no code for each cell to fill, which would not fit
     * in the limit of the size of a method.
     */
    @Test
    void fillsABeanOfManyCells() throws Exception {
        var count = 3001;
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

    /**
     * A bean of more properties than one class has room for is the bean class and the interfaces that declare its
     * properties.
     */
    @Test
    void aBeanTooLargeForOneClassTakesItsPropertiesFromInterfaces() {
        var count = 11_000;
        var fields = new ArrayList<FieldDescription>();
        for (var i = 0; i < count; i++) {
            fields.add(new FieldDescription(Integer.class.getCanonicalName(), "Step" + i, null, null, null));
        }
        var name = "org.openl.generated.TooLarge";
        assertThrows(ClassTooLargeException.class, () -> SpreadsheetResultBeanByteCodeGenerator.byteCode(name, fields));

        var classes = SpreadsheetResultBeanByteCodeGenerator.byteCode(name, fields, UnaryOperator.identity());

        var parts = Math.ceilDiv(count, SpreadsheetResultBeanByteCodeGenerator.PART_SIZE);
        assertEquals(parts + 1, classes.size());
        assertEquals(name + "$Part1", classes.firstEntry().getKey());
        assertEquals(name, classes.lastEntry().getKey());
    }

    /**
     * A bean that fits one class stays that class.
     */
    @Test
    void aBeanThatFitsOneClassIsThatClass() {
        var fields = List.of(new FieldDescription(Integer.class.getCanonicalName(), "Count", null, null, null));
        var name = "org.openl.generated.OneClass";

        var classes = SpreadsheetResultBeanByteCodeGenerator.byteCode(name, fields, UnaryOperator.identity());

        assertEquals(List.of(name), List.copyOf(classes.keySet()));
        assertArrayEquals(SpreadsheetResultBeanByteCodeGenerator.byteCode(name, fields), classes.get(name));
    }

    /**
     * The properties are shared out among the interfaces by the number asked for, the last one taking the rest. Such
     * a bean is filled, read and changed as a bean of one class, and its class keeps the order of the properties.
     */
    @Test
    void aBeanOfInterfacesWorksAsABeanOfOneClass() throws Exception {
        var rows = new String[]{"Step0", "Step1", "Step2", "Step3", "Step4"};
        var fields = new ArrayList<FieldDescription>();
        for (var row : rows) {
            fields.add(new FieldDescription(Integer.class.getCanonicalName(), row, null, null, null));
        }
        var name = "org.openl.generated.Shared";

        var classes = SpreadsheetResultBeanByteCodeGenerator.byteCode(name, fields, UnaryOperator.identity(), 2);

        assertEquals(List.of(name + "$Part1", name + "$Part2", name + "$Part3", name), List.copyOf(classes.keySet()));
        assertEquals(Set.of("getStep4"), ByteCodeAnnotations.read(classes.get(name + "$Part3")).keySet());
        assertEquals(Set.of(ByteCodeAnnotations.CLASS), ByteCodeAnnotations.read(classes.get(name)).keySet());
        var loader = new GeneratedClassLoader();
        Class<?> generatedClass = null;
        for (var byteCode : classes.values()) {
            generatedClass = loader.define(byteCode);
        }
        assertEquals(name, generatedClass.getName());
        assertEquals(5, generatedClass.getInterfaces().length);
        assertEquals(List.of("step0", "step1", "step2", "step3", "step4"),
                List.of(generatedClass.getAnnotation(XmlType.class).propOrder()));
        assertTrue(generatedClass.getMethod("cellValues").isSynthetic());
        var last = generatedClass.getMethod("getStep4");
        assertEquals("$Step4", last.getAnnotation(SpreadsheetCell.class).cell());
        assertEquals("Step4", last.getAnnotation(XmlElement.class).name());

        var columns = new String[]{"Value"};
        var filled = new String[]{"Step0", "Step4"};
        var result = new SpreadsheetResult(new Object[][]{{1}, {2}},
                filled,
                columns,
                filled,
                columns,
                SpreadsheetResult.buildFieldsCoordinates2(columns, filled, columns, filled));
        var bean = CustomSpreadsheetResultOpenClass.createBean(generatedClass, result, null);
        assertEquals(1, generatedClass.getMethod("getStep0").invoke(bean));
        assertEquals(2, last.invoke(bean));
        assertNull(generatedClass.getMethod("getStep2").invoke(bean));
        assertEquals(Set.of("$Step0", "$Step4"), ((SpreadsheetResultBean) bean).filledCells());

        var empty = generatedClass.getConstructor().newInstance();
        generatedClass.getMethod("setStep2", Integer.class).invoke(empty, 3);
        assertEquals(3, generatedClass.getMethod("getStep2").invoke(empty));
    }

    /**
     * A bean that does not fit its class and its interfaces is not generated, and the failure tells its size.
     */
    @Test
    void tellsTheSizeOfABeanThatFitsNoClasses() {
        var fields = new ArrayList<FieldDescription>();
        for (var i = 0; i <= SpreadsheetResultBeanByteCodeGenerator.PART_SIZE; i++) {
            var values = new String[40];
            for (var v = 0; v < values.length; v++) {
                values[v] = "Value" + i + "_" + v;
            }
            fields.add(new FieldDescription(String.class.getCanonicalName(), "Kind" + i, null, null, values));
        }

        var name = "org.openl.generated.FitsNoClasses";
        var asIs = UnaryOperator.<byte[]>identity();

        var failure = assertThrows(IllegalStateException.class,
                () -> SpreadsheetResultBeanByteCodeGenerator.byteCode(name, fields, asIs));

        assertEquals("The bean class 'org.openl.generated.FitsNoClasses' of a spreadsheet result is too large: "
                + "its 2001 properties need more than the 65 535 constants a Java class can have.",
                failure.getMessage());
        assertInstanceOf(ClassTooLargeException.class, failure.getCause());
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
