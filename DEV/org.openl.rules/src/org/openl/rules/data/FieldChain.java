package org.openl.rules.data;

import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.syntax.impl.IdentifierNode;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.AOpenField;
import org.openl.vm.IRuntimeEnv;

public class FieldChain extends AOpenField {

    /** Stands for a value that is missing because a link of the chain has none. */
    private static final Object MISSING = new Object();

    private final IOpenField[] fields;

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
        return fields[fields.length - 1].getType();
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        var value = walk(target, env);
        return value == MISSING ? getType().nullObject() : value;
    }

    /**
     * The value at the end of the chain, or {@code null} when a link of the chain has no value, even for a field of a
     * primitive type. A test tells this way a missing value from a zero, such as a field of an element of an empty
     * array.
     */
    public @Nullable Object getOrNull(Object target, IRuntimeEnv env) {
        var value = walk(target, env);
        return value == MISSING ? null : value;
    }

    /** The value at the end of the chain, or {@link #MISSING} when a link of the chain has no value. */
    private @Nullable Object walk(@Nullable Object target, IRuntimeEnv env) {
        for (IOpenField field : fields) {
            if (target == null) {
                return MISSING;
            }
            target = field.get(target, env);
        }
        return target;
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
