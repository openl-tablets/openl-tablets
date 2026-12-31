package org.openl.rules.lang.xls;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.ArrayUtils;
import org.jspecify.annotations.Nullable;

import org.openl.ICompileContext;
import org.openl.IOpenBinder;
import org.openl.OpenL;
import org.openl.binding.IBindingContext;
import org.openl.binding.IBoundCode;
import org.openl.binding.IBoundNode;
import org.openl.binding.ICastFactory;
import org.openl.binding.IMemberBoundNode;
import org.openl.binding.INameSpacedMethodFactory;
import org.openl.binding.INameSpacedTypeFactory;
import org.openl.binding.INameSpacedVarFactory;
import org.openl.binding.MethodUtil;
import org.openl.binding.impl.Binder;
import org.openl.binding.impl.BindingContext;
import org.openl.binding.impl.BindingContextDelegator;
import org.openl.binding.impl.BoundCode;
import org.openl.binding.impl.ErrorBoundNode;
import org.openl.binding.impl.cast.CastFactory;
import org.openl.binding.impl.module.ModuleNode;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.conf.ImportTarget;
import org.openl.conf.ImportUsage;
import org.openl.conf.LibrariesRegistry;
import org.openl.conf.OpenLConfigurationException;
import org.openl.conf.TypeResolver;
import org.openl.dependency.CompiledDependency;
import org.openl.engine.OpenLManager;
import org.openl.exception.OpenLCompilationException;
import org.openl.exception.OpenlNotCheckedException;
import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.binding.RecursiveOpenMethodPreBinder;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.calc.CombinedSpreadsheetResultOpenClass;
import org.openl.rules.calc.CustomSpreadsheetResultOpenClass;
import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.calc.SpreadsheetNodeBinder;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.cmatch.ColumnMatchNodeBinder;
import org.openl.rules.constants.ConstantsTableBinder;
import org.openl.rules.data.DataBase;
import org.openl.rules.data.DataNodeBinder;
import org.openl.rules.data.IDataBase;
import org.openl.rules.datatype.binding.DatatypeNodeBinder;
import org.openl.rules.datatype.binding.DatatypeTableBoundNode;
import org.openl.rules.dt.ActionsTableBinder;
import org.openl.rules.dt.ConditionsTableBinder;
import org.openl.rules.dt.DecisionTableBoundNode;
import org.openl.rules.dt.DecisionTableNodeBinder;
import org.openl.rules.dt.ReturnsTableBinder;
import org.openl.rules.fuzzy.OpenLFuzzyUtils;
import org.openl.rules.lang.xls.binding.AExecutableNodeBinder;
import org.openl.rules.lang.xls.binding.AXlsTableBinder;
import org.openl.rules.lang.xls.binding.XlsMetaInfo;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;
import org.openl.rules.method.table.MethodTableNodeBinder;
import org.openl.rules.property.PropertyTableBinder;
import org.openl.rules.table.properties.PropertiesLoader;
import org.openl.rules.tbasic.AlgorithmNodeBinder;
import org.openl.rules.testmethod.TestMethodNodeBinder;
import org.openl.rules.vm.SimpleRulesVM;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.code.IParsedCode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.IdentifierNode;
import org.openl.syntax.impl.Tokenizer;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.RuntimeExceptionWrapper;
import org.openl.validation.ValidationManager;
import org.openl.vm.IRuntimeEnv;

/**
 * Implements {@link IOpenBinder} abstraction for Excel files.
 *
 * @author snshor
 */
@RequiredArgsConstructor
public class XlsBinder implements IOpenBinder {

    private static final class BinderFactoryHolder {
        private static final Map<String, AXlsTableBinder> INSTANCE;

        private static final String[][] BINDERS = {
                {XlsNodeTypes.XLS_DATA.toString(), DataNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_DATATYPE.toString(), DatatypeNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_DT.toString(), DecisionTableNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_SPREADSHEET.toString(), SpreadsheetNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_METHOD.toString(), MethodTableNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_TEST_METHOD.toString(), TestMethodNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_RUN_METHOD.toString(), TestMethodNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_TBASIC.toString(), AlgorithmNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_COLUMN_MATCH.toString(), ColumnMatchNodeBinder.class.getName()},
                {XlsNodeTypes.XLS_PROPERTIES.toString(), PropertyTableBinder.class.getName()},
                {XlsNodeTypes.XLS_CONDITIONS.toString(), ConditionsTableBinder.class.getName()},
                {XlsNodeTypes.XLS_ACTIONS.toString(), ActionsTableBinder.class.getName()},
                {XlsNodeTypes.XLS_RETURNS.toString(), ReturnsTableBinder.class.getName()},
                {XlsNodeTypes.XLS_CONSTANTS.toString(), ConstantsTableBinder.class.getName()}};

        static {
            var binderFactory = new HashMap<String, AXlsTableBinder>();
            for (String[] binder : BINDERS) {
                try {
                    binderFactory.put(binder[0], (AXlsTableBinder) Class.forName(binder[1]).getDeclaredConstructor().newInstance());
                } catch (Exception ex) {
                    throw RuntimeExceptionWrapper.wrap(ex);
                }
            }
            INSTANCE = Collections.unmodifiableMap(binderFactory);
        }
    }

    public Map<String, AXlsTableBinder> getBinderFactories() {
        return BinderFactoryHolder.INSTANCE;
    }

    /**
     * The binder of the tables of a type.
     *
     * @param tableType the type of the tables, as their syntax nodes name it
     * @return the binder, or {@code null} for a type no binder binds, such as a table of the type Other
     */
    static @Nullable AXlsTableBinder binderOf(String tableType) {
        return BinderFactoryHolder.INSTANCE.get(tableType);
    }

    private final ICompileContext compileContext;
    private final Map<String, ModuleOpenL> openls = new HashMap<>();

    private ModuleOpenL getOpenL(String name) {
        return openls.get(name);
    }

    private void registerOpenL(String name, ModuleOpenL opl) {
        var openl = openls.get(name);
        if (openl != null) {
            throw new OpenLConfigurationException("The openl %s already exists".formatted(name), null);
        }
        openls.put(name, opl);
    }

