package org.openl.rules.data;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.AOpenField;
import org.openl.vm.IRuntimeEnv;

/**
 * A collection in the path of a test result, named without an index: {@code vehicles} in {@code _res_.vehicles.make}.
 *
 * <p>The type of the field is the type of an element, as the path goes on from it. The value is the collection itself:
 * {@link FieldChain} reads the rest of the path from each of its elements.
 */
public class EachElementField extends AOpenField {

    private final IOpenField collection;

    public EachElementField(IOpenField collection, IOpenClass elementType) {
        super(collection.getName(), elementType);
        this.collection = collection;
    }

    @Override
    public Object get(Object target, IRuntimeEnv env) {
        return collection.get(target, env);
    }
}
