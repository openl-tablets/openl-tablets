package org.openl.studio.projects.service.tables.read;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;

import lombok.experimental.UtilityClass;

import org.openl.studio.projects.model.tables.RawTableCellUsage;

/**
 * Places the pieces the compiler resolved in a cell of an array type over the text a screen shows for the cell.
 *
 * <p>The Tables API answers such a cell as its elements, and a screen shows them separated by commas alone. The
 * compiler measures the pieces over the text of the cell, which can hold spaces around the commas, such as
 * {@code RSU2, RSU3}.
 *
 * <p>A piece moves with the element that holds it. A piece outside every element is left out. So is a piece of an
 * element that the text of the cell does not spell as the element is answered, and of every element after it.
 */
@UtilityClass
class ArrayCellUsages {

    /** The separator a screen shows between the elements of an array. */
    private static final int SEPARATOR_LENGTH = ",".length();

    /**
     * The pieces placed over the elements shown.
     *
     * @param usages the pieces, measured over the text of the cell
     * @param text   the text of the cell
     * @param array  the elements of the cell, as the Tables API answers them
     */
    static List<RawTableCellUsage> placed(List<RawTableCellUsage> usages, String text, Object array) {
        var elements = elementsOf(text, array);
        return usages.stream()
                .flatMap(usage -> elements.stream()
                        .filter(element -> element.holds(usage))
                        .findFirst()
                        .map(element -> element.place(usage))
                        .stream())
                .toList();
    }

    /** Where each element stands in the text of the cell and in the text shown, up to one the text does not spell. */
    private static List<Element> elementsOf(String text, Object array) {
        var elements = new ArrayList<Element>();
        var written = 0;
        var shown = 0;
        for (var i = 0; i < Array.getLength(array); i++) {
            var element = String.valueOf(Array.get(array, i));
            var at = text.indexOf(element, written);
            if (at < 0) {
                break;
            }
            elements.add(new Element(at, shown, element.length()));
            written = at + element.length();
            shown += element.length() + SEPARATOR_LENGTH;
        }
        return elements;
    }

    /**
     * An element of the cell.
     *
     * @param written where it starts in the text of the cell
     * @param shown   where it starts in the text shown
     * @param length  how many characters it has
     */
    private record Element(int written, int shown, int length) {

        boolean holds(RawTableCellUsage usage) {
            return written <= usage.start() && usage.end() <= written + length;
        }

        RawTableCellUsage place(RawTableCellUsage usage) {
            var shift = shown - written;
            return usage.toBuilder()
                    .start(usage.start() + shift)
                    .end(usage.end() + shift)
                    .build();
        }
    }
}
