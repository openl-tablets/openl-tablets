package org.openl.rules.xls.merge;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.formula.eval.BoolEval;
import org.apache.poi.ss.formula.eval.ErrorEval;
import org.apache.poi.ss.formula.eval.NumberEval;
import org.apache.poi.ss.formula.eval.StringEval;
import org.apache.poi.ss.formula.eval.ValueEval;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.jspecify.annotations.Nullable;

/**
 * Brings the stored results of the formulas of a workbook up to date after a merge.
 *
 * <p>OpenL reads the result a formula cell stores. Excel stored it, and Apache POI may calculate another one. So a
 * formula keeps its stored result unless the merge changed what the formula reads.
 *
 * <p>The formula keeps its result too when Apache POI calculates the same result from the changed values as from the
 * old ones. A formula that Apache POI cannot calculate keeps its result as well.
 */
final class FormulaResults {

    private final Workbook workbook;

    /**
     * What each formula of the workbook reads and gives in the revision it comes from. A formula that is not listed has
     * no stored result to keep.
     */
    private final Map<Cell, Origin> origins = new IdentityHashMap<>();

    /** The calculators of the revisions that formulas come from. */
    private final Map<Workbook, FormulaCalculator> sources = new IdentityHashMap<>();

    /**
     * Calculates the formulas of a workbook as it is before the merge.
     *
     * @param replacedSheets the names of the sheets whose content the merge replaces, so their formulas do not count
     */
    FormulaResults(Workbook workbook, Set<String> replacedSheets) {
        this.workbook = workbook;
        var calculator = new FormulaCalculator(workbook);
        forEachFormula(cell -> {
            if (!replacedSheets.contains(cell.getSheet().getSheetName())) {
                remember(cell, cell, calculator);
            }
        });
    }

    /**
     * Notes that a formula cell of the workbook is a copy of a cell of a revision before the merge. The copy has the
     * stored result too.
     */
    void copied(Cell from, Cell to) {
        remember(from, to, sources.computeIfAbsent(from.getSheet().getWorkbook(), FormulaCalculator::new));
    }

    /**
     * Notes that a typed value was written into a cell of the workbook. If it is a formula, it has no stored result,
     * which an .xls workbook does not tell from the result 0.
     */
    void written(Cell cell) {
        origins.remove(cell);
    }

    /**
     * Recalculates the formulas the merge changed the result of, and the ones with no stored result.
     */
    void update() {
        var update = new Update(new FormulaCalculator(workbook));
        forEachFormula(update::settle);
    }

    private void remember(Cell from, Cell to, FormulaCalculator calculator) {
        if (hasStoredResult(from)) {
            var calculation = calculator.calculate(from);
            origins.put(to, new Origin(calculation.inputs(), calculation.result()));
        } else {
            origins.remove(to);
        }
    }

    /**
     * Tells whether a formula cell stores a result. Some tools write an empty value for a formula they do not
     * calculate, which is a result only when it is a text. An .xls workbook stores a result for every formula.
     */
    private static boolean hasStoredResult(Cell cell) {
        if (!(cell instanceof XSSFCell xssf)) {
            return true;
        }
        var stored = xssf.getRawValue();
        return stored != null && (!stored.isEmpty() || xssf.getCachedFormulaResultType() == CellType.STRING);
    }

    private void forEachFormula(Consumer<Cell> action) {
        for (Sheet sheet : workbook) {
            for (Row row : sheet) {
                for (Cell cell : row) {
                    if (cell.getCellType() == CellType.FORMULA) {
                        action.accept(cell);
                    }
                }
            }
        }
    }

    /** What a formula read and gave before the merge. */
    private record Origin(long inputs, @Nullable ValueEval result) {
    }

    /** Settles the results of the formulas, each one after the formulas it reads. */
    @RequiredArgsConstructor
    private final class Update {

        private final FormulaCalculator calculator;
        private final Set<Cell> settled = Collections.newSetFromMap(new IdentityHashMap<>());
        /** The formulas calculated at least once. One of them that is read before it is settled closes a circle. */
        private final Set<Cell> started = Collections.newSetFromMap(new IdentityHashMap<>());

        void settle(Cell formula) {
            var stack = new ArrayDeque<Cell>();
            stack.push(formula);
            while (!stack.isEmpty()) {
                var cell = stack.element();
                if (settled.contains(cell) || settledAfterInputs(cell, stack)) {
                    stack.pop();
                }
            }
        }

        /**
         * Settles a formula, or puts the formulas it has to wait for on the stack.
         */
        private boolean settledAfterInputs(Cell cell, ArrayDeque<Cell> stack) {
            var calculation = calculator.calculate(cell);
            started.add(cell);
            var notStarted = calculation.formulas()
                    .stream()
                    .filter(input -> !started.contains(input))
                    .toList();
            if (!notStarted.isEmpty()) {
                notStarted.forEach(stack::push);
                return false;
            }
            var result = calculation.result();
            if (result != null && isAffected(origins.get(cell), calculation.inputs(), result)) {
                store(cell, result);
                calculator.resultChanged(cell);
            }
            settled.add(cell);
            return true;
        }

        private static boolean isAffected(@Nullable Origin origin, long inputs, ValueEval result) {
            if (origin == null) {
                return true;
            }
            // the same error twice says nothing about the result Excel stored
            var sameResult = !(result instanceof ErrorEval) && Objects.equals(valueOf(origin.result()), valueOf(result));
            return origin.inputs() != inputs && !sameResult;
        }

        private static @Nullable Object valueOf(@Nullable ValueEval result) {
            return switch (result) {
                case NumberEval number -> number.getNumberValue();
                case StringEval text -> text.getStringValue();
                case BoolEval bool -> bool.getBooleanValue();
                case null, default -> null;
            };
        }

        private static void store(Cell cell, ValueEval result) {
            switch (result) {
                case NumberEval number -> cell.setCellValue(number.getNumberValue());
                case StringEval text -> cell.setCellValue(text.getStringValue());
                case BoolEval bool -> cell.setCellValue(bool.getBooleanValue());
                case ErrorEval error -> cell.setCellErrorValue((byte) error.getErrorCode());
                default -> throw new IllegalStateException("Unexpected result of a formula: " + result);
            }
        }
    }
}
