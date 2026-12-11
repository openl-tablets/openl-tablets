/*
 * Created on Oct 3, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.data;

import static org.openl.util.TableNameChecker.NAME_ERROR_MESSAGE;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.IMemberBoundNode;
import org.openl.engine.OpenLManager;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessagesUtils;
import org.openl.message.OpenLWarnMessage;
import org.openl.rules.OpenlToolAdaptor;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.binding.ATableBoundNode;
import org.openl.rules.lang.xls.binding.AXlsTableBinder;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.meta.DataTableMetaInfoReader;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.LogicalTableHelper;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.testmethod.TestMethodHelper;
import org.openl.rules.testmethod.TestMethodOpenClass;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.Tokenizer;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.util.MessageUtils;
import org.openl.util.TableNameChecker;
import org.openl.util.text.TextInterval;

/**
 * @author snshor
 */
@Slf4j
public class DataNodeBinder extends AXlsTableBinder {

    // indexes of names in header
    public static final int TYPE_INDEX = 1;
    private static final int TABLE_NAME_INDEX = 2;

    protected ATableBoundNode makeNode(TableSyntaxNode tsn,
                                       XlsModuleOpenClass module,
                                       RulesModuleBindingContext bindingContext) {
        var boundNode = new DataTableBoundNode(tsn, module);

        if (!bindingContext.isExecutionMode()) {
            tsn.setMetaInfoReader(new DataTableMetaInfoReader(boundNode));
        }

        return boundNode;
    }

    protected ILogicalTable getTableBody(TableSyntaxNode tsn) {
        return DataTableBindHelper.getTableBody(tsn);
    }

    @Override
    public IMemberBoundNode preBind(TableSyntaxNode tableSyntaxNode,
                                    OpenL openl,
                                    RulesModuleBindingContext bindingContext,
                                    XlsModuleOpenClass module) throws Exception {

        var dataNode = (DataTableBoundNode) makeNode(tableSyntaxNode, module, bindingContext);
        var table = tableSyntaxNode.getTable();

        var source = new GridCellSourceCodeModule(table.getSource(), bindingContext);

        IdentifierNode[] parsedHeader = parseHeader(source);

        var typeName = parsedHeader[TYPE_INDEX].getOriginalText();
        var tableName = parsedHeader[TABLE_NAME_INDEX].getText();
        if (TableNameChecker.isInvalidJavaIdentifier(tableName)) {
            var message = NAME_ERROR_MESSAGE.formatted("Data table", tableName);
            bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(message, parsedHeader[TABLE_NAME_INDEX]));
        }
        IOpenClass tableType;
        List<SyntaxNodeException> typeErrors;
        bindingContext.pushErrors();
        try {
            tableType = OpenLManager.makeType(bindingContext.getOpenL(), typeName, source, bindingContext);
        } finally {
            typeErrors = bindingContext.popErrors();
        }

        // Check that table type loaded properly. A type that is not found is reported once, by its own error.
        //
        if (tableType.getInstanceClass() == null) {
            if (!typeErrors.isEmpty()) {
                throw typeErrors.getFirst();
            }
            String message = MessageUtils.getTypeDefinedErrorMessage(typeName);
            throw SyntaxNodeExceptionUtils.createError(message, parsedHeader[TYPE_INDEX]);
        }
        typeErrors.forEach(bindingContext::addError);

        var dataTable = makeTable(tableSyntaxNode, tableName, tableType, bindingContext, openl, true);
        dataNode.setTable(dataTable);

