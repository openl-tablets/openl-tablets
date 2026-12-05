package org.openl.rules.tableeditor.model;

import java.util.Arrays;
import java.util.Objects;

/**
 * The editor a cell asks for, and what that editor needs to know about the cell.
 *
 * @param editor the kind of editor, one of the {@code CE_*} names
 * @param params what bounds the editor — the choices to pick from, the range to stay within, the editor of an
 *               element — or {@code null} when the kind alone says everything
 */
public record EditorTypeResponse(String editor, Object params) {

    public static final String CE_TEXT = "text";
    public static final String CE_NUMERIC = "numeric";
    public static final String CE_MULTILINE = "multiline";
    public static final String CE_COMBO = "combo";
    public static final String CE_DATE = "date";
    public static final String CE_MULTISELECT = "multiselect";
    public static final String CE_FORMULA = "formula";
    public static final String CE_BOOLEAN = "boolean";
    public static final String CE_ARRAY = "array";
    public static final String CE_RANGE = "range";
    public static final String CE_INTEGER = "integer";
    public static final String CE_DOUBLE = "double";

    public static final String DEFAULT_SEPARATOR = ",";

    public EditorTypeResponse(String editor) {
        this(editor, null);
    }

    /**
     * How the entries of an array are written into one cell.
     *
     * @param separator   what separates the entries
     * @param entryEditor the editor one entry is written with
     * @param intOnly     {@code true} when only whole numbers are accepted as entries
     */
    public record ArrayEditorParams(String separator, String entryEditor, boolean intOnly) {
    }

    /**
     * How the bounds of a range are entered.
     *
     * @param entryEditor the editor one bound is written with
     */
    public record NumberRangeParams(String entryEditor) {
    }

    /**
     * The values one of which is chosen.
     *
     * @param choices       the values to choose from
     * @param displayValues what to show for each choice, in the same order
     */
    public record ComboBoxParam(String[] choices, String[] displayValues) {

        @Override
        public boolean equals(Object obj) {
            return obj instanceof ComboBoxParam(var otherChoices, var otherDisplayValues)
                    && Arrays.equals(choices, otherChoices)
                    && Arrays.equals(displayValues, otherDisplayValues);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(choices) + Arrays.hashCode(displayValues);
        }

        @Override
        public String toString() {
            return "ComboBoxParam[choices=%s, displayValues=%s]".formatted(Arrays.toString(choices),
                    Arrays.toString(displayValues));
        }
    }

    /**
     * The values several of which are chosen, and how the chosen ones are written into one cell.
     *
     * @param choices          the values to choose from
     * @param displayValues    what to show for each choice, in the same order
     * @param separator        what separates the chosen values in the cell
     * @param separatorEscaper what precedes a separator that belongs to a value
     */
    public record MultiChoiceParam(String[] choices, String[] displayValues, String separator,
                                   String separatorEscaper) {

        @Override
        public boolean equals(Object obj) {
            return obj instanceof MultiChoiceParam(
                    var otherChoices, var otherDisplayValues, var otherSeparator, var otherSeparatorEscaper
            ) && Arrays.equals(choices, otherChoices)
                    && Arrays.equals(displayValues, otherDisplayValues)
                    && Objects.equals(separator, otherSeparator)
                    && Objects.equals(separatorEscaper, otherSeparatorEscaper);
        }

        @Override
        public int hashCode() {
            return Objects.hash(Arrays.hashCode(choices), Arrays.hashCode(displayValues), separator,
                    separatorEscaper);
        }

        @Override
        public String toString() {
            return "MultiChoiceParam[choices=%s, displayValues=%s, separator=%s, separatorEscaper=%s]"
                    .formatted(Arrays.toString(choices), Arrays.toString(displayValues), separator,
                            separatorEscaper);
        }
    }

}
