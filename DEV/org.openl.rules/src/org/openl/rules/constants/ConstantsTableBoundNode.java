package org.openl.rules.constants;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import lombok.Getter;

import org.openl.OpenL;
import org.openl.base.INamedThing;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundNode;
import org.openl.binding.IMemberBoundNode;
import org.openl.binding.impl.BindHelper;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.engine.OpenLManager;
import org.openl.gen.writers.DefaultValue;
import org.openl.rules.binding.RuleRowHelper;
import org.openl.rules.convertor.String2DataConvertorFactory;
import org.openl.rules.datatype.binding.DatatypeHelper;
import org.openl.rules.datatype.binding.DatatypeTableBoundNode;
import org.openl.rules.lang.xls.IXlsTableNames;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.meta.ConstantsTableMetaInfoReader;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.source.impl.SubTextSourceCodeModule;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.FieldMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.CompositeMethod;
import org.openl.types.impl.MethodSignature;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.util.ParserUtils;
import org.openl.util.StringUtils;
import org.openl.util.TableNameChecker;

public class ConstantsTableBoundNode implements IMemberBoundNode {

    @Getter
    private final TableSyntaxNode tableSyntaxNode;
    private final ModuleOpenClass moduleOpenClass;
    private final ILogicalTable table;
    @Getter
    private ILogicalTable normalizedData;
    private final OpenL openl;
    @Getter
    private Collection<ConstantOpenField> constantOpenFields = new ArrayList<>();
    /**
     * The formulas the values of the constants are computed with, as compiled, for the checks of OpenL Studio of what
     * they read. None is kept in the execution mode.
     */
    @Getter
    private final List<CompositeMethod> formulas = new ArrayList<>();

    ConstantsTableBoundNode(TableSyntaxNode syntaxNode,
                            XlsModuleOpenClass moduleOpenClass,
                            ILogicalTable table,
                            OpenL openl) {
        this.tableSyntaxNode = syntaxNode;
        this.moduleOpenClass = moduleOpenClass;
        this.table = table;
        this.openl = openl;
    }

    @Override
    public void addTo(ModuleOpenClass openClass) {
        // The constants are registered while the table is bound.
    }

    private void processRow(ILogicalTable row, IBindingContext cxt) {

        var rowSrc = new GridCellSourceCodeModule(row.getSource(), cxt);

        if (ParserUtils.isBlankOrCommented(rowSrc.getCode())) {
            return;
        }
        if (row.getWidth() < 2) {
            var errorMessage = "Bad table structure: expected {header} / {type | name}.";
            BindHelper.processError(errorMessage, rowSrc, cxt);
            return;
        }

        GridCellSourceCodeModule typeCellSource = DatatypeTableBoundNode.getCellSource(row, cxt, 0);
        var typeName = typeCellSource.getCode();
        IOpenClass constantType = OpenLManager.makeType(cxt.getOpenL(), typeName, typeCellSource, cxt);

        GridCellSourceCodeModule nameCellSource = DatatypeTableBoundNode.getCellSource(row, cxt, 1);
        var constantName = nameCellSource.getCode();
        if (TableNameChecker.isInvalidJavaIdentifier(constantName)) {
            var errorMessage = "Bad constant name: '%s'.".formatted(constantName);
            BindHelper.processError(errorMessage, nameCellSource, cxt);
            return;
        }

        String value = null;
        Object objectValue = null;
        if (row.getWidth() > 2) {
            GridCellSourceCodeModule defaultValueSrc = DatatypeTableBoundNode.getCellSource(row, cxt, 2);
            value = defaultValueSrc.getCode();
            if (ParserUtils.isCommented(value) || StringUtils.isBlank(value)) {
                value = null;
            }

            objectValue = parseValue(row, cxt, constantType, constantName, value, defaultValueSrc);
        }

        try {
            var fieldMetaInfo = new FieldMetaInfo(constantType.getName(),
                    constantName,
                    tableSyntaxNode,
                    tableSyntaxNode.getUri());

            var constantField = new ConstantOpenField(constantName,
                    objectValue,
                    value,
                    constantType,
                    moduleOpenClass,
                    fieldMetaInfo);

            moduleOpenClass.addField(constantField);

            constantOpenFields.add(constantField);
        } catch (Exception t) {
            BindHelper.processError(t, nameCellSource, cxt);
        }
    }

