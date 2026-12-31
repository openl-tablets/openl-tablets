/*
 * Created on Oct 23, 2003
 *
 * Developed by Intelligent ChoicePoint Inc. 2003
 */

package org.openl.rules.lang.xls.binding;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.OpenL;
import org.openl.base.INamedThing;
import org.openl.binding.IBindingContext;
import org.openl.binding.MethodUtil;
import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.exception.DuplicatedFieldException;
import org.openl.binding.exception.DuplicatedMethodException;
import org.openl.binding.impl.BindHelper;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.binding.impl.module.ModuleSpecificOpenField;
import org.openl.binding.impl.module.ModuleSpecificType;
import org.openl.classloader.OpenLClassLoader;
import org.openl.conf.ImportUsage;
import org.openl.dependency.CompiledDependency;
import org.openl.dependency.DependencyReference;
import org.openl.engine.OpenLSystemProperties;
import org.openl.exception.OpenlNotCheckedException;
import org.openl.rules.binding.MessageCall;
import org.openl.rules.binding.OpenLMessageSource;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.calc.CombinedSpreadsheetResultOpenClass;
import org.openl.rules.calc.CustomSpreadsheetResultOpenClass;
import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.calc.SpreadsheetResultOpenClass;
import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.convertor.ObjectToDataOpenCastConvertor;
import org.openl.rules.data.DataOpenField;
import org.openl.rules.data.IDataBase;
import org.openl.rules.data.ITable;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.binding.wrapper.ConstantOpenFieldWrapper;
import org.openl.rules.lang.xls.binding.wrapper.DataOpenFieldWrapper;
import org.openl.rules.lang.xls.binding.wrapper.WrapperLogic;
import org.openl.rules.lang.xls.syntax.XlsModuleSyntaxNode;
import org.openl.rules.method.ExecutableRulesMethod;
import org.openl.rules.runtime.VocabularyTypes;
import org.openl.rules.table.properties.DependencyTablesCheck;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.def.TablePropertyDefinitionUtils;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.testmethod.TestSuiteMethod;
import org.openl.rules.types.DuplicateMemberThrowExceptionHelper;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.rules.types.impl.DispatchPlan;
import org.openl.rules.types.impl.MatchingOpenMethodDispatcher;
import org.openl.syntax.code.IParsedCode;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.impl.MethodSignature;

/**
 * @author snshor
 */
@Slf4j
public class XlsModuleOpenClass extends ModuleOpenClass {


    private final IDataBase dataBase;

    private final boolean dispatchingValidationEnabled;
    /** Whether the types of the module keep the bytecode of the classes generated for them. */
    @Getter
    private final boolean generatedBytecodeKept;

    /** The types of the module whose values can hold a value of a vocabulary. */
    @Getter
    private final VocabularyTypes vocabularyTypes = new VocabularyTypes(this);

    /** The business properties the module is compiled with. */
    @Getter
    private final PropertyModel propertyModel;
    /**
     * The mistakes of the tables of the dependencies already told, by this module or by the modules of its project it
     * is made of, so that each is told once.
     */
    private final Set<String> dependencyMistakes = new HashSet<>();

    /** The definitions of the table properties of the project of the module. */
    @Getter
    private final PropertyDefinitions propertyDefinitions;

    /** How the tables of the module overloaded by business properties are told apart. */
    @Getter
    private final DispatchPlan dispatchPlan;

    @Getter
    private Collection<String> imports = Set.of();

    @Getter
    private final ClassLoader classLoader;

    @Getter
    private final OpenLClassLoader classGenerationClassLoader;

    @Getter
    private RulesModuleBindingContext rulesModuleBindingContext;

    @Getter
    private final XlsDefinitions xlsDefinitions = new XlsDefinitions();

    private final SpreadsheetResultOpenClass spreadsheetResultOpenClass;

    @Getter
    private ITableProperties globalTableProperties;

    private final Map<String, List<IOpenField>> hiddenFields = new HashMap<>();
    private final Map<String, List<IOpenField>> hiddenLowerCasedFields = new HashMap<>();
    private final Collection<XlsModuleOpenClass> externalXlsModuleOpenClasses = new HashSet<>();

    @Getter
    private final ObjectToDataOpenCastConvertor objectToDataOpenCastConvertor = new ObjectToDataOpenCastConvertor();

