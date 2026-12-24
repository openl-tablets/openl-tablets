package org.openl.studio.projects.service.tables.read;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import org.openl.rules.lang.xls.OverloadedMethodsDictionary;
import org.openl.rules.lang.xls.syntax.HeaderSyntaxNode;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.IOpenLTable;
import org.openl.studio.projects.model.tables.DataView;
import org.openl.studio.projects.model.tables.LookupView;
import org.openl.studio.projects.model.tables.SimpleRulesView;
import org.openl.studio.projects.model.tables.SimpleSpreadsheetView;
import org.openl.studio.projects.model.tables.SmartRulesView;
import org.openl.studio.projects.model.tables.SummaryTableView;
import org.openl.studio.projects.model.tables.TestView;
import org.openl.studio.projects.model.tables.VocabularyView;
import org.openl.studio.projects.service.tables.OpenLTableUtils;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.AMethod;
import org.openl.types.impl.MethodKey;

/**
 * Reads any OpenL table to {@link SummaryTableView} model.
 *
 * @author Vladyslav Pikus
 */
@Component
public class SummaryTableReader extends TableReader<SummaryTableView, SummaryTableView.Builder> {

    /** The folder the path of a module is told from: the working folder of the server. */
    private static final Path WORKING_FOLDER = workingFolder();

    public SummaryTableReader() {
        super(SummaryTableView::builder);
    }

    /**
     * Reads the table, telling its version from the other versions of the same table.
     *
     * <p>A table shares its signature with the other versions of itself: which of them answers a call is decided by
     * the dimension properties. The dictionary is what knows the versions of a signature, so a table read with it
     * carries the name that tells the versions apart and the signature they are grouped under.
     *
     * <p>A table that has no other version is read as it is read without a dictionary.
     */
    public SummaryTableView read(IOpenLTable openLTable, @Nullable OverloadedMethodsDictionary overloads) {
        var builder = SummaryTableView.builder();
        initialize(builder, openLTable);
        initializeVersion(builder, openLTable.getSyntaxNode(), overloads);
        return builder.build();
    }

    private static Path workingFolder() {
        try {
            return new File("").getCanonicalFile().toPath();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to resolve module location", e);
        }
    }

    /**
     * Tells a folder from the base folder.
     *
     * <p>A folder that shares no root with the base, such as one on another drive on Windows, is returned as it is:
     * no path leads from one to the other.
     */
    static Path relativeTo(Path base, Path folder) {
        return Objects.equals(base.getRoot(), folder.getRoot()) ? base.relativize(folder) : folder;
    }

    @Override
    protected void initialize(SummaryTableView.Builder builder, IOpenLTable table) {
        super.initialize(builder, table);

        var url = table.getUriParser();
        var file = relativeTo(WORKING_FOLDER, Path.of(url.getWbPath())).resolve(url.getWbName()).toString();
        builder.file(file.replace("\\", "/"));
        builder.sheet(url.getWsName());
        builder.pos(url.getRange());

        var tsn = table.getSyntaxNode();
        var member = tsn.getMember();
        if (member instanceof AMethod) {
            initializeMethodSignature(builder, tsn.getHeader());
        } else if (!OpenLTableUtils.isFreeFormTable(table)) {
            // A free-form table is written with no kind word to read past: whatever its first cell says is its
            // name, and none of it is a line of its own.
            initializeHeaderSignature(builder, tsn.getHeader());
        }

        // Two properties are told outside the properties themselves, inherited values included. A table switched off
        // by `active` is written in the module but answers nothing, and the tree draws it apart. The category is
        // what the tree files the table under, as the Editor did.
        var properties = table.getProperties();
        if (properties != null) {
            if (Boolean.FALSE.equals(properties.getActive())) {
                builder.active(Boolean.FALSE);
            }
            builder.category(properties.getCategory());
        }

        if (OpenLTableUtils.isVocabularyTable(table)) {
            builder.tableType(VocabularyView.TABLE_TYPE);
        } else if (OpenLTableUtils.isSimpleSpreadsheet(table)) {
            builder.tableType(SimpleSpreadsheetView.TABLE_TYPE);
        } else if (OpenLTableUtils.isSimpleRules(table)) {
            builder.tableType(SimpleRulesView.TABLE_TYPE);
        } else if (OpenLTableUtils.isSmartRules(table)) {
            builder.tableType(SmartRulesView.TABLE_TYPE);
        } else if (OpenLTableUtils.isTestTable(table)) {
            builder.tableType(TestView.TABLE_TYPE);
        } else if (OpenLTableUtils.isDataTable(table)) {
            builder.tableType(DataView.TABLE_TYPE);
        } else if (OpenLTableUtils.isSimpleLookup(table)) {
            builder.tableType(LookupView.SIMPLE_TABLE_TYPE);
        } else if (OpenLTableUtils.isSmartLookup(table)) {
            builder.tableType(LookupView.SMART_TABLE_TYPE);
        } else {
            builder.tableType(OpenLTableUtils.getTableTypeItems().get(table.getType()));
        }
    }

