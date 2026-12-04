package org.openl.rules.table.properties.def;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.model.PropertyModel;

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

    private static final PropertyDefinitions BUILT_IN = new PropertyDefinitions(
        DefaultPropertyDefinitions.getDefaultDefinitions());

    private final Map<String, TablePropertyDefinition> definitions = new LinkedHashMap<>();

    private PropertyDefinitions(TablePropertyDefinition[] definitions) {
        for (var definition : definitions) {
            this.definitions.put(definition.getName(), definition);
        }
    }

    /** The definitions of the properties OpenL Tablets ships. */
    public static PropertyDefinitions builtIn() {
        return BUILT_IN;
    }

    /** The definitions of the properties of a model. */
    public static PropertyDefinitions of(PropertyModel model) {
        return model == PropertyModel.builtIn() ? BUILT_IN
                : new PropertyDefinitions(DefaultPropertyDefinitions.definitions(model));
    }

    /** The definition of the property, or {@code null} when the project has no such property. */
    public @Nullable TablePropertyDefinition byName(String name) {
        return definitions.get(name);
    }

    /** Every definition, in the order the properties are listed in. */
    public Collection<TablePropertyDefinition> all() {
        return Collections.unmodifiableCollection(definitions.values());
    }

    /** Whether the property tells the versions of a table apart. */
    public boolean isDimensional(String name) {
        var definition = definitions.get(name);
        return definition != null && definition.isDimensional();
    }
}
