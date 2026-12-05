package org.openl.rules.tableeditor.model;

import static org.openl.rules.tableeditor.model.EditorTypeResponse.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Date;

import org.jspecify.annotations.Nullable;

import org.openl.domain.EnumDomain;
import org.openl.domain.IDomain;
import org.openl.rules.dt.DecisionTableHelper;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.lang.xls.types.CellMetaInfo;
import org.openl.rules.table.ICell;
import org.openl.rules.table.formatters.ArrayFormatter;
import org.openl.rules.table.xls.formatters.XlsDataFormatterFactory;
import org.openl.rules.tableeditor.model.EditorTypeResponse.ArrayEditorParams;
import org.openl.rules.tableeditor.model.EditorTypeResponse.ComboBoxParam;
import org.openl.rules.tableeditor.model.EditorTypeResponse.MultiChoiceParam;
import org.openl.rules.tableeditor.model.EditorTypeResponse.NumberRangeParams;
import org.openl.types.IOpenClass;
import org.openl.util.ClassUtils;
import org.openl.util.EnumUtils;
import org.openl.util.IntegerValuesUtils;
import org.openl.util.NumberUtils;
import org.openl.util.formatters.DefaultFormatter;
import org.openl.util.formatters.IFormatter;

/**
 * Picks the editor a cell is written with from what the compiler knows about the cell.
 *
 * <p>A numeric range value keeps its range editor when its condition also has resolved usages.
 */
public class CellEditorSelector {

    private final CellConstants constants;

    /** Picks the editors of the cells of a module whose constants are not known. */
    public CellEditorSelector() {
        this(CellConstants.NONE);
    }

    /**
     * Picks the editors of the cells of a module with the given constants, which a number cell offers besides a
     * number.
     */
    public CellEditorSelector(CellConstants constants) {
        this.constants = constants;
    }

    public EditorTypeResponse selectEditor(ICell cell, CellMetaInfo meta) {
        if (cell.getFormula() != null) {
            return new EditorTypeResponse(CE_FORMULA);
        }
        var editor = selectEditor(cell, cell.getStringValue(), meta);
        return editor == null ? defaultEditor(cell) : editor;
    }

    private EditorTypeResponse selectEditor(ICell cell, String initialValue, CellMetaInfo meta) {
        EditorTypeResponse result = null;
        IOpenClass dataType = meta == null ? null : meta.getDataType();
        if (dataType != null) {
            if (CellMetaInfo.isCellContainsNodeUsages(meta)) {
                var rangeEditor = numericRangeEditor(initialValue, dataType.getInstanceClass());
                return rangeEditor == null ? defaultEditor(cell) : rangeEditor;
            }
            IDomain<?> domain = dataType.getDomain();
            Class<?> instanceClass = dataType.getInstanceClass();

            if (domain instanceof EnumDomain<?> enumDomain) {
                var editor = enumDomainEditor(cell, meta, enumDomain);
                if (editor != null) {
                    return editor;
                }
            }

            result = typeEditor(initialValue, meta, domain, instanceClass);
        }
        return result;
    }

    /** A choice among the values of the domain, or {@code null} when the domain has no values. */
    private static EditorTypeResponse enumDomainEditor(ICell cell, CellMetaInfo meta, EnumDomain<?> enumDomain) {
        var allObjects = enumDomain.getAllObjects();

        if (allObjects instanceof String[] allObjectValues) {
            return choiceEditor(allObjectValues, allObjectValues, meta.isMultiValue());
        } else if (allObjects != null) {
            IFormatter formatter = XlsDataFormatterFactory.getFormatter(cell, meta);
            if (formatter instanceof ArrayFormatter arrayFormatter) {
                // We need a formatter for each element of an array.
                formatter = arrayFormatter.getElementFormat();
                if (formatter == null) {
                    formatter = new DefaultFormatter();
                }
            }

            String[] allObjectValues = new String[allObjects.length];
            for (var i = 0; i < allObjects.length; i++) {
                var value = allObjects[i];
                allObjectValues[i] = value instanceof String s ? s : formatter.format(value);
            }

            return choiceEditor(allObjectValues, allObjectValues, meta.isMultiValue());
        }
        return null;
    }

