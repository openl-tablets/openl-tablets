package org.openl.excel.parser.sax;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.helpers.AttributesImpl;

import org.openl.excel.parser.ParserDateUtil;

/**
 * @author Yury Molchan
 */
class SheetHandlerTest {

    private final SheetHandler handler = new SheetHandler(null, false, null, new ParserDateUtil());

    @ParameterizedTest
    @ValueSource(strings = {"A1", "Z9", "AA10", "AZ27", "XFD1048576", "a1", "bC12", "C007"})
    void readsAValueAtThePlacePoiReads(String reference) {
        cell(reference, "5");
        handler.endDocument();

        assertEquals(new CellAddress(reference), handler.getStart());
        assertArrayEquals(new Object[][]{{5}}, handler.getCells());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "A", "A1B", "$B$3", "A99999999999"})
    void failsOnAReferenceOfNoCell(String reference) {
        assertThrows(IllegalArgumentException.class, () -> cell(reference, "5"));
    }

    @Test
    void placesTheCellsOfASheet() {
        cell("Y3", "1");
        cell("AB3", "2");
        cell("Z12", "3");
        handler.endDocument();

        assertEquals(new CellAddress("Y3"), handler.getStart());
        var cells = handler.getCells();
        assertEquals(10, cells.length);
        assertArrayEquals(new Object[]{1, null, null, 2}, cells[0]);
        assertArrayEquals(new Object[]{null, 3, null, null}, cells[9]);
    }

    private void cell(String reference, String value) {
        var attributes = new AttributesImpl();
        attributes.addAttribute("", "r", "r", "CDATA", reference);
        handler.startElement(XSSFRelation.NS_SPREADSHEETML, "c", "c", attributes);
        handler.startElement(XSSFRelation.NS_SPREADSHEETML, "v", "v", new AttributesImpl());
        handler.characters(value.toCharArray(), 0, value.length());
        handler.endElement(XSSFRelation.NS_SPREADSHEETML, "v", "v");
        handler.endElement(XSSFRelation.NS_SPREADSHEETML, "c", "c");
    }
}
