package org.openl.excel.parser.sax;

import static org.apache.poi.xssf.usermodel.XSSFRelation.NS_SPREADSHEETML;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.xml.sax.Attributes;

/**
 * Tells the elements of a spreadsheet from those of other namespaces, for an XML parser that reads names as they are
 * written.
 *
 * <p>A parser that resolves the namespaces looks each name up in them, a tenth of the time of reading a sheet. All
 * the elements of a sheet usually have one namespace, which the first of them declares.
 *
 * @author Yury Molchan
 */
final class SpreadsheetNames {

    private static final String XMLNS = "xmlns";
    private static final String XMLNS_PREFIX = "xmlns:";
    /** The prefix of the names written without one. */
    private static final String NO_PREFIX = "";

    /** The prefixes that stand for the namespace of a spreadsheet at the element being read. */
    private Set<String> prefixes = Set.of();
    private boolean plainNames;

    private int depth;
    private final Deque<Scope> outer = new ArrayDeque<>();

    /** The prefixes to return to at the end of the element that changed them. */
    private record Scope(int depth, Set<String> prefixes) {
    }

    /**
     * Enters an element.
     *
     * @return its name without the prefix, or {@code null} for an element of another namespace
     */
    @Nullable String start(String name, Attributes attributes) {
        depth++;
        for (var i = 0; i < attributes.getLength(); i++) {
            var attribute = attributes.getQName(i);
            if (attribute.startsWith(XMLNS)) {
                declare(attribute, attributes.getValue(i));
            }
        }
        return localName(name);
    }

    /**
     * Leaves an element.
     *
     * @return its name without the prefix, or {@code null} for an element of another namespace
     */
    @Nullable String end(String name) {
        var localName = localName(name);
        if (!outer.isEmpty() && outer.peek().depth() == depth) {
            use(outer.pop().prefixes());
        }
        depth--;
        return localName;
    }

    private void declare(String attribute, String uri) {
        String prefix;
        if (attribute.equals(XMLNS)) {
            prefix = NO_PREFIX;
        } else if (attribute.startsWith(XMLNS_PREFIX)) {
            prefix = attribute.substring(XMLNS_PREFIX.length());
        } else {
            return;
        }
        var ofSpreadsheet = NS_SPREADSHEETML.equals(uri);
        if (ofSpreadsheet == prefixes.contains(prefix)) {
            return;
        }
        if (outer.isEmpty() || outer.peek().depth() != depth) {
            outer.push(new Scope(depth, prefixes));
        }
        var changed = new HashSet<>(prefixes);
        if (ofSpreadsheet) {
            changed.add(prefix);
        } else {
            changed.remove(prefix);
        }
        use(changed);
    }

    private void use(Set<String> newPrefixes) {
        prefixes = newPrefixes;
        plainNames = newPrefixes.contains(NO_PREFIX);
    }

    private @Nullable String localName(String name) {
        var colon = name.indexOf(':');
        if (colon < 0) {
            return plainNames ? name : null;
        }
        return prefixes.contains(name.substring(0, colon)) ? name.substring(colon + 1) : null;
    }
}