    private final Map<CustomSpreadsheetResultOpenClassesKey, CombinedSpreadsheetResultOpenClass> combinedSpreadsheetResultOpenClasses = new HashMap<>();
    /** The combined types this thread keeps apart from the modules while it binds a table alone. */
    private static final ThreadLocal<Map<CustomSpreadsheetResultOpenClassesKey, CombinedSpreadsheetResultOpenClass>>
            COMBINED_APART = new ThreadLocal<>();
    /** The order a combined type takes the steps of its types in, the same at every start. */
    private static final Comparator<CustomSpreadsheetResultOpenClass> COMBINATION_ORDER = Comparator
            .comparing(CustomSpreadsheetResultOpenClass::getName)
            .thenComparing(t -> t.getModule().getName());
    @Getter
    private final AtomicLong combinedSpreadsheetResultOpenClassesCounter = new AtomicLong(0);
    private final Set<String> uniqueCombinedSpreadsheetResultClassNames = new HashSet<>();

    @Getter
    private final OpenLMessageSource messageSource;

    /** The calls of msg the tables of the module write a key in, checked once the whole compilation is known. */
    private final Collection<MessageCall> messageCalls = new ConcurrentLinkedQueue<>();

    /** Whether a module or a project the module depends on is not found or cannot be loaded. */
    @Getter
    @Setter
    private boolean dependencyMissing;

    /**
     * What each {@code dependency} row of the Environment tables of the module names, or an empty list in the execution
     * mode. The rows of the same name follow each other, each with its cell.
     */
    @Getter
    @Setter
    private List<DependencyReference> dependencyReferences = List.of();

    /**
     * What the compilation of the module finds through its imports, or {@code null} when the module keeps no record, as
     * in the execution mode. The record fills while the module binds.
     *
     * <p>An import that gives only types OpenL gives by default is not among the used ones. The imports the module
     * gets from the modules it depends on are in the record too.
     */
    @Getter
    @Setter
    private @Nullable ImportUsage importUsage;

    @Getter
    private final boolean appliedChangesToClasspath;

    /**
     * The model of the business properties the module is compiled with: the one of its project. A module compiled
     * with no project takes the model of the modules it is made of, and the built-in one when it has none.
     */
    private static PropertyModel propertyModel(Map<String, Object> externalParams,
                                               Set<CompiledDependency> usingModules) {
        if (externalParams != null && externalParams.get(PropertyModel.EXTERNAL_PARAMETER) instanceof PropertyModel model) {
            return model;
        }
        var modules = usingModules == null ? Set.<CompiledDependency>of() : usingModules;
        return modules.stream()
                .map(dependency -> dependency.getCompiledOpenClass().getOpenClassWithErrors())
                .filter(XlsModuleOpenClass.class::isInstance)
                .map(module -> ((XlsModuleOpenClass) module).getPropertyModel())
                .filter(model -> model != PropertyModel.builtIn())
                .findFirst()
                .orElseGet(PropertyModel::builtIn);
    }

    /**
     * Constructor for module with dependent modules
     */
    // A module is created with its metadata, dependencies, class loader and binding context.
    @SuppressWarnings("java:S107")
    public XlsModuleOpenClass(String moduleName,
                              XlsMetaInfo xlsMetaInfo,
                              OpenL openl,
                              IDataBase dbase,
                              Set<CompiledDependency> usingModules,
                              ClassLoader classLoader,
                              boolean appliedChangesToClasspath,
                              IBindingContext bindingContext) {
        super(moduleName, openl);
        this.dataBase = dbase;
        this.xlsMetaInfo = xlsMetaInfo;
        this.dispatchingValidationEnabled = OpenLSystemProperties
                .isDispatchingValidationEnabled(bindingContext.getExternalParams());
        this.generatedBytecodeKept = OpenLSystemProperties
                .isGeneratedBytecodeKept(bindingContext.getExternalParams());
        this.propertyModel = propertyModel(bindingContext.getExternalParams(), usingModules);
        this.propertyDefinitions = PropertyDefinitions.of(propertyModel);
        this.dispatchPlan = DispatchPlan.of(propertyModel);
        this.classLoader = classLoader;
        this.messageSource = new OpenLMessageSource(classLoader);
        this.classGenerationClassLoader = new OpenLClassLoader(null);
        this.classGenerationClassLoader.addClassLoader(classLoader);
        this.rulesModuleBindingContext = new RulesModuleBindingContext(bindingContext, this);
        this.appliedChangesToClasspath = appliedChangesToClasspath;

        this.globalTableProperties = TablePropertyDefinitionUtils.buildGlobalTableProperties();

        this.spreadsheetResultOpenClass = new SpreadsheetResultOpenClass(this);
        if (usingModules != null) {
            setDependencies(usingModules);
            usingModules.stream()
                .map(dependency -> dependency.getCompiledOpenClass().getOpenClassWithErrors())
                .filter(XlsModuleOpenClass.class::isInstance)
                .map(XlsModuleOpenClass.class::cast)
                .filter(module -> module.propertyModel == propertyModel)
                .forEach(module -> dependencyMistakes.addAll(module.dependencyMistakes));
            initDependencies();
        }
        initImports(xlsMetaInfo.getXlsModuleNode());
    }