        return dataNode;
    }

    /**
     * Parses table header. Consider that second token is the name of the table. <br>
     * <b>e.g.: Properties [tableName].</b>
     *
     * @param tsn <code>{@link TableSyntaxNode}</code>
     * @return identifier node with name if exists.
     */
    protected static IdentifierNode parseTableName(TableSyntaxNode tsn) throws OpenLCompilationException {
        var src = tsn.getHeader().getModule();
        IdentifierNode[] parsedHeader = Tokenizer.tokenize(src, " \n\r");
        return parsedHeader.length > 1 ? parsedHeader[1] : null;
    }

    private static IdentifierNode[] parseHeader(GridCellSourceCodeModule source) throws OpenLCompilationException {
        IdentifierNode[] parsedHeader = Tokenizer.tokenize(source, " \n\r");

        if (parsedHeader.length < 3) {
            throw SyntaxNodeExceptionUtils.createError("Data table format: Data <typename> <tablename>", source);
        }

        parsedHeader = mergeArraySymbols(parsedHeader);

        if (parsedHeader.length > 3) {
            throw SyntaxNodeExceptionUtils.createError("Data table format: Data <typename> <tablename>", source);
        }
        return parsedHeader;
    }

    public static void declareTables(TableSyntaxNode[] tableSyntaxNodes, RulesModuleBindingContext bindingContext) {
        bindingContext.pushErrors();
        bindingContext.pushMessages();
        try {
            for (TableSyntaxNode tableSyntaxNode : tableSyntaxNodes) {
                if (XlsNodeTypes.XLS_DATA == tableSyntaxNode.getNodeType()) {
                    declareTable(tableSyntaxNode, bindingContext);
                }
            }
        } finally {
            bindingContext.popMessages();
            bindingContext.popErrors();
        }
    }

    private static void declareTable(TableSyntaxNode tableSyntaxNode, RulesModuleBindingContext bindingContext) {
        try {
            var source = new GridCellSourceCodeModule(tableSyntaxNode.getTable().getSource(), bindingContext);
            var parsedHeader = parseHeader(source);
            var tableType = OpenLManager
                    .makeType(bindingContext.getOpenL(), parsedHeader[TYPE_INDEX].getOriginalText(), source, bindingContext);
            if (tableType.getInstanceClass() != null) {
                var tableName = parsedHeader[TABLE_NAME_INDEX].getText();
                var table = bindingContext.getDataBase().registerTable(tableName, tableSyntaxNode);
                var module = bindingContext.getModule();
                module.addField(new DataOpenField(tableName, tableType, table, module));
            }
        } catch (Exception | LinkageError e) {
            log.debug("The Data table {} is not declared before the tables are bound.", tableSyntaxNode.getUri(), e);
        }
    }

    private static IdentifierNode[] mergeArraySymbols(IdentifierNode[] parsedHeader) {
        var parsedHeader1 = new ArrayList<IdentifierNode>();
        parsedHeader1.add(parsedHeader[0]);
        var i = 2;
        var sb = new StringBuilder();
        while (i < parsedHeader.length - 1) {
            if ("[]".equals(parsedHeader[i].getIdentifier()) || "]".equals(parsedHeader[i].getIdentifier()) || "["
                    .equals(parsedHeader[i].getIdentifier())) {
                sb.append(parsedHeader[i].getIdentifier());
            } else {
                break;
            }
            i++;
        }
        parsedHeader1.add(new IdentifierNode(parsedHeader[1].getType(),
                new TextInterval(parsedHeader[1].getLocation().getStart(), parsedHeader[i - 1].getLocation().getEnd()),
                parsedHeader[1].getOriginalText() + sb,
                parsedHeader[1].getModule()));
        parsedHeader1.addAll(Arrays.asList(parsedHeader).subList(i, parsedHeader.length));
        return parsedHeader1.toArray(new IdentifierNode[]{});
    }

    /** The kind of a table filled as data, as its header names it. */
    private static String kindOf(TableSyntaxNode tableSyntaxNode) {
        return switch (tableSyntaxNode.getNodeType()) {
            case XLS_TEST_METHOD -> IXlsTableNames.TEST_TABLE;
            case XLS_RUN_METHOD -> IXlsTableNames.RUN_TABLE;
            case XLS_PROPERTIES -> IXlsTableNames.PROPERTY_TABLE;
            case null, default -> IXlsTableNames.DATA_TABLE;
        };
    }

    /**
     * Populate the <code>ITable</code> with data from <code>ILogicalTable</code>.
     *
     * @param tableToProcess    Table to be processed.
     * @param tableBody         Body of the table (without header and properties sections). Its like a source to process
     *                          <code>ITable</code> with data.
     * @param tableName         Name of the outcome table.
     * @param tableType         Type of the data in table.
     * @param bindingContext    OpenL context.
     * @param openl             OpenL instance.
     * @param hasColumnTitleRow Flag representing if tableBody has title row for columns.
     */
    public void processTable(ITable tableToProcess,
                             @Nullable ILogicalTable tableBody,
                             String tableName,
                             IOpenClass tableType,
                             RulesModuleBindingContext bindingContext,
                             OpenL openl,
                             boolean hasColumnTitleRow) throws OpenLCompilationException {

        if (tableBody == null) {
            var tableSyntaxNode = tableToProcess.getTableSyntaxNode();
            var message = "There is no body in '%s' table.".formatted(kindOf(tableSyntaxNode));
            throw SyntaxNodeExceptionUtils.createError(message, tableSyntaxNode);
        }
        ILogicalTable horizDataTableBody = DataTableBindHelper.getHorizontalTable(tableBody, tableType);
        if (horizDataTableBody.getHeight() > 1) {
            ILogicalTable descriptorRows = DataTableBindHelper.getDescriptorRows(horizDataTableBody);
            ILogicalTable dataWithTitleRows = DataTableBindHelper.getHorizontalDataWithTitle(horizDataTableBody);

            dataWithTitleRows = LogicalTableHelper.logicalTable(dataWithTitleRows.getSource(), descriptorRows);

            var descriptors = DataTableBindHelper.makeDescriptors(bindingContext,
                    tableToProcess,
                    tableType,
                    openl,
                    descriptorRows,
                    dataWithTitleRows,
                    DataTableBindHelper.hasForeignKeysRow(horizDataTableBody),
                    hasColumnTitleRow,
                    isConstructorFieldsSupported());

            if (tableType instanceof TestMethodOpenClass) {
                validateTestTableDescriptors(descriptors, tableToProcess, bindingContext);
            }

            var dataModel = new OpenlBasedDataTableModel(tableName,
                    tableType,
                    openl,
                    descriptors,
                    hasColumnTitleRow);

            var ota = new OpenlToolAdaptor(openl, bindingContext, tableToProcess.getTableSyntaxNode());

            bindingContext.getDataBase().preLoadTable(tableToProcess, dataModel, dataWithTitleRows, ota);
        } else {
            var message = "Invalid table structure: data table body should contain key and value columns.";
            throw SyntaxNodeExceptionUtils.createError(message, tableToProcess.getTableSyntaxNode());
        }
    }

    private static void validateTestTableDescriptors(ColumnDescriptor[] descriptors,
                                                     ITable tableToProcess,
                                                     IBindingContext bindingContext) throws SyntaxNodeException {
        var runtimeContextProps = new HashSet<String>();
        var testRuntimeContextProps = new HashSet<String>();
        var duplicatedRuntimeContextProps = new HashMap<String, String>();
        var resColDefined = false;
        for (ColumnDescriptor descriptor : descriptors) {
            if (descriptor != null) {
                if (descriptor.getFieldChainTokens()[0].getIdentifier()
                        .startsWith(TestMethodHelper.EXPECTED_RESULT_NAME)) {
                    resColDefined = true;
                }
                var field = descriptor.getField();
                if (field instanceof FieldChain chain) {
                    collectContextProperty(chain.getFields(),
                            runtimeContextProps,
                            testRuntimeContextProps,
                            duplicatedRuntimeContextProps,
                            tableToProcess);
                }
            }
        }
        for (var entry : duplicatedRuntimeContextProps.entrySet()) {
            var prop = entry.getKey();
            bindingContext.addMessage(new OpenLWarnMessage(
                    "Multiple fields refer to the same context property '%s'. '%s.%s' will be applied.".formatted(
                            prop,
                            entry.getValue(),
                            prop),
                    tableToProcess.getTableSyntaxNode()));
        }
        if (!resColDefined && XlsNodeTypes.XLS_TEST_METHOD == tableToProcess.getXlsNodeType()) {
            bindingContext.addMessage(
                    new OpenLWarnMessage("'%s' column is missing.".formatted(TestMethodHelper.EXPECTED_RESULT_NAME),
                            tableToProcess.getTableSyntaxNode()));
        }
    }

    /**
     * Registers the context property set by a field chain, or by the context parameter of a test.
     *
     * @throws SyntaxNodeException when the context parameter of a test sets the property already
     */
    private static void collectContextProperty(IOpenField[] fields,
                                               Set<String> runtimeContextProps,
                                               Set<String> testRuntimeContextProps,
                                               Map<String, String> duplicatedRuntimeContextProps,
                                               ITable tableToProcess) throws SyntaxNodeException {
        // for fields with a context property, the length must be 2
        if (fields.length != 2) {
            return;
        }
        if (fields[1].isContextProperty()) {
            var contextProperty = fields[1].getContextProperty();
            if (runtimeContextProps.contains(contextProperty)) {
                duplicatedRuntimeContextProps.put(contextProperty, fields[0].getName());
            }
            if (testRuntimeContextProps.contains(contextProperty)) {
                throw SyntaxNodeExceptionUtils.createError(
                        "'%s' is redundant since this field is already defined in '%s' parameter.".formatted(
                                TestMethodHelper.CONTEXT_NAME + "." + contextProperty,
                                fields[0].getName()),
                        tableToProcess.getTableSyntaxNode());
            }
            runtimeContextProps.add(contextProperty);
        } else if (TestMethodHelper.CONTEXT_NAME.equals(fields[0].getName())) {
            testRuntimeContextProps.add(fields[1].getName());
        }
    }

    /**
     * Whether a column of the table can set a field through a constructor.
     */
    protected boolean isConstructorFieldsSupported() {
        return true;
    }

    /**
     * Adds sub table for displaying on business view.
     *
     * @param tableSyntaxNode <code>TableSyntaxNode</code> representing table.
     * @param tableType       Type of the data in table.
     */
    public static void putSubTableForBusinessView(TableSyntaxNode tableSyntaxNode, IOpenClass tableType) {

        ILogicalTable tableBody = DataTableBindHelper.getTableBody(tableSyntaxNode);
        ILogicalTable dataWithTitle = DataTableBindHelper.getSubTableForBusinessView(tableBody, tableType);

        tableSyntaxNode.getSubTables().put(IXlsTableNames.VIEW_BUSINESS, dataWithTitle);
    }

    /**
     * Default method. It is called during processing OpenL module. If you call this method, you want to process table
     * with cell title row set to <code>TRUE</code>. calls
     * {@link #processTable(ITable, ILogicalTable, String, IOpenClass, RulesModuleBindingContext, OpenL, boolean)}
     * to populate <code>ITable</code> with data. Also adds to <code>TableSyntaxNode</code> sub table for displaying on
     * business view.
     *
     * @param tableSyntaxNode <code>TableSyntaxNode</code> to be processed.
     * @param tableName       Name of the outcome table.
     * @param tableType       Type of the data in table.
     * @param bindingContext  OpenL context.
     * @param openl           OpenL instance.
     */
    protected ITable makeTable(TableSyntaxNode tableSyntaxNode,
                               String tableName,
                               IOpenClass tableType,
                               RulesModuleBindingContext bindingContext,
                               OpenL openl,
                               boolean useRegistered) throws OpenLCompilationException {

        ITable resultTable;
        if (useRegistered) {
            resultTable = bindingContext.getDataBase().registerTable(tableName, tableSyntaxNode);
        } else {
            resultTable = bindingContext.getDataBase().registerNewTable(tableName, tableSyntaxNode);
        }
        ILogicalTable tableBody = DataTableBindHelper.getTableBody(tableSyntaxNode);

        processTable(resultTable, tableBody, tableName, tableType, bindingContext, openl, true);
        putSubTableForBusinessView(tableSyntaxNode, tableType);

        return resultTable;
    }

}