    @Override
    public @Nullable ICastFactory getCastFactory() {
        return null;
    }

    @Override
    public @Nullable INameSpacedMethodFactory getMethodFactory() {
        return null;
    }

    @Override
    public @Nullable INameSpacedTypeFactory getTypeFactory() {
        return null;
    }

    @Override
    public @Nullable INameSpacedVarFactory getVarFactory() {
        return null;
    }

    @Override
    public IBindingContext makeBindingContext() {
        return new BindingContext(null, JavaOpenClass.VOID, null);
    }

    @Override
    public IBoundCode bind(IParsedCode parsedCode) {
        return bind(parsedCode, null);
    }

    @Override
    public IBoundCode bind(IParsedCode parsedCode, IBindingContext bindingContext) {

        var moduleNode = (XlsModuleSyntaxNode) parsedCode.getTopNode();

        var category = "XLSX::" + moduleNode.getModule().getUri();
        var moduleOpenL = getOpenL(category);

        if (moduleOpenL == null) {
            try {
                // The execution mode keeps no record of the imports, so the compilation does not fill one
                var keepsRecord = bindingContext == null || !bindingContext.isExecutionMode();
                var importUsage = keepsRecord ? new ImportUsage() : null;
                var importErrors = new ArrayList<SyntaxNodeException>();
                moduleOpenL = new ModuleOpenL(makeOpenL(moduleNode,
                        parsedCode.getCompiledDependencies(),
                        importErrors,
                        importUsage), importUsage, importErrors);
                registerOpenL(category, moduleOpenL);
            } catch (OpenLConfigurationException ex) {
                SyntaxNodeException error = SyntaxNodeExceptionUtils.createError("Error Creating OpenL", ex, moduleNode);

                var boundNode = new ErrorBoundNode(moduleNode);

                return new BoundCode(boundNode, new SyntaxNodeException[]{error}, null);
            }
        }

        var openl = moduleOpenL.openl();
        bindingContext = contextOf(openl, bindingContext);
        moduleOpenL.importErrors().forEach(bindingContext::addError);

        if (parsedCode.getExternalParams() != null) {
            bindingContext.setExternalParams(parsedCode.getExternalParams());
        }

        Set<CompiledDependency> compiledDependencies = parsedCode.getCompiledDependencies();
        compiledDependencies = compiledDependencies.isEmpty() ? null : compiledDependencies; // !!! empty to null
        var moduleOpenClass = createModuleOpenClass(moduleNode,
                openl,
                getModuleDatabase(),
                compiledDependencies,
                selectNodes(moduleNode, getSelector(XlsNodeTypes.XLS_DATATYPE)).length > 0,
                bindingContext);
        moduleOpenClass.setImportUsage(moduleOpenL.importUsage());
        var oldXlsModuleOpenClass = XlsModuleOpenClassHolder.getInstance().getXlsModuleOpenClass();
        try {
            XlsModuleOpenClassHolder.getInstance().setXlsModuleOpenClass(moduleOpenClass);
            var rulesModuleBindingContext = moduleOpenClass.getRulesModuleBindingContext();
            var topNode = processBinding(moduleNode, openl, rulesModuleBindingContext, moduleOpenClass);
            ValidationManager.validate(compileContext, topNode.getType(), bindingContext);
            return new BoundCode(topNode, bindingContext.getErrors(), bindingContext.getMessages());
        } finally {
            XlsModuleOpenClassHolder.getInstance().setXlsModuleOpenClass(oldXlsModuleOpenClass);
            if (ValidationManager.isValidationEnabled() && bindingContext.isExecutionMode()) {
                moduleOpenClass.clearForExecutionMode();
            }
        }
    }

    /** The binding context of the module: the given one with the OpenL of the module, or a new one. */
    private static IBindingContext contextOf(OpenL openl, IBindingContext bindingContext) {
        if (bindingContext == null) {
            return openl.getBinder().makeBindingContext();
        }
        var bc1 = bindingContext;
        while (bc1 instanceof BindingContextDelegator delegator) {
            bc1 = delegator.getDelegate();
        }
        if (bc1 instanceof BindingContext bc && (bc.getOpenL() == null || bc.getBinder() == null)) { // Workaround
            bc.setOpenl(openl);
            bc.setBinder(openl.getBinder());
        }
        return bindingContext;
    }

    protected IDataBase getModuleDatabase() {
        return new DataBase();
    }

