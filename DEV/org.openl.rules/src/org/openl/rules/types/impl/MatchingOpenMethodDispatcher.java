package org.openl.rules.types.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.Setter;

import org.openl.exception.OpenLRuntimeException;
import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.rules.validation.properties.dimentional.TableSyntaxNodeDispatcherBuilder;
import org.openl.runtime.IRuntimeContext;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenMethod;

/**
 * Represents group of methods(rules) overloaded by dimension properties.
 */
// Kept as an open refactoring task: it needs a design change beyond this cleanup.
@SuppressWarnings("java:S1135")
// TODO: refactor invoke functionality. Use org.openl.rules.method.RulesMethodInvoker.
public class MatchingOpenMethodDispatcher extends OpenMethodDispatcher {
    private List<IOpenMethod> candidatesSorted = List.of();
    private boolean sorted;

    @Setter
    private IOpenMethod decisionTableOpenMethod;

    public MatchingOpenMethodDispatcher() {
    }

    public MatchingOpenMethodDispatcher(IOpenMethod method, XlsModuleOpenClass xlsModuleOpenClass) {
        super(method, xlsModuleOpenClass);
    }

    /** The plan of the module that holds this dispatcher. */
    private DispatchPlan plan() {
        return getDeclaringClass().getDispatchPlan();
    }

    @Override
    public void addMethod(IOpenMethod candidate) {
        super.addMethod(candidate);
        sorted = false;
    }

    // The message breaks lines with \n so it reads the same on every platform.
    @SuppressWarnings("java:S3457")
    @Override
    protected IOpenMethod findMatchingMethod(List<IOpenMethod> candidates, IRuntimeContext context) {
        var selected = new HashSet<>(candidates);

        var plan = plan();
        var checks = plan.checks((IRulesRuntimeContext) context);
        selectCandidates(selected, (IRulesRuntimeContext) context, checks);
        maxMinSelectCandidates(selected, plan, checks);

        return switch (selected.size()) {
            case 0 -> throw new OpenLRuntimeException(
                    "No matching methods with name '%3$s' for the context. Details: \n%1$s\nContext: %2$s".formatted(
                            toString(candidates),
                            context.toString(),
                            candidates.getFirst().getName()));
            case 1 -> selected.iterator().next();
            default -> throw new OpenLRuntimeException(
                    "Ambiguous dispatch for method '%3$s'. Details: \n%1$s\nContext: %2$s".formatted(
                            toString(selected),
                            context.toString(),
                            selected.iterator().next().getName()));
        };
    }

    public TableSyntaxNode getDispatcherTable() {
        if (decisionTableOpenMethod == null) {
            var moduleOpenClass = getDeclaringClass();
            var tsn = new TableSyntaxNodeDispatcherBuilder(moduleOpenClass.getRulesModuleBindingContext(),
                    moduleOpenClass,
                    this).build();
            if (tsn != null) {
                var xlsModuleNode = moduleOpenClass.getXlsMetaInfo().getXlsModuleNode();
                xlsModuleNode.getWorkbookSyntaxNodes()[0].getWorksheetSyntaxNodes()[0].addNode(tsn);
            }
        }
        if (decisionTableOpenMethod != null) {
            return (TableSyntaxNode) decisionTableOpenMethod.getInfo().getSyntaxNode();
        }
        throw new IllegalStateException("There is no dispatcher table for [%s] method.".formatted(getName()));
    }

    @Override
    public IMemberMetaInfo getInfo() {
        if (getCandidates().size() == 1) {
            return getCandidates().getFirst().getInfo();
        }
        return getDispatcherTable().getMember().getInfo();
    }

    private void maxMinSelectCandidates(Set<IOpenMethod> selected, DispatchPlan plan, List<DispatchPlan.Check> checks) {
        // If more that one method
        if (selected.size() > 1) {
            var notPriorMethods = new ArrayList<IOpenMethod>();

            // Find the most high priority method
            var mostPriority = new ArrayList<IOpenMethod>();
            selectMaxMinPriority(selected, plan, mostPriority, notPriorMethods);
            notPriorMethods.forEach(selected::remove);
            if (selected.size() > 1) {
                notPriorMethods.clear();
                mostPriority.clear();
                for (IOpenMethod candidate : selected) {
                    if (mostPriority.isEmpty() || checks.isEmpty()) {
                        mostPriority.add(candidate);
                    } else {
                        selectByProperties(candidate, mostPriority, notPriorMethods, checks);
                    }
                }
            }
            notPriorMethods.forEach(selected::remove);
        }
    }

