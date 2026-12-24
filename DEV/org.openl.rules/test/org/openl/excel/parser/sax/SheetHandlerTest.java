package org.openl.excel.parser.sax;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.StringReader;
import java.util.List;
import javax.xml.parsers.SAXParserFactory;

import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.InputSource;
import org.xml.sax.helpers.AttributesImpl;

import org.openl.excel.parser.ExcelParseException;
import org.openl.excel.parser.ParserDateUtil;

/**
 * @author Yury Molchan
 */
class SheetHandlerTest {

    private final SheetHandler handler = new SheetHandler(List.of("zero", "one"), false, null, new ParserDateUtil());

    private void openSheet() {
        var attributes = new AttributesImpl();
        attributes.addAttribute("", "", "xmlns", "CDATA", XSSFRelation.NS_SPREADSHEETML);
        handler.startElement("", "", "worksheet", attributes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A1", "Z9", "AA10", "AZ27", "XFD1048576", "a1", "bC12", "C007"})
    void readsAValueAtThePlacePoiReads(String reference) {
        openSheet();
        cell(reference, "5");
        handler.endDocument();

        assertEquals(new CellAddress(reference), handler.getStart());
        assertArrayEquals(new Object[][]{{5}}, handler.getCells());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "A", "A1B", "$B$3", "A99999999999"})
    void failsOnAReferenceOfNoCell(String reference) {
        openSheet();
        assertThrows(IllegalArgumentException.class, () -> cell(reference, "5"));
    }

    /** Most cells of a sheet hold a style only: their place is not even read. */
    @Test
    void aCellWithoutAValueIsPassedOver() {
        openSheet();
        for (var reference : List.of("A1", "$B$3")) {
            startCell(reference, new AttributesImpl());
            handler.endElement("", "", "c");
        }
        cell("C4", "5");
        handler.endDocument();

        assertEquals(new CellAddress("C4"), handler.getStart());
        assertArrayEquals(new Object[][]{{5}}, handler.getCells());
    }

    @Test
    void readsASharedStringByItsIndex() {
        openSheet();
        sharedCell("A1", "1");
        handler.endDocument();

        assertArrayEquals(new Object[][]{{"one"}}, handler.getCells());
        assertThrows(ExcelParseException.class, () -> sharedCell("A2", "x"));
        assertThrows(IndexOutOfBoundsException.class, () -> sharedCell("A2", "2"));
    }

    @Test
    void aBooleanCellWithoutAValueIsEmpty() {
        openSheet();
        booleanCell("A1", "");
        booleanCell("B1", "1");
        booleanCell("C1", "0");
        handler.endDocument();

        assertEquals(new CellAddress("B1"), handler.getStart());
        assertArrayEquals(new Object[][]{{true, false}}, handler.getCells());
    }

    @Test
    void placesTheCellsOfASheet() {
        openSheet();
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

    @ParameterizedTest
    @ValueSource(strings = {
            "<worksheet xmlns='%1$s'><c r='B2'><v>7</v></c></worksheet>",
            "<x:worksheet xmlns:x='%1$s'><x:c r='B2'><x:v>7</x:v></x:c></x:worksheet>",
            "<a xmlns='other'><b><worksheet xmlns='%1$s'><c r='B2'><v>7</v></c></worksheet>"
                    + "<c r='A1'><v>1</v></c></b></a>",
            "<worksheet xmlns='%1$s'><ext xmlns='other'><c r='A1'><v>1</v></c></ext><c r='B2'><v>7</v></c></worksheet>",
            "<worksheet xmlns='%1$s' xmlns:x='other'><x:c r='A1'><x:v>1</x:v></x:c><c r='B2'><v>7</v></c></worksheet>",
            "<x:worksheet xmlns:x='%1$s' xmlns='%1$s'><x:c r='B2'><v>7</v></x:c></x:worksheet>",
            "<worksheet xmlns='%1$s'><c r='B2' xmlnsx='other'><v>7</v></c></worksheet>",
            "<x:worksheet xmlns:x='%1$s'><c r='A1'><v>1</v></c><x:c r='B2'><x:v>7</x:v></x:c></x:worksheet>"
    })
    void readsOnlyTheElementsOfASpreadsheet(String xml) throws Exception {
        var factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.newSAXParser().parse(new InputSource(
                new StringReader(xml.formatted(XSSFRelation.NS_SPREADSHEETML))), handler);

        assertEquals(new CellAddress("B2"), handler.getStart());
        assertArrayEquals(new Object[][]{{7}}, handler.getCells());
    }

    @Test
    void readsAnInlineStringOfSeveralRunsWithoutItsPhoneticText() throws Exception {
        var xml = """
                <worksheet xmlns='%s'>\
                <c r='A1' t='inlineStr'><is><t>plain</t></is></c>\
                <c r='B1' t='inlineStr'><is><r><rPr><b/></rPr><t>one </t></r><r><t>two</t></r>\
                <rPh sb='0' eb='1'><t>phonetic</t></rPh><phoneticPr fontId='1'/></is></c>\
                <c r='C1' t='inlineStr'><is><t> </t></is></c>\
                <c r='D1' t='inlineStr'><is/></c>\
                <c r='E1'><v>7</v></c>\
                </worksheet>""".formatted(XSSFRelation.NS_SPREADSHEETML);
        var factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.newSAXParser().parse(new InputSource(new StringReader(xml)), handler);

        assertArrayEquals(new Object[][]{{"plain", "one two", null, null, 7}}, handler.getCells());
    }

    private void cell(String reference, String value) {
        cell(reference, value, new AttributesImpl());
    }

    private void sharedCell(String reference, String index) {
        var attributes = new AttributesImpl();
        attributes.addAttribute("", "t", "t", "CDATA", "s");
        cell(reference, index, attributes);
    }

    private void booleanCell(String reference, String value) {
        var attributes = new AttributesImpl();
        attributes.addAttribute("", "t", "t", "CDATA", "b");
        cell(reference, value, attributes);
    }

    private void cell(String reference, String value, AttributesImpl attributes) {
        startCell(reference, attributes);
        handler.startElement("", "", "v", new AttributesImpl());
        handler.characters(value.toCharArray(), 0, value.length());
        handler.endElement("", "", "v");
        handler.endElement("", "", "c");
    }

    private void startCell(String reference, AttributesImpl attributes) {
        attributes.addAttribute("", "r", "r", "CDATA", reference);
        handler.startElement("", "", "c", attributes);
    }
}
