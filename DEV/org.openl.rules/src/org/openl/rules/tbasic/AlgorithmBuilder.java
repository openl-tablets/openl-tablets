package org.openl.rules.tbasic;

import static org.openl.rules.tbasic.TableParserSpecificationBean.ValueNecessity.OPTIONAL;
import static org.openl.rules.tbasic.TableParserSpecificationBean.ValueNecessity.PROHIBITED;
import static org.openl.rules.tbasic.TableParserSpecificationBean.ValueNecessity.REQUIRED;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.openl.binding.IBindingContext;
import org.openl.domain.EnumDomain;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.lang.xls.types.CellMetaInfo;
import org.openl.rules.lang.xls.types.meta.AlgorithmMetaInfoReader;
import org.openl.rules.table.IGridTable;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.tbasic.TableParserSpecificationBean.ValueNecessity;
import org.openl.rules.tbasic.compile.AlgorithmCompiler;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;

@RequiredArgsConstructor
@Slf4j
public class AlgorithmBuilder {

    private static final String WHILE = "WHILE";
    private static final String FUNCTION = "FUNCTION";

    private static final String LABEL = "label";
    private static final String DESCRIPTION = "description";
    private static final String OPERATION1 = "operation";
    public static final String CONDITION = "condition";
    public static final String ACTION = "action";
    private static final String BEFORE = "before";
    private static final String AFTER = "after";

    private static TableParserSpecificationBean.TableParserSpecificationBeanBuilder spec(String keyword,
                                                                                    boolean multiline,
                                                                                    ValueNecessity condition,
                                                                                    ValueNecessity action,
                                                                                    ValueNecessity label,
                                                                                    ValueNecessity beforeAndAfter,
                                                                                    ValueNecessity topLevel) {
        return TableParserSpecificationBean.builder()
                .keyword(keyword)
                .multiline(multiline)
                .condition(condition)
                .action(action)
                .label(label)
                .beforeAndAfter(beforeAndAfter)
                .topLevel(topLevel);
    }

    private static final TableParserSpecificationBean[] algSpecifications = {
            spec("RETURN", false, OPTIONAL, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL).build(),
            spec("SET", false, PROHIBITED, REQUIRED, OPTIONAL, OPTIONAL, OPTIONAL).build(),
            spec("VAR", false, REQUIRED, REQUIRED, OPTIONAL, OPTIONAL, OPTIONAL).build(),
            spec("IF", false, REQUIRED, REQUIRED, OPTIONAL, OPTIONAL, OPTIONAL).build(),
            spec("IF", true, REQUIRED, PROHIBITED, OPTIONAL, OPTIONAL, OPTIONAL).build(),
            spec("ELSE", false, PROHIBITED, REQUIRED, OPTIONAL, PROHIBITED, OPTIONAL)
                    .predecessorOperations(new String[]{"IF"}).build(),
            spec("ELSE", true, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL)
                    .predecessorOperations(new String[]{"IF"}).build(),
            spec("END IF", false, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL)
                    .predecessorOperations(new String[]{"IF", "ELSE"}).build(),
            spec(WHILE, false, REQUIRED, REQUIRED, OPTIONAL, OPTIONAL, OPTIONAL).loopOperation(true).build(),
            spec(WHILE, true, REQUIRED, PROHIBITED, OPTIONAL, OPTIONAL, OPTIONAL).loopOperation(true).build(),
            spec("END WHILE", false, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL)
                    .predecessorOperations(new String[]{WHILE}).build(),
            spec("FOR EACH", true, REQUIRED, REQUIRED, OPTIONAL, OPTIONAL, OPTIONAL).loopOperation(true).build(),
            spec("END FOR EACH", false, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL)
                    .predecessorOperations(new String[]{"FOR EACH"}).build(),
            spec("SUB", false, PROHIBITED, REQUIRED, REQUIRED, PROHIBITED, REQUIRED).build(),
            spec("SUB", true, PROHIBITED, PROHIBITED, REQUIRED, PROHIBITED, REQUIRED).build(),
            spec("END SUB", false, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL)
                    .predecessorOperations(new String[]{"SUB"}).build(),
            spec(FUNCTION, false, PROHIBITED, REQUIRED, REQUIRED, PROHIBITED, REQUIRED).build(),
            spec(FUNCTION, true, PROHIBITED, PROHIBITED, REQUIRED, PROHIBITED, REQUIRED).build(),
            spec("END FUNCTION", false, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL)
                    .predecessorOperations(new String[]{FUNCTION}).build(),
            spec("GOTO", false, REQUIRED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL).build(),
            spec("BREAK", false, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL).build(),
            spec("CONTINUE", false, PROHIBITED, PROHIBITED, OPTIONAL, PROHIBITED, OPTIONAL).build()
    };

    // Section Description Operation Condition Action Before After
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class AlgorithmColumn {
        private final String id;
        private final int columnIndex;
    }

    private static final String OPERATION = "Operation";