    /**
     * Keeps the {@code SpreadsheetResult} types this thread combines, and no module combined before, apart from the
     * modules until the returned task runs: a table bound alone against a compiled module leaves the module as it was.
     *
     * <p>When they are no longer kept apart, they stop following the changes of the types they combine, which
     * therefore do not keep them alive.
     *
     * @return the task that ends keeping them apart
     */
    public static Runnable keepCombinedTypesApart() {
        var previous = COMBINED_APART.get();
        var apart = new HashMap<CustomSpreadsheetResultOpenClassesKey, CombinedSpreadsheetResultOpenClass>();
        COMBINED_APART.set(apart);
        return () -> {
            apart.values().forEach(CombinedSpreadsheetResultOpenClass::detach);
            if (previous == null) {
                COMBINED_APART.remove();
            } else {
                COMBINED_APART.set(previous);
            }
        };
    }

    /**
     * The type combining several {@code SpreadsheetResult} types: the one the module combined them in, or else a new
     * one, which the module keeps unless this thread keeps it apart ({@link #keepCombinedTypesApart()}).
     *
     * <p>A new type takes the steps of the types in the order of their names, so its steps, and the properties of its
     * bean, come in the same order at every start.
     *
     * @param customSpreadsheetResultOpenClasses the types to combine
     * @return the single type when they are one, or the type combining them
     */
    public CustomSpreadsheetResultOpenClass buildOrGetCombinedSpreadsheetResult(
            CustomSpreadsheetResultOpenClass... customSpreadsheetResultOpenClasses) {
        var apart = COMBINED_APART.get();
        var kept = apart != null ? apart : combinedSpreadsheetResultOpenClasses;
        var c = new HashSet<CustomSpreadsheetResultOpenClass>();
        for (CustomSpreadsheetResultOpenClass t : customSpreadsheetResultOpenClasses) {
            if (t instanceof CombinedSpreadsheetResultOpenClass class1) {
                c.addAll(class1.getCombinedTypes());
            } else {
                c.add(t);
            }
        }
        if (c.size() == 1) {
            return c.iterator().next();
        }
        var key = new CustomSpreadsheetResultOpenClassesKey(
                c.toArray(new CustomSpreadsheetResultOpenClass[0]));
        var combinedSpreadsheetResultOpenClass = combinedSpreadsheetResultOpenClasses.get(key);
        if (combinedSpreadsheetResultOpenClass == null) {
            combinedSpreadsheetResultOpenClass = kept.get(key);
        }
        if (combinedSpreadsheetResultOpenClass == null) {
            combinedSpreadsheetResultOpenClass = new CombinedSpreadsheetResultOpenClass(this);
            for (var t : c.stream().sorted(COMBINATION_ORDER).toList()) {
                combinedSpreadsheetResultOpenClass.updateWithType(t);
            }
            kept.put(key, combinedSpreadsheetResultOpenClass);
        }
        return combinedSpreadsheetResultOpenClass;
    }

    public IOpenClass toModuleType(IOpenClass type) {
        if (type instanceof SpreadsheetResultOpenClass spreadsheetResultType) {
            if (isDependencyModule(spreadsheetResultType.getModule())) {
                return getSpreadsheetResultOpenClassWithResolvedFieldTypes();
            }
        } else if (type instanceof ModuleSpecificType specificType
                && isDependencyModule(specificType.getModule())) {
            if (type instanceof CombinedSpreadsheetResultOpenClass class1) {
                return class1.convertToModuleType(this, false);
            }
            var p = findType(type.getName());
            if (p == null) {
                return specificType.convertToModuleTypeAndRegister(this);
            }
            return p;
        }
        return type;
    }

    public synchronized String generateUniqueCombinedSpreadsheetResultClassName(String name) {
        var d = name;
        var i = 0;
        while (uniqueCombinedSpreadsheetResultClassNames.contains(d)) {
            d = name + i;
            i++;
        }
        uniqueCombinedSpreadsheetResultClassNames.add(d);
        return d;
    }

