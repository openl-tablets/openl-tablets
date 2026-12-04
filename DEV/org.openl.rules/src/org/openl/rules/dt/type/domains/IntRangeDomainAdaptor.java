package org.openl.rules.dt.type.domains;

import lombok.RequiredArgsConstructor;

import org.openl.domain.IntRangeDomain;

@RequiredArgsConstructor
public class IntRangeDomainAdaptor implements IDomainAdaptor {

    private final IntRangeDomain irange;

    @Override
    public int getIndex(Object value) {
        return (Integer) value;
    }

    @Override
    public int getMax() {
        return irange.getMax();
    }

    @Override
    public int getMin() {
        return irange.getMin();
    }

    @Override
    public Object getValue(int index) {
        return index;
    }

    @Override
    public IDomainAdaptor merge(IDomainAdaptor adaptor) {
        var a = (IntRangeDomainAdaptor) adaptor;

        var min1 = irange.getMin();
        var max1 = irange.getMax();
        var min2 = a.irange.getMin();
        var max2 = a.irange.getMax();

        var min = Math.min(min1, min2);
        var max = Math.max(max1, max2);

        return new IntRangeDomainAdaptor(new IntRangeDomain(min, max));
    }

}
