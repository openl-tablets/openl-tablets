package org.openl.rules.table.properties.model;

import org.jspecify.annotations.Nullable;

/**
 * A table property of a business dimension.
 *
 * @param name        the name a table spells the property with
 * @param role        what the property holds for its dimension
 * @param displayName the title of the property
 * @param description the hint of the property, or {@code null} when it has none
 * @author Yury Molchan
 */
public record TableProperty(String name, Role role, String displayName, @Nullable String description) {
}
