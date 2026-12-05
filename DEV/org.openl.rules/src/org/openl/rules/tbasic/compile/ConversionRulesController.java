package org.openl.rules.tbasic.compile;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.NoSuchElementException;

import org.openl.binding.IBindingContext;
import org.openl.binding.impl.BindHelper;
import org.openl.rules.tbasic.AlgorithmTreeNode;

public final class ConversionRulesController {

    private static final String PERFORM = "Perform";
    private static final String EXECUTION = "execution";
    private static final String CALCULATE = "Calculate";
    private static final String IF_CONDITION = "IF.condition";
    private static final String CONDITION_CALCULATION = "condition calculation";
    private static final String CONDITIONAL_GOTO = "ConditionalGoto";
    private static final String LABEL_END = "gen_label_end";
    private static final String FALSE_VALUE = "FALSE";
    private static final String COMPILE = "!Compile";
    private static final String IF_ELSE = "IFELSE";
    private static final String LABEL_ELSE = "gen_label_else";
    private static final String WHILE = "WHILE";
    private static final String LABEL_BEGIN_LOOP = "gen_label_begin_loop";
    private static final String LABEL_END_LOOP = "gen_label_end_loop";
    private static final String FOR_EACH = "FOR EACH";
    private static final String FOR_EACH_CONDITION = "FOR EACH.condition";
    private static final String FUNCTION = "FUNCTION";

    private ConversionRulesController() {
        // Utility class
    }

