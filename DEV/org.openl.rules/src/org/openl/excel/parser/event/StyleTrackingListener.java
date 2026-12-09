package org.openl.excel.parser.event;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.poi.hssf.eventusermodel.HSSFListener;
import org.apache.poi.hssf.record.CellValueRecordInterface;
import org.apache.poi.hssf.record.ExtendedFormatRecord;
import org.apache.poi.hssf.record.FontRecord;
import org.apache.poi.hssf.record.FormatRecord;
import org.apache.poi.hssf.record.Record;
import org.apache.poi.hssf.usermodel.HSSFDataFormat;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class StyleTrackingListener implements HSSFListener {
    private final HSSFListener delegate;
    @Getter(AccessLevel.PACKAGE)
    private final Map<Integer, FormatRecord> customFormats = new HashMap<>();
    @Getter(AccessLevel.PACKAGE)
    private final List<ExtendedFormatRecord> extendedFormats = new ArrayList<>();
    @Getter(AccessLevel.PACKAGE)
    private final List<FontRecord> fonts = new ArrayList<>();

    @Override
    public void processRecord(Record rec) {
        if (rec instanceof FormatRecord fr) {
            customFormats.put(fr.getIndexCode(), fr);
        }
        if (rec instanceof ExtendedFormatRecord xr) {
            extendedFormats.add(xr);
        }
        if (rec instanceof FontRecord fontRecord) {
            fonts.add(fontRecord);
        }

        delegate.processRecord(rec);
    }

    public @Nullable String getFormatString(int formatIndex) {
        return getFormatString(formatIndex, customFormats);
    }

    /**
     * Returns the format string of the given index. A custom format of the workbook overrides the built-in one.
     *
     * @param formats the custom formats of the workbook by their index
     * @return the format string, or {@code null} for a negative index or an index the workbook has no format for
     */
    public static @Nullable String getFormatString(int formatIndex, Map<Integer, FormatRecord> formats) {
        if (formatIndex < 0) {
            return null;
        }
        var formatRecord = formats.get(formatIndex);
        if (formatRecord != null) {
            return formatRecord.getFormatString();
        }
        return formatIndex < HSSFDataFormat.getNumberOfBuiltinBuiltinFormats()
                ? HSSFDataFormat.getBuiltinFormat((short) formatIndex)
                : null;
    }

    /** Returns the index of the format of the given cell. */
    public int getFormatIndex(CellValueRecordInterface cell) {
        return extendedFormats.get(cell.getXFIndex()).getFormatIndex();
    }

    public short getIndent(CellValueRecordInterface cell) {
        return extendedFormats.get(cell.getXFIndex()).getIndent();
    }
}
