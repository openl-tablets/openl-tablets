package org.openl.rules.types.impl;

import java.util.HashMap;
import java.util.Map;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.table.properties.ITableProperties;

public class DefaultPropertiesContextMatcher {

    private final Map<String, MatchingConstraint<?, ?>> constraints = new HashMap<>();

    public DefaultPropertiesContextMatcher() {
        initialize();
    }

    /**
     * Compares one table property with the runtime context.
     *
     * @return NO_MATCH when the property does not match the context value, MATCH_BY_DEFAULT when the property is
     *         empty, for example the context has a value for LOB but the table does not, and MATCH otherwise
     */
    public MatchingResult match(String propName, ITableProperties props, IRulesRuntimeContext context) {
        MatchingConstraint<?, ?> mc = constraints.get(propName);

        if (mc == null) {
            throw new IllegalArgumentException(
                    "Unexpectedly could not find a constraint for the property: " + propName);
        }
        return mc.match(props, context);
    }

    protected void initialize() {
        // <<< INSERT >>>
        constraints.put("effectiveDate",
                new MatchingConstraint<>(ITableProperties::getEffectiveDate,
                        IRulesRuntimeContext::getCurrentDate,
                        MatchingConstraint::le));
        constraints.put("expirationDate",
                new MatchingConstraint<>(ITableProperties::getExpirationDate,
                        IRulesRuntimeContext::getCurrentDate,
                        MatchingConstraint::ge));
        constraints.put("startRequestDate",
                new MatchingConstraint<>(ITableProperties::getStartRequestDate,
                        IRulesRuntimeContext::getRequestDate,
                        MatchingConstraint::le));
        constraints.put("endRequestDate",
                new MatchingConstraint<>(ITableProperties::getEndRequestDate,
                        IRulesRuntimeContext::getRequestDate,
                        MatchingConstraint::ge));
        constraints.put("caRegions",
                new MatchingConstraint<>(ITableProperties::getCaRegions,
                        IRulesRuntimeContext::getCaRegion,
                        MatchingConstraint::contains));
        constraints.put("caProvinces",
                new MatchingConstraint<>(ITableProperties::getCaProvinces,
                        IRulesRuntimeContext::getCaProvince,
                        MatchingConstraint::contains));
        constraints.put("country",
                new MatchingConstraint<>(ITableProperties::getCountry,
                        IRulesRuntimeContext::getCountry,
                        MatchingConstraint::contains));
        constraints.put("region",
                new MatchingConstraint<>(ITableProperties::getRegion,
                        IRulesRuntimeContext::getRegion,
                        MatchingConstraint::contains));
        constraints.put("currency",
                new MatchingConstraint<>(ITableProperties::getCurrency,
                        IRulesRuntimeContext::getCurrency,
                        MatchingConstraint::contains));
        constraints.put("lang",
                new MatchingConstraint<>(ITableProperties::getLang,
                        IRulesRuntimeContext::getLang,
                        MatchingConstraint::contains));
        constraints.put("lob",
                new MatchingConstraint<>(ITableProperties::getLob,
                        IRulesRuntimeContext::getLob,
                        MatchingConstraint::contains));
        constraints.put("usregion",
                new MatchingConstraint<>(ITableProperties::getUsregion,
                        IRulesRuntimeContext::getUsRegion,
                        MatchingConstraint::contains));
        constraints.put("state",
                new MatchingConstraint<>(ITableProperties::getState,
                        IRulesRuntimeContext::getUsState,
                        MatchingConstraint::contains));
        constraints.put("nature",
                new MatchingConstraint<>(ITableProperties::getNature,
                        IRulesRuntimeContext::getNature,
                        MatchingConstraint::eq));
        // <<< END INSERT >>>
    }

}
