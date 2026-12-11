package org.openl.rules.table.properties;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import lombok.RequiredArgsConstructor;

import org.openl.OpenL;
import org.openl.exception.OpenLCompilationException;
import org.openl.rules.binding.RulesModuleBindingContext;
import org.openl.rules.data.DataNodeBinder;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.properties.def.TablePropertyDefinitionUtils;
import org.openl.rules.table.properties.inherit.InheritanceLevel;
import org.openl.rules.table.properties.inherit.PropertiesChecker;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.types.IOpenClass;

/**
 * Loads all kinds of properties to tsn. At first load all properties defined in source table. Then load category,
 * module and default properties.
 *
 * @author DLiauchuk
 */
@RequiredArgsConstructor
public class PropertiesLoader {

    public static final String EXTERNAL_MODULE_PROPERTIES_KEY = "external-module-properties";

    private static final String PROPERTIES_SECTION_NAME = "Properties_Section";

    private final OpenL openl;
    private final RulesModuleBindingContext bindingContext;
    private final XlsModuleOpenClass module;

    /**
     * Load properties from source table as data table.
     *
     * @param tableSyntaxNode Tsn to load properties.
     * @throws OpenLCompilationException when the properties section cannot be bound as a data table.
     */
    private void loadPropertiesAsDataTable(TableSyntaxNode tableSyntaxNode) throws OpenLCompilationException {

        var propertySectionName = PROPERTIES_SECTION_NAME + tableSyntaxNode.getUri();
        var dataNodeBinder = new DataNodeBinder();

        var propertyTable = bindingContext.getDataBase().registerTable(propertySectionName, tableSyntaxNode);
        var definitions = module.getPropertyDefinitions();
        IOpenClass propertiesClass = TablePropertiesOpenClass.of(definitions);
        ILogicalTable propertiesSection = PropertiesHelper.getPropertiesTableSection(tableSyntaxNode.getTable());

        if (propertiesSection != null) {
            dataNodeBinder.processTable(propertyTable,
                    propertiesSection,
                    propertySectionName,
                    propertiesClass,
                    bindingContext,
                    openl,
                    false);

            var propertiesInstance = ((TableProperties[]) propertyTable.getDataArray())[0];
            propertiesInstance.setPropertiesSection(propertiesSection);
            propertiesInstance.useDefinitions(definitions);

            var tableType = tableSyntaxNode.getType();
            Set<String> propertyNamesToCheck = propertiesInstance.getTableProperties().keySet();

            PropertiesChecker.checkProperties(bindingContext,
                    propertyNamesToCheck,
                    tableSyntaxNode,
                    propertiesSection,
                    InheritanceLevel.TABLE,
                    definitions);
            PropertiesChecker.checkTexts(bindingContext,
                    propertiesInstance.getTableProperties(),
                    tableSyntaxNode,
                    propertiesSection,
                    module.getPropertyModel());

            propertiesInstance.setCurrentTableType(tableType);

            tableSyntaxNode.setTableProperties(propertiesInstance);
        }
    }

    /**
     * Load to tsn category properties from context.
     *
     * @param tableSyntaxNode Tsn to load properties.
     */
    private void loadCategoryProperties(TableSyntaxNode tableSyntaxNode) {

        var tableProperties = tableSyntaxNode.getTableProperties();
        var category = getCategory(tableSyntaxNode);
        var categoryPropertiesTsn = bindingContext
                .getTableSyntaxNode(RulesModuleBindingContext.CATEGORY_PROPERTIES_KEY + category);

        if (categoryPropertiesTsn != null) {
            var categoryProperties = categoryPropertiesTsn.getTableProperties();
            tableProperties.setCategoryProperties(categoryProperties.getAllProperties());
            tableProperties.setCategoryPropertiesTableSyntaxNode(categoryPropertiesTsn);
        }
    }

    private String getCategory(TableSyntaxNode tsn) {

        var tableProperties = tsn.getTableProperties();
        var category = tableProperties.getCategory();

        if (category != null) {
            return category;
        }
        return Objects.requireNonNull(tsn.getXlsSheetSourceCodeModule(), "The table has no sheet").getSheetName();
    }

    /**
     * Load to tsn module properties from context.
     *
     * @param tableSyntaxNode Tsn to load properties.
     */
    private void loadModuleProperties(TableSyntaxNode tableSyntaxNode) {

        var tableProperties = tableSyntaxNode.getTableProperties();
        var modulePropertiesTsn = bindingContext
                .getTableSyntaxNode(RulesModuleBindingContext.MODULE_PROPERTIES_KEY);

        if (tableProperties != null && modulePropertiesTsn != null) {
            var moduleProperties = modulePropertiesTsn.getTableProperties();
            tableProperties.setModuleProperties(moduleProperties.getAllProperties());
            tableProperties.setModulePropertiesTableSyntaxNode(modulePropertiesTsn);
        }
    }