    public Collection<CombinedSpreadsheetResultOpenClass> getCombinedSpreadsheetResultOpenClasses() {
        return new ArrayList<>(combinedSpreadsheetResultOpenClasses.values());
    }

    public void addGlobalTableProperties(ITableProperties globalProperties) {
        if (globalProperties != null) {
            if (this.getGlobalTableProperties().getPriority() < globalProperties.getPriority()) {
                this.globalTableProperties = globalProperties;
            } else if (Objects.equals(this.getGlobalTableProperties().getPriority(), globalProperties.getPriority())) {
                var mergedTableProperties = TablePropertyDefinitionUtils.mergeGlobalProperties(
                        this.globalTableProperties.getGlobalProperties(),
                        globalProperties.getGlobalProperties());
                this.globalTableProperties = TablePropertyDefinitionUtils
                        .buildGlobalTableProperties(mergedTableProperties);
            }
        }
    }

    private void initImports(XlsModuleSyntaxNode xlsModuleSyntaxNode) {
        imports = Set.copyOf(xlsModuleSyntaxNode.getImports());
    }

    // Kept as an open refactoring task: it needs a design change beyond this cleanup.
    @SuppressWarnings("java:S1135")
    // TODO: should be placed to ModuleOpenClass
    public IDataBase getDataBase() {
        return dataBase;
    }

    protected void addXlsDefinitions(CompiledDependency dependency) {
        var openClass = dependency.getCompiledOpenClass().getOpenClassWithErrors();
        if (openClass instanceof XlsModuleOpenClass xlsModuleOpenClass) {
            this.xlsDefinitions.addAll(xlsModuleOpenClass.getXlsDefinitions());
        }
    }

    @Override
    protected IOpenClass processDependencyTypeBeforeAdding(IOpenClass type) {
        if (type instanceof ModuleSpecificType specificType) {
            var existingType = findType(type.getName());
            if (existingType != null) {
                var existingModuleRelatedType = (ModuleSpecificType) existingType;
                existingModuleRelatedType.updateWithType(type);
                return existingType;
            }
            return specificType.convertToModuleTypeAndRegister(this);
        }
        return super.processDependencyTypeBeforeAdding(type);
    }

    private static ConstantOpenField declarationOf(ConstantOpenField field) {
        while (field instanceof ConstantOpenFieldWrapper wrapper) {
            field = wrapper.getDelegate();
        }
        return field;
    }

    protected IOpenField processFieldBeforeAdding(IOpenField openField) {
        IOpenClass type = WrapperLogic.toModuleType(openField.getType(), this);
        if (type != openField.getType()) {
            return switch (openField) {
                case DataOpenField field1 -> {
                    DataOpenField f = openField instanceof DataOpenFieldWrapper dofw ? dofw
                            .getDelegate() : field1;
                    yield new DataOpenFieldWrapper(f, type);
                }
                case ConstantOpenField field -> new ConstantOpenFieldWrapper(declarationOf(field), type);
                default -> new ModuleSpecificOpenField(openField, type);
            };
        }
        return openField;
    }

    /**
     * Populate current module fields with data from dependent modules.
     */
    protected void initDependencies() {// Reduce iterators over dependencies for
        var fields = new ArrayList<IOpenField>();
        var dataTables = new HashMap<String, ITable>();
        // compilation issue with lazy loading
        for (CompiledDependency dependency : this.getDependencies()) {
            addDependencyTypes(dependency);

            addXlsDefinitions(dependency);

            addGlobalTableProperties(dependency);

            addMethods(dependency);
            // Populate current module fields with data from dependent modules.
            // Required
            // for data tables inheriting from dependent modules.
            collectDataTables(dependency, dataTables); // Required for
            // data tables.
            collectDependencyFields(dependency, fields);
            addExternalXlsModuleOpenClassesFromDependency(dependency);
        }

        addDataTablesFromDependencies(dataTables);
        addFieldsFromDependencies(fields);
    }

    private void addExternalXlsModuleOpenClassesFromDependency(CompiledDependency dependency) {
        if (dependency.getCompiledOpenClass().getOpenClassWithErrors() instanceof XlsModuleOpenClass) {
            ((XlsModuleOpenClass) (dependency.getCompiledOpenClass().getOpenClassWithErrors()))
                    .getExternalXlsModuleOpenClasses()
                    .forEach(this::addExternalXlsModuleOpenClass);
        }
    }

