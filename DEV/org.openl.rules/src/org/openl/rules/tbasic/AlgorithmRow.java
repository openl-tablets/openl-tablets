package org.openl.rules.tbasic;

import lombok.Getter;
import lombok.Setter;

import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;

/**
 * A row of an algorithm table. Each cell is kept as its source: the text of the cell and where it is.
 *
 * <p>A column the table does not have reads as an empty text without a place. The operation is the exception: it
 * stays {@code null}.
 */
@Getter
@Setter
public class AlgorithmRow {
    private IOpenSourceCodeModule label = empty();
    private IOpenSourceCodeModule description = empty();
    private IOpenSourceCodeModule operation;
    private IOpenSourceCodeModule condition = empty();
    private IOpenSourceCodeModule action = empty();
    private IOpenSourceCodeModule before = empty();
    private IOpenSourceCodeModule after = empty();
    private int operationLevel;
    private int rowNumber;

    private static IOpenSourceCodeModule empty() {
        return new StringSourceCodeModule("", null);
    }

    @Override
    public String toString() {
        var delimiter = " | ";
        return String.join(delimiter,
                label.getCode(),
                description.getCode(),
                operation == null ? "null" : operation.getCode(),
                condition.getCode(),
                action.getCode()) + delimiter;
    }
}
