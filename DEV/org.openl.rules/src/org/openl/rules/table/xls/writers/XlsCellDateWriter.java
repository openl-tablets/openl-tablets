package org.openl.rules.table.xls.writers;

import java.util.Date;

import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.apache.poi.ss.usermodel.Cell;

import org.openl.rules.table.xls.PoiExcelHelper;
import org.openl.rules.table.xls.formatters.FormatConstants;

public final class XlsCellDateWriter {

    private XlsCellDateWriter() {
    }

    public static void write(Cell cell, Date value) {
        PoiExcelHelper.setDate(cell, value);
        PoiExcelHelper.setCellDataFormat(cell,
                BuiltinFormats.getBuiltinFormat(FormatConstants.DEFAULT_XLS_DATE_FORMAT));
    }
}
