package org.openl.rules.table.properties.def;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.apache.commons.lang3.ArrayUtils;

import org.openl.rules.convertor.IString2DataConvertor;
import org.openl.rules.convertor.String2DataConvertorFactory;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.table.properties.TableProperties;
import org.openl.rules.table.properties.inherit.InheritanceLevel;
import org.openl.rules.table.properties.inherit.PropertiesChecker;
import org.openl.types.IOpenMethod;
import org.openl.util.StringUtils;

/**
 * Helper methods, for working with properties.<br>
 * See also {@link PropertiesChecker} for more methods.
 *
 * @author DLiauchuk
 */
public final class TablePropertyDefinitionUtils {

    private static final TablePropertyDefinition[] NO_PROPERTIES = new TablePropertyDefinition[0];
    private static final XlsNodeTypes[] ANY_TABLE_TYPE = new XlsNodeTypes[0];

    private TablePropertyDefinitionUtils() {
    }

    private static final Map<String, Object> PROPERTIES_MAP_TO_BE_SET_BY_DEFAULT;
    private static final Map<String, Object> GLOBAL_PROPERTIES_MAP_TO_BE_SET_BY_DEFAULT;

    static {
        var propertiesToBeSetByDefault = Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
                .filter(propDefinition -> propDefinition.getDefaultValue() != null)
                .toList();

        var propertiesMapToBeSetByDefault = new HashMap<String, Object>();

        for (TablePropertyDefinition propertyWithDefaultValue : propertiesToBeSetByDefault) {
            var defaultPropertyName = propertyWithDefaultValue.getName();
            TablePropertyDefinition propertyDefinition = TablePropertyDefinitionUtils
                    .getPropertyByName(defaultPropertyName);
            Class<?> defaultPropertyValueType = propertyDefinition.getType().getInstanceClass();

            IString2DataConvertor converter = String2DataConvertorFactory.getConvertor(defaultPropertyValueType);
            var defaultValue = converter.parse(propertyWithDefaultValue.getDefaultValue(),
                    propertyWithDefaultValue.getFormat());

            propertiesMapToBeSetByDefault.put(defaultPropertyName, defaultValue);
        }

        PROPERTIES_MAP_TO_BE_SET_BY_DEFAULT = Collections.unmodifiableMap(propertiesMapToBeSetByDefault);
        var globalDefaultProperties = Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
                .filter(definition -> definition.getInheritanceLevel() != null
                        && Arrays.asList(definition.getInheritanceLevel()).contains(InheritanceLevel.GLOBAL))
                .toList();
        var defaultGlobalProperties = new HashMap<String, Object>();
        for (TablePropertyDefinition tablePropertyDefinition : globalDefaultProperties) {
            var v = TablePropertyDefinitionUtils.getPropertiesMapToBeSetByDefault()
                    .get(tablePropertyDefinition.getName());
            if (v != null) {
                defaultGlobalProperties.put(tablePropertyDefinition.getName(), v);
            }
        }
        GLOBAL_PROPERTIES_MAP_TO_BE_SET_BY_DEFAULT = Collections.unmodifiableMap(defaultGlobalProperties);
    }

    private static String[] dimensionalTablePropertiesNames;

    /**
     * Gets the array of properties names that are dimensional.
     *
     * @return names of properties that are dimensional.
     */
    public static String[] getDimensionalTablePropertiesNames() {
        if (dimensionalTablePropertiesNames == null) {
            dimensionalTablePropertiesNames = getDimensionalTableProperties().stream()
                    .map(TablePropertyDefinition::getName)
                    .toArray(String[]::new);
        }
        return dimensionalTablePropertiesNames;
    }

    /** The names of the properties of a project that tell the versions of a table apart, in their order. */
    public static List<String> getDimensionalTablePropertiesNames(PropertyDefinitions definitions) {
        return definitions.all()
                .stream()
                .filter(TablePropertyDefinition::isDimensional)
                .map(TablePropertyDefinition::getName)
                .toList();
    }