    /**
     * Tells which version the table is, when the table has more than one: the signature the versions share and the
     * values of the dimension properties that tell them apart.
     *
     * <p>A unique table carries neither: nothing is told apart by its dimension properties.
     */
    private void initializeVersion(SummaryTableView.Builder builder,
                                   TableSyntaxNode tsn,
                                   @Nullable OverloadedMethodsDictionary overloads) {
        if (overloads == null || !(tsn.getMember() instanceof IOpenMethod method) || !overloads.contains(method)) {
            return;
        }
        var versions = overloads.getAllMethodOverloads(method);
        if (versions == null || versions.size() < 2) {
            return;
        }
        builder.overloadGroup(new MethodKey(method).toString());
        builder.dimensions(OpenLTableUtils.dimensionsOf(tsn.getTableProperties()));
    }

    /**
     * The line a table that is no method reads by: what its header says after the word naming its kind.
     *
     * <p>A datatype, a data table and a test table are written with a header of their own — {@code Datatype
     * Bank}, {@code Data Bank bankData}, {@code Test BankRating bankRatingTest} — and that is what tells one
     * of them from the next. The kind itself is left out, as it is for a method: it is reported beside the
     * table rather than inside the line.
     */
    private void initializeHeaderSignature(SummaryTableView.Builder builder, @Nullable HeaderSyntaxNode header) {
        if (header == null) {
            return;
        }
        var headerSource = header.getSourceString();
        // The word naming the kind is read the way a method header reads its own first word, and what follows
        // it is the line.
        var rest = headerSource.substring(ExecutableTableReader.readIdentifier(headerSource, 0).pos()).trim();
        if (!rest.isEmpty()) {
            builder.signature(rest);
        }
    }

    private void initializeMethodSignature(SummaryTableView.Builder builder, HeaderSyntaxNode header) {
        var headerSource = header.getSourceString();
        var pos = ExecutableTableReader.rollWhitespaces(headerSource, 0);
        var start = pos;
        pos = ExecutableTableReader.rollIdentifier(headerSource, pos);
        if (start < pos) {
            // it is probably table type
            builder.tableType(headerSource.substring(start, pos));
        }
        pos = ExecutableTableReader.rollWhitespaces(headerSource, pos);
        if (header.isCollect()) {
            // skip "Collect" keyword
            pos = ExecutableTableReader.rollIdentifier(headerSource, pos);
            pos = ExecutableTableReader.rollWhitespaces(headerSource, pos);
        }
        start = pos;
        pos = ExecutableTableReader.rollIdentifier(headerSource, pos);
        if (start < pos) {
            // it is probably table return type
            builder.returnType(headerSource.substring(start, pos));
        }
        pos = ExecutableTableReader.rollWhitespaces(headerSource, pos);
        builder.signature(headerSource.substring(pos));
    }
}
