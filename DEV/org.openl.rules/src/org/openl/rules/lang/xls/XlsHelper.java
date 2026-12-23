package org.openl.rules.lang.xls;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.exception.OpenLCompilationException;
import org.openl.rules.lang.xls.syntax.HeaderSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;
import org.openl.rules.source.impl.VirtualSourceCodeModule;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.table.syntax.GridLocation;
import org.openl.rules.table.xls.XlsUrlParser;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.Tokenizer;
import org.openl.types.IModuleInfo;
import org.openl.util.FileUtils;
import org.openl.util.text.TextInterval;

@Slf4j
public final class XlsHelper {
    private XlsHelper() {
    }

    /**
     * The start of the location of a workbook the engine builds itself and that has no file, such as the one holding
     * the table that chooses between the versions of an overloaded rule.
     */
    public static final String VIRTUAL_WORKBOOK_URI_PREFIX = "VIRTUAL_WORKBOOK@";

    private static final IdentifierNode[] NO_TOKENS = {};
    private static final Map<String, String> TABLE_HEADERS;

    /** The keywords of the rules tables that may collect the results of their rules. */
    private static final Set<String> COLLECTING_TABLES = Set.of(IXlsTableNames.SIMPLE_DECISION_TABLE,
            IXlsTableNames.SMART_DECISION_TABLE,
            IXlsTableNames.SIMPLE_DECISION_LOOKUP,
            IXlsTableNames.SMART_DECISION_LOOKUP);

    static {
        var tableHeaders = new HashMap<String, String>();
        tableHeaders.put(IXlsTableNames.CONSTANTS, XlsNodeTypes.XLS_CONSTANTS.toString());

        tableHeaders.put(IXlsTableNames.DECISION_TABLE, XlsNodeTypes.XLS_DT.toString());
        tableHeaders.put(IXlsTableNames.DECISION_TABLE2, XlsNodeTypes.XLS_DT.toString());
        tableHeaders.put(IXlsTableNames.SIMPLE_DECISION_TABLE, XlsNodeTypes.XLS_DT.toString());

        tableHeaders.put(IXlsTableNames.SMART_DECISION_TABLE, XlsNodeTypes.XLS_DT.toString());
        tableHeaders.put(IXlsTableNames.SIMPLE_DECISION_LOOKUP, XlsNodeTypes.XLS_DT.toString());
        tableHeaders.put(IXlsTableNames.SMART_DECISION_LOOKUP, XlsNodeTypes.XLS_DT.toString());
        tableHeaders.put(IXlsTableNames.CONDITIONS_TABLE, XlsNodeTypes.XLS_CONDITIONS.toString());
        tableHeaders.put(IXlsTableNames.ACTIONS_TABLE, XlsNodeTypes.XLS_ACTIONS.toString());
        tableHeaders.put(IXlsTableNames.RETURNS_TABLE, XlsNodeTypes.XLS_RETURNS.toString());

        tableHeaders.put(IXlsTableNames.SPREADSHEET_TABLE, XlsNodeTypes.XLS_SPREADSHEET.toString());
        tableHeaders.put(IXlsTableNames.SPREADSHEET_TABLE2, XlsNodeTypes.XLS_SPREADSHEET.toString());

        tableHeaders.put(IXlsTableNames.TBASIC_TABLE, XlsNodeTypes.XLS_TBASIC.toString());
        tableHeaders.put(IXlsTableNames.TBASIC_TABLE2, XlsNodeTypes.XLS_TBASIC.toString());

        tableHeaders.put(IXlsTableNames.COLUMN_MATCH, XlsNodeTypes.XLS_COLUMN_MATCH.toString());
        tableHeaders.put(IXlsTableNames.DATA_TABLE, XlsNodeTypes.XLS_DATA.toString());
        tableHeaders.put(IXlsTableNames.DATATYPE_TABLE, XlsNodeTypes.XLS_DATATYPE.toString());

        tableHeaders.put(IXlsTableNames.METHOD_TABLE, XlsNodeTypes.XLS_METHOD.toString());
        tableHeaders.put(IXlsTableNames.METHOD_TABLE2, XlsNodeTypes.XLS_METHOD.toString());

        tableHeaders.put(IXlsTableNames.ENVIRONMENT_TABLE, XlsNodeTypes.XLS_ENVIRONMENT.toString());
        tableHeaders.put(IXlsTableNames.TEST_METHOD_TABLE, XlsNodeTypes.XLS_TEST_METHOD.toString());
        tableHeaders.put(IXlsTableNames.TEST_TABLE, XlsNodeTypes.XLS_TEST_METHOD.toString());
        tableHeaders.put(IXlsTableNames.RUN_METHOD_TABLE, XlsNodeTypes.XLS_RUN_METHOD.toString());
        tableHeaders.put(IXlsTableNames.RUN_TABLE, XlsNodeTypes.XLS_RUN_METHOD.toString());
        tableHeaders.put(IXlsTableNames.TABLE_PART, XlsNodeTypes.XLS_TABLEPART.toString());
        tableHeaders.put(IXlsTableNames.PROPERTY_TABLE, XlsNodeTypes.XLS_PROPERTIES.toString());

        TABLE_HEADERS = Collections.unmodifiableMap(tableHeaders);
    }