    private static List<TablePropertyDefinition> dimensionalTableProperties;

    /**
     * Gets the array of properties names that are dimensional.
     *
     * @return names of properties that are dimensional.
     */
    public static List<TablePropertyDefinition> getDimensionalTableProperties() {
        if (dimensionalTableProperties == null) {
            dimensionalTableProperties = Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
                    .filter(TablePropertyDefinition::isDimensional)
                    .toList();
        }
        return dimensionalTableProperties;
    }

    /**
     * Tells whether the table of the method carries a property that makes it one of several versions.
     *
     * <p>Which version answers a call of such a method is decided at run time.
     */
    public static boolean isDimensionalPropertyPresented(IOpenMethod method) {
        var properties = PropertiesHelper.getTableProperties(method);
        if (properties == null) {
            return false;
        }
        return properties.getAllDimensionalProperties()
                .keySet()
                .stream()
                .anyMatch(name -> StringUtils.isNotEmpty(properties.getPropertyValueAsString(name)));
    }

    public static Map<String, Object> getGlobalPropertiesToBeSetByDefault() {
        return GLOBAL_PROPERTIES_MAP_TO_BE_SET_BY_DEFAULT;
    }

    public static String getDefaultValueForProperty(String propertyName) {
        return Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
                .filter(e -> Objects.equals(e.getName(), propertyName))
                .map(TablePropertyDefinition::getDefaultValue)
                .findFirst()
                .orElse(null);
    }

    /**
     * Gets the display name of the property by the given name
     *
     * @return diplayName
     */
    public static String getPropertyDisplayName(String name) {
        for (TablePropertyDefinition propDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if (propDefinition.getName().equals(name)) {
                return propDefinition.getDisplayName();
            }
        }
        return null;
    }

    /**
     * Gets the property by its given name
     *
     * @return property definition
     */
    public static TablePropertyDefinition getPropertyByName(String name) {
        for (TablePropertyDefinition propDefinition : DefaultPropertyDefinitions.getDefaultDefinitions()) {
            if (propDefinition.getName().equals(name)) {
                return propDefinition;
            }
        }
        return null;
    }

    public static Class<?> getTypeByPropertyName(String propertyName) {
        TablePropertyDefinition tablePropertyDefinition = TablePropertyDefinitionUtils.getPropertyByName(propertyName);
        if (tablePropertyDefinition != null) {
            return tablePropertyDefinition.getType().getInstanceClass();
        }
        return null;
    }

    public static boolean isPropertyExist(String propertyName) {
        return getPropertyByName(propertyName) != null;
    }

    /**
     * Gets map of properties that must me set for every table by default.
     *
     * @return list of properties.
     */
    public static Map<String, Object> getPropertiesMapToBeSetByDefault() {
        return PROPERTIES_MAP_TO_BE_SET_BY_DEFAULT;
    }

