package org.openl.rules.calc.result;

import org.openl.rules.calc.SpreadsheetResultCalculator;

public interface IResultBuilder {

    Object buildResult(SpreadsheetResultCalculator res);

    /**
     * Whether the builder takes the values of the cells as rows, by
     * {@link SpreadsheetResultCalculator#getValues()}. A builder that takes single cells lets the calculator keep
     * them in a cheaper way.
     */
    default boolean takesRows() {
        return true;
    }

}
