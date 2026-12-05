package org.openl.rules.types.impl;

import java.util.HashMap;
import java.util.Map;

import org.openl.rules.table.properties.ITableProperties;

public class DefaultPropertiesIntersectionFinder {

    private final Map<String, IntersectionConstraint<?>> constraints = new HashMap<>();

    public DefaultPropertiesIntersectionFinder() {
        initialize();
    }

    public IntersectionType match(String propName, ITableProperties props1, ITableProperties props2) {
        IntersectionConstraint<?> mc = constraints.get(propName);

        if (mc == null) {
            return IntersectionType.UNKNOWN;
        }

        return mc.match(props1, props2);
    }

    /**
     * Compares the tables by how the given dimensional properties intersect: the table whose properties are nested
     * into the properties of the other table goes first.
     *
     * @return {@code -1} or {@code 1} for nested properties, or {@code 0} when the properties are equal, not
     * intersected, partly intersected, or nested both ways
     */
    public int compareNesting(Iterable<String> propNames, ITableProperties props1, ITableProperties props2) {
        var nested = false;
        var contains = false;
        for (String propName : propNames) {
            switch (match(propName, props1, props2)) {
                case NESTED -> nested = true;
                case CONTAINS -> contains = true;
                case NO_INTERSECTION, PARTLY_INTERSECTS -> {
                    return 0;
                }
                default -> {
                    // an equal or unknown intersection does not affect the order
                }
            }
        }
        if (nested == contains) {
            return 0;
        }
        return nested ? -1 : 1;
    }

    protected void initialize() {
        // <<< INSERT >>>
        constraints.put("caRegions",
                new IntersectionConstraint<>(ITableProperties::getCaRegions,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("caProvinces",
                new IntersectionConstraint<>(ITableProperties::getCaProvinces,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("country",
                new IntersectionConstraint<>(ITableProperties::getCountry,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("region",
                new IntersectionConstraint<>(ITableProperties::getRegion,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("currency",
                new IntersectionConstraint<>(ITableProperties::getCurrency,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("lang",
                new IntersectionConstraint<>(ITableProperties::getLang,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("lob",
                new IntersectionConstraint<>(ITableProperties::getLob,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("usregion",
                new IntersectionConstraint<>(ITableProperties::getUsregion,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("state",
                new IntersectionConstraint<>(ITableProperties::getState,
                        IntersectionConstraint::intersectionForCONTAINS));
        constraints.put("nature",
                new IntersectionConstraint<>(ITableProperties::getNature,
                        IntersectionConstraint::intersectionForEQ));
        // <<< END INSERT >>>
    }

}
