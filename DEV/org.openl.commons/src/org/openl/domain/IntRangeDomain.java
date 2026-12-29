/*
 * Created on Apr 28, 2004
 *
 * Developed by OpenRules Inc 2003-2004
 */
package org.openl.domain;

import java.lang.reflect.Array;
import java.util.Iterator;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.util.ArrayElements;

/**
 * @author snshor
 */
@RequiredArgsConstructor
public class IntRangeDomain implements IDomain<Integer> {
    private class RangeIterator extends AIntIterator {
        private long current;
        private final int step;

        RangeIterator(int step) {
            this.current = min;
            this.step = step;
        }

        @Override
        public boolean hasNext() {
            return current <= max;
        }

        @Override
        public int nextInt() {
            var ret = (int) current;
            current += step;
            return ret;
        }

        @Override
        public int size() {
            return max < min ? 0 : (int) (((long) max - min) / step + 1);
        }

        @Override
        public boolean isResetable() {
            return true;
        }

        @Override
        public void reset() {
            current = min;
        }
    }

    @Getter
    protected final int min;
    @Getter
    protected final int max;

    private boolean containsNumber(Number n) {
        return min <= n.doubleValue() && n.doubleValue() <= max;
    }

    @Override
    public boolean equals(Object obj) {
        return this == obj || obj instanceof IntRangeDomain other && min == other.min && max == other.max;
    }

    @Override
    public int hashCode() {
        var hashCode = 1;

        hashCode = 31 * hashCode + min;
        hashCode = 31 * hashCode + max;

        return hashCode;
    }

    public IIntIterator iterate(int step) {
        return new RangeIterator(step);
    }

    @Override
    public Iterator<Integer> iterator() {
        return new RangeIterator(1);
    }

    /**
     * {@inheritDoc}
     *
     * @throws ArithmeticException if the range has more values than an array can hold
     */
    @Override
    public Object toArray(Class<?> componentType) {
        var size = Math.toIntExact(Math.max(0, (long) max - min + 1));
        var array = Array.newInstance(componentType, size);
        for (var i = 0; i < size; i++) {
            ArrayElements.set(array, i, min + i);
        }
        return array;
    }

    @Override
    public boolean selectObject(Integer n) {
        return containsNumber(n);
    }

    @Override
    public String toString() {
        if (min == Integer.MIN_VALUE) {
            return "<=" + max;
        } else if (max == Integer.MAX_VALUE) {
            return ">=" + min;
        }

        return "[" + min + ".." + max + "]";
    }

}
