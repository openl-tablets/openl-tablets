package org.openl.studio.projects.service.tables.read;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import org.openl.rules.tableeditor.model.ui.CellModel;

/**
 * The cells a merged one reaches over, in a table read as a matrix.
 */
class CoveredCellsTest {

    private static CellModel merged(int row, int column, int rowspan, int colspan) {
        var cell = new CellModel(row, column);
        cell.setRowspan(rowspan);
        cell.setColspan(colspan);
        return cell;
    }

    private static String draw(CoveredCells cells, int height, int width) {
        var text = new StringBuilder();
        for (var r = 0; r < height; r++) {
            for (var c = 0; c < width; c++) {
                text.append(cells.holds(r, c) ? 'x' : '.');
            }
            text.append('\n');
        }
        return text.toString();
    }

    @Test
    void marksTheCellsAMergedOneReachesOverButItself() {
        var cells = new CoveredCells(3, 4);

        cells.mark(0, 1, merged(0, 1, 2, 3));

        assertEquals("..xx\n"
                + ".xxx\n"
                + "....\n", draw(cells, 3, 4));
    }

    @Test
    void marksNothingForACellThatIsNotMerged() {
        var cells = new CoveredCells(2, 2);

        cells.mark(1, 1, merged(1, 1, 1, 1));

        assertEquals("..\n..\n", draw(cells, 2, 2));
    }

    @Test
    void stopsAtTheEdgeOfTheMatrix() {
        var cells = new CoveredCells(2, 2);

        // The merged cell reaches past the part of the table read
        cells.mark(1, 0, merged(1, 0, 5, 7));

        assertEquals("..\n.x\n", draw(cells, 2, 2));
    }
}
