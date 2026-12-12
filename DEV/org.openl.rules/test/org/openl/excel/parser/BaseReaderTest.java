package org.openl.excel.parser;

import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.io.InputStream;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.openl.rules.table.GridRegion;

// Stays public with protected @Test/lifecycle methods: subclasses live in sub-packages and inherit these tests.
// Package-private members would not be inherited across packages, so the inherited tests would stop running.
public abstract class BaseReaderTest {
    protected ExcelReader reader;

    protected abstract ExcelReader createReader() throws IOException;

    /** A stream that fails to give its content, as an archive entry that is damaged does. */
    protected static InputStream unreadableStream() {
        return new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("unreadable");
            }
        };
    }

    @BeforeEach
    protected void setUp() {
        try {
            reader = createReader();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @AfterEach
    protected void tearDown() {
        reader.close();
        reader = null;
    }

    @Test
    protected void getSheets() {
        List<? extends SheetDescriptor> sheets = reader.getSheets();

        assertEquals(4, sheets.size());

        assertEquals("Main", sheets.getFirst().getName());
        assertEquals("Second", sheets.get(1).getName());
        assertEquals("Sheet3", sheets.get(2).getName());

        assertEquals(0, sheets.getFirst().getIndex());
        assertEquals(1, sheets.get(1).getIndex());
        assertEquals(2, sheets.get(2).getIndex());
    }

    @Test
    protected void getMainSheet() {
        var cells = reader.getCells(reader.getSheets().getFirst());
        assertEquals(15, cells.length);
        assertEquals(1, cells[0].length);

        // Different type assertions
        var row = 0;
        assertEquals("Value", cells[row][0]);

        row++;
        assertThat(cells[row][0], instanceOf(Integer.class));
        assertEquals(1, cells[row][0]);

        row++;
        assertThat(cells[row][0], instanceOf(Double.class));
        assertEquals("1.5", cells[row][0].toString());

        row++;
        assertThat(cells[row][0], instanceOf(Boolean.class));
        assertEquals(true, cells[row][0]);

        row++;
        assertThat(cells[row][0], instanceOf(Date.class));
        Calendar expected = Calendar.getInstance();
        expected.clear();
        expected.set(2018, Calendar.DECEMBER, 20);
        assertEquals(expected.getTime(), cells[row][0]);

        // Custom date format
        row++;
        assertThat(cells[row][0], instanceOf(Date.class));
        expected.set(2018, Calendar.DECEMBER, 21);
        assertEquals(expected.getTime(), cells[row][0]);

        // Assertions for formulas
        // Double
        row++;
        assertThat(cells[row][0], instanceOf(Double.class));
        assertEquals("0.75", cells[row][0].toString());

        // Date
        row++;
        assertThat(cells[row][0], instanceOf(Date.class));
        expected.set(2018, Calendar.DECEMBER, 21);
        assertEquals(expected.getTime(), cells[row][0]);

        // String
        row++;
        assertEquals("ConcatValue", cells[row][0]);

        // Boolean
        row++;
        assertEquals(Boolean.TRUE, cells[row][0]);

        // Indention assertions
        row++;
        assertEquals(new AlignedValue("Indent 1", (short) 1), cells[row][0]);

        row++;
        assertEquals(new AlignedValue("Indent 2", (short) 2), cells[row][0]);

        // Trim assertions
        row++;
        assertEquals("Trim me!", cells[row][0]);

        row++;
        assertNull(cells[row][0]);
    }

    @Test
    protected void getSecondSheet() {
        var cells = reader.getCells(reader.getSheets().get(1));
        assertEquals(8, cells.length);
        assertEquals(2, cells[0].length);

        assertEquals("SimpleRules Integer  rule1 ( Integer  period )", cells[0][0]);
        assertEquals(MergedCell.MERGE_WITH_LEFT, cells[0][1]);
        assertEquals(MergedCell.MERGE_WITH_UP, cells[1][0]);
        assertEquals(MergedCell.MERGE_WITH_LEFT, cells[1][1]);
        assertEquals("Period", cells[2][0]);
        assertEquals("Factor", cells[2][1]);
        assertEquals(2, cells[3][0]);
        assertEquals(0, cells[3][1]);
        assertEquals(5, cells[4][0]);
        assertEquals(1, cells[4][1]);

        assertNull(cells[5][0]);
        assertNull(cells[5][1]);

        assertEquals("Vertical Merge", cells[6][0]);
        assertNull(cells[6][1]);
        assertEquals(MergedCell.MERGE_WITH_UP, cells[7][0]);
        assertEquals("Meaningful data", cells[7][1]);
    }

    @Test
    protected void getSheet3() {
        var cells = reader.getCells(reader.getSheets().get(2));
        assertEquals(0, cells.length);
    }

    @Test
    protected void getComments() {
        var tableStyles = reader.getTableStyles(reader.getSheets().getFirst(), new GridRegion(17, 1, 17, 1));

        var comment = tableStyles.getComment(17, 1);
        assertNotNull(comment);
        assertEquals("OpenL User:\nThis cell contains spaces only.", comment.getText());
    }

    @Test
    protected void getFormulas() {
        var tableStyles = reader.getTableStyles(reader.getSheets().getFirst(), new GridRegion(10, 1, 13, 1));

        assertEquals("B7/2", tableStyles.getFormula(10, 1));
        assertEquals("B10", tableStyles.getFormula(11, 1));
        assertEquals("\"Concat\"&B5", tableStyles.getFormula(12, 1));
        assertEquals("5>4", tableStyles.getFormula(13, 1));
    }

    @Test
    protected void getSharedFormulas() {
        var tableStyles = reader.getTableStyles(reader.getSheets().get(3), new GridRegion(2, 2, 11, 2));

        // Sometimes Excel uses Shared Formulas to optimize file size.
        // Check that formula exists in each row.
        for (var r = 2; r < 12; r++) {
            assertEquals("B" + (r + 1) + "*10", tableStyles.getFormula(r, 2), "Test #" + (r - 1) + " is failed");
        }
    }
}
