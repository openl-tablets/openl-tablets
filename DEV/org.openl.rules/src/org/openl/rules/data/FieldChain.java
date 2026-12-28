package org.openl.rules.data;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.AOpenField;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ArrayElements;
import org.openl.util.OpenClassUtils;
import org.openl.vm.IRuntimeEnv;

/**
 * A path of fields, such as {@code policy.driver.name}.
 *
 * <p>A path through an {@link EachElementField} gives an array: the values of the rest of the path for each element of
 * the collection, and an array of arrays for a collection in a collection.
 */
public class FieldChain extends AOpenField {

    /** Stands for a value that is missing because a link of the chain has none. */
    private static final Object MISSING = new Object();

    private final IOpenField[] fields;

    /** Whether the chain passes through each element of a collection. */
    private final boolean throughElements;

    /**
     * The path of the object that holds the last field: the names of the fields before it, joined with dots. A chain
     * of one field has none.
     */
    @Getter
    private final @Nullable String ownerPath;

    public FieldChain(IOpenClass type, IOpenField[] fields) {
        this(type, fields, new IdentifierNode[0], false);
    }

    public FieldChain(IOpenClass type,
                      IOpenField[] fields,
                      IdentifierNode[] fieldAccessorChainTokens,
                      boolean hasAccessByArrayId) {
        super(getFieldName(fields, fieldAccessorChainTokens, hasAccessByArrayId).intern(), type);
        this.fields = fields;
        this.throughElements = Arrays.stream(fields).anyMatch(EachElementField.class::isInstance);
        this.ownerPath = fields.length > 1
                ? makeNames(Arrays.copyOf(fields, fields.length - 1)).intern()
                : null;
    }

    private static String getFieldName(IOpenField[] fields,
                                       IdentifierNode[] fieldAccessorChainTokens,
                                       boolean hasAccessByArrayId) {
        if (hasAccessByArrayId) {
            return makeNamesByTokens(fieldAccessorChainTokens);
        }
        return makeNames(fields);
    }

    public static String makeNames(IOpenField[] fields) {
        return Arrays.stream(fields).filter(Objects::nonNull).map(IOpenField::getName).collect(Collectors.joining("."));
    }

    private static String makeNamesByTokens(IdentifierNode[] fieldAccessorChainTokens) {
        return Arrays.stream(fieldAccessorChainTokens)
                .map(IdentifierNode::getIdentifier)
                .collect(Collectors.joining("."));
    }

    @Override
    public IOpenClass getDeclaringClass() {
        return fields[0].getDeclaringClass();
    }

    @Override
    public IOpenClass getType() {
        return throughElements ? typeFrom(0) : fields[fields.length - 1].getType();
    }

    /** The type of the value the fields give from the given one on: an array for each collection among them. */
    private IOpenClass typeFrom(int first) {
        var type = fields[fields.length - 1].getType();
        var collections = (int) Arrays.stream(fields, first, fields.length)
                .filter(EachElementField.class::isInstance)
                .count();
        return collections == 0 ? type : nullable(type).getArrayType(collections);
    }

    /** The type that holds a missing value too: the wrapper of a primitive type. */
    private static IOpenClass nullable(IOpenClass type) {
        return type.getInstanceClass() == null ? JavaOpenClass.OBJECT : OpenClassUtils.toWrapperIfPrimitive(type);
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        var value = walk(target, 0, env);
        return value == MISSING ? getType().nullObject() : value;
    }

    /**
     * The value at the end of the chain, or {@code null} when a link of the chain has no value, even for a field of a
     * primitive type. A test tells this way a missing value from a zero, such as a field of an element of an empty
     * array.
     */
    public @Nullable Object getOrNull(Object target, IRuntimeEnv env) {
        var value = walk(target, 0, env);
        return value == MISSING ? null : value;
    }

    /**
     * The value at the end of the chain, read from the given field on, or {@link #MISSING} when a link of the chain
     * has no value.
     */
    private @Nullable Object walk(@Nullable Object target, int first, IRuntimeEnv env) {
        for (var i = first; i < fields.length; i++) {
            if (target == null) {
                return MISSING;
            }
            target = fields[i].get(target, env);
            if (fields[i] instanceof EachElementField) {
                return valuesOfElements(target, i + 1, env);
            }
        }
        return target;
    }

    /**
     * The values the fields from the given one on have in each element of a collection.
     *
     * <p>The elements without a value at the end of the collection are left out, as a test tells no missing element
     * from an element without a value.
     *
     * @return the array of the values, or {@link #MISSING} when no element has a value
     */
    private Object valuesOfElements(@Nullable Object elements, int next, IRuntimeEnv env) {
        if (elements == null) {
            return MISSING;
        }
        var source = elements instanceof Collection<?> collection ? collection.toArray() : elements;
        var size = Array.getLength(source);
        var values = new ArrayList<@Nullable Object>(size);
        for (var i = 0; i < size; i++) {
            var value = walk(ArrayElements.get(source, i), next, env);
            values.add(value == MISSING ? null : value);
        }
        while (!values.isEmpty() && values.getLast() == null) {
            values.removeLast();
        }
        if (values.isEmpty()) {
            return MISSING;
        }
        var array = (Object[]) Array.newInstance(nullable(typeFrom(next)).getInstanceClass(), values.size());
        return values.toArray(array);
    }

    @Override
    public void set(Object target, Object value, IRuntimeEnv env) {

        // find last target, make if necessary
        for (var i = 0; i < fields.length - 1; i++) {
            var newTarget = fields[i].get(target, env);

            if (newTarget == null) {
                newTarget = fields[i].getType().newInstance(env);
                fields[i].set(target, newTarget, env);
            }

            target = newTarget;
        }

        fields[fields.length - 1].set(target, value, env);
    }

    public IOpenField[] getFields() {
        return fields.clone();
    }
}
