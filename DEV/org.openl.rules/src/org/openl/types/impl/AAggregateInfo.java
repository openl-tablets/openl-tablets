/*
 * Created on Jul 10, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.types.impl;

import java.lang.reflect.Array;

import org.openl.types.IAggregateInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenIndex;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.OpenClassUtils;

/**
 * @author snshor
 * <p>
 * This class provides standard Java metaphor of array implementation
 */
public abstract class AAggregateInfo implements IAggregateInfo {

    @Override
    public IOpenIndex getIndex(IOpenClass aggregateType) {
        return getIndex(aggregateType, JavaOpenClass.INT);
    }

    @Override
    public IOpenClass getIndexedAggregateType(IOpenClass componentType) {
        return getArrayType(componentType);
    }

    public static IOpenClass getArrayType(IOpenClass componentType) {
        Object ary = Array.newInstance(componentType.getInstanceClass(), 0);
        return JavaOpenClass.getOpenClass(ary.getClass());
    }

    @Override
    public Object makeIndexedAggregate(IOpenClass componentClass, int size) {
        return Array.newInstance(OpenClassUtils.requireInstanceClass(componentClass), size);
    }

}
