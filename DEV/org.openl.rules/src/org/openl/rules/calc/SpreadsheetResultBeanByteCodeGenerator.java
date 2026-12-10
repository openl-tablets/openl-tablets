package org.openl.rules.calc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import jakarta.xml.bind.annotation.XmlElement;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;

import org.openl.gen.ByteCodeUtils;
import org.openl.gen.OpenApiSchemaAnnotations;
import org.openl.util.ClassUtils;
import org.openl.util.JavaKeywordUtils;
import org.openl.util.StringUtils;

/**
 * Generates Java Beans byte code for the SpreadsheetResult
 *
 * @author Yury Molchan
 */
final class SpreadsheetResultBeanByteCodeGenerator {
    private static final String NAMESPACE_ATTRIBUTE = "namespace";
    private static final String VALUES_FIELD = "values";

    private static final Method DEFAULT_CONSTRUCTOR = Method.getMethod("void <init> ()");
    private static final String SR_BEAN_CLASS = Type.getDescriptor(SpreadsheetResultBeanClass.class);
    private static final String SPREADSHEET_CELL = Type.getDescriptor(SpreadsheetCell.class);
    private static final String XML_ELEMENT = Type.getDescriptor(XmlElement.class);
    public static final Type VALUES_TYPE = Type.getType(HashMap.class);
    public static final Method GET_VALUE = Method.getMethod("Object get(Object)");
    public static final Method SET_VALUE = Method.getMethod("Object put(Object, Object)");
    private static final Type SR_TYPE = Type.getType(SpreadsheetResult.class);
    private static final Method SR_GET_VALUE = Method.getMethod("Object getModelValue(String)");
    private static final Type BI_FUNCTION_TYPE = Type.getType(BiFunction.class);
    private static final Method APPLY = Method.getMethod("Object apply(Object, Object)");
    private static final String FILL_METHOD = "fill$";
    // About 30 bytes of code a cell keep a method of this many cells far below the limit of 64 KiB
    static final int CELLS_PER_METHOD = 1000;

    private final List<FieldDescription> fields;
    private final Type beanType;
    private final String namespace;
    private final String name;
    private final String propertyNameSpace;
    private final Method valueOfMethod;


    /**
     * Generates byte code of the Java Bean class for the given set of the fields.
     *
     * @param beanName   name of the generated class, with namespace (e.g. <code>org.opel.generated.spreadsheetresults.MySpr</code>)
     * @param beanFields map of fields, field name as a key, and type as value.
     */
    public static byte[] byteCode(String beanName, List<FieldDescription> beanFields) {
        return new SpreadsheetResultBeanByteCodeGenerator(beanName, beanFields).getBytes();
    }

    private SpreadsheetResultBeanByteCodeGenerator(String beanNameWithPackage, List<FieldDescription> beanFields) {
        fixDuplicates(beanFields, (field, uniqueName) -> {
            field.suffix = uniqueName.substring(field.fieldName.length());
            field.fieldName = uniqueName;
        }, field -> field.fieldName);
        fixDuplicates(beanFields, (field, uniqueName) -> field.xmlName = uniqueName, field -> field.xmlName);
        this.fields = beanFields;
        this.beanType = Type.getType(ByteCodeUtils.toTypeDescriptor(beanNameWithPackage));
        this.valueOfMethod = Method.getMethod(beanNameWithPackage + " valueOf(org.openl.rules.calc.SpreadsheetResult, java.util.function.BiFunction)");

        var parts = StringUtils.split(beanNameWithPackage, '.');

        var str = new StringBuilder(beanNameWithPackage.length());
        str.append("https://");
        for (var i = parts.length - 2; i >= 0; i--) {
            str.append(parts[i]);
            if (i != 0) {
                str.append('.');
            }
        }
        this.namespace = str.toString();
        this.name = parts[parts.length - 1];
        this.propertyNameSpace = this.namespace + "/" + name;
    }

    private byte[] getBytes() {
        var classWriter = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        visitClassDescription(classWriter);
        visitClassAnnotations(classWriter);
        visitConstructor(classWriter);
        visitFields(classWriter);
        visitValueOf(classWriter);
        return classWriter.toByteArray();
    }

    // Each name joins the set it is checked against, a side effect a stream filter must not have.
    @SuppressWarnings("java:S9391")
    private static void fixDuplicates(List<FieldDescription> fields, BiConsumer<FieldDescription, String> set, Function<FieldDescription, String> get) {
        var names = HashSet.<String>newHashSet(fields.size());
        var duplicates = new ArrayList<FieldDescription>();
        for (var field : fields) {
            if (!names.add(get.apply(field))) {
                duplicates.add(field);
            }
        }
        for (var field : duplicates) {
            var name = get.apply(field);
            var i = 1;
            while (names.contains(name + i)) {
                i++;
            }
            var newName = name + i;
            set.accept(field, newName);
            names.add(newName);
        }
    }

