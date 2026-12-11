package org.openl.studio.projects.service.tables;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import com.google.common.collect.BiMap;
import com.google.common.collect.HashBiMap;
import com.google.common.collect.Maps;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.IOpenLTable;
import org.openl.rules.table.ITable;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.studio.projects.model.tables.LookupView;
import org.openl.studio.projects.model.tables.SimpleRulesView;
import org.openl.studio.projects.model.tables.SmartRulesView;
import org.openl.studio.projects.model.tables.TableKind;
import org.openl.studio.projects.service.tables.write.VocabularyTableWriter;
import org.openl.util.StringUtils;

/**
 * Utility class for rule tables.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OpenLTableUtils {

    private static final BiMap<String, String> TABLE_TYPE_ITEMS;

    static {
        BiMap<String, String> tableTypeItems = HashBiMap.create();
        tableTypeItems.put(XlsNodeTypes.XLS_DT.toString(), "Rules");
        tableTypeItems.put(XlsNodeTypes.XLS_SPREADSHEET.toString(), "Spreadsheet");
        tableTypeItems.put(XlsNodeTypes.XLS_TBASIC.toString(), "TBasic");
        tableTypeItems.put(XlsNodeTypes.XLS_COLUMN_MATCH.toString(), "Column Match");
        tableTypeItems.put(XlsNodeTypes.XLS_DATATYPE.toString(), "Datatype");
        tableTypeItems.put(XlsNodeTypes.XLS_DATA.toString(), "Data");
        tableTypeItems.put(XlsNodeTypes.XLS_METHOD.toString(), "Method");
        tableTypeItems.put(XlsNodeTypes.XLS_TEST_METHOD.toString(), "Test");
        tableTypeItems.put(XlsNodeTypes.XLS_RUN_METHOD.toString(), "Run");
        tableTypeItems.put(XlsNodeTypes.XLS_CONSTANTS.toString(), "Constants");
        tableTypeItems.put(XlsNodeTypes.XLS_CONDITIONS.toString(), "Conditions");
        tableTypeItems.put(XlsNodeTypes.XLS_ACTIONS.toString(), "Actions");
        tableTypeItems.put(XlsNodeTypes.XLS_RETURNS.toString(), "Returns");
        tableTypeItems.put(XlsNodeTypes.XLS_ENVIRONMENT.toString(), "Environment");
        tableTypeItems.put(XlsNodeTypes.XLS_PROPERTIES.toString(), "Properties");
        tableTypeItems.put(XlsNodeTypes.XLS_OTHER.toString(), "Other");

        TABLE_TYPE_ITEMS = Maps.unmodifiableBiMap(tableTypeItems);
    }

    /**
     * The family the table belongs to, by the public name of its type.
     *
     * <p>A type the public names leave out — a part of a table split across sheets — belongs to no family of its
     * own and is answered as {@link TableKind#OTHER}.
     */
    public static TableKind kindOf(IOpenLTable table) {
        var name = TABLE_TYPE_ITEMS.get(XlsNodeTypes.getEnumByValue(table.getType()).toString());
        return name == null ? TableKind.OTHER : TableKind.fromValue(name);
    }

    /** The definitions of the properties of the project of a table; the built-in ones for a table with none. */
    public static PropertyDefinitions definitionsOf(IOpenLTable table) {
        var properties = table.getProperties();
        return properties == null ? PropertyDefinitions.builtIn() : properties.getDefinitions();
    }

    /**
     * The values of the dimension properties of a table, inherited ones included, in the order of their definitions.
     *
     * <p>They tell a version of a table from the other versions of it. A property with no value is left out.
     */
    public static Map<String, Object> dimensionsOf(@Nullable ITableProperties properties) {
        var dimensions = new LinkedHashMap<String, Object>();
        if (properties != null) {
            for (var name : properties.getDefinitions().dimensionalNames()) {
                var value = properties.getPropertyValue(name);
                if (value != null && !(value instanceof Object[] values && values.length == 0)) {
                    dimensions.put(name, value);
                }
            }
        }
        return dimensions;
    }

    public static BiMap<String, String> getTableTypeItems() {
        return TABLE_TYPE_ITEMS;
    }

    /**
     * Checks if provided table is a vocabulary table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a vocabulary table, {@code false} otherwise
     */
    public static boolean isVocabularyTable(IOpenLTable table) {
        if (isDatatypeTable(table)) {
            var header = table.getSyntaxNode().getHeader().getSourceString();
            var len = header.length();
            var pos1 = StringUtils.first(header, 0, len, x -> x == VocabularyTableWriter.TYPE_OPEN);
            if (pos1 < 0) {
                return false;
            }
            var pos2 = StringUtils.first(header, pos1, len, x -> x == VocabularyTableWriter.TYPE_CLOSE);
            return pos1 < pos2;
        }
        return false;
    }

    /**
     * Checks if provided table is a datatype table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a datatype table, {@code false} otherwise
     */
    public static boolean isDatatypeTable(IOpenLTable table) {
        return XlsNodeTypes.getEnumByValue(table.getType()) == XlsNodeTypes.XLS_DATATYPE;
    }

    /**
     * Checks if provided table is a simple rules table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a simple rules table, {@code false} otherwise
     */
    public static boolean isSimpleRules(IOpenLTable table) {
        return isRules(table, SimpleRulesView.TABLE_TYPE);
    }

    /**
     * Checks if provided table is a smart rules table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a smart rules table, {@code false} otherwise
     */
    public static boolean isSmartRules(IOpenLTable table) {
        return isRules(table, SmartRulesView.TABLE_TYPE);
    }

    /**
     * Checks if provided table is a smart lookup table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a smart lookup table, {@code false} otherwise
     */
    public static boolean isSmartLookup(IOpenLTable table) {
        return isRules(table, LookupView.SMART_TABLE_TYPE);
    }

    public static boolean isSimpleLookup(IOpenLTable table) {
        return isRules(table, LookupView.SIMPLE_TABLE_TYPE);
    }

    private static boolean isRules(IOpenLTable table, String tableType) {
        if (isRulesTable(table)) {
            var headerSource = table.getSyntaxNode().getHeader().getSourceString();
            var first = StringUtils.firstNonSpace(headerSource, 0, headerSource.length());
            var last = StringUtils.first(headerSource, first, headerSource.length(), StringUtils::isSpaceOrControl);
            return first < last && Objects.equals(headerSource.substring(first, last), tableType);
        }
        return false;
    }

    /**
     * Checks if provided table is a rules table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a rules table, {@code false} otherwise
     */
    private static boolean isRulesTable(IOpenLTable table) {
        return XlsNodeTypes.getEnumByValue(table.getType()) == XlsNodeTypes.XLS_DT;
    }

    /**
     * Checks if provided table is a test table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a test table, {@code false} otherwise
     */
    public static boolean isTestTable(IOpenLTable table) {
        return XlsNodeTypes.getEnumByValue(table.getType()) == XlsNodeTypes.XLS_TEST_METHOD;
    }

    /**
     * Checks if provided table is a simple spreadsheet table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a simple spreadsheet table, {@code false} otherwise
     */
    public static boolean isSimpleSpreadsheet(IOpenLTable table) {
        if (isSpreadsheetTable(table)) {
            // The shape is told by the body, which a table written as a header alone does not have.
            var tableBody = table.getSyntaxNode().getTableBody();
            if (tableBody != null) {
                var height = getHeightWithoutEmptyRows(tableBody);
                var width = getWidthWithoutEmptyColumns(tableBody);
                return width == 2 || height == 2;
            }
        }
        return false;
    }

    /**
     * Whether the body of a simple spreadsheet lays its steps out across the columns: a row of the names and a row of
     * the values, with more than one step.
     *
     * @param tableBody the body of the table below its header
     * @return {@code true} if the steps stand in the columns, {@code false} if they stand in the rows
     */
    public static boolean isSimpleSpreadsheetAcross(ITable<?> tableBody) {
        return getHeightWithoutEmptyRows(tableBody) == 2 && getWidthWithoutEmptyColumns(tableBody) > 2;
    }

    /**
     * Whether the table has rows under its header. A table written as a header alone, the way an author leaves
     * it while writing one, has none.
     *
     * @param table table to check
     * @return {@code true} if the table carries a body, {@code false} if it is a header alone
     */
    public static boolean hasBody(IOpenLTable table) {
        return table.getSyntaxNode().getTableBody() != null;
    }

    /**
     * Checks if provided table is a free-form one: a table OpenL does not recognize and never compiles.
     *
     * @param table table to check
     * @return {@code true} if provided table is a free-form table, {@code false} otherwise
     */
    public static boolean isFreeFormTable(IOpenLTable table) {
        return isFreeFormTable(table.getSyntaxNode());
    }

    /**
     * Checks if the table of the given syntax node is a free-form one.
     *
     * @param tsn syntax node of the table to check
     * @return {@code true} if the table is a free-form table, {@code false} otherwise
     */
    public static boolean isFreeFormTable(TableSyntaxNode tsn) {
        return XlsNodeTypes.getEnumByValue(tsn.getType()) == XlsNodeTypes.XLS_OTHER;
    }

    /**
     * Checks if provided table is a spreadsheet table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a spreadsheet table, {@code false} otherwise
     */
    public static boolean isSpreadsheetTable(IOpenLTable table) {
        return XlsNodeTypes.getEnumByValue(table.getType()) == XlsNodeTypes.XLS_SPREADSHEET;
    }

    /**
     * Checks if provided table is a data table.
     *
     * @param table table to check
     * @return {@code true} if provided table is a data table, {@code false} otherwise
     */
    public static boolean isDataTable(IOpenLTable table) {
        return XlsNodeTypes.getEnumByValue(table.getType()) == XlsNodeTypes.XLS_DATA;
    }

    /**
     * Gets height of provided table without empty rows.
     *
     * @param table table to get height
     * @return height of provided table without empty rows
     */
    public static int getHeightWithoutEmptyRows(ITable<?> table) {
        var height = table.getHeight();
        while (height > 0 && isRowEmpty(table, height - 1)) {
            height--;
        }
        return height;
    }

    private static boolean isRowEmpty(ITable<?> table, int row) {
        for (var col = 0; col < table.getWidth(); col++) {
            if (table.getCell(col, row).getObjectValue() != null) {
                return false;
            }
        }
        return true;
    }

    /**
     * Gets width of provided table without empty columns.
     *
     * @param table table to get width
     * @return width of provided table without empty columns
     */
    public static int getWidthWithoutEmptyColumns(ITable<?> table) {
        var width = table.getWidth();
        while (width > 0 && isColumnEmpty(table, width - 1)) {
            width--;
        }
        return width;
    }

    private static boolean isColumnEmpty(ITable<?> table, int col) {
        for (var row = 0; row < table.getHeight(); row++) {
            if (table.getCell(col, row).getObjectValue() != null) {
                return false;
            }
        }
        return true;
    }

}
