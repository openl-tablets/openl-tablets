/*
  Created Jan 2, 2007
 */
package org.openl.rules.testmethod;

import static org.openl.util.TableNameChecker.NAME_ERROR_MESSAGE;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import org.openl.OpenL;
import org.openl.base.INamedThing;
import org.openl.binding.IBindingContext;
import org.openl.binding.IMemberBoundNode;
import org.openl.binding.MethodUtil;
import org.openl.binding.exception.AmbiguousMethodException;
import org.openl.exception.OpenLCompilationException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.data.DataNodeBinder;
import org.openl.rules.data.ITable;
import org.openl.rules.lang.xls.binding.ATableBoundNode;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.meta.DataTableMetaInfoReader;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.ISyntaxConstants;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.Tokenizer;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.IOpenMethodHeader;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.MessageUtils;
import org.openl.util.TableNameChecker;

/**
 * @author snshor
 */
public class TestMethodNodeBinder extends DataNodeBinder {

    // indexes of names in header
    private static final int TESTED_METHOD_INDEX = 1;
    private static final int TABLE_NAME_INDEX = 2;
    private static final AtomicInteger counter = new AtomicInteger();

    @Override
    protected ATableBoundNode makeNode(TableSyntaxNode tableSyntaxNode,
                                       XlsModuleOpenClass module,
                                       RulesModuleBindingContext bindingContext) {
        TestMethodBoundNode boundNode = new TestMethodBoundNode(tableSyntaxNode, module);

        if (!bindingContext.isExecutionMode()) {
            tableSyntaxNode.setMetaInfoReader(new DataTableMetaInfoReader(boundNode));
        }

        return boundNode;
    }

    private static final class TestedMethodBindingDetails {
        TestMethodBoundNode testMethodBoundNode;
        IOpenMethod testedMethod;
        TestMethodOpenClass testMethodOpenClass;
        ITable dataTable;
        Collection<OpenLMessage> messages;
        List<SyntaxNodeException> errors;
    }

    /**
     * Selects the binding of a tested method: the first binding without errors, or else the first binding with the
     * fewest errors. The bindings without errors are collected when there are several of them, and so are the
     * bindings that tie on the fewest errors: none of them is a better guess than another.
     */
    private static final class TestedMethodBindingSelection {
        TestedMethodBindingDetails best;
        boolean hasNoErrorBinding;
        List<TestedMethodBindingDetails> noErrorsCases;
        final List<TestedMethodBindingDetails> fewestErrorsCases = new ArrayList<>();

        void add(TestedMethodBindingDetails current) {
            if (!current.errors.isEmpty() && (best == null || best.errors.size() > current.errors.size())) {
                best = current;
                fewestErrorsCases.clear();
                fewestErrorsCases.add(current);
            } else if (!current.errors.isEmpty() && best.errors.size() == current.errors.size()) {
                fewestErrorsCases.add(current);
            } else if (current.errors.isEmpty()) {
                if (!hasNoErrorBinding) {
                    hasNoErrorBinding = true;
                    best = current;
                } else {
                    if (noErrorsCases == null) {
                        noErrorsCases = new ArrayList<>();
                        noErrorsCases.add(best);
                    }
                    noErrorsCases.add(current);
                }
            }
        }
    }

