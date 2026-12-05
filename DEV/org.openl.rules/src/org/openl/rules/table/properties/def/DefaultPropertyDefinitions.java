package org.openl.rules.table.properties.def;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.openl.rules.enumeration.CaProvincesEnum;
import org.openl.rules.enumeration.CaRegionsEnum;
import org.openl.rules.enumeration.CountriesEnum;
import org.openl.rules.enumeration.CurrenciesEnum;
import org.openl.rules.enumeration.LanguagesEnum;
import org.openl.rules.enumeration.OriginsEnum;
import org.openl.rules.enumeration.RegionsEnum;
import org.openl.rules.enumeration.UsRegionsEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.table.constraints.Constraints;
import org.openl.rules.table.properties.expressions.match.MatchingExpression;
import org.openl.rules.table.properties.inherit.InheritanceLevel;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PriorityRule;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.Role;
import org.openl.rules.table.properties.model.Status;
import org.openl.rules.table.properties.model.TableProperty;
import org.openl.rules.table.properties.model.ValueType;
import org.openl.types.IOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * Definitions of supported properties.
 *
 * <p>The properties OpenL reads for itself are written in {@link OpenLPropertyDefinitions}. The business
 * properties are those of the built-in {@link PropertyModel}, which the files of the business properties declare.
 *
 * @author snshor Created Jul 21, 2009
 */
public final class DefaultPropertyDefinitions {
    private static final String BUSINESS_DIMENSION = "Business Dimension";
    private static final String INFO = "Info";
    /** The business property that closes the list. The other ones follow the group Info. */
    private static final String LAST = "nature";

    /** The Java enums the built-in lists of values are tied to, by the name of their dimension. */
    static final Map<String, Class<?>> ENUMS = Map.of("caRegion",
            CaRegionsEnum.class,
            "caProvince",
            CaProvincesEnum.class,
            "country",
            CountriesEnum.class,
            "region",
            RegionsEnum.class,
            "currency",
            CurrenciesEnum.class,
            "lang",
            LanguagesEnum.class,
            "origin",
            OriginsEnum.class,
            "usRegion",
            UsRegionsEnum.class,
            "usState",
            UsStatesEnum.class);

    private static final TablePropertyDefinition[] definitions = definitions(PropertyModel.builtIn(),
        ValueTypes.of(PropertyModel.builtIn()));

    private DefaultPropertyDefinitions() {
    }

    /**
     * Puts the business properties among the properties of OpenL at the places they always had: after the group
     * Info, and the last one at the end.
     */
    static TablePropertyDefinition[] definitions(PropertyModel model, Map<String, IOpenClass> valueTypes) {
        var openl = List.of(OpenLPropertyDefinitions.getDefinitions());
        var info = (int) openl.stream().takeWhile(definition -> INFO.equals(definition.getGroup())).count();
        var business = businessDefinitions(model, valueTypes);
        var result = new ArrayList<>(openl.subList(0, info));
        business.stream().filter(definition -> !LAST.equals(definition.getName())).forEach(result::add);
        result.addAll(openl.subList(info, openl.size()));
        business.stream().filter(definition -> LAST.equals(definition.getName())).forEach(result::add);
        return result.toArray(TablePropertyDefinition[]::new);
    }

    private static List<TablePropertyDefinition> businessDefinitions(PropertyModel model,
                                                                     Map<String, IOpenClass> valueTypes) {
        var ranked = model.priority().stream().map(PriorityRule::property).collect(Collectors.toSet());
        var business = new ArrayList<TablePropertyDefinition>();
        for (var dimension : model.dimensions()) {
            dimension.properties()
                .forEach(property -> business.add(definition(dimension,
                    property,
                    ranked.contains(property.name()),
                    valueTypes.get(ValueTypes.name(dimension)))));
        }
        return business;
    }

    /**
     * The definition of a table property of a dimension. A label tells the versions of a table apart only when a
     * priority rule names it: the tables that differ by any other label are duplicates.
     *
     * @param ranked whether a priority rule names the property
     * @param list   the type of the list of values of the dimension, or {@code null} when it has none
     */
    private static TablePropertyDefinition definition(Dimension dimension,
                                                      TableProperty property,
                                                      boolean ranked,
                                                      IOpenClass list) {
        var definition = new TablePropertyDefinition();
        definition.setName(property.name());
        definition.setDisplayName(property.displayName());
        definition.setDescription(property.description());
        definition.setGroup(BUSINESS_DIMENSION);
        definition.setDimensional(property.role() != Role.LABEL || ranked);
        definition.setSystem(false);
        definition.setType(type(dimension, property.role(), list));
        definition.setFormat(dimension.type() == ValueType.DATE ? OpenLPropertyDefinitions.DATE_TIME_FORMAT : null);
        definition.setExpression(expression(dimension, property.role()));
        definition.setConstraints(constraints(dimension, property.role()));
        definition.setDeprecation(dimension.status() == Status.ACTIVE ? null
                : dimension.status().name().toLowerCase(Locale.ROOT));
        definition.setDisabled(dimension.status() == Status.DISABLED);
        definition.setInheritanceLevel(
            new InheritanceLevel[]{ InheritanceLevel.MODULE, InheritanceLevel.CATEGORY, InheritanceLevel.TABLE });
        definition.setTableType(new XlsNodeTypes[]{ XlsNodeTypes.XLS_DT,
                XlsNodeTypes.XLS_SPREADSHEET,
                XlsNodeTypes.XLS_TBASIC,
                XlsNodeTypes.XLS_COLUMN_MATCH,
                XlsNodeTypes.XLS_METHOD,
                XlsNodeTypes.XLS_PROPERTIES });
        return definition;
    }

    /** The type of a table property: the type of one value, or an array of it for a list. */
    private static IOpenClass type(Dimension dimension, Role role, IOpenClass list) {
        var value = list != null ? list : JavaOpenClass.getOpenClass(dimension.type().getJavaType());
        return role == Role.IN ? value.getArrayType(1) : value;
    }

    private static MatchingExpression expression(Dimension dimension, Role role) {
        var operation = role.getOperation();
        return operation == null ? null : new MatchingExpression("%s(%s)".formatted(operation, dimension.name()));
    }

    /** The start of a period is before its end, and the end is after its start. */
    private static Constraints constraints(Dimension dimension, Role role) {
        var from = dimension.property(Role.FROM);
        var to = dimension.property(Role.TO);
        if (from == null || to == null) {
            return null;
        }
        return new Constraints(role == Role.FROM ? "< " + to.name() : "> " + from.name());
    }

    public static TablePropertyDefinition[] getDefaultDefinitions() {
        return definitions;
    }

}