    private static final ConversionRuleBean[] convertionRules = {
            ConversionRuleBean.builder()
                    .operation("SET")
                    .step(PERFORM, "SET.action", null, null, EXECUTION)
                    .build(),
            ConversionRuleBean.builder()
                    .operation("VAR")
                    .step("!Declare", "VAR.condition", "VAR.action", null, null)
                    .step(CALCULATE, "VAR.action", null, null, "initial value")
                    .step("AssignValue", "VAR.condition", null, null, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation("IF")
                    .step(CALCULATE, IF_CONDITION, null, null, CONDITION_CALCULATION)
                    .step(CONDITIONAL_GOTO, LABEL_END, FALSE_VALUE, null, null)
                    .step(PERFORM, "IF.action", null, null, EXECUTION)
                    .step("Nop", null, null, LABEL_END, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation("IF")
                    .multiLine(true)
                    .step(CALCULATE, IF_CONDITION, null, null, CONDITION_CALCULATION)
                    .step(CONDITIONAL_GOTO, LABEL_END, FALSE_VALUE, null, null)
                    .step(COMPILE, "IF.children", null, null, null)
                    .step("Nop", null, null, LABEL_END, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation(IF_ELSE)
                    .step(CALCULATE, IF_CONDITION, null, null, CONDITION_CALCULATION)
                    .step(CONDITIONAL_GOTO, LABEL_ELSE, FALSE_VALUE, null, null)
                    .step(PERFORM, "IF.action", null, null, EXECUTION)
                    .step("Goto", LABEL_END, null, null, null)
                    .step(PERFORM, "ELSE.action", null, LABEL_ELSE, EXECUTION)
                    .step("Nop", null, null, LABEL_END, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation(IF_ELSE)
                    .multiLine(true)
                    .step(CALCULATE, IF_CONDITION, null, null, CONDITION_CALCULATION)
                    .step(CONDITIONAL_GOTO, LABEL_ELSE, FALSE_VALUE, null, null)
                    .step(COMPILE, "IF.children", null, null, null)
                    .step("Goto", LABEL_END, null, null, null)
                    .step(COMPILE, "ELSE.children", null, LABEL_ELSE, null)
                    .step("Nop", null, null, LABEL_END, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation(WHILE)
                    .step(CALCULATE, "WHILE.condition", null, LABEL_BEGIN_LOOP, CONDITION_CALCULATION)
                    .step(CONDITIONAL_GOTO, LABEL_END_LOOP, FALSE_VALUE, null, null)
                    .step(PERFORM, "WHILE.action", null, null, EXECUTION)
                    .step("Goto", LABEL_BEGIN_LOOP, null, null, null)
                    .step("Nop", null, null, LABEL_END_LOOP, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation(WHILE)
                    .multiLine(true)
                    .step(CALCULATE, "WHILE.condition", null, LABEL_BEGIN_LOOP, CONDITION_CALCULATION)
                    .step(CONDITIONAL_GOTO, LABEL_END_LOOP, FALSE_VALUE, null, null)
                    .step(COMPILE, "WHILE.children", null, null, null)
                    .step("Goto", LABEL_BEGIN_LOOP, null, null, null)
                    .step("Nop", null, null, LABEL_END_LOOP, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation(FOR_EACH)
                    .multiLine(true)
                    .step(CALCULATE, "FOR EACH.action", null, null, null)
                    .step("DeclareIterator", "declare iterator", FOR_EACH_CONDITION, null, null)
                    .step("!DeclareArrayElement", FOR_EACH_CONDITION, "FOR EACH.action", null, null)
                    .step("IteratorHasNext", FOR_EACH_CONDITION, null, LABEL_BEGIN_LOOP, null)
                    .step(CONDITIONAL_GOTO, LABEL_END_LOOP, FALSE_VALUE, null, null)
                    .step("IteratorNext", FOR_EACH_CONDITION, null, null, null)
                    .step("AssignVariable", "gen_localVariable", FOR_EACH_CONDITION, null, "next")
                    .step(COMPILE, "FOR EACH.children", null, null, null)
                    .step("Goto", LABEL_BEGIN_LOOP, null, null, null)
                    .step("Nop", null, null, LABEL_END_LOOP, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation("GOTO")
                    .step("!CheckLabel", "GOTO.condition", null, null, null)
                    .step("Goto", "GOTO.condition", null, null, "label")
                    .build(),
            ConversionRuleBean.builder()
                    .operation("BREAK")
                    .step("Goto", LABEL_END_LOOP, null, null, "")
                    .build(),
            ConversionRuleBean.builder()
                    .operation("CONTINUE")
                    .step("Goto", LABEL_BEGIN_LOOP, null, null, "")
                    .build(),
            ConversionRuleBean.builder()
                    .operation("RETURN")
                    .step("Return", "RETURN.condition", null, null, "result")
                    .build(),
            ConversionRuleBean.builder()
                    .operation("SUB")
                    .step("!Subroutine", null, null, null, null)
                    .step(PERFORM, "SUB.action", null, null, EXECUTION)
                    .build(),
            ConversionRuleBean.builder()
                    .operation("SUB")
                    .multiLine(true)
                    .step("!Subroutine", null, null, null, null)
                    .step(COMPILE, "SUB.children", null, null, null)
                    .build(),
            ConversionRuleBean.builder()
                    .operation(FUNCTION)
                    .step("!Function", "FUNCTION.action", null, null, null)
                    .step("Return", "FUNCTION.action", null, null, EXECUTION)
                    .build(),
            ConversionRuleBean.builder()
                    .operation(FUNCTION)
                    .multiLine(true)
                    .step("!Function", "FUNCTION.children:first:RETURN.condition", null, null, null)
                    .step(COMPILE, "FUNCTION.children", null, null, null)
                    .build()
    };

    public static ConversionRuleBean getConvertionRule(List<AlgorithmTreeNode> nodesToCompile,
                                                       IBindingContext bindingContext) {
        if (nodesToCompile.isEmpty()) {
            throw new NoSuchElementException("nodesToCompile cannot be empty");
        }

        var groupedOperationNames = LinkedHashSet.<String>newLinkedHashSet(nodesToCompile.size());

        for (AlgorithmTreeNode node : nodesToCompile) {
            groupedOperationNames.add(node.getSpecificationKeyword());
        }

        // Resolve the name of the group defined in the Algorithm Specification
        //
        var operationGroupName = whatIsOperationsGroupName(groupedOperationNames);

        // we assume that all the operations are either all multiline or not
        var theFirstNode = nodesToCompile.getFirst();
        var specification = theFirstNode.getSpecification();
        var isMultilineOperation = specification.isMultiline();

        for (ConversionRuleBean conversionRule : convertionRules) {
            if (conversionRule.getOperation()
                    .equals(operationGroupName) && conversionRule.isMultiLine() == isMultilineOperation) {
                return conversionRule;
            }
        }

        // No conversion rule found.
        var errorMessage = "The operations sequence is wrong: %2$s. Operations %1$s must precede the %2$s".formatted(
                specification.getPredecessorOperations(),
                groupedOperationNames);
        var errorSource = theFirstNode.getAlgorithmRow()
                .getOperation();
        BindHelper.processError(errorMessage, errorSource, bindingContext);
        return null;
    }

    private static String whatIsOperationsGroupName(LinkedHashSet<String> groupedOperationNames) {
        return switch (groupedOperationNames) {
            case LinkedHashSet<String> s when s.containsAll(List.of("IF", "ELSE")) -> IF_ELSE;
            case LinkedHashSet<String> s when s.containsAll(List.of("IF", "END IF")) -> "IF";
            case LinkedHashSet<String> s when s.containsAll(List.of(WHILE, "END WHILE")) -> WHILE;
            case LinkedHashSet<String> s when s.containsAll(List.of(FOR_EACH, "END FOR EACH")) -> FOR_EACH;
            case LinkedHashSet<String> s when s.containsAll(List.of("SUB", "END SUB")) -> "SUB";
            case LinkedHashSet<String> s when s.containsAll(List.of(FUNCTION, "END FUNCTION")) -> FUNCTION;
            default -> groupedOperationNames.getFirst();
        };
    }

}
