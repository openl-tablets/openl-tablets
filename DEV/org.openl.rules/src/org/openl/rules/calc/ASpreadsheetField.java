package org.openl.rules.calc;

import org.openl.types.IOpenClass;
import org.openl.types.impl.DynamicObjectField;

public abstract class ASpreadsheetField extends DynamicObjectField {

    protected ASpreadsheetField(IOpenClass declaringClass, String name, IOpenClass type) {
        super(declaringClass, name, type);
    }

    protected ASpreadsheetField(IOpenClass declaringClass, String columnName, String rowName, IOpenClass type) {
        super(declaringClass, createFieldName(columnName, rowName).intern(), type);
    }

    /**
     * Whether {@link #getType()} gives the same type from now on.
     *
     * <p>A formula that reads its own cell through other formulas gets a temporary type of that cell. Such a type must
     * not be kept: the cell gets its own type once its formula is compiled.
     */
    public boolean isTypeSettled() {
        return true;
    }

    public static String createFieldName(String columnName, String rowName) {
        var builder = new StringBuilder(64);
        if (columnName != null) {
            builder.append(SpreadsheetStructureBuilder.DOLLAR_SIGN).append(columnName);
        }
        if (rowName != null) {
            builder.append(SpreadsheetStructureBuilder.DOLLAR_SIGN).append(rowName);
        }
        return builder.toString();
    }
}
