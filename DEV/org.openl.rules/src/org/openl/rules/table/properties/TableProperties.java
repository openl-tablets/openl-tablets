package org.openl.rules.table.properties;

import java.lang.reflect.Array;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;

import lombok.Getter;
import lombok.Setter;

import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.inherit.InheritanceLevel;
import org.openl.rules.table.properties.inherit.PropertiesChecker;
import org.openl.util.ArrayTool;
import org.openl.util.EnumUtils;
import org.openl.util.StringUtils;
import org.openl.util.print.NicePrinter;
import org.openl.util.print.NicePrinterAdaptor;

public class TableProperties implements ITableProperties {

    private static final String EXPIRATION_DATE = "expirationDate";
    private static final String END_REQUEST_DATE = "endRequestDate";

    private final HashMap<String, Object> fieldValues = new HashMap<>();

    /** The definitions of the properties of the project the table belongs to. */
    private PropertyDefinitions definitions = PropertyDefinitions.builtIn();

    private String currentTableType;
    /**
     * Table section that contains properties in appropriate table in data source.
     */
    private ILogicalTable propertySection;

    @Getter
    @Setter
    private TableSyntaxNode globalPropertiesTableSyntaxNode;

    @Setter
    private TableSyntaxNode modulePropertiesTableSyntaxNode;

    @Setter
    private TableSyntaxNode categoryPropertiesTableSyntaxNode;

    @Getter
    private Map<String, Object> categoryProperties = Map.of();

    private Map<String, Object> externalModuleProperties = Map.of();

    @Getter
    private Map<String, Object> moduleProperties = Map.of();

    @Getter
    private Map<String, Object> globalProperties = Map.of();

    @Getter
    private Map<String, Object> defaultProperties = Map.of();

    /**
     * The result <code>{@link Map}</code> will contain all pairs from downLevelProperties and pairs from
     * upLevelProperties that are not defined in downLevelProperties. Ignore properties from upper level that can`t be
     * defined for current table type.
     *
     * @param downLevelProperties properties that are on the down level.
     * @param upLevelProperties   properties that are on the up level.
     * @return
     */
    // A property set to null on the lower level must stay null, which putIfAbsent and computeIfAbsent would override.
    @SuppressWarnings("java:S3824")
    private Map<String, Object> mergeLevelProperties(Map<String, Object> downLevelProperties,
                                                     Map<String, Object> upLevelProperties) {
        for (Entry<String, Object> upLevelProperty : upLevelProperties.entrySet()) {
            var upLevelPropertyName = upLevelProperty.getKey();
            var upLevelPropertyValue = upLevelProperty.getValue();

            if (PropertiesChecker.isPropertySuitableForTableType(definitions, upLevelPropertyName, currentTableType)
                    && !downLevelProperties.containsKey(upLevelPropertyName)) {
                downLevelProperties.put(upLevelPropertyName, upLevelPropertyValue);
            }
        }
        return downLevelProperties;
    }


    @Override
    public java.lang.String getName() {
        return (java.lang.String) getPropertyValue("name");
    }

    @Override
    public void setName(java.lang.String name) {
        setFieldValue("name", name);
        reset();
    }

    @Override
    public java.lang.String getCategory() {
        return (java.lang.String) getPropertyValue("category");
    }

    @Override
    public void setCategory(java.lang.String category) {
        setFieldValue("category", category);
        reset();
    }

    @Override
    public java.lang.String getCreatedBy() {
        return (java.lang.String) getPropertyValue("createdBy");
    }

    @Override
    public void setCreatedBy(java.lang.String createdBy) {
        setFieldValue("createdBy", createdBy);
        reset();
    }

    @Override
    public java.util.Date getCreatedOn() {
        return (java.util.Date) getPropertyValue("createdOn");
    }

    @Override
    public void setCreatedOn(java.util.Date createdOn) {
        setFieldValue("createdOn", createdOn);
        reset();
    }

