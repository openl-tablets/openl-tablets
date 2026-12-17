package org.openl.studio.projects.service.tables.format;


import org.openl.studio.projects.model.tables.RawTableRole;

/**
 * What a place of a table is: the role it takes, and how its value is typed.
 *
 * @param role     what the place means
 * @param typing   how the value of the place is typed
 * @param byRow    whether each row of the place is a region of its own, which draws the line of its role, rather than
 *                 a part of one region spanning the rows
 * @param returned whether the table returns the place among other cells, which keeps its role and is bold, as the
 *                 cells a {@code SpreadsheetResult} marks
 * @param local    whether the place holds a local value of a Spreadsheet, a step or a column it marks {@code ~}: it
 *                 keeps its role and is italic in the muted colour. A place is never both returned and local
 * @author Yury Molchan
 */
record Place(RawTableRole role, Typing typing, boolean byRow, boolean returned, boolean local) {

    /** How the value of a place is typed. */
    enum Typing {
        /** The place holds no value to type, such as a title or a name. */
        NONE,
        /** The value is typed as the compiler reads it. */
        VALUE,
        /** The value is code, whatever it reads like. */
        CODE
    }

    /**
     * A place of a role, its value typed as the role types it: the values, the outputs and the results are typed as
     * the compiler reads them, every other role holds no value to type.
     *
     * @param role what the place means
     * @return the place
     */
    static Place of(RawTableRole role) {
        return new Place(role, typingOf(role), false, false, false);
    }

    /**
     * A place of a role holding values typed as the compiler reads them, whatever the role, such as the keys of a Data
     * table.
     *
     * @param role what the place means
     * @return the place
     */
    static Place valued(RawTableRole role) {
        return new Place(role, Typing.VALUE, false, false, false);
    }

    /**
     * A place of a role holding code, such as the body of a Method table.
     *
     * @param role what the place means
     * @return the place
     */
    static Place code(RawTableRole role) {
        return new Place(role, Typing.CODE, false, false, false);
    }

    /** This place taking another role, its value typed as before unless the role holds no value. */
    Place as(RawTableRole other) {
        return new Place(other, typingOf(other) == Typing.NONE ? Typing.NONE : typing, byRow, returned, local);
    }

    /** This place holding no value to type, such as the name of a step a Spreadsheet returns. */
    Place untyped() {
        return new Place(role, Typing.NONE, byRow, returned, local);
    }

    /** This place with each of its rows a region of its own, such as a row of the horizontal values of a lookup. */
    Place byRows() {
        return new Place(role, typing, true, returned, local);
    }

    /** This place returned among other cells: bold, keeping its role, as a cell a {@code SpreadsheetResult} marks. */
    Place asReturned() {
        return new Place(role, typing, byRow, true, false);
    }

    /**
     * This place holding a local value: italic in the muted colour, keeping its role, as a cell of a step or a column a
     * Spreadsheet marks {@code ~}. A place the table returns stays as it is: a returned place is never local.
     */
    Place asLocal() {
        return returned || role == RawTableRole.RESULT ? this : new Place(role, typing, byRow, false, true);
    }

    private static Typing typingOf(RawTableRole role) {
        return switch (role) {
            case VALUE, OUTPUT, RESULT -> Typing.VALUE;
            default -> Typing.NONE;
        };
    }
}
