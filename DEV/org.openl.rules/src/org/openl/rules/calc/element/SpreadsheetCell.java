package org.openl.rules.calc.element;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;

import org.openl.rules.table.ICell;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.Invokable;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.DateTool;
import org.openl.vm.IRuntimeEnv;

@RequiredArgsConstructor
@Getter
public class SpreadsheetCell implements Invokable {

    private final int rowIndex;
    private final int columnIndex;
    private final ICell sourceCell;

    private final SpreadsheetCellType spreadsheetCellType;
    private Object value;
    private IOpenClass type;

    private IOpenMethod method;

    @Setter
    private boolean returnCell;

    public boolean isEmpty() {
        return spreadsheetCellType == SpreadsheetCellType.EMPTY;
    }

    public boolean isMethodCell() {
        return spreadsheetCellType == SpreadsheetCellType.METHOD;
    }

    public boolean isValueCell() {
        return spreadsheetCellType == SpreadsheetCellType.VALUE;
    }

    public boolean isConstantCell() {
        return spreadsheetCellType == SpreadsheetCellType.CONSTANT;
    }

    public boolean isDefaultPrimitiveCell() {
        return type != null && !(type instanceof DomainOpenClass) && type.getInstanceClass() != null && type
                .getInstanceClass()
                .isPrimitive() && isEmpty();
    }

    public void setType(IOpenClass type) {
        if (type != null) {
            if (type.equals(NullOpenClass.the)) {
                this.type = NullOpenClass.the;
            } else {
                this.type = type == JavaOpenClass.VOID ? JavaOpenClass.getOpenClass(Void.class) : type;
            }
        }
    }

    public void setValue(Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof IOpenMethod openMethod) {
            this.method = openMethod;
        } else {
            this.value = value;
        }
    }

    public boolean needsCopy() {
        return DateTool.hasDates(value);
    }

    @Override
    public Object invoke(Object spreadsheetResult, Object[] params, IRuntimeEnv env) {
        // The kind of the cell first: only an empty one has to look at its type
        return switch (spreadsheetCellType) {
            case METHOD -> method.invoke(spreadsheetResult, params, env);
            case VALUE, CONSTANT -> DateTool.copyDates(value);
            case EMPTY -> isDefaultPrimitiveCell() ? value : null;
            case DESCRIPTION -> null;
        };
    }

    @Override
    public String toString() {
        return "R" + getRowIndex() + "C" + getColumnIndex();
    }

}
