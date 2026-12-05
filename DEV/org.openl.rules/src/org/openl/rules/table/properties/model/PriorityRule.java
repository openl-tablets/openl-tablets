package org.openl.rules.table.properties.model;

/**
 * A rule the tables that fit one call are compared by.
 *
 * @param kind     which of two tables wins
 * @param property the name of the table property the tables are compared by
 * @author Yury Molchan
 */
public record PriorityRule(Kind kind, String property) {

    public enum Kind {
        /** The table with the greater value wins. */
        MAX,
        /** The table with the lesser value wins. */
        MIN,
        /** The table that lists fewer values wins. */
        SPECIFIC
    }
}
