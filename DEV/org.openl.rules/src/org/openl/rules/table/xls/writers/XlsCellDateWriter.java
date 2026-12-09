package org.openl.rules.table.xls.writers;

import java.util.Date;

import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;

import org.openl.rules.table.xls.PoiExcelHelper;
import org.openl.rules.table.xls.formatters.FormatConstants;

/**
 * Writes a date into a cell.
 *
 * <p>A cell that already shows a date keeps its format. Any other cell gets the default date format.
 */
public final class XlsCellDateWriter {

    private XlsCellDateWriter() {
    }

    public static void write(Cell cell, Date value) {
        PoiExcelHelper.setDate(cell, value);
        if (!DateUtil.isCellDateFormatted(cell)) {
            PoiExcelHelper.setCellDataFormat(cell,
                    BuiltinFormats.getBuiltinFormat(FormatConstants.DEFAULT_XLS_DATE_FORMAT));
        }
    }
}