    @Override
    public IOpenField getField(String fname, boolean strictMatch) throws AmbiguousFieldException {
        var field = super.getField(fname, strictMatch);
        if (field == null) {
            var hidden = strictMatch ? hiddenFields.get(fname)
                    : hiddenLowerCasedFields.get(fname.toLowerCase(Locale.ROOT));
            if (hidden != null) {
                throw new AmbiguousFieldException(fname, hidden);
            }
        }
        return field;
    }

    private void addFieldsFromDependencies(List<IOpenField> fields) {
        // Data tables of the same name from different files hide each other
        var dataTablesByName = new HashMap<String, List<Integer>>();
        for (var i = 0; i < fields.size(); i++) {
            if (fields.get(i) instanceof DataOpenField field && XlsNodeTypes.XLS_DATA.equals(field.getNodeType())) {
                dataTablesByName.computeIfAbsent(field.getName(), e -> new ArrayList<>()).add(i);
            }
        }
        var fieldsToHide = new HashSet<Integer>();
        for (var sameName : dataTablesByName.values()) {
            var files = sameName.stream().map(i -> ((DataOpenField) fields.get(i)).getUri()).distinct().count();
            if (files > 1) {
                fieldsToHide.addAll(sameName);
            }
        }
        for (var i = 0; i < fields.size(); i++) {
            if (!fieldsToHide.contains(i)) {
                addField(fields.get(i));
            } else {
                var f = fields.get(i);
                this.hiddenFields.computeIfAbsent(f.getName(), e -> new ArrayList<>()).add(f);
                this.hiddenLowerCasedFields.computeIfAbsent(f.getName().toLowerCase(Locale.ROOT), e -> new ArrayList<>()).add(f);
            }
        }
    }

    private void collectDependencyFields(CompiledDependency dependency, List<IOpenField> depFields) {
        var compiledOpenClass = dependency.getCompiledOpenClass();
        for (IOpenField depField : compiledOpenClass.getOpenClassWithErrors().getFields()) {
            if (isDependencyFieldInheritable(depField)) {
                depFields.add(depField);
            }
        }
    }

    private void collectDataTables(CompiledDependency dependency, Map<String, ITable> dataTables) {
        var openClass = dependency.getCompiledOpenClass().getOpenClassWithErrors();
        if (openClass instanceof XlsModuleOpenClass xlsModuleOpenClass && xlsModuleOpenClass.getDataBase() != null) {
            for (ITable table : xlsModuleOpenClass.getDataBase().getTables()) {
                if (XlsNodeTypes.XLS_DATA.equals(table.getXlsNodeType())) {
                    putDataTable(dataTables, table);
                }
            }
        }
    }

    /**
     * Puts the data table by its name. The name of data tables from different sources is mapped to {@code null}.
     */
    private static void putDataTable(Map<String, ITable> dataTables, ITable table) {
        if (!dataTables.containsKey(table.getName())) {
            dataTables.put(table.getName(), table);
        } else {
            var existingTable = dataTables.get(table.getName());
            if (existingTable != null && !Objects.equals(existingTable.getUri(), table.getUri())) {
                dataTables.put(table.getName(), null);
            }
        }
    }

    private void addDataTablesFromDependencies(Map<String, ITable> dataTables) {
        for (ITable table : dataTables.values()) {
            if (table != null) {
                try {
                    getDataBase().registerTable(table);
                } catch (DuplicatedTableException e) {
                    rulesModuleBindingContext.addError(e);
                } catch (OpenlNotCheckedException e) {
                    addError(e);
                }
            }
        }
    }

    private void addDependencyTypes(CompiledDependency dependency) {
        var compiledOpenClass = dependency.getCompiledOpenClass();
        for (IOpenClass type : compiledOpenClass.getTypes()) {
            try {
                addType(processDependencyTypeBeforeAdding(type));
            } catch (OpenlNotCheckedException e) {
                addError(e);
            }
        }
    }

    protected void addGlobalTableProperties(CompiledDependency dependency) {
        var openClass = dependency.getCompiledOpenClass().getOpenClassWithErrors();
        if (openClass instanceof XlsModuleOpenClass xlsModuleOpenClass) {
            addGlobalTableProperties(xlsModuleOpenClass.getGlobalTableProperties());
        }
    }

