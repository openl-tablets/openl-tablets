package org.openl.rules.calc.result;

import lombok.RequiredArgsConstructor;

import org.openl.binding.impl.cast.IOpenCast;
import org.openl.rules.calc.SpreadsheetResultCalculator;
import org.openl.rules.calc.element.SpreadsheetCell;

@RequiredArgsConstructor
public class ScalarResultBuilder implements IResultBuilder {

    private final SpreadsheetCell cell;
    private final IOpenCast openCast;
    private final boolean calculateAllCells;

    @Override
    public Object buildResult(SpreadsheetResultCalculator result) {
        Object ret;
        if (!calculateAllCells) {
            ret = result.getValue(cell.getRowIndex(), cell.getColumnIndex());
        } else {
            ret = result.getValueOfAll(cell.getRowIndex(), cell.getColumnIndex());
        }
        return openCast.convert(ret);
    }

    @Override
    public boolean takesRows() {
        return false;
    }

}