    private void visitClassDescription(ClassWriter classWriter) {
        classWriter.visit(Opcodes.V11,
                Opcodes.ACC_PUBLIC + Opcodes.ACC_SUPER,
                beanType.getInternalName(),
                null,
                "java/lang/Object",
                new String[]{"java/io/Serializable"});
    }

    private void visitClassAnnotations(ClassWriter classWriter) {
        var av = classWriter.visitAnnotation("Ljakarta/xml/bind/annotation/XmlRootElement;", true);
        av.visit(NAMESPACE_ATTRIBUTE, namespace);
        av.visit("name", name);
        av.visitEnd();

        av = classWriter.visitAnnotation("Ljakarta/xml/bind/annotation/XmlAccessorType;", true);
        av.visitEnum("value", "Ljakarta/xml/bind/annotation/XmlAccessType;", "PROPERTY");
        av.visitEnd();

        av = classWriter.visitAnnotation(SR_BEAN_CLASS, true);
        av.visitEnd();

        av = classWriter.visitAnnotation("Ljakarta/xml/bind/annotation/XmlType;", true);
        av.visit(NAMESPACE_ATTRIBUTE, namespace);
        av.visit("name", name);
        var av1 = av.visitArray("propOrder");
        for (var e : fields) {
            av1.visit(null, e.fieldName);
        }
        av1.visitEnd();
        av.visitEnd();
    }

    private void visitConstructor(ClassWriter classWriter) {
        var map = classWriter.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, VALUES_FIELD, "Ljava/util/HashMap;", "Ljava/util/HashMap<Ljava/lang/String;Ljava/lang/Object;>;", null);
        map.visitEnd();

        var mg = new GeneratorAdapter(Opcodes.ACC_PUBLIC, DEFAULT_CONSTRUCTOR, null, null, classWriter);

        // invokes the super class constructor
        mg.loadThis();
        mg.invokeConstructor(Type.getType(Object.class), DEFAULT_CONSTRUCTOR);

        mg.loadThis();
        mg.newInstance(VALUES_TYPE);
        mg.dup();
        mg.push(fields.size());
        mg.push(1.0f);
        mg.invokeConstructor(VALUES_TYPE, Method.getMethod("void <init> (int, float)"));
        mg.putField(beanType, VALUES_FIELD, VALUES_TYPE);

