package org.openl.rules.binding;

import java.util.Arrays;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.ITableProperties;

/**
 * The properties of a rule that {@code $properties} and {@code $dispatchingProperties} return to rules.
 *
 * <p>The properties are read-only and always show the current values of the rule.
 *
 * <p>The class is public, so that a tool that reads the properties through the class of the object rather than
 * through {@link TableProperties}, as reflection does, can call its getters.
 */
@NullMarked
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class TablePropertiesImpl implements TableProperties {
    // @NonNull makes the constructor Lombok generates refuse null
    @Delegate(types = TableProperties.class)
    private final @NonNull ITableProperties properties;

    /** The value of a property by its name: a property of OpenL or one the project declares. */
    @Nullable Object value(String name) {
        return properties.getPropertyValue(name);
    }

    @Override
    public String toString() {
        var sb = new StringBuilder();
        sb.append("{\r\n");
        appendProperty(sb, "Name", properties.getName());
        appendProperty(sb, "Category", properties.getCategory());
        appendProperty(sb, "CreatedBy", properties.getCreatedBy());
        appendProperty(sb, "CreatedOn", properties.getCreatedOn());
        appendProperty(sb, "ModifiedBy", properties.getModifiedBy());
        appendProperty(sb, "ModifiedOn", properties.getModifiedOn());
        appendProperty(sb, "Description", properties.getDescription());
        appendProperty(sb, "Tags", properties.getTags());
        appendProperty(sb, "EffectiveDate", properties.getEffectiveDate());
        appendProperty(sb, "ExpirationDate", properties.getExpirationDate());
        appendProperty(sb, "StartRequestDate", properties.getStartRequestDate());
        appendProperty(sb, "EndRequestDate", properties.getEndRequestDate());
        appendProperty(sb, "CaRegions", properties.getCaRegions());
        appendProperty(sb, "CaProvinces", properties.getCaProvinces());
        appendProperty(sb, "Country", properties.getCountry());
        appendProperty(sb, "Region", properties.getRegion());
        appendProperty(sb, "Currency", properties.getCurrency());
        appendProperty(sb, "Lang", properties.getLang());
        appendProperty(sb, "Lob", properties.getLob());
        appendProperty(sb, "Origin", properties.getOrigin());
        appendProperty(sb, "Usregion", properties.getUsregion());
        appendProperty(sb, "State", properties.getState());
        appendProperty(sb, "Version", properties.getVersion());
        appendProperty(sb, "Active", properties.getActive());
        appendProperty(sb, "Id", properties.getId());
        appendProperty(sb, "BuildPhase", properties.getBuildPhase());
        appendProperty(sb, "ValidateDT", properties.getValidateDT());
        appendProperty(sb, "FailOnMiss", properties.getFailOnMiss());
        appendProperty(sb, "Scope", properties.getScope());
        appendProperty(sb, "Priority", properties.getPriority());
        appendProperty(sb, "DatatypePackage", properties.getDatatypePackage());
        appendProperty(sb, "SpreadsheetResultPackage", properties.getSpreadsheetResultPackage());
        appendProperty(sb, "Cacheable", properties.getCacheable());
        appendProperty(sb, "Recalculate", properties.getRecalculate());
        appendProperty(sb, "EmptyResultProcessing", properties.getEmptyResultProcessing());
        appendProperty(sb, "Precision", properties.getPrecision());
        appendProperty(sb, "TableStructureDetails", properties.getTableStructureDetails());
        appendProperty(sb, "AutoType", properties.getAutoType());
        appendProperty(sb, "CalculateAllCells", properties.getCalculateAllCells());
        appendProperty(sb, "Parallel", properties.getParallel());
        appendProperty(sb, "Nature", properties.getNature());
        sb.append("}\r\n");
        return sb.toString();
    }

    private static void appendProperty(StringBuilder sb, String name, @Nullable Object value) {
        if (value != null) {
            sb.append(name).append(" = ").append(toString(value)).append("\r\n");
        }
    }

    private static String toString(Object value) {
        return value.getClass().isArray() ? Arrays.deepToString((Object[]) value) : value.toString();
    }
}
