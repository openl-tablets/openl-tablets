package org.openl.rules.table.xls;

import java.util.Objects;

import org.apache.poi.ss.util.CellRangeAddress;

import org.openl.rules.table.IGridRegion;

/* internal */ class XlsGridRegion implements IGridRegion {

    private final CellRangeAddress poiXlsRegion;

    /* internal */ XlsGridRegion(CellRangeAddress poiXlsRegion) {
        this.poiXlsRegion = poiXlsRegion;
    }

    @Override
    public int getBottom() {
        return poiXlsRegion.getLastRow();
    }

    @Override
    public int getLeft() {
        return poiXlsRegion.getFirstColumn();
    }

    @Override
    public int getRight() {
        return poiXlsRegion.getLastColumn();
    }

    @Override
    public int getTop() {
        return poiXlsRegion.getFirstRow();
    }

    @Override
    public int hashCode() {
        return Objects.hash(getBottom(), getLeft(), getRight(), getTop());
    }

    @Override
    public boolean equals(Object obj) {
        return this == obj || obj instanceof XlsGridRegion other && getClass() == other.getClass()
                && getBottom() == other.getBottom() && getLeft() == other.getLeft()
                && getRight() == other.getRight() && getTop() == other.getTop();
    }

}
