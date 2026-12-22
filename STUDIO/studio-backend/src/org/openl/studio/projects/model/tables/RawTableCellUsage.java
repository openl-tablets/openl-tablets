package org.openl.studio.projects.model.tables;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One piece of a cell's text that the compiler resolved to something.
 *
 * <p>The range is over the cell's value as text, so a screen can mark exactly the characters the compiler
 * matched — a rule called in a formula, a field of a datatype, the name of a type — and say what they stand
 * for. A usage that stands for a table also carries that table's identifier, so following it needs no lookup.
 *
 * <p>A value of an array type is written as its elements separated by commas alone, such as {@code RSU2,RSU3} for a
 * cell that holds {@code RSU2, RSU3}.
 *
 * @param start       index of the first character the usage covers
 * @param end         index after the last character it covers
 * @param description what the compiler says about it, as the Editor shows in a tooltip
 * @param tableId     table the usage refers to, absent when it refers to no table of its own
 * @param cell        cell of that table the usage leads to, absent when it leads to the table as a whole
 * @param module      module that table is read through, absent when no module of the workspace holds it
 * @param projectId   project that module belongs to, absent for the same reasons the module is; for a key of the
 *                    messages, the project the reader is sent to for its texts, when that is not the project read
 * @param messageKey  key of the localized message the usage names, absent for a usage of another kind and for a key
 *                    no file of the workspace writes, which has no texts to be sent to
 * @param kind        what the piece of text stands for
 * @param soft        {@code true} when the piece only may stand for it, absent when the compiler knows it does
 * @author Vladyslav Pikus
 */
@Builder(toBuilder = true)
public record RawTableCellUsage(
        @Parameter(description = "Index of the first character of the cell's text the usage covers")
        int start,

        @Parameter(description = "Index after the last character of the cell's text the usage covers")
        int end,

        @Parameter(description = "What the compiler says about the usage, shown as a tooltip")
        String description,

        @Parameter(description = """
                Identifier of the table the usage refers to, the one the Tables API addresses it by. \
                Absent for a usage that refers to no table of its own.""")
        @Nullable String tableId,

        @Parameter(description = """
                Address of the cell of the table the usage leads to, as the workbook names it, such as B7: for a key \
                of a record of a data table, the cell that holds the key in the row of the record. Absent when the \
                usage leads to the table as a whole.""")
        @Nullable String cell,

        @Parameter(description = """
                Module the table the usage refers to is read through, so a reader can be sent to it. \
                Absent when the usage refers to no table, or to one no module of the workspace holds.""")
        @Nullable String module,

        @Parameter(description = """
                Identifier of the project the module belongs to, which for a table of a dependency is not \
                the project being read. Absent for the same reasons the module is. For a key of the localized \
                messages, the project the key is written in: one the project being read depends on, which gives \
                the key while that project writes it in no language. Absent when the key is to be read in the \
                project being read.""")
        @Nullable String projectId,

        @Parameter(description = """
                Key of the localized message the usage names, as a call of msg writes it, so a reader can be sent \
                to its texts. Absent for a usage of another kind, and for a key no localization file of the \
                workspace writes, such as one a library of the project gives: its description tells its text.""")
        @Nullable String messageKey,

        @Parameter(description = "What the covered text stands for")
        RawTableUsageKind kind,

        @Parameter(description = """
                True when the covered text only may stand for what the kind says, as a text that equals the key \
                of a localized message, which a table may give to a later call of msg. Absent when the compiler \
                knows what the text stands for.""")
        @Nullable Boolean soft
) {
}
