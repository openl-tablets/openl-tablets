package org.openl.rules.table.properties.def;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.Role;
import org.openl.rules.table.properties.model.TableProperty;
import org.openl.rules.table.properties.model.ValueType;
import org.openl.types.IOpenClass;

/**
 * The definitions of the table properties of one project: the properties of OpenL and the business properties
 * its model declares.
 *
 * <p>A project with no business property of its own shares the built-in definitions.
 *
 * @author Yury Molchan
 */
@NullMarked
public final class PropertyDefinitions {

    private static final PropertyDefinitions BUILT_IN = new PropertyDefinitions(PropertyModel.builtIn(),
        DefaultPropertyDefinitions.getDefaultDefinitions(),
        ValueTypes.of(PropertyModel.builtIn()));

    private final Map<String, TablePropertyDefinition> definitions = new LinkedHashMap<>();
    private final Map<String, IOpenClass> valueTypes;
    private final List<String> dimensionalNames;
    private final Set<String> periodEnds;
    private final Map<Class<?>, IOpenClass> openClasses = new ConcurrentHashMap<>();

    private PropertyDefinitions(PropertyModel model,
                                TablePropertyDefinition[] definitions,
                                Map<String, IOpenClass> valueTypes) {
        this.valueTypes = valueTypes;
        this.periodEnds = model.dimensions()
            .stream()
            .filter(dimension -> dimension.type() == ValueType.DATE)
            .map(dimension -> dimension.property(Role.TO))
            .filter(Objects::nonNull)
            .map(TableProperty::name)
            .collect(Collectors.toUnmodifiableSet());
        for (var definition : definitions) {
            this.definitions.put(definition.getName(), definition);
        }
        this.dimensionalNames = Arrays.stream(definitions)
            .filter(TablePropertyDefinition::isDimensional)
            .map(TablePropertyDefinition::getName)
            .toList();
    }

    /** The definitions of the properties OpenL Tablets ships. */
    public static PropertyDefinitions builtIn() {
        return BUILT_IN;
    }

    /** The definitions of the properties of a model. */
    public static PropertyDefinitions of(PropertyModel model) {
        return model == PropertyModel.builtIn() ? BUILT_IN : model.derived(PropertyDefinitions.class, () -> {
            var valueTypes = ValueTypes.of(model);
            return new PropertyDefinitions(model,
                DefaultPropertyDefinitions.definitions(model, valueTypes),
                valueTypes);
        });
    }

    /**
     * Gives the type the properties are read as by a Java class, built once for the definitions.
     *
     * @param factory builds the type of the class the first time it is asked for
     */
    public IOpenClass openClass(Class<?> javaClass, Function<Class<?>, IOpenClass> factory) {
        return openClasses.computeIfAbsent(javaClass, factory);
    }

    /** The definition of the property, or {@code null} when the project has no such property. */
    public @Nullable TablePropertyDefinition byName(String name) {
        return definitions.get(name);
    }

    /**
     * The value type of the name, such as {@code Channel} or {@code Country}: the type of one value of a list of
     * values.
     *
     * @return the type, or {@code null} when no list gives a type of the name
     */
    public @Nullable IOpenClass valueType(String name) {
        return valueTypes.get(name);
    }

    /** The value types by their names, in the order of the dimensions. */
    public Map<String, IOpenClass> valueTypes() {
        return valueTypes;
    }

    /** Every definition, in the order the properties are listed in. */
    public Collection<TablePropertyDefinition> all() {
        return Collections.unmodifiableCollection(definitions.values());
    }

    /** The names of the properties that tell the versions of a table apart, in their order. */
    public List<String> dimensionalNames() {
        return dimensionalNames;
    }

    /** Whether the property tells the versions of a table apart. */
    public boolean isDimensional(String name) {
        var definition = definitions.get(name);
        return definition != null && definition.isDimensional();
    }

    /**
     * Whether the property is the end of a period of dates, such as {@code expirationDate}.
     *
     * <p>A table stays in force through its last day, so the date of such a property stands for the end of that day.
     */
    public boolean isPeriodEnd(String name) {
        return periodEnds.contains(name);
    }
}
