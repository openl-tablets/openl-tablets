package org.openl.rules.tbasic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.openl.rules.tbasic.TableParserSpecificationBean.ValueNecessity.OPTIONAL;
import static org.openl.rules.tbasic.TableParserSpecificationBean.ValueNecessity.PROHIBITED;
import static org.openl.rules.tbasic.TableParserSpecificationBean.ValueNecessity.REQUIRED;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.exception.OpenlNotCheckedException;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.exception.SyntaxNodeException;

class RowParserTest {

    private static final TableParserSpecificationBean[] SPECIFICATIONS = {
            TableParserSpecificationBean.builder()
                    .keyword("SET")
                    .condition(PROHIBITED)
                    .action(REQUIRED)
                    .label(OPTIONAL)
                    .beforeAndAfter(PROHIBITED)
                    .topLevel(OPTIONAL)
                    .build(),
            TableParserSpecificationBean.builder()
                    .keyword("GOTO")
                    .condition(PROHIBITED)
                    .action(PROHIBITED)
                    .label(REQUIRED)
                    .beforeAndAfter(PROHIBITED)
                    .topLevel(OPTIONAL)
                    .build(),
            TableParserSpecificationBean.builder()
                    .keyword("IF")
                    .multiline(true)
                    .condition(OPTIONAL)
                    .action(PROHIBITED)
                    .label(OPTIONAL)
                    .beforeAndAfter(PROHIBITED)
                    .topLevel(OPTIONAL)
                    .build()};

    @Test
    void skipsCommentedRows() throws SyntaxNodeException {
        var nodes = parse(row("// a comment", 0, "x"), row("SET", 0, "x = 1"));

        assertEquals(1, nodes.size());
        assertEquals("SET", nodes.getFirst().getAlgorithmRow().getOperation().getCode());
    }

    @Test
    void aRowWithoutOperationIsRejected() {
        var row = new AlgorithmRow();
        row.setDescription(new StringSourceCodeModule("first step", null));

        var e = assertThrows(OpenlNotCheckedException.class, () -> parse(row));
        assertEquals("There is no operations in row 'first step'", e.getMessage());
    }

    @Test
    void aMissingColumnPointsToTheOperation() {
        var row = row("SET", 0, "");
        row.setAction(new StringSourceCodeModule("", null));

        var e = assertThrows(SyntaxNodeException.class, () -> parse(row));
        assertEquals("Action is required for operation SET.", e.getMessage());
    }

    @Test
    void aLabelIsRequiredWhereTheOperationNeedsIt() {
        var e = assertThrows(SyntaxNodeException.class, () -> parse(row("GOTO", 0, "")));
        assertEquals("Label is obligatory for this operation.", e.getMessage());
    }

    @Test
    void anOperationCannotSkipALevel() {
        var e = assertThrows(SyntaxNodeException.class, () -> parse(row("IF", 0, ""), row("SET", 2, "y = 1")));
        assertEquals("Incorrect operation indention! Expected 1.", e.getMessage());
    }

    @Test
    void aNestedOperationNeedsAParent() {
        var e = assertThrows(SyntaxNodeException.class, () -> parse(row("SET", 1, "x = 1")));
        assertEquals("Incorrect operation indention! Could not find parent operation with 0 indention.",
                e.getMessage());
    }

    private static AlgorithmRow row(String operation, int level, String action) {
        var row = new AlgorithmRow();
        row.setOperation(new StringSourceCodeModule(operation, "operation"));
        row.setAction(new StringSourceCodeModule(action, "action"));
        row.setOperationLevel(level);
        return row;
    }

    private static List<AlgorithmTreeNode> parse(AlgorithmRow... rows) throws SyntaxNodeException {
        return new RowParser(List.of(rows), SPECIFICATIONS).parse();
    }
}