    /**
     * Add methods form dependent modules to current one.
     *
     * @param dependency compiled dependency module
     */
    protected void addMethods(CompiledDependency dependency) throws DuplicatedMethodException {
        var compiledOpenClass = dependency.getCompiledOpenClass();
        var dependencyClass = compiledOpenClass.getOpenClassWithErrors();
        var dependencyModel = dependencyClass instanceof XlsModuleOpenClass module ? module.getPropertyModel()
                : propertyModel;
        for (IOpenMethod dependencyMethod : dependencyClass.getMethods()) {
            // filter constructor and getOpenClass methods of dependency modules
            //
            if (!dependencyMethod.isConstructor() && !(dependencyMethod instanceof GetOpenClass)) {
                try {
                    if (isDependencyMethodInheritable(dependencyMethod)) {
                        DependencyTablesCheck.mistakes(dependencyMethod, dependencyModel, propertyModel)
                            .stream()
                            .filter(dependencyMistakes::add)
                            .forEach(mistake -> addError(new OpenlNotCheckedException(mistake)));
                        addMethod(dependencyMethod);
                    }
                } catch (OpenlNotCheckedException e) {
                    log.debug("An exception occurred during adding the method '{}'.",
                            MethodUtil.printMethod(dependencyMethod.getName(),
                                    dependencyMethod.getSignature().getParameterTypes()),
                            e);
                    addError(e);
                }
            }
        }
    }

    private static boolean isDependencyMethodInheritable(IOpenMethod openMethod) {
        return !(openMethod instanceof TestSuiteMethod);
    }

    private static boolean isDependencyFieldInheritable(IOpenField openField) {
        return openField instanceof ConstantOpenField
                || openField instanceof DataOpenField field && XlsNodeTypes.XLS_DATA.equals(field.getNodeType());
    }

    public void applyToDependentParsedCode(IParsedCode parsedCode) {
        Objects.requireNonNull(parsedCode, "parsedCode cannot be null");
        if (parsedCode.getTopNode() instanceof XlsModuleSyntaxNode xlsModuleSyntaxNode) {
            for (String value : getImports()) {
                xlsModuleSyntaxNode.addImport(value);
            }
        }
    }

    public SpreadsheetResultOpenClass getSpreadsheetResultOpenClassWithResolvedFieldTypes() {
        return spreadsheetResultOpenClass;
    }

    public XlsMetaInfo getXlsMetaInfo() {
        return (XlsMetaInfo) xlsMetaInfo;
    }

    @Override
    public void addField(IOpenField openField) {
        Map<String, IOpenField> fields = fieldMap();
        var existedField = fields.get(openField.getName());
        if (existedField != null) {
            if (openField instanceof DataOpenField field && existedField instanceof DataOpenField field1 && XlsNodeTypes.XLS_DATA
                    .equals(field.getNodeType()) && XlsNodeTypes.XLS_DATA
                    .equals(field1.getNodeType())) {
                return;
            }
            // A constant inherited through two dependencies can return a fresh array on each read.
            if (openField instanceof ConstantOpenField field && existedField instanceof ConstantOpenField existing
                    && field.getType().equals(existing.getType())
                    && (declarationOf(field) == declarationOf(existing)
                    || Objects.equals(field.getValue(), existing.getValue()))) {
                return;
            }
            throw new DuplicatedFieldException(kindOf(openField), openField.getName());
        }
        var f = processFieldBeforeAdding(openField);
        fields.put(f.getName(), f);
        addFieldToLowerCaseMap(f);
    }

    /** What a field is to the author: a Test, Run or Data table is declared as a field named after the table. */
    private static String kindOf(IOpenField openField) {
        if (openField instanceof DataOpenField table) {
            return switch (table.getNodeType()) {
                case XLS_TEST_METHOD -> "Test table";
                case XLS_RUN_METHOD -> "Run table";
                default -> "Data table";
            };
        }
        return "Field";
    }

    private static String extractContextParameter(IMethodSignature methodSignature, int index) {
        if (methodSignature instanceof MethodSignature signature) {
            var parameterDeclaration = signature
                    .getParameterDeclaration(index);
            return parameterDeclaration.getContextProperty();
        }
        return null;
    }

