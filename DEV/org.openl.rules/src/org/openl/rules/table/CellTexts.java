package org.openl.rules.table;

import lombok.experimental.UtilityClass;

/**
 * The texts of cells. The tables of a project repeat the same texts, and each workbook brings its own copy of them.
 *
 * @author Yury Molchan
 */
@UtilityClass
public class CellTexts {

    /** Longer texts seldom repeat, and a look for an equal one reads the whole text. */
    private static final int MAX_SHARED_LENGTH = 500;

    /**
     * Returns the one object kept for all equal texts.
     *
     * <p>A text longer than 500 characters and a value that is not a text are returned as they are.
     */
    public static Object share(Object value) {
        return value instanceof String text && text.length() <= MAX_SHARED_LENGTH ? text.intern() : value;
    }
}
