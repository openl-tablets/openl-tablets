/*
 * Created on Jul 10, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.java;

import java.util.Iterator;

import org.openl.types.IOpenClass;
import org.openl.types.IOpenIndex;
import org.openl.types.impl.AAggregateInfo;

/**
 * @author snshor
 */
public class JavaNoAggregateInfo extends AAggregateInfo {

    public static final JavaNoAggregateInfo NO_AGGREGATE = new JavaNoAggregateInfo();

    @Override
    public IOpenClass getComponentType(IOpenClass aggregateType) {
        return null;
    }

    @Override
    public IOpenIndex getIndex(IOpenClass aggregateType, IOpenClass indexType) {
        return null;
    }

    @Override
    public Iterator<Object> getIterator(Object aggregate) {
        return null;
    }

    @Override
    public boolean isAggregate(IOpenClass type) {
        return false;
    }

}