        mg.returnValue();
        mg.endMethod();
    }

    private void visitFields(ClassWriter classWriter) {
        for (var field : fields) {
            generateGetter(classWriter, field.fieldName, field);
            generateSetter(classWriter, field.fieldName, field);
        }
    }

    private void generateGetter(ClassWriter classWriter, String fieldName, FieldDescription fieldDescription) {
        var getterMethod = fieldDescription.className + " " + ClassUtils.getter(fieldName) + "()";
        var mg = new GeneratorAdapter(Opcodes.ACC_PUBLIC, Method.getMethod(getterMethod), null, null, classWriter);
        mg.loadThis();
        mg.getField(beanType, VALUES_FIELD, VALUES_TYPE);
        mg.push(fieldDescription.cell);
        mg.invokeVirtual(VALUES_TYPE, GET_VALUE);
        mg.checkCast(fieldDescription.type);
        mg.returnValue();

        var av = mg.visitAnnotation(SPREADSHEET_CELL, true);
        av.visit("cell", fieldDescription.cell);
        if (fieldDescription.column != null) {
            av.visit("column", fieldDescription.column);

        }
        if (fieldDescription.row != null) {
            av.visit("row", fieldDescription.row);
        }
        if (!fieldDescription.suffix.isEmpty()) {
            av.visit("suffix", fieldDescription.suffix);
        }
        av.visitEnd();

        av = mg.visitAnnotation(XML_ELEMENT, true);
        av.visit("name", fieldDescription.xmlName);
        // EPBDS-9437 OpenAPI schema test is failing without propertyNameSpace.
        // Driver_Forms property is disappeared from the AnySpreadsheetResult component.
        // It happens because of io.swagger.v3.core.converter.AnnotatedType.equals returns true for the different properties
        // having the same type (AnySpreadsheetResult) and the same set of the annotations.
        // So io.swagger.v3.core.converter.ModelConverterContextImpl.processedTypes contains no fully processed type.
        // See also InheritanceFixConverter class.
        av.visit(NAMESPACE_ATTRIBUTE, propertyNameSpace);
        av.visitEnd();

        OpenApiSchemaAnnotations.visit(mg::visitAnnotation,
                fieldDescription.type.getDescriptor(),
                fieldDescription.description,
                null,
                fieldDescription.allowableValues);

        mg.endMethod();
    }

    private void generateSetter(ClassWriter classWriter, String fieldName, FieldDescription fieldDescription) {
        var setterMethod = "void " + ClassUtils.setter(fieldName) + "(" + fieldDescription.className + ")";
        var mg = new GeneratorAdapter(Opcodes.ACC_PUBLIC, Method.getMethod(setterMethod), null, null, classWriter);

        mg.loadThis();
        mg.getField(beanType, VALUES_FIELD, VALUES_TYPE);
        mg.push(fieldDescription.cell);
        mg.loadArg(0);
        mg.invokeVirtual(VALUES_TYPE, SET_VALUE);
        mg.pop();

        mg.returnValue();
        mg.endMethod();
    }

    /**
     * Generates {@code valueOf}, which fills a new bean with the converted values of the cells of a spreadsheet result.
     *
     * <p>The cells are filled by helper methods of up to {@value #CELLS_PER_METHOD} cells each, so that a bean of
     * many cells stays within the size limit of a method.
     */
    private void visitValueOf(ClassWriter classWriter) {
        var mg = new GeneratorAdapter(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, valueOfMethod, null, null, classWriter);
        mg.visitCode();

        // bean = new Bean();
        mg.newInstance(beanType);
        mg.dup();
        mg.invokeConstructor(beanType, DEFAULT_CONSTRUCTOR);
        var bean = mg.newLocal(beanType);
        mg.storeLocal(bean);

        var descriptor = Type.getMethodDescriptor(Type.VOID_TYPE, beanType, SR_TYPE, BI_FUNCTION_TYPE);
        var parts = (fields.size() + CELLS_PER_METHOD - 1) / CELLS_PER_METHOD;
        for (var part = 0; part < parts; part++) {
            // fill$N(bean, sr, converter);
            mg.loadLocal(bean);
            mg.loadArg(0);
            mg.loadArg(1);
            mg.invokeStatic(beanType, new Method(FILL_METHOD + part, descriptor));
        }
        mg.loadLocal(bean);
        mg.returnValue();
        mg.endMethod();

        for (var part = 0; part < parts; part++) {
            var from = part * CELLS_PER_METHOD;
            visitFill(classWriter,
                    new Method(FILL_METHOD + part, descriptor),
                    fields.subList(from, Math.min(from + CELLS_PER_METHOD, fields.size())));
        }
    }

    private void visitFill(ClassWriter classWriter, Method method, List<FieldDescription> cells) {
        var mg = new GeneratorAdapter(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                method,
                null,
                null,
                classWriter);
        mg.visitCode();
        for (var field : cells) {
            // Emits: bean.values.put(cell, converter.apply(sr.getModelValue(cell), FieldType.class))
            mg.loadArg(0);
            mg.getField(beanType, VALUES_FIELD, VALUES_TYPE);
            mg.push(field.cell);
            mg.loadArg(2);
            mg.loadArg(1);
            mg.push(field.cell);
            mg.invokeVirtual(SR_TYPE, SR_GET_VALUE);
            mg.push(field.type);
            mg.invokeInterface(BI_FUNCTION_TYPE, APPLY);
            mg.invokeVirtual(VALUES_TYPE, SET_VALUE);
            mg.pop();
        }
        mg.returnValue();
        mg.endMethod();
    }

    static final class FieldDescription {
        final String className;
        final Type type;
        final String row;
        final String column;
        final String cell;
        final String description;
        /** The values the cell's vocabulary type allows, or {@code null} for any other type. */
        final String[] allowableValues;
        String fieldName;
        String xmlName;
        private String suffix = "";

        FieldDescription(String canonicalClassName,
                         String row,
                         String column,
                         String description,
                         String[] allowableValues) {
            this.className = canonicalClassName;
            this.type = Type.getType(ByteCodeUtils.toTypeDescriptor(canonicalClassName));
            this.row = row;
            this.column = column;
            this.cell = ASpreadsheetField.createFieldName(column, row);
            String javaIdentifier;
            if (column == null) {
                javaIdentifier = JavaKeywordUtils.toJavaIdentifier(row);
                xmlName = javaIdentifier;
            } else if (row == null) {
                javaIdentifier = JavaKeywordUtils.toJavaIdentifier(column);
                xmlName = javaIdentifier;
            } else {
                var c = JavaKeywordUtils.toJavaIdentifier(column);
                var r = JavaKeywordUtils.toJavaIdentifier(row);
                javaIdentifier = c + StringUtils.capitalize(r);
                xmlName = c + "_" + r;
            }
            if (javaIdentifier.isEmpty()) {
                javaIdentifier = "_";
                xmlName = javaIdentifier;
            }
            this.fieldName = ClassUtils.decapitalize(javaIdentifier);
            this.description = description;
            this.allowableValues = allowableValues;
        }
    }
}
