package org.openl.rules.excel.builder.export;

import static org.openl.rules.excel.builder.export.AbstractOpenlTableExporter.DEFAULT_STRING_VALUE;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;

import org.openl.rules.model.scaffolding.FieldModel;
import org.openl.rules.model.scaffolding.Model;
import org.openl.rules.table.xls.PoiExcelHelper;
import org.openl.util.StringUtils;

@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Slf4j
class DefaultValueCellWriter {

    public static void writeDefaultValueToCell(Model model,
                                               FieldModel field,
                                               Cell valueCell,
                                               CellStyle dateStyle,
                                               CellStyle dateTimeStyle) {
        if (field.getDefaultValue() == null) {
            valueCell.setCellValue("");
        } else {
            try {
                setValue(field.getType(), field.getDefaultValue(), valueCell, dateStyle, dateTimeStyle);
            } catch (NumberFormatException e) {
                log
                        .error("Error is occurred on writing field: {}, model: {} .", field.getName(), model.getName(), e);
            }
        }
    }

    /**
     * Writes a value of a simple type that is not a date: a number as a number, the rest as text. A value the type
     * cannot read is logged and leaves the cell empty.
     */
    public static void writeValueToCell(String type, Object value, Cell valueCell) {
        try {
            setValue(type, value, valueCell, null, null);
        } catch (NumberFormatException e) {
            log.error("Error is occurred on writing the value {} of type {}.", value, type, e);
        }
    }

    // The widening to floating point is intended; an explicit cast here is reported as redundant (java:S1905).
    @SuppressWarnings("java:S9395")
    private static void setValue(String type,
                                 Object defaultValue,
                                 Cell valueCell,
                                 CellStyle dateStyle,
                                 CellStyle dateTimeStyle) {
        var valueAsString = defaultValue.toString();
        switch (type) {
            case "Integer",
                 "BigInteger",
                 "Long" -> PoiExcelHelper.setNumber(valueCell, new BigInteger(valueAsString));
            case "Double" -> valueCell.setCellValue(Double.parseDouble(valueAsString));
            case "Float" -> valueCell.setCellValue(new BigDecimal(valueAsString).doubleValue());
            case "BigDecimal" -> valueCell.setCellValue(valueAsString);
            case "String" -> {
                if (StringUtils.isBlank(valueAsString)) {
                    valueCell.setCellValue(DEFAULT_STRING_VALUE);
                } else {
                    valueCell.setCellValue(valueAsString);
                }
            }
            case "Boolean" -> valueCell.setCellValue(Boolean.parseBoolean(valueAsString));
            case "Date" -> {
                if (defaultValue instanceof Date dateValue) {
                    // An OpenAPI date is the midnight UTC of its day: the cell shows that day in any time zone.
                    valueCell.setCellValue(dateValue.toInstant().atOffset(ZoneOffset.UTC).toLocalDate());
                    valueCell.setCellStyle(dateStyle);
                } else {
                    var dateValue = (OffsetDateTime) defaultValue;
                    valueCell.setCellValue(new Date(dateValue.toInstant().toEpochMilli()));
                    valueCell.setCellStyle(dateTimeStyle);
                }
            }
            // A vocabulary field: the table knows the type by name only, and its default is a word or a number.
            default -> {
                switch (defaultValue) {
                    case Number number -> PoiExcelHelper.setNumber(valueCell, number);
                    case String text -> valueCell.setCellValue(text);
                    default -> valueCell.setCellValue("");
                }
            }
        }
    }
}
