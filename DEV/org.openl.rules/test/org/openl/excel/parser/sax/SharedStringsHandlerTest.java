package org.openl.excel.parser.sax;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.SAXParserFactory;

import org.apache.poi.xssf.model.SharedStringsTable;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.InputSource;

import org.openl.util.StringUtils;

/**
 * The texts of the shared strings are those Apache POI reads.
 *
 * @author Yury Molchan
 */
class SharedStringsHandlerTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "<si><t>Rules void hello()</t></si><si><t>C1</t></si>",
            "<si><t xml:space='preserve'>  spaces   inside  </t></si><si><t>a&#10;b&amp;c&#x20AC;</t></si>",
            "<si><r><t xml:space='preserve'>Two </t></r><r><rPr><b/></rPr><t>fonts</t></r></si><si><t>next</t></si>",
            "<si><t>text</t><rPh sb='0' eb='1'><t>phonetic</t></rPh><phoneticPr fontId='1'/></si><si><t>next</t></si>",
            "<si><t/></si><si/><si><t>   </t></si><si><t>after the empty ones</t></si>",
            "<si><t>line_x000D_end</t></si><si><t>_x005F_x0041_</t></si><si><t>name_x and _xZZZZ_</t></si>",
            "<si><t><![CDATA[a<b]]></t></si><si><t>a<!-- comment -->b</t></si>",
            ""})
    void readsTheTextsPoiReads(String items) throws Exception {
        var xml = "<sst xmlns='" + XSSFRelation.NS_SPREADSHEETML + "'>" + items + "</sst>";

        assertEquals(readByPoi(xml), read(xml));
    }

    @Test
    void readsNamesWithAPrefix() throws Exception {
        assertEquals(List.of("text"),
                read("<x:sst xmlns:x='" + XSSFRelation.NS_SPREADSHEETML
                        + "' xmlns:o='other'><x:si><o:t>no text</o:t><x:t>text</x:t></x:si></x:sst>"));
    }

    private static List<String> read(String xml) throws Exception {
        var factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        var handler = new SharedStringsHandler();
        factory.newSAXParser().parse(new InputSource(new StringReader(xml)), handler);
        return handler.getStrings();
    }

    private static List<String> readByPoi(String xml) throws Exception {
        try (var table = new SharedStringsTable()) {
            table.readFrom(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            var texts = new ArrayList<String>();
            for (var item : table.getSharedStringItems()) {
                texts.add(StringUtils.trimToNull(item.toString()));
            }
            return texts;
        }
    }
}