    @Override
    public IMemberBoundNode preBind(TableSyntaxNode tableSyntaxNode,
                                    OpenL openl,
                                    RulesModuleBindingContext bindingContext,
                                    XlsModuleOpenClass module) throws Exception {
        if (bindingContext.isExecutionMode()) {
            return null;// skipped in execution mode
        }

        ILogicalTable table = tableSyntaxNode.getTable();

        IOpenSourceCodeModule source = new GridCellSourceCodeModule(table.getSource(), bindingContext);

        IdentifierNode[] parsedHeader = Tokenizer.headerTokens(source);

        if (parsedHeader.length < 2) {
            throw SyntaxNodeExceptionUtils.createError("Test table format: Test <methodname> <testname>", source);
        }

        var tested = findTested(parsedHeader[TESTED_METHOD_INDEX], module, bindingContext);
        String methodName = tested.methodName();
        IOpenClass moduleToSearch = tested.module();
        String tableName = testTableName(parsedHeader, methodName, bindingContext);

        IOpenMethodHeader header = new OpenMethodHeader(tableName,
                JavaOpenClass.getOpenClass(TestUnitsResults.class),
                IMethodSignature.VOID,
                module);

        var selection = new TestedMethodBindingSelection();
        for (IOpenMethod testedMethod : moduleToSearch.getMethods()) {
            if (!methodName.equals(testedMethod.getName())) {
                continue;
            }
            TestedMethodBindingDetails current = new TestedMethodBindingDetails();
            current.testedMethod = testedMethod;
            current.testMethodBoundNode = (TestMethodBoundNode) makeNode(tableSyntaxNode, module, bindingContext);
            TestSuiteMethod testSuite = new TestSuiteMethod(testedMethod, header, current.testMethodBoundNode);
            current.testMethodBoundNode.setTestSuite(testSuite);
            current.testMethodOpenClass = new TestMethodOpenClass(tableName, testedMethod, module.getPropertyModel());

            // Check that table type loaded properly.
            //
            if (current.testMethodOpenClass.getInstanceClass() == null) {
                String message = "Table '%s' is defined with errors.".formatted(methodName);
                throw SyntaxNodeExceptionUtils.createError(message, parsedHeader[TESTED_METHOD_INDEX]);
            }
            makeDataTable(current, tableSyntaxNode, tableName, bindingContext, openl);
            current.testMethodBoundNode.setTable(current.dataTable);

            selection.add(current);
        }

        var best = selection.best;
        var noErrorsCases = selection.noErrorsCases;
        if (noErrorsCases != null && noErrorsCases.size() > 1) {
            var candidates = withoutExpectedElements(noErrorsCases);
            best = candidates.size() == 1 ? candidates.getFirst() : findExactMatch(methodName, candidates);
        }

        if (best != null) {
            best.testMethodBoundNode.setTable(best.dataTable);
            DataNodeBinder.putSubTableForBusinessView(tableSyntaxNode, best.testMethodOpenClass);
            best.messages.forEach(bindingContext::addMessage);
            if (best.errors.isEmpty()) {
                return best.testMethodBoundNode;
            }
            // The methods come in no fixed order, so the errors are reported in the order of the signatures.
            selection.fewestErrorsCases.stream()
                    .sorted(Comparator.comparing(
                            details -> MethodUtil.printSignature(details.testedMethod, INamedThing.REGULAR)))
                    .forEach(details -> details.errors.forEach(bindingContext::addError));
            return best.testMethodBoundNode;
        }

        String message = MessageUtils.getTableNotFoundErrorMessage(methodName);
        throw SyntaxNodeExceptionUtils.createError(message, parsedHeader[TESTED_METHOD_INDEX]);
    }

    /**
     * The module a test looks for the tested method in, and the name of the method.
     */
    private record Tested(IOpenClass module, String methodName) {
    }

    /**
     * Finds the module and the name of the tested method. A name such as {@code `Module`.method} looks for the method
     * in the given module. A name in back quotes, such as a keyword of BEX like {@code `and`}, names the table without
     * them.
     */
    private static Tested findTested(IdentifierNode testedNode,
                                     XlsModuleOpenClass module,
                                     RulesModuleBindingContext bindingContext) throws SyntaxNodeException {
        String methodName = testedNode.getOriginalText();
        IOpenClass moduleToSearch = module;
        int d = methodName.indexOf('.');
        if (d < methodName.length() - 1 && d > 1 && methodName.charAt(0) == '`' && methodName.charAt(d - 1) == '`') {
            String moduleName = methodName.substring(1, d - 1);
            methodName = methodName.substring(d + 1);
            IOpenField moduleField = bindingContext.findVar(ISyntaxConstants.THIS_NAMESPACE, moduleName, true);
            if (moduleField == null) {
                throw SyntaxNodeExceptionUtils.createError(
                        MessageUtils.getTableNotFoundErrorMessage(testedNode.getOriginalText()),
                        testedNode);
            }
            moduleToSearch = moduleField.getType();
        }
        if (methodName.length() > 2 && methodName.startsWith("`") && methodName.endsWith("`")) {
            methodName = methodName.substring(1, methodName.length() - 1);
        }
        return new Tested(moduleToSearch, methodName);
    }

