package org.openl.rules.table.xls.writers;

import lombok.Getter;
import lombok.Setter;
import org.apache.poi.ss.usermodel.Cell;

public abstract class AXlsCellWriter {

    @Getter
    @Setter
    private Cell cellToWrite;
    @Getter
    private Object valueToWrite;
    private String strValue;

    public void setValueToWrite(Object valueToWrite) {
        this.valueToWrite = valueToWrite;
        this.strValue = String.valueOf(valueToWrite);
    }

    protected String getStringValue() {
        return strValue;
    }

    public abstract void writeCellValue();

}
