package org.openl.excel.parser.sax;

import java.util.List;
import java.util.Map;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.xssf.model.CommentsTable;
import org.apache.poi.xssf.model.StylesTable;

import org.openl.excel.parser.TableStyles;
import org.openl.rules.table.ICellComment;
import org.openl.rules.table.IGridRegion;
import org.openl.rules.table.ui.ICellFont;
import org.openl.rules.table.ui.ICellStyle;
import org.openl.rules.table.ui.TextRun;
import org.openl.rules.table.xls.XlsCellFont;
import org.openl.rules.table.xls.XlsCellStyle;
import org.openl.util.StringUtils;

@RequiredArgsConstructor
public class SAXTableStyles implements TableStyles {
    @Getter
    private final IGridRegion region;
    private final int[][] cellIndexes;
    private final StylesTable stylesTable;
    private final CommentsTable sheetComments;
    private final Map<CellAddress, String> formulas;
    private final Map<CellAddress, List<TextRun>> textRuns;

    @Override
    public ICellStyle getStyle(int row, int column) {
        var index = styleIndex(row, column);
        // For XSSF workbook is not needed
        return index < 0 ? null : new XlsCellStyle(stylesTable.getStyleAt(index), null);
    }

    @Override
    public ICellFont getFont(int row, int column) {
        var index = styleIndex(row, column);
        // For XSSF workbook is not needed
        return index < 0 ? null : new XlsCellFont(stylesTable.getStyleAt(index).getFont(), null);
    }

    /** The index of the style of a cell, or -1 for a cell outside the region. */
    private int styleIndex(int row, int column) {
        var rowIndex = row - region.getTop();
        var colIndex = column - region.getLeft();
        var inside = rowIndex >= 0 && rowIndex < cellIndexes.length
                && colIndex >= 0
                && colIndex < cellIndexes[rowIndex].length;
        return inside ? cellIndexes[rowIndex][colIndex] : -1;
    }

    @Override
    public ICellComment getComment(int row, int column) {
        if (sheetComments == null) {
            return null;
        }

        var comment = sheetComments.findCellComment(new CellAddress(row, column));
        if (comment == null) {
            return null;
        }

        var rst = comment.getString();
        String text = rst == null ? null : rst.getString();
        return new SAXCellComment(text, comment.getAuthor());
    }

    @Override
    public String getFormula(int row, int column) {
        return StringUtils.trimToNull(formulas.get(new CellAddress(row, column)));
    }

    @Override
    public List<TextRun> getTextRuns(int row, int column) {
        return textRuns.getOrDefault(new CellAddress(row, column), List.of());
    }

    @RequiredArgsConstructor
    private static class SAXCellComment implements ICellComment {
        @Getter
        private final String text;
        @Getter
        private final String author;
    }
}