    /**
     * The name of the test table: the one its header gives, or else one made of the name of the tested method.
     */
    private String testTableName(IdentifierNode[] parsedHeader,
                                 String methodName,
                                 RulesModuleBindingContext bindingContext) {
        if (parsedHeader.length == 2) {
            // validate methodName because the second part is always autogenerated and user doesn't see it on UI
            validateTableName(methodName, parsedHeader[TESTED_METHOD_INDEX], bindingContext);
            // $Test$0 or $Run$0
            return methodName + "$" + parsedHeader[0].getIdentifier() + "$" + counter.getAndIncrement();
        }
        String tableName = parsedHeader[TABLE_NAME_INDEX].getIdentifier();
        validateTableName(tableName, parsedHeader[TABLE_NAME_INDEX], bindingContext);
        return tableName;
    }

    /**
     * Makes the data table of the test for the tested method, and keeps the errors and the messages of it apart from
     * the binding context.
     */
    private void makeDataTable(TestedMethodBindingDetails current,
                               TableSyntaxNode tableSyntaxNode,
                               String tableName,
                               RulesModuleBindingContext bindingContext,
                               OpenL openl) throws OpenLCompilationException {
        bindingContext.pushErrors();
        bindingContext.pushMessages();
        try {
            current.dataTable = makeTable(tableSyntaxNode,
                    tableName,
                    current.testMethodOpenClass,
                    bindingContext,
                    openl,
                    false);
        } finally {
            current.errors = bindingContext.popErrors();
            if (current.errors == null) {
                current.errors = List.of();
            }
            current.messages = bindingContext.popMessages();
            if (current.messages == null) {
                current.messages = List.of();
            }
        }
    }

    /**
     * Leaves out the bindings that read a column such as {@code _res_.name} from each element of an array, when
     * another tested method returns an object with that field: the name of the column means that object first.
     */
    private static List<TestedMethodBindingDetails> withoutExpectedElements(
            List<TestedMethodBindingDetails> noErrorsCases) {
        var ofObjects = noErrorsCases.stream()
                .filter(details -> Arrays.stream(details.dataTable.getDataModel().getDescriptors())
                        .noneMatch(column -> column != null && column.isExpectedElements()))
                .toList();
        return ofObjects.isEmpty() ? noErrorsCases : ofObjects;
    }

    /**
     * Selects the only binding whose tested method has a column in the test table for each of its parameters.
     *
     * @throws AmbiguousMethodException when there is no such binding, or there are several of them
     */
    private static TestedMethodBindingDetails findExactMatch(String methodName,
                                                             List<TestedMethodBindingDetails> noErrorsCases) {
        List<TestedMethodBindingDetails> exactMatches = new ArrayList<>();
        for (TestedMethodBindingDetails noErrorCase : noErrorsCases) {
            int c = countParametersWithColumns(noErrorCase);
            if (c == noErrorCase.testedMethod.getSignature().getNumberOfParameters()) {
                exactMatches.add(noErrorCase);
            }
        }
        if (exactMatches.isEmpty()) {
            throw new AmbiguousMethodException(methodName,
                    noErrorsCases.stream().map(e -> e.testedMethod).toList());
        }
        if (exactMatches.size() > 1) {
            throw new AmbiguousMethodException(methodName,
                    exactMatches.stream().map(e -> e.testedMethod).toList());
        }
        return exactMatches.getFirst();
    }

    private static int countParametersWithColumns(TestedMethodBindingDetails noErrorCase) {
        int c = 0;
        for (int i = 0; i < noErrorCase.testedMethod.getSignature().getNumberOfParameters(); i++) {
            String parameterName = noErrorCase.testedMethod.getSignature().getParameterName(i);
            for (int j = 0; j < noErrorCase.dataTable.getNumberOfColumns(); j++) {
                String columnFieldName = noErrorCase.dataTable.getColumnDescriptor(j).getName();
                if (Objects.equals(columnFieldName, parameterName)) {
                    c++;
                    break;
                }
            }
        }
        return c;
    }

    private void validateTableName(String tableName, ISyntaxNode syntaxNode, IBindingContext context) {
        if (TableNameChecker.isInvalidJavaIdentifier(tableName)) {
            String message = NAME_ERROR_MESSAGE.formatted("Test table", tableName);
            context.addMessage(OpenLMessagesUtils.newWarnMessage(message, syntaxNode));
        }
    }

    @Override
    protected boolean isConstructorFieldsSupported() {
        return false;
    }

}
