package org.openl.rules.table.xls.writers;

public class XlsCellEnumWriter extends AXlsCellWriter {

    @Override
    public void writeCellValue() {
        getCellToWrite().setCellValue(((Enum<?>) getValueToWrite()).name());
    }

}
