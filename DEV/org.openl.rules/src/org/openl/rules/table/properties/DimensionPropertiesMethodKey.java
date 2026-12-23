package org.openl.rules.table.properties;

import java.lang.reflect.Array;
import java.util.Arrays;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.rules.method.ExecutableRulesMethod;
import org.openl.rules.table.properties.def.TablePropertyDefinitionUtils;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.MethodKey;
import org.openl.util.ArrayElements;

/**
 * Immutable Key to check identity of {@link ExecutableRulesMethod} methods.
 * <p>
 * Methods are identical when they have the same method signature and the same business dimension properties.
 *
 * @author DLiauchuk
 */
@RequiredArgsConstructor
public final class DimensionPropertiesMethodKey {

    @Getter
    private final IOpenMethod method;
    private int hashCode;

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof DimensionPropertiesMethodKey key)) {
            return false;
        }

        if (!new MethodKey(method).equals(new MethodKey(key.getMethod()))) {
            return false;
        }

        Map<String, Object> thisMethodProperties = PropertiesHelper.getTableProperties(method)
                .getAllDimensionalProperties();
        Map<String, Object> otherMethodProperties = PropertiesHelper.getTableProperties(key.getMethod())
                .getAllDimensionalProperties();

        return compareMethodDimensionProperties(thisMethodProperties, otherMethodProperties);
    }

    public static boolean compareMethodDimensionProperties(Map<String, Object> thisMethodProperties,
                                                           Map<String, Object> otherMethodProperties) {
        if (thisMethodProperties.size() != otherMethodProperties.size()) {
            return false;
        }

        for (Entry<String, Object> entry : thisMethodProperties.entrySet()) {
            var propertyValue1 = entry.getValue();
            var propertyValue2 = otherMethodProperties.get(entry.getKey());

            if (isEmpty(propertyValue1) && isEmpty(propertyValue2)) {
                // There is no meaning in properties with "null" values.
                // If such properties exists, we should skip them like there is no empty properties.
                continue;
            }
            if (!Objects.deepEquals(propertyValue1, propertyValue2)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        if (hashCode == 0) {
            var hash = new MethodKey(method).hashCode();
            var properties = PropertiesHelper.getTableProperties(method);
            if (properties != null) {
                // the order of the properties and those without a value do not matter, as in equals
                for (var property : properties.getAllDimensionalProperties().entrySet()) {
                    if (!isEmpty(property.getValue())) {
                        hash += property.getKey().hashCode() ^ Arrays.deepHashCode(new Object[]{property.getValue()});
                    }
                }
            }
            hashCode = hash;
        }
        return hashCode;
    }

    @Override
    public String toString() {
        var properties = PropertiesHelper.getMethodProperties(method) == null ? Stream.<String>empty()
                : Arrays.stream(TablePropertyDefinitionUtils.getDimensionalTablePropertiesNames())
                        .map(name -> name + '=' + PropertiesHelper.getTableProperties(method)
                                .getPropertyValueAsString(name));
        return new MethodKey(method) + properties.collect(Collectors.joining(",", "[", "]"));
    }

    /**
     * Check if propertyValue is null or it contains only null values
     *
     * @param propertyValue checking value
     * @return true if propertyValue is null or it contains only null values. If it contains any not null value -
     * falseT;
     */
    private static boolean isEmpty(Object propertyValue) {
        if (propertyValue == null) {
            return true;
        }

        if (propertyValue.getClass().isArray()) {
            // Check if an array is empty or contains only nulls
            var length = Array.getLength(propertyValue);
            if (length == 0) {
                return true;
            }

            for (var i = 0; i < length; i++) {
                if (ArrayElements.get(propertyValue, i) != null) {
                    return false;
                }
            }

            return true;
        }

        return false;
    }

}
