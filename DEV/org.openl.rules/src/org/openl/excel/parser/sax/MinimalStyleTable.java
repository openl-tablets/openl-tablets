package org.openl.excel.parser.sax;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

import org.apache.poi.ss.usermodel.BuiltinFormats;
import org.jspecify.annotations.Nullable;

public class MinimalStyleTable {
    /**
     * Contains number format indexes only.
     */
    private final List<Integer> numberFormatIdList = new ArrayList<>();
    /**
     * The number format of each style, made when a cell of the style is read first. Asked for every number and every
     * empty cell of a sheet.
     */
    private final List<@Nullable NumberFormat> numberFormats = new ArrayList<>();
    /**
     * The indent of each style, {@code null} for a style without one. Asked for every cell of a sheet.
     */
    private final List<Short> indents = new ArrayList<>();

    /**
     * Contains number format string for each number format index.
     */
    private final SortedMap<Integer, String> formatStrings = new TreeMap<>();

    public NumberFormat getFormat(int styleIndex) {
        if (numberFormatIdList.isEmpty()) {
            return null;
        }

        if (styleIndex < 0 || styleIndex >= numberFormatIdList.size()) {
            styleIndex = 0;
        }

        var numberFormat = numberFormats.get(styleIndex);
        if (numberFormat == null) {
            var numberFormatId = numberFormatIdList.get(styleIndex);
            var formatString = formatStrings.get(numberFormatId);
            if (formatString == null) {
                formatString = BuiltinFormats.getBuiltinFormat(numberFormatId);
            }
            numberFormat = new NumberFormat(numberFormatId, formatString);
            numberFormats.set(styleIndex, numberFormat);
        }
        return numberFormat;
    }

    public Short getIndent(int styleIndex) {
        return styleIndex >= 0 && styleIndex < indents.size() ? indents.get(styleIndex) : null;
    }

    void addStyle(Integer numberFormatId) {
        numberFormatIdList.add(numberFormatId);
        numberFormats.add(null);
        indents.add(null);
    }

    void addFormatString(Integer numberFormatId, String formatString) {
        formatStrings.put(numberFormatId, formatString);
    }

    void addIndent(short indent) {
        indents.set(indents.size() - 1, indent);
    }
}
