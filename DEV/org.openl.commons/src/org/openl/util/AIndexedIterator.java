/*
 * Created on May 19, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.util;

import java.lang.reflect.Array;
import java.util.Iterator;
import java.util.NoSuchElementException;

import org.jspecify.annotations.Nullable;

/**
 * @author snshor
 */

public final class AIndexedIterator extends AOpenIterator<Object> {

    private final Object ary;
    private final int to;
    private int current;

    private AIndexedIterator(Object ary) {
        this.ary = ary;
        this.to = Array.getLength(ary);
    }

    public static Iterator<Object> fromArrayObj(@Nullable Object ary) {
        return ary == null ? empty() : new AIndexedIterator(ary);
    }

    @Override
    public boolean hasNext() {
        return current < to;
    }

    @Override
    public Object next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        return ArrayElements.get(ary, current++);
    }

    @Override
    public int size() {
        return to;
    }

}
