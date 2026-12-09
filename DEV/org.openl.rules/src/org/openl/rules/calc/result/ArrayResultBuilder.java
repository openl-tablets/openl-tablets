package org.openl.rules.calc.result;

import lombok.RequiredArgsConstructor;

import org.openl.binding.impl.cast.IOpenCast;
import org.openl.rules.calc.SpreadsheetResultCalculator;
import org.openl.rules.calc.element.SpreadsheetCell;
import org.openl.types.IOpenClass;

@RequiredArgsConstructor
public class ArrayResultBuilder implements IResultBuilder {

    private final SpreadsheetCell[] cells;
    private final IOpenCast[] openCasts;
    private final IOpenClass type;
    private final boolean calculateAllCells;

    @Override
    public Object buildResult(SpreadsheetResultCalculator resultCalculator) {
        var size = cells.length;
        var aggregateInfo = type.getAggregateInfo();
        var componentType = aggregateInfo.getComponentType(type);
        var array = aggregateInfo.makeIndexedAggregate(componentType, size);

        var index = aggregateInfo.getIndex(type);
        Object[][] result = null;
        if (calculateAllCells) {
            result = resultCalculator.getValues();
        }
        for (var i = 0; i < size; ++i) {
            var cell = cells[i];
            Object value;
            if (calculateAllCells) {
                value = result[cell.getRowIndex()][cell.getColumnIndex()];
            } else {
                value = resultCalculator.getValue(cell.getRowIndex(), cell.getColumnIndex());
            }

            if (value == null) {
                value = componentType.nullObject();
            } else {
                value = openCasts[i].convert(value);
            }

            index.setValue(array, i, value);
        }

        return array;
    }

}