    /**
     * Adds method to <code>XlsModuleOpenClass</code>.
     *
     * @param method method object
     */
    @Override
    public void addMethod(IOpenMethod method) {
        if (method instanceof OpenMethodDispatcher dispatcher) {
            /*
             * Dispatcher method should be added by adding all candidates of the specified dispatcher to current
             * XlsModuleOpenClass(it will cause adding methods to dispatcher of current module or creating new
             * dispatcher in current module).
             *
             * Previously there was problems because dispatcher from dependency was either added to dispatcher of
             * current module(dispatcher as a candidate in another dispatcher) or added to current module and was
             * modified during the current module processing.
             */
            for (IOpenMethod candidate : dispatcher.getCandidates()) {
                addMethod(candidate);
            }
            return;
        }
        IOpenMethod m = WrapperLogic.wrapOpenMethod(method, this, false);

        // Checks that method already exists in the class. If it already
        // exists then "overload" it's using decorator; otherwise - just add to
        // the class.
        //
        var existedMethod = getDeclaredMethod(m.getName(), m.getSignature().getParameterTypes());

        if (existedMethod != null) {
            addToExistedMethod(method, m, existedMethod);
        } else {
            // Just wrap original method with dispatcher functionality.
            //

            // A rule called by its id property runs whatever the runtime context is, so it is never dispatched.
            if (dispatchingValidationEnabled && !(m instanceof TestSuiteMethod)
                    && !(m instanceof ExecutableRulesMethod rulesMethod && rulesMethod.isAlias())
                    && TablePropertyDefinitionUtils.isDimensionalPropertyPresented(m)) {
                // Create dispatcher for existed method.
                //
                var dispatcher = getOpenMethodDispatcher(m);

                IOpenMethod openMethod = WrapperLogic.wrapOpenMethod(dispatcher, this, false);

                super.addMethod(openMethod);

            } else {
                super.addMethod(m);
            }
        }
    }

    /**
     * Adds the wrapped method as an overload of the existed method with the same signature. A test suite method is
     * only checked to be the same as the existed one.
     *
     * @param method the method to add
     * @param m      the wrapped method to add
     * @throws DuplicatedMethodException when the methods differ in the return type or in the context parameters
     */
    private void addToExistedMethod(IOpenMethod method, IOpenMethod m, IOpenMethod existedMethod) {
        if (method instanceof TestSuiteMethod) {
            DuplicateMemberThrowExceptionHelper.throwDuplicateMethodExceptionIfMethodsAreNotTheSame(method,
                    existedMethod);
            return;
        }

        if (!existedMethod.getType().equals(m.getType())) {
            var message = "Method '%s' is already defined with another return type '%s'.".formatted(
                    MethodUtil.printSignature(m, INamedThing.REGULAR),
                    existedMethod.getType().getDisplayName(0));
            throw new DuplicatedMethodException(message, method);
        }

        // A dispatcher over the versions merged so far does not keep the context parameters; its versions do.
        var existedMethodSignature = (existedMethod instanceof OpenMethodDispatcher versions
                ? versions.getTargetMethod()
                : existedMethod).getSignature();
        var candidateMethodSignature = method.getSignature();
        for (var i = 0; i < existedMethodSignature.getNumberOfParameters(); i++) {
            if (!Objects.equals(extractContextParameter(existedMethodSignature, i),
                    extractContextParameter(candidateMethodSignature, i))) {
                var message = "Method '%s' is already defined with another set of context parameters.".formatted(
                        MethodUtil.printSignature(method, INamedThing.REGULAR));
                throw new DuplicatedMethodException(message, method);
            }
        }

        // Checks the instance of existed method. If it's the
        // OpenMethodDecorator then just add the method-candidate to
        // decorator; otherwise - replace existed method with new instance
        // of OpenMethodDecorator for existed method and add new one.
        //
        if (existedMethod instanceof OpenMethodDispatcher dispatcher) {
            super.removeMethod(existedMethod);
            try {
                dispatcher.addMethod(m);
            } finally {
                super.addMethod(existedMethod);
            }
        } else {
            if (!m.equals(existedMethod)) {
                // Create decorator for existed method.
                //
                var dispatcher = getOpenMethodDispatcher(existedMethod);
                var wrappedDispatcher = (OpenMethodDispatcher) WrapperLogic
                        .wrapOpenMethod(dispatcher, this, false);
                wrappedDispatcher.addMethod(m);
                super.removeMethod(existedMethod);
                super.addMethod(wrappedDispatcher);
            }
        }
    }

    private OpenMethodDispatcher getOpenMethodDispatcher(IOpenMethod method) {
        return new MatchingOpenMethodDispatcher(method, this);
    }

    public void removeUnboundDataField(String uri) {
        if (fieldMap().values().removeIf(field -> field instanceof DataOpenField data
                && data.getDeclaringClass() == this
                && data.getData() == null
                && uri.equals(data.getUri()))) {
            forgetLowerCaseFieldMaps();
        }
    }