    @Override
    public java.lang.String getModifiedBy() {
        return (java.lang.String) getPropertyValue("modifiedBy");
    }

    @Override
    public void setModifiedBy(java.lang.String modifiedBy) {
        setFieldValue("modifiedBy", modifiedBy);
        reset();
    }

    @Override
    public java.util.Date getModifiedOn() {
        return (java.util.Date) getPropertyValue("modifiedOn");
    }

    @Override
    public void setModifiedOn(java.util.Date modifiedOn) {
        setFieldValue("modifiedOn", modifiedOn);
        reset();
    }

    @Override
    public java.lang.String getDescription() {
        return (java.lang.String) getPropertyValue("description");
    }

    @Override
    public void setDescription(java.lang.String description) {
        setFieldValue("description", description);
        reset();
    }

    @Override
    public java.lang.String[] getTags() {
        return (java.lang.String[]) getPropertyValue("tags");
    }

    @Override
    public void setTags(java.lang.String... tags) {
        setFieldValue("tags", tags);
        reset();
    }

    @Override
    public java.util.Date getEffectiveDate() {
        return (java.util.Date) getPropertyValue("effectiveDate");
    }

    @Override
    public void setEffectiveDate(java.util.Date effectiveDate) {
        setFieldValue("effectiveDate", effectiveDate);
        reset();
    }

    @Override
    public java.util.Date getExpirationDate() {
        return (java.util.Date) getPropertyValue(EXPIRATION_DATE);
    }

    @Override
    public void setExpirationDate(java.util.Date expirationDate) {
        setFieldValue(EXPIRATION_DATE, expirationDate);
        reset();
    }

    @Override
    public java.util.Date getStartRequestDate() {
        return (java.util.Date) getPropertyValue("startRequestDate");
    }

    @Override
    public void setStartRequestDate(java.util.Date startRequestDate) {
        setFieldValue("startRequestDate", startRequestDate);
        reset();
    }

    @Override
    public java.util.Date getEndRequestDate() {
        return (java.util.Date) getPropertyValue(END_REQUEST_DATE);
    }

