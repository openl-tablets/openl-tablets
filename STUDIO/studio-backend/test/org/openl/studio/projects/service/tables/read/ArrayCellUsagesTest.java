package org.openl.studio.projects.service.tables.read;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.studio.projects.model.tables.RawTableCellUsage;

/**
 * Verifies that the pieces of a cell of an array type cover the same elements in the text a screen shows, where the
 * elements stand separated by commas alone.
 */
class ArrayCellUsagesTest {

    @Test
    void movesEachPieceWithItsElement() {
        var text = "RSU050, RSU060";

        var placed = ArrayCellUsages.placed(List.of(usage(text, "RSU050"), usage(text, "RSU060")), text,
                new String[]{"RSU050", "RSU060"});

        assertEquals(List.of("RSU050", "RSU060"), spelled("RSU050,RSU060", placed));
    }

    @Test
    void keepsThePlaceOfAPieceInsideItsElement() {
        var text = " D1 ,  call(D2) ";

        var placed = ArrayCellUsages.placed(List.of(usage(text, "D2")), text, new String[]{"D1", "call(D2)"});

        assertEquals(List.of("D2"), spelled("D1,call(D2)", placed));
    }

    @Test
    void readsAnArrayOfPrimitives() {
        var text = "7, 42";

        var placed = ArrayCellUsages.placed(List.of(usage(text, "42")), text, new int[]{7, 42});

        assertEquals(List.of("42"), spelled("7,42", placed));
    }

    @Test
    void leavesOutAPieceOutsideEveryElement() {
        var text = "A ; B";

        var placed = ArrayCellUsages.placed(List.of(usage(text, ";")), text, new String[]{"A", "B"});

        assertEquals(List.of(), placed);
    }

    @Test
    void leavesOutThePiecesFromAnElementTheTextDoesNotSpell() {
        // An escaped comma is answered as a plain one, so the text no longer spells the element.
        var text = "A, B\\,C, D";

        var placed = ArrayCellUsages.placed(List.of(usage(text, "A"), usage(text, "D")), text,
                new String[]{"A", "B,C", "D"});

        assertEquals(List.of("A"), spelled("A,B,C,D", placed));
    }

    /** A piece covering the first place of the word in the text. */
    private static RawTableCellUsage usage(String text, String word) {
        var start = text.indexOf(word);
        return RawTableCellUsage.builder()
                .start(start)
                .end(start + word.length())
                .description(word)
                .build();
    }

    /** What each piece covers in the text shown. */
    private static List<String> spelled(String shown, List<RawTableCellUsage> usages) {
        return usages.stream()
                .map(usage -> shown.substring(usage.start(), usage.end()))
                .toList();
    }
}
