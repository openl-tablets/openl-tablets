package org.openl.rules.tbasic;

import lombok.Getter;
import lombok.Setter;

import org.openl.source.ITextSourceCodeModule;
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
    private ITextSourceCodeModule label = empty();
    private ITextSourceCodeModule description = empty();
    private ITextSourceCodeModule operation;
    private ITextSourceCodeModule condition = empty();
    private ITextSourceCodeModule action = empty();
    private ITextSourceCodeModule before = empty();
    private ITextSourceCodeModule after = empty();
    private int operationLevel;
    private int rowNumber;

    private static ITextSourceCodeModule empty() {
        return new StringSourceCodeModule("", null);
    }
}
