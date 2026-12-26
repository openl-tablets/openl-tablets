package org.openl.excel.grid;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;

import org.openl.dependency.DependencyType;
import org.openl.excel.parser.ExcelReader;
import org.openl.excel.parser.ExcelReaderFactory;
import org.openl.excel.parser.SheetDescriptor;
import org.openl.excel.parser.markdown.MarkdownFormatException;
import org.openl.excel.parser.markdown.MarkdownReader;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.TablePart;
import org.openl.rules.lang.xls.TablePartProcessor;
import org.openl.rules.lang.xls.XlsHelper;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.XlsSheetSourceCodeModule;
import org.openl.rules.lang.xls.XlsWorkbookSourceCodeModule;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.WorkbookSyntaxNode;
import org.openl.rules.lang.xls.syntax.WorksheetSyntaxNode;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;
import org.openl.rules.source.impl.VirtualSourceCodeModule;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.table.xls.XlsSheetGridModel;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.URLSourceCodeModule;
import org.openl.syntax.code.Dependency;
import org.openl.syntax.code.IDependency;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.code.impl.ParsedCode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.util.ParserUtils;
import org.openl.util.StringTool;
import org.openl.util.StringUtils;
import org.openl.util.text.LocationUtils;

@Slf4j
public class SequentialXlsLoader {
    /**
     * The tables whose first row may hold more than the header: an unknown table, and the external conditions, actions
     * and returns, which write their parameters next to the keyword.
     */
    private static final Set<String> FREE_HEADER_ROW_TYPES = Set.of(XlsNodeTypes.XLS_OTHER.toString(),
            XlsNodeTypes.XLS_CONDITIONS.toString(),
            XlsNodeTypes.XLS_ACTIONS.toString(),
            XlsNodeTypes.XLS_RETURNS.toString());

    /**
     * The imports of the Environment tables, each on its cell. An import that a table writes two times is here two
     * times.
     */
    private final List<IdentifierNode> imports = new ArrayList<>();
    private final List<SyntaxNodeException> errors = new ArrayList<>();
    private final Collection<OpenLMessage> messages = new LinkedHashSet<>();
    /**
     * The workbooks read so far: by their file when they have one, which is named by more than one address, else by
     * their address.
     */
    private final Set<String> preprocessedWorkBooks = new HashSet<>();
    private final List<WorkbookSyntaxNode> workbookNodes = new ArrayList<>();
    /**
     * The dependencies of the Environment tables, each on its cell. A name that the tables write two times is here two
     * times.
     */
    private final List<IDependency> dependencies = new ArrayList<>();

    private WorksheetSyntaxNode[] createWorksheetNodes(TablePartProcessor tablePartProcessor,
                                                       XlsWorkbookSourceCodeModule workbookSourceModule) {
        var source = workbookSourceModule.getSource();

        if (VirtualSourceCodeModule.SOURCE_URI.equals(source.getUri())) {
            var nSheets = workbookSourceModule.getWorkbookLoader().getNumberOfSheets();
            WorksheetSyntaxNode[] sheetNodes = new WorksheetSyntaxNode[nSheets];

            for (var i = 0; i < nSheets; i++) {
                var sheetSource = new XlsSheetSourceCodeModule(i, workbookSourceModule);
                var tables = new XlsSheetGridModel(sheetSource).getTables();
                sheetNodes[i] = createWorksheetSyntaxNode(tablePartProcessor, sheetSource, tables);
            }
            return sheetNodes;
        }

        ExcelReaderFactory factory = ExcelReaderFactory.sequentialFactory();

        // Opening the file by path is preferred because using an InputStream has a higher memory footprint than using a
        // File.
        // See POI documentation. For both: User API and SAX/Event API.
        String path;
        try {
            path = workbookSourceModule.getSourceFile().getAbsolutePath();
        } catch (Exception ex) {
            // No path found to the resource (file) on the native file system.
            // The resource can be inside jar, zip or other virtual file system.
            // Example of such case is AlgorithmTableSpecification.xls.
            path = null;
        }
        try (ExcelReader excelReader = path == null
                ? factory.create(workbookSourceModule.openFile(), StringTool.decodeURL(source.getUri()))
                : factory.create(path)) {
            List<SheetDescriptor> sheets = excelReader.getSheets();
            var use1904Windowing = excelReader.isUse1904Windowing();

            var nSheets = sheets.size();
            WorksheetSyntaxNode[] sheetNodes = new WorksheetSyntaxNode[nSheets];

            for (var i = 0; i < nSheets; i++) {
                final var sheet = sheets.get(i);
                var sheetSource = new SequentialXlsSheetSourceCodeModule(workbookSourceModule,
                        sheet);
                var cells = excelReader.getCells(sheet);
                var tables = new ParsedGrid(path, sheetSource, sheet, cells, use1904Windowing).getTables();
                sheetNodes[i] = createWorksheetSyntaxNode(tablePartProcessor, sheetSource, tables);
            }
            // A Markdown file breaking the format in the body of its table still compiles the table
            if (excelReader instanceof MarkdownReader markdown) {
                MarkdownFormatErrors.of(markdown.getProblems(), workbookSourceModule, sheetNodes)
                        .forEach(this::addError);
            }

            return sheetNodes;
        } catch (MarkdownFormatException e) {
            // The file has nothing to compile; the error points at the line to fix. Its workbook keeps a sheet all
            // the same: the compiler puts the table it builds to choose between rule versions on the first one.
            MarkdownFormatErrors.of(List.of(e.getProblem()), workbookSourceModule).forEach(this::addError);
            var sheet = new SequentialXlsSheetSourceCodeModule(workbookSourceModule,
                    MarkdownReader.unreadSheet(StringTool.decodeURL(source.getUri())));
            return new WorksheetSyntaxNode[]{new WorksheetSyntaxNode(TableSyntaxNode.EMPTY_ARRAY, sheet)};
        }
    }

