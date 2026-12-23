package org.openl.rules.xls.merge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Delegate;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.formula.EvaluationCell;
import org.apache.poi.ss.formula.EvaluationName;
import org.apache.poi.ss.formula.EvaluationSheet;
import org.apache.poi.ss.formula.EvaluationWorkbook;
import org.apache.poi.ss.formula.FormulaParsingWorkbook;
import org.apache.poi.ss.formula.IStabilityClassifier;
import org.apache.poi.ss.formula.WorkbookEvaluator;
import org.apache.poi.ss.formula.eval.ValueEval;
import org.apache.poi.ss.formula.ptg.FuncVarPtg;
import org.apache.poi.ss.formula.ptg.NamePtg;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Workbook;
import org.jspecify.annotations.Nullable;

/**
 * Calculates the formulas of a workbook one at a time.
 *
 * <p>A formula that reads another formula gets the result that formula stores. So the result agrees with what the
 * workbook shows, even when Excel stored another result than Apache POI calculates. A formula with a SUBTOTAL is the
 * exception: Apache POI calculates again the cells it reads that hold a SUBTOTAL themselves.
 *
 * <p>The cells of the workbook are not changed.
 */
@Slf4j
final class FormulaCalculator {

    private final Workbook workbook;
    private final RecordingWorkbook recording;

    /** The formula of the current calculation, and what it has read so far. */
    private @Nullable Cell current;
    private boolean subtotal;
    private long inputs;
    private List<Cell> formulas = new ArrayList<>();

    FormulaCalculator(Workbook workbook) {
        this.workbook = workbook;
        var parsing = Objects.requireNonNull(XlsFormulaReferences.parsingOf(workbook));
        recording = new RecordingWorkbook((EvaluationWorkbook) parsing, parsing);
    }

    /**
     * Calculates a formula of the workbook.
     */
    Calculation calculate(Cell cell) {
        current = cell;
        inputs = 0;
        formulas = new ArrayList<>();
        // an evaluator that has seen a value serves it without a read of the cell, so each formula gets its own
        var evaluator = new WorkbookEvaluator(recording, IStabilityClassifier.TOTALLY_IMMUTABLE, null);
        // a formula that reads another workbook keeps its stored value
        evaluator.setIgnoreMissingWorkbooks(true);
        var formula = recording.evaluation.getSheet(workbook.getSheetIndex(cell.getSheet()))
                .getCell(cell.getRowIndex(), cell.getColumnIndex());
        ValueEval result = null;
        try {
            subtotal = isSubtotal(formula);
            result = evaluator.evaluate(formula);
        } catch (RuntimeException e) {
            log.debug("Formula of sheet={}&cell={} cannot be calculated: {}",
                    cell.getSheet().getSheetName(),
                    cell.getAddress(),
                    e.getMessage());
        }
        return new Calculation(inputs, formulas, result);
    }

    /**
     * Notes that a formula cell of the workbook got a new stored result.
     */
    void resultChanged(Cell cell) {
        recording.getSheet(workbook.getSheetIndex(cell.getSheet())).values
                .remove(new Position(cell.getRowIndex(), cell.getColumnIndex()));
    }

    /**
     * Notes that the current formula reads a cell, and gives the cell as the formula has to see it.
     */
    private EvaluationCell read(StoredValue value) {
        if (value.formula != null) {
            if (value.formula == current || (subtotal && isSubtotal(value.cell))) {
                // The evaluator looks at the cell of the formula itself too, which is no input. And SUBTOTAL leaves
                // out the cells that hold a SUBTOTAL themselves, so it has to see their formulas.
                return value.cell;
            }
            formulas.add(value.formula);
        }
        inputs = mix(inputs, value.hash);
        return value;
    }

    private static long hash(String text) {
        return text.chars().asLongStream().reduce(text.length(), FormulaCalculator::mix);
    }

