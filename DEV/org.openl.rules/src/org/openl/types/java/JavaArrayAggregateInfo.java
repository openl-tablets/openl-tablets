/*
 * Created on Jul 10, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.java;

import java.util.Iterator;

import org.openl.types.IAggregateInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenIndex;
import org.openl.types.impl.AAggregateInfo;
import org.openl.types.impl.ArrayIndex;
import org.openl.util.AIndexedIterator;

/**
 * @author snshor
 */
public class JavaArrayAggregateInfo extends AAggregateInfo {

    public static final IAggregateInfo ARRAY_AGGREGATE = new JavaArrayAggregateInfo();

    @Override
    public IOpenClass getComponentType(IOpenClass aggregateType) {
        var instanceClass = aggregateType.getInstanceClass();
        var c = instanceClass == null ? null : instanceClass.getComponentType();
        return c != null ? JavaOpenClass.getOpenClass(c) : null;
    }

    @Override
    public IOpenIndex getIndex(IOpenClass aggregateType, IOpenClass indexType) {
        if (indexType != JavaOpenClass.INT && indexType.getInstanceClass() != Integer.class) {
            return null;
        }

        if (!isAggregate(aggregateType)) {
            return null;
        }

        // the element of an array of an alias datatype is of the alias, so a value written into it is checked
        return new ArrayIndex(getComponentType(aggregateType));
    }

    @Override
    public Iterator<Object> getIterator(Object aggregate) {
        return AIndexedIterator.fromArrayObj(aggregate);
    }

    @Override
    public boolean isAggregate(IOpenClass type) {
        var instanceClass = type.getInstanceClass();
        return instanceClass != null && instanceClass.isArray();
    }

}
