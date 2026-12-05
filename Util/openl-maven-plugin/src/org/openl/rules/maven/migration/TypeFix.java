package org.openl.rules.maven.migration;

import java.util.Comparator;
import java.util.Map;
import java.util.regex.Pattern;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.message.OpenLErrorMessage;

/**
 * Replaces the name of a type that is not found with the name of another type.
 * <p>
 * The compiler reports such a type at a piece of the code that does not always hold its name, as the brackets of an
 * array type or the {@code new} of an array. A name that is not found counts too, as the type of {@code Type.class}.
 * So the fix replaces the place nearest to that piece where the code names the type as a whole: not as a part of a
 * longer name, nor in a text literal or a comment. Only that place changes, so a step or a field named like the type
 * keeps its name.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor
final class TypeFix implements CodeFix {

    private static final Pattern NOT_FOUND = Pattern.compile("(?:Type '|Cannot find type: '|Identifier ')([^']+)'");

    private final Map<String, String> types;

    @Override
    public @Nullable String fix(String piece, OpenLErrorMessage error) {
        return piece.equals(nameOf(error)) ? types.get(piece) : null;
    }

    /**
     * The place where the code names the type that is not found, nearest to the piece the compiler reports.
     */
    @Override
    public Piece piece(String code, int start, int end, OpenLErrorMessage error) {
        var name = nameOf(error);
        return name == null || !types.containsKey(name)
                ? new Piece(start, end)
                : CodeText.namePositions(code, name)
                        .stream()
                        .map(at -> new Piece(at, at + name.length()))
                        .min(Comparator.comparingInt(piece -> distance(piece, start, end)))
                        .orElse(new Piece(start, end));
    }

    private static @Nullable String nameOf(OpenLErrorMessage error) {
        var notFound = NOT_FOUND.matcher(error.getSummary());
        return notFound.find() ? notFound.group(1) : null;
    }

    /**
     * How many characters lie between the piece and the part of the code between the positions: none when they touch
     * or overlap.
     */
    private static int distance(Piece piece, int start, int end) {
        return Math.max(0, Math.max(start - piece.end(), piece.start() - end));
    }
}
