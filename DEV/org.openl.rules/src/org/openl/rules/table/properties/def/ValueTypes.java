package org.openl.rules.table.properties.def;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.domain.EnumDomain;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.ValueType;
import org.openl.types.IOpenClass;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.StringUtils;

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
        return StringUtils.capitalize(name);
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
        var codes = dimension.codes().toArray(String[]::new);
        return new DomainOpenClass(name(dimension), JavaOpenClass.STRING, new EnumDomain<>(codes), null, null);
    }

    /**
     * The codes of a list of values a project declares.
     *
     * @param type the type of one value, or of an array of values
     * @return the codes in the order of the list, or {@code null} for any other type, a Java enum included
     */
    public static String @Nullable [] codes(@Nullable IOpenClass type) {
        var value = type != null && type.isArray() ? type.getComponentClass() : type;
        var javaClass = value == null ? null : value.getInstanceClass();
        return javaClass == null || javaClass.isEnum() ? null : DomainOpenClass.vocabularyValues(value);
    }

    /** The constant of a built-in enum a code names, or {@code null} for a code the enum does not have. */
    public static <E extends Enum<E>> @Nullable E constant(Class<E> type, String code) {
        try {
            return Enum.valueOf(type, code);
        } catch (IllegalArgumentException e) {
            return null;
        }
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
