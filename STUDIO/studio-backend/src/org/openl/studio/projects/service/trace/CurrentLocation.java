package org.openl.studio.projects.service.trace;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.calc.element.SpreadsheetCell;
import org.openl.studio.projects.model.trace.LocationKind;

/**
 * The current line being evaluated inside a table frame.
 *
 * <p>For a spreadsheet this is a cell with its row and column; for a decision table a condition or a
 * fired rule; for a TBasic algorithm an operation. Coordinates that do not apply are {@code -1}.
 *
 * @param kind           location type
 * @param row            cell row index, or {@code -1}
 * @param column         cell column index, or {@code -1}
 * @param ref            short cell reference such as {@code R2C3}, or {@code null}
 * @param label          human-readable description, or {@code null}
 * @param breakpointRefs breakpoint key suffixes this location can match (a cell reference, or the
 *                       rule-fired marker plus each fired rule name); empty when it cannot carry one
 */
public record CurrentLocation(LocationKind kind, int row, int column, @Nullable String ref, @Nullable String label,
                              List<String> breakpointRefs) {

    /** Breakpoint key suffix that suspends when any decision-table rule fires (all of its conditions matched). */
    public static final String RULE_FIRED_REF = "rule";

    public CurrentLocation {
        breakpointRefs = List.copyOf(breakpointRefs);
    }

    /** The key of the step at this location: its cell ref, else its step label, else the code of its kind. */
    public String stepRef() {
        if (ref != null) {
            return ref;
        }
        return label != null ? label : kind.getCode();
    }

    /** A spreadsheet cell location. */
    public static CurrentLocation cell(int row, int column) {
        return cell(row, column, null);
    }

    /** A spreadsheet cell location with a step name. */
    public static CurrentLocation cell(int row, int column, @Nullable String label) {
        String ref = cellRef(row, column);
        return new CurrentLocation(LocationKind.CELL, row, column, ref, label, List.of(ref));
    }

    /** The short reference of a spreadsheet cell, such as {@code R2C3}. This is the breakpoint key suffix. */
    public static String cellRef(int row, int column) {
        return "R" + row + "C" + column;
    }

    /**
     * The row and column of a {@code RnCm} cell reference — the inverse of {@link #cellRef} — or {@code null}
     * when the string is not a cell reference, so a caller can index the grid directly without scanning it.
     */
    public static int @Nullable [] parseCellRef(String ref) {
        int c = ref.indexOf('C');
        if (ref.isEmpty() || ref.charAt(0) != 'R' || c < 0) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(ref.substring(1, c)), Integer.parseInt(ref.substring(c + 1))};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The cell of a spreadsheet a {@code RnCm} reference names, or {@code null} when the reference names no cell of
     * its grid.
     */
    public static @Nullable SpreadsheetCell cellAt(Spreadsheet spreadsheet, String ref) {
        int[] rowCol = parseCellRef(ref);
        if (rowCol == null) {
            return null;
        }
        var cells = spreadsheet.getCells();
        var row = rowCol[0];
        var col = rowCol[1];
        return row >= 0 && row < cells.length && col >= 0 && col < cells[row].length ? cells[row][col] : null;
    }

    /**
     * A decision-table fired-rule location.
     *
     * <p>It matches a breakpoint on any rule firing ({@link #RULE_FIRED_REF}) as well as one on any of
     * the specific rules that fired.
     *
     * @param ruleNames the names of the rules that fired (one for a single match, several for a collect)
     */
    public static CurrentLocation dtRule(List<String> ruleNames) {
        var refs = new ArrayList<String>(ruleNames.size() + 1);
        refs.add(RULE_FIRED_REF);
        refs.addAll(ruleNames);
        return new CurrentLocation(LocationKind.DT_RULE, -1, -1, dtRuleRef(ruleNames), ruleLabel(ruleNames), refs);
    }

    /** Breakpoint ref for a fired-rule step: none when no rule fired, the single rule, else the any-rule key. */
    private static @Nullable String dtRuleRef(List<String> ruleNames) {
        if (ruleNames.isEmpty()) {
            return null;
        }
        // A single rule is its own breakpoint key; a collect that fired many rules uses the any-rule key so
        // the step stays a single valid target (uri#rule) instead of an un-targetable comma-joined list.
        return ruleNames.size() == 1 ? ruleNames.getFirst() : RULE_FIRED_REF;
    }

    /** Compact label for the fired rules: the names, or the first few with a {@code +N more} for a big collect. */
    private static @Nullable String ruleLabel(List<String> ruleNames) {
        if (ruleNames.isEmpty()) {
            return null;
        }
        if (ruleNames.size() <= 3) {
            return String.join(", ", ruleNames);
        }
        return String.join(", ", ruleNames.subList(0, 3)) + " +" + (ruleNames.size() - 3) + " more";
    }

    /** A TBasic operation location. */
    public static CurrentLocation operation(@Nullable String label) {
        return new CurrentLocation(LocationKind.OPERATION, -1, -1, null, label, List.of());
    }
}
