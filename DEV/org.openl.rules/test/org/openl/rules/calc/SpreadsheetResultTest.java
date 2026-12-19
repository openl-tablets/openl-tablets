package org.openl.rules.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Map;

import org.junit.jupiter.api.Test;

class SpreadsheetResultTest {

    @Test
    void toStringTest() {
        var sr = new SpreadsheetResult();
        sr.setColumnNames(new String[]{"A", "B"});
        sr.setRowNames(new String[]{"C", "D"});
        sr.setResults(new Object[][]{{1, "Text"}, {new int[]{2, 4}, new Double[]{3.3, 4.7}}});
        var text = sr.toString();
        assertEquals("-X- | A      | B         \nC   | 1      | Text      \nD   | [2, 4] | [3.3, 4.7]\n", text);
    }

    @Test
    void resultBuiltBySettersReadsItsValuesByTheNamesOfItsSteps() {
        // As JAXB and Jackson build a result they read, with the names of the steps only
        var sr = new SpreadsheetResult();
        sr.setColumnNames(new String[]{"Value"});
        sr.setRowNames(new String[]{"Premium", "Tax"});
        sr.setResults(new Object[][]{{100}, {7}});

        assertEquals(Map.of("Premium", 100, "Tax", 7), sr.toMap(false, null));
        assertEquals(100, sr.getModelValue("$Value$Premium"));
        assertEquals(Map.of("Premium", 100, "Tax", 7), new SpreadsheetResult(sr).toMap(false, null));
    }

    @Test
    void deserializedResultReadsItsValuesByTheNamesOfItsSteps() throws Exception {
        var sr = new SpreadsheetResult(new Object[][]{{100}, {7}},
                new String[]{"Premium", "Tax"},
                new String[]{"Value"},
                new String[]{"Premium", "Tax"},
                new String[]{"Value"},
                Map.of());
        var bytes = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(bytes)) {
            out.writeObject(sr);
        }
        try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            var read = (SpreadsheetResult) in.readObject();

            assertEquals(Map.of("Premium", 100, "Tax", 7), read.toMap(false, null));
        }
    }

    @Test
    void testComparable() {
        // toPlain in SPR does not work with SortedSets
        assertFalse(Comparable.class.isAssignableFrom(SpreadsheetResult.class));
    }

    @Test
    void toMapNumbersRepeatedNames() {
        var sr = new SpreadsheetResult(new Object[][]{{1}, {2}, {3}},
                new String[]{"R1", "R2", "R3"},
                new String[]{"C"},
                new String[]{"Total", "Total", "Total"},
                new String[]{"C"},
                Map.of());
        assertEquals(Map.of("Total", 1, "Total1", 2, "Total2", 3), sr.toMap(false, null));
    }

    @Test
    void toMapKeepsANameTakenByNull() {
        var sr = new SpreadsheetResult(new Object[][]{{null}, {2}},
                new String[]{"R1", "R2"},
                new String[]{"C"},
                new String[]{"Total", "Total"},
                new String[]{"C"},
                Map.of());
        var map = sr.toMap(false, null);
        assertEquals(2, map.size());
        assertTrue(map.containsKey("Total"));
        assertNull(map.get("Total"));
        assertEquals(2, map.get("Total1"));
    }

    @Test
    void equalResultsHaveTheSameNames() {
        var a = result(new Object[][]{{null}}, "R1");
        var b = result(new Object[][]{{null}}, "R2");
        assertNotEquals(a, b);
        assertNotEquals(b, a);
    }

    @Test
    void equalityIsSymmetric() {
        var a = result(new Object[][]{{1}, {null}}, "R1", "R2");
        var b = result(new Object[][]{{1}, {7}}, "R1", "R3");
        assertEquals(a.equals(b), b.equals(a));
        assertNotEquals(a, b);
    }

    @Test
    void equalResultsHaveEqualHashCodes() {
        var a = result(new Object[][]{{1}, {2}}, "R1", "R2");
        var b = result(new Object[][]{{2}, {1}}, "R2", "R1");
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());

        var repeated = result(new Object[][]{{1}, {1}, {2}}, "R1", "R1", "R2");
        var other = result(new Object[][]{{1}, {2}, {2}}, "R1", "R2", "R2");
        if (repeated.equals(other)) {
            assertEquals(repeated.hashCode(), other.hashCode());
        }
    }

    private static SpreadsheetResult result(Object[][] values, String... rows) {
        var columns = new String[]{"C"};
        return new SpreadsheetResult(values, rows, columns, rows, columns, null);
    }
}