    /**
     * Gets list of properties that are marked as system.
     *
     * @return list of properties.
     */
    public static List<TablePropertyDefinition> getSystemProperties() {
        return Arrays.stream(DefaultPropertyDefinitions.getDefaultDefinitions())
                .filter(TablePropertyDefinition::isSystem)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    public static TablePropertyDefinition[] getDefaultDefinitionsForTable(String tableType) {
        return getDefaultDefinitionsForTable(tableType, null, false);
    }

    public static TablePropertyDefinition[] getDefaultDefinitionsForTable(String tableType,
                                                                          InheritanceLevel inheritanceLevel,
                                                                          boolean ignoreSystem) {
        return getDefinitionsForTable(PropertyDefinitions.builtIn(), tableType, inheritanceLevel, ignoreSystem);
    }

    /**
     * The properties of a project a table of the type may hold.
     *
     * @param definitions      the definitions of the properties of the project
     * @param tableType        the type of the table
     * @param inheritanceLevel the level the property is set at, or {@code null} for any level
     * @param ignoreSystem     whether the properties OpenL Studio fills in are left out
     */
    public static TablePropertyDefinition[] getDefinitionsForTable(PropertyDefinitions definitions,
                                                                   String tableType,
                                                                   InheritanceLevel inheritanceLevel,
                                                                   boolean ignoreSystem) {
        var resultDefinitions = new ArrayList<TablePropertyDefinition>();

        for (TablePropertyDefinition propertyDefinition : definitions.all()) {
            var name = propertyDefinition.getName();
            if (PropertiesChecker.isPropertySuitableForTableType(definitions, name, tableType) && (inheritanceLevel == null // any
                    // level
                    || ArrayUtils.contains(propertyDefinition.getInheritanceLevel(),
                    inheritanceLevel)) && (!ignoreSystem || !propertyDefinition.isSystem())) {
                resultDefinitions.add(propertyDefinition);
            }
        }

        return resultDefinitions.toArray(NO_PROPERTIES);
    }

    /**
     * Gets the table types in which this property can be defined.
     *
     * @return the table types in which this property can be defined. An empty array if the property can be defined
     * for each type of tables.
     */
    public static XlsNodeTypes[] getSuitableTableTypes(String propertyName) {
        var propDefinition = getPropertyByName(propertyName);
        var tableTypes = propDefinition == null ? null : propDefinition.getTableType();
        return tableTypes == null ? ANY_TABLE_TYPE : tableTypes;
    }

    public static Map<String, Object> mergeGlobalProperties(Map<String, Object> properties1,
                                                            Map<String, Object> properties2) {
        if (properties1 == null) {
            return properties2;
        }
        if (properties2 == null) {
            return properties1;
        }
        var mergedGlobalProperties = new HashMap<>(properties1);
        var keys = new HashSet<>(properties1.keySet());
        keys.addAll(properties2.keySet());
        for (String key : keys) {
            var v1 = properties1.get(key);
            var v2 = properties2.get(key);
            if (v1 == null && properties2.containsKey(key)) {
                mergedGlobalProperties.put(key, v2);
            } else if (v2 == null && properties1.containsKey(key)) {
                mergedGlobalProperties.put(key, v1);
            } else if (!Objects.equals(v1, v2)) {
                mergeDifferentValues(mergedGlobalProperties, key, v1, v2);
            } else {
                mergedGlobalProperties.put(key, v1);
            }
        }
        return mergedGlobalProperties;
    }

    private static void mergeDifferentValues(Map<String, Object> mergedGlobalProperties,
                                             String key,
                                             Object v1,
                                             Object v2) {
        Object defaultValue = getDefaultValueForProperty(key);
        if (Objects.equals(defaultValue, v1)) {
            mergedGlobalProperties.put(key, v2);
        } else if (Objects.equals(defaultValue, v2)) {
            mergedGlobalProperties.put(key, v1);
        } else if (v1 instanceof Comparable comparable && v2 instanceof Comparable && v1.getClass() == v2.getClass()) {
            mergedGlobalProperties.put(key, comparable.compareTo(v2) < 0 ? v1 : v2);
        }
        throw new IllegalStateException("Failed to merge global properties.");
    }

    public static ITableProperties buildGlobalTableProperties() {
        return buildGlobalTableProperties(null);
    }

    public static ITableProperties buildGlobalTableProperties(Map<String, Object> globalProperties) {
        var globalTableProperties = new TableProperties();
        if (globalProperties != null) {
            globalTableProperties.setGlobalProperties(globalProperties);
        }
        globalTableProperties.setDefaultProperties(TablePropertyDefinitionUtils.getGlobalPropertiesToBeSetByDefault());
        globalTableProperties.setCurrentTableType(XlsNodeTypes.XLS_PROPERTIES.toString());
        return globalTableProperties;
    }
}
