package org.openl.excel.parser.sax;

import java.util.ArrayList;
import java.util.List;

import lombok.Getter;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.jspecify.annotations.Nullable;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import org.openl.util.StringUtils;

/**
 * Reads the shared strings of an {@code .xlsx} workbook as plain texts, with the spaces around them cut off. An empty
 * string is {@code null}.
 *
 * <p>The text of a string of several fonts is that of its runs together. The phonetic text of a string is left out,
 * and an escaped character, such as {@code _x000D_}, is read as the character it stands for.
 *
 * <p>It takes the names of the elements as they are written, from an XML parser that resolves no namespaces.
 *
 * @author Yury Molchan
 */
class SharedStringsHandler extends DefaultHandler {

    /** The mark every escaped character starts with. */
    private static final String ESCAPE = "_x";

    @Getter
    private final List<@Nullable String> strings = new ArrayList<>();

    private final SpreadsheetNames names = new SpreadsheetNames();
    private final StringBuilder text = new StringBuilder();
    private boolean textIsOpen;
    private boolean phoneticIsOpen;

    @Override
    public void startElement(String uri, String localName, String qName, Attributes attributes) {
        switch (names.start(qName, attributes)) {
            case "si" -> text.setLength(0);
            case "rPh" -> phoneticIsOpen = true;
            case "t" -> textIsOpen = !phoneticIsOpen;
            case null, default -> {
                // the fonts of the runs are read only for the tables shown with them
            }
        }
    }

    @Override
    public void endElement(String uri, String localName, String qName) {
        switch (names.end(qName)) {
            case "si" -> strings.add(StringUtils.trimToNull(decode(text.toString())));
            case "rPh" -> phoneticIsOpen = false;
            case "t" -> textIsOpen = false;
            case null, default -> {
                // holds no text
            }
        }
    }

    @Override
    public void characters(char[] ch, int start, int length) {
        if (textIsOpen) {
            text.append(ch, start, length);
        }
    }

    private static String decode(String text) {
        return text.contains(ESCAPE) ? new XSSFRichTextString(text).getString() : text;
    }
}