    /** The editor for the type of the cell, or {@code null} when the type has no dedicated editor. */
    private EditorTypeResponse typeEditor(String initialValue,
                                   CellMetaInfo meta,
                                   IDomain<?> domain,
                                   Class<?> instanceClass) {
        EditorTypeResponse result = null;
        // Numeric
        if (ClassUtils.isAssignable(instanceClass, Number.class)) {
            if (domain == null) {
                result = numericEditor(meta, instanceClass);
            }

            // Date
        } else if (ClassUtils.isAssignable(instanceClass, Date.class)
                || ClassUtils.isAssignable(instanceClass, LocalDate.class)
                || ClassUtils.isAssignable(instanceClass, LocalDateTime.class)
                || ClassUtils.isAssignable(instanceClass, LocalTime.class)
                || ClassUtils.isAssignable(instanceClass, ZonedDateTime.class)
                || ClassUtils.isAssignable(instanceClass, Instant.class)) {
            result = new EditorTypeResponse(CE_DATE);

            // Boolean
        } else if (ClassUtils.isAssignable(instanceClass, Boolean.class)) {
            result = new EditorTypeResponse(CE_BOOLEAN);

            // Enum
        } else if (instanceClass.isEnum()) {
            result = choiceEditor(EnumUtils.getNames(instanceClass),
                    EnumUtils.getValues(instanceClass),
                    meta.isMultiValue());
            // Range
        } else {
            result = numericRangeEditor(initialValue, instanceClass);
        }
        return result;
    }

    private static @Nullable EditorTypeResponse numericRangeEditor(String value, Class<?> instanceClass) {
        if (ClassUtils.isAssignable(instanceClass, IntRange.class)
                && DecisionTableHelper.parsableAs(value, instanceClass, null)) {
            return new EditorTypeResponse(CE_RANGE, new NumberRangeParams(CE_INTEGER));
        }
        if (ClassUtils.isAssignable(instanceClass, DoubleRange.class)
                && DecisionTableHelper.parsableAs(value, instanceClass, null)) {
            return new EditorTypeResponse(CE_RANGE, new NumberRangeParams(CE_DOUBLE));
        }
        return null;
    }

    private EditorTypeResponse numericEditor(CellMetaInfo meta, Class<?> instanceClass) {
        var intOnly = IntegerValuesUtils.isIntegerValue(instanceClass);
        if (!meta.isMultiValue()) {
            Number minValue = NumberUtils.getMinValue(instanceClass);
            Number maxValue = NumberUtils.getMaxValue(instanceClass);
            return new EditorTypeResponse(CE_NUMERIC,
                    new RangeParam(minValue, maxValue, intOnly, constants.namesFor(instanceClass)));
        } else {
            // Numeric Array
            return new EditorTypeResponse(CE_ARRAY, new ArrayEditorParams(DEFAULT_SEPARATOR, CE_NUMERIC, intOnly));
        }
    }

    /** One choice among the given values, or several of them when the cell holds many. */
    private static EditorTypeResponse choiceEditor(String[] choices, String[] displayValues, boolean multiValue) {
        return multiValue
                ? new EditorTypeResponse(CE_MULTISELECT, new MultiChoiceParam(choices, displayValues, ",", "\\"))
                : new EditorTypeResponse(CE_COMBO, new ComboBoxParam(choices, displayValues));
    }

    private EditorTypeResponse defaultEditor(ICell cell) {
        final var cellValue = cell.getStringValue();
        return new EditorTypeResponse(cellValue != null && cellValue.indexOf('\n') >= 0 ? CE_MULTILINE : CE_TEXT);
    }

}