    @Override
    public void setEndRequestDate(java.util.Date endRequestDate) {
        setFieldValue(END_REQUEST_DATE, endRequestDate);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.CaRegionsEnum[] getCaRegions() {
        return constants("caRegions", org.openl.rules.enumeration.CaRegionsEnum.class);
    }

    @Override
    public void setCaRegions(org.openl.rules.enumeration.CaRegionsEnum... caRegions) {
        setFieldValue("caRegions", caRegions);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.CaProvincesEnum[] getCaProvinces() {
        return constants("caProvinces", org.openl.rules.enumeration.CaProvincesEnum.class);
    }

    @Override
    public void setCaProvinces(org.openl.rules.enumeration.CaProvincesEnum... caProvinces) {
        setFieldValue("caProvinces", caProvinces);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.CountriesEnum[] getCountry() {
        return constants("country", org.openl.rules.enumeration.CountriesEnum.class);
    }

    @Override
    public void setCountry(org.openl.rules.enumeration.CountriesEnum... country) {
        setFieldValue("country", country);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.RegionsEnum[] getRegion() {
        return constants("region", org.openl.rules.enumeration.RegionsEnum.class);
    }

    @Override
    public void setRegion(org.openl.rules.enumeration.RegionsEnum... region) {
        setFieldValue("region", region);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.CurrenciesEnum[] getCurrency() {
        return constants("currency", org.openl.rules.enumeration.CurrenciesEnum.class);
    }

    @Override
    public void setCurrency(org.openl.rules.enumeration.CurrenciesEnum... currency) {
        setFieldValue("currency", currency);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.LanguagesEnum[] getLang() {
        return constants("lang", org.openl.rules.enumeration.LanguagesEnum.class);
    }

    @Override
    public void setLang(org.openl.rules.enumeration.LanguagesEnum... lang) {
        setFieldValue("lang", lang);
        reset();
    }

    @Override
    public java.lang.String[] getLob() {
        return (java.lang.String[]) getPropertyValue("lob");
    }

    @Override
    public void setLob(java.lang.String... lob) {
        setFieldValue("lob", lob);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.OriginsEnum getOrigin() {
        var origin = getPropertyValue("origin");
        return origin instanceof String code ? constant(org.openl.rules.enumeration.OriginsEnum.class, code)
                : (org.openl.rules.enumeration.OriginsEnum) origin;
    }

    @Override
    public void setOrigin(org.openl.rules.enumeration.OriginsEnum origin) {
        setFieldValue("origin", origin);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.UsRegionsEnum[] getUsregion() {
        return constants("usregion", org.openl.rules.enumeration.UsRegionsEnum.class);
    }

    @Override
    public void setUsregion(org.openl.rules.enumeration.UsRegionsEnum... usregion) {
        setFieldValue("usregion", usregion);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.UsStatesEnum[] getState() {
        return constants("state", org.openl.rules.enumeration.UsStatesEnum.class);
    }

    @Override
    public void setState(org.openl.rules.enumeration.UsStatesEnum... state) {
        setFieldValue("state", state);
        reset();
    }

    @Override
    public java.lang.String getVersion() {
        return (java.lang.String) getPropertyValue("version");
    }

    @Override
    public void setVersion(java.lang.String version) {
        setFieldValue("version", version);
        reset();
    }

    @Override
    public java.lang.Boolean getActive() {
        return (java.lang.Boolean) getPropertyValue("active");
    }

    @Override
    public void setActive(java.lang.Boolean active) {
        setFieldValue("active", active);
        reset();
    }

    @Override
    public java.lang.String getId() {
        return (java.lang.String) getPropertyValue("id");
    }

    @Override
    public void setId(java.lang.String id) {
        setFieldValue("id", id);
        reset();
    }

    @Override
    public java.lang.String getBuildPhase() {
        return (java.lang.String) getPropertyValue("buildPhase");
    }

    @Override
    public void setBuildPhase(java.lang.String buildPhase) {
        setFieldValue("buildPhase", buildPhase);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.ValidateDTEnum getValidateDT() {
        return (org.openl.rules.enumeration.ValidateDTEnum) getPropertyValue("validateDT");
    }

    @Override
    public void setValidateDT(org.openl.rules.enumeration.ValidateDTEnum validateDT) {
        setFieldValue("validateDT", validateDT);
        reset();
    }

    @Override
    public java.lang.Boolean getFailOnMiss() {
        return (java.lang.Boolean) getPropertyValue("failOnMiss");
    }

    @Override
    public void setFailOnMiss(java.lang.Boolean failOnMiss) {
        setFieldValue("failOnMiss", failOnMiss);
        reset();
    }

    @Override
    public java.lang.String getScope() {
        return (java.lang.String) getPropertyValue("scope");
    }

    @Override
    public void setScope(java.lang.String scope) {
        setFieldValue("scope", scope);
        reset();
    }

    @Override
    public java.lang.Integer getPriority() {
        return (java.lang.Integer) getPropertyValue("priority");
    }

    @Override
    public void setPriority(java.lang.Integer priority) {
        setFieldValue("priority", priority);
        reset();
    }

    @Override
    public java.lang.String getDatatypePackage() {
        return (java.lang.String) getPropertyValue("datatypePackage");
    }

    @Override
    public void setDatatypePackage(java.lang.String datatypePackage) {
        setFieldValue("datatypePackage", datatypePackage);
        reset();
    }

    @Override
    public java.lang.String getSpreadsheetResultPackage() {
        return (java.lang.String) getPropertyValue("spreadsheetResultPackage");
    }

    @Override
    public void setSpreadsheetResultPackage(java.lang.String spreadsheetResultPackage) {
        setFieldValue("spreadsheetResultPackage", spreadsheetResultPackage);
        reset();
    }

    @Override
    public java.lang.Boolean getCacheable() {
        return (java.lang.Boolean) getPropertyValue("cacheable");
    }

    @Override
    public void setCacheable(java.lang.Boolean cacheable) {
        setFieldValue("cacheable", cacheable);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.RecalculateEnum getRecalculate() {
        return (org.openl.rules.enumeration.RecalculateEnum) getPropertyValue("recalculate");
    }

    @Override
    public void setRecalculate(org.openl.rules.enumeration.RecalculateEnum recalculate) {
        setFieldValue("recalculate", recalculate);
        reset();
    }

    @Override
    public org.openl.rules.enumeration.DTEmptyResultProcessingEnum getEmptyResultProcessing() {
        return (org.openl.rules.enumeration.DTEmptyResultProcessingEnum) getPropertyValue("emptyResultProcessing");
    }

    @Override
    public void setEmptyResultProcessing(
            org.openl.rules.enumeration.DTEmptyResultProcessingEnum emptyResultProcessing) {
        setFieldValue("emptyResultProcessing", emptyResultProcessing);
        reset();
    }

    @Override
    public java.lang.String getPrecision() {
        return (java.lang.String) getPropertyValue("precision");
    }

    @Override
    public void setPrecision(java.lang.String precision) {
        setFieldValue("precision", precision);
        reset();
    }

    @Override
    public java.lang.Boolean getTableStructureDetails() {
        return (java.lang.Boolean) getPropertyValue("tableStructureDetails");
    }

    @Override
    public void setTableStructureDetails(java.lang.Boolean tableStructureDetails) {
        setFieldValue("tableStructureDetails", tableStructureDetails);
        reset();
    }

    @Override
    public java.lang.Boolean getAutoType() {
        return (java.lang.Boolean) getPropertyValue("autoType");
    }

    @Override
    public void setAutoType(java.lang.Boolean autoType) {
        setFieldValue("autoType", autoType);
        reset();
    }

    @Override
    public java.lang.Boolean getCalculateAllCells() {
        return (java.lang.Boolean) getPropertyValue("calculateAllCells");
    }

    @Override
    public void setCalculateAllCells(java.lang.Boolean calculateAllCells) {
        setFieldValue("calculateAllCells", calculateAllCells);
        reset();
    }

    @Override
    public java.lang.Boolean getParallel() {
        return (java.lang.Boolean) getPropertyValue("parallel");
    }

    @Override
    public void setParallel(java.lang.Boolean parallel) {
        setFieldValue("parallel", parallel);
        reset();
    }

    @Override
    public java.lang.String getNature() {
        return (java.lang.String) getPropertyValue("nature");
    }

    @Override
    public void setNature(java.lang.String nature) {
        setFieldValue("nature", nature);
        reset();
    }

    /**
     * The values of a property of a built-in list as the constants of its enum.
     *
     * <p>A project may give the list codes of its own. The constants of those codes are returned then, and a code
     * the enum does not have is left out; every code is read with {@link #getPropertyValue(String)}.
     */
    @SuppressWarnings("unchecked")
    private <E extends Enum<E>> E[] constants(String name, Class<E> type) {
        var value = getPropertyValue(name);
        if (value instanceof String[] codes) {
            return Arrays.stream(codes)
                .map(code -> constant(type, code))
                .filter(Objects::nonNull)
                .toArray(size -> (E[]) Array.newInstance(type, size));
        }
        return (E[]) value;
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String code) {
        try {
            return Enum.valueOf(type, code);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public Object getPropertyValue(String key) {
        return getAllProperties().get(key);
    }

    @Override
    public String getPropertyValueAsString(String key) {
        var propValue = getPropertyValue(key);
        if (propValue == null) {
            return null;
        }
        String result = null;
        if (propValue instanceof Date date) {
            var definition = definitions.byName(key);
            var format = definition == null ? null : definition.getFormat();
            if (format != null) {
                var dateFormat = new SimpleDateFormat(format);
                result = dateFormat.format(date);
            }
        } else if (EnumUtils.isEnum(propValue)) {
            result = ((Enum<?>) propValue).name();
        } else if (EnumUtils.isEnumArray(propValue)) {

            var enums = (Object[]) propValue;

            if (!ArrayTool.isEmpty(enums)) {

                String[] names = EnumUtils.getNames(enums);
                result = String.join(",", names);
            } else {
                result = "";
            }
        } else if (propValue.getClass().isArray()) {
            var array = (Object[]) propValue;
            if (!ArrayTool.isEmpty(array)) {
                result = StringUtils.join(array, ",");
            } else {
                result = "";
            }
        } else {
            result = propValue.toString();
        }
        return result;
    }

    @Override
    public InheritanceLevel getPropertyLevelDefinedOn(String propertyName) {
        if (getTableProperties().containsKey(propertyName)) {
            return InheritanceLevel.TABLE;
        } else if (getCategoryProperties().containsKey(propertyName)) {
            return InheritanceLevel.CATEGORY;
        } else if (getModuleProperties().containsKey(propertyName)) {
            return InheritanceLevel.MODULE;
        } else if (getExternalProperties().containsKey(propertyName)) {
            return InheritanceLevel.EXTERNAL;
        }
        return null;
    }

    @Override
    public ILogicalTable getPropertiesSection() {
        return propertySection;
    }

    @Override
    public void setPropertiesSection(ILogicalTable propertySection) {
        this.propertySection = propertySection;
    }

    @Override
    public TableSyntaxNode getInheritedPropertiesTableSyntaxNode(InheritanceLevel inheritanceLevel) {
        if (InheritanceLevel.MODULE.equals(inheritanceLevel)) {
            return modulePropertiesTableSyntaxNode;
        } else if (InheritanceLevel.CATEGORY.equals(inheritanceLevel)) {
            return categoryPropertiesTableSyntaxNode;
        }
        return null;
    }

    private Map<String, Object> allProperties;

    private Map<String, Object> allDimensionalProperties;

    @Override
    public Map<String, Object> getAllProperties() {
        if (allProperties != null) {
            return allProperties;
        }
        var tableAndCategoryProp = mergeLevelProperties(new HashMap<>(fieldValues), categoryProperties);
        var tableAndCategoryAndModuleProp = mergeLevelProperties(tableAndCategoryProp,
                moduleProperties);
        var tableAndCategoryAndModuleAndGlobalProp = mergeLevelProperties(tableAndCategoryAndModuleProp,
                globalProperties);
        var tableAndCategoryAndModuleAndGlobalAndExternalProp = mergeLevelProperties(
                tableAndCategoryAndModuleAndGlobalProp,
                externalModuleProperties);
        var allTableProperties = mergeLevelProperties(tableAndCategoryAndModuleAndGlobalAndExternalProp,
                defaultProperties);
        allProperties = Collections.unmodifiableMap(allTableProperties);
        return allProperties;
    }

    public void setFieldValue(String name, Object value) {
        fieldValues.put(name, preprocess(name, value));
    }

    /**
     * Tells which project the table belongs to, by the definitions of its properties. A table takes the built-in
     * definitions until it is told.
     */
    public void useDefinitions(PropertyDefinitions definitions) {
        this.definitions = definitions;
        reset();
    }

    @Override
    public PropertyDefinitions getDefinitions() {
        return definitions;
    }

    /** Sets the value of a property by its name, as the setter of the property does. */
    public void setPropertyValue(String name, Object value) {
        setFieldValue(name, value);
        reset();
    }

    @Override
    public Map<String, Object> getTableProperties() {
        return Collections.unmodifiableMap(fieldValues);
    }

    @Override
    public Map<String, Object> getAllDimensionalProperties() {
        if (allDimensionalProperties == null) {
            var tmp = new HashMap<String, Object>();
            Map<String, Object> props = getAllProperties();
            for (Map.Entry<String, Object> property : props.entrySet()) {
                var propName = property.getKey();
                if (definitions.isDimensional(propName)) {
                    tmp.put(propName, property.getValue());
                }
            }
            allDimensionalProperties = Collections.unmodifiableMap(tmp);
        }
        return allDimensionalProperties;
    }

    private void reset() {
        allProperties = null;
        allDimensionalProperties = null;
    }

    @Override
    public void setCategoryProperties(Map<String, Object> categoryProperties) {
        this.categoryProperties = categoryProperties == null ? Map.of() : extractPropertiesMap(categoryProperties);
        reset();
    }

    @Override
    public void setModuleProperties(Map<String, Object> moduleProperties) {
        this.moduleProperties = moduleProperties == null ? Map.of() : extractPropertiesMap(moduleProperties);
        reset();
    }

    @Override
    public void setGlobalProperties(Map<String, Object> globalProperties) {
        this.globalProperties = globalProperties == null ? Map.of() : extractPropertiesMap(globalProperties);
        reset();
    }

    @Override
    public void setDefaultProperties(Map<String, Object> defaultProperties) {
        this.defaultProperties = defaultProperties == null ? Map.of() : Collections.unmodifiableMap(defaultProperties);
        reset();
    }

    @Override
    public void setCurrentTableType(String currentTableType) {
        this.currentTableType = currentTableType;
        reset();
    }

    @Override
    public Map<String, Object> getExternalProperties() {
        return externalModuleProperties;
    }

    @Override
    public void setExternalProperties(Map<String, Object> externalProperties) {
        this.externalModuleProperties = externalProperties == null ? Map.of() : extractPropertiesMap(externalProperties);
        reset();
    }

    /**
     * The properties whose value stands for the close of the day it names.
     *
     * <p>A table stays in force through its last day, so the moment such a property is kept as is the end of that
     * day rather than its start. The date a table declares names the day; the moment is the engine's.
     */
    public static final Set<String> END_OF_DAY_PROPERTIES = Set.of(EXPIRATION_DATE, END_REQUEST_DATE);

    /**
     * The value a property stands for, as the engine keeps it.
     *
     * <p>Several values are ordered, so that two tables declaring the same ones in another order answer the same
     * requests. A date closing a period stands for the end of its day.
     *
     * @param name  name of the property the value belongs to
     * @param value the value as it was read
     * @return the value the engine keeps for it
     */
    public static Object preprocess(String name, Object value) {
        if (value == null) {
            return null;
        }
        if (value.getClass().isArray()) {
            try {
                var array = ((Object[]) value).clone();
                Arrays.sort(array, (Comparator) Comparator.nullsLast(Comparator.naturalOrder()));
                return array;
            } catch (Exception e) {
                // array component type is not comparable
                return ((Object[]) value).clone();
            }
        }
        if (END_OF_DAY_PROPERTIES.contains(name) && value instanceof Date date) {
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(date);
            calendar.set(Calendar.HOUR_OF_DAY, 23);
            calendar.set(Calendar.MINUTE, 59);
            calendar.set(Calendar.SECOND, 59);
            calendar.set(Calendar.MILLISECOND, 999);
            return calendar.getTime();
        }
        return value;
    }

    private Map<String, Object> extractPropertiesMap(Map<String, Object> externalProperties) {
        var tmp = new HashMap<String, Object>();
        for (Entry<String, Object> entry : externalProperties.entrySet()) {
            tmp.put(entry.getKey(), preprocess(entry.getKey(), entry.getValue()));
        }
        return Collections.unmodifiableMap(tmp);
    }

    @Override
    public String toString() {
        var printer = new NicePrinter();
        printer.print(fieldValues, new NicePrinterAdaptor());
        return printer.getBuffer().toString();
    }
}
