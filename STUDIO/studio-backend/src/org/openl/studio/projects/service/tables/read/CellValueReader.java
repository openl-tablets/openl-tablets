package org.openl.studio.projects.service.tables.read;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Objects;
import java.util.function.Function;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.types.CellMetaInfo;
import org.openl.rules.lang.xls.types.meta.MetaInfoReader;
import org.openl.rules.table.ICell;
import org.openl.rules.table.xls.formatters.XlsDataFormatterFactory;
import org.openl.util.NumberUtils;

/**
 * Reads the value of a cell as the table API answers it.
 *
 * <p>A text in a cell of a typed value is read as a value of that type, such as a number or a date, when it reads as
 * one. A date is answered without a time of the day when it has none, and a cell of a time of the day is answered
 * with the time alone. A cell a merged cell covers reads as the merged cell.
 *
 * <p>A text of a number that a {@code double} does not hold exactly, such as
 * {@code 0.6666666666666666666666666666666667}, stays a text. A cell keeps such a number so, and a client reading a
 * JSON number as a {@code double} would lose its last digits.
 */
@RequiredArgsConstructor
public class CellValueReader implements Function<ICell, Object> {

    private final MetaInfoReader metaInfoReader;

    @Override
    public Object apply(ICell cell) {
        var value = cell.getObjectValue();
        // A cell a merged cell covers reads as the merged cell, the type of its value included
        var topLeft = Objects.requireNonNullElse(cell.getTopLeftCellFromRegion(), cell);
        var metaInfo = metaInfoReader.getMetaInfo(topLeft.getAbsoluteRow(), topLeft.getAbsoluteColumn());
        if (value instanceof String string) {
            var formatter = XlsDataFormatterFactory.getFormatter(topLeft, metaInfo);
            if (formatter != null) {
                var parsedValue = formatter.parse(string);
                if (parsedValue != null && !(parsedValue instanceof Number && NumberUtils.beyondDouble(string) != null)) {
                    value = parsedValue;
                }
            }
        }
        if (value instanceof Date date) {
            var zonedDateTime = date.toInstant().atZone(ZoneId.systemDefault());
            if (isOfType(metaInfo, LocalTime.class)) {
                value = zonedDateTime.toLocalTime();
            } else if (zonedDateTime.toLocalTime().isAfter(LocalTime.MIN)) {
                value = zonedDateTime.toLocalDateTime();
            } else {
                value = zonedDateTime.toLocalDate();
            }
        }
        return value;
    }

    /** Whether the compiler typed the cell as holding a value of the type. */
    private static boolean isOfType(@Nullable CellMetaInfo metaInfo, Class<?> type) {
        var dataType = metaInfo == null ? null : metaInfo.getDataType();
        return dataType != null && dataType.getInstanceClass() == type;
    }

}
