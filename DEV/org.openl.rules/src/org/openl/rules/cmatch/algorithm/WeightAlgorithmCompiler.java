package org.openl.rules.cmatch.algorithm;

import java.util.List;

import org.openl.binding.IBindingContext;
import org.openl.rules.cmatch.ColumnMatch;
import org.openl.rules.cmatch.MatchNode;
import org.openl.rules.cmatch.TableRow;
import org.openl.rules.cmatch.matcher.IMatcher;
import org.openl.rules.cmatch.matcher.MatcherFactory;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.types.java.JavaOpenClass;

public class WeightAlgorithmCompiler extends WeightedAlgorithmCompiler {
    public static final String ROW_TOTAL_SCORE = "Total Score";

    public static final int ROW_TOTAL_SCORE_IDX = 1;
    public static final int ROW_SCORE_IDX = 2;

    private static final WeightAlgorithmExecutor WEIGHT_EXECUTOR = new WeightAlgorithmExecutor();

    @Override
    protected void assignExecutor(ColumnMatch columnMatch) {
        columnMatch.setAlgorithmExecutor(WEIGHT_EXECUTOR);
    }

    @Override
    protected void checkSpecialRows(ColumnMatch columnMatch) throws SyntaxNodeException {
        super.checkSpecialRows(columnMatch);

        List<TableRow> rows = columnMatch.getRows();
        checkRowName(rows.get(ROW_TOTAL_SCORE_IDX), ROW_TOTAL_SCORE);
        checkRowName(rows.get(ROW_SCORE_IDX), ROW_SCORE);
    }

    @Override
    public int getSpecialRowCount() {
        return 3; // return values, total score, score
    }

    @Override
    protected void parseSpecialRows(IBindingContext bindingContext,
                                    ColumnMatch columnMatch) throws SyntaxNodeException {
        super.parseSpecialRows(bindingContext, columnMatch);

        var retValuesCount = columnMatch.getReturnValues().length;

        // total score
        var totalScore = new MatchNode(ROW_TOTAL_SCORE_IDX);
        var totalScoreRow = columnMatch.getRows().get(ROW_TOTAL_SCORE_IDX);

        var operationSV = totalScoreRow.get(OPERATION)[0];
        IMatcher totalScoreMatcher = MatcherFactory.getMatcher(operationSV.getString(),
                JavaOpenClass.getOpenClass(Integer.class));
        if (totalScoreMatcher == null) {
            var msg = "Column " + OPERATION + " of special row " + ROW_TOTAL_SCORE + " must be defined.";
            throw SyntaxNodeExceptionUtils.createError(msg, operationSV.getSource());
        }
        totalScore.setMatcher(totalScoreMatcher);

        parseCheckValues(bindingContext, columnMatch, totalScoreRow, totalScore, retValuesCount);
        columnMatch.setTotalScore(totalScore);

        var objScores = parseScores(bindingContext, columnMatch, ROW_SCORE_IDX);
        int[] scores = new int[retValuesCount];
        for (var i = 0; i < retValuesCount; i++) {
            scores[i] = (Integer) objScores[i];
        }
        columnMatch.setColumnScores(scores);
    }
}
