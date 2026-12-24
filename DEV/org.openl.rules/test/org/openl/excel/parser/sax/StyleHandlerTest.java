package org.openl.excel.parser.sax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

class StyleHandlerTest {

    private static MinimalStyleTable read(String xfs) throws ParserConfigurationException, SAXException,
            IOException {
        var styles = """
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <numFmts count="1"><numFmt numFmtId="164" formatCode="0.000"/></numFmts>
                <cellXfs>%s</cellXfs>
                </styleSheet>""".formatted(xfs);
        var factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        var handler = new StyleHandler();
        factory.newSAXParser()
                .parse(new ByteArrayInputStream(styles.getBytes(StandardCharsets.UTF_8)), handler);
        return handler.getStyleTable();
    }

    @Test
    void aStyleWithoutANumberFormatHasTheGeneralFormat() throws Exception {
        var table = read("<xf numFmtId=\"164\"/><xf fontId=\"0\"/>");

        assertEquals("0.000", table.getFormat(0).getFormatString());
        assertEquals(0, table.getFormat(1).getFormatIndex());
        assertEquals("General", table.getFormat(1).getFormatString());
    }

    @Test
    void aStyleIndexAfterTheLastStyleFallsBackToTheFirstStyle() throws Exception {
        var table = read("<xf numFmtId=\"164\"/><xf numFmtId=\"0\"/>");

        assertEquals(164, table.getFormat(2).getFormatIndex());
        assertEquals(164, table.getFormat(-1).getFormatIndex());
    }

    @Test
    void theFormatOfAStyleIsMadeOnce() throws Exception {
        var table = read("<xf numFmtId=\"164\"/><xf numFmtId=\"14\"/>");

        assertSame(table.getFormat(1), table.getFormat(1));
        assertEquals(14, table.getFormat(1).getFormatIndex());
        assertSame(table.getFormat(0), table.getFormat(7));
    }

    @Test
    void tellsTheIndentOfTheStylesThatHaveOne() throws Exception {
        var table = read("""
                <xf numFmtId="0"/>
                <xf numFmtId="0"><alignment horizontal="left"/></xf>
                <xf numFmtId="0"><alignment indent="3"/></xf>""");

        assertNull(table.getIndent(0));
        assertNull(table.getIndent(1));
        assertEquals((short) 3, table.getIndent(2));
        assertNull(table.getIndent(3));
        assertNull(table.getIndent(-1));
    }
}
