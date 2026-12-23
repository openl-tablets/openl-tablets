package org.openl.rules.tbasic.compile;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import org.openl.rules.tbasic.AlgorithmRow;
import org.openl.rules.tbasic.AlgorithmTreeNode;
import org.openl.source.ITextSourceCodeModule;

/**
 * @author User
 */
@RequiredArgsConstructor
public class AlgorithmOperationSource {
    private final AlgorithmTreeNode sourceNode;
    @Getter
    private final String operationFieldName;

    public ITextSourceCodeModule getSourceModule() {
        return sourceNode.getAlgorithmRow().getOperation();
    }

    public String getSourceUri() {
        return sourceNode.getAlgorithmRow().getOperation().getUri();
    }

    public AlgorithmRow getAlgorithmRow() {
        return sourceNode.getAlgorithmRow();
    }
}
