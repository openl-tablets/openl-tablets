package org.openl.rules.cmatch.algorithm;

import java.util.List;

import org.openl.binding.IBindingContext;
import org.openl.rules.cmatch.ColumnMatch;
import org.openl.rules.cmatch.TableRow;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;

public class ScoreAlgorithmCompiler extends WeightedAlgorithmCompiler {
    public static final int ROW_SCORE_IDX = 0;

    private static final ScoreAlgorithmExecutor SCORE_EXECUTOR = new ScoreAlgorithmExecutor();

    @Override
    protected void assignExecutor(ColumnMatch columnMatch) {
        columnMatch.setAlgorithmExecutor(SCORE_EXECUTOR);
    }

    @Override
    protected void checkSpecialRows(ColumnMatch columnMatch) throws SyntaxNodeException {
        List<TableRow> rows = columnMatch.getRows();
        checkRowName(rows.get(ROW_SCORE_IDX), ROW_SCORE);
    }

    @Override
    public int getSpecialRowCount() {
        return 1; // score
    }

    @Override
    protected void parseSpecialRows(IBindingContext bindingContext,
                                    ColumnMatch columnMatch) throws SyntaxNodeException {
        var retType = columnMatch.getHeader().getType();
        Class<?> retClass = retType.getInstanceClass();
        if (int.class != retClass && Integer.class != retClass) {
            var msg = "Score algorithm supports int or Integer return type only.";
            var uri = columnMatch.getSourceUrl();
            throw SyntaxNodeExceptionUtils.createError(msg, new StringSourceCodeModule(null, uri));
        }

        var objScores = parseScores(bindingContext, columnMatch, ROW_SCORE_IDX);
        int[] scores = new int[objScores.length];
        for (var i = 0; i < objScores.length; i++) {
            scores[i] = (Integer) objScores[i];
        }
        columnMatch.setReturnValues(objScores);
        columnMatch.setColumnScores(scores);
    }
}