    /**
     * Parses the value of the constant: a default instance, the result of a formula or the cell value.
     *
     * @return the value, or {@code null} for an empty cell and for a value that cannot be parsed
     */
    private Object parseValue(ILogicalTable row,
                              IBindingContext cxt,
                              IOpenClass constantType,
                              String constantName,
                              String value,
                              GridCellSourceCodeModule defaultValueSrc) {
        Object objectValue = null;
        if (constantType == NullOpenClass.the) {
            // the type is not found, which is already reported
            return null;
        } else if (DefaultValue.DEFAULT.equals(value)) {
            objectValue = constantType.newInstance(openl.getVm().getRuntimeEnv());
        } else if (RuleRowHelper.isFormula(value)) {
            objectValue = evaluateFormula(cxt, constantType, constantName, defaultValueSrc);
        } else if (String.class == constantType.getInstanceClass() || value == null) {
            objectValue = value;
        } else {
            try {
                objectValue = RuleRowHelper.loadNativeValue(row.getColumn(2).getCell(0, 0), constantType);
                if (objectValue == null) {
                    objectValue = String2DataConvertorFactory.parse(constantType.getInstanceClass(), value, cxt);
                }
            } catch (RuntimeException e) {
                var message = "Cannot parse cell value '%s'. Expected value of type '%s'.".formatted(value,
                        constantType.getDisplayName(INamedThing.SHORT));
                BindHelper.processError(message, e, defaultValueSrc, cxt);
            }
        }
        return objectValue;
    }

    /**
     * Compiles the formula of the cell and returns its result.
     *
     * @return the result, or {@code null} when the formula has errors
     */
    private Object evaluateFormula(IBindingContext cxt,
                                   IOpenClass constantType,
                                   String constantName,
                                   GridCellSourceCodeModule defaultValueSrc) {
        var source = new SubTextSourceCodeModule(defaultValueSrc, 1);
        var methodHeader = new OpenMethodHeader(constantName,
                constantType,
                new MethodSignature(),
                null);
        try {
            boolean noErrors;
            CompositeMethod compositeMethod;
            cxt.pushErrors();
            try {
                compositeMethod = OpenLManager.makeMethod(openl, source, methodHeader, cxt);
            } finally {

                List<SyntaxNodeException> syntaxNodeExceptions = cxt.popErrors();
                noErrors = syntaxNodeExceptions.isEmpty();
                syntaxNodeExceptions.forEach(cxt::addError);
            }
            if (noErrors) {
                if (!cxt.isExecutionMode()) {
                    formulas.add(compositeMethod);
                }
                return compositeMethod.invoke(null, IBoundNode.EMPTY_RESULT, openl.getVm().getRuntimeEnv());
            }
        } catch (Exception ex) {
            BindHelper.processError(ex, defaultValueSrc, cxt);
        }
        return null;
    }

    private void addConstants(final IBindingContext bindingContext) {
        final ILogicalTable dataTable = DatatypeHelper.getNormalizedDataPartTable(table, bindingContext);
        normalizedData = dataTable;

        var tableHeight = 0;
        if (dataTable != null) {
            tableHeight = dataTable.getHeight();
        }

        for (var i = 0; i < tableHeight; i++) {
            processRow(dataTable.getRow(i), bindingContext);
        }
    }

    @Override
    public void finalizeBind(IBindingContext bindingContext) {
        if (!bindingContext.isExecutionMode()) {
            getTableSyntaxNode().setMetaInfoReader(new ConstantsTableMetaInfoReader(this));
        }

        addConstants(bindingContext);

        var tableBody = getTableSyntaxNode().getTableBody();
        getTableSyntaxNode().getSubTables().put(IXlsTableNames.VIEW_BUSINESS, tableBody);
    }

    @Override
    public void removeDebugInformation(IBindingContext bindingContext) {
        if (bindingContext.isExecutionMode()) {
            for (ConstantOpenField constantOpenField : constantOpenFields) {
                constantOpenField.setMemberMetaInfo(null);
            }
            constantOpenFields = null;
        }
    }
}
