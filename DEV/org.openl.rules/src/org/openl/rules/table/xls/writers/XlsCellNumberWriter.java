package org.openl.rules.table.xls.writers;

import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;

import org.openl.rules.table.xls.PoiExcelHelper;
import org.openl.rules.table.xls.formatters.FormatConstants;

/**
 * Writes a number into a cell.
 *
 * <p>A number a {@code double} holds exactly is written as a number, and anything else as a text that reads back as
 * the same number, as {@link PoiExcelHelper#setNumber(Cell, Number)} writes it.
 */
public final class XlsCellNumberWriter {

    private XlsCellNumberWriter() {
    }

    public static void write(Cell cell, Number value) {
        if (PoiExcelHelper.setNumber(cell, value) && DateUtil.isCellDateFormatted(cell)) {
            // Previously the cell was formatted as a date. Change format to number.
            PoiExcelHelper.setCellDataFormat(cell, BuiltinFormats.getBuiltinFormat(FormatConstants.GENERAL_FORMAT));
        }
    }
}
