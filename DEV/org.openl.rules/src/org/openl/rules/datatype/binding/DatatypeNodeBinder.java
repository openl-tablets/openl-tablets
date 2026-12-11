/*
 * Created on Oct 3, 2003 Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.datatype.binding;

import static org.openl.util.TableNameChecker.NAME_ERROR_MESSAGE;

import java.util.Collection;
import java.util.Map;

import org.openl.OpenL;
import org.openl.binding.IMemberBoundNode;
import org.openl.binding.exception.DuplicatedTypeException;
import org.openl.domain.EnumDomain;
import org.openl.domain.IDomain;
import org.openl.engine.OpenLManager;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.OpenlToolAdaptor;
import org.openl.rules.binding.RuleRowHelper;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.binding.AXlsTableBinder;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.DatatypeMetaInfo;
import org.openl.rules.lang.xls.types.DatatypeOpenClass;
import org.openl.rules.table.ILogicalTable;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.exception.CompositeOpenlException;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.Tokenizer;
import org.openl.types.IOpenClass;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ArrayTool;
import org.openl.util.TableNameChecker;

/**
 * @author snshor
 */
public class DatatypeNodeBinder extends AXlsTableBinder {

    public static final int PARENT_TYPE_INDEX = 3;
    public static final int TYPE_INDEX = 1;

    private static final String HEADER_FORMATS = "Datatype table formats: 'Datatype <name>', "
            + "'Datatype <name> extends <parent>' or 'Datatype <name> <<type>>'.";

    /** Adds the type of the table to the module, and generates its class, as it binds it: not bound alone. */
    @Override
    public boolean bindsAlone() {
        return false;
    }

    @Override
    public IMemberBoundNode preBind(TableSyntaxNode tsn,
                                    OpenL openl,
                                    RulesModuleBindingContext bindingContext,
                                    XlsModuleOpenClass module) throws Exception {

        ILogicalTable table = tsn.getTable();
        IOpenSourceCodeModule tableSource = tsn.getHeader().getModule();

        IdentifierNode[] parsedHeader = Tokenizer.tokenize(tableSource, " \n\r");
        if (parsedHeader.length < 2) {
            throw SyntaxNodeExceptionUtils.createError(HEADER_FORMATS, null, null, tableSource);
        }

        String typeName = parsedHeader[TYPE_INDEX].getIdentifier();
        if (TableNameChecker.isInvalidJavaIdentifier(typeName)) {
            String message = NAME_ERROR_MESSAGE.formatted("Datatype table", typeName);
            bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(message, parsedHeader[TYPE_INDEX]));
        }
        IOpenClass openClass;
        try {
            bindingContext.pushErrors();
            bindingContext.pushMessages();
            openClass = bindingContext.findType(typeName);
        } finally {
            bindingContext.popErrors();
            bindingContext.popMessages();
        }
        String packageName = tsn.getTableProperties().getPropertyValueAsString("datatypePackage");
        // Additional condition that it is not loaded class from classloader
        if (openClass != null && !(openClass instanceof JavaOpenClass) && openClass.getPackageName()
                .equals(packageName)) {
            throw SyntaxNodeExceptionUtils.createError(DuplicatedTypeException.messageOf(typeName),
                    null,
                    parsedHeader[TYPE_INDEX]);
        }

        // Put sub table without header and properties section for business view.
        //
        putSubTableForBusinessView(tsn);

        // Check the datatype table that is alias data type.
        //
        if (parsedHeader.length == 3 && parsedHeader[2] != null && parsedHeader[2].getIdentifier()
                .startsWith("<") && parsedHeader[2].getIdentifier().endsWith(">")) {
            return bindAliasDatatype(tsn, openl, bindingContext, module, typeName, parsedHeader[2]);
        }
        if (parsedHeader.length != 2 && parsedHeader.length != 4 || parsedHeader.length == 4 && !parsedHeader[2]
                .getIdentifier()
                .equals("extends")) {

            throw SyntaxNodeExceptionUtils.createError(HEADER_FORMATS, null, null, tableSource);
        }

        DatatypeOpenClass tableType = new DatatypeOpenClass(typeName, packageName);
        tableType.setModule(module);

        if (!bindingContext.isExecutionMode()) {
            tableType.setTableSyntaxNode(tsn);
        }