    /**
     * Splits the candidates into the methods of the highest max/min priority and the others.
     */
    private void selectMaxMinPriority(Set<IOpenMethod> selected,
                                      DispatchPlan plan,
                                      List<IOpenMethod> mostPriority,
                                      List<IOpenMethod> notPriorMethods) {
        ITableProperties mostPriorityProperties = null;

        for (IOpenMethod candidate : selected) {
            if (mostPriority.isEmpty()) {
                mostPriority.add(candidate);
                mostPriorityProperties = PropertiesHelper.getTableProperties(candidate);
            } else {
                ITableProperties candidateProperties = PropertiesHelper.getTableProperties(candidate);
                var cmp = plan.comparePriority(candidateProperties, mostPriorityProperties);
                if (cmp < 0) {
                    notPriorMethods.addAll(mostPriority);
                    mostPriority.clear();
                    mostPriority.add(candidate);
                    mostPriorityProperties = PropertiesHelper.getTableProperties(candidate);
                } else if (cmp == 0) {
                    mostPriority.add(candidate);
                } else {
                    notPriorMethods.add(candidate);
                }
            }
        }
    }

    /**
     * Compares the properties of the candidate with the ones of the most priority methods: a candidate higher than
     * all of them replaces them, a candidate lower than all of them is not prior, any other candidate joins them.
     */
    private void selectByProperties(IOpenMethod candidate,
                                    List<IOpenMethod> mostPriority,
                                    List<IOpenMethod> notPriorMethods,
                                    List<DispatchPlan.Check> checks) {
        ITableProperties candidateProperties = PropertiesHelper.getTableProperties(candidate);
        var higherCount = 0;
        var lowerCount = 0;
        for (IOpenMethod m : mostPriority) {
            ITableProperties mProperties = PropertiesHelper.getTableProperties(m);
            var priority = DispatchPlan.compareNesting(checks, candidateProperties, mProperties);
            if (priority < 0) {
                higherCount++;
            } else if (priority > 0) {
                lowerCount++;
            }
        }
        if (higherCount == mostPriority.size()) {
            notPriorMethods.addAll(mostPriority);
            mostPriority.clear();
            mostPriority.add(candidate);
        } else if (lowerCount == mostPriority.size()) {
            notPriorMethods.add(candidate);
        } else {
            mostPriority.add(candidate);
        }
    }

    private void selectCandidates(Set<IOpenMethod> selected,
                                  IRulesRuntimeContext context,
                                  List<DispatchPlan.Check> checks) {
        if (!checks.isEmpty()) {
            selected.removeIf(method -> !fits(PropertiesHelper.getTableProperties(method), context, checks));
        }
    }

    private static boolean fits(ITableProperties properties,
                                IRulesRuntimeContext context,
                                List<DispatchPlan.Check> checks) {
        for (var check : checks) {
            if (!check.fits(properties, context)) {
                return false;
            }
        }
        return true;
    }

    private String toString(Collection<IOpenMethod> methods) {
        return methods.stream().map(method -> {
            ITableProperties tableProperties = PropertiesHelper.getTableProperties(method);
            return tableProperties.getAllDimensionalProperties()
                    .keySet()
                    .stream()
                    .map(name -> name + ": " + tableProperties.getPropertyValueAsString(name))
                    .collect(Collectors.joining(", ", "{", "}"));
        }).collect(Collectors.joining(",\n", "Candidates: {\n", "\n}\n"));
    }

    @Override
    public List<IOpenMethod> getCandidates() {
        if (!sorted) {
            var candidates = new ArrayList<>(super.getCandidates());
            candidates.sort(Comparator.comparing(PropertiesHelper::getTableProperties, plan().order()));
            candidatesSorted = candidates;
            sorted = true;
        }
        return candidatesSorted;
    }

}
