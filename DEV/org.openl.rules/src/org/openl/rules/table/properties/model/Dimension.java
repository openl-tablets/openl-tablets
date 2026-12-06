package org.openl.rules.table.properties.model;

import java.util.List;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * A business dimension: one question a call answers with one value, and the table properties that tell which
 * values a table is for.
 *
 * <p>A label is declared the same way. It has one table property of the role {@link Role#LABEL}, and the runtime
 * context has no attribute for it.
 *
 * @param name           the name of the file, which is the name of the attribute of the runtime context
 * @param type           the type of one value
 * @param properties     the table properties, in the order {@code from}, {@code to}; never empty
 * @param values         the values the dimension may take, in the order of the file; empty when any value of the
 *                       type is taken
 * @param ownList        whether a layer gave the list of values in place of the list of a layer under it; such a
 *                       list of a built-in dimension is no longer the Java enum of the dimension
 * @param pattern        the regular expression every value of a {@link ValueType#STRING} matches, or {@code null}
 * @param patternMessage what a person is told when a value does not match the pattern, or {@code null}
 * @param status         the state of the dimension
 * @param displayName    the title of the dimension
 * @param description    the hint of the dimension, or {@code null} when it has none
 * @author Yury Molchan
 */
public record Dimension(String name,
                        ValueType type,
                        List<TableProperty> properties,
                        List<Value> values,
                        boolean ownList,
                        @Nullable Pattern pattern,
                        @Nullable String patternMessage,
                        Status status,
                        String displayName,
                        @Nullable String description) {

    public Dimension {
        properties = List.copyOf(properties);
        values = Values.of(values);
    }

    /** Whether the dimension only describes a table and is never compared with a call. */
    public boolean isLabel() {
        return properties.getFirst().role() == Role.LABEL;
    }

    /**
     * The codes of the values, in the order of the list; empty when any value of the type is taken. The list is
     * kept by the dimension, and it tells whether it has a code, and at which place, without going through itself.
     */
    public List<String> codes() {
        return ((Values) values).codes();
    }

    /**
     * Tells why a text is refused by the dimension: it is no code of the list of values, or it does not match the
     * pattern.
     *
     * @return what a person is told, or {@code null} when the text is taken
     */
    public @Nullable String mismatch(String text) {
        if (!values.isEmpty() && !codes().contains(text)) {
            return "Its list of values has no such code.";
        }
        if (pattern == null || pattern.matcher(text).matches()) {
            return null;
        }
        return patternMessage != null ? patternMessage : "It does not match the pattern '%s'.".formatted(pattern);
    }

    /** The table property of the role, or {@code null} when the dimension has none of it. */
    public @Nullable TableProperty property(Role role) {
        return properties.stream().filter(property -> property.role() == role).findFirst().orElse(null);
    }
}
