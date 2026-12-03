package org.openl.rules.table.xls.writers;

public class XlsCellBooleanWriter extends AXlsCellWriter {

    @Override
    public void writeCellValue() {
        var boolValue = (Boolean) getValueToWrite();
        getCellToWrite().setCellValue(boolValue);
    }
}