    private void addError(SyntaxNodeException error) {
        errors.add(error);
    }

    public IParsedCode parse(IOpenSourceCodeModule source) {

        preprocessWorkbook(source);

        var workbooksArray = workbookNodes.toArray(new WorkbookSyntaxNode[0]);
        var syntaxNode = new XlsModuleSyntaxNode(workbooksArray, source, imports);

        var parsingErrors = errors.toArray(SyntaxNodeException.EMPTY_ARRAY);

        return new ParsedCode(syntaxNode, parsingErrors, messages, dependencies.toArray(new IDependency[0]));
    }

    private void preprocessEnvironmentTable(TableSyntaxNode tableSyntaxNode, XlsSheetSourceCodeModule source) {

        var logicalTable = tableSyntaxNode.getTable();

        var height = logicalTable.getHeight();

        for (var i = 1; i < height; i++) {
            var row = logicalTable.getRow(i);

            var value = row.getColumn(0).getSource().getCell(0, 0).getStringValue();
            if (StringUtils.isNotBlank(value)) {
                value = value.trim();
            }

            if (IXlsTableNames.LANG_PROPERTY.equals(value)) {
                // Drop support "language" property
            } else if (IXlsTableNames.DEPENDENCY.equals(value)) {
                // process module dependency
                //
                preprocessDependency(tableSyntaxNode, row.getSource());
            } else if (IXlsTableNames.INCLUDE_TABLE.equals(value)) {
                preprocessIncludeTable(row.getSource(), source);
            } else if (IXlsTableNames.IMPORT_PROPERTY.equals(value)) {
                preprocessImportTable(tableSyntaxNode, row.getSource());
            } else if (PropertiesHelper.PROPERTIES_HEADER.equals(value)) {
                var message = "Properties are not supported in an Environment table and are ignored.";
                messages.add(OpenLMessagesUtils.newWarnMessage(message, keywordNode(row.getSource(), value)));
            } else if (ParserUtils.isBlankOrCommented(value)) {
                // ignore comment
                log.debug("Comment: {}", value);
            } else {
                var message = "Unrecognized keyword '%s' in an Environment table is ignored.".formatted(value);
                messages.add(OpenLMessagesUtils.newWarnMessage(message, keywordNode(row.getSource(), value)));
            }
        }
    }

    /** The cell of a row of an Environment table that names the keyword of the row. */
    private static IdentifierNode keywordNode(IGridTable row, String keyword) {
        return new IdentifierNode(null, null, keyword, new GridCellSourceCodeModule(row, 0, 0, null));
    }

    private void preprocessDependency(TableSyntaxNode tableSyntaxNode, IGridTable gridTable) {
        valueNodes(tableSyntaxNode, gridTable, IXlsTableNames.DEPENDENCY)
                .forEach(node -> dependencies.add(new Dependency(DependencyType.MODULE, node)));
    }

    private void preprocessImportTable(TableSyntaxNode tableSyntaxNode, IGridTable table) {
        imports.addAll(valueNodes(tableSyntaxNode, table, IXlsTableNames.IMPORT_PROPERTY));
    }