    /**
     * Tells whether {@code header} starts with a keyword OpenL recognizes as a table type.
     * <p>
     * OpenL identifies a table by the first token of its top-left cell. When that token names no known table type
     * (for example {@code Rules}, {@code Datatype} or {@code Spreadsheet}), the table is treated as
     * {@link XlsNodeTypes#XLS_OTHER} and is never compiled. Use this to reject such a header before the table is saved.
     *
     * @param header the full text of the table's first cell; may be {@code null}
     * @return {@code true} when the first token names a known table type
     */
    public static boolean isKnownTableHeader(String header) {
        return typeOf(header) != null;
    }

    /**
     * Tells whether a header names a table of records: a Data, a Test or a Run table.
     *
     * @param header the full text of the first cell of the table; may be {@code null}
     */
    public static boolean isRecordsTableHeader(@Nullable String header) {
        var type = typeOf(header);
        return XlsNodeTypes.XLS_DATA.toString().equals(type) || XlsNodeTypes.XLS_TEST_METHOD.toString().equals(type)
                || XlsNodeTypes.XLS_RUN_METHOD.toString().equals(type);
    }

    /** The type of table the first token of a header names, or {@code null} for none. */
    private static @Nullable String typeOf(@Nullable String header) {
        if (header == null) {
            return null;
        }
        try {
            IdentifierNode token = Tokenizer.firstHeaderToken(new StringSourceCodeModule(header, null));
            return TABLE_HEADERS.get(token.getIdentifier());
        } catch (OpenLCompilationException e) {
            return null;
        }
    }

    public static String getModuleName(XlsModuleSyntaxNode node) {
        var module = Objects.requireNonNull(node.getModule(), "The module node has no source");
        if (module instanceof IModuleInfo moduleInfo) {
            return moduleInfo.getModuleName();
        }

        var uri = module.getUri();
        if (VirtualSourceCodeModule.SOURCE_URI.equals(uri)) {
            return "VirtualModule";
        }
        if (!hasScheme(uri)) {
            log.error("Failed URI conversation to module name: {}", uri);
            return "UndefinedXlsType";
        }
        // The address is read as written: a space or another character a URI escapes may stand in it
        var file = XlsUrlParser.fileUriOf(uri);
        // A module written as a folder is named after the folder, by its whole name: a dot in it is no extension
        return file.endsWith("/")
                ? FileUtils.getName(file.substring(0, file.length() - 1))
                : FileUtils.getBaseName(file);
    }

    /** Whether an address starts with a scheme, such as {@code file:}, as the address of a file of a module does. */
    private static boolean hasScheme(String uri) {
        var colon = uri.indexOf(':');
        return colon > 0 && Character.isLetter(uri.charAt(0)) && uri.substring(0, colon)
                .chars()
                .allMatch(c -> Character.isLetterOrDigit(c) || c == '+' || c == '-' || c == '.');
    }

    public static TableSyntaxNode createTableSyntaxNode(IGridTable table,
                                                        XlsSheetSourceCodeModule source) throws OpenLCompilationException {
        var src = new GridCellSourceCodeModule(table);
        // The first word tells the type of the table. The first cell of a table that is no rules table may be a long
        // text, so its other words are read only where they matter.
        var headerToken = Tokenizer.firstHeaderToken(src);
        var header = headerToken.getIdentifier();
        var xlsType = TABLE_HEADERS.getOrDefault(header, XlsNodeTypes.XLS_OTHER.toString());

        // Collect token concatenation
        var collectParameters = new ArrayList<String>();
        var isCollect = false;
        IdentifierNode[] headerTokens = COLLECTING_TABLES.contains(header) ? Tokenizer.headerTokens(src)
                : NO_TOKENS;
        if (headerTokens.length > 1 && headerTokens[1].getIdentifier().equals(IXlsTableNames.COLLECT)) {
            isCollect = true;
            if (headerTokens.length > 3 && headerTokens[2].getIdentifier().equals(IXlsTableNames.COLLECT_AS)) {
                var i = 3;
                collectParameters.add(headerTokens[i].getIdentifier());
                if (headerTokens.length > i + 2 && headerTokens[i + 1].getIdentifier()
                        .equals(IXlsTableNames.COLLECT_AND)) {
                    i += 2;
                    collectParameters.add(headerTokens[i].getIdentifier());
                }
                var location = new TextInterval(headerToken.getLocation().getStart(),
                        headerTokens[i].getLocation().getEnd());
                headerToken = new IdentifierNode(headerToken.getType(), location, header, headerToken.getModule());
            } else {
                var location = new TextInterval(headerToken.getLocation().getStart(),
                        headerTokens[1].getLocation().getEnd());
                headerToken = new IdentifierNode(headerToken.getType(), location, header, headerToken.getModule());
            }
        }

        HeaderSyntaxNode headerNode;
        if (XlsNodeTypes.XLS_SPREADSHEET.toString().equals(xlsType)) {
            headerNode = new HeaderSyntaxNode(src, headerToken);
        } else {
            headerNode = new HeaderSyntaxNode(src, headerToken, isCollect, collectParameters.toArray(new String[]{}));
        }

        var pos = new GridLocation(table);
        return new TableSyntaxNode(xlsType, pos, source, table, headerNode);
    }
}
