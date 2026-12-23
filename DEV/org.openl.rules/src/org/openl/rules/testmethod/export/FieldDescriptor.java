package org.openl.rules.testmethod.export;

import static org.openl.types.java.JavaOpenClass.CLASS;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.binding.impl.CastToWiderType;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.util.ArrayElements;
import org.openl.util.ClassUtils;
import org.openl.util.OpenClassUtils;

@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
class FieldDescriptor {
    @Getter
    private final IOpenField field;
    @Getter
    private final List<FieldDescriptor> children;

    private static final BiPredicate<IOpenClass, Object> SKIP_EMPTY_PARAMETER_FILTER = (fieldType,
                                                                                        fieldValue) -> fieldValue != null && (!fieldType.isArray() || Array.getLength(fieldValue) > 0);

    /**
     * Find fields from all test results. WARNING: This method is very expensive! Don't invoke it too often.
     *
     * @param type                Type of a checking object
     * @param values              All possible values for a given type. Is got from test result.
     * @param skipEmptyParameters Boolean indication whether to skip empty parameters in result.
     * @return fields from all test results(values) based on boolean flag.
     */
    static List<FieldDescriptor> nonEmptyFields(IOpenClass type, List<?> values, Boolean skipEmptyParameters) {
        return nonEmptyFieldsForFlatten(type, ExportUtils.flatten(values), skipEmptyParameters, Set.of());
    }

    // Null marks a simple value that takes one column; an empty list is a type without fields to export.
    @SuppressWarnings("java:S1168")
    private static List<FieldDescriptor> nonEmptyFieldsForFlatten(IOpenClass type,
                                                                  List<?> values,
                                                                  Boolean skipEmptyParameters,
                                                                  Set<IOpenClass> outerTypes) {
        type = OpenClassUtils.getRootComponentClass(type);

        if (type.isSimple() || ClassUtils.isAssignable(type.getInstanceClass(), Map.class)) {
            return null;
        }

        var result = new ArrayList<FieldDescriptor>();
        var typesAbove = new HashSet<>(outerTypes);
        typesAbove.add(type);

        for (IOpenField field : type.getFields()) {
            if (field.getType().equals(CLASS)) {
                continue;
            }
            var fieldDescriptor = describeField(field, values, skipEmptyParameters, typesAbove);
            if (fieldDescriptor != null) {
                result.add(fieldDescriptor);
            }
        }

        result.sort(Comparator.comparing(FieldDescriptor::isArray));

        return result;
    }

    /**
     * Describes a field by its first value. An empty value is skipped when empty parameters are skipped.
     *
     * <p>A field holding no value whose type is the type of an object above it takes one column: its fields would
     * lead to the same type again, without end.
     *
     * @return {@code null} when no value of the field is described
     */
    private static @Nullable FieldDescriptor describeField(IOpenField field,
                                                 List<?> values,
                                                 Boolean skipEmptyParameters,
                                                 Set<IOpenClass> typesAbove) {
        for (Object value : values) {
            Object fieldValue = value == null ? null : field.get(value, null);
            if (!Boolean.TRUE.equals(skipEmptyParameters)
                    || SKIP_EMPTY_PARAMETER_FILTER.test(field.getType(), fieldValue)) {
                var fieldType = fieldValue instanceof Collection<?> collection
                        ? CastToWiderType.defineCollectionWiderType(collection)
                        : field.getType();
                var childFieldValues = ExportUtils.flatten(ExportUtils.fieldValues(values, field));
                return new FieldDescriptor(field,
                        childrenOf(fieldType, childFieldValues, skipEmptyParameters, typesAbove));
            }
        }
        return null;
    }

    /**
     * The fields under a field of the given type, or {@code null} when its type is the type of an object above it and
     * it holds no value.
     */
    @SuppressWarnings("java:S1168")
    private static @Nullable List<FieldDescriptor> childrenOf(IOpenClass fieldType,
                                                    List<?> childFieldValues,
                                                    Boolean skipEmptyParameters,
                                                    Set<IOpenClass> typesAbove) {
        var repeatsATypeAbove = typesAbove.contains(OpenClassUtils.getRootComponentClass(fieldType))
                && childFieldValues.stream().allMatch(Objects::isNull);
        return repeatsATypeAbove ? null
                : nonEmptyFieldsForFlatten(fieldType,
                        childFieldValues,
                        skipEmptyParameters,
                        typesAbove);
    }

    public boolean isArray() {
        return field.getType().isArray();
    }

    /**
     * Returns leaf node count
     *
     * @return the count of leaf node or 1 if the node does not contain children
     */
    public int getLeafNodeCount() {
        if (children == null) {
            return 1;
        }

        var width = 0;
        for (FieldDescriptor child : children) {
            width += child.getLeafNodeCount();
        }

        return width;
    }

    /**
     * Returns maximum array elements of the the field value from a given parent object
     *
     * @param object parent object (contains this field)
     * @return max array size if exist or 1 if there are no arrays
     */
    public int getMaxArraySize(Object object) {
        if (object == null) {
            return 1;
        }

        if (object.getClass().isArray()) {
            var count = Array.getLength(object);
            var height = 0;
            for (var i = 0; i < count; i++) {
                height += getMaxArraySize(ArrayElements.get(object, i));
            }
            return height == 0 ? 1 : height;
        }

        Object fieldValue = ExportUtils.fieldValue(object, getField());
        return calcArraySizeForChild(fieldValue);
    }

    private int calcArraySizeForChild(Object fieldValue) {
        if (fieldValue == null) {
            return 1;
        }

        // In excel each element contains at least one cell even if it's empty.
        if (children == null) {
            return 1;
        }

        if (fieldValue.getClass().isArray()) {
            var size = 0;
            var count = Array.getLength(fieldValue);
            for (var i = 0; i < count; i++) {
                size += calcArraySizeForChild(ArrayElements.get(fieldValue, i));
            }
            return size == 0 ? 1 : size;
        }

        var max = 1;
        for (FieldDescriptor child : children) {
            var childSize = child.getMaxArraySize(fieldValue);
            if (childSize > max) {
                max = childSize;
            }
        }
        return max;
    }

}
