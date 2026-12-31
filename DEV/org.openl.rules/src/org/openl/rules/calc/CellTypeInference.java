package org.openl.rules.calc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.calc.element.SpreadsheetCell;
import org.openl.types.IOpenClass;
import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.OpenClassUtils;

/**
 * Finds the types of the cells whose type comes from their formula, compiling a formula when its type is asked for.
 *
 * <p>Formulas of several tables can read each other in a circle. A cell read while its own formula is being compiled
 * has no known type yet. The formula that reads it takes the type from the rest of the expression, as it does for a
 * {@code null}. Every type found this way is temporary, and so is every error. Once the first cell of the circle has a
 * type, the formulas of the circle are compiled again with the types found so far, until each cell gets the type it
 * was read with. All types of the circle are settled then.
 *
 * <p>A cell is read as an {@code Object} when nothing in the circle tells its type. The types of some circles never
 * agree, such as a cell that wraps itself in one more array each time. All cells of such a circle read each other as
 * an {@code Object}. An author gives a step a type to break the circle.
 *
 * <p>An instance serves one compilation, which runs in one thread.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CellTypeInference {

    /**
     * How many times in a row the formulas of a circle are compiled with no more cells getting a type, or the type
     * they were read with, before the types are taken for ones that never agree.
     */
    private static final int MAX_ROUNDS = 5;

    private static final ThreadLocal<CellTypeInference> CURRENT = new ThreadLocal<>();

    /** The formulas being compiled now by their cells, each asked for by the one before it. */
    private final SequencedMap<SpreadsheetCell, Formula> formulas = new LinkedHashMap<>();
    /** The cells with a temporary type, with the place of the first formula the type depends on. */
    private final Map<SpreadsheetCell, Integer> temporaryCells = new HashMap<>();
    /** The types the cells of the circles compiled again have got so far. */
    private final Map<SpreadsheetCell, IOpenClass> foundTypes = new HashMap<>();
    /** The type of a cell nothing is known about: the {@code null} type, or an {@code Object} in the last round. */
    private IOpenClass unknownType = NullOpenClass.the;

    /** Returns the type of a cell, temporary while {@link SpreadsheetCell#isTypeSettled()} is {@code false}. */
    static IOpenClass typeOf(SpreadsheetStructureBuilder builder, SpreadsheetCell cell) {
        var current = CURRENT.get();
        if (current != null) {
            return current.find(builder, cell);
        }
        CURRENT.set(new CellTypeInference());
        try {
            return CURRENT.get().find(builder, cell);
        } finally {
            CURRENT.remove();
        }
    }

    /**
     * Binds a table that a formula being compiled needs.
     *
     * <p>A table is bound once, unlike a formula of a circle. So it reads a cell with no known type as an
     * {@code Object}, which any type found later fits.
     */
    public static void bindTable(Runnable binding) {
        var current = CURRENT.get();
        if (current == null) {
            binding.run();
            return;
        }
        var formula = current.currentFormula();
        var bindsOuterTable = formula.bindsTable;
        formula.bindsTable = true;
        try {
            binding.run();
        } finally {
            formula.bindsTable = bindsOuterTable;
        }
    }

    private IOpenClass find(SpreadsheetStructureBuilder builder, SpreadsheetCell cell) {
        var type = findForFormula(builder, cell);
        return !cell.isTypeSettled() && NullOpenClass.isAnyNull(type) && currentFormula().bindsTable
                ? JavaOpenClass.OBJECT : type;
    }

    private IOpenClass findForFormula(SpreadsheetStructureBuilder builder, SpreadsheetCell cell) {
        var dependsOn = temporaryCells.get(cell);
        if (dependsOn != null) {
            currentDependsOn(dependsOn);
            return cell.getType();
        }
        var inCompilation = formulas.get(cell);
        if (inCompilation != null) {
            currentDependsOn(inCompilation.place);
            inCompilation.readAs = foundTypes.getOrDefault(cell, unknownType);
            return inCompilation.readAs;
        }
        compile(new Formula(builder, cell, formulas.size()));
        return cell.getType();
    }

    private Formula currentFormula() {
        return formulas.lastEntry().getValue();
    }

    /** Tells the formula being compiled now that its type depends on the formula at the given place. */
    private void currentDependsOn(int place) {
        var current = currentFormula();
        current.dependsOn = Math.min(current.dependsOn, place);
    }

    private void compile(Formula formula) {
        formulas.put(formula.cell, formula);
        try {
            compileUntilTypesAgree(formula);
        } finally {
            formulas.pollLastEntry();
        }
        if (formula.isTemporary()) {
            formula.cell.setTypeTemporary(true);
            // The formulas compiled for this one are in the same circle, so they depend on the same formula before it
            formula.circle.forEach(member -> temporaryCells.put(member.cell, formula.dependsOn));
            currentDependsOn(formula.dependsOn);
            currentFormula().circle.addAll(formula.circle);
        } else {
            formula.circle.forEach(this::settle);
        }
    }

    private void compileUntilTypesAgree(Formula formula) {
        formula.compile();
        // The first formula of a circle compiles the circle again, so a formula with a temporary type waits for it
        var progress = 0;
        var roundsLeft = MAX_ROUNDS;
        while (roundsLeft > 0 && formula.needsOneMoreRound()) {
            keepFoundTypes(formula);
            compileAgain(formula);
            var progressNow = formula.countProgress();
            if (progressNow > progress) {
                progress = progressNow;
                roundsLeft = MAX_ROUNDS;
            } else {
                roundsLeft--;
            }
        }
        if (formula.needsOneMoreRound()) {
            compileWithObjects(formula);
        }
    }

    /** Compiles a circle whose types never agree. */
    private void compileWithObjects(Formula formula) {
        formula.circle.forEach(member -> foundTypes.remove(member.cell));
        var outer = unknownType;
        unknownType = JavaOpenClass.OBJECT;
        try {
            compileAgain(formula);
        } finally {
            unknownType = outer;
        }
    }

    private void compileAgain(Formula formula) {
        formula.circle.forEach(this::forget);
        formula.compile();
    }

    /**
     * Keeps the types the cells of a circle got for the next round.
     *
     * <p>Some circles agree both on a primitive type and on its wrapper, such as {@code double} and {@code Double}. So
     * the wrapper is taken first, whatever cell the circle is entered through. Once the types agree, each cell takes
     * its own type, and the cells that are read and still have no type are an {@code Object} from then on.
     */
    private void keepFoundTypes(Formula formula) {
        if (formula.circle.stream().allMatch(Formula::isWrapperAsRead)) {
            formula.circle.forEach(member -> foundTypes.put(member.cell,
                    member.isUntyped() ? JavaOpenClass.OBJECT : member.cell.getType()));
        } else {
            formula.circle.forEach(this::keepWrapper);
        }
    }

    /** Keeps the type a cell got, a wrapper for a primitive one. A formula that failed gives none. */
    private void keepWrapper(Formula formula) {
        if (!formula.isUntyped()) {
            foundTypes.put(formula.cell, wrapperOf(formula.cell.getType()));
        } else if (foundTypes.get(formula.cell) != JavaOpenClass.OBJECT) {
            foundTypes.remove(formula.cell);
        }
    }

    /** Returns the wrapper of a primitive type, or an array of wrappers for an array of primitive values. */
    private static IOpenClass wrapperOf(IOpenClass type) {
        return type.isArray()
                ? wrapperOf(type.getComponentClass()).getArrayType(1)
                : OpenClassUtils.toWrapperIfPrimitive(type);
    }

    private void settle(Formula formula) {
        temporaryCells.remove(formula.cell);
        foundTypes.remove(formula.cell);
        formula.cell.setTypeTemporary(false);
    }

    private void forget(Formula formula) {
        temporaryCells.remove(formula.cell);
        formula.builder.forgetFormula(formula.cell);
    }

    /** A formula being compiled. */
    @RequiredArgsConstructor
    private static final class Formula {
        private final SpreadsheetStructureBuilder builder;
        private final SpreadsheetCell cell;
        /** The place among the formulas being compiled. */
        private final int place;
        /** The place of the first formula the type depends on; its own one when there is none before it. */
        private int dependsOn;
        /** The type the cell was read with while its formula was being compiled, if it was. */
        private @Nullable IOpenClass readAs;
        /** Whether a table this formula needs is being bound now. */
        private boolean bindsTable;
        /** This formula and the formulas with a temporary type compiled for it. */
        private final List<Formula> circle = new ArrayList<>();

        void compile() {
            dependsOn = place;
            readAs = null;
            circle.clear();
            builder.compileFormula(cell);
            circle.add(this);
        }

        boolean isTemporary() {
            return dependsOn < place;
        }

        /** Counts the cells of the circle that have a type, and the ones that were read with the type they have. */
        int countProgress() {
            var typed = circle.stream().filter(member -> !member.isUntyped()).count();
            var agreed = circle.stream().filter(member -> member.cell.getType().equals(member.readAs)).count();
            return (int) (typed + agreed);
        }

        /** Whether a cell of the circle got another type than it was read with, or was read with no type. */
        boolean needsOneMoreRound() {
            return !isTemporary() && !circle.stream()
                    .allMatch(member -> member.isTypeAsRead() && member.readAs != NullOpenClass.the);
        }

        /** Whether the cell got the type it was read with. A cell of a formula that failed is read as an Object. */
        boolean isTypeAsRead() {
            return readAs == null || readAs.equals(cell.getType()) || readAs == JavaOpenClass.OBJECT && isUntyped();
        }

        /** Whether the cell got the type it was read with, when a primitive type and its wrapper are the same. */
        boolean isWrapperAsRead() {
            return isTypeAsRead() || readAs != null && wrapperOf(readAs).equals(wrapperOf(cell.getType()));
        }

        boolean isUntyped() {
            return NullOpenClass.isAnyNull(cell.getType());
        }
    }
}