    private IBoundNode processBinding(XlsModuleSyntaxNode moduleNode,
                                      OpenL openl,
                                      RulesModuleBindingContext rulesModuleBindingContext,
                                      XlsModuleOpenClass moduleOpenClass) {
        try {
            //
            // Selectors
            //
            var propertiesSelector = getSelector(XlsNodeTypes.XLS_PROPERTIES);
            var constantsSelector = getSelector(XlsNodeTypes.XLS_CONSTANTS);
            var dataTypeSelector = getSelector(XlsNodeTypes.XLS_DATATYPE);
            var conditionsSelector = getSelector(XlsNodeTypes.XLS_CONDITIONS);
            var actionsSelector = getSelector(XlsNodeTypes.XLS_ACTIONS);
            var returnsSelector = getSelector(XlsNodeTypes.XLS_RETURNS);

            var dtDefinitionSelector = conditionsSelector.or(actionsSelector).or(returnsSelector);

            var notPropertiesAndNotDatatypeAndNotConstantsSelector = propertiesSelector.negate()
                    .and(dataTypeSelector.negate())
                    .and(constantsSelector.negate());

            var spreadsheetSelector = getSelector(XlsNodeTypes.XLS_SPREADSHEET);
            var dtSelector = getSelector(XlsNodeTypes.XLS_DT);
            var testMethodSelector = getSelector(XlsNodeTypes.XLS_TEST_METHOD);
            var runMethodSelector = getSelector(XlsNodeTypes.XLS_RUN_METHOD);

            var commonTablesSelector = notPropertiesAndNotDatatypeAndNotConstantsSelector
                    .and(spreadsheetSelector.negate()
                            .and(testMethodSelector.negate()
                                    .and(runMethodSelector.negate().and(dtSelector.negate().and(dtDefinitionSelector.negate())))));

            // Bind property node at first.
            //
            var propertiesNodes = selectNodes(moduleNode, propertiesSelector);
            bindInternal(moduleNode,
                    moduleOpenClass,
                    propertiesNodes,
                    Map.of(),
                    openl,
                    rulesModuleBindingContext);

            bindPropertiesForAllTables(moduleNode, moduleOpenClass, openl, rulesModuleBindingContext);

            IBoundNode topNode;

            // Constants
            var constantNodes = selectNodes(moduleNode, constantsSelector);

            // Datatypes
            var datatypeNodes = selectNodes(moduleNode, dataTypeSelector);

            // Conditions, Returns and Actions
            var dtHeaderDefinitionsNodes = selectNodes(moduleNode, dtDefinitionSelector);

            // Select nodes excluding Properties, Datatype, Spreadsheet, Test,
            // RunMethod tables
            var commonTables = selectNodes(moduleNode, commonTablesSelector);

            // Select and sort Spreadsheet tables
            var spreadsheets = selectNodes(moduleNode, spreadsheetSelector);

            var dts = selectNodes(moduleNode, dtSelector);

            TableSyntaxNode[] commonAndSpreadsheetTables = ArrayUtils.addAll(
                    ArrayUtils.addAll(ArrayUtils.addAll(dtHeaderDefinitionsNodes, dts), spreadsheets),
                    commonTables);

            var customSpreadsheetResultOpenClassMap = registerNewCustomSpreadsheetResultTypes(
                    commonAndSpreadsheetTables,
                    rulesModuleBindingContext);

            // Bind constants
            bindInternal(moduleNode,
                    moduleOpenClass,
                    constantNodes,
                    customSpreadsheetResultOpenClassMap,
                    openl,
                    rulesModuleBindingContext);

            // Bind datatype nodes.
            bindInternal(moduleNode,
                    moduleOpenClass,
                    datatypeNodes,
                    customSpreadsheetResultOpenClassMap,
                    openl,
                    rulesModuleBindingContext);

            warnOfHiddenValueTypes(rulesModuleBindingContext, moduleOpenClass);

            bindInternal(moduleNode,
                    moduleOpenClass,
                    commonAndSpreadsheetTables,
                    customSpreadsheetResultOpenClassMap,
                    openl,
                    rulesModuleBindingContext);

            // Select Test and RunMethod tables
            var runTables = selectNodes(moduleNode, runMethodSelector);
            bindInternal(moduleNode,
                    moduleOpenClass,
                    runTables,
                    customSpreadsheetResultOpenClassMap,
                    openl,
                    rulesModuleBindingContext);

            var testTables = selectNodes(moduleNode, testMethodSelector);
            topNode = bindInternal(moduleNode,
                    moduleOpenClass,
                    testTables,
                    customSpreadsheetResultOpenClassMap,
                    openl,
                    rulesModuleBindingContext);

            // After recursive compilation non initialized fields need to be initialized for CSR type in compile time
            // and meta info initialized.
            for (IOpenClass type : moduleOpenClass.getTypes()) {
                if (type instanceof CustomSpreadsheetResultOpenClass) {
                    type.getFields().forEach(IOpenField::getType);
                }
            }
            var spreadsheetResult = moduleOpenClass.getSpreadsheetResultOpenClassWithResolvedFieldTypes();
            spreadsheetResult.resolveFieldTypes();
            spreadsheetResult.toCustomSpreadsheetResultOpenClass()
                    .getFields()
                    .forEach(IOpenField::getType);
            // The type of a field of a combined type may be one more combined type: only the new ones are left
            Set<CombinedSpreadsheetResultOpenClass> resolved = Collections.newSetFromMap(new IdentityHashMap<>());
            List<CombinedSpreadsheetResultOpenClass> added;
            do {
                added = moduleOpenClass.getCombinedSpreadsheetResultOpenClasses().stream().filter(resolved::add).toList();
                added.forEach(e -> e.getFields().forEach(IOpenField::getType));
            } while (!added.isEmpty());

            ((XlsModuleOpenClass) topNode.getType()).completeOpenClassBuilding();

            return topNode;
        } finally {
            OpenLFuzzyUtils.clearCaches();
        }
    }

    private Predicate<ISyntaxNode> getSelector(XlsNodeTypes selectorValue) {
        return syntaxNode -> selectorValue.toString().equals(syntaxNode.getType());
    }

    /**
     * Creates {@link XlsModuleOpenClass}
     *
     * @param moduleDependencies set of dependent modules for creating module.
     */
    protected XlsModuleOpenClass createModuleOpenClass(XlsModuleSyntaxNode moduleNode,
                                                       OpenL openl,
                                                       IDataBase dbase,
                                                       Set<CompiledDependency> moduleDependencies,
                                                       boolean appliedChangesToClasspath,
                                                       IBindingContext bindingContext) {

        return new XlsModuleOpenClass(XlsHelper.getModuleName(moduleNode),
                new XlsMetaInfo(moduleNode),
                openl,
                dbase,
                moduleDependencies,
                Thread.currentThread().getContextClassLoader(),
                appliedChangesToClasspath,
                bindingContext);
    }

    private void bindPropertiesForAllTables(XlsModuleSyntaxNode moduleNode,
                                            XlsModuleOpenClass module,
                                            OpenL openl,
                                            RulesModuleBindingContext bindingContext) {
        var propertiesSelector = getSelector(XlsNodeTypes.XLS_PROPERTIES);
        var otherNodesSelector = getSelector(XlsNodeTypes.XLS_OTHER);
        var notPropertiesAndNotOtherSelector = propertiesSelector.negate()
                .and(otherNodesSelector.negate());

        var tableSyntaxNodes = selectNodes(moduleNode, notPropertiesAndNotOtherSelector);

        var propLoader = new PropertiesLoader(openl, bindingContext, module);
        for (TableSyntaxNode tsn : tableSyntaxNodes) {
            try {
                propLoader.loadProperties(tsn);
            } catch (SyntaxNodeException error) {
                processError(error, bindingContext);
            } catch (Exception | LinkageError t) {
                SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(t, tsn);
                processError(error, bindingContext);
            }
        }
    }

