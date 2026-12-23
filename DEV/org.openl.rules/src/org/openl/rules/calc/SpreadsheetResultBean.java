package org.openl.rules.calc;

import java.util.Set;

import org.jspecify.annotations.NullMarked;

/**
 * A bean generated for a spreadsheet result.
 *
 * <p>The bean of any spreadsheet result has a property for every cell of every spreadsheet of a module and values
 * for a few of them, so what writes a bean out reads the properties of these cells only.
 *
 * @author Yury Molchan
 */
@NullMarked
public interface SpreadsheetResultBean {

    /**
     * Tells which cells the bean has values for.
     *
     * @return the names of the cells, not to be changed
     */
    Set<String> filledCells();
}
