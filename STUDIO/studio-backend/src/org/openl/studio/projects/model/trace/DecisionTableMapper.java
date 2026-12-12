package org.openl.studio.projects.model.trace;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.jspecify.annotations.Nullable;

import org.openl.rules.dt.ActionInvoker;
import org.openl.rules.dt.IBaseCondition;
import org.openl.rules.dt.IDecisionTable;
import org.openl.studio.projects.service.trace.ConditionCheck;
import org.openl.studio.projects.service.trace.DebugFrame;

/**
 * Maps a decision table of the debugger's stack to view models: its rules as steps and the explanation of the
 * rules that fired.
 */
final class DecisionTableMapper {

    private DecisionTableMapper() {
    }

    /**
     * Every rule of a decision table as a step. The rule whose action is running is the current one — and the
     * called sub-table nests under it. A rule that fired and whose action has returned, such as the rules of a
     * lookup that answered, is executed. The rest are still pending and can be armed for a run-to.
     */
    static List<StepValueView> ruleOutline(IDecisionTable decisionTable, int[] firedRuleIndices,
                                           int[] runningRuleIndices) {
        var fired = namesOf(decisionTable, firedRuleIndices);
        var running = namesOf(decisionTable, runningRuleIndices);
        return ruleNames(decisionTable).stream()
                .map(name -> StepValueView.builder()
                        .ref(name)
                        .label(name)
                        .status(statusOf(name, fired, running))
                        .build())
                .toList();
    }

    private static StepStatus statusOf(String name, Set<String> fired, Set<String> running) {
        if (running.contains(name)) {
            return StepStatus.CURRENT;
        }
        return fired.contains(name) ? StepStatus.EXECUTED : StepStatus.PENDING;
    }

    private static Set<String> namesOf(IDecisionTable decisionTable, int[] ruleIndices) {
        return Arrays.stream(ruleIndices).mapToObj(decisionTable::getRuleName).collect(Collectors.toSet());
    }

    /** Every distinct rule name of a decision-table frame, so any rule can be armed; {@code null} otherwise. */
    static @Nullable List<String> ruleNamesFor(DebugFrame frame) {
        return frame.getSource() instanceof IDecisionTable decisionTable ? ruleNames(decisionTable) : null;
    }

    /** Every distinct rule name of a decision table, in rule order. */
    static List<String> ruleNames(IDecisionTable decisionTable) {
        return IntStream.range(0, decisionTable.getNumberOfRules())
                .mapToObj(decisionTable::getRuleName)
                .distinct()
                .toList();
    }

    /** Decision-table outcome explanation, or {@code null} for non-decision-table frames. */
    static @Nullable DecisionView decisionFor(DebugFrame frame) {
        if (!(frame.getSource() instanceof IDecisionTable decisionTable)) {
            return null;
        }
        return buildDecision(decisionTable, frame.getConditionChecks(), allFiredRuleIndices(frame));
    }

    /**
     * The rules fired so far in a frame: those whose action has returned and the one whose action is running.
     * A frame that has returned keeps its fired rules, so its decision still names them.
     */
    static int[] allFiredRuleIndices(DebugFrame frame) {
        return IntStream.concat(frame.getFiredRules().stream().mapToInt(Integer::intValue),
                Arrays.stream(runningRuleIndices(frame))).distinct().toArray();
    }

    /** The rules whose action is running in a frame. */
    static int[] runningRuleIndices(DebugFrame frame) {
        return frame.getCurrentStep() instanceof ActionInvoker invoker ? invoker.getRules() : new int[0];
    }

    /**
     * Build the plain-language decision outcome from the rules that fired and the conditions evaluated.
     * Mirrors the green/red table highlight: one entry per condition cell that was checked, so the
     * explanation never claims more than the engine actually evaluated.
     */
    static @Nullable DecisionView buildDecision(IDecisionTable decisionTable, List<ConditionCheck> checks,
                                                int[] firedRules) {
        if (checks.isEmpty() && firedRules.length == 0) {
            return null;
        }
        List<String> fired = Arrays.stream(firedRules).mapToObj(decisionTable::getRuleName).toList();
        var conditions = new ArrayList<DecisionConditionView>();
        for (ConditionCheck check : checks) {
            if (!(check.condition() instanceof IBaseCondition condition)) {
                continue;
            }
            var name = condition.getName();
            for (int rule : check.rules()) {
                conditions.add(new DecisionConditionView(name, decisionTable.getRuleName(rule), check.successful()));
            }
        }
        return new DecisionView(fired, conditions);
    }
}