    /**
     * The OpenL of a module, and what its compilation finds through the imports of the module.
     *
     * @param importUsage  what the imports give, filled while the module is bound, or {@code null} when the
     *                     compilation keeps no record
     * @param importErrors the errors of the imports whose classes do not load, told each time the module is bound
     */
    private record ModuleOpenL(OpenL openl,
                               @Nullable ImportUsage importUsage,
                               List<SyntaxNodeException> importErrors) {
    }

    private static OpenL makeOpenL(XlsModuleSyntaxNode moduleNode,
                                   Set<CompiledDependency> dependencies,
                                   List<SyntaxNodeException> importErrors,
                                   @Nullable ImportUsage importUsage) {
        var userClassLoader = Thread.currentThread().getContextClassLoader();

        var packageNames = new LinkedHashSet<String>();
        var classNames = new LinkedHashSet<Class<?>>();

        var thisNamespaceLibrary = importUsage == null
                ? new LibrariesRegistry()
                : new LibrariesRegistry(importUsage::use);

        for (var anImport : moduleNode.getImports()) {
            try {
                var target = ImportTarget.of(anImport, userClassLoader);
                switch (target) {
                    case ImportTarget.Library(var library) -> thisNamespaceLibrary.addJavalib(library);
                    case ImportTarget.Type(var type) -> classNames.add(type);
                    case ImportTarget.Package(var name) -> packageNames.add(name);
                }
                if (importUsage != null) {
                    importUsage.read(anImport, target);
                }
            } catch (RuntimeException | LinkageError e) {
                var cell = importCell(moduleNode, anImport);
                var error = SyntaxNodeExceptionUtils.createError(e, cell);
                // An import without a cell comes from a dependency.
                // The module gets the messages of its dependencies, so it does not repeat them.
                var repeated = cell == null && isToldByDependency(error, dependencies);
                if (!repeated) {
                    importErrors.add(error);
                }
            }
        }

        var typeResolver = new TypeResolver(userClassLoader,
                classNames,
                packageNames,
                XlsBinder::isGeneratedType,
                importUsage);
        var castFactory = new CastFactory();
        castFactory.setMethodFactory(thisNamespaceLibrary.asMethodFactory());

        var op = new OpenL();
        op.setParser(new Parser());
        op.setBinder(new Binder(thisNamespaceLibrary.asMethodFactory2(), castFactory, thisNamespaceLibrary.asVarFactory(), typeResolver, op));
        op.setVm(new SimpleRulesVM());
        return op;
    }

    /**
     * The cell of the module with the given import. It is {@code null} for an import that the module gets from a
     * dependency.
     */
    private static @Nullable ISyntaxNode importCell(XlsModuleSyntaxNode moduleNode, String anImport) {
        for (var node : moduleNode.getImportNodes()) {
            if (anImport.equals(node.getIdentifier())) {
                return node;
            }
        }
        return null;
    }

    private static boolean isToldByDependency(SyntaxNodeException error, Set<CompiledDependency> dependencies) {
        return dependencies.stream()
                .flatMap(dependency -> dependency.getCompiledOpenClass().getAllMessages().stream())
                .anyMatch(message -> message.isError() && error.getMessage().equals(message.getSummary()));
    }

    /**
     * Whether the module being bound generates the class of the given name: the bean of a Datatype it declares, bound
     * already or not, as Constants are bound before Datatypes.
     */
    private static boolean isGeneratedType(String javaName) {
        var module = XlsModuleOpenClassHolder.getInstance().getXlsModuleOpenClass();
        return module != null && Arrays.stream(module.getXlsMetaInfo().getXlsModuleNode().getXlsTableSyntaxNodes())
                .filter(node -> XlsNodeTypes.XLS_DATATYPE == node.getNodeType())
                .anyMatch(node -> javaName.equals(datatypeJavaName(node)));
    }

    /**
     * The name of the bean class a Datatype table declares, read from its header as the Datatype binder reads it, so a
     * name in backticks is the name without them. {@code null} when the header is unreadable or declares an alias,
     * such as {@code Datatype Gender <String>}, which has no bean class.
     */
    private static @Nullable String datatypeJavaName(TableSyntaxNode node) {
        IdentifierNode[] tokens;
        try {
            tokens = Tokenizer.headerTokens(node.getHeader().getModule());
        } catch (OpenLCompilationException e) {
            return null;
        }
        if (tokens.length < 2 || tokens.length == 3 && tokens[2].getIdentifier().startsWith("<")) {
            return null;
        }
        var name = tokens[1].getIdentifier();
        var properties = node.getTableProperties();
        var packageName = properties == null ? null : properties.getPropertyValueAsString("datatypePackage");
        return packageName == null || packageName.isBlank() ? name : packageName + '.' + name;
    }

    private IMemberBoundNode preBindXlsNode(ISyntaxNode syntaxNode,
                                            OpenL openl,
                                            RulesModuleBindingContext bindingContext,
                                            XlsModuleOpenClass module) throws Exception {

        var tableSyntaxNodeType = syntaxNode.getType();
        var binder = findBinder(tableSyntaxNodeType);

        if (binder == null) {
            return null;
        }

        var tableSyntaxNode = (TableSyntaxNode) syntaxNode;
        return binder.preBind(tableSyntaxNode, openl, bindingContext, module);
    }

    protected AXlsTableBinder findBinder(String tableSyntaxNodeType) {
        return getBinderFactories().get(tableSyntaxNodeType);
    }

    private TableSyntaxNode[] selectNodes(XlsModuleSyntaxNode moduleSyntaxNode, Predicate<ISyntaxNode> childSelector) {

        var xlsTableSyntaxNodes = moduleSyntaxNode.getXlsTableSyntaxNodes();
        return Arrays.stream(xlsTableSyntaxNodes)
                .filter(childSelector)
                .toArray(TableSyntaxNode[]::new);
    }

