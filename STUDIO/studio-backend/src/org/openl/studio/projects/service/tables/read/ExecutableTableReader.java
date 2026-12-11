package org.openl.studio.projects.service.tables.read;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.syntax.HeaderSyntaxNode;
import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.model.tables.ArgumentView;
import org.openl.studio.projects.model.tables.ExecutableView;
import org.openl.studio.projects.service.tables.OpenLTableUtils;

/**
 * Abstract class for reading executable tables.
 *
 * @author Vladyslav Pikus
 */
public abstract class ExecutableTableReader<T extends ExecutableView, R extends ExecutableView.Builder<?>> extends EditableTableReader<T, R> {

    protected ExecutableTableReader(Supplier<R> builderCreator) {
        super(builderCreator);
    }

    /**
     * An executable table is read by the shape its body gives it, so one written as a header alone — the way an
     * author leaves it while writing — is left to be read as the grid it is.
     */
    @Override
    public final boolean supports(IOpenLTable table) {
        return OpenLTableUtils.hasBody(table) && holdsTheHeader(table.getSyntaxNode().getHeader())
                && supportsShape(table);
    }

    /**
     * Whether the signature a view reads holds the whole header: the type of the table, its return type, its name
     * and its arguments. A header that says more, such as a type with spaces in it, is read as a grid instead: a
     * write of the signature would lose the rest of it.
     */
    private static boolean holdsTheHeader(HeaderSyntaxNode header) {
        var signature = signatureOf(header);
        var text = new StringBuilder(Objects.toString(signature.tableType(), ""));
        if (signature.collect() != null) {
            text.append(signature.collect());
        }
        text.append(Objects.toString(signature.returnType(), "")).append(Objects.toString(signature.name(), ""));
        if (signature.args() != null) {
            text.append('(')
                    .append(signature.args()
                            .stream()
                            .map(arg -> Objects.toString(arg.type, "") + Objects.toString(arg.name, ""))
                            .collect(Collectors.joining(",")))
                    .append(')');
        }
        return withoutSpaces(text).equals(withoutSpaces(header.getSourceString()));
    }

    private static String withoutSpaces(CharSequence text) {
        return text.codePoints()
                .filter(c -> !Character.isWhitespace(c))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    /** Whether the table, which has a body, is of the shape this reader reads. */
    protected abstract boolean supportsShape(IOpenLTable table);

    /**
     * Whether no two of the titles are alike.
     *
     * <p>A view keys the value of a column by its title, so two columns titled alike would read as one value, and
     * a write would put that value in both. Such a table is read as a grid instead.
     */
    protected static boolean hasDistinctTitles(List<? extends @Nullable String> titles) {
        return new HashSet<>(titles).size() == titles.size();
    }

    @Override
    protected void initialize(R builder, IOpenLTable openLTable) {
        super.initialize(builder, openLTable);
        initializeSignature(builder, openLTable.getSyntaxNode().getHeader());
    }

    private void initializeSignature(R builder, HeaderSyntaxNode header) {
        var signature = signatureOf(header);
        builder.tableType(signature.tableType());
        builder.returnType(signature.returnType());
        builder.name(signature.name());
        if (signature.args() != null) {
            builder.args(signature.args());
        }
    }

    /** The signature a header gives: the words of its type, return type and name, and its arguments. */
    private static Signature signatureOf(HeaderSyntaxNode header) {
        var headerSource = header.getSourceString();

        var parsedTableType = readIdentifier(headerSource, 0);

        var pos = parsedTableType.pos();
        String collect = null;
        if (header.isCollect()) {
            var parsedCollect = readIdentifier(headerSource, pos);
            collect = parsedCollect.identifier();
            pos = parsedCollect.pos();
        }

        var parsedReturnType = readIdentifier(headerSource, pos);
        var parsedName = readIdentifier(headerSource, parsedReturnType.pos());

        pos = rollWhitespaces(headerSource, parsedName.pos());
        List<ArgumentView> args = null;
        if (pos < headerSource.length() && headerSource.charAt(pos) == '(') {
            args = parseArguments(headerSource, pos);
        }
        return new Signature(parsedTableType.identifier(), collect, parsedReturnType.identifier(),
                parsedName.identifier(), args);
    }

    /**
     * The signature of a header.
     *
     * @param collect the {@code Collect} word of a table that collects its results, or {@code null}
     * @param args    the arguments, or {@code null} when the header has no parentheses
     */
    private record Signature(@Nullable String tableType,
                             @Nullable String collect,
                             @Nullable String returnType,
                             @Nullable String name,
                             @Nullable List<ArgumentView> args) {
    }

    private static List<ArgumentView> parseArguments(String headerSource, int pos) {
        var args = new ArrayList<ArgumentView>();
        pos++;
        while (pos < headerSource.length() && headerSource.charAt(pos) != ')') {
            var parsedType = readIdentifier(headerSource, pos);
            var parsedName = readIdentifier(headerSource, parsedType.pos());

            if (parsedType.hasIdentifier() || parsedName.hasIdentifier()) {
                args.add(ArgumentView.builder()
                        .type(parsedType.identifier())
                        .name(parsedName.identifier())
                        .build());
            }

            pos = rollWhitespaces(headerSource, parsedName.pos());
            if (pos < headerSource.length() && headerSource.charAt(pos) == ',') {
                pos++;
            } else {
                // no char ',' - end of arguments
                break;
            }
        }
        return Collections.unmodifiableList(args);
    }

    static ParsedIdentifier readIdentifier(String source, int from) {
        var pos = rollWhitespaces(source, from);
        var start = pos;
        pos = rollIdentifier(source, pos);
        return new ParsedIdentifier(pos, start < pos ? source.substring(start, pos) : null);
    }

    static int rollIdentifier(String s, int pos) {
        while (pos < s.length() && isIdentifierPart(s.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    private static boolean isIdentifierPart(char cp) {
        return Character.isJavaIdentifierPart(cp) || "[].<>:".indexOf(cp) > -1;
    }

    static int rollWhitespaces(String s, int pos) {
        while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) {
            pos++;
        }
        return pos;
    }

    record ParsedIdentifier(int pos, String identifier) {

        public boolean hasIdentifier() {
            return identifier != null;
        }

    }
}