    /** The values of the rows of a keyword in an Environment table, each on its cell. A blank cell gives no value. */
    private static List<IdentifierNode> valueNodes(TableSyntaxNode tableSyntaxNode, IGridTable table, String keyword) {
        var nodes = new ArrayList<IdentifierNode>();
        for (var i = 0; i < table.getHeight(); i++) {
            var value = table.getCell(1, i).getStringValue();
            if (StringUtils.isNotBlank(value)) {
                value = value.trim();
                var node = new IdentifierNode(keyword,
                        LocationUtils.createTextInterval(value),
                        value,
                        new GridCellSourceCodeModule(table, 1, i, null));
                node.setParent(tableSyntaxNode);
                nodes.add(node);
            }
        }
        return nodes;
    }

    protected static String getParentAndMergePaths(String p1, String p2) {
        p1 = p1.replace('\\', '/');
        p2 = p2.replace('\\', '/');

        var pp1 = p1.split("/");
        var pp2 = p2.split("/");
        var result = new ArrayList<String>();

        int len = p1.endsWith("/") ? pp1.length : pp1.length - 1;

        for (var i = 0; i < len; i++) {
            if ("..".equals(pp1[i]) && !result.isEmpty() && !"..".equals(result.getLast())) {
                result.removeLast();
            } else if (!".".equals(pp1[i])) {
                result.add(pp1[i]);
            }
        }

        for (String s : pp2) {
            if (!result.isEmpty() && "..".equals(s)) {
                result.removeLast();
            } else if (!".".equals(s)) {
                result.add(s);
            }
        }

        return String.join("/", result);
    }

    private void preprocessIncludeTable(IGridTable table, XlsSheetSourceCodeModule sheetSource) {

        var height = table.getHeight();

        for (var i = 0; i < height; i++) {

            var include = table.getCell(1, i).getStringValue();

            if (StringUtils.isNotBlank(include)) {
                try {
                    var newURL = getParentAndMergePaths(sheetSource.getWorkbookSource().getFileUri(),
                            encodedPath(include));
                    var src = new URLSourceCodeModule(new URI(newURL).toURL());
                    preprocessWorkbook(src);
                } catch (Exception t) {
                    registerIncludeError(table, i, include, t);
                }
            }
        }
    }

    /**
     * Encodes each name of a relative path, keeping the separators between them.
     *
     * <p>The steps to a parent folder are then merged into the path the include is read from. A workbook read from
     * an archive needs it: an entry of the archive is named by its path as it is, with no step to a parent folder.
     */
    private static String encodedPath(String path) {
        var names = path.replace('\\', '/').split("/", -1);
        for (var i = 0; i < names.length; i++) {
            names[i] = StringTool.encodeURL(names[i]);
        }
        return String.join("/", names);
    }

    private void registerIncludeError(IGridTable table, int i, String include, Exception t) {
        SyntaxNodeException se = SyntaxNodeExceptionUtils.createError("Include '" + include + "' is not found.",
                t,
                LocationUtils.createTextInterval(include),
                new GridCellSourceCodeModule(table, 1, i, null));
        addError(se);
    }

    private TableSyntaxNode preprocessTable(IGridTable table,
                                            XlsSheetSourceCodeModule source,
                                            TablePartProcessor tablePartProcessor) throws OpenLCompilationException {

        TableSyntaxNode tsn = XlsHelper.createTableSyntaxNode(table, source);

        var type = tsn.getType();
        if (!FREE_HEADER_ROW_TYPES.contains(type)) {
            checkHeaderRow(table);
        }
        if (type.equals(XlsNodeTypes.XLS_ENVIRONMENT.toString())) {
            preprocessEnvironmentTable(tsn, source);
        } else if (type.equals(XlsNodeTypes.XLS_TABLEPART.toString())) {
            try {
                tablePartProcessor.register(table, source);
            } catch (Exception | LinkageError t) {
                tsn = new TableSyntaxNode(XlsNodeTypes.XLS_OTHER
                        .toString(), tsn.getGridLocation(), source, table, tsn.getHeader());
                SyntaxNodeException sne = SyntaxNodeExceptionUtils.createError(t, tsn);
                addError(sne);
            }
        }

        return tsn;
    }

    /**
     * Warns about a text in the first row of a table out of its header cell. A table has one header, so such a text,
     * such as a second header, is never read. A comment, which starts with {@code //}, is allowed there. The warning
     * points at the first such cell.
     */
    private void checkHeaderRow(IGridTable table) {
        for (var column = table.getCell(0, 0).getWidth(); column < table.getWidth(); column++) {
            var value = table.getCell(column, 0).getStringValue();
            if (!ParserUtils.isBlankOrCommented(value)) {
                var node = new IdentifierNode(null, null, value, new GridCellSourceCodeModule(table, column, 0, null));
                messages.add(OpenLMessagesUtils.newWarnMessage(
                        "A text in the first row out of the header cell is ignored.", node));
                return;
            }
        }
    }