    private boolean isExecutableTableSyntaxNode(TableSyntaxNode tableSyntaxNode) {
        var type = tableSyntaxNode.getNodeType();
        return type == XlsNodeTypes.XLS_DT || type == XlsNodeTypes.XLS_TBASIC || type == XlsNodeTypes.XLS_METHOD
                || type == XlsNodeTypes.XLS_COLUMN_MATCH || type == XlsNodeTypes.XLS_SPREADSHEET;
    }

    private static String getSprResTypeNameIfCustomSpreadsheetResultTableSyntaxNode(TableSyntaxNode tableSyntaxNode) {
        var type = tableSyntaxNode.getNodeType();
        if (type == XlsNodeTypes.XLS_SPREADSHEET || type == XlsNodeTypes.XLS_DT) {
            var headerModule = tableSyntaxNode.getHeader().getHeaderToken().getModule();
            var headerCode = headerModule == null ? null : headerModule.getCode();
            if (headerCode == null) {
                return null;
            }
            var code = headerCode.replaceAll("\\s+", " ");
            var x = code.indexOf('(');
            if (x < 1) {
                return null;
            }
            var x1 = code.substring(0, x).trim();
            var y = x1.lastIndexOf(' ');
            if (y < 0 || y == x1.length() - 1) {
                return null;
            }
            var tableName = x1.substring(y + 1).trim();
            if (x1.contains("`")) {
                return null;
            }
            x1 = x1.substring(0, y).trim();
            if (isSpreadsheetResultReturnType(tableSyntaxNode, x1)) {
                return Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX + tableName;
            }
        }
        return null;
    }

    /**
     * Checks whether the header part before the table name ends with the SpreadsheetResult type. A spreadsheet that
     * returns an array does not match.
     */
    private static boolean isSpreadsheetResultReturnType(TableSyntaxNode tableSyntaxNode, String headerPrefix) {
        var x1 = headerPrefix;
        if (XlsNodeTypes.XLS_SPREADSHEET == tableSyntaxNode.getNodeType() && (x1.endsWith("[") || x1.endsWith("]"))) {
            return false;
        }
        while (!x1.isEmpty() && " []".indexOf(x1.charAt(x1.length() - 1)) >= 0) {
            x1 = x1.substring(0, x1.length() - 1);
        }
        var z = x1.lastIndexOf(' ');
        if (z < 0 || z == x1.length() - 1) {
            return false;
        }
        var tableType = x1.substring(z + 1);
        return SpreadsheetResult.class.getSimpleName().equals(tableType) || SpreadsheetResult.class.getName()
                .equals(tableType);
    }

    private Map<TableSyntaxNode, CustomSpreadsheetResultOpenClass> registerNewCustomSpreadsheetResultTypes(
            TableSyntaxNode[] tableSyntaxNodes,
            RulesModuleBindingContext rulesModuleBindingContext) {
        var customSpreadsheetResultOpenClassTableSyntaxNodes = new HashMap<TableSyntaxNode, CustomSpreadsheetResultOpenClass>();
        for (TableSyntaxNode tableSyntaxNode : tableSyntaxNodes) {
            String sprResTypeName = getSprResTypeNameIfCustomSpreadsheetResultTableSyntaxNode(tableSyntaxNode);
            if (sprResTypeName != null) {
                var t = (CustomSpreadsheetResultOpenClass) rulesModuleBindingContext
                        .getModule()
                        .findType(sprResTypeName);
                if (t == null) {
                    var customSpreadsheetResultOpenClass = new CustomSpreadsheetResultOpenClass(
                            sprResTypeName,
                            rulesModuleBindingContext.getModule(),
                            XlsNodeTypes.XLS_SPREADSHEET == tableSyntaxNode.getNodeType());
                    rulesModuleBindingContext.getModule().addType(customSpreadsheetResultOpenClass);
                    t = customSpreadsheetResultOpenClass;
                }
                customSpreadsheetResultOpenClassTableSyntaxNodes.put(tableSyntaxNode, t);
            }
        }
        return Collections.unmodifiableMap(customSpreadsheetResultOpenClassTableSyntaxNodes);
    }

    protected IBoundNode bindInternal(XlsModuleSyntaxNode moduleSyntaxNode,
                                      XlsModuleOpenClass module,
                                      TableSyntaxNode[] tableSyntaxNodes,
                                      Map<TableSyntaxNode, CustomSpreadsheetResultOpenClass> customSpreadsheetResultOpenClassMap,
                                      OpenL openl,
                                      RulesModuleBindingContext rulesModuleBindingContext) {

        IMemberBoundNode[] childrens = new IMemberBoundNode[tableSyntaxNodes.length];

        var syntaxNodeExceptionHolder = new SyntaxNodeExceptionHolder();
        var openMethodHeaders = addMethodHeaders(module,
                tableSyntaxNodes,
                customSpreadsheetResultOpenClassMap,
                openl,
                rulesModuleBindingContext,
                syntaxNodeExceptionHolder,
                childrens);

        bindNotExecutableTables(module, tableSyntaxNodes, openl, rulesModuleBindingContext, childrens);

        addToModule(childrens, tableSyntaxNodes, module, rulesModuleBindingContext);

        generateByteCode(childrens, tableSyntaxNodes, rulesModuleBindingContext);

        for (var i = 0; i < childrens.length; i++) {
            if (isExecutableTableSyntaxNode(tableSyntaxNodes[i])) {
                rulesModuleBindingContext.preBindMethod(openMethodHeaders[i]);
            }
        }

        for (var i = 0; i < childrens.length; i++) {
            if (childrens[i] != null) {
                finalizeBind(childrens[i], tableSyntaxNodes[i], rulesModuleBindingContext);
            }
        }

        syntaxNodeExceptionHolder.processBindingContextErrors(rulesModuleBindingContext);

        if (rulesModuleBindingContext.isExecutionMode()) {
            removeDebugInformation(childrens, tableSyntaxNodes, rulesModuleBindingContext);
        }

        return new ModuleNode(moduleSyntaxNode, rulesModuleBindingContext.getModule());
    }

