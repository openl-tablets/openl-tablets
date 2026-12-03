package org.openl.rules.table.xls.writers;

public class XlsCellStringWriter extends AXlsCellWriter {

    @Override
    public void writeCellValue() {
        getCellToWrite().setBlank();
        getCellToWrite().setCellValue(getStringValue());
    }

}