        // set meta info with uri to the DatatypeOpenClass for indicating the source of the datatype table
        //
        tableType.setMetaInfo(new DatatypeMetaInfo(tableSource.getCode(), tsn.getUri()));

        // Add domain class definition to biding context as internal type.
        //
        bindingContext.addType(tableType);

        if (parsedHeader.length == 4) {
            return new DatatypeTableBoundNode(tsn, tableType, module, table, parsedHeader[PARENT_TYPE_INDEX]);
        }
        return new DatatypeTableBoundNode(tsn, tableType, module, table);
    }

    /**
     * Binds the datatype table that is alias data type: the header names the base type in angle brackets and the body
     * lists the domain values.
     */
    private IMemberBoundNode bindAliasDatatype(TableSyntaxNode tsn,
                                               OpenL openl,
                                               RulesModuleBindingContext bindingContext,
                                               XlsModuleOpenClass module,
                                               String typeName,
                                               IdentifierNode aliasTypeNode) throws SyntaxNodeException {
        ILogicalTable table = tsn.getTable();
        IOpenSourceCodeModule tableSource = tsn.getHeader().getModule();

        int beginIndex = 1;
        int endIndex = aliasTypeNode.getIdentifier().length() - 1;

        // Load data part of table (part where domain values are defined).
        //
        ILogicalTable dataPart = DatatypeHelper.getNormalizedDataPartTable(table, bindingContext);

        // Get type name.
        //
        String type = aliasTypeNode.getOriginalText().substring(beginIndex, endIndex).trim();
        if (type.isEmpty()) {
            throw SyntaxNodeExceptionUtils.createError(HEADER_FORMATS, aliasTypeNode);
        }

        // Domain values are loaded as elements of array. We create one
        // more type for it - array with appropriate type of elements.
        // Create appropriate OpenL class for type definition.
        //
        IOpenClass baseOpenClass;
        try {
            bindingContext.pushErrors();
            bindingContext.pushMessages();
            baseOpenClass = OpenLManager.makeType(bindingContext.getOpenL(), type, tableSource, bindingContext);
            // Prevent NPE if type is not found
            if (bindingContext.getErrors().length > 0) {
                if (bindingContext.getErrors().length == 1) {
                    // The type is parsed out of the header, so the error marks the type in it
                    throw SyntaxNodeExceptionUtils.createError(bindingContext.getErrors()[0].getMessage(),
                            null,
                            aliasTypeNode);
                }
                throw new CompositeOpenlException("Binding Errors:",
                        bindingContext.getErrors(),
                        bindingContext.getMessages());
            }
        } finally {
            bindingContext.popErrors();
            bindingContext.popMessages();
        }

        if (baseOpenClass.isArray()) {
            String message = "Alias data type cannot be array: %s.".formatted(type);
            throw SyntaxNodeExceptionUtils.createError(message, null, aliasTypeNode);
        }
        var baseClass = baseOpenClass.getInstanceClass();
        if (baseClass != null && isCollection(baseClass)) {
            String message = "Alias data type cannot be a collection: %s.".formatted(type);
            throw SyntaxNodeExceptionUtils.createError(message, null, aliasTypeNode);
        }

        // Create appropriate domain object.
        //
        Object[] res = {};
        if (dataPart != null) {
            IOpenClass arrayOpenClass = baseOpenClass.getArrayType(1);

            OpenlToolAdaptor openlAdaptor = new OpenlToolAdaptor(openl, bindingContext, tsn);

            Object values = RuleRowHelper.loadParam(dataPart, arrayOpenClass, openlAdaptor, true);

            if (values != null) {
                res = ArrayTool.toArray(values);
            }
        }

        IDomain<?> domain = new EnumDomain<>(res);

        // Create domain class definition which will be used by OpenL engine at runtime.
        //
        DomainOpenClass tableType = new DomainOpenClass(typeName,
                baseOpenClass,
                domain,
                module,
                new DatatypeMetaInfo(tableSource.getCode(), tsn.getUri()));

        // Add domain class definition to biding context as internal type.
        //
        bindingContext.addType(tableType);

        // Return bound node.
        //
        return new AliasDatatypeBoundNode(tsn, tableType, module);
    }

    private static void putSubTableForBusinessView(TableSyntaxNode tsn) {
        tsn.getSubTables().put(IXlsTableNames.VIEW_BUSINESS, tsn.getTableBody());
    }

    private static boolean isCollection(Class<?> type) {
        return Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type);
    }
}
