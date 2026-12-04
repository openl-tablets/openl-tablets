package org.openl.rules.tbasic.compile;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.openl.binding.IBindingContext;
import org.openl.binding.impl.BindHelper;
import org.openl.rules.tbasic.AlgorithmRow;
import org.openl.rules.tbasic.AlgorithmTreeNode;
import org.openl.rules.tbasic.TBasicSpecificationKey;
import org.openl.source.IOpenSourceCodeModule;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.types.java.JavaOpenClass;

public final class AlgorithmCompilerTool {

    public static final String FIELD_SEPARATOR = ".";

    private AlgorithmCompilerTool() {
    }

    private static String extractFieldName(String instruction) {
        // Get the first token after ".", it will be the field name
        return instruction.split(Pattern.quote(FIELD_SEPARATOR))[1];
    }

    private static String extractOperationName(String instruction) {
        // Get the first token before ".", it will be the name of operation
        return instruction.split(Pattern.quote(FIELD_SEPARATOR))[0];
    }

    /**
     * @param candidateNodes
     * @param instruction
     * @return The {@link org.openl.rules.tbasic.AlgorithmTreeNode} that suits the given instruction name
     * @throws SyntaxNodeException
     */
    public static AlgorithmTreeNode extractOperationNode(List<AlgorithmTreeNode> candidateNodes,
                                                         String instruction,
                                                         IBindingContext bindingContext) {
        AlgorithmTreeNode operationNode = null;

        // Get the name of the operation: e.g. VAR, IF, WHILE, etc
        //
        String operationName = extractOperationName(instruction);

        for (AlgorithmTreeNode node : candidateNodes) {
            if (isOperationNode(operationName, node)) {
                operationNode = node;
            }
        }

        if (operationNode == null) {
            var errorSource = candidateNodes.getFirst()
                    .getAlgorithmRow()
                    .getOperation();
            BindHelper.processError("Compilation failure. Cannot find %s in operations sequence %s"
                    .formatted(operationName, candidateNodes),
                    errorSource,
                    bindingContext);
        }
        return operationNode;
    }

    private static boolean isOperationNode(String operationName, AlgorithmTreeNode node) {
        return operationName.equalsIgnoreCase(node.getAlgorithmRow().getOperation().getCode());
    }

    public static Map<String, AlgorithmTreeNode> getAllDeclaredLables(List<AlgorithmTreeNode> nodesToSearch) {
        var labels = new HashMap<String, AlgorithmTreeNode>();
        for (AlgorithmTreeNode node : nodesToSearch) {
            for (IOpenSourceCodeModule labelOfNode : node.getLabels()) {
                labels.put(labelOfNode.getCode(), node);
            }
            labels.putAll(getAllDeclaredLables(node.getChildren()));
        }
        return labels;
    }

    /**
     * @param candidateNodes
     * @param instruction
     * @return
     * @throws SyntaxNodeException
     */
    public static IOpenSourceCodeModule getCellContent(List<AlgorithmTreeNode> candidateNodes,
                                                       String instruction,
                                                       IBindingContext bindingContext) {
        // Field of the AlgorithmRow.class, that also is the column in the TBasic table
        //
        String fieldName = extractFieldName(instruction);

        var codeField = JavaOpenClass.getOpenClass(AlgorithmRow.class).getField(fieldName);

        if (codeField == null) {
            var errorSource = candidateNodes.getFirst()
                    .getAlgorithmRow()
                    .getOperation();
            BindHelper.processError("Compilation failure. Cannot find '%s' field".formatted(fieldName),
                    errorSource,
                    bindingContext);
            return new StringSourceCodeModule("", null);
        }

        // Get the operation node from the candidate nodes, that suits to the given instruction
        //
        AlgorithmTreeNode executionNode = extractOperationNode(candidateNodes, instruction, bindingContext);

        return (IOpenSourceCodeModule) codeField.get(executionNode.getAlgorithmRow(), null);
    }

    /**
     * @param nodes
     * @return
     */
    public static AlgorithmTreeNode getLastExecutableOperation(List<AlgorithmTreeNode> nodes) {
        var lastOperation = nodes.getLast();
        var keyword = lastOperation.getSpecificationKeyword();
        if (keyword != null && keyword.startsWith(TBasicSpecificationKey.END.toString())) {
            lastOperation = getLastExecutableOperation(nodes.subList(0, nodes.size() - 1));
        } else if (!lastOperation.getChildren().isEmpty()) {
            lastOperation = getLastExecutableOperation(lastOperation.getChildren());
        }
        return lastOperation;
    }

    /**
     * @param nodesToProcess
     * @param firstNodeIndex
     * @return
     */
    public static int getLinkedNodesGroupSize(List<AlgorithmTreeNode> nodesToProcess, int firstNodeIndex) {
        var linkedNodesGroupSize = 1; // just one operation by default

        var currentNodeToProcess = nodesToProcess.get(firstNodeIndex);
        var currentNodeKeyword = currentNodeToProcess.getSpecificationKeyword();

        String[] operationNamesToGroup = whatOperationsToGroup(currentNodeKeyword);

        if (operationNamesToGroup != null) {
            var operationsToGroupWithCurrent = Arrays.asList(operationNamesToGroup);

            for (; linkedNodesGroupSize < nodesToProcess.size() - firstNodeIndex; linkedNodesGroupSize++) {
                var groupCandidateNode = nodesToProcess.get(firstNodeIndex + linkedNodesGroupSize);
                if (!operationsToGroupWithCurrent.contains(groupCandidateNode.getSpecificationKeyword())) {
                    break;
                }
            }
        }

        return linkedNodesGroupSize;
    }

    /**
     * @param candidateNodes
     * @return
     */
    public static List<AlgorithmTreeNode> getNestedInstructionsBlock(List<AlgorithmTreeNode> candidateNodes,
                                                                     String instruction,
                                                                     IBindingContext bindingContext) {

        AlgorithmTreeNode executionNode = extractOperationNode(candidateNodes, instruction, bindingContext);

        return executionNode.getChildren();
    }

    /**
     * @param nodesToCompile
     * @param instruction
     * @return
     */
    public static AlgorithmOperationSource getOperationSource(List<AlgorithmTreeNode> nodesToCompile,
                                                              String instruction,
                                                              IBindingContext bindingContext) {

        AlgorithmTreeNode sourceNode;
        String operationValueName = null;

        // An operation points to the cell of the field it evaluates, or to its whole row.
        if (isOperationFieldInstruction(instruction)) {
            sourceNode = extractOperationNode(nodesToCompile, instruction, bindingContext);
            operationValueName = extractFieldName(instruction);
        } else {
            sourceNode = nodesToCompile.getFirst();
        }

        return new AlgorithmOperationSource(sourceNode, operationValueName);
    }

    /**
     * @param instruction
     * @return
     */
    public static boolean isOperationFieldInstruction(String instruction) {
        var isInstruction = false;

        if (instruction != null) {
            isInstruction = instruction.split(Pattern.quote(FIELD_SEPARATOR)).length == 2;
        }

        return isInstruction;
    }

    public static String[] whatOperationsToGroup(String keyword) {
        return switch (keyword) {
            case "IF" -> new String[]{"ELSE", "END IF"};
            case "WHILE" -> new String[]{"END WHILE"};
            case "FOR EACH" -> new String[]{"END FOR EACH"};
            case "SUB" -> new String[]{"END SUB"};
            case "FUNCTION" -> new String[]{"END FUNCTION"};
            case null, default -> null;
        };
    }
}