    public static final CellMetaInfo CELL_META_INFO;

    static {
        try {
            var algorithmOperationsArray = Arrays.stream(algSpecifications)
                    .map(TableParserSpecificationBean::getKeyword)
                    .distinct()
                    .toArray(String[]::new);
            CELL_META_INFO = new CellMetaInfo(
                    new DomainOpenClass(OPERATION1,
                            JavaOpenClass.STRING,
                            new EnumDomain<>(algorithmOperationsArray),
                            null,
                            null),
                    false);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            throw new IllegalStateException(e);
        }
    }

    private final IBindingContext bindingContext;

    private final Algorithm algorithm;

    private final TableSyntaxNode tsn;

    private Map<String, AlgorithmColumn> columns;

    public void build(IBindingContext cxt, ILogicalTable tableBody) throws SyntaxNodeException {

        if (tableBody == null) {
            throw SyntaxNodeExceptionUtils.createError("Invalid table. Provide table body", null, tsn);
        }

        if (tableBody.getHeight() <= 2) {
            throw SyntaxNodeExceptionUtils.createError("Insufficient rows. Must be more than 2.", null, tsn);
        }

        prepareColumns(tableBody);

        // parse data, row=2..*
        var algorithmRows = buildRows(tableBody);

        var rowParser = new RowParser(algorithmRows, algSpecifications);

        List<AlgorithmTreeNode> parsedNodes = rowParser.parse();

        var compiler = new AlgorithmCompiler(bindingContext, algorithm.getHeader(), parsedNodes);
        compiler.compile(algorithm, cxt);
    }

    private List<AlgorithmRow> buildRows(ILogicalTable tableBody) throws SyntaxNodeException {
        var result = new ArrayList<AlgorithmRow>();

        var grid = tableBody.getRows(2)
                    .getSource();
        for (var r = 0; r < grid.getHeight(); r++) {

            var aRow = new AlgorithmRow();

            // set sequential number of the row in table
            aRow.setRowNumber(r + 1);

            // parse data row
            for (AlgorithmColumn column : columns.values()) {
                var c = column.columnIndex;

                setRowField(aRow, column.id, new GridCellSourceCodeModule(grid, c, r, bindingContext));
                if (OPERATION.equalsIgnoreCase(column.id)) {
                    readOperationCell(aRow, grid, c, r);
                }
            }

            result.add(aRow);
        }

        return result;
    }

    /**
     * Takes the level of the operation from the indent of its cell and gives the operation column to the meta info.
     */
    private void readOperationCell(AlgorithmRow aRow, IGridTable grid, int c, int r) {
        var cellStyle = grid.getCell(c, r).getStyle();
        int i = cellStyle == null ? 0 : cellStyle.getIndent();
        aRow.setOperationLevel(i);

        if (!bindingContext.isExecutionMode() && tsn
                .getMetaInfoReader() instanceof AlgorithmMetaInfoReader algorithmMetaInfoReader) {
            var operationColumn = grid.getCell(c, r).getAbsoluteColumn();
            algorithmMetaInfoReader.setOperationColumn(operationColumn);
        }
    }

    private void prepareColumns(ILogicalTable tableBody) throws SyntaxNodeException {
        columns = new HashMap<>();

        var ids = tableBody.getRow(0);

        // parse ids, row=0
        for (var c = 0; c < ids.getWidth(); c++) {
            String id = safeId(ids.getColumn(c)
                    .getSource()
                    .getCell(0, 0)
                    .getStringValue());
            if (id.isEmpty()) {
                // ignore column with NO ID
                continue;
            }

            if (columns.get(id) != null) {
                // duplicate ids
                throw SyntaxNodeExceptionUtils.createError("Duplicate column '" + id + "'.", null, tsn);
            }

            columns.put(id, new AlgorithmColumn(id, c));
        }
    }

    private static String safeId(String s) {
        var id = "";
        if (s != null) {
            id = s.trim()
                    .toLowerCase();
        }
        return id;
    }

    private void setRowField(AlgorithmRow row, String column, IOpenSourceCodeModule sv) throws SyntaxNodeException {
        if (LABEL.equalsIgnoreCase(column)) {
            row.setLabel(sv);
        } else if (DESCRIPTION.equalsIgnoreCase(column)) {
            row.setDescription(sv);
        } else if (OPERATION1.equalsIgnoreCase(column)) {
            row.setOperation(sv);
        } else if (CONDITION.equalsIgnoreCase(column)) {
            row.setCondition(sv);
        } else if (ACTION.equalsIgnoreCase(column)) {
            row.setAction(sv);
        } else if (BEFORE.equalsIgnoreCase(column)) {
            row.setBefore(sv);
        } else if (AFTER.equalsIgnoreCase(column)) {
            row.setAfter(sv);
        } else {
            throw SyntaxNodeExceptionUtils.createError("Invalid column id '" + column + "'.", null, tsn);
        }
    }
}
