package org.openl.rules.table.properties.model;

/**
 * A value a business dimension may take.
 *
 * @param code        what a table and a request hold
 * @param displayName what a person reads for the code; the code itself when the file gives no name
 * @author Yury Molchan
 */
public record Value(String code, String displayName) {
}