    private void preprocessWorkbook(IOpenSourceCodeModule source) {
        // An include names a file of a module folder by its path, while the folder gives it an address of its own
        var path = MarkdownFolderModule.pathOf(source);
        if (!preprocessedWorkBooks.add(path == null ? source.getUri() : path.toString())) {
            return;
        }
        if (path != null && Files.isDirectory(path)) {
            preprocessFolder(source, path);
        } else {
            workbookNodes.add(readWorkbook(source));
        }
    }

    private WorkbookSyntaxNode readWorkbook(IOpenSourceCodeModule source) {
        var tablePartProcessor = new TablePartProcessor();
        var workbookSourceModule = new XlsWorkbookSourceCodeModule(source);
        var sheetNodes = createWorksheetNodes(tablePartProcessor, workbookSourceModule);
        var mergedNodes = mergeTableParts(tablePartProcessor);
        return new WorkbookSyntaxNode(sheetNodes, mergedNodes.toArray(TableSyntaxNode.EMPTY_ARRAY),
                workbookSourceModule);
    }

    /**
     * Reads a module written as a folder of Markdown files: every file is a workbook of the module.
     *
     * <p>A file already read, such as one of a sub-folder the module includes, is not read again.
     *
     * <p>A file holds one table, so each part of a table written in parts is a file of its own. The parts are joined
     * across the folder, as a workbook joins the parts on its sheets, and the joined table belongs to the file of its
     * first part.
     */
    private void preprocessFolder(IOpenSourceCodeModule module, Path folder) {
        var files = MarkdownFolderModule.files(module, folder);
        if (files.isEmpty()) {
            addError(SyntaxNodeExceptionUtils.createError("The module folder holds no Markdown file.", module));
        }
        // All are known before any is read: an include of one of them reads nothing, the walk reads it by its place
        var unread = files.stream().filter(file -> preprocessedWorkBooks.add(file.file().toString())).toList();
        var tablePartProcessor = new TablePartProcessor();
        var read = new ArrayList<ReadFile>();
        for (var file : unread) {
            var workbookSourceModule = new XlsWorkbookSourceCodeModule(file.source());
            read.add(new ReadFile(file.path(), workbookSourceModule,
                    List.of(createWorksheetNodes(tablePartProcessor, workbookSourceModule))));
        }
        var mergedNodes = mergeTableParts(tablePartProcessor);
        for (var file : read) {
            var joined = mergedNodes.stream()
                    .filter(table -> table.getXlsSheetSourceCodeModule().getWorkbookSource() == file.workbook())
                    .toArray(TableSyntaxNode[]::new);
            var workbookNode = new WorkbookSyntaxNode(file.sheets().toArray(WorksheetSyntaxNode[]::new),
                    joined,
                    file.workbook());
            workbookNodes.add(workbookNode);
            MarkdownFolderModule.misplacedTables(file.path(), workbookNode).forEach(this::addError);
        }
    }

    /**
     * A file of a module folder as read, before the parts of its tables are joined.
     *
     * @param path     the path of the file in the folder
     * @param workbook the workbook the file is read as
     * @param sheets   the sheets of the file
     */
    private record ReadFile(String path, XlsWorkbookSourceCodeModule workbook, List<WorksheetSyntaxNode> sheets) {
    }

    /**
     * Joins the parts of every table written in parts. A joined table stands on the sheet of its first part.
     */
    private List<TableSyntaxNode> mergeTableParts(TablePartProcessor tablePartProcessor) {
        var mergedNodes = new ArrayList<TableSyntaxNode>();
        try {
            for (TablePart tablePart : tablePartProcessor.mergeAllNodes()) {
                mergedNodes.add(preprocessTable(tablePart.getTable(), tablePart.getSource(), tablePartProcessor));
            }
        } catch (OpenLCompilationException e) {
            messages.add(OpenLMessagesUtils.newErrorMessage(e));
        }
        messages.addAll(tablePartProcessor.getMessages());
        return mergedNodes;
    }

    private WorksheetSyntaxNode createWorksheetSyntaxNode(TablePartProcessor tablePartProcessor,
                                                          XlsSheetSourceCodeModule sheetSource,
                                                          IGridTable[] tables) {
        var tableNodes = new ArrayList<TableSyntaxNode>();

        for (IGridTable table : tables) {

            TableSyntaxNode tsn;

            try {
                tsn = preprocessTable(table, sheetSource, tablePartProcessor);
                tableNodes.add(tsn);
            } catch (OpenLCompilationException e) {
                messages.add(OpenLMessagesUtils.newErrorMessage(e));
            }
        }

        return new WorksheetSyntaxNode(tableNodes.toArray(TableSyntaxNode.EMPTY_ARRAY), sheetSource);
    }
}
