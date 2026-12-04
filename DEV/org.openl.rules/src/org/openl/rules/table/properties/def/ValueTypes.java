package org.openl.rules.table.properties.def;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.domain.EnumDomain;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.Value;
import org.openl.rules.table.properties.model.ValueType;
import org.openl.types.IOpenClass;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;

/**
 * The value types of the business dimensions of a project: the types the rules see the lists of values as.
 *
 * <p>A dimension with a list of values gives a type named after it, with the first letter in upper case:
 * {@code Channel} for {@code channel}, {@code UsState} for {@code usState}.
 *
 * <p>The type of a list of a project is a text limited to the codes of the list, as a Datatype table declares with
 * {@code Datatype Channel <String>}. The type of a built-in list is its Java enum, so {@code Country} is another
 * name of {@code CountriesEnum}. A project that gives a built-in dimension a list of its own gets the codes of that
 * list under the name, and the enum keeps the name of its class.
 *
 * @author Yury Molchan
 */
@NullMarked
public final class ValueTypes {

    private ValueTypes() {
    }

    /** The name of the value type of a dimension. */
    public static String name(Dimension dimension) {
        var name = dimension.name();
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** The value type of a dimension, or {@code null} when the dimension has no list of values. */
    public static @Nullable IOpenClass of(Dimension dimension) {
        if (dimension.type() != ValueType.ENUM) {
            return null;
        }
        var builtIn = DefaultPropertyDefinitions.ENUMS.get(dimension.name());
        if (builtIn != null && !dimension.ownList()) {
            return JavaOpenClass.getOpenClass(builtIn);
        }
        var codes = dimension.values().stream().map(Value::code).toArray(String[]::new);
        return new DomainOpenClass(name(dimension), JavaOpenClass.STRING, new EnumDomain<>(codes), null, null);
    }

    /** The value types of a model by their names, in the order of the dimensions. */
    public static Map<String, IOpenClass> of(PropertyModel model) {
        var types = new LinkedHashMap<String, IOpenClass>();
        for (var dimension : model.dimensions()) {
            var type = of(dimension);
            if (type != null) {
                types.put(name(dimension), type);
            }
        }
        return Collections.unmodifiableMap(types);
    }
}