    @Override
    public void clearForExecutionMode() {
        super.clearForExecutionMode();
        dataBase.clearOddDataForExecutionMode();
        rulesModuleBindingContext = null;
        spreadsheetResultOpenClass.clearForExecutionMode();
        for (IOpenMethod openMethod : getMethods()) {
            clearForExecutionMode(openMethod);
        }
    }

    private void clearForExecutionMode(IOpenMethod openMethod) {
        if (openMethod instanceof OpenMethodDispatcher dispatcher) {
            for (IOpenMethod candidate : dispatcher.getCandidates()) {
                clearForExecutionMode(candidate);
            }
        } else if (openMethod instanceof ExecutableRulesMethod method) {
            method.clearForExecutionMode();
        }
    }

    public void completeOpenClassBuilding() {
        addTestSuiteMethodsFromDependencies(); // Test method from dependencies
        // should use methods from this
        // class.
    }

    private TestSuiteMethod createNewTestSuiteMethod(TestSuiteMethod testSuiteMethod) {
        var method = testSuiteMethod.getTestedMethod();
        var newTargetMethod = getDeclaredMethod(method.getName(), method.getSignature().getParameterTypes());
        if (newTargetMethod == null) {
            newTargetMethod = method;
        }
        var copy = new TestSuiteMethod(newTargetMethod, testSuiteMethod);
        copy.setModuleName(testSuiteMethod.getModuleName());
        return copy;
    }

    /**
     * Refuses a custom spreadsheet result type whose name is taken by one whose bean class is already made. Such a
     * type is registered under its name and its short name only, so only these two are looked at.
     */
    private void validateType(IOpenClass type) {
        if (type instanceof CustomSpreadsheetResultOpenClass) {
            var name = type.getName();
            for (var key : List.of(name, shortNameOf(name))) {
                if (findType(key) instanceof CustomSpreadsheetResultOpenClass csrType
                        && name.equals(csrType.getName()) && csrType.isBeanClassInitialized()) {
                    throw new IllegalStateException("This module does not support adding '%s' custom spreadsheet result types. Bean class has already been initialized for existing custom spreadsheet result type.".formatted(
                            name));
                }
            }
        }
    }

    /** The short name of a custom spreadsheet result type, with the short prefix of its name. */
    private static String shortNameOf(String name) {
        return (Spreadsheet.SPREADSHEETRESULT_SHORT_TYPE_PREFIX
                + name.substring(Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX.length())).intern();
    }

    @Override
    public void addType(IOpenClass type) {
        validateType(type);
        if (type instanceof DomainOpenClass) {
            addType(type.getName(), type, false);
        } else {
            addType(type.getName(), type, true);
            if (type instanceof CustomSpreadsheetResultOpenClass) {
                addType(shortNameOf(type.getName()), type, false);
            } else {
                addType(type.getJavaName(), type, false);
            }
        }
    }

    protected void addTestSuiteMethodsFromDependencies() {
        for (CompiledDependency dependency : this.getDependencies()) {
            for (IOpenMethod dependencyMethod : dependency.getCompiledOpenClass()
                    .getOpenClassWithErrors()
                    .getMethods()) {
                if (dependencyMethod instanceof TestSuiteMethod testSuiteMethod) {
                    try {
                        var newTestSuiteMethod = createNewTestSuiteMethod(testSuiteMethod);
                        addMethod(newTestSuiteMethod);
                    } catch (OpenlNotCheckedException e) {
                        addError(e);
                    }
                }
            }
        }
    }

    public void addExternalXlsModuleOpenClass(XlsModuleOpenClass xlsModuleOpenClass) {
        if (xlsModuleOpenClass != null) {
            this.externalXlsModuleOpenClasses.add(xlsModuleOpenClass);
        }
    }

    public Collection<XlsModuleOpenClass> getExternalXlsModuleOpenClasses() {
        return Collections.unmodifiableCollection(this.externalXlsModuleOpenClasses);
    }

    private void addError(Throwable e) {
        BindHelper.processError(e, rulesModuleBindingContext);
    }

    @Override
    public boolean equals(Object o) {
        return this == o;
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }

    /**
     * Keeps a call of msg that a table of the module writes a key in. The call is checked against the messages of
     * the module a compilation starts from, which a rule called through it reads at runtime.
     */
    public void addMessageCall(MessageCall call) {
        messageCalls.add(call);
    }

    /** The calls of msg that the tables of the module write a key in, in the order they are bound. */
    public Collection<MessageCall> getMessageCalls() {
        return Collections.unmodifiableCollection(messageCalls);
    }
}
