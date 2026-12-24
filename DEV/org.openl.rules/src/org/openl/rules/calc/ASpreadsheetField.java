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
