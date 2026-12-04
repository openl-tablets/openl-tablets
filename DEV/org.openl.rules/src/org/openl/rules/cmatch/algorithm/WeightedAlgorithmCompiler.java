package org.openl.rules.cmatch.algorithm;

import java.util.LinkedList;
import java.util.List;

import org.openl.binding.IBindingContext;
import org.openl.rules.binding.RuleRowHelper;
import org.openl.rules.cmatch.ColumnMatch;
import org.openl.rules.cmatch.MatchNode;
import org.openl.rules.cmatch.TableRow;
import org.openl.rules.constants.ConstantOpenField;
import org.openl.rules.convertor.IString2DataConvertor;
import org.openl.rules.convertor.String2DataConvertorFactory;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.types.java.JavaOpenClass;

/**
 * Compiles a table whose rows have a weight and whose columns have a score.
 */
abstract class WeightedAlgorithmCompiler extends MatchAlgorithmCompiler {
    public static final String WEIGHT = "weight";

    public static final String ROW_SCORE = "Score";

    private static final List<ColumnDefinition> WEIGHT_COLUMN_DEFINITION = new LinkedList<>();

    static {
        WEIGHT_COLUMN_DEFINITION.addAll(MATCH_COLUMN_DEFINITION);
        WEIGHT_COLUMN_DEFINITION.add(new ColumnDefinition(WEIGHT, false));
    }

    @Override
    protected MatchNode buildTree(List<TableRow> rows, MatchNode[] nodes) throws SyntaxNodeException {
        var rootNode = new MatchNode(-1);

        for (var i = getSpecialRowCount(); i < rows.size(); i++) {
            var node = nodes[i];
            var row = rows.get(i);
            var nameSV = row.get(NAMES)[0];
            var indent = nameSV.getIndent();

            if (indent == 0) {
                rootNode.add(node);
            } else {
                var msg = "Sub node are prohibited here.";
                throw SyntaxNodeExceptionUtils.createError(msg, nameSV.getSource());
            }
        }

        return rootNode;
    }

    @Override
    protected List<ColumnDefinition> getColumnDefinition() {
        return WEIGHT_COLUMN_DEFINITION;
    }

    /**
     * Reads the scores of the columns from the row of the scores.
     */
    protected Object[] parseScores(IBindingContext bindingContext,
                                   ColumnMatch columnMatch,
                                   int scoreRowIndex) throws SyntaxNodeException {
        var scoreRow = columnMatch.getRows().get(scoreRowIndex);
        var operationSV = scoreRow.get(OPERATION)[0];
        if (!"".equals(operationSV.getString())) {
            var msg = "Column " + OPERATION + " of special row " + ROW_SCORE + " must be empty.";
            throw SyntaxNodeExceptionUtils.createError(msg, operationSV.getSource());
        }
        return parseValues(bindingContext, columnMatch, scoreRow, JavaOpenClass.getOpenClass(Integer.class));
    }

    @Override
    protected MatchNode[] prepareNodes(IBindingContext bindingContext,
                                       ColumnMatch columnMatch,
                                       ArgumentsHelper argumentsHelper,
                                       int retValuesCount) throws SyntaxNodeException {
        var nodes = super.prepareNodes(bindingContext, columnMatch, argumentsHelper, retValuesCount);

        List<TableRow> rows = columnMatch.getRows();

        // parse weight(s) of each row
        for (var i = getSpecialRowCount(); i < rows.size(); i++) {
            var row = rows.get(i);
            var weightSV = row.get(WEIGHT)[0];

            ConstantOpenField constantOpenField = RuleRowHelper.findConstantField(bindingContext, weightSV.getString());
            Integer rowWeight;
            if (constantOpenField != null && constantOpenField.getValue() != null) {
                setMetaInfoForConstant(bindingContext, columnMatch, weightSV, constantOpenField);
                rowWeight = (Integer) RuleRowHelper.castConstantToExpectedType(bindingContext,
                        constantOpenField,
                        JavaOpenClass.getOpenClass(Integer.class));
            } else {
                IString2DataConvertor convertor = String2DataConvertorFactory.getConvertor(Integer.class);
                rowWeight = (Integer) convertor.parse(weightSV.getString(), null);
            }
            nodes[i].setWeight(rowWeight);
        }

        return nodes;
    }

    /**
     * Overrides to do nothing.
     *
     * @see #buildTree
     */
    @Override
    protected void validateTree(MatchNode rootNode, List<TableRow> rows, MatchNode[] nodes) {
        // DO NOTHING!!!
    }
}