    /**
     * Load to tsn module properties from context.
     *
     * @param tableSyntaxNode Tsn to load properties.
     */
    private void loadGlobalProperties(TableSyntaxNode tableSyntaxNode) {

        var tableProperties = tableSyntaxNode.getTableProperties();
        var globalPropertiesTsn = bindingContext
                .getTableSyntaxNode(RulesModuleBindingContext.GLOBAL_PROPERTIES_KEY);

        if (tableProperties != null) {
            if (globalPropertiesTsn != null) {
                var globalProperties = globalPropertiesTsn.getTableProperties();
                var tablePropertiesMergedWithModule = TablePropertyDefinitionUtils
                        .mergeGlobalProperties(globalProperties.getAllProperties(),
                                module.getGlobalTableProperties().getGlobalProperties());
                tableProperties.setGlobalProperties(tablePropertiesMergedWithModule);
                tableProperties.setGlobalPropertiesTableSyntaxNode(globalPropertiesTsn);
            } else {
                tableProperties.setGlobalProperties(module.getGlobalTableProperties().getGlobalProperties());
                tableProperties.setGlobalPropertiesTableSyntaxNode(
                        module.getGlobalTableProperties().getGlobalPropertiesTableSyntaxNode());
            }
        }
    }

    /**
     * Load to tsn default properties.
     *
     * @param tableSyntaxNode Tsn to load properties.
     */
    public void loadDefaultProperties(TableSyntaxNode tableSyntaxNode) {
        if (tableSyntaxNode.getTableProperties() == null) {
            createTableProperties(tableSyntaxNode);
        }

        var properties = tableSyntaxNode.getTableProperties();
        Map<String, Object> defaultProperties = TablePropertyDefinitionUtils.getPropertiesMapToBeSetByDefault();
        properties.setDefaultProperties(defaultProperties);
    }

    private void createTableProperties(TableSyntaxNode tableSyntaxNode) {

        var properties = new TableProperties();
        properties.useDefinitions(module.getPropertyDefinitions());
        properties.setCurrentTableType(tableSyntaxNode.getType());

        tableSyntaxNode.setTableProperties(properties);
    }

    public void loadProperties(TableSyntaxNode tsn) throws OpenLCompilationException {
        // Don`t need to load properties for Properties tables,
        // it will be processed during its binding.
        // author: DLiauchuk
        final var tableType = tsn.getType();
        if (!XlsNodeTypes.XLS_PROPERTIES.toString().equals(tableType)) {
            try {
                // An Environment table ignores its properties; the parser warns about them
                if (!XlsNodeTypes.XLS_ENVIRONMENT.toString().equals(tableType)) {
                    loadPropertiesAsDataTable(tsn);
                }
            } catch (Exception ex) {
                createTableProperties(tsn);
                throw ex;
            } finally {
                // Even when its own properties cannot be read, the table takes the inherited and the default ones
                if (tsn.getTableProperties() == null) {
                    createTableProperties(tsn);
                }
                loadExternalProperties(tsn);
                loadCategoryProperties(tsn);
                loadModuleProperties(tsn);
                loadGlobalProperties(tsn);
                loadDefaultProperties(tsn);
            }
        }
    }

    private void loadExternalProperties(TableSyntaxNode tsn) {

        var tableProperties = tsn.getTableProperties();
        var modulePropertiesTsn = bindingContext
                .getTableSyntaxNode(RulesModuleBindingContext.MODULE_PROPERTIES_KEY);
        ITableProperties moduleProperties = null;
        if (tableProperties != null && modulePropertiesTsn != null) {
            moduleProperties = modulePropertiesTsn.getTableProperties();
        }

        Map<String, Object> externalParams = bindingContext.getExternalParams();

        if (externalParams != null && externalParams.containsKey(EXTERNAL_MODULE_PROPERTIES_KEY) && externalParams
                .get(EXTERNAL_MODULE_PROPERTIES_KEY) instanceof ITableProperties externalProperties) {

            if (tsn.getTableProperties() == null) {
                createTableProperties(tsn);
            }

            var properties = tsn.getTableProperties();
            if (moduleProperties != null) {
                for (String key : externalProperties.getAllProperties().keySet()) {
                    if (moduleProperties.getAllProperties().containsKey(key)) {
                        var message = "Property '%s' is already defined via external properties.".formatted(key);
                        bindingContext.addError(SyntaxNodeExceptionUtils.createError(message,
                                PropertiesChecker.propertyNameNode(moduleProperties.getPropertiesSection(),
                                        key,
                                        modulePropertiesTsn)));
                    }
                }
            }

            properties.setExternalProperties(externalProperties.getAllProperties());
        }
    }
}
