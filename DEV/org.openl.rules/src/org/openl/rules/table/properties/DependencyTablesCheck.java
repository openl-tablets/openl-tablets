package org.openl.rules.table.properties;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.Status;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.types.IOpenMethod;

/**
 * Checks the tables a project takes from a project it depends on against the business properties of the project.
 *
 * <p>A table of a dependency is read by the business properties of the dependency. A project may change them: take a
 * property away, rename it, disable its dimension, or give a list of values without a code. Such a table can no
 * longer be told from the other versions of its rule, so it is a mistake of the project.
 *
 * @author Yury Molchan
 */
@NullMarked
public final class DependencyTablesCheck {

    private DependencyTablesCheck() {
    }

    /**
     * Finds what the project cannot read in the business properties of a table of a dependency.
     *
     * @param method     the table of the dependency, or the group of the versions of one rule
     * @param dependency the business properties the table was compiled with
     * @param project    the business properties of the project that takes the table
     * @return a message for each property the project does not have and each code its list does not have; empty
     *         when the project reads the table as the dependency does
     */
    public static List<String> mistakes(IOpenMethod method, PropertyModel dependency, PropertyModel project) {
        var mistakes = new ArrayList<String>();
        if (dependency == project) {
            return mistakes;
        }
        var versions = method instanceof OpenMethodDispatcher dispatcher ? dispatcher.getCandidates()
                : List.of(method);
        for (var version : versions) {
            var properties = PropertiesHelper.getTableProperties(version);
            if (properties != null) {
                properties.getAllProperties()
                    .forEach((name, value) -> check(name, value, dependency, project, version.getName(), mistakes));
            }
        }
        return mistakes;
    }

    private static void check(String name,
                              @Nullable Object value,
                              PropertyModel dependency,
                              PropertyModel project,
                              String table,
                              List<String> mistakes) {
        if (value == null || dependency.dimensionOf(name) == null) {
            return;
        }
        var dimension = project.dimensionOf(name);
        if (dimension == null || dimension.status() == Status.DISABLED) {
            mistakes.add(("Table '%s' of a dependency sets the property '%s', which the business properties of the "
                    + "project do not have or disable.").formatted(table, name));
            return;
        }
        var codes = dimension.codes();
        if (!codes.isEmpty()) {
            codes(value).filter(code -> !codes.contains(code))
                .forEach(code -> mistakes.add(("Table '%s' of a dependency holds the code '%s' of the property '%s',"
                        + " which the list of values of the project does not have.").formatted(table, code, name)));
        }
    }

    /** The codes a property holds: one code, or each code of a list. */
    private static Stream<String> codes(Object value) {
        return (value instanceof Object[] list ? Arrays.stream(list) : Stream.of(value))
            .map(code -> code instanceof Enum<?> constant ? constant.name() : String.valueOf(code));
    }
}