    /**
     * Adds the headers of the executable tables to the context, so that the tables can call each other, and declares
     * the Data tables.
     */
    private OpenMethodHeader[] addMethodHeaders(XlsModuleOpenClass module,
            TableSyntaxNode[] tableSyntaxNodes,
            Map<TableSyntaxNode, CustomSpreadsheetResultOpenClass> spreadsheetResultTypes,
            OpenL openl,
            RulesModuleBindingContext rulesModuleBindingContext,
            SyntaxNodeExceptionHolder syntaxNodeExceptionHolder,
            IMemberBoundNode[] childrens) {
        OpenMethodHeader[] openMethodHeaders = new OpenMethodHeader[tableSyntaxNodes.length];
        try {
            rulesModuleBindingContext.setIgnoreCustomSpreadsheetResultCompilation(true);
            for (var i = 0; i < tableSyntaxNodes.length; i++) { // Add methods that should be compiled recursively
                if (isExecutableTableSyntaxNode(tableSyntaxNodes[i])) {
                    openMethodHeaders[i] = addMethodHeaderToContext(module,
                            tableSyntaxNodes[i],
                            spreadsheetResultTypes.get(tableSyntaxNodes[i]),
                            openl,
                            rulesModuleBindingContext,
                            syntaxNodeExceptionHolder,
                            childrens,
                            i);
                }
            }
            DataNodeBinder.declareTables(tableSyntaxNodes, rulesModuleBindingContext);
        } finally {
            rulesModuleBindingContext.setIgnoreCustomSpreadsheetResultCompilation(false);
        }
        return openMethodHeaders;
    }

    /**
     * Begins to bind the tables that are not executable. A Data table is bound when a table first refers to it, or
     * else in its turn.
     */
    private void bindNotExecutableTables(XlsModuleOpenClass module,
                                         TableSyntaxNode[] tableSyntaxNodes,
                                         OpenL openl,
                                         RulesModuleBindingContext rulesModuleBindingContext,
                                         IMemberBoundNode[] childrens) {
        IntConsumer bindDataTable = i -> {
            childrens[i] = beginBind(tableSyntaxNodes[i], module, openl, rulesModuleBindingContext);
            if (childrens[i] == null) {
                module.removeUnboundDataField(tableSyntaxNodes[i].getUri());
            }
        };
        var dataTableErrors = new SyntaxNodeExceptionHolder();
        for (var i = 0; i < tableSyntaxNodes.length; i++) {
            if (XlsNodeTypes.XLS_DATA == tableSyntaxNodes[i].getNodeType()) {
                var index = i;
                rulesModuleBindingContext.addDataTableBinder(tableSyntaxNodes[i].getUri(),
                        () -> dataTableErrors.keepErrors(rulesModuleBindingContext,
                                () -> bindDataTable.accept(index)));
            }
        }

        for (var i = 0; i < tableSyntaxNodes.length; i++) {
            if (!isExecutableTableSyntaxNode(tableSyntaxNodes[i])) {
                if (XlsNodeTypes.XLS_DATA != tableSyntaxNodes[i].getNodeType()) {
                    childrens[i] = beginBind(tableSyntaxNodes[i], module, openl, rulesModuleBindingContext);
                } else if (rulesModuleBindingContext.removeDataTableBinder(tableSyntaxNodes[i].getUri())) {
                    bindDataTable.accept(i);
                }
            }
        }
        dataTableErrors.processBindingContextErrors(rulesModuleBindingContext);
    }

    /**
     * Warns of every list of values of the project whose name stands for another type: a Datatype table or an
     * imported class of the name wins, and the list has no name in the rules.
     *
     * <p>A name a dependency of the module already took is told by that dependency.
     *
     * <p>The lists belong to the project, so the modules of the project tell one warning, not one each: the
     * messages of the project keep it once.
     */
    private static void warnOfHiddenValueTypes(RulesModuleBindingContext bindingContext, XlsModuleOpenClass module) {
        module.getPropertyDefinitions().valueTypes().forEach((name, list) -> {
            var type = list instanceof DomainOpenClass ? bindingContext.findType(name) : null;
            if (type != null && type != list && !isTypeOfDependency(module, name)) {
                var summary = "The list of values '%s' has no name in the rules: the name stands for the type '%s'."
                        .formatted(name, type.getJavaName());
                var warning = new HiddenValueTypeWarning(summary);
                bindingContext.addMessage(
                        module.getPropertyModel().derived(warning, () -> OpenLMessagesUtils.newWarnMessage(summary)));
            }
        });
    }

    /** The key of the warning about a list of values whose name stands for another type, kept with the lists. */
    private record HiddenValueTypeWarning(String summary) {
    }

    private static boolean isTypeOfDependency(XlsModuleOpenClass module, String name) {
        return module.getDependencies()
                .stream()
                .map(dependency -> dependency.getCompiledOpenClass().getOpenClassWithErrors())
                .anyMatch(dependency -> dependency instanceof ModuleOpenClass types && types.findType(name) != null);
    }

    /**
     * Adds the bound nodes of the tables that are not executable to the module.
     */
    private void addToModule(IMemberBoundNode[] childrens,
                             TableSyntaxNode[] tableSyntaxNodes,
                             XlsModuleOpenClass module,
                             RulesModuleBindingContext rulesModuleBindingContext) {
        for (var i = 0; i < tableSyntaxNodes.length; i++) {
            if (!isExecutableTableSyntaxNode(tableSyntaxNodes[i])) {
                var child = childrens[i];
                if (child != null) {
                    try {
                        child.addTo(module);
                    } catch (OpenlNotCheckedException e) {
                        SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(e, tableSyntaxNodes[i]);
                        processError(error, rulesModuleBindingContext);
                    }
                }
            }
        }
    }

    private String getParentClassName(DatatypeTableBoundNode datatypeTableBoundNode,
                                      RulesModuleBindingContext rulesModuleBindingContext) {
        if (datatypeTableBoundNode.getParentClassName() != null) {
            var parentClass = rulesModuleBindingContext.findType(
                    datatypeTableBoundNode.getParentClassName());
            if (parentClass != null) {
                return parentClass.getJavaName();
            }
        }
        return null;
    }