    private static long mix(long hash, long value) {
        // the finalizer of MurmurHash3, which spreads each bit over the whole number
        var mixed = (hash ^ value) * 0xff51afd7ed558ccdL + 1;
        mixed = (mixed ^ (mixed >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return mixed ^ (mixed >>> 33);
    }

    private boolean isSubtotal(EvaluationCell cell) {
        return Arrays.stream(recording.evaluation.getFormulaTokens(cell))
                .anyMatch(token -> token instanceof FuncVarPtg function && "SUBTOTAL".equals(function.getName()));
    }

    /**
     * What a formula reads and gives.
     *
     * @param inputs   a hash of the values the formula reads, in the order it reads them, wherever their cells are
     * @param formulas the formula cells the formula reads
     * @param result   the result, or {@code null} when Apache POI cannot calculate the formula
     */
    record Calculation(long inputs, List<Cell> formulas, @Nullable ValueEval result) {
    }

    /** The workbook as the evaluator sees it: notes what a formula reads. */
    @RequiredArgsConstructor
    private final class RecordingWorkbook implements EvaluationWorkbook, FormulaParsingWorkbook {

        @Delegate(types = EvaluationWorkbook.class, excludes = Recorded.class)
        private final EvaluationWorkbook evaluation;
        @Delegate(types = FormulaParsingWorkbook.class, excludes = EvaluationWorkbook.class)
        private final FormulaParsingWorkbook parsing;
        private final Map<Integer, RecordingSheet> sheets = new HashMap<>();
        /** The hashes of the definitions of the names, by the index of the name. */
        private final Map<Integer, Long> names = new HashMap<>();

        @Override
        public RecordingSheet getSheet(int sheetIndex) {
            return sheets.computeIfAbsent(sheetIndex, index -> new RecordingSheet(evaluation.getSheet(index)));
        }

        @Override
        public EvaluationName getName(NamePtg token) {
            var name = evaluation.getName(token);
            read(name);
            return name;
        }

        /** Finds a name by its text, such as the name of {@code Sheet!Name}. */
        @Override
        public @Nullable EvaluationName getName(String text, int sheetIndex) {
            var name = evaluation.getName(text, sheetIndex);
            if (name != null) {
                read(name);
            }
            return name;
        }

        private void read(EvaluationName name) {
            if (name.hasFormula()) {
                inputs = mix(inputs, names.computeIfAbsent(name.createPtg().getIndex(),
                        index -> hash(Arrays.toString(name.getNameDefinition()))));
            }
        }
    }

    @RequiredArgsConstructor
    private final class RecordingSheet implements EvaluationSheet {

        @Delegate(excludes = CellReader.class)
        private final EvaluationSheet sheet;
        /** The values of the cells read so far. */
        private final Map<Position, StoredValue> values = new HashMap<>();

        @Override
        public @Nullable EvaluationCell getCell(int rowIndex, int columnIndex) {
            var position = new Position(rowIndex, columnIndex);
            var value = values.get(position);
            if (value == null) {
                var cell = sheet.getCell(rowIndex, columnIndex);
                if (cell == null) {
                    inputs = mix(inputs, StoredValue.BLANK);
                    return null;
                }
                value = new StoredValue(cell);
                values.put(position, value);
            }
            return read(value);
        }
    }

    /** The place of a cell on its sheet. The hash of a POI cell address is the same for a whole diagonal of cells. */
    private record Position(int row, int column) {
    }

    /** A cell seen as a cell with no formula: it holds its value or the stored result of its {@code formula}. */
    private static final class StoredValue implements EvaluationCell {

        /** The hash of an empty cell, which a formula does not tell from a missing one. */
        private static final long BLANK = 0;

        @Delegate(excludes = ValueReader.class)
        private final EvaluationCell cell;
        private final @Nullable Cell formula;
        @Getter
        private final CellType cellType;
        @Getter
        private final double numericCellValue;
        private final long hash;

        StoredValue(EvaluationCell cell) {
            this.cell = cell;
            formula = cell.getCellType() == CellType.FORMULA ? (Cell) cell.getIdentityKey() : null;
            cellType = formula == null ? cell.getCellType() : cell.getCachedFormulaResultType();
            numericCellValue = cellType == CellType.NUMERIC ? cell.getNumericCellValue() : 0;
            hash = cellType == CellType.BLANK ? BLANK : mix(cellType.getCode(), switch (cellType) {
                case NUMERIC -> Double.doubleToLongBits(numericCellValue);
                case BOOLEAN -> cell.getBooleanCellValue() ? 1 : 0;
                case ERROR -> cell.getErrorCellValue();
                case STRING -> hash(cell.getStringCellValue());
                default -> 0;
            });
        }
    }

    private interface Recorded {
        EvaluationSheet getSheet(int sheetIndex);

        EvaluationName getName(NamePtg token);

        EvaluationName getName(String text, int sheetIndex);
    }

    private interface CellReader {
        EvaluationCell getCell(int rowIndex, int columnIndex);
    }

    private interface ValueReader {
        CellType getCellType();

        double getNumericCellValue();
    }
}