    private void generateByteCode(IMemberBoundNode[] childrens,
                                  TableSyntaxNode[] tableSyntaxNodes,
                                  RulesModuleBindingContext rulesModuleBindingContext) {
        Collection<DatatypeTableBoundNode> datatypeTableBoundNodes = null;
        for (IMemberBoundNode children : childrens) {
            if (children instanceof DatatypeTableBoundNode datatypeTableBoundNode) {
                if (datatypeTableBoundNodes == null) {
                    datatypeTableBoundNodes = Arrays.stream(childrens)
                            .filter(DatatypeTableBoundNode.class::isInstance)
                            .map(DatatypeTableBoundNode.class::cast)
                            .toList();
                }
                var parentClassName = getParentClassName(datatypeTableBoundNode, rulesModuleBindingContext);
                var parentDatatypeTableBoundNode = datatypeTableBoundNodes.stream()
                        .filter(d -> Objects.equals(d.getDataType().getJavaName(), parentClassName))
                        .findFirst()
                        .orElse(null);
                datatypeTableBoundNode.setParentDatatypeTableBoundNode(parentDatatypeTableBoundNode);
            }
        }
        for (var i = 0; i < childrens.length; i++) {
            if (childrens[i] instanceof DatatypeTableBoundNode datatypeTableBoundNode) {
                try {
                    datatypeTableBoundNode.generateByteCode(rulesModuleBindingContext);
                } catch (SyntaxNodeException error) {
                    processError(error, rulesModuleBindingContext);
                } catch (Exception | LinkageError t) {
                    SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(t, tableSyntaxNodes[i]);
                    processError(error, rulesModuleBindingContext);
                }
            }
        }
    }

    // The module binder threads the module, the table and the binding state through each table it binds.
    @SuppressWarnings("java:S107")
    private OpenMethodHeader addMethodHeaderToContext(XlsModuleOpenClass module,
                                                      TableSyntaxNode tableSyntaxNode,
                                                      CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass,
                                                      OpenL openl,
                                                      RulesModuleBindingContext rulesModuleBindingContext,
                                                      SyntaxNodeExceptionHolder syntaxNodeExceptionHolder,
                                                      IMemberBoundNode[] children,
                                                      int index) {
        OpenMethodHeader openMethodHeader = null;
        var errors = SyntaxNodeException.EMPTY_ARRAY;
        Collection<OpenLMessage> messages = List.of();
        try {
            var aExecutableNodeBinder = (AExecutableNodeBinder) getBinderFactories()
                    .get(tableSyntaxNode.getType());
            var source = aExecutableNodeBinder.createHeaderSource(tableSyntaxNode,
                    rulesModuleBindingContext);
            try {
                rulesModuleBindingContext.pushErrors();
                rulesModuleBindingContext.pushMessages();
                openMethodHeader = (OpenMethodHeader) OpenLManager
                        .makeMethodHeader(openl, source, rulesModuleBindingContext);
                if (openMethodHeader != null) {
                    var xlsBinderExecutableMethodBind = new XlsBinderExecutableMethodBind(
                            module,
                            openl,
                            tableSyntaxNode,
                            children,
                            index,
                            openMethodHeader,
                            customSpreadsheetResultOpenClass,
                            rulesModuleBindingContext,
                            syntaxNodeExceptionHolder);
                    rulesModuleBindingContext.addBinderMethod(openMethodHeader, xlsBinderExecutableMethodBind);
                    return openMethodHeader;
                }
            } finally {
                errors = rulesModuleBindingContext.getErrors();
                messages = rulesModuleBindingContext.getMessages();
                rulesModuleBindingContext.popErrors();
                rulesModuleBindingContext.popMessages();
                if (openMethodHeader == null) {
                    rulesModuleBindingContext.addMessages(messages);
                    Arrays.stream(errors).forEach(rulesModuleBindingContext::addError);
                }
            }
        } catch (Exception | LinkageError e) {
            SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(e, tableSyntaxNode);
            processError(error, rulesModuleBindingContext);
            rulesModuleBindingContext.addMessages(messages);
            Arrays.stream(errors).forEach(rulesModuleBindingContext::addError);
        }
        return null;
    }

    protected void finalizeBind(IMemberBoundNode memberBoundNode,
                                TableSyntaxNode tableSyntaxNode,
                                RulesModuleBindingContext rulesModuleBindingContext) {
        try {
            memberBoundNode.finalizeBind(rulesModuleBindingContext);
        } catch (SyntaxNodeException error) {
            processError(error, rulesModuleBindingContext);
        } catch (Exception | LinkageError t) {
            SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(t, tableSyntaxNode);
            processError(error, rulesModuleBindingContext);
        }
    }

    protected void removeDebugInformation(IMemberBoundNode[] boundNodes,
                                          TableSyntaxNode[] tableSyntaxNodes,
                                          RulesModuleBindingContext ruleModuleBindingContext) {
        for (var i = 0; i < boundNodes.length; i++) {
            if (boundNodes[i] != null) {
                try {
                    boundNodes[i].removeDebugInformation(ruleModuleBindingContext);

                } catch (SyntaxNodeException error) {
                    processError(error, ruleModuleBindingContext);
                } catch (Exception | LinkageError t) {
                    SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(t, tableSyntaxNodes[i]);
                    processError(error, ruleModuleBindingContext);
                }
            }
        }
    }

    private IMemberBoundNode beginBind(TableSyntaxNode tableSyntaxNode,
                                       XlsModuleOpenClass module,
                                       OpenL openl,
                                       RulesModuleBindingContext rulesModuleBindingContext) {
        try {
            return preBindXlsNode(tableSyntaxNode, openl, rulesModuleBindingContext, module);
        } catch (SyntaxNodeException error) {
            processError(error, rulesModuleBindingContext);
        } catch (Exception | LinkageError t) {
            SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(t, tableSyntaxNode);
            processError(error, rulesModuleBindingContext);
        }
        return null;
    }

    protected void processError(SyntaxNodeException error, RulesModuleBindingContext rulesModuleBindingContext) {
        rulesModuleBindingContext.addError(error);
    }

    class XlsBinderExecutableMethodBind implements RecursiveOpenMethodPreBinder {
        @Getter
        final TableSyntaxNode tableSyntaxNode;
        final RulesModuleBindingContext rulesModuleBindingContext;
        final OpenL openl;
        final XlsModuleOpenClass module;
        final IMemberBoundNode[] childrens;
        final int index;
        final OpenMethodHeader openMethodHeader;
        boolean preBinding;
        final SyntaxNodeExceptionHolder syntaxNodeExceptionHolder;
        boolean completed;
        @Getter
        final CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass;

        // The pre-binder keeps what it needs to bind the method when another method calls it first.
        @SuppressWarnings("java:S107")
        XlsBinderExecutableMethodBind(XlsModuleOpenClass module,
                                      OpenL openl,
                                      TableSyntaxNode tableSyntaxNode,
                                      IMemberBoundNode[] childrens,
                                      int index,
                                      OpenMethodHeader openMethodHeader,
                                      CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass,
                                      RulesModuleBindingContext rulesModuleBindingContext,
                                      SyntaxNodeExceptionHolder syntaxNodeExceptionHolder) {
            this.tableSyntaxNode = tableSyntaxNode;
            this.rulesModuleBindingContext = rulesModuleBindingContext;
            this.module = module;
            this.openl = openl;
            this.childrens = childrens;
            this.index = index;
            this.openMethodHeader = openMethodHeader;
            this.syntaxNodeExceptionHolder = syntaxNodeExceptionHolder;
            this.customSpreadsheetResultOpenClass = customSpreadsheetResultOpenClass;
        }

        @Override
        public boolean isSpreadsheetWithCustomSpreadsheetResult() {
            return customSpreadsheetResultOpenClass != null;
        }

        @Override
        public OpenMethodHeader getHeader() {
            return openMethodHeader;
        }

        @Override
        public String getDisplayName(int mode) {
            return openMethodHeader.getDisplayName(mode);
        }

        @Override
        public IOpenClass getType() {
            return openMethodHeader.getType();
        }

        @Override
        public IMethodSignature getSignature() {
            return openMethodHeader.getSignature();
        }

        @Override
        public String getName() {
            return openMethodHeader.getName();
        }

        @Override
        public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
            throw new UnsupportedOperationException();
        }

        @Override
        public IMemberMetaInfo getInfo() {
            return openMethodHeader.getInfo();
        }

        @Override
        public boolean isStatic() {
            return openMethodHeader.isStatic();
        }

        @Override
        public IOpenClass getDeclaringClass() {
            return module;
        }

        @Override
        public void startPreBind() {
            if (completed) {
                throw new IllegalStateException("Method '%s' is already pre-compiled.".formatted(
                        MethodUtil.printMethod(getHeader().getName(), getHeader().getSignature().getParameterTypes())));
            }
            preBinding = true;
        }

        @Override
        public void finishPreBind() {
            if (!completed && preBinding) {
                throw new IllegalStateException("Method '%s' is not pre-compiled.".formatted(
                        MethodUtil.printMethod(getHeader().getName(), getHeader().getSignature().getParameterTypes())));
            }
            if (!preBinding) {
                throw new IllegalStateException("Pre-compilation is not started for method '%s'.".formatted(
                        MethodUtil.printMethod(getHeader().getName(), getHeader().getSignature().getParameterTypes())));
            }
            preBinding = false;
        }

        @Override
        public void preBind() {
            try {
                if (!completed) {
                    if (!preBinding) {
                        throw new IllegalStateException("Pre-compilation is not started for method '%s'.".formatted(
                                MethodUtil.printMethod(getHeader().getName(),
                                        getHeader().getSignature().getParameterTypes())));
                    }
                    keepingErrorsOnTable(() -> {
                        var memberBoundNode = XlsBinder.this
                                .beginBind(tableSyntaxNode, module, openl, rulesModuleBindingContext);
                        childrens[index] = memberBoundNode;
                        if (memberBoundNode != null) {
                            try {
                                memberBoundNode.addTo(module);
                            } catch (Exception | LinkageError e) {
                                SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(e, tableSyntaxNode);
                                processError(error, rulesModuleBindingContext);
                            }
                        }
                    });
                }
            } finally {
                completed = true;
            }
        }

        @Override
        public void bindBody() {
            onDecisionTable(DecisionTableBoundNode::bindCustomSpreadsheetResultBody);
        }

        @Override
        public void completeType() {
            onDecisionTable(DecisionTableBoundNode::completeCustomSpreadsheetResultType);
        }

        /** Runs the step of binding on the table when it is a decision table. */
        private void onDecisionTable(Consumer<DecisionTableBoundNode> step) {
            if (childrens[index] instanceof DecisionTableBoundNode decisionTableBoundNode) {
                keepingErrorsOnTable(() -> step.accept(decisionTableBoundNode));
            }
        }

        /** Runs a step of binding the table, keeping the errors it reports on the table. */
        private void keepingErrorsOnTable(Runnable step) {
            syntaxNodeExceptionHolder.keepErrors(rulesModuleBindingContext, step);
        }

        @Override
        public boolean isPreBindStarted() {
            return preBinding;
        }
    }

    private static final class SyntaxNodeExceptionHolder {

        private final List<SyntaxNodeException> syntaxNodeExceptions = new ArrayList<>();

        // Used through the method reference this::addBindingContextError.
        @SuppressWarnings("java:S1144")
        private void addBindingContextError(SyntaxNodeException e) {
            syntaxNodeExceptions.add(e);
        }

        private void keepErrors(RulesModuleBindingContext bindingContext, Runnable step) {
            bindingContext.pushErrors();
            try {
                step.run();
            } finally {
                bindingContext.popErrors().forEach(this::addBindingContextError);
            }
        }

        private void processBindingContextErrors(IBindingContext bindingContext) {
            for (SyntaxNodeException e : syntaxNodeExceptions) {
                bindingContext.addError(e);
            }
            syntaxNodeExceptions.clear();
        }
    }
}
